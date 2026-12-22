package com.example.budgetapp.ai;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * 按 OCR 行框坐标重建页面阅读顺序。
 *
 * <p>ML Kit 中文 OCR 在「左列标签 + 右列数值」的账单详情页（如银行 App 的交易详情）
 * 会把左右两列拆成不同 TextBlock，直接拼接 {@code Text.getText()} 时整列标签在前、
 * 整列数值在后，导致「交易对象」「交易金额」等标签和对应的值完全错位，
 * 下游的「标签 → 值」配对与金额/商户提取全部失效。</p>
 *
 * <p>这里用每行的位图坐标做版面重建：纵向重叠的行合并为同一视觉行，
 * 行内按横坐标从左到右用空格拼接，行间从上到下排列，还原成
 * {@code 交易对象 云浮市伊顿实验学校} 这类可被规则解析的文本。</p>
 */
public final class OcrLayoutReconstructor {

    private OcrLayoutReconstructor() {
    }

    /** 一行视觉行：包含同一水平带上的若干 OCR 行框。 */
    private static final class Row {
        final List<OcrLineBox> boxes = new ArrayList<>();
        int top;
        int bottom;

        Row(OcrLineBox first) {
            boxes.add(first);
            top = first.top;
            bottom = first.bottom;
        }

        void add(OcrLineBox box) {
            boxes.add(box);
            if (box.top < top) top = box.top;
            if (box.bottom > bottom) bottom = box.bottom;
        }

        int centerY() {
            return (top + bottom) / 2;
        }

        int height() {
            return Math.max(1, bottom - top);
        }
    }

    /**
     * 将带坐标的 OCR 行重建为按视觉行（从上到下、从左到右）排列的纯文本。
     * 无有效坐标的行按原顺序附在末尾，避免丢字。
     */
    public static String reconstructText(List<OcrLineBox> boxes) {
        if (boxes == null || boxes.isEmpty()) return "";
        List<OcrLineBox> positioned = new ArrayList<>();
        List<String> unpositioned = new ArrayList<>();
        for (OcrLineBox box : boxes) {
            if (box == null || box.text == null || box.text.trim().isEmpty()) continue;
            if (box.right > box.left && box.bottom > box.top) {
                positioned.add(box);
            } else {
                unpositioned.add(box.text.trim());
            }
        }
        if (positioned.isEmpty()) return joinLines(unpositioned);

        Collections.sort(positioned, new Comparator<OcrLineBox>() {
            @Override
            public int compare(OcrLineBox a, OcrLineBox b) {
                int byTop = Integer.compare(a.top, b.top);
                return byTop != 0 ? byTop : Integer.compare(a.left, b.left);
            }
        });

        List<Row> rows = new ArrayList<>();
        for (OcrLineBox box : positioned) {
            Row best = null;
            int bestDist = Integer.MAX_VALUE;
            int boxHeight = Math.max(1, box.bottom - box.top);
            int boxCenter = (box.top + box.bottom) / 2;
            for (Row row : rows) {
                int overlap = Math.min(row.bottom, box.bottom) - Math.max(row.top, box.top);
                int minHeight = Math.min(row.height(), boxHeight);
                boolean sameLine = overlap >= minHeight / 2
                        || Math.abs(row.centerY() - boxCenter) <= Math.max(row.height(), boxHeight) / 2;
                if (!sameLine) continue;
                int dist = Math.abs(row.centerY() - boxCenter);
                if (dist < bestDist) {
                    bestDist = dist;
                    best = row;
                }
            }
            if (best == null) rows.add(new Row(box));
            else best.add(box);
        }

        Collections.sort(rows, new Comparator<Row>() {
            @Override
            public int compare(Row a, Row b) {
                return Integer.compare(a.top, b.top);
            }
        });

        List<String> lines = new ArrayList<>();
        for (Row row : rows) {
            Collections.sort(row.boxes, new Comparator<OcrLineBox>() {
                @Override
                public int compare(OcrLineBox a, OcrLineBox b) {
                    return Integer.compare(a.left, b.left);
                }
            });
            StringBuilder sb = new StringBuilder();
            for (OcrLineBox box : row.boxes) {
                String t = box.text.trim();
                if (t.isEmpty()) continue;
                if (sb.length() > 0) sb.append(' ');
                sb.append(t);
            }
            if (sb.length() > 0) lines.add(sb.toString());
        }
        lines.addAll(unpositioned);
        return joinLines(lines);
    }

    private static String joinLines(List<String> lines) {
        StringBuilder sb = new StringBuilder();
        for (String line : lines) {
            if (line == null || line.trim().isEmpty()) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(line.trim());
        }
        return sb.toString();
    }
}