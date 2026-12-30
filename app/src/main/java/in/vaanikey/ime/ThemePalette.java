package in.vaanikey.ime;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.os.Build;

/**
 * Gboard-style Material 3 / Material You color palettes:
 * - SYSTEM_DYNAMIC: Extracts live wallpaper tonal tokens on Android 12+ (API 31+)
 *   and follows system Day/Night automatically.
 * - LIGHT: Crisp Google Material 3 light palette.
 * - DARK: OLED-friendly Material 3 dark palette.
 * - HIGH_CONTRAST: Yellow on pure black for low-vision accessibility.
 */
public final class ThemePalette {

    public final int rootBg;
    public final int toolbarBg;
    public final int keyBg;
    public final int keyPressedBg;
    public final int keyBorder;
    public final int focusBorder;
    public final int keyText;
    public final int specialKeyBg;
    public final int specialKeyText;
    public final int accentBg;
    public final int accentText;
    public final int micActiveBg;
    public final int micActiveText;
    public final int chipBg;
    public final int chipSelectedBg;
    public final int chipText;
    public final int chipSelectedText;
    public final int secondaryText;
    public final int meterTrack;
    public final int meterFill;

    private ThemePalette(
            int rootBg, int toolbarBg,
            int keyBg, int keyPressedBg, int keyBorder, int focusBorder, int keyText,
            int specialKeyBg, int specialKeyText,
            int accentBg, int accentText,
            int micActiveBg, int micActiveText,
            int chipBg, int chipSelectedBg, int chipText, int chipSelectedText,
            int secondaryText, int meterTrack, int meterFill) {
        this.rootBg = rootBg;
        this.toolbarBg = toolbarBg;
        this.keyBg = keyBg;
        this.keyPressedBg = keyPressedBg;
        this.keyBorder = keyBorder;
        this.focusBorder = focusBorder;
        this.keyText = keyText;
        this.specialKeyBg = specialKeyBg;
        this.specialKeyText = specialKeyText;
        this.accentBg = accentBg;
        this.accentText = accentText;
        this.micActiveBg = micActiveBg;
        this.micActiveText = micActiveText;
        this.chipBg = chipBg;
        this.chipSelectedBg = chipSelectedBg;
        this.chipText = chipText;
        this.chipSelectedText = chipSelectedText;
        this.secondaryText = secondaryText;
        this.meterTrack = meterTrack;
        this.meterFill = meterFill;
    }

    public static boolean isDarkMode(Context ctx) {
        if (ctx == null) return false;
        int night = ctx.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return night == Configuration.UI_MODE_NIGHT_YES;
    }

    public static ThemePalette forContext(Context ctx, String name) {
        if ("SYSTEM_DYNAMIC".equalsIgnoreCase(name) || "DYNAMIC".equalsIgnoreCase(name)) {
            boolean dark = isDarkMode(ctx);
            if (ctx != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                try {
                    if (dark) {
                        int rootBg = ctx.getColor(android.R.color.system_neutral1_900);
                        int toolbarBg = ctx.getColor(android.R.color.system_neutral1_800);
                        int keyBg = ctx.getColor(android.R.color.system_neutral2_800);
                        int keyPressed = ctx.getColor(android.R.color.system_accent1_700);
                        int keyBorder = ctx.getColor(android.R.color.system_neutral2_700);
                        int accent = ctx.getColor(android.R.color.system_accent1_200);
                        int accentText = ctx.getColor(android.R.color.system_accent1_900);
                        int keyText = ctx.getColor(android.R.color.system_neutral1_50);
                        int specialBg = ctx.getColor(android.R.color.system_neutral2_700);
                        int specialText = ctx.getColor(android.R.color.system_neutral1_100);
                        int chipSelected = ctx.getColor(android.R.color.system_accent1_700);
                        int secondary = ctx.getColor(android.R.color.system_neutral2_300);
                        return new ThemePalette(
                                rootBg, toolbarBg,
                                keyBg, keyPressed, keyBorder, accent, keyText,
                                specialBg, specialText,
                                accent, accentText,
                                Color.parseColor("#B3261E"), Color.WHITE,
                                keyBg, chipSelected, keyText, Color.WHITE,
                                secondary, keyBorder, accent
                        );
                    } else {
                        int rootBg = ctx.getColor(android.R.color.system_neutral2_100);
                        int toolbarBg = ctx.getColor(android.R.color.system_neutral2_50);
                        int keyBg = Color.WHITE;
                        int keyPressed = ctx.getColor(android.R.color.system_accent1_100);
                        int keyBorder = ctx.getColor(android.R.color.system_neutral2_200);
                        int accent = ctx.getColor(android.R.color.system_accent1_600);
                        int keyText = ctx.getColor(android.R.color.system_neutral1_900);
                        int specialBg = ctx.getColor(android.R.color.system_accent2_100);
                        int specialText = ctx.getColor(android.R.color.system_neutral1_900);
                        int secondary = ctx.getColor(android.R.color.system_neutral2_600);
                        return new ThemePalette(
                                rootBg, toolbarBg,
                                keyBg, keyPressed, keyBorder, accent, keyText,
                                specialBg, specialText,
                                accent, Color.WHITE,
                                Color.parseColor("#B3261E"), Color.WHITE,
                                keyBg, accent, keyText, Color.WHITE,
                                secondary, keyBorder, accent
                        );
                    }
                } catch (RuntimeException ignored) {
                    // Fall through to clean Material 3 defaults
                }
            }
            return forName(dark ? "DARK" : "LIGHT");
        }
        return forName(name);
    }

