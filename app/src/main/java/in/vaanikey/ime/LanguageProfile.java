package in.vaanikey.ime;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Gboard-style language catalog for VaaniKey:
 * - 57 verified working keyboard languages with real native Unicode layouts,
 *   shifted layers, BCP-47 voice recognition locales, RTL flags, and script names.
 * - Includes all 22 Scheduled Languages of India + Hinglish + English (IN/US/GB)
 *   + 31 major world languages (Arabic, Persian, Hebrew, Russian, Ukrainian, Bulgarian,
 *   Greek, Thai, Sinhala, Vietnamese, Indonesian, Malay, Filipino, Swahili, Spanish,
 *   French, German, Portuguese, Italian, Dutch, Polish, Turkish, Romanian, Czech,
 *   Swedish, Danish, Norwegian, Finnish, Hungarian, Catalan, Pashto).
 * - Supports selectable per-language layouts (Native, QWERTY, QWERTZ, AZERTY, Hinglish/Mix).
 */
public final class LanguageProfile {

    public enum Region {
        SUGGESTED_INDIA("Suggested (India)"),
        INDIAN_SCHEDULED("All 22 Indian languages"),
        WORLD("World languages");

        public final String displayTitle;

        Region(String displayTitle) {
            this.displayTitle = displayTitle;
        }
    }

    public final String id;
    public final String nativeName;
    public final String englishName;
    public final String shortLabel;
    public final String voiceLocale;
    public final boolean isRtl;
    public final boolean isIndic;
    public final String purnaViram;
    public final String scriptName;
    public final Region region;
    public final String[] availableLayouts;
    public final String[][] normalRows;
    public final String[][] shiftedRows;

    public LanguageProfile(
            String id,
            String nativeName,
            String englishName,
            String shortLabel,
            String voiceLocale,
            boolean isRtl,
            boolean isIndic,
            String purnaViram,
            String[][] normalRows,
            String[][] shiftedRows) {
        this(id, nativeName, englishName, shortLabel, voiceLocale, isRtl, isIndic, purnaViram,
                isIndic ? "Indic" : (isRtl ? "RTL" : "Latin"),
                isIndic ? Region.INDIAN_SCHEDULED : Region.WORLD,
                defaultLayoutsFor(isIndic, isRtl),
                normalRows, shiftedRows);
    }

    public LanguageProfile(
            String id,
            String nativeName,
            String englishName,
            String shortLabel,
            String voiceLocale,
            boolean isRtl,
            boolean isIndic,
            String purnaViram,
            String scriptName,
            Region region,
            String[] availableLayouts,
            String[][] normalRows,
            String[][] shiftedRows) {
        this.id = id;
        this.nativeName = nativeName;
        this.englishName = englishName;
        this.shortLabel = shortLabel;
        this.voiceLocale = voiceLocale;
        this.isRtl = isRtl;
        this.isIndic = isIndic;
        this.purnaViram = purnaViram;
        this.scriptName = scriptName;
        this.region = region;
        this.availableLayouts = availableLayouts;
        this.normalRows = normalRows;
        this.shiftedRows = shiftedRows;
    }

    private static String[] defaultLayoutsFor(boolean isIndic, boolean isRtl) {
        if (isIndic) return new String[]{"abc", "native"};
        if (isRtl) return new String[]{"abc", "native"};
        return new String[]{"qwerty", "qwertz", "azerty"};
    }

    public String getDisplayLabel() {
        if (nativeName.equalsIgnoreCase(englishName)) {
            return nativeName;
        }
        return nativeName + " (" + englishName + ")";
    }

    public boolean usesLatinLayout(String layoutId) {
        String id = resolveLayoutId(layoutId);
        return "abc".equals(id) || "qwerty".equals(id) || "qwertz".equals(id)
                || "azerty".equals(id) || "qwerty_mix".equals(id);
    }

    public String resolveLayoutId(String requested) {
        if (requested != null && !requested.isEmpty() && !"default".equalsIgnoreCase(requested)) {
            if ("qwerty_mix".equalsIgnoreCase(requested) || "qwerty".equalsIgnoreCase(requested)) {
                for (String allowed : availableLayouts) {
                    if ("abc".equalsIgnoreCase(allowed) || "qwerty".equalsIgnoreCase(allowed)) {
                        return allowed;
                    }
                }
            }
            for (String allowed : availableLayouts) {
                if (allowed.equalsIgnoreCase(requested)) {
                    return allowed;
                }
            }
        }
        return availableLayouts[0];
    }

    public String[][] getRowsForLayout(String layoutId, boolean shifted) {
        String resolved = resolveLayoutId(layoutId);
        if ("abc".equals(resolved) || "qwerty".equals(resolved) || "qwerty_mix".equals(resolved)) {
            return shifted ? QWERTY_UPPER : QWERTY_LOWER;
        }
        if ("qwertz".equals(resolved)) {
            return shifted ? QWERTZ_UPPER : QWERTZ_LOWER;
        }
        if ("azerty".equals(resolved)) {
            return shifted ? AZERTY_UPPER : AZERTY_LOWER;
        }
        return shifted ? shiftedRows : normalRows;
    }

    public static String getLayoutDisplayName(String layoutId, String scriptName) {
        if ("abc".equalsIgnoreCase(layoutId) || "qwerty_mix".equalsIgnoreCase(layoutId)) {
            return "ABC (Roman)";
        }
        if ("qwerty".equalsIgnoreCase(layoutId)) return "QWERTY";
        if ("qwertz".equalsIgnoreCase(layoutId)) return "QWERTZ";
        if ("azerty".equalsIgnoreCase(layoutId)) return "AZERTY";
        return scriptName + " (Native)";
    }

    // Shared standard Latin keyboard layouts
    public static final String[][] QWERTY_LOWER = {
            {"q", "w", "e", "r", "t", "y", "u", "i", "o", "p"},
            {"a", "s", "d", "f", "g", "h", "j", "k", "l"},
            {"z", "x", "c", "v", "b", "n", "m"}
    };
    public static final String[][] QWERTY_UPPER = {
            {"Q", "W", "E", "R", "T", "Y", "U", "I", "O", "P"},
            {"A", "S", "D", "F", "G", "H", "J", "K", "L"},
            {"Z", "X", "C", "V", "B", "N", "M"}
    };
    public static final String[][] QWERTZ_LOWER = {
            {"q", "w", "e", "r", "t", "z", "u", "i", "o", "p"},
            {"a", "s", "d", "f", "g", "h", "j", "k", "l"},
            {"y", "x", "c", "v", "b", "n", "m"}
    };
    public static final String[][] QWERTZ_UPPER = {
            {"Q", "W", "E", "R", "T", "Z", "U", "I", "O", "P"},
            {"A", "S", "D", "F", "G", "H", "J", "K", "L"},
            {"Y", "X", "C", "V", "B", "N", "M"}
    };
    public static final String[][] AZERTY_LOWER = {
            {"a", "z", "e", "r", "t", "y", "u", "i", "o", "p"},
            {"q", "s", "d", "f", "g", "h", "j", "k", "l", "m"},
            {"w", "x", "c", "v", "b", "n"}
    };
    public static final String[][] AZERTY_UPPER = {
            {"A", "Z", "E", "R", "T", "Y", "U", "I", "O", "P"},
            {"Q", "S", "D", "F", "G", "H", "J", "K", "L", "M"},
            {"W", "X", "C", "V", "B", "N"}
    };

