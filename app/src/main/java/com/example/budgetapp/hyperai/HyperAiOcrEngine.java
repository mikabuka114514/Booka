package com.example.budgetapp.hyperai;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.IBinder;
import android.os.Parcel;
import android.util.Log;

import com.example.budgetapp.ai.OcrLineBox;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * 澎湃 AI 系统 OCR 客户端（运行在 Tally 主进程）。
 *
 * <p>通过 {@link HyperAiBridgeHolder} 拿到 com.xiaomi.aicr 进程内的桥接 Binder，
 * 把位图压缩为 JPEG 后经 transact 送入系统进程，由系统 {@code AiCrCoreService}
 * 在自身 UID 下完成识别并返回带坐标的文本行。</p>
 */
public final class HyperAiOcrEngine {
    private static final String TAG = "HyperAiOcrEngine";
    /** 兼容 JPEG 通道的 Binder 事务上限约 1MB，留出余量。 */
    private static final int MAX_JPEG_BYTES = 900 * 1024;
    /** 无损 Bitmap 通道与 JPEG 首轮缩放的长边上限（与 HyperPortal 一致）。 */
    public static final int MAX_IMAGE_SIDE = 1920;

    private static volatile String sLastError = "";
    private static volatile String sLastTransport = "";

    private HyperAiOcrEngine() {
    }

    public static String getLastError() {
        return sLastError;
    }

    public static String getLastTransport() {
        return sLastTransport;
    }

    /** 桥接是否已支持无损 Bitmap IPC（旧 Hook 在重启 com.xiaomi.aicr 前不含该标记）。 */
    public static boolean isLosslessBitmapSupported() {
        HyperAiBridgeHolder.clearIfDead();
        IBinder bridge = HyperAiBridgeHolder.getBridge();
        if (bridge == null || !bridge.isBinderAlive()) return false;
        return HyperAiBridgeHolder.getStatus().contains("bitmapOcr=true");
    }

    /** 桥接已注册且宿主 Binder 存活。 */
    public static boolean isAvailable() {
        HyperAiBridgeHolder.clearIfDead();
        IBinder bridge = HyperAiBridgeHolder.getBridge();
        return bridge != null && bridge.isBinderAlive();
    }

    /**
     * 调用系统 OCR。优先走无损 Bitmap（长边上限 1920px），旧 Hook 不支持时自动回退 JPEG；
     * 无论哪条路径，客户端都会按实际送图尺寸与原图尺寸比值回算坐标。
     * 失败返回 null（调用方应回退到 PP-OCRv6 / ML Kit）。必须在后台线程调用。
     */
    public static List<OcrLineBox> recognize(Context context, Bitmap bitmap) {
        if (bitmap == null || bitmap.isRecycled()) return null;
        HyperAiBridgeHolder.clearIfDead();
        IBinder bridge = HyperAiBridgeHolder.getBridge();
        if (bridge == null || !bridge.isBinderAlive()) {
            HyperAiBridgeHolder.clearIfDead();
            sLastError = "bridge unavailable";
            sLastTransport = "";
            return null;
        }
        int origW = bitmap.getWidth();
        int origH = bitmap.getHeight();
        if (origW <= 0 || origH <= 0) {
            sLastError = "invalid bitmap size";
            sLastTransport = "";
            return null;
        }

        if (isLosslessBitmapSupported()) {
            List<OcrLineBox> lossless = recognizeViaBitmap(bridge, bitmap, origW, origH);
            if (lossless != null) return lossless;
            // 若桥接已死则不再继续打第二次 transact
            if (!bridge.isBinderAlive()) {
                HyperAiBridgeHolder.clearIfDead();
                return null;
            }
        }
        return recognizeViaJpeg(bridge, bitmap, origW, origH);
    }

