package com.example.budgetapp.xposed;

import android.graphics.Bitmap;
import android.os.Bundle;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;

/**
 * 运行在 com.xiaomi.aicr 进程内，负责在系统服务实现对象上发现并调用 OCR 方法。
 *
 * <p>不同 HyperOS 版本中 {@code AiCrCoreService} 返回的 Binder 实现类名、方法名与
 * 回调接口都可能变化，因此这里不写死 AIDL 事务码，而是：</p>
 * <ol>
 *   <li>从 Hook 捕获的服务实例 / Binder 上扫描名字像 OCR 的方法；</li>
 *   <li>按参数类型自动填充 Bitmap、版本号字符串与动态代理回调；</li>
 *   <li>从返回值与回调参数里递归抽取文本；</li>
 *   <li>全部失败时把方法签名写入诊断信息，供后续适配。</li>
 * </ol>
 */
final class AicrInvoker {
    private static final String TAG = "AicrInvoker";
    private static final Pattern OCR_NAME = Pattern.compile(
            "(?i)(ocr|recogni|detect|text|vision|extract|analy|parse|scan|barcode)");
    private static final long CALLBACK_TIMEOUT_MS = 2500L;

    private static volatile String sLastDiag = "";

    private AicrInvoker() {
    }

    static String getLastDiag() {
        return sLastDiag;
    }

    static String recognize(Bitmap bitmap) {
        StringBuilder diag = new StringBuilder();
        try {
            // 首选：HyperOS 4 实测结构 —— VisionPlugIn.setImage → doOCRDetect → doOCRRecognize
            Object visionPlugin = AicrHook.getVisionPlugin();
            if (visionPlugin != null) {
                String direct = recognizeWithVisionPlugin(visionPlugin, bitmap, diag);
                if (direct != null) {
                    sLastDiag = diag.toString();
                    return direct;
                }
            }
            List<Object> targets = new ArrayList<>();
            Object svc = AicrHook.getServiceInstance();
            if (svc != null) targets.add(svc);
            Object binder = AicrHook.getServiceBinder();
            if (binder != null && binder != svc) targets.add(binder);
            for (Object extra : AicrHook.getExtraTargets()) {
                if (extra != null && !targets.contains(extra)) targets.add(extra);
            }
            if (targets.isEmpty()) {
                sLastDiag = "no service target captured";
                return errorJson("service not captured");
            }

            List<Candidate> candidates = new ArrayList<>();
            Set<Method> seen = Collections.newSetFromMap(new IdentityHashMap<Method, Boolean>());
            for (Object target : targets) {
                collectCandidates(target, candidates, seen, diag);
            }
            Collections.sort(candidates, new Comparator<Candidate>() {
                @Override
                public int compare(Candidate a, Candidate b) {
                    return Integer.compare(b.score, a.score);
                }
            });
            if (candidates.isEmpty()) {
                sLastDiag = diag.toString();
                return errorJson("no ocr-like method found; " + truncate(diag.toString(), 400));
            }

            String bestText = "";
            int tried = 0;
            for (Candidate c : candidates) {
                if (tried >= 4) break;
                tried++;
                String text = invokeCandidate(c, bitmap, diag);
                if (text != null && text.trim().length() > bestText.trim().length()) {
                    bestText = text;
                }
                if (bestText.length() >= 8) break;
            }
            sLastDiag = diag.toString();
            if (bestText.trim().isEmpty()) {
                return errorJson("invoked " + tried + " method(s) but got no text");
            }
            return successJson(bestText);
        } catch (Throwable t) {
            sLastDiag = diag + " exception=" + t;
            return errorJson(t.getClass().getSimpleName() + ": " + t.getMessage());
        }
    }

