package in.vaanikey.ime;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Zero-cost, instant, on-device automatic punctuation, capitalization,
 * filler cleanup, and sentence-formatting engine for Hindi, Hinglish, and English.
 *
 * Works seamlessly on top of Android SpeechRecognizer (with API 33+ EXTRA_ENABLE_FORMATTING)
 * and never double-punctuates text that is already formatted by the recognizer.
 */
public final class AutoPunctuationEngine {

    private static final Set<String> HI_INTENTIONAL_REPEATS = new HashSet<>(Arrays.asList(
            "धीरे", "साथ", "अलग", "बार", "छोटे", "बड़े", "छोटा", "बड़ा", "कभी", "कहीं",
            "अच्छे", "अच्छा", "जल्दी", "अभी", "थोड़ा", "थोड़े", "बहुत", "एक", "दो", "तीन",
            "अपना", "अपने", "अपनी", "क्या", "कौन", "कैसे", "कहाँ", "कहां", "सब", "घर",
            "दिन", "रात", "साल", "महीने", "हफ्ते", "रोज़", "रोज", "हर", "कुछ", "कोई",
            "पास", "दूर", "ऊपर", "नीचे", "आगे", "पीछे", "पहले", "बाद", "फिर", "बस", "हाँ", "हां", "ना", "नहीं"
    ));

    private static final Set<String> HI_CLAUSE_STARTERS = new HashSet<>(Arrays.asList(
            "लेकिन", "परंतु", "मगर", "क्योंकि", "इसलिए", "हालाँकि", "हालांकि", "जबकि",
            "बल्कि", "अर्थात", "यानी", "मतलब", "वरना", "अन्यथा", "फिर भी", "इसके अलावा"
    ));

    private static final Set<String> EN_CLAUSE_STARTERS = new HashSet<>(Arrays.asList(
            "but", "because", "however", "although", "though", "therefore", "otherwise",
            "meanwhile", "moreover", "instead", "unless"
    ));

    private static final Set<String> HI_QUESTION_WORDS = new HashSet<>(Arrays.asList(
            "क्या", "क्यों", "कब", "कहाँ", "कहां", "कैसे", "कैसा", "कैसी", "कौन",
            "किसने", "किसको", "किसका", "किसकी", "किसके", "किसलिए", "कितना", "कितनी",
            "कितने", "किधर", "किसे"
    ));

    private static final Set<String> HI_INDIRECT_GUARD = new HashSet<>(Arrays.asList(
            "जानता", "जानती", "जानते", "जानना", "जानने",
            "पता", "समझ", "समझा", "समझता", "समझती", "समझते",
            "बताना", "बताया", "बता",
            "देखना", "देखो", "देखते", "देखता", "देखती", "देखें", "देखेंगे",
            "देखा", "देखी", "देखे", "देखने",
            "देखूंगा", "देखूँगा", "देखूंगी", "देखूँगी",
            "दिखाता", "दिखाती", "दिखाते",
            "चेक", "टेस्ट", "check", "test",
            "सुना", "याद", "भूल", "पूछा", "पूछ", "जब"
    ));

    private static final Set<String> EN_QUESTION_STARTERS = new HashSet<>(Arrays.asList(
            "what", "what's", "why", "when", "where", "where's", "who", "who's", "whom",
            "whose", "which", "how", "how's", "is", "are", "was", "were", "can", "could",
            "will", "would", "shall", "should", "do", "does", "did", "have", "has", "had"
    ));

    private static final Set<String> GREETING_SINGLE = new HashSet<>(Arrays.asList(
            "नमस्ते", "नमस्कार", "हेलो", "हैलो", "हाय", "हाई", "प्रणाम", "सलाम",
            "हाँ", "हां", "नहीं", "अच्छा", "सुनो", "सुनिए", "देखो", "देखिए",
            "hello", "hi", "hey", "yes", "yeah", "nope", "well", "please", "sorry",
            "thanks", "okay", "ok", "listen"
    ));

    private static final String[] GREETING_PHRASES = {
            "जी हाँ", "जी हां", "जी नहीं", "ठीक है", "माफ कीजिए", "माफ़ कीजिए",
            "शुक्रिया", "धन्यवाद", "good morning", "good afternoon", "good evening",
            "good night", "thank you", "excuse me"
    };

