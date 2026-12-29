package com.example.budgetapp.ai;

import android.content.Context;
import android.graphics.Bitmap;
import android.util.Log;

import com.example.budgetapp.pack.FeaturePackManager;

import java.io.File;
import java.io.IOException;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import ai.onnxruntime.OnnxModelMetadata;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;

/**
 * 本地 PP-OCRv6 small ONNX 中文 OCR 引擎。
 *
 * <p>实现精简版 PaddleOCR DB 检测 + CTC 识别两段式推理，只支持手机截图场景：</p>
 * <ul>
 *   <li>检测：长边限制 1280、输入 BGR、2×2 膨胀 + 8 邻域连通域 + 轴对齐框 + 近似 unclip；</li>
 *   <li>识别：按宽高比排序后 6 行一批，高 48、保持宽高比、右侧补零，CTC 贪心解码；</li>
 *   <li>逐行置信度为保留 token 概率均值，低于 0.5 的行丢弃；</li>
 *   <li>首轮识别后按页面模板做 ROI 二次识别（{@link OcrTemplateRefiner}）。</li>
 * </ul>
 *
 * <p>OrtSession 非线程安全，所有推理在 {@link #lock} 内串行；模型文件来自 ocr-pack-v2.zip，
 * 由 {@link FeaturePackManager#requireOcrRuntime(Context)} 校验并加载 ONNX Runtime。</p>
 */
public final class OnnxOcrEngine {
    private static final String TAG = "OnnxOcrEngine";

    private static final int DET_LIMIT_SIDE = 1280;
    private static final float DET_THRESH = 0.30f;
    private static final float DET_BOX_THRESH = 0.50f;
    private static final float DET_UNCLIP_RATIO = 1.6f;
    private static final int DET_MAX_CANDIDATES = 600;

    private static final int REC_HEIGHT = 48;
    private static final int REC_BATCH = 6;
    private static final float REC_BASE_WH_RATIO = 320f / 48f;
    private static final int REC_MAX_WH_RATIO = 40; // 最长 1920px，避免极端长行导致张量过大
    private static final float MIN_LINE_CONFIDENCE = 0.50f;
    private static final float PIXEL_NORM_SCALE = 1f / 127.5f;

    private static volatile OnnxOcrEngine INSTANCE;

    private final OrtEnvironment env;
    private final OrtSession detSession;
    private final OrtSession recSession;
    private final String detInputName;
    private final String recInputName;
    private final String[] vocab;
    private final Object lock = new Object();

    private static final class DetBox {
        final int left;
        final int top;
        final int right;
        final int bottom;

        DetBox(int left, int top, int right, int bottom) {
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }
    }

    private static final class RecResult {
        final String text;
        final float confidence;

        RecResult(String text, float confidence) {
            this.text = text == null ? "" : text;
            this.confidence = confidence;
        }
    }

