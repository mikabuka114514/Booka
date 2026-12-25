package com.example.budgetapp.util;

import com.example.budgetapp.BackupData;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * 备份/CSV 中 SharedPreferences 配置项的安全编解码。
 *
 * <p>只处理明确的类型：Boolean / Integer / Float / Long / String / StringSet。
 * 绝不把 Set 序列化成 "[a, b]" 后又按 String 写回（否则后续 getStringSet 会抛 ClassCastException）；
 * 旧版错误写出的 HashSet 等未知类型在恢复时直接跳过，不污染现有配置。</p>
 */
public final class PrefItemCodec {

    public static final String TYPE_STRING_SET = "StringSet";

    private PrefItemCodec() {
    }

    /** 解码后的强类型值：Boolean / Integer / Float / Long / String / Set&lt;String&gt; 之一。 */
    public static final class Decoded {
        public final Object value;

        Decoded(Object value) {
            this.value = value;
        }
    }

    /** 与 SharedPreferences.Editor 同构的最小写入接口，便于纯 JVM 单测验证写入类型。 */
    public interface Writer {
        void putBoolean(String key, boolean value);

        void putInt(String key, int value);

        void putFloat(String key, float value);

        void putLong(String key, long value);

        void putString(String key, String value);

        void putStringSet(String key, Set<String> value);
    }

    public static BackupData.PrefItem fromValue(Object value) {
        if (value == null) return null;
        if (value instanceof Set<?>) {
            List<String> items = new ArrayList<>();
            for (Object o : (Set<?>) value) {
                if (o != null) items.add(String.valueOf(o));
            }
            Collections.sort(items);
            return new BackupData.PrefItem(items);
        }
        if (value instanceof Boolean || value instanceof Integer || value instanceof Float
                || value instanceof Long || value instanceof String) {
            return new BackupData.PrefItem(value.getClass().getSimpleName(), String.valueOf(value));
        }
        return null;
    }

    public static Map<String, BackupData.PrefItem> collectFromMap(
            Map<String, ?> entries, Predicate<String> sensitiveFilter) {
        Map<String, BackupData.PrefItem> out = new LinkedHashMap<>();
        if (entries == null) return out;
        for (Map.Entry<String, ?> entry : entries.entrySet()) {
            String key = entry.getKey();
            if (key == null || (sensitiveFilter != null && sensitiveFilter.test(key))) continue;
            BackupData.PrefItem item = fromValue(entry.getValue());
            if (item != null) out.put(key, item);
        }
        return out;
    }

    /** CSV 单元格里的值列文本：StringSet 用 JSON 数组字符串（不含换行，可被 CSV 引号转义安全承载）。 */
    public static String csvValueOf(BackupData.PrefItem item) {
        if (item == null) return "";
        if (TYPE_STRING_SET.equals(item.type)) {
            JSONArray arr = new JSONArray();
            if (item.stringSet != null) {
                for (String s : item.stringSet) {
                    if (s != null) arr.put(s);
                }
            }
            return arr.toString();
        }
        return item.value == null ? "" : item.value;
    }

    public static Decoded decode(BackupData.PrefItem item) {
        if (item == null) return null;
        return decode(item.type, item.value, item.stringSet);
    }

    /**
     * 统一解码入口。
     * JSON 备份里 stringSet 列表非空时直接用列表；CSV 导入时 stringSet 为 null，从 value 的 JSON 数组文本解析。
     */
    public static Decoded decode(String type, String value, List<String> stringSet) {
        if (type == null) return null;
        try {
            switch (type) {
                case TYPE_STRING_SET: {
                    Set<String> set = new LinkedHashSet<>();
                    if (stringSet != null) {
                        for (String s : stringSet) {
                            if (s != null) set.add(s);
                        }
                    } else {
                        if (value == null) return null;
                        String trimmed = value.trim();
                        if (!trimmed.startsWith("[")) return null;
                        JSONArray arr = new JSONArray(trimmed);
                        for (int i = 0; i < arr.length(); i++) {
                            Object o = arr.opt(i);
                            if (o instanceof String) set.add((String) o);
                        }
                    }
                    return new Decoded(Collections.unmodifiableSet(set));
                }
                case "Boolean":
                    if (value == null) return null;
                    if (!"true".equalsIgnoreCase(value) && !"false".equalsIgnoreCase(value)) return null;
                    return new Decoded(Boolean.parseBoolean(value));
                case "Integer":
                    return value == null ? null : new Decoded(Integer.parseInt(value.trim()));
                case "Float": {
                    if (value == null) return null;
                    float f = Float.parseFloat(value.trim());
                    return !Float.isNaN(f) && !Float.isInfinite(f) ? new Decoded(f) : null;
                }
                case "Long":
                    return value == null ? null : new Decoded(Long.parseLong(value.trim()));
                case "String":
                    return value == null ? null : new Decoded(value);
                default:
                    // 含旧版误序列化出的 HashSet / LinkedHashSet 等类型：安全跳过，绝不回退写成 String
                    return null;
            }
        } catch (Exception e) {
            return null;
        }
    }

    /** 把解码值按原类型写入；非法类型或空值返回 false。 */
    public static boolean writeTo(Writer writer, String key, Decoded decoded) {
        if (writer == null || key == null || key.isEmpty() || decoded == null || decoded.value == null) {
            return false;
        }
        Object v = decoded.value;
        if (v instanceof Boolean) {
            writer.putBoolean(key, (Boolean) v);
        } else if (v instanceof Integer) {
            writer.putInt(key, (Integer) v);
        } else if (v instanceof Float) {
            writer.putFloat(key, (Float) v);
        } else if (v instanceof Long) {
            writer.putLong(key, (Long) v);
        } else if (v instanceof String) {
            writer.putString(key, (String) v);
        } else if (v instanceof Set<?>) {
            Set<String> copy = new LinkedHashSet<>();
            for (Object o : (Set<?>) v) {
                if (o != null) copy.add(String.valueOf(o));
            }
            writer.putStringSet(key, copy);
        } else {
            return false;
        }
        return true;
    }
}