    /**
     * 调用 VisionPlugIn（com.xiaomi.aicr.plugin.VisionPlugIn）：
     * setImage(Bitmap) 返回图片 token；必须先 doOCRDetect(token) 填充位置缓存，
     * 再 doOCRRecognize(token) 才能拿到 OCRResult。
     */
    private static String recognizeWithVisionPlugin(Object plugin, Bitmap bitmap, StringBuilder diag) {
        try {
            Method setImage = findMethod(plugin.getClass(), "setImage", Bitmap.class);
            if (setImage == null) {
                diag.append("VisionPlugIn.setImage not found\n");
                return null;
            }
            setImage.setAccessible(true);
            Object idObj = setImage.invoke(plugin, bitmap);
            int token = idObj instanceof Number ? ((Number) idObj).intValue() : 0;
            diag.append("vision.setImage -> ").append(token).append('\n');

            Method detect = findMethod(plugin.getClass(), "doOCRDetect", int.class);
            if (detect != null) {
                try {
                    detect.setAccessible(true);
                    Object locations = detect.invoke(plugin, token);
                    int n = (locations != null && locations.getClass().isArray())
                            ? Array.getLength(locations) : 0;
                    diag.append("vision.doOCRDetect -> ").append(n).append(" box(es)\n");
                } catch (Throwable t) {
                    diag.append("vision.doOCRDetect failed: ").append(t).append('\n');
                }
            } else {
                diag.append("VisionPlugIn.doOCRDetect not found\n");
            }

            Method recognize = findMethod(plugin.getClass(), "doOCRRecognize", int.class);
            if (recognize == null) {
                diag.append("VisionPlugIn.doOCRRecognize not found\n");
                return null;
            }
            recognize.setAccessible(true);
            Object result = recognize.invoke(plugin, token);
            if (result == null) {
                diag.append("vision.doOCRRecognize -> null\n");
                return null;
            }
            diag.append("vision.doOCRRecognize -> ").append(result.getClass().getName()).append('\n');
            return ocrResultToJson(result, diag);
        } catch (Throwable t) {
            diag.append("vision invoke exception: ").append(t).append('\n');
            return null;
        }
    }

    private static Method findMethod(Class<?> cls, String name, Class<?>... params) {
        Class<?> cur = cls;
        int guard = 0;
        while (cur != null && guard++ < 8) {
            try {
                return cur.getDeclaredMethod(name, params);
            } catch (NoSuchMethodException ignored) {
                cur = cur.getSuperclass();
            }
        }
        return null;
    }

    private static Object getFieldValue(Object obj, String name) {
        if (obj == null) return null;
        Class<?> cur = obj.getClass();
        int guard = 0;
        while (cur != null && guard++ < 8) {
            try {
                Field f = cur.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(obj);
            } catch (Throwable ignored) {
                cur = cur.getSuperclass();
            }
        }
        return null;
    }

    /** 从 OCRRes.OCRResult 反射读取 paragraphs → lines（line_text / line_confidence / location.box）。 */
    private static String ocrResultToJson(Object result, StringBuilder diag) throws Exception {
        JSONArray lines = new JSONArray();
        StringBuilder total = new StringBuilder();
        Object paragraphs = getFieldValue(result, "paragraphs");
        if (paragraphs != null && paragraphs.getClass().isArray()) {
            int plen = Array.getLength(paragraphs);
            for (int i = 0; i < plen; i++) {
                Object paragraph = Array.get(paragraphs, i);
                Object lineArr = getFieldValue(paragraph, "lines");
                if (lineArr == null || !lineArr.getClass().isArray()) continue;
                int llen = Array.getLength(lineArr);
                for (int j = 0; j < llen; j++) {
                    Object line = Array.get(lineArr, j);
                    String text = asString(getFieldValue(line, "line_text"));
                    if (text.trim().isEmpty()) continue;
                    float conf = asFloat(getFieldValue(line, "line_confidence"), 0.9f);
                    int l = 0, t = 0, r = 0, b = 0;
                    Object loc = getFieldValue(line, "location");
                    if (loc != null) {
                        Object box = getFieldValue(loc, "box");
                        if (box instanceof float[]) {
                            int[] rect = boxFloatsToAabb((float[]) box);
                            l = rect[0];
                            t = rect[1];
                            r = rect[2];
                            b = rect[3];
                        }
                    }
                    JSONObject o = new JSONObject();
                    o.put("text", text);
                    o.put("l", l);
                    o.put("t", t);
                    o.put("r", r);
                    o.put("b", b);
                    o.put("c", (double) conf);
                    lines.put(o);
                    if (total.length() > 0) total.append('\n');
                    total.append(text.trim());
                }
            }
        }
        if (lines.length() == 0) {
            String tt = asString(getFieldValue(result, "total_text"));
            if (tt.trim().isEmpty()) {
                diag.append("OCRResult empty\n");
                return null;
            }
            for (String raw : tt.split("\\r?\\n")) {
                String line = raw.trim();
                if (line.isEmpty()) continue;
                JSONObject o = new JSONObject();
                o.put("text", line);
                o.put("l", 0);
                o.put("t", 0);
                o.put("r", 0);
                o.put("b", 0);
                o.put("c", 0.9d);
                lines.put(o);
                if (total.length() > 0) total.append('\n');
                total.append(line);
            }
        }
        if (lines.length() == 0) {
            diag.append("OCRResult lines=0\n");
            return null;
        }
        JSONObject root = new JSONObject();
        root.put("ok", true);
        root.put("engine", "hyperai");
        root.put("text", total.toString());
        root.put("lines", lines);
        diag.append("vision lines=").append(lines.length())
                .append(" textLen=").append(total.length()).append('\n');
        AicrHook.logDiag("OCR result: lines=" + lines.length() + " textLen=" + total.length());
        return root.toString();
    }

