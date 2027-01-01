package in.vaanikey.ime;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Separates languages into their own scripts during voice typing.
 *
 * Example in MIXED mode (default for Hindi + English):
 *   Input:  "मुझे एंड्रॉयड फोन में एप्लीकेशन चाहिए जिसमें वॉइस टाइपिंग हो और टॉकबैक सपोर्ट हो।"
 *   Output: "मुझे Android phone में application चाहिए जिसमें voice typing हो और TalkBack support हो।"
 *
 * Example in PURE_NATIVE mode:
 *   Keeps output strictly in the selected language's native script.
 *
 * Example in PURE_ENGLISH mode:
 *   Keeps output in English (Latin script) with smart capitalization.
 */
public final class ScriptSeparatorEngine {

    public enum ScriptMode {
        /** Separately writes Indic words in native script and English words in Latin script. */
        MIXED,
        /** Strictly writes in the active language's native script. */
        PURE_NATIVE,
        /** Strictly writes in English Latin script. */
        PURE_ENGLISH;

        public static ScriptMode fromString(String value) {
            if (value == null) return MIXED;
            try {
                return ScriptMode.valueOf(value.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                return MIXED;
            }
        }
    }

    // Multi-word Devanagari phrases mapped to English spellings (checked first, longest-first with boundary checks)
    private static final Map<String, String> PHRASE_MAP = new LinkedHashMap<>();

    // Single-word Devanagari -> English mappings (collision-free entries only)
    private static final Map<String, String> DEVA_TO_EN = new HashMap<>();

    // English aux/modal/verb tokens that safely disambiguate Hindi homophones like आई/दे/वी/शी
    private static final Set<String> ENGLISH_PRONOUN_FOLLOWERS = new HashSet<>(Arrays.asList(
            "will", "am", "is", "are", "was", "were", "have", "has", "had",
            "can", "could", "would", "should", "might", "must",
            "do", "does", "did", "don't", "doesn't", "didn't", "won't", "can't", "isn't",
            "want", "need", "think", "know", "tell", "told", "say", "said",
            "like", "love", "just", "also", "really", "already", "always", "never",
            "see", "get", "got", "go", "going", "went", "make", "made", "take", "give",
            "try", "tried", "use", "used", "find", "found", "check", "checked",
            "fix", "fixed", "work", "working", "send", "sent", "feel", "hope", "mean",
            "look", "still", "actually", "basically", "only", "even", "happen", "happened"
    ));

    // Context tokens that indicate Devanagari "एंड"/"ऐंड" means English "end" rather than "and"
    private static final Set<String> END_PREV_CONTEXT = new HashSet<>(Arrays.asList(
            "द", "the", "बैक", "back", "फ्रंट", "front", "फ़्रंट",
            "हाई", "high", "लो", "low", "डेड", "dead",
            "लास्ट", "last", "वीक", "week", "मंथ", "month", "ईयर", "year", "डे", "day"
    ));

    private static final Set<String> END_NEXT_CONTEXT = new HashSet<>(Arrays.asList(
            "डेट", "date", "टाइम", "time", "पॉइंट", "point", "यूजर", "user", "यूज़र",
            "करो", "करना", "कर", "किया", "करते", "करता", "करती",
            "हो", "होता", "होती", "होगा", "होगी", "गया", "गई", "गये",
            "में", "पर", "तक", "से", "of", "ऑफ", "ऑफ़"
    ));

    // Context neighbor sets for short English ASR-Devanagari prepositions/pronouns
    private static final Set<String> ON_PREV_EN = new HashSet<>(Arrays.asList(
            "turn", "switch", "power", "log", "sign", "go", "going", "work", "working",
            "happen", "happens", "happened", "happening", "click", "tap", "press", "hold",
            "keep", "carry", "move", "pass", "put", "come", "get", "write", "writing",
            "typing", "type", "based", "depend", "depends", "focus", "running", "stay",
            "live", "switch", "turning", "later", "call", "turn"
    ));

    private static final Set<String> ON_NEXT_EN = new HashSet<>(Arrays.asList(
            "writing", "typing", "screen", "time", "top", "it", "this", "that", "my",
            "your", "our", "the", "a", "an", "android", "phone", "google", "whatsapp",
            "youtube", "wi-fi", "wifi", "bluetooth", "mobile", "device", "app", "call",
            "talkback", "keyboard", "settings", "button", "click", "tap", "hold", "line"
    ));

    private static final Set<String> OFF_PREV_EN = new HashSet<>(Arrays.asList(
            "turn", "switch", "power", "log", "sign", "shut", "cut", "take", "drop",
            "show", "pay", "kick", "put", "set", "fall", "go", "keep", "back", "break",
            "call", "check", "get", "hands", "days", "day", "percent", "screen", "data"
    ));

    private static final Set<String> ME_PREV_EN = new HashSet<>(Arrays.asList(
            "tell", "call", "send", "help", "show", "give", "ask", "let", "for", "with",
            "to", "on", "at", "by", "from", "about", "like", "love", "leave", "find",
            "text", "message", "ping", "inform", "remind", "update", "guide", "thank"
    ));

