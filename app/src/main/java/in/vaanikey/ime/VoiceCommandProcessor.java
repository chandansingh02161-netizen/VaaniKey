package in.vaanikey.ime;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Parses spoken voice commands and inline punctuation in Hindi, English, and Hinglish.
 */
public final class VoiceCommandProcessor {

    public enum Action {
        NONE,
        COMMIT_TEXT,
        DELETE_LAST_WORD,
        CLEAR_ALL,
        UNDO,
        NEW_LINE,
        SPACE,
        SEND_ACTION,
        SWITCH_LANGUAGE,
        SWITCH_MODE,
        STOP_LISTENING
    }

    public static final class Result {
        public final Action action;
        public final String text;
        public final String targetLanguageId;
        public final ScriptSeparatorEngine.ScriptMode targetMode;
        public final String feedback;

        public Result(
                Action action,
                String text,
                String targetLanguageId,
                ScriptSeparatorEngine.ScriptMode targetMode,
                String feedback) {
            this.action = action;
            this.text = text;
            this.targetLanguageId = targetLanguageId;
            this.targetMode = targetMode;
            this.feedback = feedback;
        }

        public static Result commit(String text) {
            return new Result(Action.COMMIT_TEXT, text, null, null, null);
        }

        public static Result simple(Action action, String feedback) {
            return new Result(action, null, null, null, feedback);
        }

        public static Result switchLang(String langId, String feedback) {
            return new Result(Action.SWITCH_LANGUAGE, null, langId, null, feedback);
        }

        public static Result switchMode(ScriptSeparatorEngine.ScriptMode mode, String feedback) {
            return new Result(Action.SWITCH_MODE, null, null, mode, feedback);
        }
    }

    // Inline spoken punctuation phrases (longer phrases first)
    private static final Map<String, String> PUNCT_HI = new LinkedHashMap<>();
    private static final Map<String, String> PUNCT_EN = new LinkedHashMap<>();

    static {
        // Hindi spoken punctuation
        PUNCT_HI.put("विस्मयादिबोधक चिह्न", "!");
        PUNCT_HI.put("विस्मयादिबोधक चिन्ह", "!");
        PUNCT_HI.put("प्रश्नवाचक चिह्न", "?");
        PUNCT_HI.put("प्रश्नवाचक चिन्ह", "?");
        PUNCT_HI.put("क्वेश्चन मार्क", "?");
        PUNCT_HI.put("एक्सक्लेमेशन मार्क", "!");
        PUNCT_HI.put("नया पैराग्राफ", "\n\n");
        PUNCT_HI.put("नई लाइन", "\n");
        PUNCT_HI.put("नया लाइन", "\n");
        PUNCT_HI.put("पूर्ण विराम", "।");
        PUNCT_HI.put("पूर्णविराम", "।");
        PUNCT_HI.put("अल्पविराम", ",");
        PUNCT_HI.put("ब्रैकेट शुरू", " (");
        PUNCT_HI.put("ब्रैकेट बंद", ")");
        PUNCT_HI.put("फुल स्टॉप", "।");
        PUNCT_HI.put("सेमीकोलन", ";");
        PUNCT_HI.put("सेमी कोलन", ";");
        PUNCT_HI.put("कोलन", ":");
        PUNCT_HI.put("कॉमा", ",");
        PUNCT_HI.put("डंडा", "।");
        PUNCT_HI.put("डैश", " - ");
        PUNCT_HI.put("एंटर", "\n");

        // English spoken punctuation
        PUNCT_EN.put("exclamation mark", "!");
        PUNCT_EN.put("exclamation point", "!");
        PUNCT_EN.put("question mark", "?");
        PUNCT_EN.put("new paragraph", "\n\n");
        PUNCT_EN.put("new line", "\n");
        PUNCT_EN.put("newline", "\n");
        PUNCT_EN.put("full stop", ".");
        PUNCT_EN.put("open bracket", " (");
        PUNCT_EN.put("close bracket", ")");
        PUNCT_EN.put("open parenthesis", " (");
        PUNCT_EN.put("close parenthesis", ")");
        PUNCT_EN.put("semicolon", ";");
        PUNCT_EN.put("semi colon", ";");
        PUNCT_EN.put("colon", ":");
        PUNCT_EN.put("comma", ",");
        PUNCT_EN.put("period", ".");
        PUNCT_EN.put("hyphen", "-");
        PUNCT_EN.put("dash", " - ");
        PUNCT_EN.put("at sign", "@");
        PUNCT_EN.put("rupee sign", "₹");
        PUNCT_EN.put("rupees sign", "₹");
        PUNCT_EN.put("hash sign", "#");
    }

    public static Result processUtterance(
            String rawUtterance,
            String activeLanguageId,
            ScriptSeparatorEngine.ScriptMode activeMode,
            boolean enableVoiceCommands,
            boolean enableSmartPunctuation,
            boolean usePurnaViram,
            Map<String, String> customDictionary) {
        return processUtterance(
                rawUtterance,
                activeLanguageId,
                activeMode,
                enableVoiceCommands,
                enableSmartPunctuation,
                usePurnaViram,
                true,
                true,
                customDictionary);
    }

