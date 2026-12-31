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
        testHinglishHomophoneAndLogRegression();
        testMultiScriptMixedVoiceSeparation();

        System.out.println("=================================");
        System.out.println("Tests passed: " + passed + ", failed: " + failed);
        System.out.println("=================================");
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static void testLanguageProfiles() {
        List<LanguageProfile> all = LanguageProfile.getAll();
        assertEquals("Should support 57 languages", 57, all.size());
        for (LanguageProfile lp : all) {
            assertTrue("Non-empty normalRows for " + lp.id, lp.normalRows.length >= 3);
            assertTrue("Non-empty shiftedRows for " + lp.id, lp.shiftedRows.length >= 3);
            assertTrue("Valid locale for " + lp.id, lp.voiceLocale.contains("-"));
            assertTrue("Has available layouts for " + lp.id, lp.availableLayouts.length >= 1);
            assertTrue("Layout rows valid for " + lp.id, lp.getRowsForLayout(lp.availableLayouts[0], false).length >= 3);
        }
        // Verify all 22 Scheduled Languages of India + Hinglish exist
        String[] scheduledIndia = {"as", "bn", "brx", "doi", "gu", "hi", "kn", "ks", "kok", "mai",
                "ml", "mni", "mr", "ne", "or", "pa", "sa", "sat", "sd", "ta", "te", "ur"};
        for (String id : scheduledIndia) {
            assertTrue("Indian scheduled language present: " + id, LanguageProfile.containsId(id));
        }
        assertTrue("Hinglish present", LanguageProfile.containsId("hi-en"));
        assertTrue("Urdu must be RTL", LanguageProfile.getById("ur").isRtl);
        assertTrue("Arabic must be RTL", LanguageProfile.getById("ar").isRtl);
        assertTrue("Hebrew must be RTL", LanguageProfile.getById("he").isRtl);
        assertTrue("Hindi must be Indic", LanguageProfile.getById("hi").isIndic);
        assertTrue("English must not be Indic", !LanguageProfile.getById("en").isIndic);
        assertEquals("French default layout is AZERTY", "a",
                LanguageProfile.getById("fr").getRowsForLayout("azerty", false)[0][0]);
        assertEquals("German QWERTZ has z in top row", "z",
                LanguageProfile.getById("de").getRowsForLayout("qwertz", false)[0][5]);
        assertTrue("Search finds Tamil", !LanguageProfile.search("tamil").isEmpty());
        assertTrue("Search finds Arabic by script", !LanguageProfile.search("arabic").isEmpty());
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
        DiagnosticLogBuffer.Entry e1 = buf.add(DiagnosticLogBuffer.Category.VOICE, "SESSION_START", "main", "C1-S1 T0:full locale=hi-IN");
        DiagnosticLogBuffer.Entry e2 = buf.add(DiagnosticLogBuffer.Category.ERROR, "VOICE_ERR", "main", "Speech engine busy (8)");
        DiagnosticLogBuffer.Entry e3 = buf.add(DiagnosticLogBuffer.Category.TEXT, "COMMIT", "main", "ok=true out=\"नमस्ते\" (len=6)");
        DiagnosticLogBuffer.Entry e4 = buf.add(DiagnosticLogBuffer.Category.CRASH, "UNCAUGHT", "worker-1", "NullPointerException\nline2");

        assertEquals("Total entries", 4, buf.size());
        assertEquals("Error count", 1, buf.countByCategory(DiagnosticLogBuffer.Category.ERROR));
        assertEquals("Crash count", 1, buf.countByCategory(DiagnosticLogBuffer.Category.CRASH));
        assertEquals("Voice filter count", 1, buf.getEntries(DiagnosticLogBuffer.Category.VOICE, true).size());
        assertTrue("Monotonic seq assigned", e1.seq < e2.seq && e2.seq < e3.seq && e3.seq < e4.seq);
        assertTrue("Full timestamp includes date", e1.timeText.matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}\\.\\d{3}"));
        assertTrue("Newline sanitized inside crash message", !e4.message.contains("\n"));

        // Newest-first ordering check
        List<DiagnosticLogBuffer.Entry> newest = buf.getEntries(DiagnosticLogBuffer.Category.ALL, true);
        assertEquals("Newest entry first", "UNCAUGHT", newest.get(0).tag);
        assertEquals("Oldest entry last", "SESSION_START", newest.get(3).tag);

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

        // New v1.3.3 line formatting and round-trip parsing (preserves seq, timestampMs, thread)
        String line = e2.formatLine();
        DiagnosticLogBuffer.Entry parsed = DiagnosticLogBuffer.parseLine(line);
        assertTrue("Parsed v1.3.3 entry not null", parsed != null);
        assertEquals("Parsed seq", e2.seq, parsed.seq);
        assertEquals("Parsed timestampMs exact", e2.timestampMs, parsed.timestampMs);
        assertEquals("Parsed category", DiagnosticLogBuffer.Category.ERROR, parsed.category);
        assertEquals("Parsed tag", "VOICE_ERR", parsed.tag);
        assertEquals("Parsed thread", "main", parsed.thread);
        assertEquals("Parsed message", "Speech engine busy (8)", parsed.message);

        // Backward-compatible parsing of legacy v1.3.0 line format
        String legacyLine = "[14:22:05.123] [VOICE/READY] #1 +210ms T0:full";
        DiagnosticLogBuffer.Entry legacy = DiagnosticLogBuffer.parseLine(legacyLine);
        assertTrue("Parsed legacy entry not null", legacy != null);
        assertEquals("Legacy timeText preserved", "14:22:05.123", legacy.timeText);
        assertEquals("Legacy category", DiagnosticLogBuffer.Category.VOICE, legacy.category);
        assertEquals("Legacy tag", "READY", legacy.tag);
        assertEquals("Legacy message", "#1 +210ms T0:full", legacy.message);

        // Sequence continuity after loading persisted high seq entry
        DiagnosticLogBuffer reloaded = new DiagnosticLogBuffer(50);
        reloaded.addParsed(new DiagnosticLogBuffer.Entry(
                42L, 1700000000000L, "2026-12-29 10:00:00.000",
                DiagnosticLogBuffer.Category.VOICE, "READY", "main", "ok"));
        DiagnosticLogBuffer.Entry afterReload = reloaded.add(
                DiagnosticLogBuffer.Category.TEXT, "COMMIT", "main", "next");
        assertEquals("Seq continues monotonically past reloaded entry", 43L, afterReload.seq);

        // Out-of-order seq insertion still sorts deterministically by seq
        reloaded.addParsed(new DiagnosticLogBuffer.Entry(
                10L, 1700000000000L, "2026-12-29 10:00:00.000",
                DiagnosticLogBuffer.Category.IME, "CREATE", "main", "earlier"));
        List<DiagnosticLogBuffer.Entry> ordered = reloaded.getEntries(DiagnosticLogBuffer.Category.ALL, false);
        assertEquals("Oldest seq first despite insert order", 10L, ordered.get(0).seq);
        assertEquals("Newest seq last", 43L, ordered.get(2).seq);

        // Bounded ring buffer evicts oldest entries and tracks droppedCount
        for (int i = 0; i < 60; i++) {
            buf.add(DiagnosticLogBuffer.Category.IME, "EVT", "msg-" + i);
        }
        assertEquals("Buffer stays bounded at max 50", 50, buf.size());
        assertEquals("Dropped count tracks evictions", 14L, buf.getDroppedCount());
        assertEquals("Newest retained", "msg-59", buf.getEntries(DiagnosticLogBuffer.Category.ALL, true).get(0).message);

        // Report contains header, ordering metadata, and oldest->newest entries
        String report = buf.formatReport("HEADER", DiagnosticLogBuffer.Category.IME);
        assertTrue("Report has header", report.startsWith("HEADER\n"));
        assertTrue("Report notes oldest->newest order", report.contains("order=oldest->newest"));
        assertTrue("Report contains evicted count", report.contains("evicted=14"));
        assertTrue("Report has entry", report.contains("[IME/EVT] [main] msg-59"));
        assertTrue("Oldest IME entry precedes newest IME entry",
                report.indexOf("msg-10") < report.indexOf("msg-59"));
    }

    private static void testHinglishHomophoneAndLogRegression() {
        Map<String, String> empty = new HashMap<>();

        // Exact utterances from user's diagnostic log (vaanikey-log-20261230-104654.txt)
        VoiceCommandProcessor.Result s1 = VoiceCommandProcessor.processUtterance(
                "चलो अब देखते हैं इसमें किस तरह से लिखा जाता है और आई विल टेल की क्या होता है",
                "hi", ScriptSeparatorEngine.ScriptMode.MIXED, true, true, true, true, true, empty);
        assertEquals("Log #50/#51: I will tell + Hindi की preserved",
                "चलो अब देखते हैं इसमें किस तरह से लिखा जाता है और I will tell की क्या होता है।",
                s1.text);

        VoiceCommandProcessor.Result s3 = VoiceCommandProcessor.processUtterance(
                "वैसे हैकर सब का डाटा चुराते हैं लेकिन",
                "hi", ScriptSeparatorEngine.ScriptMode.MIXED, true, true, true, true, true, empty);
        assertEquals("Log #77/#78: hacker and data converted",
                "वैसे hacker सब का data चुराते हैं लेकिन",
                s3.text);

        VoiceCommandProcessor.Result s5 = VoiceCommandProcessor.processUtterance(
                "गूगल विल टेल यू की तुम्हें कब आना है",
                "hi", ScriptSeparatorEngine.ScriptMode.MIXED, true, true, true, true, true, empty);
        assertEquals("Log #101/#102: Google will tell you + Hindi की preserved",
                "Google will tell you की तुम्हें कब आना है?",
                s5.text);

        VoiceCommandProcessor.Result c1 = VoiceCommandProcessor.processUtterance(
                "चलिए, क्या इसमें सही तरीके से टाइपिंग होती है एंड व्हाट विल हैप्पेन अगर मैं हिंदी",
                "hi", ScriptSeparatorEngine.ScriptMode.MIXED, true, true, true, true, true, empty);
        assertEquals("Log #306/#307: and what will happen + हिंदी preserved",
                "चलिए, क्या इसमें सही तरीके से typing होती है and what will happen अगर मैं हिंदी?",
                c1.text);

        // User's own Hinglish message vocabulary & postposition safety
        String userStyle = ScriptSeparatorEngine.process(
                "वॉइस टाइपिंग खास करके मिक्स्ड स्क्रिप्ट में सही नहीं है लॉग एनालाइज करो प्रॉब्लम फाइंड करो इन्वेस्टिगेशन करवाओ रॉन्ग इनफार्मेशन मत दो प्रॉपर तरीके से इस पे काम करवाओ",
                "hi", ScriptSeparatorEngine.ScriptMode.MIXED, empty, true);
        assertEquals("User Hinglish style + पे not converted to pay",
                "voice typing खास करके mixed script में सही नहीं है log analyze करो problem find करो investigation करवाओ wrong information मत दो proper तरीके से इस पे काम करवाओ",
                userStyle);

        // Hindi & Marathi homophone safety guards
        assertEquals("Hindi possessive की preserved", "भारत की राजधानी",
                ScriptSeparatorEngine.process("भारत की राजधानी", "hi", ScriptSeparatorEngine.ScriptMode.MIXED, empty, true));
        assertEquals("Hindi verb आई preserved", "वो घर आई",
                ScriptSeparatorEngine.process("वो घर आई", "hi", ScriptSeparatorEngine.ScriptMode.MIXED, empty, true));
        assertEquals("Hindi verb दे preserved", "मुझे दे दो",
                ScriptSeparatorEngine.process("मुझे दे दो", "hi", ScriptSeparatorEngine.ScriptMode.MIXED, empty, true));
        assertEquals("Hindi बस (just/stop) preserved", "मैं बस आ रहा हूँ",
                ScriptSeparatorEngine.process("मैं बस आ रहा हूँ", "hi", ScriptSeparatorEngine.ScriptMode.MIXED, empty, true));
        assertEquals("Marathi मी (I) preserved", "मी घरी जातो",
                ScriptSeparatorEngine.process("मी घरी जातो", "mr", ScriptSeparatorEngine.ScriptMode.MIXED, empty, true));
        assertEquals("Hindi पैन standalone preserved", "पैन गर्म है",
                ScriptSeparatorEngine.process("पैन गर्म है", "hi", ScriptSeparatorEngine.ScriptMode.MIXED, empty, true));

        // Context-aware positive cases (end/key/pay/bus/me/PAN/they/we)
        assertEquals("एंड in 'के एंड में' -> end", "video के end में बताऊंगा",
                ScriptSeparatorEngine.process("वीडियो के एंड में बताऊंगा", "hi", ScriptSeparatorEngine.ScriptMode.MIXED, empty, true));
        assertEquals("बैक एंड -> back end", "back end developer",
                ScriptSeparatorEngine.process("बैक एंड डेवलपर", "hi", ScriptSeparatorEngine.ScriptMode.MIXED, empty, true));
        assertEquals("एपीआई की -> API key", "मेरी API key खो गई",
                ScriptSeparatorEngine.process("मेरी एपीआई की खो गई", "hi", ScriptSeparatorEngine.ScriptMode.MIXED, empty, true));
        assertEquals("बस स्टॉप -> bus stop", "bus stop पर मिलो",
                ScriptSeparatorEngine.process("बस स्टॉप पर मिलो", "hi", ScriptSeparatorEngine.ScriptMode.MIXED, empty, true));
        assertEquals("बिल पे -> bill pay", "bill pay करो",
                ScriptSeparatorEngine.process("बिल पे करो", "hi", ScriptSeparatorEngine.ScriptMode.MIXED, empty, true));
        assertEquals("टेल मी -> tell me", "tell me नाम क्या है",
                ScriptSeparatorEngine.process("टेल मी नाम क्या है", "hi", ScriptSeparatorEngine.ScriptMode.MIXED, empty, true));
        assertEquals("पैन कार्ड -> PAN card", "PAN card number दो",
                ScriptSeparatorEngine.process("पैन कार्ड नंबर दो", "hi", ScriptSeparatorEngine.ScriptMode.MIXED, empty, true));
        assertEquals("दे आर -> they are", "they are working",
                ScriptSeparatorEngine.process("दे आर वर्किंग", "hi", ScriptSeparatorEngine.ScriptMode.MIXED, empty, true));
        assertEquals("वी कैन -> we can", "we can fix this",
                ScriptSeparatorEngine.process("वी कैन फिक्स दिस", "hi", ScriptSeparatorEngine.ScriptMode.MIXED, empty, true));

        // Boundary-safe phrase check (must NOT corrupt substrings inside larger Devanagari words)
        assertEquals("Boundary-safe phrase replacement", "भाजी मेल आई है",
                ScriptSeparatorEngine.process("भाजी मेल आई है", "hi", ScriptSeparatorEngine.ScriptMode.MIXED, empty, true));

        // v1.3.5 real log #383 regression: ओं -> on in English context + indirect देखते हैं avoids false ?
        VoiceCommandProcessor.Result v134Log = VoiceCommandProcessor.processUtterance(
                "अभी देखते हैं की इसमें कैसे लिखा जता है एंड व्हाट विल हैप्पेन ओं राइटिंग",
                "hi", ScriptSeparatorEngine.ScriptMode.MIXED, true, true, true, true, true, empty);
        assertEquals("v1.3.4 log #383: ओं->on and statement gets । not ?",
                "अभी देखते हैं की इसमें कैसे लिखा जता है and what will happen on writing।",
                v134Log.text);

        // Short English ASR-Devanagari safety checks (must never break pure Hindi/Sanskrit)
        assertEquals("Hindi ओं नमः preserved", "ओं नमः शिवाय",
                ScriptSeparatorEngine.process("ओं नमः शिवाय", "hi", ScriptSeparatorEngine.ScriptMode.MIXED, empty, true));
        assertEquals("Hindi इस ओर preserved", "इस ओर आओ",
                ScriptSeparatorEngine.process("इस ओर आओ", "hi", ScriptSeparatorEngine.ScriptMode.MIXED, empty, true));
        assertEquals("Hindi इन लोगों preserved", "इन लोगों को बताओ",
                ScriptSeparatorEngine.process("इन लोगों को बताओ", "hi", ScriptSeparatorEngine.ScriptMode.MIXED, empty, true));
        assertEquals("Sandwich English chain", "tell me to check on writing",
                ScriptSeparatorEngine.process("टेल मी टू चेक ओं राइटिंग", "hi", ScriptSeparatorEngine.ScriptMode.MIXED, empty, true));
        assertEquals("Turn off data", "turn off data",
                ScriptSeparatorEngine.process("टर्न ऑफ डाटा", "hi", ScriptSeparatorEngine.ScriptMode.MIXED, empty, true));
        assertEquals("English 'or' between English words", "yes or no",
                ScriptSeparatorEngine.process("यस ओर नो", "hi", ScriptSeparatorEngine.ScriptMode.MIXED, empty, true));

        // v1.3.5 full-sentence hold buffer checks
        DictationSessionBuffer holdBuf = new DictationSessionBuffer();
        String part1 = holdBuf.appendPendingChunk("वैसे हैकर सब का डाटा चुराते हैं लेकिन");
        assertTrue("Incomplete ending 'लेकिन' must be held", DictationSessionBuffer.shouldHoldChunk(part1));
        assertTrue("Preview merges held + live partial",
                holdBuf.previewWithPartial("लेकिन वे बच जाते हैं").equals("वैसे हैकर सब का डाटा चुराते हैं लेकिन वे बच जाते हैं"));
        String part2 = holdBuf.appendPendingChunk("लेकिन वे बच जाते हैं");
        assertTrue("Completed continuation must NOT be held", !DictationSessionBuffer.shouldHoldChunk(part2));
        assertEquals("Merged full sentence without duplicate 'लेकिन'",
                "वैसे हैकर सब का डाटा चुराते हैं लेकिन वे बच जाते हैं",
                holdBuf.consumePending());
        assertTrue("Unclosed conditional 'अगर मैं हिंदी' must be held",
                DictationSessionBuffer.shouldHoldChunk("चलिए क्या इसमें सही तरीके से typing होती है और अगर मैं हिंदी"));
        assertTrue("Explicit purna viram must NOT be held",
                !DictationSessionBuffer.shouldHoldChunk("अगर मैं हिंदी।"));

        // v1.4.2 real log (vaanikey-log-20261230-120203) regressions:
        VoiceCommandProcessor.Result popup1 = VoiceCommandProcessor.processUtterance(
                "अब देखते हैं क्या इसमें सही तरीके से लिखा जाता है लिखावट कैसी होती है यह भी देखने वाली बात होगी आई थिंक आईटी विल बेटर ओं थिस टाइम",
                "hi", ScriptSeparatorEngine.ScriptMode.MIXED, true, true, true, true, true, empty);
        assertEquals("Log #1/#2: I think it will better on this time + no false ?",
                "अब देखते हैं क्या इसमें सही तरीके से लिखा जाता है लिखावट कैसी होती है यह भी देखने वाली बात होगी I think it will better on this time।",
                popup1.text);

        VoiceCommandProcessor.Result popup2 = VoiceCommandProcessor.processUtterance(
                "तो अब देखा जाएगा कि इसमें कैसे लिखा जाता है",
                "hi", ScriptSeparatorEngine.ScriptMode.MIXED, true, true, true, true, true, empty);
        assertEquals("Log #3/#4: देखा जाएगा indirect guard avoids false ?",
                "तो अब देखा जाएगा कि इसमें कैसे लिखा जाता है।",
                popup2.text);

        assertTrue("Log #5/#6: trailing 'और' must be held until sentence completes",
                DictationSessionBuffer.shouldHoldChunk("अब देखते हैं क्या इसमें सही तरीके से लिखा जाए कि कई बार वाक्य को छोड़ दिया जाता है और"));

        // Acronym IT vs pronoun it safety
        assertEquals("आईटी कंपनी keeps uppercase IT", "मैं IT company में काम करता हूँ",
                ScriptSeparatorEngine.process("मैं आईटी कंपनी में काम करता हूँ", "hi", ScriptSeparatorEngine.ScriptMode.MIXED, empty, true));
        assertEquals("Hindi बीन instrument preserved", "बीन बजाओ",
                ScriptSeparatorEngine.process("बीन बजाओ", "hi", ScriptSeparatorEngine.ScriptMode.MIXED, empty, true));
        assertEquals("Hindi सो जाओ preserved", "अब सो जाओ",
                ScriptSeparatorEngine.process("अब सो जाओ", "hi", ScriptSeparatorEngine.ScriptMode.MIXED, empty, true));
        assertEquals("English have been working", "have been working",
                ScriptSeparatorEngine.process("हैव बीन वर्किंग", "hi", ScriptSeparatorEngine.ScriptMode.MIXED, empty, true));
        assertEquals("English so much better", "so much better",
                ScriptSeparatorEngine.process("सो मच बेटर", "hi", ScriptSeparatorEngine.ScriptMode.MIXED, empty, true));

        // v1.4.3 real log (vaanikey-log-20261231-135053) regression:
        // सिपरेशन -> separation, कैसे कम कर रहा -> कैसे काम कर रहा, and indirect क्या avoids false ?
        VoiceCommandProcessor.Result v142Log = VoiceCommandProcessor.processUtterance(
                "चलो अब देखते इसमें कैसा लिखा जाता है और कंटेंट सिपरेशन कैसे कम कर रहा है सभी चीजों की जांच करते हैं उसके बाद देखेंगे कि जैसा मैंने बोला है क्या वैसा ही लिखा जाता है या नहीं",
                "hi", ScriptSeparatorEngine.ScriptMode.MIXED, true, true, true, true, true, empty);
        assertEquals("v1.4.2 log #78: content separation + काम कर रहा + ending ।",
                "चलो अब देखते इसमें कैसा लिखा जाता है और content separation कैसे काम कर रहा है सभी चीजों की जांच करते हैं उसके बाद देखेंगे कि जैसा मैंने बोला है क्या वैसा ही लिखा जाता है या नहीं।",
                v142Log.text);
        assertEquals("Valid Hindi वजन कम कर रहा preserved",
                "मैं वजन कम कर रहा हूँ",
                AutoPunctuationEngine.apply("मैं वजन कम कर रहा हूँ", "hi", ScriptSeparatorEngine.ScriptMode.MIXED, true, true, false));
        assertEquals("सेपरेटर -> separator", "content separator",
                ScriptSeparatorEngine.process("कंटेंट सेपरेटर", "hi", ScriptSeparatorEngine.ScriptMode.MIXED, empty, true));

        // v1.4.3 Hold-to-Talk (PTT) multi-segment buffering with overlap dedup
        DictationSessionBuffer pttBuf = new DictationSessionBuffer();
        pttBuf.resetSession();
        pttBuf.appendPendingChunk("पहला वाक्य पूरा है");
        pttBuf.appendPendingChunk("पूरा है और दूसरा वाक्य");
        pttBuf.appendPendingChunk("दूसरा वाक्य अभी जारी है");
        assertEquals("PTT keeps all segments merged with overlap dedup until release",
                "पहला वाक्य पूरा है और दूसरा वाक्य अभी जारी है",
                pttBuf.consumePending());
    }

    private static void testMultiScriptMixedVoiceSeparation() {
        Map<String, String> empty = new HashMap<>();

        assertEquals("Bengali mixed script",
                "আমার phone এ WhatsApp update করো",
                ScriptSeparatorEngine.process("আমার ফোন এ হোয়াটসঅ্যাপ আপডেট করো",
                        "bn", ScriptSeparatorEngine.ScriptMode.MIXED, empty, true));
        assertEquals("Tamil mixed script",
                "என் phone இல் WhatsApp message வந்தது",
                ScriptSeparatorEngine.process("என் போன் இல் வாட்ஸ்அப் மெசேஜ் வந்தது",
                        "ta", ScriptSeparatorEngine.ScriptMode.MIXED, empty, true));
        assertEquals("Telugu mixed script",
                "నా phone లో data update చెయ్",
                ScriptSeparatorEngine.process("నా ఫోన్ లో డేటా అప్‌డేట్ చెయ్",
                        "te", ScriptSeparatorEngine.ScriptMode.MIXED, empty, true));
        assertEquals("Gujarati mixed script",
                "મારા phone માં WhatsApp message આવ્યો",
                ScriptSeparatorEngine.process("મારા ફોન માં વોટ્સએપ મેસેજ આવ્યો",
                        "gu", ScriptSeparatorEngine.ScriptMode.MIXED, empty, true));
        assertEquals("Punjabi mixed script",
                "ਮੇਰੇ phone ਵਿੱਚ data update ਕਰੋ",
                ScriptSeparatorEngine.process("ਮੇਰੇ ਫੋਨ ਵਿੱਚ ਡੇਟਾ ਅੱਪਡੇਟ ਕਰੋ",
                        "pa", ScriptSeparatorEngine.ScriptMode.MIXED, empty, true));
        assertEquals("Kannada mixed script",
                "ನನ್ನ phone ನಲ್ಲಿ WhatsApp update ಮಾಡಿ",
                ScriptSeparatorEngine.process("ನನ್ನ ಫೋನ್ ನಲ್ಲಿ ವಾಟ್ಸಾಪ್ ಅಪ್‌ಡೇಟ್ ಮಾಡಿ",
                        "kn", ScriptSeparatorEngine.ScriptMode.MIXED, empty, true));
        assertEquals("Malayalam mixed script",
                "എന്റെ phone ൽ WhatsApp message വന്നു",
                ScriptSeparatorEngine.process("എന്റെ ഫോൺ ൽ വാട്സ്ആപ്പ് മെസ്സേജ് വന്നു",
                        "ml", ScriptSeparatorEngine.ScriptMode.MIXED, empty, true));
        assertEquals("Odia mixed script",
                "ମୋ phone ରେ data update କର",
                ScriptSeparatorEngine.process("ମୋ ଫୋନ୍ ରେ ଡାଟା ଅପଡେଟ୍ କର",
                        "or", ScriptSeparatorEngine.ScriptMode.MIXED, empty, true));
        assertEquals("Urdu mixed script (multi-word phrases)",
                "میرے phone پر WhatsApp keyboard update کریں",
                ScriptSeparatorEngine.process("میرے فون پر واٹس ایپ کی بورڈ اپ ڈیٹ کریں",
                        "ur", ScriptSeparatorEngine.ScriptMode.MIXED, empty, true));
        assertTrue("Total built-in multi-script dictionary > 1300 entries",
                ScriptSeparatorEngine.getTotalBuiltInDictionarySize() >= 1300);
        assertEquals("10 scripts supported", 10, MultiScriptDictionaries.getSupportedScriptCount());

        // v1.4.3: Non-mutating live preview overlap dedup & sentence-boundary capitalization
        DictationSessionBuffer buf = new DictationSessionBuffer();
        assertTrue("Fresh session capitalizes next chunk", buf.shouldCapitalizeNextChunk());
        buf.deduplicateAndRecord("मुझे Android phone में");
        assertTrue("Incomplete chunk does not capitalize next chunk", !buf.shouldCapitalizeNextChunk());
        assertEquals("Live preview strips overlap", "voice typing",
                buf.previewWithoutOverlap("Android phone में voice typing"));
        assertEquals("Buffer tail untouched after preview", "voice typing ठीक करनी है।",
                buf.deduplicateAndRecord("Android phone में voice typing ठीक करनी है।"));
        assertTrue("Sentence-ending chunk capitalizes next chunk", buf.shouldCapitalizeNextChunk());

        assertEquals("Mid-sentence English chunk stays lowercase", "a voice keyboard tomorrow.",
                AutoPunctuationEngine.apply("a voice keyboard tomorrow",
                        "en", ScriptSeparatorEngine.ScriptMode.PURE_ENGLISH, false, true, true, false));
        assertEquals("Mid-sentence greeting word skips false comma", "hello to everyone.",
                AutoPunctuationEngine.apply("hello to everyone",
                        "en", ScriptSeparatorEngine.ScriptMode.PURE_ENGLISH, false, true, true, false));
        assertEquals("PURE_ENGLISH continuation stays lowercase", "a voice keyboard",
                ScriptSeparatorEngine.process("a voice keyboard",
                        "en", ScriptSeparatorEngine.ScriptMode.PURE_ENGLISH, new HashMap<>(), false, false));

        VoiceCommandProcessor.Result rescuedCmd = VoiceCommandProcessor.processUtterance(
                "सब मिटाओ", "hi", ScriptSeparatorEngine.ScriptMode.MIXED,
                false, true, true, false, true, false, new HashMap<>());
        assertEquals("Rescue mode never triggers CLEAR_ALL", VoiceCommandProcessor.Action.COMMIT_TEXT, rescuedCmd.action);

        VoiceCommandProcessor.Result rescuedFrag = VoiceCommandProcessor.processUtterance(
                "मुझे एंड्रॉयड फोन चाहिए", "hi", ScriptSeparatorEngine.ScriptMode.MIXED,
                false, true, true, false, true, false, new HashMap<>());
        assertEquals("Rescue mode keeps script separation without premature ।",
                "मुझे Android phone चाहिए", rescuedFrag.text);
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
