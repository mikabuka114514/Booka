package com.example.budgetapp.util;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.PictureDrawable;
import android.view.View;
import android.widget.ImageView;

import androidx.annotation.Nullable;

import com.caverock.androidsvg.SVG;

public final class AssetIconHelper {
    public static final int ICON_SIZE_DP = 24;

    private AssetIconHelper() {}

    public static String normalizeSvg(@Nullable String rawSvg) {
        return rawSvg == null ? "" : rawSvg.trim();
    }

    /** 是否为内置预设图标（存储形如 preset:ic_asset_xianjin，与自定义 SVG 共用 svgIcon 字段）。 */
    public static boolean isPresetIcon(@Nullable String rawSvg) {
        return normalizeSvg(rawSvg).startsWith(AssetIconCatalog.PRESET_PREFIX);
    }

    @Nullable
    public static String presetKeyOf(@Nullable String rawSvg) {
        String normalized = normalizeSvg(rawSvg);
        if (!normalized.startsWith(AssetIconCatalog.PRESET_PREFIX)) {
            return null;
        }
        return normalized.substring(AssetIconCatalog.PRESET_PREFIX.length());
    }

    /** 把目录中的图标 key 编码为写入 AssetAccount.svgIcon 的预设值。 */
    public static String encodePresetIcon(@Nullable String key) {
        if (key == null || key.trim().isEmpty()) {
            return "";
        }
        return AssetIconCatalog.PRESET_PREFIX + key.trim();
    }

    /** 解析预设图标；自定义 SVG、空值或未知 key 返回 null。 */
    @Nullable
    public static AssetIconCatalog.IconOption findPreset(@Nullable String rawSvg) {
        String key = presetKeyOf(rawSvg);
        return key == null ? null : AssetIconCatalog.findByKey(key);
    }

    public static boolean hasSvgIcon(@Nullable String rawSvg) {
        String normalized = normalizeSvg(rawSvg);
        if (normalized.isEmpty()) {
            return false;
        }
        if (normalized.startsWith(AssetIconCatalog.PRESET_PREFIX)) {
            return AssetIconCatalog.isKnownKey(normalized.substring(AssetIconCatalog.PRESET_PREFIX.length()));
        }
        return true;
    }

    /** 按账户名称与类型（0资产 1负债 2借出 3理财 4分期）智能推荐预设图标值（形如 preset:ic_asset_xxx）。 */
    public static String suggestIcon(@Nullable String accountName, int accountType) {
        String key = AssetIconCatalog.suggestKeyForAccount(accountName, accountType);
        if (key == null || !AssetIconCatalog.isKnownKey(key)) {
            key = "ic_asset_yinhangka";
        }
        return encodePresetIcon(key);
    }

    /** 卡片展示用的有效图标：用户显式设置的图标优先，未设置时按账户名称/类型自动匹配预设图标。 */
    public static String effectiveIcon(@Nullable String rawSvg, @Nullable String accountName, int accountType) {
        if (hasSvgIcon(rawSvg)) {
            return normalizeSvg(rawSvg);
        }
        return suggestIcon(accountName, accountType);
    }

    /** 资产编辑页「账户图标」摘要文案。 */
    public static String describeIcon(@Nullable String rawSvg) {
        String normalized = normalizeSvg(rawSvg);
        if (normalized.isEmpty()) {
            return "未设置";
        }
        if (normalized.startsWith(AssetIconCatalog.PRESET_PREFIX)) {
            AssetIconCatalog.IconOption option = AssetIconCatalog.findByKey(
                    normalized.substring(AssetIconCatalog.PRESET_PREFIX.length()));
            return option == null ? "未设置" : "已选择：" + option.label;
        }
        return "已设置自定义 SVG 图标";
    }

    // 懒加载：纯字符串/目录相关方法可在 JVM 单元测试中直接调用，不触发 Android 类初始化。
    private static android.util.LruCache<String, android.graphics.Picture> sSvgPictureCache;

    private static android.util.LruCache<String, android.graphics.Picture> svgPictureCache() {
        if (sSvgPictureCache == null) {
            sSvgPictureCache = new android.util.LruCache<>(64);
        }
        return sSvgPictureCache;
    }

    @Nullable
    public static Drawable createSvgDrawable(Context context, @Nullable String rawSvg) {
        String normalized = normalizeSvg(rawSvg);
        if (normalized.isEmpty()) {
            return null;
        }
        if (normalized.startsWith(AssetIconCatalog.PRESET_PREFIX)) {
            AssetIconCatalog.IconOption option = AssetIconCatalog.findByKey(
                    normalized.substring(AssetIconCatalog.PRESET_PREFIX.length()));
            if (option == null) {
                return null;
            }
            try {
                Drawable drawable = context.getDrawable(option.iconRes);
                if (drawable == null) {
                    return null;
                }
                drawable = drawable.mutate();
                int sizePx = dpToPx(context, ICON_SIZE_DP);
                drawable.setBounds(0, 0, sizePx, sizePx);
                return drawable;
            } catch (Exception e) {
                return null;
            }
        }
        try {
            android.graphics.Picture picture = svgPictureCache().get(normalized);
            if (picture == null) {
                SVG svg = SVG.getFromString(normalized);
                picture = svg.renderToPicture();
                if (picture != null) {
                    svgPictureCache().put(normalized, picture);
                }
            }
            if (picture == null) {
                return null;
            }
            PictureDrawable drawable = new PictureDrawable(picture);
            int sizePx = dpToPx(context, ICON_SIZE_DP);
            drawable.setBounds(0, 0, sizePx, sizePx);
            return drawable;
        } catch (Exception e) {
            return null;
        }
    }

    public static boolean bindSvgIcon(ImageView imageView, @Nullable String rawSvg) {
        Drawable drawable = createSvgDrawable(imageView.getContext(), rawSvg);
        if (drawable == null) {
            imageView.setImageDrawable(null);
            imageView.setVisibility(View.GONE);
            return false;
        }
        // androidSVG 的 PictureDrawable 依赖软件图层；位图预设图标不需要，避免额外的软件绘制开销。
        imageView.setLayerType(isPresetIcon(rawSvg) ? View.LAYER_TYPE_NONE : View.LAYER_TYPE_SOFTWARE, null);
        imageView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        imageView.setImageDrawable(drawable);
        imageView.setVisibility(View.VISIBLE);
        return true;
    }

    private static int dpToPx(Context context, int dp) {
        return Math.round(dp * context.getResources().getDisplayMetrics().density);
    }
}