    /**
     * 将 location.box 转为整数 AABB：兼容 4 浮点 [l,t,r,b] 与 8 浮点四角多边形 [x1,y1..x4,y4]。
     */
    private static int[] boxFloatsToAabb(float[] f) {
        if (f == null || f.length < 4) return new int[]{0, 0, 0, 0};
        if (f.length >= 8) {
            float minX = Float.POSITIVE_INFINITY, minY = Float.POSITIVE_INFINITY;
            float maxX = Float.NEGATIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY;
            for (int k = 0; k + 1 < 8; k += 2) {
                float x = f[k];
                float y = f[k + 1];
                if (!Float.isFinite(x) || !Float.isFinite(y)) continue;
                if (x < minX) minX = x;
                if (y < minY) minY = y;
                if (x > maxX) maxX = x;
                if (y > maxY) maxY = y;
            }
            if (maxX > minX && maxY > minY) {
                return new int[]{Math.round(minX), Math.round(minY), Math.round(maxX), Math.round(maxY)};
            }
        }
        float x0 = f[0], y0 = f[1], x1 = f[2], y1 = f[3];
        if (!Float.isFinite(x0) || !Float.isFinite(y0) || !Float.isFinite(x1) || !Float.isFinite(y1)) {
            return new int[]{0, 0, 0, 0};
        }
        return new int[]{
                Math.round(Math.min(x0, x1)),
                Math.round(Math.min(y0, y1)),
                Math.round(Math.max(x0, x1)),
                Math.round(Math.max(y0, y1))
        };
    }

    private static String asString(Object v) {
        return v instanceof CharSequence ? v.toString() : "";
    }

    private static float asFloat(Object v, float def) {
        if (v instanceof Number) return ((Number) v).floatValue();
        return def;
    }

    private static void collectCandidates(Object target, List<Candidate> out, Set<Method> seen,
                                          StringBuilder diag) {
        Class<?> cls = target.getClass();
        diag.append("target=").append(cls.getName()).append('\n');
        List<Method> all = new ArrayList<>();
        for (Method m : cls.getMethods()) all.add(m);
        Class<?> cur = cls;
        int guard = 0;
        while (cur != null && guard++ < 8) {
            for (Method m : cur.getDeclaredMethods()) all.add(m);
            cur = cur.getSuperclass();
        }
        for (Method m : all) {
            if (!seen.add(m)) continue;
            if (Modifier.isAbstract(m.getModifiers())) continue;
            if (m.getDeclaringClass() == Object.class) continue;
            diag.append("  ").append(m.getName()).append('(');
            Class<?>[] pt = m.getParameterTypes();
            for (int i = 0; i < pt.length; i++) {
                if (i > 0) diag.append(',');
                diag.append(pt[i].getSimpleName());
            }
            diag.append(")->").append(m.getReturnType().getSimpleName()).append('\n');

            String name = m.getName();
            if (!OCR_NAME.matcher(name).find()) continue;
            if (pt.length < 1 || pt.length > 8) continue;
            boolean hasBitmap = false;
            boolean hasCallback = false;
            for (Class<?> p : pt) {
                if (p == Bitmap.class) hasBitmap = true;
                if (p.isInterface()) hasCallback = true;
            }
            if (!hasBitmap && !hasCallback) continue;
            int score = 0;
            if (hasBitmap) score += 40;
            String lower = name.toLowerCase();
            if (lower.contains("ocr") || lower.contains("text")) score += 30;
            if (lower.contains("recogni") || lower.contains("detect") || lower.contains("vision")) score += 20;
            if (m.getReturnType() == void.class) score += 5;
            out.add(new Candidate(target, m, score));
        }
    }

