package in.vaanikey.ime;

import android.graphics.Color;

/**
 * Accessible color palettes including Light, True Dark (OLED), and High-Contrast Yellow/Black.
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

    public static ThemePalette forName(String name) {
        if ("DARK".equalsIgnoreCase(name)) {
            return new ThemePalette(
                    Color.parseColor("#11161A"), // rootBg
                    Color.parseColor("#192228"), // toolbarBg
                    Color.parseColor("#24313A"), // keyBg
                    Color.parseColor("#354956"), // keyPressedBg
                    Color.parseColor("#33444F"), // keyBorder
                    Color.parseColor("#38BDF8"), // focusBorder
                    Color.parseColor("#F1F5F9"), // keyText
                    Color.parseColor("#1B262E"), // specialKeyBg
                    Color.parseColor("#CBD5E1"), // specialKeyText
                    Color.parseColor("#0E7490"), // accentBg
                    Color.parseColor("#FFFFFF"), // accentText
                    Color.parseColor("#DC2626"), // micActiveBg
                    Color.parseColor("#FFFFFF"), // micActiveText
                    Color.parseColor("#24313A"), // chipBg
                    Color.parseColor("#0E7490"), // chipSelectedBg
                    Color.parseColor("#E2E8F0"), // chipText
                    Color.parseColor("#FFFFFF"), // chipSelectedText
                    Color.parseColor("#94A3B8"), // secondaryText
                    Color.parseColor("#2C3B45"), // meterTrack
                    Color.parseColor("#FBBF24")  // meterFill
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
        // Default: Crisp Light Theme
        return new ThemePalette(
                Color.parseColor("#E6ECEF"), // rootBg
                Color.parseColor("#DCE4E8"), // toolbarBg
                Color.parseColor("#FFFFFF"), // keyBg
                Color.parseColor("#CFE0E6"), // keyPressedBg
                Color.parseColor("#C2CFD6"), // keyBorder
                Color.parseColor("#0F5C6E"), // focusBorder
                Color.parseColor("#122026"), // keyText
                Color.parseColor("#CFD9DF"), // specialKeyBg
                Color.parseColor("#122026"), // specialKeyText
                Color.parseColor("#0F5C6E"), // accentBg
                Color.parseColor("#FFFFFF"), // accentText
                Color.parseColor("#C62828"), // micActiveBg
                Color.parseColor("#FFFFFF"), // micActiveText
                Color.parseColor("#FFFFFF"), // chipBg
                Color.parseColor("#0F5C6E"), // chipSelectedBg
                Color.parseColor("#122026"), // chipText
                Color.parseColor("#FFFFFF"), // chipSelectedText
                Color.parseColor("#475C66"), // secondaryText
                Color.parseColor("#C2CFD6"), // meterTrack
                Color.parseColor("#D97706")  // meterFill
        );
    }
}