    private static final String[] EXCLAMATION_MARKERS = {
            "वाह", "अरे वाह", "शाबाश", "बधाई हो", "बधाई", "मुबारक हो", "मुबारक",
            "कमाल है", "बहुत बढ़िया", "जबरदस्त", "wow", "hurrah", "congratulations",
            "happy birthday", "happy new year", "awesome", "amazing", "fantastic", "great job"
    };

    private static final Set<String> FILLER_WORDS = new HashSet<>(Arrays.asList(
            "उम्म", "उम", "अम्म", "एम्म", "हम्म", "umm", "um", "uhh", "uh", "erm", "hmm"
    ));

    /**
     * Applies smart filler cleanup, clause commas, greeting commas,
     * question/exclamation/full-stop detection, currency/percent polish, and English casing.
     */
    public static String apply(
            String input,
            String languageId,
            ScriptSeparatorEngine.ScriptMode mode,
            boolean usePurnaViramForIndic,
            boolean cleanFillers,
            boolean addTerminalPunctuation) {
        return apply(input, languageId, mode, usePurnaViramForIndic, cleanFillers, addTerminalPunctuation, true);
    }

    public static String apply(
            String input,
            String languageId,
            ScriptSeparatorEngine.ScriptMode mode,
            boolean usePurnaViramForIndic,
            boolean cleanFillers,
            boolean addTerminalPunctuation,
            boolean capitalizeStart) {

        if (input == null || input.trim().isEmpty()) {
            return "";
        }

        // Process line-by-line so intentional newlines stay intact
        String[] lines = input.split("\n", -1);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) out.append('\n');
            String line = lines[i].trim();
            if (line.isEmpty()) continue;
            boolean lineStartsSentence = (i == 0) ? capitalizeStart : true;
            out.append(formatLine(line, languageId, mode, usePurnaViramForIndic,
                    cleanFillers, addTerminalPunctuation, lineStartsSentence));
        }
        return out.toString();
    }

    private static String formatLine(
            String raw,
            String languageId,
            ScriptSeparatorEngine.ScriptMode mode,
            boolean usePurnaViramForIndic,
            boolean cleanFillers,
            boolean addTerminalPunctuation,
            boolean capitalizeStart) {

        String text = raw.replaceAll("[ \\t]+", " ").trim();

        // 1. Optional filler & accidental stutter cleanup
        if (cleanFillers) {
            text = removeFillersAndStutters(text);
        }

        if (text.isEmpty()) return "";

        // 1b. Fix unambiguous Hindi ASR homophone slip ("कैसे कम कर रहा है" -> "कैसे काम कर रहा है")
        // Never touches valid uses like "वजन कम कर रहा है" or "आवाज कम कर रहा है".
        text = text.replaceAll(
                "(?<![\\p{L}\\p{M}])(कैसे|कैसा|सही|अच्छा|बढ़िया|ठीक)\\s+कम\\s+(कर\\s+(?:रहा|रही|रहे|ता|ती|ते)|करेगा|करेगी|करेंगे|करता|करती|करते)(?![\\p{L}\\p{M}])",
                "$1 काम $2");

        // 2. Clean common currency & percent formatting
        text = text.replaceAll("₹\\s+(\\d)", "₹$1");
        text = text.replaceAll("(\\d+)\\s+(?:प्रतिशत|(?i)percent)(?![\\p{L}\\p{M}])", "$1%");
        text = text.replaceAll("(?i)\\b([0-9]+(?::[0-9]{2})?)\\s*a\\.?\\s*m\\.?\\b", "$1 a.m.");
        text = text.replaceAll("(?i)\\b([0-9]+(?::[0-9]{2})?)\\s*p\\.?\\s*m\\.?\\b", "$1 p.m.");

        // 3. Preserve already-formatted sentences from Google's API 33+ recognizer
        boolean hasExistingTerminal = endsWithTerminalPunct(text);
        boolean hasInternalPunct = text.contains(",") || text.contains("?") || text.contains("!")
                || text.contains(";") || text.contains(":") || text.contains("।");

        if (!hasInternalPunct) {
            if (capitalizeStart) {
                text = insertGreetingComma(text);
            }
            text = insertClauseCommas(text);
        }

        // 4. Add terminal punctuation if missing and enabled
        if (addTerminalPunctuation && !hasExistingTerminal && text.split("\\s+").length >= 2) {
            String term = chooseTerminalPunctuation(text, languageId, mode, usePurnaViramForIndic);
            text = text + term;
        } else if (addTerminalPunctuation && !hasExistingTerminal && isExclamation(text)) {
            text = text + "!";
        }

        // 5. Cleanup spacing around punctuation & prevent accidental double marks
        text = text.replaceAll("\\s+([,.?!:;।॥)\\]،؟۔])", "$1");
        text = text.replaceAll("([(\\[])\\s+", "$1");
        text = text.replaceAll("([,।.?!]){2,}", "$1");
        text = text.replaceAll(" {2,}", " ").trim();

        // 6. Smart English pronoun "I" & sentence-start capitalization
        text = capitalizeEnglishPronounI(text);
        if (capitalizeStart
                && (mode == ScriptSeparatorEngine.ScriptMode.PURE_ENGLISH || startsWithAsciiLetter(text))) {
            text = ScriptSeparatorEngine.capitalizeSentenceStart(text);
        }

        return text;
    }

    private static String removeFillersAndStutters(String text) {
        String[] tokens = text.split("\\s+");
        StringBuilder sb = new StringBuilder();
        String prevNormalized = null;
        int kept = 0;

        for (String tok : tokens) {
            String bare = tok.replaceAll("[,.?!:;।॥]+$", "").toLowerCase(Locale.ROOT);
            if (FILLER_WORDS.contains(bare) && tokens.length > 1) {
                continue;
            }
            if (prevNormalized != null && !bare.isEmpty() && bare.equals(prevNormalized)
                    && !HI_INTENTIONAL_REPEATS.contains(bare) && bare.length() >= 1) {
                // Skip accidental stutter duplicate (e.g. "i i", "the the", "मैं मैं")
                continue;
            }
            if (kept > 0) sb.append(' ');
            sb.append(tok);
            prevNormalized = bare;
            kept++;
        }
        return sb.toString().trim();
    }

    private static String insertGreetingComma(String text) {
        String lower = text.toLowerCase(Locale.ROOT);

        for (String phrase : GREETING_PHRASES) {
            if (lower.startsWith(phrase + " ")) {
                int split = phrase.length();
                if (split < text.length() && !isPunct(text.charAt(split))) {
                    return text.substring(0, split) + "," + text.substring(split);
                }
            }
        }

        int firstSpace = text.indexOf(' ');
        if (firstSpace > 0) {
            String firstWord = text.substring(0, firstSpace);
            String firstLower = firstWord.toLowerCase(Locale.ROOT);
            if (GREETING_SINGLE.contains(firstWord) || GREETING_SINGLE.contains(firstLower)) {
                return firstWord + "," + text.substring(firstSpace);
            }
        }
        return text;
    }

    private static String insertClauseCommas(String text) {
        String[] tokens = text.split("\\s+");
        if (tokens.length < 4) return text;

        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < tokens.length; i++) {
            String tok = tokens[i];
            String lower = tok.toLowerCase(Locale.ROOT);
            boolean isStarter = (i >= 2 && i < tokens.length - 1)
                    && (HI_CLAUSE_STARTERS.contains(tok) || EN_CLAUSE_STARTERS.contains(lower));

            if (isStarter) {
                // Append comma to previous word unless it already has punctuation
                if (sb.length() > 0 && !isPunct(sb.charAt(sb.length() - 1))) {
                    sb.append(',');
                }
            }
            if (i > 0) sb.append(' ');
            sb.append(tok);
        }
        return sb.toString();
    }

    private static String chooseTerminalPunctuation(
            String text,
            String languageId,
            ScriptSeparatorEngine.ScriptMode mode,
            boolean usePurnaViramForIndic) {

        if (isExclamation(text)) {
            return "!";
        }
        if (isQuestion(text)) {
            return "?";
        }
        LanguageProfile profile = LanguageProfile.getById(languageId);
        if (mode == ScriptSeparatorEngine.ScriptMode.PURE_ENGLISH) {
            return ".";
        }
        if (profile.isIndic && usePurnaViramForIndic && containsIndicScript(text)) {
            return profile.purnaViram;
        }
        if ("ur".equals(profile.id)) {
            return profile.purnaViram;
        }
        return ".";
    }

    public static boolean isExclamation(String text) {
        String lower = text.toLowerCase(Locale.ROOT).trim();
        for (String marker : EXCLAMATION_MARKERS) {
            if (lower.equals(marker) || lower.startsWith(marker + " ") || lower.startsWith(marker + ",")) {
                return true;
            }
        }
        return false;
    }

    public static boolean isQuestion(String text) {
        String clean = text.replaceAll("[,.;:!।॥]+", " ").trim();
        String lower = clean.toLowerCase(Locale.ROOT);
        String[] words = lower.split("\\s+");
        if (words.length == 0) return false;

        String first = words[0];
        String last = words[words.length - 1];

        // 1. Tag questions at the very end in Hindi/Hinglish/English
        if (last.equals("क्या") || last.equals("right") || last.equals("हैना")
                || lower.endsWith("है ना") || lower.endsWith("नहीं क्या") || lower.endsWith("सही है ना")
                || lower.endsWith("ठीक है ना") || lower.endsWith("kya") || lower.endsWith("hai na")) {
            return true;
        }

        // 2. Hindi question word check (avoid indirect statements like "मुझे पता है कि कब आना है")
        boolean hasIndirectGuard = false;
        for (String w : words) {
            if (HI_INDIRECT_GUARD.contains(w)) {
                hasIndirectGuard = true;
                break;
            }
        }
        if (!hasIndirectGuard) {
            // Check "क्या" at start or Hindi WH words anywhere (except inside indirect clauses)
            if (HI_QUESTION_WORDS.contains(first)) {
                return true;
            }
            for (int i = 1; i < words.length; i++) {
                String w = words[i];
                if (!w.equals("क्या") && HI_QUESTION_WORDS.contains(w)) {
                    return true;
                }
            }
            // "क्या" right after comma/greeting (e.g., "नमस्ते, क्या आप...")
            if (text.contains(", क्या ") || text.contains(",क्या ")) {
                return true;
            }
        }

        // 3. English question starters
        if (EN_QUESTION_STARTERS.contains(first) && words.length >= 2) {
            // Guard against declarative statements like "I know what..." or "How nice..."
            if (first.equals("how") && words.length >= 2
                    && (words[1].equals("nice") || words[1].equals("cool") || words[1].equals("great"))) {
                return false;
            }
            if ((first.equals("is") || first.equals("are") || first.equals("can") || first.equals("will")
                    || first.equals("do") || first.equals("does") || first.equals("did"))
                    && words.length >= 3) {
                return true;
            }
            if (first.equals("what") || first.equals("why") || first.equals("when")
                    || first.equals("where") || first.equals("who") || first.equals("whom")
                    || first.equals("whose") || first.equals("which") || first.equals("how")
                    || first.endsWith("'s")) {
                return !lower.contains(" know ") && !lower.contains(" told ");
            }
        }

        // 4. Question after greeting comma in English (e.g., "Hello, how are you")
        int commaIdx = text.indexOf(',');
        if (commaIdx > 0 && commaIdx + 2 < text.length()) {
            String afterComma = text.substring(commaIdx + 1).trim();
            if (!afterComma.equals(text)) {
                return isQuestion(afterComma);
            }
        }

        return false;
    }

    private static String capitalizeEnglishPronounI(String text) {
        Pattern p = Pattern.compile("(?<![\\p{L}\\p{N}])i(?=(?:'[a-z]+)?(?![\\p{L}\\p{N}]))");
        Matcher m = p.matcher(text);
        return m.replaceAll("I");
    }

    private static boolean startsWithAsciiLetter(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isLetter(c)) {
                return c < 128;
            }
        }
        return false;
    }

    public static boolean containsIndicScript(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= '\u0900' && c <= '\u0D7F') {
                return true;
            }
        }
        return false;
    }

    public static boolean endsWithTerminalPunct(String text) {
        if (text == null || text.isEmpty()) return false;
        char last = text.charAt(text.length() - 1);
        return last == '.' || last == '।' || last == '॥' || last == '?' || last == '!'
                || last == '۔' || last == '؟' || last == ':';
    }

    private static boolean isPunct(char c) {
        return c == ',' || c == '.' || c == '?' || c == '!' || c == ';' || c == ':'
                || c == '।' || c == '॥' || c == '،' || c == '؟' || c == '۔';
    }
}