    private static List<OcrLineBox> recognizeViaBitmap(IBinder bridge, Bitmap bitmap, int origW, int origH) {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        Bitmap sendBmp = null;
        try {
            sendBmp = prepareScaledBitmap(bitmap, MAX_IMAGE_SIDE);
            int sentW = sendBmp.getWidth();
            int sentH = sendBmp.getHeight();
            data.writeInterfaceToken(HyperAiProtocol.DESCRIPTOR);
            data.writeInt(origW);
            data.writeInt(origH);
            data.writeParcelable(sendBmp, 0);
            boolean ok = bridge.transact(HyperAiProtocol.TRANSACT_OCR_BITMAP, data, reply, 0);
            if (!ok) {
                sLastError = "bitmap transact unsupported";
                return null;
            }
            reply.setDataPosition(0);
            String json = reply.readString();
            if (json == null || json.isEmpty()) {
                sLastError = "empty bitmap reply";
                return null;
            }
            List<OcrLineBox> parsed = parseResult(json,
                    origW / (float) Math.max(1, sentW),
                    origH / (float) Math.max(1, sentH));
            if (parsed != null) {
                sLastTransport = (sentW == origW && sentH == origH)
                        ? "无损原图"
                        : "无损 " + Math.max(sentW, sentH);
            }
            return parsed;
        } catch (Throwable t) {
            sLastError = "bitmap " + t.getClass().getSimpleName() + ": " + t.getMessage();
            Log.w(TAG, "HyperAI lossless bitmap OCR failed, fallback to JPEG: " + sLastError);
            return null;
        } finally {
            data.recycle();
            reply.recycle();
            if (sendBmp != null && sendBmp != bitmap && !sendBmp.isRecycled()) {
                try {
                    sendBmp.recycle();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static List<OcrLineBox> recognizeViaJpeg(IBinder bridge, Bitmap bitmap, int origW, int origH) {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            EncodedJpeg encoded = encodeJpeg(bitmap);
            if (encoded == null || encoded.bytes == null || encoded.bytes.length == 0) {
                sLastError = "encode failed";
                sLastTransport = "";
                return null;
            }
            data.writeInterfaceToken(HyperAiProtocol.DESCRIPTOR);
            data.writeInt(origW);
            data.writeInt(origH);
            data.writeByteArray(encoded.bytes);
            boolean ok = bridge.transact(HyperAiProtocol.TRANSACT_OCR, data, reply, 0);
            if (!ok) {
                sLastError = "transact returned false";
                sLastTransport = "";
                return null;
            }
            reply.setDataPosition(0);
            String json = reply.readString();
            if (json == null || json.isEmpty()) {
                sLastError = "empty reply";
                sLastTransport = "";
                return null;
            }
            float sx = origW / (float) Math.max(1, encoded.width);
            float sy = origH / (float) Math.max(1, encoded.height);
            List<OcrLineBox> parsed = parseResult(json, sx, sy);
            if (parsed != null) {
                sLastTransport = isLosslessBitmapSupported()
                        ? "JPEG 回退 " + Math.max(encoded.width, encoded.height)
                        : "JPEG 兼容 " + Math.max(encoded.width, encoded.height);
            }
            return parsed;
        } catch (Throwable t) {
            HyperAiBridgeHolder.clearIfDead();
            sLastError = t.getClass().getSimpleName() + ": " + t.getMessage();
            sLastTransport = "";
            Log.w(TAG, "HyperAI OCR call failed: " + sLastError);
            return null;
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    private static Bitmap prepareScaledBitmap(Bitmap source, int maxSideLimit) {
        int w = source.getWidth();
        int h = source.getHeight();
        int maxSide = Math.max(w, h);
        Bitmap work = source;
        if (work.getConfig() != Bitmap.Config.ARGB_8888) {
            Bitmap argb = work.copy(Bitmap.Config.ARGB_8888, false);
            if (argb != null) work = argb;
        }
        if (maxSide <= maxSideLimit) return work;
        float scale = maxSideLimit / (float) maxSide;
        int sw = Math.max(1, Math.round(w * scale));
        int sh = Math.max(1, Math.round(h * scale));
        Bitmap scaled = Bitmap.createScaledBitmap(work, sw, sh, true);
        if (work != source && scaled != work && !work.isRecycled()) {
            work.recycle();
        }
        return scaled;
    }

    /** 将 OCR 返回的位图坐标按 (scaleX, scaleY) 回算到原图坐标系（包内/JVM 单测可调用）。 */
    static List<OcrLineBox> parseResult(String json, float scaleX, float scaleY) {
        try {
            JSONObject root = new JSONObject(json);
            if (!root.optBoolean("ok", false)) {
                sLastError = root.optString("error", "unknown");
                return null;
            }
            JSONArray arr = root.optJSONArray("lines");
            if (arr == null) return null;
            float sx = (Float.isFinite(scaleX) && scaleX > 0f) ? scaleX : 1f;
            float sy = (Float.isFinite(scaleY) && scaleY > 0f) ? scaleY : 1f;
            List<OcrLineBox> boxes = new ArrayList<>();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String text = o.optString("text", "");
                if (text.trim().isEmpty()) continue;
                int rawL = o.optInt("l", 0);
                int rawT = o.optInt("t", 0);
                int rawR = o.optInt("r", 0);
                int rawB = o.optInt("b", 0);
                int l = rawL, t = rawT, r = rawR, b = rawB;
                if (rawR > rawL && rawB > rawT) {
                    l = Math.max(0, Math.round(rawL * sx));
                    t = Math.max(0, Math.round(rawT * sy));
                    r = Math.max(l + 1, Math.round(rawR * sx));
                    b = Math.max(t + 1, Math.round(rawB * sy));
                }
                float c = (float) o.optDouble("c", 0.9d);
                boxes.add(new OcrLineBox(text, l, t, r, b, c));
            }
            sLastError = "";
            return boxes.isEmpty() ? null : boxes;
        } catch (Throwable t) {
            sLastError = "parse: " + t.getMessage();
            return null;
        }
    }

    private static final class EncodedJpeg {
        final byte[] bytes;
        final int width;
        final int height;

        EncodedJpeg(byte[] bytes, int width, int height) {
            this.bytes = bytes;
            this.width = width;
            this.height = height;
        }
    }

    /** 压到 Binder 安全体积并保留实际编码宽高，供客户端精确回算坐标。 */
    private static EncodedJpeg encodeJpeg(Bitmap source) {
        int origW = source.getWidth();
        int origH = source.getHeight();
        byte[] bytes = compress(source, 88);
        if (bytes != null && bytes.length <= MAX_JPEG_BYTES) {
            return new EncodedJpeg(bytes, origW, origH);
        }
        int maxSide = Math.max(origW, origH);
        if (maxSide > MAX_IMAGE_SIDE) {
            Bitmap scaled1920 = scaleToMaxSide(source, MAX_IMAGE_SIDE);
            try {
                byte[] b1920 = compress(scaled1920, 86);
                if (b1920 != null && b1920.length <= MAX_JPEG_BYTES) {
                    return new EncodedJpeg(b1920, scaled1920.getWidth(), scaled1920.getHeight());
                }
            } finally {
                if (scaled1920 != source) scaled1920.recycle();
            }
        }
        bytes = compress(source, 72);
        if (bytes != null && bytes.length <= MAX_JPEG_BYTES) {
            return new EncodedJpeg(bytes, origW, origH);
        }
        Bitmap scaled1440 = scaleToMaxSide(source, 1440);
        try {
            byte[] b1440 = compress(scaled1440, 80);
            if (b1440 == null) return null;
            return new EncodedJpeg(b1440, scaled1440.getWidth(), scaled1440.getHeight());
        } finally {
            if (scaled1440 != source) scaled1440.recycle();
        }
    }

    private static Bitmap scaleToMaxSide(Bitmap source, int targetMaxSide) {
        int maxSide = Math.max(source.getWidth(), source.getHeight());
        float scale = Math.min(1f, targetMaxSide / (float) Math.max(1, maxSide));
        if (scale >= 1f) return source;
        int w = Math.max(1, Math.round(source.getWidth() * scale));
        int h = Math.max(1, Math.round(source.getHeight() * scale));
        return Bitmap.createScaledBitmap(source, w, h, true);
    }

    private static byte[] compress(Bitmap bitmap, int quality) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)) return null;
            return out.toByteArray();
        } catch (Throwable t) {
            return null;
        } finally {
            try {
                out.close();
            } catch (Throwable ignored) {
            }
        }
    }
}
