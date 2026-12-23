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
    /** Binder 事务上限约 1MB，留出余量。 */
    private static final int MAX_JPEG_BYTES = 900 * 1024;

    private static volatile String sLastError = "";

    private HyperAiOcrEngine() {
    }

    public static String getLastError() {
        return sLastError;
    }

    /** 桥接已注册且宿主 Binder 存活。 */
    public static boolean isAvailable() {
        HyperAiBridgeHolder.clearIfDead();
        IBinder bridge = HyperAiBridgeHolder.getBridge();
        return bridge != null && bridge.isBinderAlive();
    }

    /**
     * 调用系统 OCR。失败返回 null（调用方应回退到 PP-OCRv6 / ML Kit）。
     * 必须在后台线程调用。
     */
    public static List<OcrLineBox> recognize(Context context, Bitmap bitmap) {
        if (bitmap == null || bitmap.isRecycled()) return null;
        HyperAiBridgeHolder.clearIfDead();
        IBinder bridge = HyperAiBridgeHolder.getBridge();
        if (bridge == null || !bridge.isBinderAlive()) {
            HyperAiBridgeHolder.clearIfDead();
            sLastError = "bridge unavailable";
            return null;
        }
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            byte[] jpeg = encodeJpeg(bitmap);
            if (jpeg == null || jpeg.length == 0) {
                sLastError = "encode failed";
                return null;
            }
            data.writeInterfaceToken(HyperAiProtocol.DESCRIPTOR);
            data.writeInt(bitmap.getWidth());
            data.writeInt(bitmap.getHeight());
            data.writeByteArray(jpeg);
            boolean ok = bridge.transact(HyperAiProtocol.TRANSACT_OCR, data, reply, 0);
            if (!ok) {
                sLastError = "transact returned false";
                return null;
            }
            reply.setDataPosition(0);
            String json = reply.readString();
            if (json == null || json.isEmpty()) {
                sLastError = "empty reply";
                return null;
            }
            return parseResult(json);
        } catch (Throwable t) {
            HyperAiBridgeHolder.clearIfDead();
            sLastError = t.getClass().getSimpleName() + ": " + t.getMessage();
            Log.w(TAG, "HyperAI OCR call failed: " + sLastError);
            return null;
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    private static List<OcrLineBox> parseResult(String json) {
        try {
            JSONObject root = new JSONObject(json);
            if (!root.optBoolean("ok", false)) {
                sLastError = root.optString("error", "unknown");
                return null;
            }
            JSONArray arr = root.optJSONArray("lines");
            if (arr == null) return null;
            List<OcrLineBox> boxes = new ArrayList<>();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String text = o.optString("text", "");
                if (text.trim().isEmpty()) continue;
                int l = o.optInt("l", 0);
                int t = o.optInt("t", 0);
                int r = o.optInt("r", 0);
                int b = o.optInt("b", 0);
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

    /** 压到 Binder 安全体积：优先降质量，仍超限则等比缩小长边。 */
    private static byte[] encodeJpeg(Bitmap source) {
        byte[] bytes = compress(source, 88);
        if (bytes != null && bytes.length <= MAX_JPEG_BYTES) return bytes;
        bytes = compress(source, 70);
        if (bytes != null && bytes.length <= MAX_JPEG_BYTES) return bytes;
        int maxSide = Math.max(source.getWidth(), source.getHeight());
        float scale = Math.min(1f, 1440f / Math.max(1, maxSide));
        int w = Math.max(1, Math.round(source.getWidth() * scale));
        int h = Math.max(1, Math.round(source.getHeight() * scale));
        Bitmap scaled = Bitmap.createScaledBitmap(source, w, h, true);
        try {
            return compress(scaled, 80);
        } finally {
            if (scaled != source) scaled.recycle();
        }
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
