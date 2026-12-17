package com.example.budgetapp.metrics;

/**
 * 度量事件的纯 Java 编解码，供存储层与 JVM 单测共用。
 * 字段分隔符为 {@code |}，逐字段转义：反斜杠 → {@code \\}，竖线 → {@code \u007c}，换行 → {@code \u000a}。
 */
public final class MetricCodec {
    private MetricCodec() {}

    public static String encode(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\\': sb.append("\\\\"); break;
                case '|': sb.append("\\u007c"); break;
                case '\n': sb.append("\\u000a"); break;
                case '\r': break;
                default: sb.append(c);
            }
        }
        return sb.toString();
    }

    public static String decode(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char n = s.charAt(i + 1);
                if (n == '\\') { sb.append('\\'); i++; continue; }
                if (n == 'u' && i + 5 < s.length()) {
                    String hex = s.substring(i + 2, i + 6);
                    if ("007c".equalsIgnoreCase(hex)) { sb.append('|'); i += 5; continue; }
                    if ("000a".equalsIgnoreCase(hex)) { sb.append('\n'); i += 5; continue; }
                }
                sb.append(c);
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /** 按非转义的竖线拆分一行事件字段。 */
    public static String[] splitFields(String line) {
        if (line == null) return new String[0];
        java.util.List<String> out = new java.util.ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '\\' && i + 1 < line.length()) {
                char n = line.charAt(i + 1);
                if (n == '\\' || n == 'u') {
                    cur.append(c).append(n);
                    i++;
                    if (n == 'u' && i + 4 < line.length()) {
                        cur.append(line, i + 1, i + 5);
                        i += 4;
                    }
                    continue;
                }
            }
            if (c == '|') {
                out.add(cur.toString());
                cur.setLength(0);
            } else {
                cur.append(c);
            }
        }
        out.add(cur.toString());
        return out.toArray(new String[0]);
    }
}