    public static Result processUtterance(
            String rawUtterance,
            String activeLanguageId,
            ScriptSeparatorEngine.ScriptMode activeMode,
            boolean enableVoiceCommands,
            boolean enableSmartPunctuation,
            boolean usePurnaViram,
            boolean autoPunctuation,
            boolean cleanFillers,
            Map<String, String> customDictionary) {
        return processUtterance(
                rawUtterance,
                activeLanguageId,
                activeMode,
                enableVoiceCommands,
                enableSmartPunctuation,
                usePurnaViram,
                autoPunctuation,
                cleanFillers,
                true,
                customDictionary);
    }

    public static Result processUtterance(
            String rawUtterance,
            String activeLanguageId,
            ScriptSeparatorEngine.ScriptMode activeMode,
            boolean enableVoiceCommands,
            boolean enableSmartPunctuation,
            boolean usePurnaViram,
            boolean autoPunctuation,
            boolean cleanFillers,
            boolean capitalizeStart,
            Map<String, String> customDictionary) {

        if (rawUtterance == null || rawUtterance.trim().isEmpty()) {
            return new Result(Action.NONE, "", null, null, null);
        }

        String trimmed = rawUtterance.trim().replaceAll("\\s+", " ");
        String lower = trimmed.toLowerCase(Locale.ROOT);

        // 1. Whole-utterance control / editing / switching commands
        if (enableVoiceCommands) {
            if (matchesAny(lower, "delete last word", "erase last word", "remove last word",
                    "पिछला शब्द हटाओ", "आखिरी शब्द हटाओ", "आखिरी शब्द मिटाओ", "एक शब्द मिटाओ", "पिछला शब्द मिटाओ")) {
                return Result.simple(Action.DELETE_LAST_WORD, "Deleted last word");
            }
            if (matchesAny(lower, "clear all", "delete all", "erase all",
                    "सब मिटाओ", "सब साफ करो", "पूरा साफ करो", "पूरा हटाओ")) {
                return Result.simple(Action.CLEAR_ALL, "Cleared text");
            }
            if (matchesAny(lower, "undo", "undo that", "वापस करो", "अंडू", "अंडू करो", "पहले जैसा करो")) {
                return Result.simple(Action.UNDO, "Undo complete");
            }
            if (matchesAny(lower, "new line", "enter", "next line", "नई लाइन", "नया लाइन", "एंटर")) {
                return Result.simple(Action.NEW_LINE, "New line");
            }
            if (matchesAny(lower, "space", "स्पेस")) {
                return Result.simple(Action.SPACE, "Space");
            }
            if (matchesAny(lower, "send message", "send", "submit", "भेजो", "सेंड करो", "भेज दो")) {
                return Result.simple(Action.SEND_ACTION, "Sent");
            }
            if (matchesAny(lower, "stop listening", "stop mic", "stop voice", "close mic",
                    "रुक जाओ", "माइक बंद करो", "सुनना बंद करो", "स्टॉप", "वॉइस बंद करो")) {
                return Result.simple(Action.STOP_LISTENING, "Voice typing stopped");
            }

            // Mode switching commands
            if (matchesAny(lower, "mixed mode", "hinglish mode", "auto mix",
                    "मिक्स मोड", "मिक्सड मोड", "हिंग्लिश मोड", "दोनों भाषा")) {
                return Result.switchMode(ScriptSeparatorEngine.ScriptMode.MIXED,
                        "Mixed script mode: native language and English separately");
            }
            if (matchesAny(lower, "pure hindi mode", "pure mode", "only native", "native mode",
                    "शुद्ध हिंदी मोड", "प्योर मोड", "केवल हिंदी", "सिर्फ हिंदी")) {
                return Result.switchMode(ScriptSeparatorEngine.ScriptMode.PURE_NATIVE,
                        "Pure native script mode");
            }

            // Language switching commands
            if (matchesAny(lower, "switch to english", "english mode", "type in english",
                    "इंग्लिश में लिखो", "अंग्रेजी में लिखो", "इंग्लिश चालू करो", "अंग्रेजी चालू करो")) {
                return Result.switchLang("en", "Switched to English");
            }
            if (matchesAny(lower, "switch to hindi", "hindi mode", "type in hindi",
                    "हिंदी में लिखो", "हिन्दी में लिखो", "हिंदी चालू करो")) {
                return Result.switchLang("hi", "Switched to Hindi");
            }
            if (matchesAny(lower, "switch to marathi", "मराठी में लिखो", "मराठी चालू करो")) {
                return Result.switchLang("mr", "Switched to Marathi");
            }
            if (matchesAny(lower, "switch to bengali", "बांग्ला में लिखो", "বাংলায় লিখুন")) {
                return Result.switchLang("bn", "Switched to Bengali");
            }
            if (matchesAny(lower, "switch to tamil", "तमिल में लिखो")) {
                return Result.switchLang("ta", "Switched to Tamil");
            }
            if (matchesAny(lower, "switch to telugu", "तेलुगु में लिखो")) {
                return Result.switchLang("te", "Switched to Telugu");
            }
            if (matchesAny(lower, "switch to gujarati", "गुजराती में लिखो")) {
                return Result.switchLang("gu", "Switched to Gujarati");
            }
            if (matchesAny(lower, "switch to punjabi", "पंजाबी में लिखो")) {
                return Result.switchLang("pa", "Switched to Punjabi");
            }
            if (matchesAny(lower, "switch to kannada", "कन्नड़ में लिखो")) {
                return Result.switchLang("kn", "Switched to Kannada");
            }
            if (matchesAny(lower, "switch to malayalam", "मलयालम में लिखो")) {
                return Result.switchLang("ml", "Switched to Malayalam");
            }
            if (matchesAny(lower, "switch to urdu", "उर्दू में लिखो")) {
                return Result.switchLang("ur", "Switched to Urdu");
            }
        }

        String processed = trimmed;

        // 2. Replace inline spoken punctuation phrases before script separation
        if (enableSmartPunctuation) {
            for (Map.Entry<String, String> e : PUNCT_HI.entrySet()) {
                if (processed.contains(e.getKey())) {
                    String replacement = e.getValue();
                    if ("।".equals(replacement) && !usePurnaViram) {
                        replacement = ".";
                    }
                    processed = processed.replace(e.getKey(), replacement);
                }
            }
            for (Map.Entry<String, String> e : PUNCT_EN.entrySet()) {
                Pattern p = Pattern.compile("(?i)\\b" + Pattern.quote(e.getKey()) + "\\b");
                processed = p.matcher(processed).replaceAll(java.util.regex.Matcher.quoteReplacement(e.getValue()));
            }
        }

        // 3. Detect actual script/language from the utterance (fixes English typing keyboard + Hindi/Indic voice input)
        String effectiveLangId = (activeMode == ScriptSeparatorEngine.ScriptMode.PURE_ENGLISH)
                ? "en"
                : ScriptSeparatorEngine.detectEffectiveLanguageId(processed, activeLanguageId);

        // 4. Separate languages into their respective scripts
        processed = ScriptSeparatorEngine.process(
                processed, effectiveLangId, activeMode, customDictionary, usePurnaViram, capitalizeStart);

        // 5. Smart on-device auto-punctuation, filler cleanup & capitalization
        if (autoPunctuation || cleanFillers) {
            String punctLangId = (activeMode == ScriptSeparatorEngine.ScriptMode.PURE_ENGLISH)
                    ? "en"
                    : ScriptSeparatorEngine.detectEffectiveLanguageId(processed, effectiveLangId);
            boolean addTerminal = autoPunctuation && !DictationSessionBuffer.endsIncomplete(processed);
            processed = AutoPunctuationEngine.apply(
                    processed,
                    punctLangId,
                    activeMode,
                    usePurnaViram,
                    cleanFillers,
                    addTerminal,
                    capitalizeStart);
        }

        // Preserve deliberate newline spacing
        processed = processed.replaceAll("[ \\t]+\\n", "\n").replaceAll("\\n[ \\t]+", "\n");

        return Result.commit(processed);
    }

