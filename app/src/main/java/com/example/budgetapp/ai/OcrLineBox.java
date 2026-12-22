package com.example.budgetapp.ai;

/**
 * 一行 OCR 文本及其在 OCR 位图中的外接矩形（px）。
 */
public class OcrLineBox {
    public final String text;
    public final int left;
    public final int top;
    public final int right;
    public final int bottom;

    public OcrLineBox(String text, int left, int top, int right, int bottom) {
        this.text = text == null ? "" : text;
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
    }
}