    public static ThemePalette forName(String name) {
        if ("DARK".equalsIgnoreCase(name)) {
            return new ThemePalette(
                    Color.parseColor("#131314"), // rootBg (Gboard dark surface)
                    Color.parseColor("#1E1F20"), // toolbarBg
                    Color.parseColor("#2B2D30"), // keyBg
                    Color.parseColor("#3C4043"), // keyPressedBg
                    Color.parseColor("#3C4043"), // keyBorder
                    Color.parseColor("#A8C7FA"), // focusBorder (M3 blue)
                    Color.parseColor("#E3E3E3"), // keyText
                    Color.parseColor("#1F2A38"), // specialKeyBg
                    Color.parseColor("#C2E7FF"), // specialKeyText
                    Color.parseColor("#A8C7FA"), // accentBg
                    Color.parseColor("#062E6F"), // accentText
                    Color.parseColor("#F2B8B5"), // micActiveBg
                    Color.parseColor("#601410"), // micActiveText
                    Color.parseColor("#2B2D30"), // chipBg
                    Color.parseColor("#004A77"), // chipSelectedBg
                    Color.parseColor("#E3E3E3"), // chipText
                    Color.parseColor("#C2E7FF"), // chipSelectedText
                    Color.parseColor("#9AA0A6"), // secondaryText
                    Color.parseColor("#3C4043"), // meterTrack
                    Color.parseColor("#A8C7FA")  // meterFill
            );
        }
        if ("HIGH_CONTRAST".equalsIgnoreCase(name)) {
            return new ThemePalette(
                    Color.parseColor("#000000"), // rootBg
                    Color.parseColor("#0A0A0A"), // toolbarBg
                    Color.parseColor("#000000"), // keyBg
                    Color.parseColor("#333300"), // keyPressedBg
                    Color.parseColor("#FFD600"), // keyBorder
                    Color.parseColor("#00E5FF"), // focusBorder
                    Color.parseColor("#FFFFFF"), // keyText
                    Color.parseColor("#1A1A00"), // specialKeyBg
                    Color.parseColor("#FFD600"), // specialKeyText
                    Color.parseColor("#FFD600"), // accentBg
                    Color.parseColor("#000000"), // accentText
                    Color.parseColor("#FF1744"), // micActiveBg
                    Color.parseColor("#FFFFFF"), // micActiveText
                    Color.parseColor("#000000"), // chipBg
                    Color.parseColor("#FFD600"), // chipSelectedBg
                    Color.parseColor("#FFD600"), // chipText
                    Color.parseColor("#000000"), // chipSelectedText
                    Color.parseColor("#FFE57F"), // secondaryText
                    Color.parseColor("#333333"), // meterTrack
                    Color.parseColor("#FFD600")  // meterFill
            );
        }
        // Default: Gboard Material 3 Light Theme
        return new ThemePalette(
                Color.parseColor("#EBEEF3"), // rootBg
                Color.parseColor("#F4F6FA"), // toolbarBg
                Color.parseColor("#FFFFFF"), // keyBg
                Color.parseColor("#D3E3FD"), // keyPressedBg
                Color.parseColor("#CFD5DF"), // keyBorder
                Color.parseColor("#1A73E8"), // focusBorder
                Color.parseColor("#1F1F1F"), // keyText
                Color.parseColor("#D3E3FD"), // specialKeyBg
                Color.parseColor("#041E49"), // specialKeyText
                Color.parseColor("#1A73E8"), // accentBg
                Color.parseColor("#FFFFFF"), // accentText
                Color.parseColor("#B3261E"), // micActiveBg
                Color.parseColor("#FFFFFF"), // micActiveText
                Color.parseColor("#FFFFFF"), // chipBg
                Color.parseColor("#1A73E8"), // chipSelectedBg
                Color.parseColor("#1F1F1F"), // chipText
                Color.parseColor("#FFFFFF"), // chipSelectedText
                Color.parseColor("#5F6368"), // secondaryText
                Color.parseColor("#CFD5DF"), // meterTrack
                Color.parseColor("#1A73E8")  // meterFill
        );
    }
}
