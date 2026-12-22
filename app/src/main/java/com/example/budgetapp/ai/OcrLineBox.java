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
    /** 该行识别置信度（0~1）；旧 ML Kit 路径没有逐行置信度时保持 1.0。 */
    public final float confidence;

    public OcrLineBox(String text, int left, int top, int right, int bottom) {
        this(text, left, top, right, bottom, 1.0f);
    }

    public OcrLineBox(String text, int left, int top, int right, int bottom, float confidence) {
        this.text = text == null ? "" : text;
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
        this.confidence = confidence;
    }
}