    private OnnxOcrEngine(Context appContext) throws Exception {
        FeaturePackManager.requireOcrRuntime(appContext);
        File detFile = FeaturePackManager.ocrDetModelFile(appContext);
        File recFile = FeaturePackManager.ocrRecModelFile(appContext);
        if (!detFile.isFile() || detFile.length() <= 0 || !recFile.isFile() || recFile.length() <= 0) {
            throw new IOException("PP-OCRv6 small 模型文件缺失，请重新下载或导入 OCR 组件");
        }
        env = OrtEnvironment.getEnvironment();
        OrtSession.SessionOptions opts = new OrtSession.SessionOptions();
        OrtSession det = null;
        OrtSession rec = null;
        boolean ready = false;
        try {
            opts.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT);
            int cpu = Runtime.getRuntime().availableProcessors();
            opts.setIntraOpNumThreads(Math.max(2, Math.min(4, cpu)));
            opts.setInterOpNumThreads(1);
            det = env.createSession(detFile.getAbsolutePath(), opts);
            rec = env.createSession(recFile.getAbsolutePath(), opts);
            detSession = det;
            recSession = rec;
            detInputName = first(detSession.getInputNames(), "x");
            recInputName = first(recSession.getInputNames(), "x");
            vocab = loadVocab(recSession);
            ready = true;
        } finally {
            if (!ready) {
                try {
                    if (rec != null) rec.close();
                } catch (Throwable ignored) {
                }
                try {
                    if (det != null) det.close();
                } catch (Throwable ignored) {
                }
            }
            try {
                opts.close();
            } catch (Throwable ignored) {
            }
        }
        Log.i(TAG, "PP-OCRv6 small ready, vocab=" + vocab.length + ", detIn=" + detInputName);
    }

    private static String first(java.util.Set<String> names, String fallback) {
        if (names != null && !names.isEmpty()) {
            for (String n : names) {
                if (n != null && !n.isEmpty()) return n;
            }
        }
        return fallback;
    }

    private static String[] loadVocab(OrtSession rec) throws Exception {
        OnnxModelMetadata metadata = rec.getMetadata();
        Map<String, String> custom = metadata == null ? null : metadata.getCustomMetadata();
        String dict = custom == null ? null : custom.get("character");
        if (dict == null || dict.isEmpty()) {
            throw new IOException("PP-OCRv6 识别模型缺少 character 字典");
        }
        String normalized = dict.replace("\r\n", "\n").replace('\r', '\n');
        String[] lines = normalized.split("\n", -1);
        int len = lines.length;
        while (len > 0 && lines[len - 1].isEmpty()) len--;
        String[] result = new String[len + 2];
        result[0] = ""; // CTC blank
        for (int i = 0; i < len; i++) result[i + 1] = lines[i];
        result[len + 1] = " ";
        return result;
    }

    public static OnnxOcrEngine getInstance(Context context) throws Exception {
        OnnxOcrEngine engine = INSTANCE;
        if (engine != null) return engine;
        synchronized (OnnxOcrEngine.class) {
            if (INSTANCE == null) {
                INSTANCE = new OnnxOcrEngine(context.getApplicationContext());
            }
            return INSTANCE;
        }
    }

    /**
     * 识别一页截图（已裁掉状态栏）。返回按视觉位置排序的文本行及置信度；无有效文本时返回空列表。
     */
    public List<OcrLineBox> recognize(Bitmap bitmap) throws Exception {
        if (bitmap == null || bitmap.isRecycled()) return Collections.emptyList();
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        if (width < 8 || height < 8) return Collections.emptyList();

        synchronized (lock) {
            List<DetBox> detBoxes = detect(bitmap);
            if (detBoxes.isEmpty()) return Collections.emptyList();

            List<RecResult> firstPass = recognizeDetBoxes(bitmap, detBoxes);
            List<OcrLineBox> boxes = new ArrayList<>();
            for (int i = 0; i < detBoxes.size(); i++) {
                DetBox d = detBoxes.get(i);
                RecResult r = firstPass.get(i);
                String text = OcrFieldPostProcessor.normalizeLine(r.text);
                if (!text.isEmpty() && r.confidence >= MIN_LINE_CONFIDENCE) {
                    boxes.add(new OcrLineBox(text, d.left, d.top, d.right, d.bottom, r.confidence));
                }
            }
            if (boxes.isEmpty()) return boxes;
            sortBoxes(boxes);

            refineTemplateRois(bitmap, boxes);
            sortBoxes(boxes);
            return boxes;
        }
    }

    private void refineTemplateRois(Bitmap bitmap, List<OcrLineBox> boxes) {
        try {
            String preview = OcrLayoutReconstructor.reconstructText(boxes);
            List<Integer> indices = OcrTemplateRefiner.selectRefinementIndices(preview, boxes);
            if (indices.isEmpty()) return;

            int width = bitmap.getWidth();
            int height = bitmap.getHeight();
            List<Bitmap> roiCrops = new ArrayList<>();
            List<Integer> cropToBoxIndex = new ArrayList<>();
            try {
                for (int idx : indices) {
                    OcrLineBox box = boxes.get(idx);
                    if (box == null) continue;
                    int[] roi = OcrTemplateRefiner.expandRoi(box, width, height);
                    int roiW = roi[2] - roi[0];
                    int roiH = roi[3] - roi[1];
                    if (roiW < 4 || roiH < 4) continue;
                    Bitmap crop = Bitmap.createBitmap(bitmap, roi[0], roi[1], roiW, roiH);
                    try {
                        int targetH = OcrTemplateRefiner.upscaledHeightFor(roiH);
                        if (targetH > roiH) {
                            float scale = targetH / (float) roiH;
                            int targetW = Math.min(1600, Math.max(1, Math.round(roiW * scale)));
                            Bitmap upscaled = Bitmap.createScaledBitmap(crop, targetW, targetH, true);
                            if (upscaled != crop) {
                                crop.recycle();
                                crop = upscaled;
                            }
                        }
                        roiCrops.add(crop);
                        crop = null;
                        cropToBoxIndex.add(idx);
                    } finally {
                        if (crop != null && !crop.isRecycled()) crop.recycle();
                    }
                }
                if (roiCrops.isEmpty()) return;

                List<RecResult> refined = recognizeCrops(roiCrops);
                for (int k = 0; k < refined.size(); k++) {
                    int boxIndex = cropToBoxIndex.get(k);
                    OcrLineBox old = boxes.get(boxIndex);
                    RecResult rr = refined.get(k);
                    String newText = OcrFieldPostProcessor.normalizeLine(rr.text);
                    if (OcrTemplateRefiner.shouldAcceptRefinement(old.text, old.confidence, newText, rr.confidence)) {
                        boxes.set(boxIndex, new OcrLineBox(newText, old.left, old.top, old.right, old.bottom,
                                rr.confidence));
                    }
                }
            } finally {
                recycleBitmaps(roiCrops);
            }
        } catch (Throwable t) {
            Log.w(TAG, "Template ROI refine skipped: " + t.getClass().getSimpleName());
        }
    }

    private List<RecResult> recognizeDetBoxes(Bitmap bitmap, List<DetBox> detBoxes) throws Exception {
        List<Bitmap> crops = new ArrayList<>(detBoxes.size());
        try {
            for (DetBox d : detBoxes) {
                int left = Math.max(0, d.left);
                int top = Math.max(0, d.top);
                int right = Math.min(bitmap.getWidth(), d.right);
                int bottom = Math.min(bitmap.getHeight(), d.bottom);
                int cw = right - left;
                int ch = bottom - top;
                if (cw < 2 || ch < 2) {
                    crops.add(null);
                    continue;
                }
                crops.add(Bitmap.createBitmap(bitmap, left, top, cw, ch));
            }
            List<Bitmap> valid = new ArrayList<>();
            List<Integer> validToDet = new ArrayList<>();
            for (int i = 0; i < crops.size(); i++) {
                if (crops.get(i) != null) {
                    valid.add(crops.get(i));
                    validToDet.add(i);
                }
            }
            List<RecResult> validResults = valid.isEmpty()
                    ? Collections.<RecResult>emptyList() : recognizeCrops(valid);
            List<RecResult> results = new ArrayList<>(detBoxes.size());
            for (int i = 0; i < detBoxes.size(); i++) results.add(new RecResult("", 0f));
            for (int i = 0; i < validResults.size(); i++) {
                results.set(validToDet.get(i), validResults.get(i));
            }
            return results;
        } finally {
            recycleBitmaps(crops);
        }
    }

    /**
     * 识别若干已裁剪的位图（按宽高比排序、6 行一批；结果顺序与传入 crops 顺序一致）。
     */
    private List<RecResult> recognizeCrops(List<Bitmap> crops) throws Exception {
        int total = crops.size();
        RecResult[] results = new RecResult[total];
        if (total == 0) return Collections.emptyList();

        Integer[] order = new Integer[total];
        for (int i = 0; i < total; i++) order[i] = i;
        Arrays.sort(order, new Comparator<Integer>() {
            @Override
            public int compare(Integer a, Integer b) {
                Bitmap ba = crops.get(a);
                Bitmap bb = crops.get(b);
                float ra = ba.getWidth() / (float) Math.max(1, ba.getHeight());
                float rb = bb.getWidth() / (float) Math.max(1, bb.getHeight());
                return Float.compare(ra, rb);
            }
        });

        for (int beg = 0; beg < total; beg += REC_BATCH) {
            int end = Math.min(total, beg + REC_BATCH);
            int n = end - beg;
            float maxWhRatio = REC_BASE_WH_RATIO;
            for (int k = beg; k < end; k++) {
                Bitmap c = crops.get(order[k]);
                float ratio = c.getWidth() / (float) Math.max(1, c.getHeight());
                if (ratio > maxWhRatio) maxWhRatio = ratio;
            }
            if (maxWhRatio > REC_MAX_WH_RATIO) maxWhRatio = REC_MAX_WH_RATIO;
            int imgW = Math.max(1, (int) (REC_HEIGHT * maxWhRatio));
            int planeSize = REC_HEIGHT * imgW;
            int sampleStride = 3 * planeSize;
            FloatBuffer batch = FloatBuffer.allocate(n * sampleStride);

            for (int s = 0; s < n; s++) {
                int originalIndex = order[beg + s];
                Bitmap crop = crops.get(originalIndex);
                int cw = Math.max(1, crop.getWidth());
                int ch = Math.max(1, crop.getHeight());
                float ratio = cw / (float) ch;
                int resizedW = (int) Math.ceil(REC_HEIGHT * ratio);
                if (resizedW > imgW) resizedW = imgW;
                if (resizedW < 1) resizedW = 1;
                Bitmap scaled = Bitmap.createScaledBitmap(crop, resizedW, REC_HEIGHT, true);
                int[] pixels = new int[resizedW * REC_HEIGHT];
                try {
                    scaled.getPixels(pixels, 0, resizedW, 0, 0, resizedW, REC_HEIGHT);
                } finally {
                    if (scaled != crop) scaled.recycle();
                }
                int base = s * sampleStride;
                for (int y = 0; y < REC_HEIGHT; y++) {
                    int srcRow = y * resizedW;
                    int dstRow = base + y * imgW;
                    for (int x = 0; x < resizedW; x++) {
                        int color = pixels[srcRow + x];
                        float b = (color & 0xFF) * PIXEL_NORM_SCALE - 1f;
                        float g = ((color >> 8) & 0xFF) * PIXEL_NORM_SCALE - 1f;
                        float r = ((color >> 16) & 0xFF) * PIXEL_NORM_SCALE - 1f;
                        batch.put(dstRow + x, b);
                        batch.put(base + planeSize + y * imgW + x, g);
                        batch.put(base + 2 * planeSize + y * imgW + x, r);
                    }
                }
            }

            long[] shape = new long[]{n, 3, REC_HEIGHT, imgW};
            try (OnnxTensor input = OnnxTensor.createTensor(env, batch, shape);
                 OrtSession.Result out = recSession.run(Collections.singletonMap(recInputName, input))) {
                OnnxTensor outTensor = (OnnxTensor) out.get(0);
                FloatBuffer fb = outTensor.getFloatBuffer();
                fb.rewind();
                int vocabSize = vocab.length;
                int flatTotal = fb.remaining();
                int perSample = flatTotal / n;
                if (perSample <= 0 || perSample % vocabSize != 0) {
                    throw new IOException("识别输出维度异常：" + flatTotal + " / " + n);
                }
                int steps = perSample / vocabSize;
                float[] row = new float[perSample];
                for (int s = 0; s < n; s++) {
                    fb.position(s * perSample);
                    fb.get(row);
                    String text = decodeCtc(row, steps, vocabSize);
                    float conf = lastDecodeConfidence;
                    results[order[beg + s]] =
                            new RecResult(OcrFieldPostProcessor.normalizeLine(text), conf);
                }
            }
        }
        return new ArrayList<>(Arrays.asList(results));
    }

    // 仅在 recognizeCrops 的 synchronized(lock) / 当前线程内使用，避免重复分配回调对象。
    private float lastDecodeConfidence = 0f;

    private String decodeCtc(float[] logits, int steps, int vocabSize) {
        StringBuilder sb = new StringBuilder();
        int prev = -1;
        float sum = 0f;
        int count = 0;
        for (int t = 0; t < steps; t++) {
            int offset = t * vocabSize;
            int best = 0;
            float bestP = logits[offset];
            for (int c = 1; c < vocabSize; c++) {
                float p = logits[offset + c];
                if (p > bestP) {
                    bestP = p;
                    best = c;
                }
            }
            if (best != prev) {
                if (best != 0 && best < vocab.length) {
                    String ch = vocab[best];
                    if (ch != null && !ch.isEmpty()) {
                        sb.append(ch);
                        sum += bestP;
                        count++;
                    }
                }
            }
            prev = best;
        }
        lastDecodeConfidence = count > 0 ? sum / count : 0f;
        return sb.toString();
    }

    private List<DetBox> detect(Bitmap bitmap) throws Exception {
        int originalW = bitmap.getWidth();
        int originalH = bitmap.getHeight();
        float ratio = Math.min(1f, DET_LIMIT_SIDE / (float) Math.max(originalW, originalH));
        // 与 RapidOCR DetPreProcess 对齐：先截断取整，再四舍五入到 32 的倍数。
        int scaledH = (int) (originalH * ratio);
        int scaledW = (int) (originalW * ratio);
        int detH = Math.max(32, Math.round(scaledH / 32f) * 32);
        int detW = Math.max(32, Math.round(scaledW / 32f) * 32);

        Bitmap resized = (detW == originalW && detH == originalH)
                ? bitmap : Bitmap.createScaledBitmap(bitmap, detW, detH, true);
        int[] pixels = new int[detW * detH];
        try {
            resized.getPixels(pixels, 0, detW, 0, 0, detW, detH);
        } finally {
            if (resized != bitmap) resized.recycle();
        }

        int planeSize = detW * detH;
        FloatBuffer inputBuf = FloatBuffer.allocate(3 * planeSize);
        for (int i = 0; i < planeSize; i++) {
            int color = pixels[i];
            // PaddleOCR 预处理沿用 OpenCV 的 BGR 通道顺序。
            inputBuf.put(i, (color & 0xFF) * PIXEL_NORM_SCALE - 1f);
            inputBuf.put(planeSize + i, ((color >> 8) & 0xFF) * PIXEL_NORM_SCALE - 1f);
            inputBuf.put(2 * planeSize + i, ((color >> 16) & 0xFF) * PIXEL_NORM_SCALE - 1f);
        }

        float[] probs = new float[planeSize];
        long[] shape = new long[]{1, 3, detH, detW};
        try (OnnxTensor input = OnnxTensor.createTensor(env, inputBuf, shape);
             OrtSession.Result out = detSession.run(Collections.singletonMap(detInputName, input))) {
            OnnxTensor outTensor = (OnnxTensor) out.get(0);
            FloatBuffer fb = outTensor.getFloatBuffer();
            fb.rewind();
            if (fb.remaining() < planeSize) {
                throw new IOException("检测输出尺寸异常：" + fb.remaining() + " < " + planeSize);
            }
            fb.get(probs, 0, planeSize);
        }
        return postProcessDetection(probs, detW, detH, originalW, originalH);
    }

    private List<DetBox> postProcessDetection(float[] probs, int detW, int detH,
                                              int originalW, int originalH) {
        int planeSize = detW * detH;
        boolean[] mask = new boolean[planeSize];
        for (int y = 0; y < detH; y++) {
            int row = y * detW;
            for (int x = 0; x < detW; x++) {
                int idx = row + x;
                if (probs[idx] > DET_THRESH) {
                    mask[idx] = true;
                    if (x + 1 < detW) mask[idx + 1] = true;
                    if (y + 1 < detH) mask[idx + detW] = true;
                    if (x + 1 < detW && y + 1 < detH) mask[idx + detW + 1] = true;
                }
            }
        }

        boolean[] visited = new boolean[planeSize];
        int[] queue = new int[planeSize];
        float scaleX = originalW / (float) detW;
        float scaleY = originalH / (float) detH;
        List<DetBox> boxes = new ArrayList<>();
        for (int start = 0; start < planeSize; start++) {
            if (!mask[start] || visited[start]) continue;
            int head = 0;
            int tail = 0;
            queue[tail++] = start;
            visited[start] = true;
            int minX = start % detW;
            int maxX = minX;
            int minY = start / detW;
            int maxY = minY;
            while (head < tail) {
                int p = queue[head++];
                int px = p % detW;
                int py = p / detW;
                if (px < minX) minX = px;
                if (px > maxX) maxX = px;
                if (py < minY) minY = py;
                if (py > maxY) maxY = py;
                int y0 = Math.max(0, py - 1);
                int y1 = Math.min(detH - 1, py + 1);
                int x0 = Math.max(0, px - 1);
                int x1 = Math.min(detW - 1, px + 1);
                for (int ny = y0; ny <= y1; ny++) {
                    int nbRow = ny * detW;
                    for (int nx = x0; nx <= x1; nx++) {
                        int nb = nbRow + nx;
                        if (mask[nb] && !visited[nb]) {
                            visited[nb] = true;
                            queue[tail++] = nb;
                        }
                    }
                }
            }
            int bw = maxX - minX + 1;
            int bh = maxY - minY + 1;
            if (bw < 3 || bh < 3) continue;

            float sum = 0f;
            for (int y = minY; y <= maxY; y++) {
                int row = y * detW;
                for (int x = minX; x <= maxX; x++) sum += probs[row + x];
            }
            float score = sum / (bw * (float) bh);
            if (score < DET_BOX_THRESH) continue;

            // 近似 unclip：distance = area * ratio / perimeter，对轴对齐框四边等距外扩。
            float distance = (bw * (float) bh * DET_UNCLIP_RATIO) / (2f * (bw + bh));
            float ex0 = Math.max(0f, minX - distance);
            float ey0 = Math.max(0f, minY - distance);
            float ex1 = Math.min(detW - 1f, maxX + distance);
            float ey1 = Math.min(detH - 1f, maxY + distance);
            int left = Math.max(0, Math.round(ex0 * scaleX));
            int top = Math.max(0, Math.round(ey0 * scaleY));
            int right = Math.min(originalW, Math.round((ex1 + 1f) * scaleX));
            int bottom = Math.min(originalH, Math.round((ey1 + 1f) * scaleY));
            if (right - left < 4 || bottom - top < 4) continue;
            boxes.add(new DetBox(left, top, right, bottom));
            if (boxes.size() >= DET_MAX_CANDIDATES) break;
        }
        return boxes;
    }

    private static void sortBoxes(List<OcrLineBox> boxes) {
        Collections.sort(boxes, new Comparator<OcrLineBox>() {
            @Override
            public int compare(OcrLineBox a, OcrLineBox b) {
                int byTop = Integer.compare(a.top, b.top);
                return byTop != 0 ? byTop : Integer.compare(a.left, b.left);
            }
        });
    }

    private static void recycleBitmaps(List<Bitmap> bitmaps) {
        if (bitmaps == null) return;
        for (Bitmap b : bitmaps) {
            if (b != null) {
                try {
                    b.recycle();
                } catch (Throwable ignored) {
                }
            }
        }
    }
}