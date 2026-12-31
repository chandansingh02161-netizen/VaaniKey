package in.vaanikey.ime;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Pure-Java resolver that decouples VOICE recognition language from the MANUAL typing keyboard.
 *
 * Key rule (fixes English keyboard + Hindi/Hinglish voice typing bug):
 * - Manual keyboard can stay on English ("en") for typing Latin letters.
 * - In MIXED mode with voiceLanguageMode="AUTO" and multilingualTyping=true,
 *   voice typing automatically selects the user's enabled Indic/non-Latin language
 *   (e.g. "hi-IN" when Hindi is enabled) as the primary recognizer locale because
 *   Google's hi-IN model accurately transcribes BOTH Hindi and English words,
 *   whereas en-IN mangles Hindi speech into broken English text.
 * - On Android 14+ (API 34+), also builds an ordered, deduplicated list of allowed
 *   locales (up to 4) for EXTRA_LANGUAGE_DETECTION_ALLOWED_LANGUAGES so additional
 *   enabled languages can be auto-detected on the fly.
 */
public final class VoiceLocaleResolver {

    public static final String MODE_AUTO = "AUTO";
    public static final int MAX_ALLOWED_LOCALES = 4;

    public static final class ResolvedVoiceConfig {
        public final String primaryLocale;
        public final String scriptLanguageId;
        public final boolean allowAutoSwitch;
        public final List<String> allowedLocales;

        public ResolvedVoiceConfig(
                String primaryLocale,
                String scriptLanguageId,
                boolean allowAutoSwitch,
                List<String> allowedLocales) {
            this.primaryLocale = primaryLocale;
            this.scriptLanguageId = scriptLanguageId;
            this.allowAutoSwitch = allowAutoSwitch;
            this.allowedLocales = allowedLocales;
        }
    }

    private VoiceLocaleResolver() {
    }

    public static ResolvedVoiceConfig resolve(
            String activeKeyboardLangId,
            List<String> enabledLangIds,
            ScriptSeparatorEngine.ScriptMode scriptMode,
            boolean multilingualTyping,
            boolean autoLangSwitchPref,
            String voiceLanguageMode) {

        LanguageProfile active = LanguageProfile.getById(activeKeyboardLangId);
        List<String> enabled = (enabledLangIds != null && !enabledLangIds.isEmpty())
                ? enabledLangIds
                : java.util.Arrays.asList("en", "hi");

        // 1. Explicit English-only mode always uses English voice recognition
        if (scriptMode == ScriptSeparatorEngine.ScriptMode.PURE_ENGLISH) {
            String enLocale = (active.voiceLocale != null && active.voiceLocale.toLowerCase(Locale.ROOT).startsWith("en-"))
                    ? active.voiceLocale
                    : "en-IN";
            return new ResolvedVoiceConfig(enLocale, "en", false, singleList(enLocale));
        }

        // 2. Explicit Pure-Native mode respects the active keyboard's native language
        if (scriptMode == ScriptSeparatorEngine.ScriptMode.PURE_NATIVE) {
            String loc = active.voiceLocale != null ? active.voiceLocale : "hi-IN";
            return new ResolvedVoiceConfig(loc, active.id, false, singleList(loc));
        }

        // 3. Explicit user voice language override (not AUTO)
        if (voiceLanguageMode != null && !voiceLanguageMode.trim().isEmpty()
                && !MODE_AUTO.equalsIgnoreCase(voiceLanguageMode.trim())) {
            LanguageProfile locked = LanguageProfile.getById(voiceLanguageMode.trim());
            boolean enableSwitch = autoLangSwitchPref && multilingualTyping;
            List<String> allowed = buildAllowedLocales(locked.voiceLocale, enabled, active);
            return new ResolvedVoiceConfig(locked.voiceLocale, locked.id, enableSwitch, allowed);
        }

        // 4. MIXED + AUTO: Never trap bilingual/Indian-script voice users in en-IN!
        String scriptLangId = active.id;
        String primaryLocale = active.voiceLocale != null ? active.voiceLocale : "hi-IN";

        boolean activeIsEnglish = primaryLocale.toLowerCase(Locale.ROOT).startsWith("en-");
        if (multilingualTyping && activeIsEnglish) {
            // Prefer Hindi if enabled, otherwise the first enabled Indic/RTL language
            LanguageProfile preferredVoice = findPreferredMultilingualVoiceProfile(enabled);
            if (preferredVoice != null) {
                scriptLangId = preferredVoice.id;
                primaryLocale = preferredVoice.voiceLocale;
            }
        }

        List<String> allowed = buildAllowedLocales(primaryLocale, enabled, active);
        boolean enableSwitch = autoLangSwitchPref && multilingualTyping && allowed.size() >= 2;
        return new ResolvedVoiceConfig(primaryLocale, scriptLangId, enableSwitch, allowed);
    }

    private static LanguageProfile findPreferredMultilingualVoiceProfile(List<String> enabled) {
        LanguageProfile firstIndic = null;
        LanguageProfile firstNonEnglish = null;
        for (String id : enabled) {
            LanguageProfile lp = LanguageProfile.getById(id);
            if (lp == null || lp.voiceLocale == null) continue;
            String loc = lp.voiceLocale.toLowerCase(Locale.ROOT);
            if ("hi".equals(lp.id)) {
                return lp;
            }
            if (firstIndic == null && (lp.isIndic || lp.isRtl)) {
                firstIndic = lp;
            }
            if (firstNonEnglish == null && !loc.startsWith("en-")) {
                firstNonEnglish = lp;
            }
        }
        return firstIndic != null ? firstIndic : firstNonEnglish;
    }

    private static List<String> buildAllowedLocales(
            String primaryLocale,
            List<String> enabled,
            LanguageProfile active) {
        List<String> allowed = new ArrayList<>();
        addUniqueLocale(allowed, primaryLocale);

        // Always keep an English locale eligible when Indian/multilingual speech is used
        boolean primaryIsEn = primaryLocale != null && primaryLocale.toLowerCase(Locale.ROOT).startsWith("en-");
        boolean primaryIsIndian = primaryLocale != null && (
                primaryLocale.toUpperCase(Locale.ROOT).endsWith("-IN")
                        || primaryLocale.startsWith("ne-")
                        || primaryLocale.startsWith("sa-"));
        if (!primaryIsEn) {
            addUniqueLocale(allowed, primaryIsIndian ? "en-IN" : "en-US");
        } else if (active != null && active.voiceLocale != null) {
            addUniqueLocale(allowed, active.voiceLocale);
        }

        // Include remaining enabled keyboard languages (up to MAX_ALLOWED_LOCALES)
        for (String id : enabled) {
            if (allowed.size() >= MAX_ALLOWED_LOCALES) break;
            LanguageProfile lp = LanguageProfile.getById(id);
            if (lp != null && lp.voiceLocale != null) {
                addUniqueLocale(allowed, lp.voiceLocale);
            }
        }
        // Always allow Hindi as secondary on Indian setups if user has space and English-only list
        if (allowed.size() < MAX_ALLOWED_LOCALES && primaryIsEn && primaryIsIndian) {
            addUniqueLocale(allowed, "hi-IN");
        }
        return allowed;
    }

    private static void addUniqueLocale(List<String> list, String locale) {
        if (locale == null || locale.trim().isEmpty()) return;
        String clean = locale.trim();
        for (String existing : list) {
            if (existing.equalsIgnoreCase(clean)) return;
        }
        list.add(clean);
    }

    private static List<String> singleList(String locale) {
        List<String> out = new ArrayList<>(1);
        if (locale != null && !locale.isEmpty()) out.add(locale);
        return out;
    }
}
