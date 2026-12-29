package in.vaanikey.ime;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Self-contained JVM unit tests for VaaniKey's core language, script separation,
 * and Hindi/English voice command engines.
 */
public final class CoreEngineTests {

    private static int passed = 0;
    private static int failed = 0;

    public static void main(String[] args) {
        testLanguageProfiles();
        testMixedScriptSeparation();
        testPureNativeAndPureEnglishModes();
        testCustomDictionaryOverride();
        testInlineSpokenPunctuation();
        testVoiceCommandsHindiAndEnglish();
        testTalkBackCharNames();
        testAutoPunctuation();
        testExpandedHinglishDictionary();
        testVersionUtils();
        testDictationSessionBuffer();
        testDiagnosticLogBuffer();

        System.out.println("=================================");
        System.out.println("Tests passed: " + passed + ", failed: " + failed);
        System.out.println("=================================");
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static void testLanguageProfiles() {
        List<LanguageProfile> all = LanguageProfile.getAll();
        assertEquals("Should support 11 languages", 11, all.size());
        for (LanguageProfile lp : all) {
            assertTrue("Non-empty normalRows for " + lp.id, lp.normalRows.length >= 3);
            assertTrue("Non-empty shiftedRows for " + lp.id, lp.shiftedRows.length >= 3);
            assertTrue("Valid locale for " + lp.id, lp.voiceLocale.contains("-"));
        }
        assertTrue("Urdu must be RTL", LanguageProfile.getById("ur").isRtl);
        assertTrue("Hindi must be Indic", LanguageProfile.getById("hi").isIndic);
        assertTrue("English must not be Indic", !LanguageProfile.getById("en").isIndic);
    }

    private static void testMixedScriptSeparation() {
        String raw = "मुझे एंड्रॉयड फोन में एप्लीकेशन चाहिए जिसमें वॉइस टाइपिंग हो और टॉकबैक सपोर्ट हो।";
        String out = ScriptSeparatorEngine.process(
                raw, "hi", ScriptSeparatorEngine.ScriptMode.MIXED, new HashMap<>(), true);
        assertEquals(
                "Exact user-style Hinglish/mixed separation",
                "मुझे Android phone में application चाहिए जिसमें voice typing हो और TalkBack support हो।",
                out
        );

        String nuktaTest = "फ़ोन पर वाईफाई और ओटीपी चेक करो।";
        String nuktaOut = ScriptSeparatorEngine.process(
                nuktaTest, "hi", ScriptSeparatorEngine.ScriptMode.MIXED, new HashMap<>(), true);
        assertEquals(
                "Nukta normalized + acronym separation",
                "phone पर Wi-Fi और OTP check करो।",
                nuktaOut
        );

        String phraseTest = "मेरा टॉक बैक और व्हाट्स ऐप काम कर रहा है";
        String phraseOut = ScriptSeparatorEngine.process(
                phraseTest, "hi", ScriptSeparatorEngine.ScriptMode.MIXED, new HashMap<>(), true);
        assertEquals(
                "Multi-word brand phrases",
                "मेरा TalkBack और WhatsApp काम कर रहा है",
                phraseOut
        );
    }

    private static void testPureNativeAndPureEnglishModes() {
        String raw = "मुझे एंड्रॉयड फोन चाहिए ।";
        String pureHi = ScriptSeparatorEngine.process(
                raw, "hi", ScriptSeparatorEngine.ScriptMode.PURE_NATIVE, new HashMap<>(), true);
        assertEquals("Pure Hindi preserves Devanagari and cleans space before ।", "मुझे एंड्रॉयड फोन चाहिए।", pureHi);

        String pureHiPeriod = ScriptSeparatorEngine.process(
                raw, "hi", ScriptSeparatorEngine.ScriptMode.PURE_NATIVE, new HashMap<>(), false);
        assertEquals("Pure Hindi with period option replaces ।", "मुझे एंड्रॉयड फोन चाहिए.", pureHiPeriod);

        String pureEn = ScriptSeparatorEngine.process(
                "एंड्रॉयड फोन. न्यू अपडेट", "en", ScriptSeparatorEngine.ScriptMode.PURE_ENGLISH, new HashMap<>(), false);
        assertEquals("Pure English capitalizes sentences", "Android phone. New update", pureEn);
    }

    private static void testCustomDictionaryOverride() {
        Map<String, String> custom = new HashMap<>();
        custom.put("पायथन", "Python");
        custom.put("टॉकबैक", "TalkBack Pro");
        custom.put("मेरा ऐप", "VaaniKey");

        String out = ScriptSeparatorEngine.process(
                "मेरा ऐप पायथन और टॉकबैक के साथ",
                "hi",
                ScriptSeparatorEngine.ScriptMode.MIXED,
                custom,
                true);
        assertEquals("Custom dictionary overrides built-in", "VaaniKey Python और TalkBack Pro के साथ", out);
    }

    private static void testInlineSpokenPunctuation() {
        VoiceCommandProcessor.Result hiRes = VoiceCommandProcessor.processUtterance(
                "नमस्ते कॉमा आप कैसे हैं प्रश्नवाचक चिह्न",
                "hi", ScriptSeparatorEngine.ScriptMode.MIXED, true, true, true, new HashMap<>());
        assertEquals("Hindi inline punctuation action", VoiceCommandProcessor.Action.COMMIT_TEXT, hiRes.action);
        assertEquals("Hindi inline punctuation text", "नमस्ते, आप कैसे हैं?", hiRes.text);

        VoiceCommandProcessor.Result enRes = VoiceCommandProcessor.processUtterance(
                "hello comma how are you question mark",
                "en", ScriptSeparatorEngine.ScriptMode.PURE_ENGLISH, true, true, false, new HashMap<>());
        assertEquals("English inline punctuation text", "Hello, how are you?", enRes.text);

        VoiceCommandProcessor.Result nlRes = VoiceCommandProcessor.processUtterance(
                "पहली लाइन नई लाइन दूसरी लाइन पूर्ण विराम",
                "hi", ScriptSeparatorEngine.ScriptMode.MIXED, true, true, true, new HashMap<>());
        assertEquals("Inline newline + purna viram", "पहली लाइन।\nदूसरी लाइन।", nlRes.text);
    }

    private static void testVoiceCommandsHindiAndEnglish() {
        checkCmd("पिछला शब्द हटाओ", VoiceCommandProcessor.Action.DELETE_LAST_WORD, null, null);
        checkCmd("delete last word", VoiceCommandProcessor.Action.DELETE_LAST_WORD, null, null);
        checkCmd("सब मिटाओ", VoiceCommandProcessor.Action.CLEAR_ALL, null, null);
        checkCmd("clear all", VoiceCommandProcessor.Action.CLEAR_ALL, null, null);
        checkCmd("वापस करो", VoiceCommandProcessor.Action.UNDO, null, null);
        checkCmd("undo", VoiceCommandProcessor.Action.UNDO, null, null);
        checkCmd("भेजो", VoiceCommandProcessor.Action.SEND_ACTION, null, null);
        checkCmd("send", VoiceCommandProcessor.Action.SEND_ACTION, null, null);
        checkCmd("माइक बंद करो", VoiceCommandProcessor.Action.STOP_LISTENING, null, null);
        checkCmd("stop listening", VoiceCommandProcessor.Action.STOP_LISTENING, null, null);
        checkCmd("इंग्लिश में लिखो", VoiceCommandProcessor.Action.SWITCH_LANGUAGE, "en", null);
        checkCmd("हिंदी में लिखो", VoiceCommandProcessor.Action.SWITCH_LANGUAGE, "hi", null);
        checkCmd("मिक्स मोड", VoiceCommandProcessor.Action.SWITCH_MODE, null, ScriptSeparatorEngine.ScriptMode.MIXED);
        checkCmd("शुद्ध हिंदी मोड", VoiceCommandProcessor.Action.SWITCH_MODE, null, ScriptSeparatorEngine.ScriptMode.PURE_NATIVE);
    }

    private static void testTalkBackCharNames() {
        assertEquals("Hindi matra spoken name (EN)", "aa ki matra", LanguageProfile.getSpokenName("ा", false));
        assertEquals("Hindi matra spoken name (HI)", "आ की मात्रा", LanguageProfile.getSpokenName("ा", true));
        assertEquals("Purna viram spoken name (HI)", "पूर्ण विराम", LanguageProfile.getSpokenName("।", true));
        assertEquals("Rupee sign spoken name", "Indian Rupee sign", LanguageProfile.getSpokenName("₹", false));
        assertTrue("क has alternate nukta chars", LanguageProfile.getAlternateChars("क").length >= 1);
    }

    private static void testAutoPunctuation() {
        // Hindi greeting + question + filler + mixed script
        VoiceCommandProcessor.Result r1 = VoiceCommandProcessor.processUtterance(
                "नमस्ते उम्म क्या आप मुझे एंड्रॉयड फोन में वॉइस टाइपिंग दे सकते हैं लेकिन बिना पैसा खर्च किए",
                "hi", ScriptSeparatorEngine.ScriptMode.MIXED, true, true, true, true, true, new HashMap<>());
        assertEquals(
                "Greeting comma + filler removal + clause comma + question mark + mixed script",
                "नमस्ते, क्या आप मुझे Android phone में voice typing दे सकते हैं, लेकिन बिना पैसा खर्च किए?",
                r1.text
        );

        // Indirect statement should NOT get a false question mark
        String indirect = AutoPunctuationEngine.apply(
                "मुझे पता है कि वह कब आएगा",
                "hi", ScriptSeparatorEngine.ScriptMode.MIXED, true, true, true);
        assertEquals("Indirect statement uses । not ?", "मुझे पता है कि वह कब आएगा।", indirect);

        // English question + pronoun I capitalization
        String enQ = AutoPunctuationEngine.apply(
                "hello can i use this voice keyboard tomorrow",
                "en", ScriptSeparatorEngine.ScriptMode.PURE_ENGLISH, false, true, true);
        assertEquals("English greeting comma + I capitalization + ?", "Hello, can I use this voice keyboard tomorrow?", enQ);

        // English clause comma + stutter removal + exclamation
        String enStmt = AutoPunctuationEngine.apply(
                "i i want to test this umm but it needs internet",
                "en", ScriptSeparatorEngine.ScriptMode.PURE_ENGLISH, false, true, true);
        assertEquals("English stutter/filler cleanup + clause comma + period", "I want to test this, but it needs internet.", enStmt);

        String excl = AutoPunctuationEngine.apply(
                "वाह बहुत बढ़िया काम किया",
                "hi", ScriptSeparatorEngine.ScriptMode.MIXED, true, true, true);
        assertEquals("Hindi exclamation detection", "वाह बहुत बढ़िया काम किया!", excl);

        // Intentional Hindi repeats must be preserved
        String repeat = AutoPunctuationEngine.apply(
                "आप धीरे धीरे और बार बार बोल सकते हैं",
                "hi", ScriptSeparatorEngine.ScriptMode.MIXED, true, true, true);
        assertEquals("Intentional Hindi repeats preserved", "आप धीरे धीरे और बार बार बोल सकते हैं।", repeat);

        // Currency & percentage formatting
        String num = AutoPunctuationEngine.apply(
                "इसकी कीमत ₹ 500 और डिस्काउंट 50 प्रतिशत है",
                "hi", ScriptSeparatorEngine.ScriptMode.MIXED, true, true, true);
        assertEquals("Currency and percent formatting", "इसकी कीमत ₹500 और डिस्काउंट 50% है।", num);

        // Never double-punctuate already formatted recognizer output
        String preformatted = AutoPunctuationEngine.apply(
                "नमस्ते, आप कैसे हैं?",
                "hi", ScriptSeparatorEngine.ScriptMode.MIXED, true, true, true);
        assertEquals("Preserve already-formatted Android 13+ output", "नमस्ते, आप कैसे हैं?", preformatted);
    }

    private static void testExpandedHinglishDictionary() {
        String raw = "अब ऑटोमैटिक पंक्चुएशन और एक्यूरेसी के साथ रियलटाइम वॉइस टाइपिंग ऑनस्क्रीन कीज़ पर अवेलेबल है";
        String out = ScriptSeparatorEngine.process(
                raw, "hi", ScriptSeparatorEngine.ScriptMode.MIXED, new HashMap<>(), true);
        assertEquals(
                "Expanded Hinglish vocabulary separation",
                "अब automatic punctuation और accuracy के साथ real-time voice typing on-screen keys पर available है",
                out
        );
        assertTrue("Built-in dictionary should have 550+ entries",
                ScriptSeparatorEngine.getBuiltInDictionarySize() >= 550);
    }

    private static void testVersionUtils() {
        assertTrue("1.1.0 newer than 1.0.1", VersionUtils.isNewerVersion("v1.1.0", "1.0.1"));
        assertTrue("1.0.2 newer than 1.0.1", VersionUtils.isNewerVersion("1.0.2", "1.0.1"));
        assertTrue("2.0.0 newer than 1.9.9", VersionUtils.isNewerVersion("v2.0.0", "1.9.9"));
        assertTrue("1.1.0 not newer than 1.1.0", !VersionUtils.isNewerVersion("v1.1.0", "1.1.0"));
        assertTrue("1.0.0 not newer than 1.1.0", !VersionUtils.isNewerVersion("v1.0.0", "1.1.0"));
        assertTrue("1.1.0-beta not newer than 1.1.0", !VersionUtils.isNewerVersion("v1.1.0-beta", "1.1.0"));
        assertEquals("Normalize tag", "1.2.3", VersionUtils.normalizeTag("v1.2.3"));
        assertEquals("Format KB", "97 KB", VersionUtils.formatBytes(99137));
        assertEquals("Format MB", "1.50 MB", VersionUtils.formatBytes(1572864));
    }

    private static void testDictationSessionBuffer() {
        DictationSessionBuffer buf = new DictationSessionBuffer();

        // 1. Boundary overlap deduplication across chunks
        String c1 = buf.deduplicateAndRecord("मुझे एक अच्छा");
        assertEquals("First chunk unchanged", "मुझे एक अच्छा", c1);
        String c2 = buf.deduplicateAndRecord("अच्छा फोन चाहिए");
        assertEquals("Overlapping word stripped", "फोन चाहिए", c2);

        // 2. Full duplicate echo dropped
        String echo = buf.deduplicateAndRecord("फोन चाहिए");
        assertEquals("Exact echo chunk dropped", "", echo);

        // 3. Multi-word overlap stripped
        buf.resetSession();
        buf.deduplicateAndRecord("I want to test long voice");
        String eng2 = buf.deduplicateAndRecord("long voice dictation today");
        assertEquals("Multi-word overlap stripped", "dictation today", eng2);

        // 4. Partial rescue works once and never double-commits
        buf.resetSession();
        buf.updatePartial("मेरा लंबा वाक्य अधूरा");
        assertTrue("Has uncommitted partial", buf.hasUncommittedPartial());
        assertEquals("Partial rescued once", "मेरा लंबा वाक्य अधूरा", buf.consumePartialForRescue());
        assertEquals("Second rescue is empty", "", buf.consumePartialForRescue());

        // 5. Incomplete sentence ending guards prevent premature full stop / purna viram
        assertTrue("Hindi postposition 'में' is incomplete", DictationSessionBuffer.endsIncomplete("मुझे Android phone में"));
        assertTrue("Hindi conjunction 'और' is incomplete", DictationSessionBuffer.endsIncomplete("आप आइए और"));
        assertTrue("English 'because' is incomplete", DictationSessionBuffer.endsIncomplete("I stopped because"));
        assertTrue("Complete sentence is not incomplete", !DictationSessionBuffer.endsIncomplete("मुझे Android phone चाहिए"));

        // 6. VoiceCommandProcessor skips premature । on incomplete mid-sentence pause
        VoiceCommandProcessor.Result mid = VoiceCommandProcessor.processUtterance(
                "मुझे Android phone में",
                "hi", ScriptSeparatorEngine.ScriptMode.MIXED, true, true, true, true, true, new java.util.HashMap<>());
        assertEquals("No premature । on incomplete chunk", "मुझे Android phone में", mid.text);
    }

    private static void testDiagnosticLogBuffer() {
        DiagnosticLogBuffer buf = new DiagnosticLogBuffer(50);
        buf.add(DiagnosticLogBuffer.Category.VOICE, "SESSION_START", "#1 T0:full locale=hi-IN");
        buf.add(DiagnosticLogBuffer.Category.ERROR, "VOICE_ERR", "Speech engine busy (8)");
        buf.add(DiagnosticLogBuffer.Category.TEXT, "COMMIT", "ok=true out=\"नमस्ते\" (len=6)");

        assertEquals("Total entries", 3, buf.size());
        assertEquals("Error count", 1, buf.countByCategory(DiagnosticLogBuffer.Category.ERROR));
        assertEquals("Voice filter count", 1, buf.getEntries(DiagnosticLogBuffer.Category.VOICE, true).size());

        // Newest-first ordering check
        List<DiagnosticLogBuffer.Entry> newest = buf.getEntries(DiagnosticLogBuffer.Category.ALL, true);
        assertEquals("Newest entry first", "COMMIT", newest.get(0).tag);
        assertEquals("Oldest entry last", "SESSION_START", newest.get(2).tag);

        // Password redaction and text-disabled redaction
        assertEquals("Password redacted", "[REDACTED:password]",
                DiagnosticLogBuffer.describeText("secret123", true, true));
        assertEquals("Text disabled shows length only", "<len=6>",
                DiagnosticLogBuffer.describeText("नमस्ते", false, false));
        assertEquals("Text escaped cleanly", "\"a\\nb\" (len=3)",
                DiagnosticLogBuffer.describeText("a\nb", true, false));

        // Candidate formatting with confidence scores
        List<String> cands = java.util.Arrays.asList("मुझे घर जाना है", "मुझे घर जाना");
        float[] scores = new float[]{0.92f, 0.71f};
        String candStr = DiagnosticLogBuffer.describeCandidates(cands, scores, true, false);
        assertTrue("Candidates contain #0", candStr.contains("#0=\"मुझे घर जाना है\" (len=15) conf=0.92"));
        assertTrue("Candidates contain #1", candStr.contains("#1=\"मुझे घर जाना\" (len=12) conf=0.71"));

        // Line formatting and round-trip parsing
        String line = newest.get(1).formatLine();
        DiagnosticLogBuffer.Entry parsed = DiagnosticLogBuffer.parseLine(line);
        assertTrue("Parsed entry not null", parsed != null);
        assertEquals("Parsed category", DiagnosticLogBuffer.Category.ERROR, parsed.category);
        assertEquals("Parsed tag", "VOICE_ERR", parsed.tag);
        assertEquals("Parsed message", "Speech engine busy (8)", parsed.message);

        // Bounded ring buffer evicts oldest entries
        for (int i = 0; i < 60; i++) {
            buf.add(DiagnosticLogBuffer.Category.IME, "EVT", "msg-" + i);
        }
        assertEquals("Buffer stays bounded at max 50", 50, buf.size());
        assertEquals("Newest retained", "msg-59", buf.getEntries(DiagnosticLogBuffer.Category.ALL, true).get(0).message);

        // Report contains header and entries
        String report = buf.formatReport("HEADER", DiagnosticLogBuffer.Category.IME);
        assertTrue("Report has header", report.startsWith("HEADER\n"));
        assertTrue("Report has entry", report.contains("[IME/EVT] msg-59"));
    }

    private static void checkCmd(
            String utterance,
            VoiceCommandProcessor.Action expectedAction,
            String expectedLang,
            ScriptSeparatorEngine.ScriptMode expectedMode) {
        VoiceCommandProcessor.Result r = VoiceCommandProcessor.processUtterance(
                utterance, "hi", ScriptSeparatorEngine.ScriptMode.MIXED, true, true, true, new HashMap<>());
        assertEquals("Command action for '" + utterance + "'", expectedAction, r.action);
        if (expectedLang != null) {
            assertEquals("Target lang for '" + utterance + "'", expectedLang, r.targetLanguageId);
        }
        if (expectedMode != null) {
            assertEquals("Target mode for '" + utterance + "'", expectedMode, r.targetMode);
        }
    }

    private static void assertEquals(String name, Object expected, Object actual) {
        if (expected == null ? actual == null : expected.equals(actual)) {
            passed++;
        } else {
            failed++;
            System.err.println("FAIL [" + name + "]: expected=<" + expected + "> actual=<" + actual + ">");
        }
    }

    private static void assertTrue(String name, boolean condition) {
        if (condition) {
            passed++;
        } else {
            failed++;
            System.err.println("FAIL [" + name + "]: expected true");
        }
    }
}