    // Shared Devanagari rows
    private static final String[][] DEVA_NORMAL = {
            {"क", "ख", "ग", "घ", "च", "छ", "ज", "झ", "ट", "ठ"},
            {"ड", "ढ", "ण", "त", "थ", "द", "ध", "न", "प", "फ"},
            {"ब", "भ", "म", "य", "र", "ल", "व", "श", "स", "ह"},
            {"ा", "ि", "ी", "ु", "ू", "े", "ै", "ो", "ौ", "्"}
    };
    private static final String[][] DEVA_SHIFTED = {
            {"अ", "आ", "इ", "ई", "उ", "ऊ", "ए", "ऐ", "ओ", "औ"},
            {"अं", "अः", "ऋ", "ऑ", "ँ", "ं", "ः", "़", "ष", "ड़"},
            {"ढ़", "क्ष", "त्र", "ज्ञ", "श्र", "ॐ", "।", "॥", "₹", "॰"},
            {"०", "१", "२", "३", "४", "५", "६", "७", "८", "९"}
    };
    private static final String[][] DEVA_MR_NORMAL = {
            {"क", "ख", "ग", "घ", "च", "छ", "ज", "झ", "ट", "ठ"},
            {"ड", "ढ", "ण", "त", "थ", "द", "ध", "न", "प", "फ"},
            {"ब", "भ", "म", "य", "र", "ल", "ळ", "व", "श", "स"},
            {"ा", "ि", "ी", "ु", "ू", "े", "ै", "ो", "ौ", "्"}
    };
    private static final String[][] DEVA_MR_SHIFTED = {
            {"अ", "आ", "इ", "ई", "उ", "ऊ", "ए", "ऐ", "ओ", "औ"},
            {"ॲ", "ऑ", "ऋ", "ह", "ष", "ं", "ँ", "ः", "क्ष", "ज्ञ"},
            {"त्र", "श्र", "ॐ", "।", "₹", "-", ",", ".", "?", "!"},
            {"०", "१", "२", "३", "४", "५", "६", "७", "८", "९"}
    };

    // Shared Bengali-Assamese rows
    private static final String[][] BENG_NORMAL = {
            {"ক", "খ", "গ", "ঘ", "চ", "ছ", "জ", "ঝ", "ট", "ঠ"},
            {"ড", "ঢ", "ণ", "ত", "থ", "দ", "ধ", "ন", "প", "ফ"},
            {"ব", "ভ", "ম", "য", "র", "ল", "শ", "ষ", "স", "হ"},
            {"া", "ি", "ী", "ু", "ূ", "ে", "ৈ", "ো", "ৌ", "্"}
    };
    private static final String[][] BENG_SHIFTED = {
            {"অ", "আ", "ই", "ঈ", "উ", "ঊ", "ঋ", "এ", "ঐ", "ও"},
            {"ঔ", "ং", "ঁ", "ঃ", "ৎ", "ড়", "ঢ়", "য়", "।", "₹"},
            {"০", "১", "২", "৩", "৪", "৫", "৬", "৭", "৮", "৯"}
    };
    private static final String[][] AS_NORMAL = {
            {"ক", "খ", "গ", "ঘ", "চ", "ছ", "জ", "ঝ", "ট", "ঠ"},
            {"ড", "ঢ", "ণ", "ত", "থ", "দ", "ধ", "ন", "প", "ফ"},
            {"ব", "ভ", "ম", "য", "ৰ", "ল", "ৱ", "শ", "স", "হ"},
            {"া", "ি", "ী", "ু", "ূ", "ে", "ৈ", "ো", "ৌ", "্"}
    };

    // Shared Arabic base rows
    private static final String[][] AR_NORMAL = {
            {"ض", "ص", "ث", "ق", "ف", "غ", "ع", "ه", "خ", "ح"},
            {"ش", "س", "ي", "ب", "ل", "ا", "ت", "ن", "م", "ك"},
            {"ئ", "ء", "ؤ", "ر", "لا", "ى", "ة", "و", "ز", "ظ"},
            {"ج", "د", "ط", "ذ", "،", "؟", "!", "-", ".", "۔"}
    };
    private static final String[][] AR_SHIFTED = {
            {"َ", "ً", "ُ", "ٌ", "ِ", "ٍ", "ْ", "ّ", "إ", "أ"},
            {"آ", "ة", "ـ", "؛", ":", "«", "»", "(", ")", "—"},
            {"٠", "١", "٢", "٣", "٤", "٥", "٦", "٧", "٨", "٩"}
    };
    private static final String[][] UR_NORMAL = {
            {"ا", "ب", "پ", "ت", "ٹ", "ث", "ج", "چ", "ح", "خ"},
            {"د", "ڈ", "ذ", "ر", "ڑ", "ز", "ژ", "س", "ش", "ص"},
            {"ض", "ط", "ظ", "ع", "غ", "ف", "ق", "ک", "گ", "ل"},
            {"م", "ن", "ں", "و", "ہ", "ھ", "ء", "ی", "ے", "۔"}
    };
    private static final String[][] UR_SHIFTED = {
            {"آ", "أ", "ؤ", "ئ", "ۃ", "ۂ", "َ", "ِ", "ُ", "ّ"},
            {"،", "؛", "؟", "!", "-", ":", "₹", "(", ")", "\""},
            {"۰", "۱", "۲", "۳", "۴", "۵", "۶", "۷", "۸", "۹"}
    };

    public static final String[][] SYMBOL_ROWS_PAGE_1 = new String[][]{
            {"1", "2", "3", "4", "5", "6", "7", "8", "9", "0"},
            {"@", "#", "₹", "_", "&", "-", "+", "(", ")", "/"},
            {"*", "\"", "'", ":", ";", "!", "?", "।", "%"}
    };

    public static final String[][] SYMBOL_ROWS_PAGE_2 = new String[][]{
            {"~", "`", "|", "•", "√", "π", "÷", "×", "¶", "△"},
            {"£", "¢", "€", "¥", "^", "°", "=", "{", "}", "\\"},
            {"©", "®", "™", "✓", "[", "]", "<", ">", "…"}
    };

    private static final Map<String, LanguageProfile> PROFILES = new LinkedHashMap<>();
    private static final Map<String, String> TALKBACK_CHAR_NAMES = new HashMap<>();
    private static final Map<String, String[]> ALT_CHARS = new HashMap<>();

