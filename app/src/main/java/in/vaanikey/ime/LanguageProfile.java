package in.vaanikey.ime;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Defines all supported languages with separate keyboard layouts,
 * voice recognition locales, alternate popup characters, and
 * TalkBack-friendly spoken names for every special character and matra.
 */
public final class LanguageProfile {

    public final String id;
    public final String nativeName;
    public final String englishName;
    public final String shortLabel;
    public final String voiceLocale;
    public final boolean isRtl;
    public final boolean isIndic;
    public final String purnaViram;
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
        this.id = id;
        this.nativeName = nativeName;
        this.englishName = englishName;
        this.shortLabel = shortLabel;
        this.voiceLocale = voiceLocale;
        this.isRtl = isRtl;
        this.isIndic = isIndic;
        this.purnaViram = purnaViram;
        this.normalRows = normalRows;
        this.shiftedRows = shiftedRows;
    }

    public String getDisplayLabel() {
        if (nativeName.equalsIgnoreCase(englishName)) {
            return nativeName;
        }
        return nativeName + " (" + englishName + ")";
    }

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
        // 1. English (India)
        register(new LanguageProfile(
                "en",
                "English",
                "English",
                "EN",
                "en-IN",
                false,
                false,
                ".",
                new String[][]{
                        {"q", "w", "e", "r", "t", "y", "u", "i", "o", "p"},
                        {"a", "s", "d", "f", "g", "h", "j", "k", "l"},
                        {"z", "x", "c", "v", "b", "n", "m"}
                },
                new String[][]{
                        {"Q", "W", "E", "R", "T", "Y", "U", "I", "O", "P"},
                        {"A", "S", "D", "F", "G", "H", "J", "K", "L"},
                        {"Z", "X", "C", "V", "B", "N", "M"}
                }
        ));

        // 2. Hindi (Devanagari) - Clean accessible layout with consonants, matras & virama
        register(new LanguageProfile(
                "hi",
                "हिन्दी",
                "Hindi",
                "हि",
                "hi-IN",
                false,
                true,
                "।",
                new String[][]{
                        {"क", "ख", "ग", "घ", "च", "छ", "ज", "झ", "ट", "ठ"},
                        {"ड", "ढ", "ण", "त", "थ", "द", "ध", "न", "प", "फ"},
                        {"ब", "भ", "म", "य", "र", "ल", "व", "श", "स", "ह"},
                        {"ा", "ि", "ी", "ु", "ू", "े", "ै", "ो", "ौ", "्"}
                },
                new String[][]{
                        {"अ", "आ", "इ", "ई", "उ", "ऊ", "ए", "ऐ", "ओ", "औ"},
                        {"अं", "अः", "ऋ", "ऑ", "ँ", "ं", "ः", "़", "ष", "ड़"},
                        {"ढ़", "क्ष", "त्र", "ज्ञ", "श्र", "ॐ", "।", "॥", "₹", "॰"},
                        {"०", "१", "२", "३", "४", "५", "६", "७", "८", "९"}
                }
        ));

        // 3. Marathi (Devanagari + ळ, ॲ, ऑ)
        register(new LanguageProfile(
                "mr",
                "मराठी",
                "Marathi",
                "म",
                "mr-IN",
                false,
                true,
                "।",
                new String[][]{
                        {"क", "ख", "ग", "घ", "च", "छ", "ज", "झ", "ट", "ठ"},
                        {"ड", "ढ", "ण", "त", "थ", "द", "ध", "न", "प", "फ"},
                        {"ब", "भ", "म", "य", "र", "ल", "ळ", "व", "श", "स"},
                        {"ा", "ि", "ी", "ु", "ू", "े", "ै", "ो", "ौ", "्"}
                },
                new String[][]{
                        {"अ", "आ", "इ", "ई", "उ", "ऊ", "ए", "ऐ", "ओ", "औ"},
                        {"ॲ", "ऑ", "ऋ", "ह", "ष", "ं", "ँ", "ः", "क्ष", "ज्ञ"},
                        {"त्र", "श्र", "ॐ", "।", "₹", "-", ",", ".", "?", "!"},
                        {"०", "१", "२", "३", "४", "५", "६", "७", "८", "९"}
                }
        ));

        // 4. Bengali
        register(new LanguageProfile(
                "bn",
                "বাংলা",
                "Bengali",
                "বা",
                "bn-IN",
                false,
                true,
                "।",
                new String[][]{
                        {"ক", "খ", "গ", "ঘ", "চ", "ছ", "জ", "ঝ", "ট", "ঠ"},
                        {"ড", "ঢ", "ণ", "ত", "থ", "দ", "ধ", "ন", "প", "ফ"},
                        {"ব", "ভ", "ম", "য", "র", "ল", "শ", "ষ", "স", "হ"},
                        {"া", "ি", "ী", "ু", "ূ", "ে", "ৈ", "ো", "ৌ", "্"}
                },
                new String[][]{
                        {"অ", "আ", "ই", "ঈ", "উ", "ঊ", "ঋ", "এ", "ঐ", "ও"},
                        {"ঔ", "ং", "ঁ", "ঃ", "ৎ", "ড়", "ঢ়", "য়", "।", "₹"},
                        {"০", "১", "২", "৩", "৪", "৫", "৬", "৭", "৮", "৯"}
                }
        ));

        // 5. Tamil
        register(new LanguageProfile(
                "ta",
                "தமிழ்",
                "Tamil",
                "த",
                "ta-IN",
                false,
                true,
                ".",
                new String[][]{
                        {"க", "ங", "ச", "ஞ", "ட", "ண", "த", "ந", "ப", "ம"},
                        {"ய", "ர", "ல", "வ", "ழ", "ள", "ற", "ன", "ஜ", "ஷ"},
                        {"ா", "ி", "ீ", "ு", "ூ", "ெ", "ே", "ை", "ொ", "்"}
                },
                new String[][]{
                        {"அ", "ஆ", "இ", "ஈ", "உ", "ஊ", "எ", "ஏ", "ஐ", "ஒ"},
                        {"ஓ", "ஔ", "ஃ", "ஸ", "ஹ", "ஶ", "ோ", "ௌ", "ௐ", "₹"},
                        {"௦", "௧", "௨", "௩", "௪", "௫", "௬", "௭", "௮", "௯"}
                }
        ));

        // 6. Telugu
        register(new LanguageProfile(
                "te",
                "తెలుగు",
                "Telugu",
                "తె",
                "te-IN",
                false,
                true,
                ".",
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
                }
        ));

        // 7. Gujarati
        register(new LanguageProfile(
                "gu",
                "ગુજરાતી",
                "Gujarati",
                "ગુ",
                "gu-IN",
                false,
                true,
                ".",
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
                }
        ));

        // 8. Punjabi (Gurmukhi)
        register(new LanguageProfile(
                "pa",
                "ਪੰਜਾਬੀ",
                "Punjabi",
                "ਪੰ",
                "pa-IN",
                false,
                true,
                "।",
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
                }
        ));

        // 9. Kannada
        register(new LanguageProfile(
                "kn",
                "ಕನ್ನಡ",
                "Kannada",
                "ಕ",
                "kn-IN",
                false,
                true,
                ".",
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
                }
        ));

        // 10. Malayalam
        register(new LanguageProfile(
                "ml",
                "മലയാളം",
                "Malayalam",
                "മ",
                "ml-IN",
                false,
                true,
                ".",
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
                }
        ));

        // 11. Urdu (RTL)
        register(new LanguageProfile(
                "ur",
                "اردو",
                "Urdu",
                "اُ",
                "ur-IN",
                true,
                false,
                "۔",
                new String[][]{
                        {"ا", "ب", "پ", "ت", "ٹ", "ث", "ج", "چ", "ح", "خ"},
                        {"د", "ڈ", "ذ", "ر", "ڑ", "ز", "ژ", "س", "ش", "ص"},
                        {"ض", "ط", "ظ", "ع", "غ", "ف", "ق", "ک", "گ", "ل"},
                        {"م", "ن", "ں", "و", "ہ", "ھ", "ء", "ی", "ے", "۔"}
                },
                new String[][]{
                        {"آ", "أ", "ؤ", "ئ", "ۃ", "ۂ", "َ", "ِ", "ُ", "ّ"},
                        {"،", "؛", "؟", "!", "-", ":", "₹", "(", ")", "\""},
                        {"۰", "۱", "۲", "۳", "۴", "۵", "۶", "۷", "۸", "۹"}
                }
        ));

        initTalkBackCharNames();
        initAlternateChars();
    }

    private static void register(LanguageProfile profile) {
        PROFILES.put(profile.id, profile);
    }

    private static void initTalkBackCharNames() {
        // Devanagari matras & marks (so TalkBack reads clearly instead of silence/symbol)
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

        // Common Indic matras across scripts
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

        // Symbols & punctuation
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
        // Hindi long-press alternates for fast typing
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

        // Punctuation & English alternates
        ALT_CHARS.put(".", new String[]{",", "?", "!", "।", ":", ";", "…"});
        ALT_CHARS.put(",", new String[]{".", "।", ";", ":", "₹", "@"});
        ALT_CHARS.put("a", new String[]{"á", "à", "â", "ä", "@"});
        ALT_CHARS.put("e", new String[]{"é", "è", "ê", "ë", "€"});
        ALT_CHARS.put("i", new String[]{"í", "ì", "î", "ï"});
        ALT_CHARS.put("o", new String[]{"ó", "ò", "ô", "ö"});
        ALT_CHARS.put("u", new String[]{"ú", "ù", "û", "ü"});
        ALT_CHARS.put("n", new String[]{"ñ"});
        ALT_CHARS.put("r", new String[]{"₹"});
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

    public static List<LanguageProfile> getAll() {
        return Collections.unmodifiableList(new ArrayList<>(PROFILES.values()));
    }

    public static List<String> getAllIds() {
        return new ArrayList<>(PROFILES.keySet());
    }

    public static List<String> getDefaultEnabledIds() {
        return Arrays.asList("hi", "en", "mr");
    }

    /**
     * Returns a TalkBack-friendly spoken label for a key character.
     */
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
