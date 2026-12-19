package com.example.budgetapp.ai;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** OcrScreenCropper 纯逻辑单测：状态栏裁剪高度换算与上限保护。 */
public class OcrScreenCropperTest {

    @Test
    public void typicalFullScreenScreenshot_cropsStatusBarHeight() {
        // 1080x2400 原尺寸截图，状态栏 110px
        assertEquals(110, OcrScreenCropper.resolveCropHeight(2400, 110, 2400));
    }

    @Test
    public void scaledScreenshot_scalesCropProportionally() {
        // 被缩放到 540x1200 的截图，裁剪高度按比例换算为 55px
        assertEquals(55, OcrScreenCropper.resolveCropHeight(1200, 110, 2400));
    }

    @Test
    public void longScreenshot_usesRawStatusBarHeight() {
        // 长截图高度超过屏幕，顶部状态栏仍是原始像素高度
        assertEquals(110, OcrScreenCropper.resolveCropHeight(8000, 110, 2400));
    }

    @Test
    public void smallOrCroppedImage_doesNotCrop() {
        assertEquals(0, OcrScreenCropper.resolveCropHeight(600, 110, 2400));
        assertEquals(0, OcrScreenCropper.resolveCropHeight(0, 110, 2400));
    }

    @Test
    public void unknownStatusBar_doesNotCrop() {
        assertEquals(0, OcrScreenCropper.resolveCropHeight(2400, 0, 2400));
    }

    @Test
    public void unknownScreenHeight_usesRawStatusBarHeight() {
        assertEquals(110, OcrScreenCropper.resolveCropHeight(2400, 110, 0));
    }

    @Test
    public void oversizedStatusBar_isCappedAtMaxRatio() {
        // 异常大的状态栏高度会被限制在图片高度的 8%（2400 * 0.08 = 192）
        assertEquals(192, OcrScreenCropper.resolveCropHeight(2400, 500, 2400));
        assertEquals(64, OcrScreenCropper.resolveCropHeight(800, 300, 800));
    }
}