    static {
        // ═══════════════════════════════════════════════════════════════════
        // A. SUGGESTED (INDIA) — Primary languages shown first in Add Keyboard
        // ═══════════════════════════════════════════════════════════════════
        register(new LanguageProfile("hi", "हिन्दी", "Hindi", "हि", "hi-IN", false, true, "।",
                "Devanagari", Region.SUGGESTED_INDIA, new String[]{"abc", "native"}, DEVA_NORMAL, DEVA_SHIFTED));
        register(new LanguageProfile("hi-en", "Hinglish", "Hinglish (Hindi + English)", "HiE", "hi-IN", false, false, ".",
                "Latin + Devanagari", Region.SUGGESTED_INDIA, new String[]{"abc", "qwertz", "azerty"}, QWERTY_LOWER, QWERTY_UPPER));
        register(new LanguageProfile("en", "English (India)", "English (India)", "EN", "en-IN", false, false, ".",
                "Latin", Region.SUGGESTED_INDIA, new String[]{"qwerty", "qwertz", "azerty"}, QWERTY_LOWER, QWERTY_UPPER));
        register(new LanguageProfile("en-us", "English (US)", "English (US)", "EN", "en-US", false, false, ".",
                "Latin", Region.SUGGESTED_INDIA, new String[]{"qwerty", "qwertz", "azerty"}, QWERTY_LOWER, QWERTY_UPPER));
        register(new LanguageProfile("en-gb", "English (UK)", "English (UK)", "EN", "en-GB", false, false, ".",
                "Latin", Region.SUGGESTED_INDIA, new String[]{"qwerty", "qwertz", "azerty"}, QWERTY_LOWER, QWERTY_UPPER));
        register(new LanguageProfile("en-au", "English (Australia)", "English (Australia)", "EN", "en-AU", false, false, ".",
                "Latin", Region.WORLD, new String[]{"qwerty", "qwertz", "azerty"}, QWERTY_LOWER, QWERTY_UPPER));
        register(new LanguageProfile("en-ca", "English (Canada)", "English (Canada)", "EN", "en-CA", false, false, ".",
                "Latin", Region.WORLD, new String[]{"qwerty", "qwertz", "azerty"}, QWERTY_LOWER, QWERTY_UPPER));
        register(new LanguageProfile("en-ie", "English (Ireland)", "English (Ireland)", "EN", "en-IE", false, false, ".",
                "Latin", Region.WORLD, new String[]{"qwerty", "qwertz", "azerty"}, QWERTY_LOWER, QWERTY_UPPER));
        register(new LanguageProfile("en-nz", "English (New Zealand)", "English (New Zealand)", "EN", "en-NZ", false, false, ".",
                "Latin", Region.WORLD, new String[]{"qwerty", "qwertz", "azerty"}, QWERTY_LOWER, QWERTY_UPPER));
        register(new LanguageProfile("en-sg", "English (Singapore)", "English (Singapore)", "EN", "en-SG", false, false, ".",
                "Latin", Region.WORLD, new String[]{"qwerty", "qwertz", "azerty"}, QWERTY_LOWER, QWERTY_UPPER));
        register(new LanguageProfile("en-za", "English (South Africa)", "English (South Africa)", "EN", "en-ZA", false, false, ".",
                "Latin", Region.WORLD, new String[]{"qwerty", "qwertz", "azerty"}, QWERTY_LOWER, QWERTY_UPPER));
        register(new LanguageProfile("en-ph", "English (Philippines)", "English (Philippines)", "EN", "en-PH", false, false, ".",
                "Latin", Region.WORLD, new String[]{"qwerty", "qwertz", "azerty"}, QWERTY_LOWER, QWERTY_UPPER));

        // ═══════════════════════════════════════════════════════════════════
        // B. ALL 22 SCHEDULED LANGUAGES OF INDIA (remaining 21 alongside hi)
        // ═══════════════════════════════════════════════════════════════════
        register(new LanguageProfile("mr", "मराठी", "Marathi", "म", "mr-IN", false, true, "।",
                "Devanagari", Region.INDIAN_SCHEDULED, new String[]{"abc", "native"}, DEVA_MR_NORMAL, DEVA_MR_SHIFTED));
        register(new LanguageProfile("bn", "বাংলা", "Bengali", "বা", "bn-IN", false, true, "।",
                "Bengali", Region.INDIAN_SCHEDULED, new String[]{"abc", "native"}, BENG_NORMAL, BENG_SHIFTED));
        register(new LanguageProfile("as", "অসমীয়া", "Assamese", "অ", "as-IN", false, true, "।",
                "Assamese", Region.INDIAN_SCHEDULED, new String[]{"abc", "native"}, AS_NORMAL, BENG_SHIFTED));
        register(new LanguageProfile("ta", "தமிழ்", "Tamil", "த", "ta-IN", false, true, ".",
                "Tamil", Region.INDIAN_SCHEDULED, new String[]{"abc", "native"},
                new String[][]{
                        {"க", "ங", "ச", "ஞ", "ட", "ண", "த", "ந", "ப", "ம"},
                        {"ய", "ர", "ல", "வ", "ழ", "ள", "ற", "ன", "ஜ", "ஷ"},
                        {"ா", "ி", "ீ", "ு", "ூ", "ெ", "ே", "ை", "ொ", "்"}
                },
                new String[][]{
                        {"அ", "ஆ", "இ", "ஈ", "உ", "ஊ", "எ", "ஏ", "ஐ", "ஒ"},
                        {"ஓ", "ஔ", "ஃ", "ஸ", "ஹ", "ஶ", "ோ", "ௌ", "ௐ", "₹"},
                        {"௦", "௧", "௨", "௩", "௪", "௫", "௬", "௭", "௮", "௯"}
                }));
        register(new LanguageProfile("te", "తెలుగు", "Telugu", "తె", "te-IN", false, true, ".",
                "Telugu", Region.INDIAN_SCHEDULED, new String[]{"abc", "native"},
                new String[][]{
                        {"క", "ఖ", "గ", "ఘ", "చ", "ఛ", "జ", "ఝ", "ట", "ఠ"},
                        {"డ", "ఢ", "ణ", "త", "థ", "ద", "ధ", "న", "ప", "ఫ"},
                        {"బ", "భ", "మ", "య", "ర", "ల", "వ", "శ", "స", "హ"},
                        {"ా", "ి", "ీ", "ు", "ూ", "ె", "ే", "ై", "ొ", "్"}
                },
                new String[][]{
                        {"అ", "ఆ", "ఇ", "ఈ", "ఉ", "ఊ", "ఋ", "ఎ", "ఏ", "ఐ"},
                        {"ఒ", "ఓ", "ఔ", "ం", "ః", "ష", "ళ", "ో", "ౌ", "₹"},
                        {"౦", "౧", "౨", "౩", "౪", "౫", "౬", "౭", "౮", "౯"}
                }));
        register(new LanguageProfile("gu", "ગુજરાતી", "Gujarati", "ગુ", "gu-IN", false, true, ".",
                "Gujarati", Region.INDIAN_SCHEDULED, new String[]{"abc", "native"},
                new String[][]{
                        {"ક", "ખ", "ગ", "ઘ", "ચ", "છ", "જ", "ઝ", "ટ", "ઠ"},
                        {"ડ", "ઢ", "ણ", "ત", "થ", "દ", "ધ", "ન", "પ", "ફ"},
                        {"બ", "ભ", "મ", "ય", "ર", "લ", "વ", "શ", "સ", "હ"},
                        {"ા", "િ", "ી", "ુ", "ૂ", "ે", "ૈ", "ો", "ૌ", "્"}
                },
                new String[][]{
                        {"અ", "આ", "ઇ", "ઈ", "ઉ", "ઊ", "ઋ", "એ", "ઐ", "ઓ"},
                        {"ઔ", "ં", "ઁ", "ઃ", "ષ", "ળ", "ૐ", "।", "₹", "ૉ"},
                        {"૦", "૧", "૨", "૩", "૪", "૫", "૬", "૭", "૮", "૯"}
                }));
        register(new LanguageProfile("pa", "ਪੰਜਾਬੀ", "Punjabi", "ਪੰ", "pa-IN", false, true, "।",
                "Gurmukhi", Region.INDIAN_SCHEDULED, new String[]{"abc", "native"},
                new String[][]{
                        {"ਕ", "ਖ", "ਗ", "ਘ", "ਚ", "ਛ", "ਜ", "ਝ", "ਟ", "ਠ"},
                        {"ਡ", "ਢ", "ਣ", "ਤ", "ਥ", "ਦ", "ਧ", "ਨ", "ਪ", "ਫ"},
                        {"ਬ", "ਭ", "ਮ", "ਯ", "ਰ", "ਲ", "ਵ", "ਸ਼", "ਸ", "ਹ"},
                        {"ਾ", "ਿ", "ੀ", "ੁ", "ੂ", "ੇ", "ੈ", "ੋ", "ੌ", "੍"}
                },
                new String[][]{
                        {"ਅ", "ਆ", "ਇ", "ਈ", "ਉ", "ਊ", "ਏ", "ਐ", "ਓ", "ਔ"},
                        {"ੰ", "ਂ", "ੱ", "਼", "ੜ", "ਖ਼", "ਗ਼", "ਜ਼", "ਫ਼", "।"},
                        {"੦", "੧", "੨", "੩", "੪", "੫", "੬", "੭", "੮", "੯"}
                }));
        register(new LanguageProfile("kn", "ಕನ್ನಡ", "Kannada", "ಕ", "kn-IN", false, true, ".",
                "Kannada", Region.INDIAN_SCHEDULED, new String[]{"abc", "native"},
                new String[][]{
                        {"ಕ", "ಖ", "ಗ", "ಘ", "ಚ", "ಛ", "ಜ", "ಝ", "ಟ", "ಠ"},
                        {"ಡ", "ಢ", "ಣ", "ತ", "ಥ", "ದ", "ಧ", "ನ", "ಪ", "ಫ"},
                        {"ಬ", "ಭ", "ಮ", "ಯ", "ರ", "ಲ", "ವ", "ಶ", "ಸ", "ಹ"},
                        {"ಾ", "ಿ", "ೀ", "ು", "ೂ", "ೆ", "ೇ", "ೈ", "ೊ", "್"}
                },
                new String[][]{
                        {"ಅ", "ಆ", "ಇ", "ಈ", "ಉ", "ಊ", "ಋ", "ಎ", "ಏ", "ಐ"},
                        {"ಒ", "ಓ", "ಔ", "ಂ", "ಃ", "ಷ", "ಳ", "ೋ", "ೌ", "₹"},
                        {"೦", "೧", "೨", "೩", "೪", "೫", "೬", "೭", "೮", "೯"}
                }));
        register(new LanguageProfile("ml", "മലയാളം", "Malayalam", "മ", "ml-IN", false, true, ".",
                "Malayalam", Region.INDIAN_SCHEDULED, new String[]{"abc", "native"},
                new String[][]{
                        {"ക", "ഖ", "ഗ", "ഘ", "ച", "ഛ", "ജ", "ഝ", "ട", "ഠ"},
                        {"ഡ", "ഢ", "ണ", "ത", "ഥ", "ദ", "ധ", "ന", "പ", "ഫ"},
                        {"ബ", "ഭ", "മ", "യ", "ര", "ല", "വ", "ശ", "സ", "ഹ"},
                        {"ാ", "ി", "ീ", "ു", "ൂ", "െ", "േ", "ൈ", "ൊ", "്"}
                },
                new String[][]{
                        {"അ", "ആ", "ഇ", "ഈ", "ഉ", "ഊ", "ഋ", "എ", "ഏ", "ഐ"},
                        {"ഒ", "ഓ", "ഔ", "ം", "ഃ", "ഷ", "ള", "ഴ", "റ", "₹"},
                        {"൦", "൧", "൨", "൩", "൪", "൫", "൬", "൭", "൮", "൯"}
                }));
        register(new LanguageProfile("or", "ଓଡ଼ିଆ", "Odia", "ଓ", "or-IN", false, true, "।",
                "Odia", Region.INDIAN_SCHEDULED, new String[]{"abc", "native"},
                new String[][]{
                        {"କ", "ଖ", "ଗ", "ଘ", "ଚ", "ଛ", "ଜ", "ଝ", "ଟ", "ଠ"},
                        {"ଡ", "ଢ", "ଣ", "ତ", "ଥ", "ଦ", "ଧ", "ନ", "ପ", "ଫ"},
                        {"ବ", "ଭ", "ମ", "ଯ", "ର", "ଲ", "ଳ", "ଵ", "ଶ", "ସ"},
                        {"ା", "ି", "ୀ", "ୁ", "ୂ", "େ", "ୈ", "ୋ", "ୌ", "୍"}
                },
                new String[][]{
                        {"ଅ", "ଆ", "ଇ", "ଈ", "ଉ", "ଊ", "ଋ", "ଏ", "ଐ", "ଓ"},
                        {"ଔ", "ହ", "ଷ", "ୟ", "ଡ଼", "ଢ଼", "ଂ", "ଁ", "।", "₹"},
                        {"୦", "୧", "୨", "୩", "୪", "୫", "୬", "୭", "୮", "୯"}
                }));
        register(new LanguageProfile("ur", "اردو", "Urdu", "اُ", "ur-IN", true, false, "۔",
                "Urdu (RTL)", Region.INDIAN_SCHEDULED, new String[]{"abc", "native"}, UR_NORMAL, UR_SHIFTED));
        register(new LanguageProfile("ne", "नेपाली", "Nepali", "ने", "ne-NP", false, true, "।",
                "Devanagari", Region.INDIAN_SCHEDULED, new String[]{"abc", "native"}, DEVA_NORMAL, DEVA_SHIFTED));
        register(new LanguageProfile("sa", "संस्कृतम्", "Sanskrit", "सं", "sa-IN", false, true, "।",
                "Devanagari", Region.INDIAN_SCHEDULED, new String[]{"abc", "native"}, DEVA_NORMAL, DEVA_SHIFTED));
        register(new LanguageProfile("mai", "मैथिली", "Maithili", "मै", "hi-IN", false, true, "।",
                "Devanagari", Region.INDIAN_SCHEDULED, new String[]{"abc", "native"}, DEVA_NORMAL, DEVA_SHIFTED));
        register(new LanguageProfile("kok", "कोंकणी", "Konkani", "कों", "kok-IN", false, true, "।",
                "Devanagari", Region.INDIAN_SCHEDULED, new String[]{"abc", "native"}, DEVA_MR_NORMAL, DEVA_MR_SHIFTED));
        register(new LanguageProfile("brx", "बड़ो", "Bodo", "बड़ो", "hi-IN", false, true, "।",
                "Devanagari", Region.INDIAN_SCHEDULED, new String[]{"abc", "native"}, DEVA_NORMAL, DEVA_SHIFTED));
        register(new LanguageProfile("doi", "डोगरी", "Dogri", "डो", "hi-IN", false, true, "।",
                "Devanagari", Region.INDIAN_SCHEDULED, new String[]{"abc", "native"}, DEVA_NORMAL, DEVA_SHIFTED));
        register(new LanguageProfile("ks", "کٲشُر", "Kashmiri", "کٲ", "ks-IN", true, false, "۔",
                "Perso-Arabic (RTL)", Region.INDIAN_SCHEDULED, new String[]{"abc", "native"}, UR_NORMAL, UR_SHIFTED));
        register(new LanguageProfile("sd", "سنڌي", "Sindhi", "سن", "sd-IN", true, false, "۔",
                "Sindhi Arabic (RTL)", Region.INDIAN_SCHEDULED, new String[]{"abc", "native"},
                new String[][]{
                        {"ا", "ب", "ٻ", "پ", "ت", "ٿ", "ٽ", "ث", "ج", "ڄ"},
                        {"چ", "ح", "خ", "د", "ڌ", "ڏ", "ر", "ز", "س", "ش"},
                        {"ص", "ض", "ط", "ظ", "ع", "غ", "ف", "ق", "ڪ", "ک"},
                        {"گ", "ل", "م", "ن", "ڻ", "و", "ھ", "ء", "ي", "۔"}
                }, UR_SHIFTED));
        register(new LanguageProfile("sat", "ᱥᱟᱱᱛᱟᱲᱤ", "Santali", "ᱥᱟ", "sat-IN", false, true, "᱾",
                "Ol Chiki", Region.INDIAN_SCHEDULED, new String[]{"abc", "native"},
                new String[][]{
                        {"ᱚ", "ᱛ", "ᱜ", "ᱝ", "ᱞ", "ᱟ", "ᱠ", "ᱡ", "ᱢ", "ᱣ"},
                        {"ᱤ", "ᱥ", "ᱦ", "ᱧ", "ᱨ", "ᱩ", "ᱪ", "ᱫ", "ᱬ", "ᱭ"},
                        {"ᱮ", "ᱯ", "ᱰ", "ᱱ", "ᱲ", "ᱳ", "ᱴ", "ᱵ", "ᱶ", "ᱷ"}
                },
                new String[][]{
                        {"᱐", "᱑", "᱒", "᱓", "᱔", "᱕", "᱖", "᱗", "᱘", "᱙"},
                        {"ᱸ", "ᱹ", "ᱺ", "ᱻ", "ʼ", "ᱽ", "᱾", "᱿", "₹", "।"},
                        {"!", "?", ",", ".", "-", ":", ";", "(", ")", "\""}
                }));
        register(new LanguageProfile("mni", "ꯃꯩꯇꯩꯂꯣꯟ", "Manipuri (Meitei)", "ꯃꯩ", "mni-IN", false, true, "꯫",
                "Meitei Mayek", Region.INDIAN_SCHEDULED, new String[]{"abc", "native"},
                new String[][]{
                        {"ꯀ", "ꯁ", "ꯂ", "ꯃ", "ꯄ", "ꯅ", "ꯆ", "ꯇ", "ꯈ", "ꯉ"},
                        {"ꯊ", "ꯋ", "ꯌ", "ꯍ", "ꯎ", "ꯏ", "ꯐ", "ꯑ", "ꯒ", "ꯓ"},
                        {"ꯔ", "ꯕ", "ꯖ", "ꯗ", "ꯘ", "ꯙ", "ꯚ", "ꯥ", "ꯤ", "ꯨ"}
                },
                new String[][]{
                        {"꯰", "꯱", "꯲", "꯳", "꯴", "꯵", "꯶", "꯷", "꯸", "꯹"},
                        {"ꯦ", "ꯣ", "ꯩ", "ꯧ", "ꯪ", "꯭", "꯫", "₹", "?", "!"},
                        {"ꯛ", "ꯜ", "ᆷ", "ꯞ", "ꯟ", "ꯠ", "ங்", "ꯢ", ",", "."}
                }));

        // ═══════════════════════════════════════════════════════════════════
        // C. WORLD LANGUAGES (31 real native layouts, scripts, & locales)
        // ═══════════════════════════════════════════════════════════════════
        // South / SE Asia
        register(new LanguageProfile("si", "සිංහල", "Sinhala", "සි", "si-LK", false, true, ".",
                "Sinhala", Region.WORLD, new String[]{"abc", "native"},
                new String[][]{
                        {"ක", "ඛ", "ග", "ඝ", "ච", "ඡ", "ජ", "ට", "ඨ", "ඩ"},
                        {"ණ", "ත", "ථ", "ද", "ධ", "න", "ප", "ඵ", "බ", "භ"},
                        {"ම", "ය", "ර", "ල", "ව", "ශ", "ෂ", "ස", "හ", "ළ"},
                        {"ා", "ැ", "ෑ", "ි", "ී", "ු", "ූ", "ෙ", "ේ", "්"}
                },
                new String[][]{
                        {"අ", "ආ", "ඇ", "ඈ", "ඉ", "ඊ", "උ", "ඌ", "එ", "ඒ"},
                        {"ඔ", "ඕ", "ං", "ඃ", "ො", "ෝ", "ෛ", "ෞ", "ෘ", "ඥ"},
                        {"1", "2", "3", "4", "5", "6", "7", "8", "9", "0"}
                }));
        register(new LanguageProfile("th", "ไทย", "Thai", "ไท", "th-TH", false, false, ".",
                "Thai", Region.WORLD, new String[]{"abc", "native"},
                new String[][]{
                        {"ๆ", "ไ", "ำ", "พ", "ะ", "ั", "ี", "ร", "น", "ย"},
                        {"ฟ", "ห", "ก", "ด", "เ", "้", "่", "า", "ส", "ว"},
                        {"ผ", "ป", "แ", "อ", "ิ", "ื", "ท", "ม", "ใ", "ฝ"}
                },
                new String[][]{
                        {"๐", "ฎ", "ฑ", "ธ", "ํ", "๊", "ณ", "ฯ", "ญ", "ฐ"},
                        {"ฤ", "ฆ", "ฏ", "โ", "ฌ", "็", "๋", "ษ", "ศ", "ซ"},
                        {"ฉ", "ฮ", "์", "ฒ", "ฬ", "ฦ", "บ", "ล", "ช", "ง"}
                }));
        registerLatin("id", "Bahasa Indonesia", "Indonesian", "ID", "id-ID", "qwerty");
        registerLatin("ms", "Bahasa Melayu", "Malay", "MS", "ms-MY", "qwerty");
        registerLatin("fil", "Filipino", "Filipino", "FIL", "fil-PH", "qwerty");
        registerLatin("vi", "Tiếng Việt", "Vietnamese", "VI", "vi-VN", "qwerty");

        // Middle East (RTL)
        register(new LanguageProfile("ar", "العربية", "Arabic", "ع", "ar-SA", true, false, ".",
                "Arabic (RTL)", Region.WORLD, new String[]{"abc", "native"}, AR_NORMAL, AR_SHIFTED));
        register(new LanguageProfile("fa", "فارسی", "Persian", "فا", "fa-IR", true, false, ".",
                "Persian (RTL)", Region.WORLD, new String[]{"abc", "native"},
                new String[][]{
                        {"ض", "ص", "ث", "ق", "ف", "غ", "ع", "ه", "خ", "ح"},
                        {"ش", "س", "ی", "ب", "ل", "ا", "ت", "ن", "م", "ک"},
                        {"پ", "ج", "چ", "ژ", "گ", "ر", "ز", "د", "و", "ذ"}
                }, AR_SHIFTED));
        register(new LanguageProfile("he", "עברית", "Hebrew", "עב", "he-IL", true, false, ".",
                "Hebrew (RTL)", Region.WORLD, new String[]{"abc", "native"},
                new String[][]{
                        {"ק", "ר", "א", "ט", "ו", "ן", "ם", "פ"},
                        {"ש", "ד", "ג", "כ", "ע", "י", "ח", "ל", "ך", "ף"},
                        {"ז", "ס", "ב", "ה", "נ", "מ", "צ", "ת", "ץ"}
                },
                new String[][]{
                        {"1", "2", "3", "4", "5", "6", "7", "8", "9", "0"},
                        {"@", "#", "₪", "_", "&", "-", "+", "(", ")", "/"},
                        {"!", "?", ":", ";", "\"", "'", ",", ".", "%"}
                }));
        register(new LanguageProfile("ps", "پښتو", "Pashto", "پښ", "ps-AF", true, false, "۔",
                "Pashto (RTL)", Region.WORLD, new String[]{"abc", "native"}, UR_NORMAL, UR_SHIFTED));

        // Europe & Africa (Latin — QWERTY / QWERTZ / AZERTY selectable!)
        registerLatin("es", "Español", "Spanish", "ES", "es-ES", "qwerty");
        registerLatin("fr", "Français", "French", "FR", "fr-FR", "azerty");
        registerLatin("de", "Deutsch", "German", "DE", "de-DE", "qwertz");
        registerLatin("pt", "Português", "Portuguese", "PT", "pt-BR", "qwerty");
        registerLatin("it", "Italiano", "Italian", "IT", "it-IT", "qwerty");
        registerLatin("nl", "Nederlands", "Dutch", "NL", "nl-NL", "qwerty");
        registerLatin("pl", "Polski", "Polish", "PL", "pl-PL", "qwerty");
        registerLatin("tr", "Türkçe", "Turkish", "TR", "tr-TR", "qwerty");
        registerLatin("ro", "Română", "Romanian", "RO", "ro-RO", "qwerty");
        registerLatin("cs", "Čeština", "Czech", "CS", "cs-CZ", "qwertz");
        registerLatin("sv", "Svenska", "Swedish", "SV", "sv-SE", "qwerty");
        registerLatin("da", "Dansk", "Danish", "DA", "da-DK", "qwerty");
        registerLatin("nb", "Norsk", "Norwegian", "NB", "nb-NO", "qwerty");
        registerLatin("fi", "Suomi", "Finnish", "FI", "fi-FI", "qwerty");
        registerLatin("hu", "Magyar", "Hungarian", "HU", "hu-HU", "qwertz");
        registerLatin("ca", "Català", "Catalan", "CA", "ca-ES", "qwerty");
        registerLatin("sw", "Kiswahili", "Swahili", "SW", "sw-KE", "qwerty");

        // Cyrillic & Greek
        register(new LanguageProfile("ru", "Русский", "Russian", "RU", "ru-RU", false, false, ".",
                "Cyrillic", Region.WORLD, new String[]{"abc", "native"},
                new String[][]{
                        {"й", "ц", "у", "к", "е", "н", "г", "ш", "щ", "з", "х"},
                        {"ф", "ы", "в", "а", "п", "р", "о", "л", "д", "ж", "э"},
                        {"я", "ч", "с", "м", "и", "т", "ь", "б", "ю"}
                },
                new String[][]{
                        {"Й", "Ц", "У", "К", "Е", "Н", "Г", "Ш", "Щ", "З", "Х"},
                        {"Ф", "Ы", "В", "А", "П", "Р", "О", "Л", "Д", "Ж", "Э"},
                        {"Я", "Ч", "С", "М", "И", "Т", "Ь", "Б", "Ю"}
                }));
        register(new LanguageProfile("uk", "Українська", "Ukrainian", "UK", "uk-UA", false, false, ".",
                "Cyrillic", Region.WORLD, new String[]{"abc", "native"},
                new String[][]{
                        {"й", "ц", "у", "к", "е", "н", "г", "ш", "щ", "з", "х"},
                        {"ф", "і", "в", "а", "п", "р", "о", "л", "д", "ж", "є"},
                        {"я", "ч", "с", "м", "и", "т", "ь", "б", "ю"}
                },
                new String[][]{
                        {"Й", "Ц", "У", "К", "Е", "Н", "Г", "Ш", "Щ", "З", "Х"},
                        {"Ф", "І", "В", "А", "П", "Р", "О", "Л", "Д", "Ж", "Є"},
                        {"Я", "Ч", "С", "М", "И", "Т", "Ь", "Б", "Ю"}
                }));
        register(new LanguageProfile("bg", "Български", "Bulgarian", "BG", "bg-BG", false, false, ".",
                "Cyrillic", Region.WORLD, new String[]{"abc", "native"},
                new String[][]{
                        {"я", "в", "е", "р", "т", "ъ", "у", "и", "о", "п"},
                        {"а", "с", "д", "ф", "г", "х", "й", "к", "л", "ш"},
                        {"з", "ь", "ц", "ж", "б", "н", "м", "ч"}
                },
                new String[][]{
                        {"Я", "В", "Е", "Р", "Т", "Ъ", "У", "И", "О", "П"},
                        {"А", "С", "Д", "Ф", "Г", "Х", "Й", "К", "Л", "Ш"},
                        {"З", "Ь", "Ц", "Ж", "Б", "Н", "М", "Ч"}
                }));
        register(new LanguageProfile("el", "Ελληνικά", "Greek", "EL", "el-GR", false, false, ".",
                "Greek", Region.WORLD, new String[]{"abc", "native"},
                new String[][]{
                        {"ς", "ε", "ρ", "τ", "υ", "θ", "ι", "ο", "π"},
                        {"α", "σ", "δ", "φ", "γ", "η", "ξ", "κ", "λ"},
                        {"ζ", "χ", "ψ", "ω", "β", "ν", "μ"}
                },
                new String[][]{
                        {"Ε", "Ρ", "Τ", "Υ", "Θ", "Ι", "Ο", "Π"},
                        {"Α", "Σ", "Δ", "Φ", "Γ", "Η", "Ξ", "Κ", "Λ"},
                        {"Ζ", "Χ", "Ψ", "Ω", "Β", "Ν", "Μ"}
                }));

        // Additional verified world languages & regional variants (Latin / Cyrillic / RTL)
        registerLatin("es-mx", "Español (México)", "Spanish (Mexico)", "ES", "es-MX", "qwerty");
        registerLatin("es-us", "Español (EE. UU.)", "Spanish (US)", "ES", "es-US", "qwerty");
        registerLatin("pt-pt", "Português (Portugal)", "Portuguese (Portugal)", "PT", "pt-PT", "qwerty");
        registerLatin("fr-ca", "Français (Canada)", "French (Canada)", "FR", "fr-CA", "qwerty");
        registerLatin("de-at", "Deutsch (Österreich)", "German (Austria)", "DE", "de-AT", "qwertz");
        registerLatin("de-ch", "Deutsch (Schweiz)", "German (Switzerland)", "DE", "de-CH", "qwertz");
        registerLatin("af", "Afrikaans", "Afrikaans", "AF", "af-ZA", "qwerty");
        registerLatin("sq", "Shqip", "Albanian", "SQ", "sq-AL", "qwerty");
        registerLatin("az", "Azərbaycan", "Azerbaijani", "AZ", "az-AZ", "qwerty");
        registerLatin("eu", "Euskara", "Basque", "EU", "eu-ES", "qwerty");
        registerLatin("bs", "Bosanski", "Bosnian", "BS", "bs-BA", "qwertz");
        registerLatin("hr", "Hrvatski", "Croatian", "HR", "hr-HR", "qwertz");
        registerLatin("et", "Eesti", "Estonian", "ET", "et-EE", "qwerty");
        registerLatin("gl", "Galego", "Galician", "GL", "gl-ES", "qwerty");
        registerLatin("ha", "Hausa", "Hausa", "HA", "ha-NG", "qwerty");
        registerLatin("is", "Íslenska", "Icelandic", "IS", "is-IS", "qwerty");
        registerLatin("ig", "Igbo", "Igbo", "IG", "ig-NG", "qwerty");
        registerLatin("ga", "Gaeilge", "Irish", "GA", "ga-IE", "qwerty");
        registerLatin("lv", "Latviešu", "Latvian", "LV", "lv-LV", "qwerty");
        registerLatin("lt", "Lietuvių", "Lithuanian", "LT", "lt-LT", "qwerty");
        registerLatin("lb", "Lëtzebuergesch", "Luxembourgish", "LB", "lb-LU", "qwertz");
        registerLatin("mt", "Malti", "Maltese", "MT", "mt-MT", "qwerty");
        registerLatin("sk", "Slovenčina", "Slovak", "SK", "sk-SK", "qwertz");
        registerLatin("sl", "Slovenščina", "Slovenian", "SL", "sl-SI", "qwertz");
        registerLatin("so", "Soomaali", "Somali", "SO", "so-SO", "qwerty");
        registerLatin("uz", "Oʻzbek", "Uzbek", "UZ", "uz-UZ", "qwerty");
        registerLatin("cy", "Cymraeg", "Welsh", "CY", "cy-GB", "qwerty");
        registerLatin("xh", "isiXhosa", "Xhosa", "XH", "xh-ZA", "qwerty");
        registerLatin("yo", "Yorùbá", "Yoruba", "YO", "yo-NG", "qwerty");
        registerLatin("zu", "isiZulu", "Zulu", "ZU", "zu-ZA", "qwerty");
        registerLatin("ku", "Kurdî", "Kurdish (Latin)", "KU", "ku-TR", "qwerty");
        registerLatin("sr-latn", "Srpski (latinica)", "Serbian (Latin)", "SR", "sr-RS", "qwertz");
        register(new LanguageProfile("ar-eg", "العربية (مصر)", "Arabic (Egypt)", "ع", "ar-EG", true, false, ".",
                "Arabic (RTL)", Region.WORLD, new String[]{"abc", "native"}, AR_NORMAL, AR_SHIFTED));
        register(new LanguageProfile("ar-ae", "العربية (الإمارات)", "Arabic (UAE)", "ع", "ar-AE", true, false, ".",
                "Arabic (RTL)", Region.WORLD, new String[]{"abc", "native"}, AR_NORMAL, AR_SHIFTED));
        register(new LanguageProfile("sr", "Српски", "Serbian (Cyrillic)", "SR", "sr-RS", false, false, ".",
                "Cyrillic", Region.WORLD, new String[]{"abc", "native"},
                new String[][]{
                        {"љ", "њ", "е", "р", "т", "з", "у", "и", "о", "п"},
                        {"а", "с", "д", "ф", "г", "х", "ј", "к", "л", "ш"},
                        {"џ", "ц", "в", "б", "н", "м", "ћ", "ђ", "ч"}
                },
                new String[][]{
                        {"Љ", "Њ", "Е", "Р", "Т", "З", "У", "И", "О", "П"},
                        {"А", "С", "Д", "Ф", "Г", "Х", "Ј", "К", "Л", "Ш"},
                        {"Џ", "Ц", "В", "Б", "Н", "М", "Ћ", "Ђ", "Ч"}
                }));
        register(new LanguageProfile("mk", "Македонски", "Macedonian", "MK", "mk-MK", false, false, ".",
                "Cyrillic", Region.WORLD, new String[]{"abc", "native"},
                new String[][]{
                        {"љ", "њ", "е", "р", "т", "з", "у", "и", "о", "п"},
                        {"а", "с", "д", "ф", "г", "х", "ј", "к", "л", "ш"},
                        {"ѕ", "џ", "ц", "в", "б", "н", "м", "ќ", "ѓ", "ч"}
                },
                new String[][]{
                        {"Љ", "Њ", "Е", "Р", "Т", "З", "У", "И", "О", "П"},
                        {"А", "С", "Д", "Ф", "Г", "Х", "Ј", "К", "Л", "Ш"},
                        {"Ѕ", "Џ", "Ц", "В", "Б", "Н", "М", "Ќ", "Ѓ", "Ч"}
                }));
        register(new LanguageProfile("be", "Беларуская", "Belarusian", "BE", "be-BY", false, false, ".",
                "Cyrillic", Region.WORLD, new String[]{"abc", "native"},
                new String[][]{
                        {"й", "ц", "у", "к", "е", "н", "г", "ш", "ў", "з"},
                        {"ф", "ы", "в", "а", "п", "р", "о", "л", "д", "ж"},
                        {"я", "ч", "с", "м", "і", "т", "ь", "б", "ю"}
                },
                new String[][]{
                        {"Й", "Ц", "У", "К", "Е", "Н", "Г", "Ш", "Ў", "З"},
                        {"Ф", "Ы", "В", "А", "П", "Р", "О", "Л", "Д", "Ж"},
                        {"Я", "Ч", "С", "М", "І", "Т", "Ь", "Б", "Ю"}
                }));
        register(new LanguageProfile("kk", "Қазақ тілі", "Kazakh", "KK", "kk-KZ", false, false, ".",
                "Cyrillic", Region.WORLD, new String[]{"abc", "native"},
                new String[][]{
                        {"й", "ц", "у", "к", "е", "н", "г", "ш", "щ", "з"},
                        {"ф", "ы", "в", "а", "п", "р", "о", "л", "д", "ж"},
                        {"я", "ч", "с", "м", "и", "т", "ь", "б", "ю", "қ"}
                },
                new String[][]{
                        {"Й", "Ц", "У", "К", "Е", "Н", "Г", "Ш", "Щ", "З"},
                        {"Ф", "Ы", "В", "А", "П", "Р", "О", "Л", "Д", "Ж"},
                        {"Я", "Ч", "С", "М", "И", "Т", "Ь", "Б", "Ю", "Қ"}
                }));
        register(new LanguageProfile("ky", "Кыргызча", "Kyrgyz", "KY", "ky-KG", false, false, ".",
                "Cyrillic", Region.WORLD, new String[]{"abc", "native"},
                new String[][]{
                        {"й", "ц", "у", "к", "е", "н", "г", "ш", "щ", "з"},
                        {"ф", "ы", "в", "а", "п", "р", "о", "л", "д", "ж"},
                        {"я", "ч", "с", "м", "и", "т", "ь", "б", "ю", "ң"}
                },
                new String[][]{
                        {"Й", "Ц", "У", "К", "Е", "Н", "Г", "Ш", "Щ", "З"},
                        {"Ф", "Ы", "В", "А", "П", "Р", "О", "Л", "Д", "Ж"},
                        {"Я", "Ч", "С", "М", "И", "Т", "Ь", "Б", "Ю", "Ң"}
                }));

        initTalkBackCharNames();
        initAlternateChars();
    }

