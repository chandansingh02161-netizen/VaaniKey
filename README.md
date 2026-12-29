# VaaniKey (वाणी की)

**TalkBack-accessible Multilingual Android Voice Keyboard** — built so every language types cleanly in its own script, including seamless mixed Hindi + English typing (like: `मुझे Android phone में application चाहिए जिसमें voice typing हो और TalkBack support हो।`).

## Key Features

### 1. Separate Languages & Smart Script Separation (हर भाषा अलग लिपि में)
- **11 Separate Keyboard Subtypes & Voice Locales** declared in `method.xml`:
  - English (`en-IN`), हिन्दी (`hi-IN`), मराठी (`mr-IN`), বাংলা (`bn-IN`), தமிழ் (`ta-IN`), తెలుగు (`te-IN`), ગુજરાતી (`gu-IN`), ਪੰਜਾਬੀ (`pa-IN`), ಕನ್ನಡ (`kn-IN`), മലയാളം (`ml-IN`), اردو (`ur-IN`, RTL)
- **3 Script Modes** (one-tap toggle right in the keyboard toolbar):
  - **Mix Mode (Default):** Separately writes Indic words in native script and English/tech/brand words in Latin script (`मुझे Android phone में voice typing चाहिए`).
  - **Pure Native Mode:** Strictly outputs in the selected language's native script.
  - **Pure English Mode:** Strictly outputs in English Latin script with smart sentence capitalization.
- **Built-in Dictionary (700+ everyday, mobile, tech, banking & accessibility mappings)** + **Custom Dictionary Editor** so you can add your own word pairs.

### 2. Best Free Voice Typing Stack (₹0 Cost, No API Quota!)
- Uses Android's native `SpeechRecognizer` (Google Speech Services by default) — **zero API key required, unlimited free use**.
- **Speech Recognition Engine Selector:** pick any installed `RecognitionService` on your phone (System Default / Google Speech Services, Samsung, or open-source **FUTO Voice Input** for offline Whisper).
- **Android 13+ Native Auto-Punctuation (`EXTRA_ENABLE_FORMATTING` + `EXTRA_HIDE_PARTIAL_TRAILING_PUNCTUATION`):** uses `FORMATTING_OPTIMIZE_QUALITY` with dual-hypothesis `[formatted, raw]` handling so spoken commands still execute reliably.
- **Android 14+ Auto Language Detection & Switching (`EXTRA_ENABLE_LANGUAGE_SWITCH`):** automatically detects `hi-IN` ↔ `en-IN` in Mixed mode (with safe auto-fallback if a pack is unavailable).
- **On-Device `AutoPunctuationEngine` (0 ms, 0 MB):** automatically adds `?` (with indirect-statement guards), `!`, greeting/clause commas (`,`), terminal `।`/`.`, currency (`₹500`) & percent (`50%`) polish, English `I` & sentence capitalization, and removes fillers/stutters while keeping intentional Hindi repeats (`धीरे धीरे`, `बार बार`). Never double-punctuates already-formatted recognizer output.
- **Continuous hands-free dictation** with smooth auto-restart after pauses.
- **Live preview strip** & audio level meter.
- **Smart spoken punctuation** in Hindi & English (`कॉमा` / `comma`, `पूर्ण विराम` / `full stop`, `प्रश्नवाचक चिह्न` / `question mark`, `नई लाइन` / `new line`, `नया पैराग्राफ` / `new paragraph`).
- **Voice editing & switching commands** (`पिछला शब्द हटाओ` / `delete last word`, `अंडू` / `undo`, `सब मिटाओ` / `clear all`, `भेजो` / `send`, `इंग्लिश में लिखो` / `switch to english`, `हिंदी में लिखो` / `switch to hindi`, `मिक्स मोड` / `mixed mode`, `माइक बंद करो` / `stop listening`).
- **Undo stack** for voice commits, word deletions, and clear-all actions.
- **Offline speech recognition preference** toggle.
- **Password field privacy protection:** voice typing is automatically disabled inside password fields.

### 3. 100% TalkBack Accessibility (टॉकबैक के साथ पूरी तरह सुलभ)
- Every single key is a real Android `Button` (never a canvas bitmap or legacy `KeyboardView`).
- **Human-readable spoken descriptions for matras & symbols** (`ा` → `"aa ki matra"` / `"आ की मात्रा"`, `्` → `"halant"`, `।` → `"purna viram"`, `₹` → `"Indian Rupee sign"`).
- **Mic-safe TalkBack suppression (ON by default):** pauses proactive TalkBack announcements while the microphone is listening so TalkBack never talks into the mic; uses short vibration & subtle tone cues instead.
- **Optional Single-tap / Lift-to-type mode** for TalkBack users.
- **Adjustable Key Height** (Compact 46dp / Normal 52dp / Large 60dp / XL 68dp).
- **High-Contrast Themes:** Light, True Dark (OLED), and **High-Contrast Yellow on Black**.
- Strong visible focus rings for TalkBack & Switch Access.

## Installing on Your Android Phone

1. Download **`VaaniKey-debug.apk`** to your Android phone.
2. Tap the APK to install (if prompted, allow *"Install unknown apps"* for your browser/file manager).
3. Open **VaaniKey** and complete the 3 guided steps:
   - Grant **Microphone permission**
   - Enable **VaaniKey Voice Keyboard** in Android Keyboard Settings
   - Choose **VaaniKey Voice Keyboard** as your active keyboard
4. Test typing & voice typing immediately in the built-in **Live Test Pad**!

## Rebuilding Locally

```bash
# Run core engine unit tests
javac --release 17 -encoding UTF-8 -d build-tests \
  app/src/main/java/in/vaanikey/ime/LanguageProfile.java \
  app/src/main/java/in/vaanikey/ime/ScriptSeparatorEngine.java \
  app/src/main/java/in/vaanikey/ime/VoiceCommandProcessor.java \
  app/src/test/java/in/vaanikey/ime/CoreEngineTests.java
java -cp build-tests in.vaanikey.ime.CoreEngineTests

# Build signed debug APK (zero external Maven dependencies required)
./build-apk.sh
```
You can also open this folder directly in **Android Studio** (Gradle configuration is included).
