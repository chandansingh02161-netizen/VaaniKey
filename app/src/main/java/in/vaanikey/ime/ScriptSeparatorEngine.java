package in.vaanikey.ime;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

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

    // Multi-word Devanagari phrases mapped to English spellings (checked first)
    private static final Map<String, String> PHRASE_MAP = new LinkedHashMap<>();

    // Single-word Devanagari -> English mappings
    private static final Map<String, String> DEVA_TO_EN = new HashMap<>();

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
        PHRASE_MAP.put("प्ले स्टोर", "Play Store");
        PHRASE_MAP.put("स्क्रीन रीडर", "screen reader");
        PHRASE_MAP.put("स्क्रीन शॉट", "screenshot");
        PHRASE_MAP.put("क्यू आर कोड", "QR code");
        PHRASE_MAP.put("फुल स्क्रीन", "full screen");
        PHRASE_MAP.put("ऑन लाइन", "online");
        PHRASE_MAP.put("ऑफ लाइन", "offline");
        PHRASE_MAP.put("थैंक यू", "thank you");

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
        addDeva("बस", "bus");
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
        addDeva("हिंदी", "हिन्दी");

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
        addDeva("एंड", "end");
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
        addDeva("इनबॉक्स", "inbox");
        addDeva("इन्फॉर्मेशन", "information");
        addDeva("इंफॉर्मेशन", "information");
        addDeva("इनपुट", "input");
        addDeva("इंटरव्यू", "interview");
        addDeva("इनवाइट", "invite");
        addDeva("आइटम", "item");
        addDeva("की", "key");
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
        addDeva("पे", "pay");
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
        addDeva("पेटीएम", "Paytm");
        addDeva("डिजीलॉकर", "DigiLocker");
        addDeva("आधार", "Aadhaar");
        addDeva("पैन", "PAN");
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
        addDeva("मी", "Mi");
        addDeva("जियो", "Jio");
        addDeva("एयरटेल", "Airtel");
        addDeva("वीआई", "Vi");
        addDeva("बीएसएनएल", "BSNL");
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
        if (rawText == null || rawText.trim().isEmpty()) {
            return "";
        }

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
                processedLine = cleanupPunctuationSpacing(line, languageId, mode, usePurnaViramForIndic);
            } else if (mode == ScriptMode.PURE_ENGLISH) {
                processedLine = applyMappings(line, customDictionary, true);
                processedLine = cleanupPunctuationSpacing(processedLine, "en", mode, false);
            } else {
                // MIXED mode: keep Indic words in native script and English words in Latin script
                processedLine = applyMappings(line, customDictionary, false);
                processedLine = cleanupPunctuationSpacing(processedLine, languageId, mode, usePurnaViramForIndic);
            }
            out.append(processedLine);
        }

        String finalText = out.toString();
        if (mode == ScriptMode.PURE_ENGLISH) {
            finalText = capitalizeSentenceStart(finalText);
        }
        return finalText;
    }

    private static String applyMappings(
            String input,
            Map<String, String> customDictionary,
            boolean pureEnglishMode) {
        String text = input;

        // 1. Apply custom user dictionary phrases/words first (highest priority)
        if (customDictionary != null && !customDictionary.isEmpty()) {
            for (Map.Entry<String, String> entry : customDictionary.entrySet()) {
                String k = entry.getKey();
                String v = entry.getValue();
                if (k != null && !k.isEmpty() && v != null && !v.isEmpty()) {
                    if (k.contains(" ")) {
                        text = text.replace(k, v);
                    }
                }
            }
        }

        // 2. Apply built-in multi-word phrases
        for (Map.Entry<String, String> entry : PHRASE_MAP.entrySet()) {
            if (text.contains(entry.getKey())) {
                text = text.replace(entry.getKey(), entry.getValue());
            }
        }

        // 3. Tokenize by whitespace and preserve leading/trailing punctuation
        String[] tokens = text.split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < tokens.length; i++) {
            String token = tokens[i];
            if (i > 0) sb.append(' ');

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
            if (core.isEmpty()) {
                sb.append(token);
                continue;
            }

            String replacement = null;
            if (customDictionary != null && customDictionary.containsKey(core)) {
                replacement = customDictionary.get(core);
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

            // Avoid turning "हिंदी" into Latin inside MIXED mode unless user added it
            if (!pureEnglishMode && "हिंदी".equals(core) && (customDictionary == null || !customDictionary.containsKey(core))) {
                replacement = "हिन्दी";
            }

            sb.append(leading).append(replacement != null ? replacement : core).append(trailing);
        }
        return sb.toString();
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
}