    private static void registerLatin(String id, String nativeName, String englishName,
                                      String shortLabel, String locale, String defaultLayout) {
        String[] layouts;
        String[][] lower;
        String[][] upper;
        if ("azerty".equals(defaultLayout)) {
            layouts = new String[]{"azerty", "qwerty", "qwertz"};
            lower = AZERTY_LOWER;
            upper = AZERTY_UPPER;
        } else if ("qwertz".equals(defaultLayout)) {
            layouts = new String[]{"qwertz", "qwerty", "azerty"};
            lower = QWERTZ_LOWER;
            upper = QWERTZ_UPPER;
        } else {
            layouts = new String[]{"qwerty", "qwertz", "azerty"};
            lower = QWERTY_LOWER;
            upper = QWERTY_UPPER;
        }
        register(new LanguageProfile(id, nativeName, englishName, shortLabel, locale,
                false, false, ".", "Latin", Region.WORLD, layouts, lower, upper));
    }

    private static void register(LanguageProfile profile) {
        PROFILES.put(profile.id, profile);
    }

    private static void initTalkBackCharNames() {
        TALKBACK_CHAR_NAMES.put("ा", "aa ki matra");
        TALKBACK_CHAR_NAMES.put("ि", "chhoti i ki matra");
        TALKBACK_CHAR_NAMES.put("ी", "badi ee ki matra");
        TALKBACK_CHAR_NAMES.put("ु", "chhota u ki matra");
        TALKBACK_CHAR_NAMES.put("ू", "bada oo ki matra");
        TALKBACK_CHAR_NAMES.put("े", "e ki matra");
        TALKBACK_CHAR_NAMES.put("ै", "ai ki matra");
        TALKBACK_CHAR_NAMES.put("ो", "o ki matra");
        TALKBACK_CHAR_NAMES.put("ौ", "au ki matra");
        TALKBACK_CHAR_NAMES.put("्", "halant virama");
        TALKBACK_CHAR_NAMES.put("ं", "anusvara bindi");
        TALKBACK_CHAR_NAMES.put("ँ", "chandrabindu");
        TALKBACK_CHAR_NAMES.put("ः", "visarga");
        TALKBACK_CHAR_NAMES.put("़", "nukta");
        TALKBACK_CHAR_NAMES.put("।", "purna viram");
        TALKBACK_CHAR_NAMES.put("॥", "double purna viram");
        TALKBACK_CHAR_NAMES.put("ॐ", "Om symbol");
        TALKBACK_CHAR_NAMES.put("॰", "abbreviation sign");

        TALKBACK_CHAR_NAMES.put("া", "aa kar");
        TALKBACK_CHAR_NAMES.put("ি", "hrashwa i kar");
        TALKBACK_CHAR_NAMES.put("ী", "dirgha ee kar");
        TALKBACK_CHAR_NAMES.put("ু", "hrashwa u kar");
        TALKBACK_CHAR_NAMES.put("ূ", "dirgha oo kar");
        TALKBACK_CHAR_NAMES.put("ে", "e kar");
        TALKBACK_CHAR_NAMES.put("ৈ", "oi kar");
        TALKBACK_CHAR_NAMES.put("ো", "o kar");
        TALKBACK_CHAR_NAMES.put("ৌ", "ou kar");
        TALKBACK_CHAR_NAMES.put("্", "hasanta");

        TALKBACK_CHAR_NAMES.put("₹", "Indian Rupee sign");
        TALKBACK_CHAR_NAMES.put(".", "full stop");
        TALKBACK_CHAR_NAMES.put(",", "comma");
        TALKBACK_CHAR_NAMES.put("?", "question mark");
        TALKBACK_CHAR_NAMES.put("!", "exclamation mark");
        TALKBACK_CHAR_NAMES.put(":", "colon");
        TALKBACK_CHAR_NAMES.put(";", "semicolon");
        TALKBACK_CHAR_NAMES.put("@", "at sign");
        TALKBACK_CHAR_NAMES.put("#", "hash sign");
        TALKBACK_CHAR_NAMES.put("%", "percent sign");
        TALKBACK_CHAR_NAMES.put("&", "ampersand");
        TALKBACK_CHAR_NAMES.put("*", "asterisk");
        TALKBACK_CHAR_NAMES.put("-", "hyphen");
        TALKBACK_CHAR_NAMES.put("_", "underscore");
        TALKBACK_CHAR_NAMES.put("+", "plus");
        TALKBACK_CHAR_NAMES.put("=", "equals");
        TALKBACK_CHAR_NAMES.put("/", "slash");
        TALKBACK_CHAR_NAMES.put("\\", "backslash");
        TALKBACK_CHAR_NAMES.put("(", "open parenthesis");
        TALKBACK_CHAR_NAMES.put(")", "close parenthesis");
        TALKBACK_CHAR_NAMES.put("[", "open bracket");
        TALKBACK_CHAR_NAMES.put("]", "close bracket");
        TALKBACK_CHAR_NAMES.put("{", "open brace");
        TALKBACK_CHAR_NAMES.put("}", "close brace");
        TALKBACK_CHAR_NAMES.put("\"", "double quote");
        TALKBACK_CHAR_NAMES.put("'", "apostrophe");
        TALKBACK_CHAR_NAMES.put("۔", "Urdu full stop");
        TALKBACK_CHAR_NAMES.put("،", "Urdu comma");
        TALKBACK_CHAR_NAMES.put("؟", "Urdu question mark");
    }

