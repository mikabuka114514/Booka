package com.example.budgetapp.util.autotrack;

import android.view.accessibility.AccessibilityWindowInfo;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * {@link AccessibilityRootSelector#getOverlayExclusionRects} 边界测试，
 * 以及多窗口遮挡筛选纯逻辑 {@link AccessibilityRootSelector#computeOverlayRects} 的单测。
 */
public class AccessibilityRootSelectorTest {

    @Test
    public void getOverlayExclusionRects_nullService_returnsEmpty() {
        assertTrue(AccessibilityRootSelector.getOverlayExclusionRects(null, "com.tencent.mm").isEmpty());
    }

    @Test
    public void getOverlayExclusionRects_nullOrEmptyPackage_returnsEmpty() {
        assertTrue(AccessibilityRootSelector.getOverlayExclusionRects(null, null).isEmpty());
        assertTrue(AccessibilityRootSelector.getOverlayExclusionRects(null, "").isEmpty());
    }

    @Test
    public void computeOverlayRects_noTargetWindow_returnsEmpty() {
        List<AccessibilityRootSelector.WindowSnapshot> windows = Arrays.asList(
                new AccessibilityRootSelector.WindowSnapshot(1, false, 0, 0, 100, 100),
                new AccessibilityRootSelector.WindowSnapshot(2, false, 0, 0, 100, 50));
        assertTrue(AccessibilityRootSelector.computeOverlayRects(windows).isEmpty());
    }

    @Test
    public void computeOverlayRects_onlyWindowsAboveTargetLayerAreExcluded() {
        List<AccessibilityRootSelector.WindowSnapshot> windows = Arrays.asList(
                // 目标应用主窗口 layer=5
                new AccessibilityRootSelector.WindowSnapshot(5, true, 0, 0, 1080, 2400),
                // 低于目标窗口的系统栏不算遮挡
                new AccessibilityRootSelector.WindowSnapshot(3, false, 0, 0, 1080, 80),
                // 同包名的上层弹窗（layer=6）抬高了参考层，本身不算遮挡
                new AccessibilityRootSelector.WindowSnapshot(6, true, 0, 0, 1080, 2400),
                // 高于参考层 6 的其他应用悬浮条 → 遮挡
                new AccessibilityRootSelector.WindowSnapshot(8, false, 100, 200, 980, 320));
        List<int[]> rects = AccessibilityRootSelector.computeOverlayRects(windows);
        assertEquals(1, rects.size());
        assertEquals(100, rects.get(0)[0]);
        assertEquals(200, rects.get(0)[1]);
        assertEquals(980, rects.get(0)[2]);
        assertEquals(320, rects.get(0)[3]);
    }

    @Test
    public void computeOverlayRects_multipleTargetWindowsUsesTopmostAsReference() {
        List<AccessibilityRootSelector.WindowSnapshot> windows = Arrays.asList(
                new AccessibilityRootSelector.WindowSnapshot(4, true, 0, 0, 1080, 2400),
                new AccessibilityRootSelector.WindowSnapshot(6, true, 0, 1000, 1080, 1400),
                // layer=5 在目标最高层 6 之下，不算遮挡
                new AccessibilityRootSelector.WindowSnapshot(5, false, 0, 0, 1080, 100),
                // layer=7 在目标最高层之上 → 遮挡
                new AccessibilityRootSelector.WindowSnapshot(7, false, 0, 0, 1080, 90));
        List<int[]> rects = AccessibilityRootSelector.computeOverlayRects(windows);
        assertEquals(1, rects.size());
        assertEquals(90, rects.get(0)[3]);
    }

    @Test
    public void computeOverlayRects_ignoresEmptyBoundsAndNullInput() {
        List<AccessibilityRootSelector.WindowSnapshot> windows = Arrays.asList(
                new AccessibilityRootSelector.WindowSnapshot(1, true, 0, 0, 1080, 2400),
                new AccessibilityRootSelector.WindowSnapshot(2, false, 10, 10, 10, 10),
                null);
        assertTrue(AccessibilityRootSelector.computeOverlayRects(windows).isEmpty());
        assertTrue(AccessibilityRootSelector.computeOverlayRects(Collections.emptyList()).isEmpty());
        assertTrue(AccessibilityRootSelector.computeOverlayRects(null).isEmpty());
    }

    @Test
    public void computeOverlayRectsForPrimaryApp_filtersFloatingWindowAboveMainApp() {
        List<AccessibilityRootSelector.WindowSnapshot> windows = Arrays.asList(
                // 支付宝账单详情：全屏主应用窗口
                new AccessibilityRootSelector.WindowSnapshot(5, "com.eg.android.AlipayGphone",
                        AccessibilityWindowInfo.TYPE_APPLICATION, true, 0, 0, 1440, 3200),
                // 闲鱼小窗：悬浮在支付宝之上的小面积应用窗口（「¥0.01 2人小刀价」来源）
                new AccessibilityRootSelector.WindowSnapshot(9, "com.taobao.idlefish",
                        AccessibilityWindowInfo.TYPE_APPLICATION, false, 980, 200, 1400, 860),
                // 状态栏：位于主应用之上
                new AccessibilityRootSelector.WindowSnapshot(12, "com.android.systemui",
                        AccessibilityWindowInfo.TYPE_SYSTEM, false, 0, 0, 1440, 110),
                // 导航栏：层级低于主应用，不算遮挡
                new AccessibilityRootSelector.WindowSnapshot(4, "com.android.systemui",
                        AccessibilityWindowInfo.TYPE_SYSTEM, false, 0, 3100, 1440, 3200));

        List<int[]> rects = AccessibilityRootSelector.computeOverlayRectsForPrimaryApp(
                windows, "io.github.poorka.booka");
        assertEquals(2, rects.size());
        assertEquals(980, rects.get(0)[0]);
        assertEquals(200, rects.get(0)[1]);
        assertEquals(1400, rects.get(0)[2]);
        assertEquals(860, rects.get(0)[3]);
        assertEquals(0, rects.get(1)[0]);
        assertEquals(0, rects.get(1)[1]);
        assertEquals(1440, rects.get(1)[2]);
        assertEquals(110, rects.get(1)[3]);
    }

    @Test
    public void computeOverlayRectsForPrimaryApp_selfWindowsAreNotPrimaryButStillOverlay() {
        List<AccessibilityRootSelector.WindowSnapshot> windows = Arrays.asList(
                new AccessibilityRootSelector.WindowSnapshot(5, "com.eg.android.AlipayGphone",
                        AccessibilityWindowInfo.TYPE_APPLICATION, true, 0, 0, 1440, 3200),
                // 本应用底部小把手：面积小，不能抢占主窗口，但仍作为遮挡剔除
                new AccessibilityRootSelector.WindowSnapshot(10, "io.github.poorka.booka",
                        AccessibilityWindowInfo.TYPE_APPLICATION, false, 1300, 2600, 1430, 3100));

        List<int[]> rects = AccessibilityRootSelector.computeOverlayRectsForPrimaryApp(
                windows, "io.github.poorka.booka");
        assertEquals(1, rects.size());
        assertEquals(1300, rects.get(0)[0]);
        assertEquals(2600, rects.get(0)[1]);
        assertEquals(1430, rects.get(0)[2]);
        assertEquals(3100, rects.get(0)[3]);
    }

    @Test
    public void computeOverlayRectsForPrimaryApp_withoutVisibleOtherAppReturnsEmpty() {
        List<AccessibilityRootSelector.WindowSnapshot> windows = Collections.singletonList(
                new AccessibilityRootSelector.WindowSnapshot(5, "io.github.poorka.booka",
                        AccessibilityWindowInfo.TYPE_APPLICATION, true, 0, 0, 1440, 3200));
        assertTrue(AccessibilityRootSelector.computeOverlayRectsForPrimaryApp(
                windows, "io.github.poorka.booka").isEmpty());
        assertTrue(AccessibilityRootSelector.computeOverlayRectsForPrimaryApp(null, null).isEmpty());
    }
}