    private static String invokeCandidate(Candidate c, Bitmap bitmap, StringBuilder diag) {
        Method m = c.method;
        try {
            m.setAccessible(true);
            Class<?>[] pt = m.getParameterTypes();
            Object[] args = new Object[pt.length];
            Collector collector = new Collector();
            for (int i = 0; i < pt.length; i++) {
                args[i] = buildArg(pt[i], bitmap, collector);
            }
            diag.append("try ").append(m.getName()).append('\n');
            Object ret = m.invoke(c.target, args);
            StringBuilder out = new StringBuilder();
            if (ret != null) collectValues(ret, 0, out, newIdentitySet());
            if (collector.invoked.get()) {
                collector.latch.await(CALLBACK_TIMEOUT_MS, TimeUnit.MILLISECONDS);
                out.append(collector.texts);
            } else if (m.getReturnType() == void.class) {
                collector.latch.await(CALLBACK_TIMEOUT_MS, TimeUnit.MILLISECONDS);
                out.append(collector.texts);
            }
            String text = out.toString().trim();
            diag.append("  -> chars=").append(text.length()).append('\n');
            return text.isEmpty() ? null : text;
        } catch (Throwable t) {
            diag.append("  -> ").append(m.getName()).append(" failed: ")
                    .append(t.getClass().getSimpleName()).append(' ').append(t.getMessage()).append('\n');
            return null;
        }
    }