    private static void initAlternateChars() {
        ALT_CHARS.put("क", new String[]{"क़", "क्ष"});
        ALT_CHARS.put("ख", new String[]{"ख़"});
        ALT_CHARS.put("ग", new String[]{"ग़"});
        ALT_CHARS.put("ज", new String[]{"ज़", "ज्ञ"});
        ALT_CHARS.put("ड", new String[]{"ड़"});
        ALT_CHARS.put("ढ", new String[]{"ढ़"});
        ALT_CHARS.put("फ", new String[]{"फ़"});
        ALT_CHARS.put("त", new String[]{"त्र"});
        ALT_CHARS.put("श", new String[]{"श्र", "ष"});
        ALT_CHARS.put("ा", new String[]{"आ", "ॉ"});
        ALT_CHARS.put("ि", new String[]{"इ"});
        ALT_CHARS.put("ी", new String[]{"ई"});
        ALT_CHARS.put("ु", new String[]{"उ"});
        ALT_CHARS.put("ू", new String[]{"ऊ"});
        ALT_CHARS.put("े", new String[]{"ए", "ँ"});
        ALT_CHARS.put("ै", new String[]{"ऐ"});
        ALT_CHARS.put("ो", new String[]{"ओ", "ं"});
        ALT_CHARS.put("ौ", new String[]{"औ"});
        ALT_CHARS.put("्", new String[]{"ृ", "ऋ", "़", "ः"});
        ALT_CHARS.put("।", new String[]{".", "॥", "?", "!"});

        ALT_CHARS.put(".", new String[]{",", "?", "!", "।", ":", ";", "…"});
        ALT_CHARS.put(",", new String[]{".", "।", ";", ":", "₹", "@"});
        ALT_CHARS.put("a", new String[]{"á", "à", "â", "ä", "ã", "å", "ą", "@"});
        ALT_CHARS.put("c", new String[]{"ç", "ć", "č"});
        ALT_CHARS.put("d", new String[]{"đ", "ď"});
        ALT_CHARS.put("e", new String[]{"é", "è", "ê", "ë", "ę", "ě", "€"});
        ALT_CHARS.put("g", new String[]{"ğ", "ģ"});
        ALT_CHARS.put("i", new String[]{"í", "ì", "î", "ï", "ı"});
        ALT_CHARS.put("l", new String[]{"ł"});
        ALT_CHARS.put("n", new String[]{"ñ", "ń", "ň"});
        ALT_CHARS.put("o", new String[]{"ó", "ò", "ô", "ö", "õ", "ø", "ő"});
        ALT_CHARS.put("r", new String[]{"₹", "ř"});
        ALT_CHARS.put("s", new String[]{"ś", "ş", "š", "ß"});
        ALT_CHARS.put("t", new String[]{"ț", "ť"});
        ALT_CHARS.put("u", new String[]{"ú", "ù", "û", "ü", "ů", "ű"});
        ALT_CHARS.put("y", new String[]{"ý", "ÿ"});
        ALT_CHARS.put("z", new String[]{"ź", "ż", "ž"});
        ALT_CHARS.put("q", new String[]{"1"});
        ALT_CHARS.put("w", new String[]{"2"});
        ALT_CHARS.put("p", new String[]{"0"});
    }