    private static boolean matchesAny(String input, String... candidates) {
        String clean = input.replaceAll("[.।?!,]+$", "").trim();
        for (String c : candidates) {
            if (clean.equalsIgnoreCase(c)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Reference list of voice commands for the in-app accessible guide.
     */
    public static String[][] getGuideEntries() {
        return new String[][]{
                {"\"comma\" / \"कॉमा\" / \"अल्पविराम\"", "Inserts ,"},
                {"\"full stop\" / \"पूर्ण विराम\" / \"डंडा\"", "Inserts । (Hindi) or . (English)"},
                {"\"question mark\" / \"प्रश्नवाचक चिह्न\"", "Inserts ?"},
                {"\"exclamation mark\" / \"विस्मयादिबोधक चिह्न\"", "Inserts !"},
                {"\"new line\" / \"नई लाइन\" / \"एंटर\"", "Starts a new line"},
                {"\"new paragraph\" / \"नया पैराग्राफ\"", "Inserts two new lines"},
                {"\"delete last word\" / \"पिछला शब्द हटाओ\"", "Deletes the previous word"},
                {"\"undo\" / \"वापस करो\" / \"अंडू\"", "Undoes the last voice action"},
                {"\"clear all\" / \"सब मिटाओ\"", "Clears current input field (with Undo!)"},
                {"\"send\" / \"भेजो\"", "Presses Send / Search / Done"},
                {"\"switch to english\" / \"इंग्लिश में लिखो\"", "Switches keyboard & voice to English"},
                {"\"switch to hindi\" / \"हिंदी में लिखो\"", "Switches keyboard & voice to Hindi"},
                {"\"mixed mode\" / \"मिक्स मोड\"", "Separates Hindi (देवनागरी) & English (Latin)"},
                {"\"pure hindi mode\" / \"शुद्ध हिंदी मोड\"", "Strictly uses active language native script"},
                {"\"stop listening\" / \"रुक जाओ\" / \"माइक बंद करो\"", "Stops voice dictation"}
        };
    }
}