    private static boolean isAsciiEnglishWord(String s) {
        if (s == null || s.isEmpty()) return false;
        boolean hasLetter = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '\u0900' && c <= '\u0D7F') return false;
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')) {
                hasLetter = true;
            }
        }
        return hasLetter;
    }

    static {
        // Multi-word brand & technical phrases
        PHRASE_MAP.put("टॉक बैक", "TalkBack");
        PHRASE_MAP.put("व्हाट्स ऐप", "WhatsApp");
        PHRASE_MAP.put("वाट्स ऐप", "WhatsApp");
        PHRASE_MAP.put("यू ट्यूब", "YouTube");
        PHRASE_MAP.put("वाई फाई", "Wi-Fi");
        PHRASE_MAP.put("वाई फ़ाई", "Wi-Fi");
        PHRASE_MAP.put("ब्लू टूथ", "Bluetooth");
        PHRASE_MAP.put("ई मेल", "email");
        PHRASE_MAP.put("जी मेल", "Gmail");
        PHRASE_MAP.put("वॉइस टाइपिंग", "voice typing");
        PHRASE_MAP.put("वाइस टाइपिंग", "voice typing");
        PHRASE_MAP.put("वॉयस टाइपिंग", "voice typing");
        PHRASE_MAP.put("एंड्रॉयड फोन", "Android phone");
        PHRASE_MAP.put("स्मार्ट फोन", "smartphone");
        PHRASE_MAP.put("गूगल असिस्टेंट", "Google Assistant");
        PHRASE_MAP.put("गूगल पे", "Google Pay");
        PHRASE_MAP.put("फोन पे", "PhonePe");
        PHRASE_MAP.put("फ़ोन पे", "PhonePe");
        PHRASE_MAP.put("प्ले स्टोर", "Play Store");
        PHRASE_MAP.put("स्क्रीन रीडर", "screen reader");
        PHRASE_MAP.put("स्क्रीन शॉट", "screenshot");
        PHRASE_MAP.put("क्यू आर कोड", "QR code");
        PHRASE_MAP.put("फुल स्क्रीन", "full screen");
        PHRASE_MAP.put("ऑन लाइन", "online");
        PHRASE_MAP.put("ऑफ लाइन", "offline");
        PHRASE_MAP.put("थैंक यू", "thank you");

        // Unambiguous compounds for words whose standalone form collides with Hindi/Marathi
        // ("की" = Hindi possessive/कि, "पे" = Hindi postposition, "बस" = Hindi just/stop,
        //  "मी" = Marathi I, "पैन" = Hindi pan, "एंड" = and vs end, "वन" = Hindi forest)
        PHRASE_MAP.put("की बोर्ड", "keyboard");
        PHRASE_MAP.put("की वर्ड", "keyword");
        PHRASE_MAP.put("की वैल्यू", "key value");
        PHRASE_MAP.put("स्पेस की", "space key");
        PHRASE_MAP.put("एंटर की", "enter key");
        PHRASE_MAP.put("शिफ्ट की", "shift key");
        PHRASE_MAP.put("लॉक की", "lock key");
        PHRASE_MAP.put("शॉर्टकट की", "shortcut key");
        PHRASE_MAP.put("प्राइवेट की", "private key");
        PHRASE_MAP.put("पब्लिक की", "public key");
        PHRASE_MAP.put("एपीआई की", "API key");
        PHRASE_MAP.put("आंसर की", "answer key");
        PHRASE_MAP.put("मैप की", "map key");
        PHRASE_MAP.put("एक्सेस की", "access key");
        PHRASE_MAP.put("लाइसेंस की", "license key");
        PHRASE_MAP.put("एक्टिवेशन की", "activation key");
        PHRASE_MAP.put("प्रोडक्ट की", "product key");

        PHRASE_MAP.put("ऑटो पे", "AutoPay");
        PHRASE_MAP.put("बिल पे", "bill pay");
        PHRASE_MAP.put("ऑनलाइन पे", "online pay");
        PHRASE_MAP.put("यूपीआई पे", "UPI pay");
        PHRASE_MAP.put("पे करो", "pay करो");
        PHRASE_MAP.put("पे कर", "pay कर");
        PHRASE_MAP.put("पे करना", "pay करना");
        PHRASE_MAP.put("पे किया", "pay किया");
        PHRASE_MAP.put("पे करते", "pay करते");

        PHRASE_MAP.put("बस स्टॉप", "bus stop");
        PHRASE_MAP.put("बस स्टैंड", "bus stand");
        PHRASE_MAP.put("बस टिकट", "bus ticket");
        PHRASE_MAP.put("बस नंबर", "bus number");
        PHRASE_MAP.put("बस ड्राइवर", "bus driver");
        PHRASE_MAP.put("बस रूट", "bus route");
        PHRASE_MAP.put("बस पास", "bus pass");
        PHRASE_MAP.put("स्कूल बस", "school bus");
        PHRASE_MAP.put("सिटी बस", "city bus");
        PHRASE_MAP.put("मेट्रो बस", "metro bus");

        PHRASE_MAP.put("पैन कार्ड", "PAN card");
        PHRASE_MAP.put("पैन नंबर", "PAN number");
        PHRASE_MAP.put("पैन वेरिफिकेशन", "PAN verification");

        PHRASE_MAP.put("टेल मी", "tell me");
        PHRASE_MAP.put("गिव मी", "give me");
        PHRASE_MAP.put("कॉल मी", "call me");
        PHRASE_MAP.put("सेंड मी", "send me");
        PHRASE_MAP.put("विथ मी", "with me");
        PHRASE_MAP.put("विद मी", "with me");
        PHRASE_MAP.put("फॉर मी", "for me");
        PHRASE_MAP.put("फ़ॉर मी", "for me");
        PHRASE_MAP.put("लेट मी", "let me");
        PHRASE_MAP.put("आस्क मी", "ask me");
        PHRASE_MAP.put("हेल्प मी", "help me");
        PHRASE_MAP.put("शो मी", "show me");
        PHRASE_MAP.put("रिमाइंड मी", "remind me");
        PHRASE_MAP.put("मी फोन", "Mi phone");
        PHRASE_MAP.put("मी टीवी", "Mi TV");

        PHRASE_MAP.put("द एंड", "the end");
        PHRASE_MAP.put("बैक एंड", "back end");
        PHRASE_MAP.put("फ्रंट एंड", "front end");
        PHRASE_MAP.put("फ़्रंट एंड", "front end");
        PHRASE_MAP.put("डेड एंड", "dead end");
        PHRASE_MAP.put("एंड डेट", "end date");
        PHRASE_MAP.put("एंड टाइम", "end time");
        PHRASE_MAP.put("एंड पॉइंट", "end point");
        PHRASE_MAP.put("हाई एंड", "high end");
        PHRASE_MAP.put("लो एंड", "low end");

        PHRASE_MAP.put("आई नो", "I know");
        PHRASE_MAP.put("यू नो", "you know");
        PHRASE_MAP.put("डोंट नो", "don't know");
        PHRASE_MAP.put("नो प्रॉब्लम", "no problem");
        PHRASE_MAP.put("नो इश्यू", "no issue");
        PHRASE_MAP.put("नो डेटा", "no data");
        PHRASE_MAP.put("नो डाटा", "no data");
        PHRASE_MAP.put("नो इंटरनेट", "no internet");
        PHRASE_MAP.put("नो नेटवर्क", "no network");

        PHRASE_MAP.put("ऑफ कोर्स", "of course");
        PHRASE_MAP.put("ऑफ़ कोर्स", "of course");
        PHRASE_MAP.put("टर्न ऑफ", "turn off");
        PHRASE_MAP.put("टर्न ऑफ़", "turn off");
        PHRASE_MAP.put("स्विच ऑफ", "switch off");
        PHRASE_MAP.put("स्विच ऑफ़", "switch off");
        PHRASE_MAP.put("पावर ऑफ", "power off");
        PHRASE_MAP.put("पावर ऑफ़", "power off");
        PHRASE_MAP.put("स्क्रीन ऑफ", "screen off");
        PHRASE_MAP.put("डेटा ऑफ", "data off");
        PHRASE_MAP.put("डाटा ऑफ", "data off");
        PHRASE_MAP.put("लॉग ऑफ", "log off");
        PHRASE_MAP.put("टर्न ऑन", "turn on");
        PHRASE_MAP.put("स्विच ऑन", "switch on");
        PHRASE_MAP.put("पावर ऑन", "power on");

        PHRASE_MAP.put("हाउ टू", "how to");
        PHRASE_MAP.put("वांट टू", "want to");
        PHRASE_MAP.put("नीड टू", "need to");
        PHRASE_MAP.put("हैव टू", "have to");
        PHRASE_MAP.put("गो टू", "go to");
        PHRASE_MAP.put("गोइंग टू", "going to");
        PHRASE_MAP.put("ट्राई टू", "try to");
        PHRASE_MAP.put("एबल टू", "able to");
        PHRASE_MAP.put("बैक टू", "back to");
        PHRASE_MAP.put("टाइम टू", "time to");
        PHRASE_MAP.put("रेडी टू", "ready to");
        PHRASE_MAP.put("यूज्ड टू", "used to");
        PHRASE_MAP.put("यूज़्ड टू", "used to");

        PHRASE_MAP.put("वन क्लिक", "one click");
        PHRASE_MAP.put("वन टैप", "one tap");
        PHRASE_MAP.put("वन टाइम", "one time");
        PHRASE_MAP.put("वन बाय वन", "one by one");
        PHRASE_MAP.put("नंबर वन", "number one");
        PHRASE_MAP.put("एनी वन", "anyone");
        PHRASE_MAP.put("सम वन", "someone");
        PHRASE_MAP.put("नो वन", "no one");
        PHRASE_MAP.put("एवरी वन", "everyone");
        PHRASE_MAP.put("मिक्स्ड स्क्रिप्ट", "mixed script");
        PHRASE_MAP.put("मिक्सड स्क्रिप्ट", "mixed script");
        PHRASE_MAP.put("गलत इनफार्मेशन", "गलत information");
        PHRASE_MAP.put("विल टेल यू", "will tell you");
        PHRASE_MAP.put("व्हाट विल हैप्पेन", "what will happen");
        PHRASE_MAP.put("व्हाट विल हैपन", "what will happen");

        // Platforms, Brands, Accessibility & Apps
        addDeva("एंड्रॉयड", "Android");
        addDeva("एंड्राइड", "Android");
        addDeva("ऐंड्रॉयड", "Android");
        addDeva("टॉकबैक", "TalkBack");
        addDeva("टाकबैक", "TalkBack");
        addDeva("व्हाट्सएप", "WhatsApp");
        addDeva("व्हाट्सऐप", "WhatsApp");
        addDeva("वाट्सएप", "WhatsApp");
        addDeva("यूट्यूब", "YouTube");
        addDeva("गूगल", "Google");
        addDeva("क्रोम", "Chrome");
        addDeva("जीमेल", "Gmail");
        addDeva("फेसबुक", "Facebook");
        addDeva("इंस्टाग्राम", "Instagram");
        addDeva("टेलीग्राम", "Telegram");
        addDeva("ट्विटर", "Twitter");
        addDeva("लिंक्डइन", "LinkedIn");
        addDeva("विंडोज", "Windows");
        addDeva("आईफोन", "iPhone");
        addDeva("एप्पल", "Apple");
        addDeva("माइक्रोसॉफ्ट", "Microsoft");
        addDeva("सैमसंग", "Samsung");
        addDeva("पेटीएम", "Paytm");
        addDeva("फोनपे", "PhonePe");
        addDeva("गूगलपे", "Google Pay");
        addDeva("अमेज़न", "Amazon");
        addDeva("फ्लिपकार्ट", "Flipkart");

        // Acronyms & Tech Standards
        addDeva("ओटीपी", "OTP");
        addDeva("यूपीआई", "UPI");
        addDeva("पीडीएफ", "PDF");
        addDeva("एसएमएस", "SMS");
        addDeva("जीपीएस", "GPS");
        addDeva("यूएसबी", "USB");
        addDeva("सीपीयू", "CPU");
        addDeva("रैम", "RAM");
        addDeva("रोम", "ROM");
        addDeva("सिम", "SIM");
        addDeva("वाईफाई", "Wi-Fi");
        addDeva("वाईफ़ाई", "Wi-Fi");
        addDeva("एपीआई", "API");
        addDeva("एपीके", "APK");
        addDeva("यूआरएल", "URL");
        addDeva("क्यूआर", "QR");
        addDeva("एटीएम", "ATM");
        addDeva("पिन", "PIN");
        addDeva("एचडी", "HD");
        addDeva("एलईडी", "LED");
        addDeva("टीवी", "TV");
        addDeva("एसी", "AC");
        addDeva("डीपी", "DP");
        addDeva("पीसी", "PC");
        addDeva("ओके", "OK");

        // Core Keyboard, Voice & Phone Vocabulary
        addDeva("फोन", "phone");
        addDeva("फ़ोन", "phone");
        addDeva("मोबाइल", "mobile");
        addDeva("स्मार्टफोन", "smartphone");
        addDeva("एप्लीकेशन", "application");
        addDeva("एप्लिकेशन", "application");
        addDeva("ऐप्लिकेशन", "application");
        addDeva("ऐप", "app");
        addDeva("एप", "app");
        addDeva("ऐप्स", "apps");
        addDeva("एप्स", "apps");
        addDeva("वॉइस", "voice");
        addDeva("वॉयस", "voice");
        addDeva("वाइस", "voice");
        addDeva("टाइपिंग", "typing");
        addDeva("टाइप", "type");
        addDeva("कीबोर्ड", "keyboard");
        addDeva("लैंग्वेज", "language");
        addDeva("लैंग्वेजेज", "languages");
        addDeva("सेपरेटली", "separately");
        addDeva("सेपरेट", "separate");
        addDeva("सेपरेशन", "separation");
        addDeva("सिपरेशन", "separation");
        addDeva("सेपरेटर", "separator");
        addDeva("सिपरेटर", "separator");
        addDeva("एडवांस्ड", "advanced");
        addDeva("एडवांस", "advance");
        addDeva("एक्सेसिबल", "accessible");
        addDeva("एक्सेसिबिलिटी", "accessibility");
        addDeva("स्क्रीन", "screen");
        addDeva("स्क्रीनशॉट", "screenshot");
        addDeva("रीडर", "reader");
        addDeva("बटन", "button");
        addDeva("सेटिंग", "setting");
        addDeva("सेटिंग्स", "settings");
        addDeva("इंटरनेट", "internet");
        addDeva("नेटवर्क", "network");
        addDeva("ब्लूटूथ", "Bluetooth");
        addDeva("हॉटस्पॉट", "hotspot");
        addDeva("मैसेज", "message");
        addDeva("मैसेजेस", "messages");
        addDeva("ईमेल", "email");
        addDeva("वीडियो", "video");
        addDeva("वीडियोज", "videos");
        addDeva("ऑडियो", "audio");
        addDeva("फोटो", "photo");
        addDeva("फ़ोटो", "photo");
        addDeva("फोटोज", "photos");
        addDeva("इमेज", "image");
        addDeva("कैमरा", "camera");
        addDeva("गैलरी", "gallery");
        addDeva("फाइल", "file");
        addDeva("फ़ाइल", "file");
        addDeva("फाइल्स", "files");
        addDeva("फोल्डर", "folder");
        addDeva("फ़ोल्डर", "folder");
        addDeva("डॉक्यूमेंट", "document");
        addDeva("नोट", "note");
        addDeva("नोट्स", "notes");
        addDeva("कॉल", "call");
        addDeva("नंबर", "number");
        addDeva("कांटेक्ट", "contact");
        addDeva("कॉन्टैक्ट", "contact");
        addDeva("लिंक", "link");
        addDeva("सर्च", "search");
        addDeva("डाउनलोड", "download");
        addDeva("अपलोड", "upload");
        addDeva("इंस्टॉल", "install");
        addDeva("अनइंस्टॉल", "uninstall");
        addDeva("अपडेट", "update");
        addDeva("सॉफ्टवेयर", "software");
        addDeva("सॉफ़्टवेयर", "software");
        addDeva("हार्डवेयर", "hardware");
        addDeva("सिस्टम", "system");
        addDeva("वर्जन", "version");
        addDeva("फीचर", "feature");
        addDeva("फ़ीचर", "feature");
        addDeva("फीचर्स", "features");
        addDeva("ऑप्शन", "option");
        addDeva("मेनू", "menu");
        addDeva("आइकन", "icon");
        addDeva("टूलबार", "toolbar");
        addDeva("कमांड", "command");
        addDeva("कमांड्स", "commands");
        addDeva("कंट्रोल", "control");
        addDeva("डिक्शनरी", "dictionary");
        addDeva("वर्ड", "word");
        addDeva("वर्ड्स", "words");
        addDeva("टेक्स्ट", "text");
        addDeva("स्पेलिंग", "spelling");
        addDeva("स्पीच", "speech");
        addDeva("साउंड", "sound");
        addDeva("वॉल्यूम", "volume");
        addDeva("स्पीकर", "speaker");
        addDeva("हेडफोन", "headphone");
        addDeva("माइक", "mic");
        addDeva("माइक्रोफोन", "microphone");
        addDeva("म्यूट", "mute");
        addDeva("अनम्यूट", "unmute");
        addDeva("वाइब्रेट", "vibrate");
        addDeva("वाइब्रेशन", "vibration");
        addDeva("रिंगटोन", "ringtone");
        addDeva("नोटिफिकेशन", "notification");
        addDeva("अलार्म", "alarm");
        addDeva("रिमाइंडर", "reminder");
        addDeva("कैलेंडर", "calendar");
        addDeva("लोकेशन", "location");
        addDeva("मैप", "map");
        addDeva("मैप्स", "maps");
        addDeva("बैटरी", "battery");
        addDeva("चार्जर", "charger");
        addDeva("चार्जिंग", "charging");
        addDeva("डेटा", "data");
        addDeva("स्टोरेज", "storage");
        addDeva("मेमोरी", "memory");
        addDeva("प्रोसेसर", "processor");
        addDeva("डिस्प्ले", "display");
        addDeva("ब्राइटनेस", "brightness");
        addDeva("परमिशन", "permission");
        addDeva("प्राइवेसी", "privacy");
        addDeva("सिक्योरिटी", "security");
        addDeva("पासवर्ड", "password");
        addDeva("अकाउंट", "account");
        addDeva("प्रोफाइल", "profile");
        addDeva("लॉगिन", "login");
        addDeva("लॉगआउट", "logout");
        addDeva("ब्राउज़र", "browser");
        addDeva("ब्राउजर", "browser");
        addDeva("वेबसाइट", "website");
        addDeva("पेज", "page");
        addDeva("टैब", "tab");
        addDeva("लैपटॉप", "laptop");
        addDeva("कंप्यूटर", "computer");
        addDeva("टैबलेट", "tablet");
        addDeva("डिवाइस", "device");
        addDeva("चैट", "chat");
        addDeva("ग्रुप", "group");
        addDeva("स्टेटस", "status");
        addDeva("पोस्ट", "post");
        addDeva("कमेंट", "comment");
        addDeva("लाइक", "like");
        addDeva("शेयर", "share");
        addDeva("फॉलो", "follow");
        addDeva("सब्सक्राइब", "subscribe");
        addDeva("चैनल", "channel");
        addDeva("ऑनलाइन", "online");
        addDeva("ऑफलाइन", "offline");
        addDeva("ऑफ़लाइन", "offline");
        addDeva("ऑटो", "auto");
        addDeva("मैनुअल", "manual");
        addDeva("मोड", "mode");
        addDeva("थीम", "theme");
        addDeva("डार्क", "dark");
        addDeva("लाइट", "light");
        addDeva("फॉन्ट", "font");
        addDeva("साइज", "size");
        addDeva("कलर", "color");
        addDeva("लॉक", "lock");
        addDeva("अनलॉक", "unlock");
        addDeva("रिस्टार्ट", "restart");
        addDeva("रिफ्रेश", "refresh");
        addDeva("कनेक्ट", "connect");
        addDeva("डिस्कनेक्ट", "disconnect");
        addDeva("बैकअप", "backup");
        addDeva("रिस्टोर", "restore");
        addDeva("सपोर्ट", "support");
        addDeva("हेल्प", "help");
        addDeva("फीडबैक", "feedback");
        addDeva("सॉल्यूशन", "solution");
        addDeva("सोल्यूशन", "solution");
        addDeva("प्रॉब्लम", "problem");
        addDeva("इश्यू", "issue");
        addDeva("एरर", "error");
        addDeva("फिक्स", "fix");
        addDeva("टेस्ट", "test");
        addDeva("चेक", "check");
        addDeva("ओपन", "open");
        addDeva("क्लोज", "close");
        addDeva("स्टार्ट", "start");
        addDeva("स्टॉप", "stop");
        addDeva("सेव", "save");
        addDeva("डिलीट", "delete");
        addDeva("एडिट", "edit");
        addDeva("कॉपी", "copy");
        addDeva("पेस्ट", "paste");
        addDeva("सेंड", "send");
        addDeva("रिसीव", "receive");
        addDeva("अंडू", "undo");
        addDeva("रीडू", "redo");
        addDeva("स्पेस", "space");
        addDeva("एंटर", "enter");
        addDeva("शिफ्ट", "shift");
        addDeva("कैप्स", "caps");
        addDeva("बैक", "back");
        addDeva("नेक्स्ट", "next");
        addDeva("होम", "home");
        addDeva("स्कैन", "scan");
        addDeva("सिग्नल", "signal");
        addDeva("डिजाइन", "design");
        addDeva("डेवलपर", "developer");
        addDeva("यूजर", "user");
        addDeva("क्लाउड", "cloud");
        addDeva("सर्वर", "server");
        addDeva("डेटाबेस", "database");
        addDeva("प्रोग्राम", "program");
        addDeva("कोड", "code");
        addDeva("प्रोजेक्ट", "project");
        addDeva("मीटिंग", "meeting");
        addDeva("ऑफिस", "office");
        addDeva("ऑफ़िस", "office");
        addDeva("रिपोर्ट", "report");
        addDeva("टीम", "team");
        addDeva("टास्क", "task");
        addDeva("प्लान", "plan");
        addDeva("टाइम", "time");
        addDeva("डेट", "date");
        addDeva("मिनट", "minute");
        addDeva("सेकंड", "second");
        addDeva("स्कूल", "school");
        addDeva("कॉलेज", "college");
        addDeva("क्लास", "class");
        addDeva("एग्जाम", "exam");
        addDeva("रिजल्ट", "result");
        addDeva("बुक", "book");
        addDeva("बैंक", "bank");
        addDeva("पेमेंट", "payment");
        addDeva("बिल", "bill");
        addDeva("बैलेंस", "balance");
        addDeva("ट्रांसफर", "transfer");
        addDeva("अमाउंट", "amount");
        addDeva("ऑर्डर", "order");
        addDeva("डिलीवरी", "delivery");
        addDeva("टिकट", "ticket");
        addDeva("ट्रेन", "train");
        addDeva("फ्लाइट", "flight");
        addDeva("होटल", "hotel");
        addDeva("कार्ड", "card");
        addDeva("कैश", "cash");
        addDeva("मार्केट", "market");
        addDeva("ऑफर", "offer");
        addDeva("डिस्काउंट", "discount");
        addDeva("डॉक्टर", "doctor");
        addDeva("हॉस्पिटल", "hospital");
        addDeva("मेडिकल", "medical");
        addDeva("पुलिस", "police");
        addDeva("इमरजेंसी", "emergency");
        addDeva("थैंक्यू", "thank you");
        addDeva("थैंक्स", "thanks");
        addDeva("सॉरी", "sorry");
        addDeva("प्लीज", "please");
        addDeva("हेलो", "hello");
        addDeva("हाय", "hi");
        addDeva("वेलकम", "welcome");
        addDeva("गुड", "good");
        addDeva("मॉर्निंग", "morning");
        addDeva("आफ्टरनून", "afternoon");
        addDeva("ईवनिंग", "evening");
        addDeva("नाइट", "night");
        addDeva("सिंपल", "simple");
        addDeva("फास्ट", "fast");
        addDeva("स्मार्ट", "smart");
        addDeva("फ्री", "free");
        addDeva("बेस्ट", "best");
        addDeva("न्यू", "new");
        addDeva("ओल्ड", "old");
        addDeva("रेडी", "ready");
        addDeva("इंग्लिश", "English");

        // Expanded Everyday, Tech, Office, Study, Accessibility & Social Vocabulary
        addDeva("अकाउंट्स", "accounts");
        addDeva("एक्सेस", "access");
        addDeva("एक्टिव", "active");
        addDeva("एक्टिवेट", "activate");
        addDeva("एड्रेस", "address");
        addDeva("एडमिन", "admin");
        addDeva("एडवाइज", "advice");
        addDeva("एग्री", "agree");
        addDeva("एल्बम", "album");
        addDeva("अलर्ट", "alert");
        addDeva("अलाउ", "allow");
        addDeva("एनालिसिस", "analysis");
        addDeva("एनिमेशन", "animation");
        addDeva("अनाउंसमेंट", "announcement");
        addDeva("आंसर", "answer");
        addDeva("अप्रूव", "approve");
        addDeva("आर्टिकल", "article");
        addDeva("असाइनमेंट", "assignment");
        addDeva("असिस्टेंट", "assistant");
        addDeva("अटैच", "attach");
        addDeva("अटैचमेंट", "attachment");
        addDeva("अटेंडेंस", "attendance");
        addDeva("ऑथेंटिकेशन", "authentication");
        addDeva("ऑप्शनल", "optional");
        addDeva("एप्लिकेशंस", "applications");
        addDeva("एप्लीकेशंस", "applications");
        addDeva("बैकग्राउंड", "background");
        addDeva("बैनर", "banner");
        addDeva("बेसिक", "basic");
        addDeva("ब्लॉक", "block");
        addDeva("ब्लॉग", "blog");
        addDeva("बोल्ड", "bold");
        addDeva("बुकमार्क", "bookmark");
        addDeva("बूट", "boot");
        addDeva("ब्रांच", "branch");
        addDeva("ब्रांड", "brand");
        addDeva("ब्रेक", "break");
        addDeva("बजट", "budget");
        addDeva("बिल्ड", "build");
        addDeva("बटनस", "buttons");
        addDeva("बटन्स", "buttons");
        addDeva("बायपास", "bypass");
        addDeva("कैशबैक", "cashback");
        addDeva("कैलकुलेटर", "calculator");
        addDeva("कैंसल", "cancel");
        addDeva("कैंसिल", "cancel");
        addDeva("कैप्शन", "caption");
        addDeva("कैटेगरी", "category");
        addDeva("सर्टिफिकेट", "certificate");
        addDeva("चार्ज", "charge");
        addDeva("चेकआउट", "checkout");
        addDeva("क्लाइंट", "client");
        addDeva("क्लिपबोर्ड", "clipboard");
        addDeva("कलेक्शन", "collection");
        addDeva("कॉलम", "column");
        addDeva("कंबाइन", "combine");
        addDeva("कम्पेयर", "compare");
        addDeva("कंपैटिबल", "compatible");
        addDeva("कंप्लेंट", "complaint");
        addDeva("कंपलीट", "complete");
        addDeva("कंप्लीट", "complete");
        addDeva("कन्फर्म", "confirm");
        addDeva("कंफर्म", "confirm");
        addDeva("कनेक्शन", "connection");
        addDeva("कंसोल", "console");
        addDeva("कॉन्टैक्ट्स", "contacts");
        addDeva("कंटेंट", "content");
        addDeva("कंटिन्यू", "continue");
        addDeva("कंट्रास्ट", "contrast");
        addDeva("कन्वर्ट", "convert");
        addDeva("कूपन", "coupon");
        addDeva("कोर्स", "course");
        addDeva("क्रैश", "crash");
        addDeva("क्रिएट", "create");
        addDeva("क्रेडिट", "credit");
        addDeva("कर्सर", "cursor");
        addDeva("कस्टम", "custom");
        addDeva("कस्टमर", "customer");
        addDeva("डैशबोर्ड", "dashboard");
        addDeva("डेबिट", "debit");
        addDeva("डीबग", "debug");
        addDeva("डिफ़ॉल्ट", "default");
        addDeva("डिफॉल्ट", "default");
        addDeva("डेमो", "demo");
        addDeva("डिपार्टमेंट", "department");
        addDeva("डिपॉजिट", "deposit");
        addDeva("डिस्क्रिप्शन", "description");
        addDeva("डेस्कटॉप", "desktop");
        addDeva("डिटेल", "detail");
        addDeva("डिटेल्स", "details");
        addDeva("डिटेक्ट", "detect");
        addDeva("डायरेक्ट", "direct");
        addDeva("डायरेक्शन", "direction");
        addDeva("डिसेबल", "disable");
        addDeva("ड्राइव", "Drive");
        addDeva("ड्राइवर", "driver");
        addDeva("डुप्लीकेट", "duplicate");
        addDeva("इनेबल", "enable");
        addDeva("इंजन", "engine");
        addDeva("इंजीनियर", "engineer");
        addDeva("एंट्री", "entry");
        addDeva("इवेंट", "event");
        addDeva("एग्जांपल", "example");
        addDeva("एक्सचेंज", "exchange");
        addDeva("एक्सपोर्ट", "export");
        addDeva("एक्सटेंशन", "extension");
        addDeva("एक्स्ट्रा", "extra");
        addDeva("फेवरेट", "favorite");
        addDeva("फ़िल्टर", "filter");
        addDeva("फिल्टर", "filter");
        addDeva("फाइनल", "final");
        addDeva("फिंगरप्रिंट", "fingerprint");
        addDeva("फ्लो", "flow");
        addDeva("फ़ोकस", "focus");
        addDeva("फोकस", "focus");
        addDeva("फॉर्म", "form");
        addDeva("फ़ॉर्म", "form");
        addDeva("फॉर्मेट", "format");
        addDeva("फ़ॉर्मेट", "format");
        addDeva("फ़ॉर्मेटिंग", "formatting");
        addDeva("फॉरवर्ड", "forward");
        addDeva("फुल", "full");
        addDeva("फंक्शन", "function");
        addDeva("गेम", "game");
        addDeva("गेम्स", "games");
        addDeva("जेस्चर", "gesture");
        addDeva("गिटहब", "GitHub");
        addDeva("गाइड", "guide");
        addDeva("हैंग", "hang");
        addDeva("हेडर", "header");
        addDeva("हिस्ट्री", "history");
        addDeva("हॉस्ट", "host");
        addDeva("आइडिया", "idea");
        addDeva("इम्पोर्ट", "import");
        addDeva("इम्प्रूव", "improve");
        addDeva("इंप्रूव", "improve");
        addDeva("इम्प्रूव्ड", "improved");
        addDeva("इंप्रूव्ड", "improved");
        addDeva("इम्प्रूविंग", "improving");
        addDeva("इंप्रूविंग", "improving");
        addDeva("इम्प्रूवमेंट", "improvement");
        addDeva("इंप्रूवमेंट", "improvement");
        addDeva("आल्सो", "also");
        addDeva("अलसो", "also");
        addDeva("क्लेरिटी", "clarity");
        addDeva("क्लैरिटी", "clarity");
        addDeva("प्रीवियस", "previous");
        addDeva("प्रिवियस", "previous");
        addDeva("परफेक्शन", "perfection");
        addDeva("सेंटेंसेस", "sentences");
        addDeva("फीचर्स", "features");
        addDeva("ऑप्शंस", "options");
        addDeva("लैंग्वेजेस", "languages");
        addDeva("रिजल्ट्स", "results");
        addDeva("लॉग्स", "logs");
        addDeva("सेटिंग्स", "settings");
        addDeva("इनबॉक्स", "inbox");
        addDeva("इन्फॉर्मेशन", "information");
        addDeva("इंफॉर्मेशन", "information");
        addDeva("इनपुट", "input");
        addDeva("इंटरव्यू", "interview");
        addDeva("इनवाइट", "invite");
        addDeva("आइटम", "item");
        addDeva("कीज़", "keys");
        addDeva("लास्ट", "last");
        addDeva("लेट", "late");
        addDeva("लेआउट", "layout");
        addDeva("लेवल", "level");
        addDeva("लाइब्रेरी", "library");
        addDeva("लिमिट", "limit");
        addDeva("लिस्ट", "list");
        addDeva("लाइव", "live");
        addDeva("लोड", "load");
        addDeva("लोडिंग", "loading");
        addDeva("लोकल", "local");
        addDeva("लोकेल", "locale");
        addDeva("मैसेन्जर", "Messenger");
        addDeva("मैनेजर", "manager");
        addDeva("मैनेज", "manage");
        addDeva("मॉडल", "model");
        addDeva("मॉनिटर", "monitor");
        addDeva("मूवी", "movie");
        addDeva("म्यूजिक", "music");
        addDeva("नेम", "name");
        addDeva("नॉर्मल", "normal");
        addDeva("ऑनबोर्डिंग", "onboarding");
        addDeva("आउटपुट", "output");
        addDeva("ओवरव्यू", "overview");
        addDeva("पैकेज", "package");
        addDeva("पैनल", "panel");
        addDeva("पार्ट", "part");
        addDeva("पाउज़", "pause");
        addDeva("पॉज", "pause");
        addDeva("परफॉर्मेंस", "performance");
        addDeva("परमिशनस", "permissions");
        addDeva("परमिशन्स", "permissions");
        addDeva("प्ले", "play");
        addDeva("प्लेलिस्ट", "playlist");
        addDeva("पॉइंट", "point");
        addDeva("पॉलिसी", "policy");
        addDeva("पॉपअप", "popup");
        addDeva("पोर्टल", "portal");
        addDeva("पॉवर", "power");
        addDeva("पावर", "power");
        addDeva("प्रैक्टिस", "practice");
        addDeva("प्रीव्यू", "preview");
        addDeva("प्राइवेट", "private");
        addDeva("प्रोसेस", "process");
        addDeva("प्रोडक्ट", "product");
        addDeva("प्रोग्रेस", "progress");
        addDeva("प्रॉम्प्ट", "prompt");
        addDeva("पब्लिक", "public");
        addDeva("पब्लिश", "publish");
        addDeva("पंक्चुएशन", "punctuation");
        addDeva("क्वालिटी", "quality");
        addDeva("क्वेश्चन", "question");
        addDeva("क्विक", "quick");
        addDeva("कोटा", "quota");
        addDeva("रीड", "read");
        addDeva("रिकॉर्ड", "record");
        addDeva("रिकॉर्डिंग", "recording");
        addDeva("रिकवरी", "recovery");
        addDeva("रिडायरेक्ट", "redirect");
        addDeva("रिड्यूस", "reduce");
        addDeva("रिफंड", "refund");
        addDeva("रजिस्टर", "register");
        addDeva("रिमूव", "remove");
        addDeva("रिनेम", "rename");
        addDeva("रिप्लाई", "reply");
        addDeva("रिक्वेस्ट", "request");
        addDeva("रिसेट", "reset");
        addDeva("रिजॉल्यूशन", "resolution");
        addDeva("रिव्यू", "review");
        addDeva("रूट", "root");
        addDeva("रूल", "rule");
        addDeva("स्क्रीनस", "screens");
        addDeva("स्क्रॉल", "scroll");
        addDeva("स्क्रिप्ट", "script");
        addDeva("सर्चिंग", "searching");
        addDeva("सेक्शन", "section");
        addDeva("सिलेक्ट", "select");
        addDeva("सेलेक्ट", "select");
        addDeva("सेंसर", "sensor");
        addDeva("सर्विस", "service");
        addDeva("सेशन", "session");
        addDeva("शॉर्टकट", "shortcut");
        addDeva("साइन", "sign");
        addDeva("सॉन्ग", "song");
        addDeva("सोर्स", "source");
        addDeva("स्पीड", "speed");
        addDeva("स्टैंडर्ड", "standard");
        addDeva("स्टेप", "step");
        addDeva("स्टोरी", "story");
        addDeva("स्ट्रीम", "stream");
        addDeva("स्टाइल", "style");
        addDeva("सबमिट", "submit");
        addDeva("सब्सक्रिप्शन", "subscription");
        addDeva("सजेशन", "suggestion");
        addDeva("समरी", "summary");
        addDeva("स्विच", "switch");
        addDeva("सिंबल", "symbol");
        addDeva("टैप", "tap");
        addDeva("टारगेट", "target");
        addDeva("टेंपलेट", "template");
        addDeva("टैग", "tag");
        addDeva("टेक्स्टिंग", "texting");
        addDeva("थ्रेड", "thread");
        addDeva("टॉपिक", "topic");
        addDeva("टोटल", "total");
        addDeva("ट्रैक", "track");
        addDeva("ट्रांजैक्शन", "transaction");
        addDeva("ट्रायल", "trial");
        addDeva("ट्यूटोरियल", "tutorial");
        addDeva("अंडरस्टैंड", "understand");
        addDeva("यूनिट", "unit");
        addDeva("अनलॉकड", "unlocked");
        addDeva("अपग्रेड", "upgrade");
        addDeva("यूसेज", "usage");
        addDeva("यूजरनेम", "username");
        addDeva("वैल्यू", "value");
        addDeva("वेरिफाई", "verify");
        addDeva("वेरिफिकेशन", "verification");
        addDeva("व्यू", "view");
        addDeva("वॉलेट", "wallet");
        addDeva("वार्निंग", "warning");
        addDeva("विजेट", "widget");
        addDeva("विंडो", "window");
        addDeva("वायरलेस", "wireless");
        addDeva("वर्कस्पेस", "workspace");
        addDeva("ज़ीरो", "zero");
        addDeva("जीरो", "zero");
        addDeva("ज़ूम", "zoom");
        addDeva("एंड्रॉइड", "Android");
        addDeva("जीबोर्ड", "Gboard");
        addDeva("स्पीक", "speak");
        addDeva("स्पीकिंग", "speaking");
        addDeva("स्माइली", "smiley");
        addDeva("इमोजी", "emoji");
        addDeva("ऑनस्क्रीन", "on-screen");
        addDeva("हैंड्सफ्री", "hands-free");
        addDeva("टच", "touch");
        addDeva("स्वाइप", "swipe");
        addDeva("वॉइसमेल", "voicemail");
        addDeva("नोटपैड", "notepad");
        addDeva("ओपनसोर्स", "open-source");
        addDeva("एक्यूरेसी", "accuracy");
        addDeva("लेटेंसी", "latency");
        addDeva("रियलटाइम", "real-time");
        addDeva("ऑटोमैटिक", "automatic");
        addDeva("ऑटोमेटिक", "automatic");
        addDeva("ऑटोमैटिकली", "automatically");
        addDeva("ऑटोमेटिकली", "automatically");
        addDeva("स्मार्टली", "smartly");
        addDeva("सिंपली", "simply");
        addDeva("क्विकली", "quickly");
        addDeva("एक्चुअली", "actually");
        addDeva("बेसिकली", "basically");
        addDeva("डायरेक्टली", "directly");
        addDeva("फाइनली", "finally");
        addDeva("प्रॉपरली", "properly");
        addDeva("इज़िली", "easily");
        addDeva("नॉर्मली", "normally");
        addDeva("जनरली", "generally");
        addDeva("स्पेशली", "specially");
        addDeva("ऑलरेडी", "already");
        addDeva("एवरीथिंग", "everything");
        addDeva("समथिंग", "something");
        addDeva("एनीथिंग", "anything");
        addDeva("नथिंग", "nothing");
        addDeva("ऑलवेज", "always");
        addDeva("ऑलमोस्ट", "almost");
        addDeva("प्रोबब्ली", "probably");
        addDeva("डेफिनेटली", "definitely");
        addDeva("एग्जैक्टली", "exactly");
        addDeva("पर्फेक्ट", "perfect");
        addDeva("परफेक्ट", "perfect");
        addDeva("एडवांटेज", "advantage");
        addDeva("इम्पॉर्टेन्ट", "important");
        addDeva("इम्पोर्टेंट", "important");
        addDeva("अवेलेबल", "available");
        addDeva("पॉसिबल", "possible");
        addDeva("रिक्वायर्ड", "required");
        addDeva("डिफरेंट", "different");
        addDeva("कॉमन", "common");
        addDeva("सिमिलर", "similar");
        addDeva("कम्पलीटली", "completely");
        addDeva("स्पेसिफिक", "specific");
        addDeva("टेक्निकल", "technical");
        addDeva("सेंटेंस", "sentence");
        addDeva("पैराग्राफ", "paragraph");
        addDeva("लेटर", "letter");
        addDeva("लेटर्स", "letters");
        addDeva("कैरेक्टर", "character");
        addDeva("कैरेक्टर्स", "characters");
        addDeva("नंबर्स", "numbers");
        addDeva("डिजिट", "digit");
        addDeva("डिजिट्स", "digits");
        addDeva("वॉइसटाइपिंग", "voice typing");
        addDeva("बैटरीसेवर", "battery saver");
        addDeva("ऑफिशियल", "official");
        addDeva("इंस्टेंट", "instant");
        addDeva("सक्सेस", "success");
        addDeva("सक्सेसफुल", "successful");
        addDeva("सक्सेसफुली", "successfully");
        addDeva("फेल", "fail");
        addDeva("फेल्ड", "failed");
        addDeva("कंप्लेट", "complaint");
        addDeva("पेंडिंग", "pending");
        addDeva("अप्रूव्ड", "approved");
        addDeva("रिजेक्ट", "reject");
        addDeva("रिजेक्टेड", "rejected");
        addDeva("प्रिंट", "print");
        addDeva("प्रिंटर", "printer");
        addDeva("फ़ोनपे", "PhonePe");
        addDeva("डिजीलॉकर", "DigiLocker");
        addDeva("आधार", "Aadhaar");
        addDeva("आईआरसीटीसी", "IRCTC");
        addDeva("यूपीएससी", "UPSC");
        addDeva("ओवरऑल", "overall");
        addDeva("ऑप्शनस", "options");
        addDeva("ऑप्शन्स", "options");
        addDeva("चांस", "chance");
        addDeva("चॉइस", "choice");
        addDeva("कंडीशन", "condition");
        addDeva("कंसर्न", "concern");
        addDeva("कन्वर्सेशन", "conversation");
        addDeva("कोऑपरेट", "cooperate");
        addDeva("डिसिजन", "decision");
        addDeva("डिस्कस", "discuss");
        addDeva("डिस्कशन", "discussion");
        addDeva("इफेक्ट", "effect");
        addDeva("एफर्ट", "effort");
        addDeva("एक्सपीरियंस", "experience");
        addDeva("एक्सप्लेन", "explain");
        addDeva("एक्सप्लेनेशन", "explanation");
        addDeva("फ़ास्टर", "faster");
        addDeva("फास्टर", "faster");
        addDeva("फ्यूचर", "future");
        addDeva("गूगलपिक्सल", "Google Pixel");
        addDeva("रेडमी", "Redmi");
        addDeva("रियलमी", "Realme");
        addDeva("वनप्लस", "OnePlus");
        addDeva("वीवो", "Vivo");
        addDeva("ओप्पो", "Oppo");
        addDeva("मोटोरोला", "Motorola");
        addDeva("जियो", "Jio");
        addDeva("एयरटेल", "Airtel");
        addDeva("वीआई", "Vi");
        addDeva("बीएसएनएल", "BSNL");

        // Common English words frequently spoken in Hinglish (collision-free with Hindi/Marathi)
        addDeva("डाटा", "data");
        addDeva("हैकर", "hacker");
        addDeva("हैकर्स", "hackers");
        addDeva("हैक", "hack");
        addDeva("हैकिंग", "hacking");
        addDeva("मिक्स्ड", "mixed");
        addDeva("मिक्सड", "mixed");
        addDeva("मिक्स", "mix");
        addDeva("लॉग", "log");
        addDeva("लॉग्स", "logs");
        addDeva("एनालाइज", "analyze");
        addDeva("ऐनालाइज", "analyze");
        addDeva("एनालाइज़", "analyze");
        addDeva("ऐनालाइज़", "analyze");
        addDeva("फाइंड", "find");
        addDeva("फ़ाइंड", "find");
        addDeva("फाइंडिंग", "finding");
        addDeva("इन्वेस्टिगेट", "investigate");
        addDeva("इंवेस्टिगेट", "investigate");
        addDeva("इन्वेस्टिगेशन", "investigation");
        addDeva("इंवेस्टिगेशन", "investigation");
        addDeva("इनफार्मेशन", "information");
        addDeva("रॉन्ग", "wrong");
        addDeva("रोंग", "wrong");
        addDeva("प्रॉपर", "proper");
        addDeva("प्रोपर", "proper");
        addDeva("विल", "will");
        addDeva("टेल", "tell");
        addDeva("यू", "you");
        addDeva("योर", "your");
        addDeva("व्हाट", "what");
        addDeva("व्हेन", "when");
        addDeva("व्हेयर", "where");
        addDeva("व्हाई", "why");
        addDeva("वाय", "why");
        addDeva("हाउ", "how");
        addDeva("विच", "which");
        addDeva("हैप्पेन", "happen");
        addDeva("हैपन", "happen");
        addDeva("हैप्पन", "happen");
        addDeva("हैपनिंग", "happening");
        addDeva("हैपन्ड", "happened");
        addDeva("हैपंड", "happened");
        addDeva("कैन", "can");
        addDeva("कुड", "could");
        addDeva("वुड", "would");
        addDeva("शुड", "should");
        addDeva("माइट", "might");
        addDeva("मस्ट", "must");
        addDeva("इज", "is");
        addDeva("इज़", "is");
        addDeva("आर", "are");
        addDeva("वॉज", "was");
        addDeva("वाज", "was");
        addDeva("वाज़", "was");
        addDeva("इट", "it");
        addDeva("इट्स", "it's");
        addDeva("दिस", "this");
        addDeva("दैट", "that");
        addDeva("दीज", "these");
        addDeva("दीज़", "these");
        addDeva("दोज", "those");
        addDeva("दोज़", "those");
        addDeva("देयर", "there");
        addDeva("हियर", "here");
        addDeva("हिज", "his");
        addDeva("हिज़", "his");
        addDeva("विद", "with");
        addDeva("विथ", "with");
        addDeva("फॉर", "for");
        addDeva("फ़ॉर", "for");
        addDeva("फ्रॉम", "from");
        addDeva("फ़्रॉम", "from");
        addDeva("अबाउट", "about");
        addDeva("अगेन", "again");
        addDeva("बिटवीन", "between");
        addDeva("आफ्टर", "after");
        addDeva("आफ़्टर", "after");
        addDeva("बिफोर", "before");
        addDeva("बिफ़ोर", "before");
        addDeva("थ्रू", "through");
        addDeva("ड्यूरिंग", "during");
        addDeva("विदाउट", "without");
        addDeva("नीड", "need");
        addDeva("वांट", "want");
        addDeva("थिंक", "think");
        addDeva("वेरी", "very");
        addDeva("रियली", "really");
        addDeva("जस्ट", "just");
        addDeva("ऑल्सो", "also");
        addDeva("इवन", "even");
        addDeva("स्टिल", "still");
        addDeva("नेवर", "never");
        addDeva("एवर", "ever");
        addDeva("बिकॉज", "because");
        addDeva("बिकॉज़", "because");
        addDeva("डोंट", "don't");
        addDeva("डज़न्ट", "doesn't");
        addDeva("डिडन्ट", "didn't");
        addDeva("वोन्ट", "won't");
        addDeva("कान्ट", "can't");
        addDeva("इजन्ट", "isn't");
        addDeva("हैव", "have");
        addDeva("हैज", "has");
        addDeva("हैज़", "has");
        addDeva("हैड", "had");
        addDeva("डू", "do");
        addDeva("डज", "does");
        addDeva("डज़", "does");
        addDeva("डिड", "did");
        addDeva("बट", "but");
        addDeva("यस", "yes");
        addDeva("वर्क", "work");
        addDeva("वर्किंग", "working");
        addDeva("वर्क्स", "works");
        addDeva("वर्क्ड", "worked");
        addDeva("राइट", "right");
        addDeva("लेफ्ट", "left");
        addDeva("शॉर्ट", "short");
        addDeva("लॉन्ग", "long");
        addDeva("स्लो", "slow");
        addDeva("हाई", "high");
        addDeva("क्लियर", "clear");
        addDeva("डन", "done");
        addDeva("मोर", "more");
        addDeva("लेस", "less");
        addDeva("ओनली", "only");
        addDeva("एनी", "any");
        addDeva("मनी", "money");
        addDeva("टॉप", "top");
        addDeva("बॉटम", "bottom");
        addDeva("एवरेज", "average");
        addDeva("बग", "bug");
        addDeva("बग्स", "bugs");
        addDeva("फिक्स्ड", "fixed");
        addDeva("फ़िक्स्ड", "fixed");
        addDeva("टेस्टिंग", "testing");
        addDeva("डिबगिंग", "debugging");
        addDeva("चेंज", "change");
        addDeva("चेंजेस", "changes");
        addDeva("चेंज्ड", "changed");
        addDeva("क्लिक", "click");
        addDeva("क्लिक्ड", "clicked");
        addDeva("बिल्डिंग", "building");
        addDeva("इंस्टॉल्ड", "installed");
        addDeva("इंस्टॉलिंग", "installing");
        addDeva("डाउनलोडेड", "downloaded");
        addDeva("डाउनलोडिंग", "downloading");
        addDeva("अपलोडेड", "uploaded");
        addDeva("अपलोडिंग", "uploading");
        addDeva("अपडेटेड", "updated");
        addDeva("अपडेटिंग", "updating");
        addDeva("सेंडिंग", "sending");
        addDeva("कनेक्टेड", "connected");
        addDeva("कनेक्टिंग", "connecting");
        addDeva("डिस्कनेक्टेड", "disconnected");
        addDeva("इनेबल्ड", "enabled");
        addDeva("डिसेबल्ड", "disabled");
        addDeva("सपोर्टेड", "supported");
        addDeva("क्रिएटेड", "created");
        addDeva("डिलीटेड", "deleted");
        addDeva("सेव्ड", "saved");
        addDeva("सिलेक्टेड", "selected");
        addDeva("सेलेक्टेड", "selected");
        addDeva("रिमूव्ड", "removed");
        addDeva("रिस्पॉन्स", "response");
        addDeva("रिट्राई", "retry");
        addDeva("टाइमआउट", "timeout");
        addDeva("यूज", "use");
        addDeva("यूज़", "use");
        addDeva("यूज्ड", "used");
        addDeva("यूज़्ड", "used");
        addDeva("यूजिंग", "using");
        addDeva("यूज़िंग", "using");
        addDeva("शो", "show");
        addDeva("गॉट", "got");
        addDeva("मेक", "make");
        addDeva("मेकिंग", "making");
        addDeva("टेक", "take");
        addDeva("टेकिंग", "taking");
        addDeva("गिव", "give");
        addDeva("गिविंग", "giving");
        addDeva("लुक", "look");
        addDeva("लुकिंग", "looking");
        addDeva("कमिंग", "coming");
        addDeva("गोइंग", "going");
        addDeva("रनिंग", "running");
        addDeva("लर्निंग", "learning");
        addDeva("रीडिंग", "reading");
        addDeva("राइटिंग", "writing");
        addDeva("लिसनिंग", "listening");
        addDeva("वॉचिंग", "watching");
        addDeva("प्लेइंग", "playing");
        addDeva("क्रिएटिंग", "creating");
        addDeva("प्रोवाइड", "provide");
        addDeva("कॉलिंग", "calling");
        addDeva("पर्सनल", "personal");
        addDeva("प्रोफेशनल", "professional");
        addDeva("बिजनेस", "business");
        addDeva("बिज़नेस", "business");
        addDeva("कम्पनी", "company");
        addDeva("कंपनी", "company");
        addDeva("कमेंट्स", "comments");
        addDeva("कस्टमाइज", "customize");
        addDeva("कस्टमाइज़", "customize");
        addDeva("सिंक", "sync");
        addDeva("लॉजिक", "logic");
        addDeva("स्ट्रिंग", "string");
        addDeva("कंपोनेंट", "component");
        addDeva("कॉन्फ़िग", "config");
        addDeva("कॉन्फिग", "config");
        addDeva("कॉन्फ़िगर", "configure");
        addDeva("कॉन्फ़िगरेशन", "configuration");
        addDeva("रिलीज़", "release");
        addDeva("रिलीज", "release");
        addDeva("फ्रेंड", "friend");
        addDeva("फ़्रेंड", "friend");
        addDeva("फ्रेंड्स", "friends");
        addDeva("फ़्रेंड्स", "friends");
        addDeva("फैमिली", "family");
        addDeva("फ़ैमिली", "family");
        addDeva("टीचर", "teacher");
        addDeva("स्टूडेंट", "student");
        addDeva("स्टूडेंट्स", "students");
        addDeva("ब्रेकफास्ट", "breakfast");
        addDeva("लंच", "lunch");
        addDeva("डिनर", "dinner");
        addDeva("फूड", "food");
        addDeva("प्राइस", "price");
        addDeva("रिचार्ज", "recharge");

        // High-frequency everyday English words commonly emitted in Devanagari by Hindi ASR
        addDeva("बेटर", "better");
        addDeva("थिस", "this");
        addDeva("थैट", "that");
        addDeva("थिंग", "thing");
        addDeva("थिंग्स", "things");
        addDeva("फर्स्ट", "first");
        addDeva("थर्ड", "third");
        addDeva("मोस्ट", "most");
        addDeva("अंडर", "under");
        addDeva("ओवर", "over");
        addDeva("अराउंड", "around");
        addDeva("अवे", "away");
        addDeva("डाउन", "down");
        addDeva("फाइन", "fine");
        addDeva("फ़ाइन", "fine");
        addDeva("ग्रेट", "great");
        addDeva("बैड", "bad");
        addDeva("स्मॉल", "small");
        addDeva("स्माल", "small");
        addDeva("प्रोबेबली", "probably");
        addDeva("कंप्लीटली", "completely");
        addDeva("करंटली", "currently");
        addDeva("रिसेंटली", "recently");
        addDeva("यूजुअली", "usually");
        addDeva("यूज़ुअली", "usually");
        addDeva("ट्राय", "try");
        addDeva("ट्राई", "try");
        addDeva("ईजी", "easy");
        addDeva("ईज़ी", "easy");
        addDeva("हार्ड", "hard");
        addDeva("सेम", "same");
        addDeva("अमेजिंग", "amazing");
        addDeva("अमेज़िंग", "amazing");
        addDeva("ऑसम", "awesome");
        addDeva("थिंकिंग", "thinking");
        addDeva("टॉकिंग", "talking");
        addDeva("गेटिंग", "getting");
        addDeva("एडिटिंग", "editing");
        addDeva("टुडे", "today");
        addDeva("टुमारो", "tomorrow");
        addDeva("यस्टरडे", "yesterday");
        addDeva("इंपॉर्टेंट", "important");
        addDeva("इम्पॉर्टेंट", "important");
        addDeva("एक्जेक्टली", "exactly");
        addDeva("देम", "them");
        addDeva("व्हाय", "why");
        addDeva("व्हाइल", "while");
        addDeva("अंटिल", "until");
        addDeva("अनलेस", "unless");
        addDeva("सिंस", "since");
        addDeva("ईच", "each");
        addDeva("एवरी", "every");
        addDeva("बोथ", "both");
        addDeva("मेनी", "many");
        addDeva("मच", "much");
        addDeva("फ्यू", "few");
        addDeva("फ़्यू", "few");
        addDeva("लिटिल", "little");
        addDeva("एवरीवन", "everyone");
        addDeva("समवन", "someone");
        addDeva("इफ", "if");
        addDeva("इफ़", "if");
        addDeva("ऑल", "all");
        addDeva("दीज", "these");
        addDeva("दीज़", "these");
        addDeva("दोज़", "those");

        // High-frequency mixed-script conversational & tech English words
        addDeva("प्रायोरिटी", "priority");
        addDeva("प्राइऑरिटी", "priority");
        addDeva("एक्यूरेट", "accurate");
        addDeva("एक्युरेट", "accurate");
        addDeva("एक्यूरेसी", "accuracy");
        addDeva("एक्युरेसी", "accuracy");
        addDeva("एक्साम्पल", "example");
        addDeva("अचीव", "achieve");
        addDeva("इंटेलिजेंस", "intelligence");
        addDeva("इंटेलीजेंस", "intelligence");
        addDeva("यूज", "use");
        addDeva("यूज़", "use");
        addDeva("बिल्ड", "build");
        addDeva("मोटिव", "motive");
        addDeva("इम्प्लीमेंट", "implement");
        addDeva("इंप्लीमेंट", "implement");
        addDeva("इम्प्लीमेंटेशन", "implementation");
        addDeva("इंप्लीमेंटेशन", "implementation");
        addDeva("रैम्बलर", "Rambler");
        addDeva("रैंबलर", "Rambler");
        addDeva("विस्पर", "Whisper");
        addDeva("व्हिस्पर", "Whisper");
        addDeva("शेरपा", "Sherpa");
        addDeva("फंक्शन", "function");
        addDeva("फंक्शंस", "functions");
        addDeva("फंक्शनैलिटी", "functionality");
        addDeva("स्ट्रक्चर", "structure");
        addDeva("डिजाइन", "design");
        addDeva("डिज़ाइन", "design");
        addDeva("प्रोसेस", "process");
        addDeva("प्रोसेसिंग", "processing");
        addDeva("क्वोटा", "quota");
        addDeva("लिमिट", "limit");
        addDeva("लॉजिक", "logic");
        addDeva("मॉडल", "model");
        addDeva("मॉडल्स", "models");
        addDeva("डिटेक्शन", "detection");
        addDeva("कन्फर्म", "confirm");
        addDeva("फीडबैक", "feedback");
        addDeva("कंट्रोल", "control");
        addDeva("परफेक्ट", "perfect");
        addDeva("परफेक्शन", "perfection");
        addDeva("स्पेशली", "specially");
        addDeva("स्पेशियली", "specially");
        addDeva("एक्चुअली", "actually");
        addDeva("बेसिकली", "basically");
        addDeva("डेफिनेटली", "definitely");
        addDeva("प्रॉपर्ली", "properly");
        addDeva("कंटीन्यूअस", "continuous");
        addDeva("कंटिन्यूअस", "continuous");
        addDeva("अवेलेबल", "available");
        addDeva("रिक्वायर्ड", "required");
    }

    private static void addDeva(String deva, String english) {
        DEVA_TO_EN.put(deva, english);
    }

    /**
     * Processes raw speech text according to active language, script mode,
     * and optional user custom dictionary overrides.
     */
    public static String process(
            String rawText,
            String languageId,
            ScriptMode mode,
            Map<String, String> customDictionary,
            boolean usePurnaViramForIndic) {
        return process(rawText, languageId, mode, customDictionary, usePurnaViramForIndic, true);
    }

    /**
     * Detects the dominant non-Latin script in raw speech text so mixed-script separation
     * and punctuation rules always match what was actually SPOKEN — even when the manual
     * typing keyboard is set to English ("en").
     */
    public static String detectEffectiveLanguageId(String text, String fallbackLangId) {
        String fallback = (fallbackLangId != null && !fallbackLangId.isEmpty()) ? fallbackLangId : "hi";
        if (text == null || text.isEmpty()) {
            return fallback;
        }
        int deva = 0, beng = 0, guru = 0, gujr = 0, orya = 0, taml = 0, telu = 0, knda = 0, mlym = 0, arab = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= '\u0900' && c <= '\u097F') deva++;
            else if (c >= '\u0980' && c <= '\u09FF') beng++;
            else if (c >= '\u0A00' && c <= '\u0A7F') guru++;
            else if (c >= '\u0A80' && c <= '\u0AFF') gujr++;
            else if (c >= '\u0B00' && c <= '\u0B7F') orya++;
            else if (c >= '\u0B80' && c <= '\u0BFF') taml++;
            else if (c >= '\u0C00' && c <= '\u0C7F') telu++;
            else if (c >= '\u0C80' && c <= '\u0CFF') knda++;
            else if (c >= '\u0D00' && c <= '\u0D7F') mlym++;
            else if ((c >= '\u0600' && c <= '\u06FF') || (c >= '\u0750' && c <= '\u077F')) arab++;
        }
        int max = deva;
        String winner = "deva";
        if (beng > max) { max = beng; winner = "beng"; }
        if (guru > max) { max = guru; winner = "guru"; }
        if (gujr > max) { max = gujr; winner = "gujr"; }
        if (orya > max) { max = orya; winner = "orya"; }
        if (taml > max) { max = taml; winner = "taml"; }
        if (telu > max) { max = telu; winner = "telu"; }
        if (knda > max) { max = knda; winner = "knda"; }
        if (mlym > max) { max = mlym; winner = "mlym"; }
        if (arab > max) { max = arab; winner = "arab"; }

        if (max == 0) {
            return fallback;
        }
        switch (winner) {
            case "deva":
                if ("hi".equals(fallback) || "mr".equals(fallback) || "ne".equals(fallback)
                        || "sa".equals(fallback) || "kok".equals(fallback) || "mai".equals(fallback)
                        || "doi".equals(fallback) || "brx".equals(fallback)) {
                    return fallback;
                }
                return "hi";
            case "beng":
                return ("as".equals(fallback) || "mni".equals(fallback)) ? fallback : "bn";
            case "guru": return "pa";
            case "gujr": return "gu";
            case "orya": return "or";
            case "taml": return "ta";
            case "telu": return "te";
            case "knda": return "kn";
            case "mlym": return "ml";
            case "arab":
                return ("ur".equals(fallback) || "ar".equals(fallback) || "fa".equals(fallback)
                        || "ks".equals(fallback) || "sd".equals(fallback)) ? fallback : "ur";
            default:
                return fallback;
        }
    }

    public static String process(
            String rawText,
            String languageId,
            ScriptMode mode,
            Map<String, String> customDictionary,
            boolean usePurnaViramForIndic,
            boolean capitalizeStart) {
        if (rawText == null || rawText.trim().isEmpty()) {
            return "";
        }
        String effectiveLangId = (mode == ScriptMode.MIXED)
                ? detectEffectiveLanguageId(rawText, languageId)
                : languageId;

        // Preserve deliberate line breaks inserted by spoken commands ("new line", "new paragraph")
        String[] lines = rawText.split("\n", -1);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) {
                out.append('\n');
            }
            String line = lines[i].trim().replaceAll("[ \\t]+", " ");
            if (line.isEmpty()) {
                continue;
            }
            String processedLine;
            if (mode == ScriptMode.PURE_NATIVE) {
                processedLine = cleanupPunctuationSpacing(line, effectiveLangId, mode, usePurnaViramForIndic);
            } else if (mode == ScriptMode.PURE_ENGLISH) {
                processedLine = applyMappings(line, effectiveLangId, customDictionary, true);
                processedLine = cleanupPunctuationSpacing(processedLine, "en", mode, false);
            } else {
                // MIXED mode: keep native words in native script and English words in Latin script
                processedLine = applyMappings(line, effectiveLangId, customDictionary, false);
                processedLine = cleanupPunctuationSpacing(processedLine, effectiveLangId, mode, usePurnaViramForIndic);
            }
            out.append(processedLine);
        }

        String finalText = out.toString();
        if (mode == ScriptMode.PURE_ENGLISH && capitalizeStart) {
            finalText = capitalizeSentenceStart(finalText);
        }
        return finalText;
    }

    private static String applyMappings(
            String input,
            String languageId,
            Map<String, String> customDictionary,
            boolean pureEnglishMode) {
        String text = input;

        // 1. Apply custom user dictionary multi-word phrases first (highest priority, longest-first, boundary-safe)
        if (customDictionary != null && !customDictionary.isEmpty()) {
            List<Map.Entry<String, String>> customPhrases = new ArrayList<>();
            for (Map.Entry<String, String> entry : customDictionary.entrySet()) {
                String k = entry.getKey();
                String v = entry.getValue();
                if (k != null && !k.isEmpty() && v != null && !v.isEmpty() && k.contains(" ")) {
                    customPhrases.add(entry);
                }
            }
            customPhrases.sort((a, b) -> Integer.compare(b.getKey().length(), a.getKey().length()));
            for (Map.Entry<String, String> entry : customPhrases) {
                text = replacePhraseWithBoundary(text, entry.getKey(), entry.getValue());
            }
        }

        // 1b. Apply regional multi-word phrases (e.g. Urdu "کی بورڈ", "واٹس ایپ", "آن لائن")
        Map<String, String> regionalMap = MultiScriptDictionaries.getForLanguage(languageId);
        if (regionalMap != null && !regionalMap.isEmpty()) {
            List<Map.Entry<String, String>> regionalPhrases = new ArrayList<>();
            for (Map.Entry<String, String> entry : regionalMap.entrySet()) {
                if (entry.getKey().contains(" ")) {
                    regionalPhrases.add(entry);
                }
            }
            regionalPhrases.sort((a, b) -> Integer.compare(b.getKey().length(), a.getKey().length()));
            for (Map.Entry<String, String> entry : regionalPhrases) {
                if (text.contains(entry.getKey())) {
                    text = replacePhraseWithBoundary(text, entry.getKey(), entry.getValue());
                }
            }
        }

        // 2. Apply built-in Devanagari multi-word phrases (longest-first, boundary-safe so Indic words aren't corrupted)
        List<Map.Entry<String, String>> builtInPhrases = new ArrayList<>(PHRASE_MAP.entrySet());
        builtInPhrases.sort((a, b) -> Integer.compare(b.getKey().length(), a.getKey().length()));
        for (Map.Entry<String, String> entry : builtInPhrases) {
            if (text.contains(entry.getKey())) {
                text = replacePhraseWithBoundary(text, entry.getKey(), entry.getValue());
            }
        }

        // 3. Tokenize by whitespace and preserve leading/trailing punctuation
        String[] tokens = text.split("\\s+");
        String[] leadingArr = new String[tokens.length];
        String[] trailingArr = new String[tokens.length];
        String[] origCoreArr = new String[tokens.length];
        String[] resolvedArr = new String[tokens.length];

        // Pass 1: Resolve unambiguous single-word mappings (custom -> regional -> Devanagari)
        for (int i = 0; i < tokens.length; i++) {
            String token = tokens[i];
            String leading = "";
            String trailing = "";
            int start = 0;
            int end = token.length();
            while (start < end && isBoundaryPunct(token.charAt(start))) {
                leading += token.charAt(start);
                start++;
            }
            while (end > start && isBoundaryPunct(token.charAt(end - 1))) {
                trailing = token.charAt(end - 1) + trailing;
                end--;
            }
            String core = token.substring(start, end);
            leadingArr[i] = leading;
            trailingArr[i] = trailing;
            origCoreArr[i] = core;
            if (core.isEmpty()) {
                resolvedArr[i] = "";
                continue;
            }

            String replacement = null;
            if (customDictionary != null && customDictionary.containsKey(core)) {
                replacement = customDictionary.get(core);
            } else if (regionalMap != null && regionalMap.containsKey(core)) {
                replacement = regionalMap.get(core);
            } else if (DEVA_TO_EN.containsKey(core)) {
                replacement = DEVA_TO_EN.get(core);
            } else if (!pureEnglishMode && core.length() > 1 && core.endsWith("ें")) {
                // Avoid mis-converting Hindi plurals
                replacement = null;
            } else {
                // Try normalized nukta-stripped match (e.g. फ़ोन -> फोन)
                String normalized = stripNukta(core);
                if (DEVA_TO_EN.containsKey(normalized)) {
                    replacement = DEVA_TO_EN.get(normalized);
                }
            }

            resolvedArr[i] = replacement != null ? replacement : core;
        }

        // Pass 2: Context-aware disambiguation for common Hindi/English homophones
        // Run 2 quick sweeps so chains like "विल हैप्पेन ओं राइटिंग" or "टेल मी टू गो" resolve cleanly.
        for (int sweep = 0; sweep < 2; sweep++) {
            for (int i = 0; i < tokens.length; i++) {
                String orig = origCoreArr[i];
                if (orig.isEmpty()) continue;
                if (customDictionary != null && customDictionary.containsKey(orig)) continue;

                String prev = (i > 0) ? resolvedArr[i - 1].toLowerCase(Locale.ROOT) : "";
                String prevOrig = (i > 0) ? origCoreArr[i - 1] : "";
                String next = (i + 1 < tokens.length) ? resolvedArr[i + 1].toLowerCase(Locale.ROOT) : "";
                String nextOrig = (i + 1 < tokens.length) ? origCoreArr[i + 1] : "";

                // "एंड" / "ऐंड": overwhelmingly "and" in Hinglish; "end" only in clear end-contexts
                if ("एंड".equals(orig) || "ऐंड".equals(orig)) {
                    boolean prevEndCtx = END_PREV_CONTEXT.contains(prev) || END_PREV_CONTEXT.contains(prevOrig);
                    boolean nextEndCtx = END_NEXT_CONTEXT.contains(next);
                    boolean hindiPossessiveEnd = ("के".equals(prevOrig) || "का".equals(prevOrig) || "की".equals(prevOrig))
                            && nextEndCtx;
                    if (prevEndCtx || hindiPossessiveEnd
                            || "करो".equals(next) || "करना".equals(next) || "किया".equals(next)
                            || "हो".equals(next) || "होता".equals(next) || "होती".equals(next)
                            || "होगा".equals(next) || "गया".equals(next) || "गई".equals(next)
                            || "डेट".equals(next) || "date".equals(next)
                            || "टाइम".equals(next) || "time".equals(next)
                            || "पॉइंट".equals(next) || "point".equals(next)) {
                        resolvedArr[i] = "end";
                    } else {
                        resolvedArr[i] = "and";
                    }
                    continue;
                }

                // "आई" (Hindi "came" / Marathi "mother" vs English "I")
                if ("आई".equals(orig) && !next.isEmpty() && ENGLISH_PRONOUN_FOLLOWERS.contains(next)) {
                    resolvedArr[i] = "I";
                    continue;
                }
                // "दे" (Hindi "give" vs English "they")
                if ("दे".equals(orig) && !next.isEmpty() && ENGLISH_PRONOUN_FOLLOWERS.contains(next)) {
                    resolvedArr[i] = "they";
                    continue;
                }
                // "वी" (English "we" before English aux/verb)
                if ("वी".equals(orig) && !next.isEmpty() && ENGLISH_PRONOUN_FOLLOWERS.contains(next)) {
                    resolvedArr[i] = "we";
                    continue;
                }
                // "शी" (English "she" before English aux/verb)
                if ("शी".equals(orig) && !next.isEmpty() && ENGLISH_PRONOUN_FOLLOWERS.contains(next)) {
                    resolvedArr[i] = "she";
                    continue;
                }

                // "आईटी" -> "it" in English clause context (e.g. "I think आईटी will better")
                // Keeps "IT" for real IT-sector nouns ("IT company", "IT sector", "IT job", etc.)
                if ("आईटी".equals(orig)) {
                    boolean itNounCtx = "कंपनी".equals(nextOrig) || "company".equals(next)
                            || "सेक्टर".equals(nextOrig) || "sector".equals(next)
                            || "इंडस्ट्री".equals(nextOrig) || "industry".equals(next)
                            || "जॉब".equals(nextOrig) || "job".equals(next)
                            || "टीम".equals(nextOrig) || "team".equals(next)
                            || "सपोर्ट".equals(nextOrig) || "support".equals(next)
                            || "फील्ड".equals(nextOrig) || "field".equals(next)
                            || "विभाग".equals(nextOrig) || "सेल".equals(nextOrig)
                            || "डिपार्टमेंट".equals(nextOrig) || "department".equals(next)
                            || "इंजीनियर".equals(nextOrig) || "engineer".equals(next)
                            || "प्रोफेशनल".equals(nextOrig) || "कोर्स".equals(nextOrig)
                            || "हब".equals(nextOrig) || "पार्क".equals(nextOrig);
                    if (itNounCtx) {
                        resolvedArr[i] = "IT";
                        continue;
                    }
                    boolean prevEnCheck = isAsciiEnglishWord(prev);
                    boolean nextEnCheck = isAsciiEnglishWord(next);
                    if ((prevEnCheck && nextEnCheck)
                            || (!next.isEmpty() && ENGLISH_PRONOUN_FOLLOWERS.contains(next))
                            || (prevEnCheck && ("think".equals(prev) || "hope".equals(prev) || "know".equals(prev)
                            || "feel".equals(prev) || "if".equals(prev) || "when".equals(prev)
                            || "that".equals(prev) || "make".equals(prev) || "fix".equals(prev)
                            || "check".equals(prev) || "try".equals(prev) || "use".equals(prev)
                            || "test".equals(prev) || "see".equals(prev) || "is".equals(prev)
                            || "do".equals(prev) || "did".equals(prev)))) {
                        resolvedArr[i] = "it";
                        continue;
                    }
                }

                // "बीन" -> "been" strictly in English aux context (protects Hindi "बीन" instrument/beans)
                if ("बीन".equals(orig) && ("have".equals(prev) || "has".equals(prev) || "had".equals(prev)
                        || "never".equals(prev) || "always".equals(prev) || "already".equals(prev)
                        || "not".equals(prev) || "also".equals(prev))) {
                    resolvedArr[i] = "been";
                    continue;
                }

                boolean prevEn = isAsciiEnglishWord(prev);
                boolean nextEn = isAsciiEnglishWord(next);

                // "सो" -> "so" strictly in English context (protects Hindi "सो जाओ" / "सो रहा")
                if ("सो".equals(orig) && ((prevEn && nextEn)
                        || (nextEn && ("much".equals(next) || "many".equals(next) || "good".equals(next)
                        || "bad".equals(next) || "fast".equals(next) || "slow".equals(next)
                        || "easy".equals(next) || "hard".equals(next) || "nice".equals(next)
                        || "great".equals(next) || "cool".equals(next) || "that".equals(next)
                        || "far".equals(next) || "long".equals(next))))) {
                    resolvedArr[i] = "so";
                    continue;
                }

                // "सम" -> "some" strictly in English context (protects Hindi "सम संख्या")
                if ("सम".equals(orig) && nextEn && (prevEn || "time".equals(next) || "day".equals(next)
                        || "people".equals(next) || "work".equals(next) || "issue".equals(next)
                        || "problem".equals(next) || "more".equals(next) || "help".equals(next))) {
                    resolvedArr[i] = "some";
                    continue;
                }

                // "ओं" / "ऑन" / "ओन" -> "on" in English context (e.g. "what will happen ओं writing")
                // Never touches Hindi religious/sanskrit phrases like "ओं नमः" or "ओं शांति".
                if (("ओं".equals(orig) || "ऑन".equals(orig) || "ओन".equals(orig))
                        && !"नमः".equals(nextOrig) && !"शांति".equals(nextOrig) && !"स्वाहा".equals(nextOrig)) {
                    if ((prevEn && nextEn)
                            || (prevEn && ON_PREV_EN.contains(prev))
                            || (nextEn && ON_NEXT_EN.contains(next))) {
                        resolvedArr[i] = "on";
                        continue;
                    }
                }

                // "ऑफ" / "ऑफ़" -> "off" after phrasal verbs, or "of" strictly between two English words
                if ("ऑफ".equals(orig) || "ऑफ़".equals(orig)) {
                    if (prevEn && OFF_PREV_EN.contains(prev)) {
                        resolvedArr[i] = "off";
                        continue;
                    }
                    if (prevEn && nextEn) {
                        resolvedArr[i] = "of";
                        continue;
                    }
                }

                // "मी" -> "me" after English verbs/prepositions (e.g. "tell me", "help me", "with me")
                if ("मी".equals(orig) && prevEn && ME_PREV_EN.contains(prev)) {
                    resolvedArr[i] = "me";
                    continue;
                }

                // "यू" -> "you" when adjacent to clear English words
                if ("यू".equals(orig) && (prevEn && nextEn
                        || (prevEn && ME_PREV_EN.contains(prev))
                        || (nextEn && ENGLISH_PRONOUN_FOLLOWERS.contains(next)))) {
                    resolvedArr[i] = "you";
                    continue;
                }

                // "ओर" / "और" + "नो" / "नॉट" / "नोट" -> "or" in English clause context (e.g. "work or not", "yes or no")
                if (("ओर".equals(orig) || "और".equals(orig)) && prevEn
                        && ("नो".equals(nextOrig) || "no".equals(next)
                        || "नॉट".equals(nextOrig) || "नोट".equals(nextOrig) || "not".equals(next))) {
                    resolvedArr[i] = "or";
                    continue;
                }
                if ("नो".equals(orig) && prevEn && ("or".equals(prev) || "say".equals(prev) || "said".equals(prev)
                        || "with".equals(prev) || "for".equals(prev) || "have".equals(prev) || "has".equals(prev)
                        || "means".equals(prev) || "mean".equals(prev) || "got".equals(prev) || "if".equals(prev))) {
                    resolvedArr[i] = "no";
                    continue;
                }
                if ("नॉट".equals(orig) && (prevEn || nextEn)) {
                    resolvedArr[i] = "not";
                    continue;
                }
                if ("नोट".equals(orig) && prevEn && ("or".equals(prev) || "is".equals(prev) || "are".equals(prev)
                        || "was".equals(prev) || "were".equals(prev) || "will".equals(prev) || "would".equals(prev)
                        || "can".equals(prev) || "could".equals(prev) || "do".equals(prev) || "does".equals(prev)
                        || "did".equals(prev) || "have".equals(prev) || "has".equals(prev) || "had".equals(prev)
                        || "why".equals(prev) || "if".equals(prev))) {
                    resolvedArr[i] = "not";
                    continue;
                }
                if ("थन".equals(orig) && prevEn && ("better".equals(prev) || "more".equals(prev)
                        || "less".equals(prev) || "greater".equals(prev) || "rather".equals(prev)
                        || "other".equals(prev) || "faster".equals(prev) || "slower".equals(prev)
                        || "higher".equals(prev) || "lower".equals(prev) || "easier".equals(prev)
                        || "harder".equals(prev) || "older".equals(prev) || "newer".equals(prev)
                        || "bigger".equals(prev) || "smaller".equals(prev) || "worse".equals(prev)
                        || "sooner".equals(prev) || "earlier".equals(prev) || "later".equals(prev))) {
                    resolvedArr[i] = "than";
                    continue;
                }

                // Strict sandwich rule (BOTH neighbors must be English) so pure Hindi words are 100% safe!
                if (prevEn && nextEn) {
                    if ("टू".equals(orig) || "टु".equals(orig)) {
                        resolvedArr[i] = "to";
                    } else if ("इन".equals(orig)) {
                        resolvedArr[i] = "in";
                    } else if ("एट".equals(orig) || "ऐट".equals(orig)) {
                        resolvedArr[i] = "at";
                    } else if ("ए".equals(orig)) {
                        resolvedArr[i] = "a";
                    } else if ("बाय".equals(orig)) {
                        resolvedArr[i] = "by";
                    } else if ("इज़".equals(orig) || "इज".equals(orig) || "इस".equals(orig)) {
                        resolvedArr[i] = "is";
                    } else if ("आर".equals(orig)) {
                        resolvedArr[i] = "are";
                    } else if ("ओर".equals(orig)) {
                        resolvedArr[i] = "or";
                    } else if ("नो".equals(orig)) {
                        resolvedArr[i] = "no";
                    }
                }
            }
        }

        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < tokens.length; i++) {
            if (i > 0) sb.append(' ');
            if (origCoreArr[i].isEmpty()) {
                sb.append(tokens[i]);
            } else {
                sb.append(leadingArr[i]).append(resolvedArr[i]).append(trailingArr[i]);
            }
        }
        return sb.toString();
    }

    private static String replacePhraseWithBoundary(String text, String phrase, String replacement) {
        if (text == null || phrase == null || phrase.isEmpty()) return text;
        StringBuilder out = null;
        int from = 0;
        int pLen = phrase.length();
        while (true) {
            int idx = text.indexOf(phrase, from);
            if (idx < 0) break;
            boolean startOk = (idx == 0) || !isWordChar(text.charAt(idx - 1));
            int afterIdx = idx + pLen;
            boolean endOk = (afterIdx >= text.length()) || !isWordChar(text.charAt(afterIdx));
            if (startOk && endOk) {
                if (out == null) out = new StringBuilder(text.length());
                out.append(text, from, idx).append(replacement);
                from = afterIdx;
            } else {
                if (out == null) out = new StringBuilder(text.length());
                out.append(text, from, idx + 1);
                from = idx + 1;
            }
        }
        if (out == null) return text;
        out.append(text, from, text.length());
        return out.toString();
    }

    private static boolean isWordChar(char c) {
        if (Character.isLetterOrDigit(c)) return true;
        int type = Character.getType(c);
        return type == Character.NON_SPACING_MARK
                || type == Character.COMBINING_SPACING_MARK
                || type == Character.ENCLOSING_MARK;
    }

    private static String stripNukta(String s) {
        return s.replace("\u093C", "");
    }

    private static boolean isBoundaryPunct(char c) {
        return c == ',' || c == '.' || c == '?' || c == '!' || c == ':' || c == ';'
                || c == '।' || c == '॥' || c == '(' || c == ')' || c == '[' || c == ']'
                || c == '"' || c == '\'' || c == '،' || c == '؟' || c == '۔';
    }

    public static String cleanupPunctuationSpacing(
            String text,
            String languageId,
            ScriptMode mode,
            boolean usePurnaViramForIndic) {
        String out = text;
        // Remove spaces before closing punctuation
        out = out.replaceAll("\\s+([,.?!:;।॥)\\]،؟۔])", "$1");
        // Remove spaces after opening punctuation
        out = out.replaceAll("([(\\[])\\s+", "$1");
        // Collapse repeated spaces
        out = out.replaceAll(" {2,}", " ").trim();

        LanguageProfile profile = LanguageProfile.getById(languageId);
        if (profile.isIndic && "।".equals(profile.purnaViram) && mode != ScriptMode.PURE_ENGLISH) {
            if (!usePurnaViramForIndic) {
                out = out.replace("।", ".");
            }
        }
        return out;
    }

    public static String capitalizeSentenceStart(String text) {
        if (text == null || text.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(text);
        boolean capNext = true;
        for (int i = 0; i < sb.length(); i++) {
            char c = sb.charAt(i);
            if (capNext && Character.isLetter(c) && c < 128) {
                sb.setCharAt(i, Character.toUpperCase(c));
                capNext = false;
            } else if (c == '.' || c == '?' || c == '!' || c == '\n') {
                capNext = true;
            } else if (!Character.isWhitespace(c)) {
                capNext = false;
            }
        }
        return sb.toString();
    }

    public static int getBuiltInDictionarySize() {
        return DEVA_TO_EN.size() + PHRASE_MAP.size();
    }

    public static int getTotalBuiltInDictionarySize() {
        return getBuiltInDictionarySize() + MultiScriptDictionaries.getTotalEntryCount();
    }

    public static Map<String, String> getSampleBuiltInEntries() {
        Map<String, String> sample = new LinkedHashMap<>();
        sample.put("एंड्रॉयड", "Android");
        sample.put("फोन", "phone");
        sample.put("एप्लीकेशन", "application");
        sample.put("वॉइस टाइपिंग", "voice typing");
        sample.put("कीबोर्ड", "keyboard");
        sample.put("लैंग्वेज", "language");
        sample.put("सेपरेटली", "separately");
        sample.put("टाइप", "type");
        sample.put("टॉकबैक", "TalkBack");
        sample.put("व्हाट्सएप", "WhatsApp");
        sample.put("यूट्यूब", "YouTube");
        sample.put("वाईफाई", "Wi-Fi");
        return sample;
    }

    /**
     * Pixel Rambler-style lightweight local cleanup for spoken filler hesitations
     * and immediate English stutter duplicates, preserving Indic reduplications.
     */
    public static String cleanRamblerFillers(String text) {
        if (text == null || text.trim().isEmpty()) return text != null ? text : "";
        String[] tokens = text.trim().split("\\s+");
        StringBuilder sb = new StringBuilder();
        String prevNorm = "";
        for (String tok : tokens) {
            String bare = tok.replaceAll("^[\\p{Punct}]+|[\\p{Punct}]+$", "").toLowerCase(Locale.ROOT);
            if (bare.equals("um") || bare.equals("umm") || bare.equals("uh") || bare.equals("uhh")
                    || bare.equals("erm") || bare.equals("er")
                    || bare.equals("उम्म") || bare.equals("आह") || bare.equals("અમ")) {
                continue;
            }
            boolean isLatin = !bare.isEmpty() && bare.matches("[a-z]+");
            if (isLatin && bare.equals(prevNorm)
                    && (bare.equals("the") || bare.equals("i") || bare.equals("is")
                        || bare.equals("to") || bare.equals("and") || bare.equals("a")
                        || bare.equals("in") || bare.equals("of") || bare.equals("that")
                        || bare.equals("it") || bare.equals("we") || bare.equals("you"))) {
                continue;
            }
            if (sb.length() > 0) sb.append(' ');
            sb.append(tok);
            prevNorm = bare;
        }
        return sb.toString().trim();
    }
}