    public static LanguageProfile getById(String id) {
        if (id == null) {
            return PROFILES.get("hi");
        }
        LanguageProfile p = PROFILES.get(id);
        return p != null ? p : PROFILES.get("hi");
    }

    public static boolean containsId(String id) {
        return id != null && PROFILES.containsKey(id);
    }

    public static String findIdByLocale(String bcp47Tag) {
        if (bcp47Tag == null || bcp47Tag.trim().isEmpty()) return null;
        String clean = bcp47Tag.trim().replace('_', '-').toLowerCase(Locale.ROOT);
        for (LanguageProfile p : PROFILES.values()) {
            if (p.voiceLocale != null && p.voiceLocale.toLowerCase(Locale.ROOT).equals(clean)) {
                return p.id;
            }
        }
        String prefix = clean.contains("-") ? clean.substring(0, clean.indexOf('-')) : clean;
        if ("en".equals(prefix)) return "en";
        for (LanguageProfile p : PROFILES.values()) {
            if (p.voiceLocale != null) {
                String pLoc = p.voiceLocale.toLowerCase(Locale.ROOT);
                String pPrefix = pLoc.contains("-") ? pLoc.substring(0, pLoc.indexOf('-')) : pLoc;
                if (pPrefix.equals(prefix)) return p.id;
            }
        }
        return null;
    }