    private static Object buildArg(Class<?> type, Bitmap bitmap, Collector collector) {
        if (type == Bitmap.class) return bitmap;
        if (type == String.class) return "";
        if (type == byte[].class) return null;
        if (type.isInterface()) {
            return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                    new InvocationHandler() {
                        @Override
                        public Object invoke(Object proxy, Method method, Object[] args) {
                            if (method.getDeclaringClass() == Object.class) {
                                String n = method.getName();
                                if ("toString".equals(n)) return "BudgetAppHyperAiCallback";
                                if ("hashCode".equals(n)) return System.identityHashCode(proxy);
                                if ("equals".equals(n)) return proxy == (args != null && args.length > 0 ? args[0] : null);
                                return null;
                            }
                            collector.onCallback(args);
                            return defaultValue(method.getReturnType());
                        }
                    });
        }
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type == boolean.class) return Boolean.FALSE;
        if (type == float.class) return 0f;
        if (type == double.class) return 0d;
        if (type == short.class) return (short) 0;
        if (type == byte.class) return (byte) 0;
        if (type == char.class) return '\0';
        return null;
    }

    private static Object defaultValue(Class<?> type) {
        if (type == boolean.class) return Boolean.FALSE;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type == float.class) return 0f;
        if (type == double.class) return 0d;
        if (type == short.class) return (short) 0;
        if (type == byte.class) return (byte) 0;
        if (type == char.class) return '\0';
        return null;
    }

    private static Set<Object> newIdentitySet() {
        return Collections.newSetFromMap(new IdentityHashMap<Object, Boolean>());
    }

    private static void collectValues(Object value, int depth, StringBuilder out, Set<Object> seen) {
        if (value == null || depth > 4) return;
        if (value instanceof CharSequence) {
            String s = value.toString().trim();
            if (!s.isEmpty()) {
                if (out.length() > 0 && out.charAt(out.length() - 1) != '\n') out.append('\n');
                out.append(s).append('\n');
            }
            return;
        }
        if (value instanceof byte[] || value instanceof char[]) return;
        if (!seen.add(value)) return;
        if (value.getClass().isArray()) {
            int len = Array.getLength(value);
            for (int i = 0; i < len; i++) collectValues(Array.get(value, i), depth + 1, out, seen);
            return;
        }
        if (value instanceof Collection) {
            for (Object item : (Collection<?>) value) collectValues(item, depth + 1, out, seen);
            return;
        }
        if (value instanceof Map) {
            for (Object item : ((Map<?, ?>) value).values()) collectValues(item, depth + 1, out, seen);
            return;
        }
        if (value instanceof Bundle) {
            Bundle b = (Bundle) value;
            for (String key : b.keySet()) {
                try {
                    collectValues(b.get(key), depth + 1, out, seen);
                } catch (Throwable ignored) {
                }
            }
            return;
        }
        String clsName = value.getClass().getName();
        if (!clsName.startsWith("com.xiaomi.")) return;
        // 对系统返回的数据对象，尝试读取无参 getter / 字段
        for (Method m : value.getClass().getMethods()) {
            if (m.getParameterTypes().length != 0) continue;
            String n = m.getName();
            if (!(n.startsWith("get") || n.startsWith("is"))) continue;
            Class<?> rt = m.getReturnType();
            boolean interesting = rt == String.class || CharSequence.class.isAssignableFrom(rt)
                    || rt.isArray() || Collection.class.isAssignableFrom(rt)
                    || Map.class.isAssignableFrom(rt) || rt.isPrimitive()
                    || rt.getName().startsWith("com.xiaomi.");
            if (!interesting) continue;
            try {
                Object v = m.invoke(value);
                if (v instanceof String || v instanceof CharSequence) {
                    collectValues(v, depth + 1, out, seen);
                } else if (v != null && !rt.isPrimitive()) {
                    collectValues(v, depth + 1, out, seen);
                }
            } catch (Throwable ignored) {
            }
        }
        // 兜底：读取 public 字段
        for (Field f : value.getClass().getFields()) {
            try {
                Object v = f.get(value);
                if (v instanceof CharSequence) collectValues(v, depth + 1, out, seen);
            } catch (Throwable ignored) {
            }
        }
    }

    private static String successJson(String text) throws Exception {
        JSONObject root = new JSONObject();
        root.put("ok", true);
        root.put("engine", "hyperai");
        root.put("text", text);
        JSONArray lines = new JSONArray();
        for (String raw : text.split("\\r?\\n")) {
            String line = raw.trim();
            if (line.isEmpty()) continue;
            JSONObject o = new JSONObject();
            o.put("text", line);
            o.put("l", 0);
            o.put("t", 0);
            o.put("r", 0);
            o.put("b", 0);
            o.put("c", 0.9d);
            lines.put(o);
        }
        root.put("lines", lines);
        return root.toString();
    }

    private static String errorJson(String message) {
        try {
            JSONObject root = new JSONObject();
            root.put("ok", false);
            root.put("error", message == null ? "" : message);
            return root.toString();
        } catch (Throwable t) {
            return "{\"ok\":false,\"error\":\"json\"}";
        }
    }

    private static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max);
    }

    private static final class Candidate {
        final Object target;
        final Method method;
        final int score;

        Candidate(Object target, Method method, int score) {
            this.target = target;
            this.method = method;
            this.score = score;
        }
    }

    private static final class Collector {
        final StringBuilder texts = new StringBuilder();
        final CountDownLatch latch = new CountDownLatch(1);
        final AtomicBoolean invoked = new AtomicBoolean(false);

        void onCallback(Object[] args) {
            invoked.set(true);
            if (args == null) return;
            Set<Object> seen = newIdentitySet();
            for (Object arg : args) {
                collectValues(arg, 0, texts, seen);
            }
            latch.countDown();
        }
    }
}