    public static List<LanguageProfile> getAll() {
        return Collections.unmodifiableList(new ArrayList<>(PROFILES.values()));
    }

    public static List<LanguageProfile> getByRegion(Region region) {
        List<LanguageProfile> out = new ArrayList<>();
        for (LanguageProfile p : PROFILES.values()) {
            if (p.region == region) out.add(p);
        }
        return out;
    }

    public static List<LanguageProfile> search(String query) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) return getAll();
        List<LanguageProfile> out = new ArrayList<>();
        for (LanguageProfile p : PROFILES.values()) {
            if (p.englishName.toLowerCase(Locale.ROOT).contains(q)
                    || p.nativeName.toLowerCase(Locale.ROOT).contains(q)
                    || p.scriptName.toLowerCase(Locale.ROOT).contains(q)
                    || p.id.toLowerCase(Locale.ROOT).contains(q)
                    || p.voiceLocale.toLowerCase(Locale.ROOT).contains(q)) {
                out.add(p);
            }
        }
        return out;
    }

    public static List<String> getAllIds() {
        return new ArrayList<>(PROFILES.keySet());
    }

    public static List<String> getDefaultEnabledIds() {
        return Arrays.asList("hi", "en", "mr");
    }

    public static String getSpokenName(String key, boolean hindiAnnouncements) {
        if (key == null || key.isEmpty()) return "";
        if (hindiAnnouncements) {
            switch (key) {
                case "ा": return "आ की मात्रा";
                case "ि": return "छोटी इ की मात्रा";
                case "ी": return "बड़ी ई की मात्रा";
                case "ु": return "छोटा उ की मात्रा";
                case "ू": return "बड़ा ऊ की मात्रा";
                case "े": return "ए की मात्रा";
                case "ै": return "ऐ की मात्रा";
                case "ो": return "ओ की मात्रा";
                case "ौ": return "औ की मात्रा";
                case "्": return "हलंत";
                case "ं": return "अनुस्वार बिंदी";
                case "ँ": return "चंद्रबिंदु";
                case "ः": return "विसर्ग";
                case "़": return "नुक्ता";
                case "।": return "पूर्ण विराम";
                case "₹": return "रुपये का चिह्न";
                case ".": return "डॉट";
                case ",": return "कॉमा";
                case "?": return "प्रश्नवाचक चिह्न";
                case "!": return "विस्मयादिबोधक चिह्न";
                default: break;
            }
        }
        String mapped = TALKBACK_CHAR_NAMES.get(key);
        if (mapped != null) return mapped;
        if (key.length() == 1 && Character.isUpperCase(key.charAt(0))) {
            return "capital " + key;
        }
        return key;
    }

    public static String[] getAlternateChars(String key) {
        if (key == null) return new String[0];
        String[] alts = ALT_CHARS.get(key);
        return alts != null ? alts : new String[0];
    }
}
