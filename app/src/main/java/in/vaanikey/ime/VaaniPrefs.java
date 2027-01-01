package in.vaanikey.ime;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Persistent preferences wrapper for VaaniKey keyboard, voice,
 * accessibility options, and custom mixed-script dictionary.
 */
public final class VaaniPrefs {

    private static final String PREFS_NAME = "vaanikey_prefs";

    private static final String KEY_ACTIVE_LANG = "active_lang";
    private static final String KEY_ENABLED_LANGS = "enabled_langs";
    private static final String KEY_SCRIPT_MODE = "script_mode";
    private static final String KEY_CONTINUOUS_VOICE = "continuous_voice";
    private static final String KEY_SMART_PUNCT = "smart_punct";
    private static final String KEY_VOICE_COMMANDS = "voice_commands";
    private static final String KEY_PREFER_OFFLINE = "prefer_offline";
    private static final String KEY_PURNA_VIRAM = "use_purna_viram";
    private static final String KEY_SILENCE_TB_MIC = "silence_tb_mic";
    private static final String KEY_LIFT_TO_TYPE = "lift_to_type";
    private static final String KEY_HINDI_ANNOUNCEMENTS = "hindi_announcements";
    private static final String KEY_HAPTIC = "haptic_enabled";
    private static final String KEY_SOUND_CUES = "sound_cues";
    private static final String KEY_KEY_HEIGHT_DP = "key_height_dp";
    private static final String KEY_FONT_SIZE_SP = "font_size_sp";
    private static final String KEY_THEME = "theme";
    private static final String KEY_CUSTOM_DICT = "custom_dict_json";
    private static final String KEY_SHOW_NUM_ROW = "show_num_row";
    private static final String KEY_AUTO_PUNCT = "auto_punct";
    private static final String KEY_CLEAN_FILLERS = "clean_fillers";
    private static final String KEY_AUTO_LANG_SWITCH = "auto_lang_switch";
    private static final String KEY_SPEECH_ENGINE = "speech_engine";
    private static final String KEY_AUTO_CHECK_UPDATES = "auto_check_updates";
    private static final String KEY_LAST_UPDATE_CHECK = "last_update_check_ms";
    private static final String KEY_LIVE_COMPOSING = "live_composing_in_app";
    private static final String KEY_PAUSE_TOLERANCE_MS = "pause_tolerance_ms";
    private static final String KEY_DIAGNOSTIC_LOGGING = "diagnostic_logging_enabled";
    private static final String KEY_LOG_INCLUDE_TEXT = "diagnostic_log_include_text";
    private static final String KEY_SHOW_KEY_BORDERS = "show_key_borders";
    private static final String KEY_SOUND_ON_KEYPRESS = "sound_on_keypress";
    private static final String KEY_HAPTIC_STRENGTH_MS = "haptic_strength_ms";
    private static final String KEY_DOUBLE_SPACE_PERIOD = "double_space_period";
    private static final String KEY_AUTO_CAPITALIZE = "auto_capitalize";
    private static final String KEY_USE_VOICE_TYPING = "use_voice_typing";
    private static final String KEY_MULTILINGUAL_TYPING = "multilingual_typing";
    private static final String KEY_SHOW_LANG_SWITCH_KEY = "show_lang_switch_key";
    private static final String KEY_SHOW_EMOJI_KEY = "show_emoji_key";
    private static final String KEY_POPUP_ON_KEYPRESS = "popup_on_keypress";
    private static final String KEY_ONE_HANDED_MODE = "one_handed_mode";
    private static final String KEY_CLIPBOARD_ENABLED = "clipboard_enabled";
    private static final String KEY_CLIPBOARD_HISTORY = "clipboard_history_v1";
    private static final String KEY_RECENT_EMOJIS = "recent_emojis_v1";
    private static final String KEY_LANG_LAYOUT_PREFIX = "lang_layout_";

    private final SharedPreferences prefs;

    public VaaniPrefs(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public String getActiveLanguage() {
        return prefs.getString(KEY_ACTIVE_LANG, "en");
    }

    public void setActiveLanguage(String langId) {
        prefs.edit().putString(KEY_ACTIVE_LANG, langId).apply();
    }

    public List<String> getEnabledLanguages() {
        String raw = prefs.getString(KEY_ENABLED_LANGS, "en,hi");
        List<String> result = new ArrayList<>();
        if (raw != null && !raw.trim().isEmpty()) {
            for (String part : raw.split(",")) {
                String clean = part.trim();
                if (!clean.isEmpty() && !result.contains(clean)) {
                    result.add(clean);
                }
            }
        }
        if (result.isEmpty()) {
            result.addAll(Arrays.asList("hi", "en"));
        }
        return result;
    }

    public void setEnabledLanguages(List<String> ids) {
        if (ids == null || ids.isEmpty()) {
            prefs.edit().putString(KEY_ENABLED_LANGS, "hi,en").apply();
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < ids.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(ids.get(i));
        }
        prefs.edit().putString(KEY_ENABLED_LANGS, sb.toString()).apply();
        if (!ids.contains(getActiveLanguage())) {
            setActiveLanguage(ids.get(0));
        }
    }

    public ScriptSeparatorEngine.ScriptMode getScriptMode() {
        return ScriptSeparatorEngine.ScriptMode.fromString(
                prefs.getString(KEY_SCRIPT_MODE, ScriptSeparatorEngine.ScriptMode.MIXED.name()));
    }

    public void setScriptMode(ScriptSeparatorEngine.ScriptMode mode) {
        prefs.edit().putString(KEY_SCRIPT_MODE, mode.name()).apply();
    }

    public ScriptSeparatorEngine.ScriptMode cycleScriptMode() {
        ScriptSeparatorEngine.ScriptMode current = getScriptMode();
        ScriptSeparatorEngine.ScriptMode next;
        switch (current) {
            case MIXED:
                next = ScriptSeparatorEngine.ScriptMode.PURE_NATIVE;
                break;
            case PURE_NATIVE:
                next = ScriptSeparatorEngine.ScriptMode.PURE_ENGLISH;
                break;
            default:
                next = ScriptSeparatorEngine.ScriptMode.MIXED;
                break;
        }
        setScriptMode(next);
        return next;
    }

    public boolean isContinuousVoice() {
        return prefs.getBoolean(KEY_CONTINUOUS_VOICE, true);
    }

    public void setContinuousVoice(boolean value) {
        prefs.edit().putBoolean(KEY_CONTINUOUS_VOICE, value).apply();
    }

    public boolean isSmartPunctuation() {
        return prefs.getBoolean(KEY_SMART_PUNCT, true);
    }

    public void setSmartPunctuation(boolean value) {
        prefs.edit().putBoolean(KEY_SMART_PUNCT, value).apply();
    }

    public boolean isVoiceCommandsEnabled() {
        return prefs.getBoolean(KEY_VOICE_COMMANDS, true);
    }

    public void setVoiceCommandsEnabled(boolean value) {
        prefs.edit().putBoolean(KEY_VOICE_COMMANDS, value).apply();
    }

    public boolean isPreferOffline() {
        return prefs.getBoolean(KEY_PREFER_OFFLINE, false);
    }

    public void setPreferOffline(boolean value) {
        prefs.edit().putBoolean(KEY_PREFER_OFFLINE, value).apply();
    }

    public boolean isUsePurnaViram() {
        return prefs.getBoolean(KEY_PURNA_VIRAM, true);
    }

    public void setUsePurnaViram(boolean value) {
        prefs.edit().putBoolean(KEY_PURNA_VIRAM, value).apply();
    }

    public boolean isSilenceTalkBackDuringMic() {
        return prefs.getBoolean(KEY_SILENCE_TB_MIC, true);
    }

    public void setSilenceTalkBackDuringMic(boolean value) {
        prefs.edit().putBoolean(KEY_SILENCE_TB_MIC, value).apply();
    }

    public boolean isLiftToType() {
        return prefs.getBoolean(KEY_LIFT_TO_TYPE, false);
    }

    public void setLiftToType(boolean value) {
        prefs.edit().putBoolean(KEY_LIFT_TO_TYPE, value).apply();
    }

    public boolean isHindiAnnouncements() {
        return prefs.getBoolean(KEY_HINDI_ANNOUNCEMENTS, true);
    }

    public void setHindiAnnouncements(boolean value) {
        prefs.edit().putBoolean(KEY_HINDI_ANNOUNCEMENTS, value).apply();
    }

    public boolean isHapticEnabled() {
        return prefs.getBoolean(KEY_HAPTIC, true);
    }

    public void setHapticEnabled(boolean value) {
        prefs.edit().putBoolean(KEY_HAPTIC, value).apply();
    }

    public boolean isSoundCuesEnabled() {
        return prefs.getBoolean(KEY_SOUND_CUES, true);
    }

    public void setSoundCuesEnabled(boolean value) {
        prefs.edit().putBoolean(KEY_SOUND_CUES, value).apply();
    }

    public int getKeyHeightDp() {
        return prefs.getInt(KEY_KEY_HEIGHT_DP, 52);
    }

    public void setKeyHeightDp(int dp) {
        prefs.edit().putInt(KEY_KEY_HEIGHT_DP, Math.max(44, Math.min(72, dp))).apply();
    }

    public int getFontSizeSp() {
        return prefs.getInt(KEY_FONT_SIZE_SP, 19);
    }

    public void setFontSizeSp(int sp) {
        prefs.edit().putInt(KEY_FONT_SIZE_SP, Math.max(15, Math.min(26, sp))).apply();
    }

    public boolean isShowNumberRow() {
        return prefs.getBoolean(KEY_SHOW_NUM_ROW, true);
    }

    public void setShowNumberRow(boolean value) {
        prefs.edit().putBoolean(KEY_SHOW_NUM_ROW, value).apply();
    }

    public String getThemeName() {
        return prefs.getString(KEY_THEME, "SYSTEM_DYNAMIC");
    }

    public void setThemeName(String theme) {
        prefs.edit().putString(KEY_THEME, theme).apply();
    }

    public boolean isAutoPunctuation() {
        return prefs.getBoolean(KEY_AUTO_PUNCT, true);
    }

    public void setAutoPunctuation(boolean value) {
        prefs.edit().putBoolean(KEY_AUTO_PUNCT, value).apply();
    }

    public boolean isCleanFillers() {
        return prefs.getBoolean(KEY_CLEAN_FILLERS, true);
    }

    public void setCleanFillers(boolean value) {
        prefs.edit().putBoolean(KEY_CLEAN_FILLERS, value).apply();
    }

    public boolean isAutoLangSwitch() {
        return prefs.getBoolean(KEY_AUTO_LANG_SWITCH, true);
    }

    public void setAutoLangSwitch(boolean value) {
        prefs.edit().putBoolean(KEY_AUTO_LANG_SWITCH, value).apply();
    }

    public String getVoiceLanguageMode() {
        String v = prefs.getString("voice_language_mode", VoiceLocaleResolver.MODE_AUTO);
        return (v != null && !v.trim().isEmpty()) ? v.trim() : VoiceLocaleResolver.MODE_AUTO;
    }

    public void setVoiceLanguageMode(String mode) {
        String safe = (mode != null && !mode.trim().isEmpty()) ? mode.trim() : VoiceLocaleResolver.MODE_AUTO;
        prefs.edit().putString("voice_language_mode", safe).apply();
    }

    public static final String DICTATION_STANDARD = "standard";
    public static final String DICTATION_RAMBLER = "rambler";

    public String getDictationType() {
        String v = prefs.getString("dictation_type", "");
        if (DICTATION_RAMBLER.equals(v) || DICTATION_STANDARD.equals(v)) {
            return v;
        }
        return isAiVoiceEnabled() ? DICTATION_RAMBLER : DICTATION_STANDARD;
    }

    public void setDictationType(String type) {
        String safe = DICTATION_RAMBLER.equals(type) ? DICTATION_RAMBLER : DICTATION_STANDARD;
        prefs.edit()
                .putString("dictation_type", safe)
                .putBoolean("ai_voice_enabled", DICTATION_RAMBLER.equals(safe))
                .apply();
    }

    public boolean isRamblerMode() {
        return DICTATION_RAMBLER.equals(getDictationType());
    }

    public boolean isAiVoiceEnabled() {
        return prefs.getBoolean("ai_voice_enabled", false);
    }

    public void setAiVoiceEnabled(boolean value) {
        setDictationType(value ? DICTATION_RAMBLER : DICTATION_STANDARD);
    }

    public String getGeminiApiKey() {
        String v = prefs.getString("gemini_api_key", "");
        return v != null ? v.trim() : "";
    }

    public void setGeminiApiKey(String key) {
        prefs.edit().putString("gemini_api_key", key != null ? key.trim() : "").apply();
    }

    public boolean isUseOfflineModel() {
        return prefs.getBoolean("use_offline_model", true);
    }

    public void setUseOfflineModel(boolean value) {
        prefs.edit().putBoolean("use_offline_model", value).apply();
    }

    public String getOfflineModelId() {
        String v = prefs.getString("offline_model_id", "whisper-base");
        return (v != null && !v.trim().isEmpty()) ? v.trim() : "whisper-base";
    }

    public void setOfflineModelId(String modelId) {
        String safe = (modelId != null && !modelId.trim().isEmpty()) ? modelId.trim() : "whisper-base";
        prefs.edit().putString("offline_model_id", safe).apply();
    }

    public String getSpeechEngineComponent() {
        return prefs.getString(KEY_SPEECH_ENGINE, "");
    }

    public void setSpeechEngineComponent(String componentFlat) {
        prefs.edit().putString(KEY_SPEECH_ENGINE, componentFlat != null ? componentFlat : "").apply();
    }

    public boolean isAutoCheckUpdates() {
        return prefs.getBoolean(KEY_AUTO_CHECK_UPDATES, true);
    }

    public void setAutoCheckUpdates(boolean value) {
        prefs.edit().putBoolean(KEY_AUTO_CHECK_UPDATES, value).apply();
    }

    public long getLastUpdateCheckMs() {
        return prefs.getLong(KEY_LAST_UPDATE_CHECK, 0L);
    }

    public void setLastUpdateCheckMs(long ms) {
        prefs.edit().putLong(KEY_LAST_UPDATE_CHECK, ms).apply();
    }

    public boolean isLiveComposingInApp() {
        return prefs.getBoolean(KEY_LIVE_COMPOSING, true);
    }

    public void setLiveComposingInApp(boolean value) {
        prefs.edit().putBoolean(KEY_LIVE_COMPOSING, value).apply();
    }

    public int getPauseToleranceMs() {
        return prefs.getInt(KEY_PAUSE_TOLERANCE_MS, 3500);
    }

    public void setPauseToleranceMs(int ms) {
        int clamped = Math.max(1800, Math.min(8000, ms));
        prefs.edit().putInt(KEY_PAUSE_TOLERANCE_MS, clamped).apply();
    }

    public boolean isWaitForCompleteSentence() {
        return prefs.getBoolean("wait_for_complete_sentence", true);
    }

    public void setWaitForCompleteSentence(boolean value) {
        prefs.edit().putBoolean("wait_for_complete_sentence", value).apply();
    }

    public boolean isDiagnosticLoggingEnabled() {
        return prefs.getBoolean(KEY_DIAGNOSTIC_LOGGING, true);
    }

    public void setDiagnosticLoggingEnabled(boolean value) {
        prefs.edit().putBoolean(KEY_DIAGNOSTIC_LOGGING, value).apply();
    }

    public boolean isLogIncludeText() {
        return prefs.getBoolean(KEY_LOG_INCLUDE_TEXT, true);
    }

    public void setLogIncludeText(boolean value) {
        prefs.edit().putBoolean(KEY_LOG_INCLUDE_TEXT, value).apply();
    }

    public boolean isShowKeyBorders() {
        return prefs.getBoolean(KEY_SHOW_KEY_BORDERS, true);
    }

    public void setShowKeyBorders(boolean value) {
        prefs.edit().putBoolean(KEY_SHOW_KEY_BORDERS, value).apply();
    }

    public boolean isSoundOnKeypress() {
        return prefs.getBoolean(KEY_SOUND_ON_KEYPRESS, false);
    }

    public void setSoundOnKeypress(boolean value) {
        prefs.edit().putBoolean(KEY_SOUND_ON_KEYPRESS, value).apply();
    }

    public int getHapticStrengthMs() {
        return prefs.getInt(KEY_HAPTIC_STRENGTH_MS, 18);
    }

    public void setHapticStrengthMs(int ms) {
        int clamped = Math.max(6, Math.min(45, ms));
        prefs.edit().putInt(KEY_HAPTIC_STRENGTH_MS, clamped).apply();
    }

    public boolean isDoubleSpacePeriod() {
        return prefs.getBoolean(KEY_DOUBLE_SPACE_PERIOD, true);
    }

    public void setDoubleSpacePeriod(boolean value) {
        prefs.edit().putBoolean(KEY_DOUBLE_SPACE_PERIOD, value).apply();
    }

    public boolean isAutoCapitalize() {
        return prefs.getBoolean(KEY_AUTO_CAPITALIZE, true);
    }

    public void setAutoCapitalize(boolean value) {
        prefs.edit().putBoolean(KEY_AUTO_CAPITALIZE, value).apply();
    }

    public boolean isUseVoiceTyping() {
        return prefs.getBoolean(KEY_USE_VOICE_TYPING, true);
    }

    public void setUseVoiceTyping(boolean value) {
        prefs.edit().putBoolean(KEY_USE_VOICE_TYPING, value).apply();
    }

    public boolean isMultilingualTyping() {
        return prefs.getBoolean(KEY_MULTILINGUAL_TYPING, true);
    }

    public void setMultilingualTyping(boolean value) {
        prefs.edit().putBoolean(KEY_MULTILINGUAL_TYPING, value).apply();
    }

    public boolean isShowLanguageSwitchKey() {
        return prefs.getBoolean(KEY_SHOW_LANG_SWITCH_KEY, true);
    }

    public void setShowLanguageSwitchKey(boolean value) {
        prefs.edit().putBoolean(KEY_SHOW_LANG_SWITCH_KEY, value).apply();
    }

    public boolean isShowEmojiKey() {
        return prefs.getBoolean(KEY_SHOW_EMOJI_KEY, true);
    }

    public void setShowEmojiKey(boolean value) {
        prefs.edit().putBoolean(KEY_SHOW_EMOJI_KEY, value).apply();
    }

    public boolean isPopupOnKeypress() {
        return prefs.getBoolean(KEY_POPUP_ON_KEYPRESS, true);
    }

    public void setPopupOnKeypress(boolean value) {
        prefs.edit().putBoolean(KEY_POPUP_ON_KEYPRESS, value).apply();
    }

    public String getOneHandedMode() {
        String v = prefs.getString(KEY_ONE_HANDED_MODE, "OFF");
        if ("LEFT".equals(v) || "RIGHT".equals(v)) return v;
        return "OFF";
    }

    public void setOneHandedMode(String mode) {
        String safe = ("LEFT".equals(mode) || "RIGHT".equals(mode)) ? mode : "OFF";
        prefs.edit().putString(KEY_ONE_HANDED_MODE, safe).apply();
    }

    public boolean isClipboardEnabled() {
        return prefs.getBoolean(KEY_CLIPBOARD_ENABLED, true);
    }

    public void setClipboardEnabled(boolean value) {
        prefs.edit().putBoolean(KEY_CLIPBOARD_ENABLED, value).apply();
    }

    public List<ClipboardHistoryHelper.ClipEntry> getClipboardHistory() {
        return ClipboardHistoryHelper.deserialize(prefs.getString(KEY_CLIPBOARD_HISTORY, ""));
    }

    public void setClipboardHistory(List<ClipboardHistoryHelper.ClipEntry> entries) {
        prefs.edit().putString(KEY_CLIPBOARD_HISTORY, ClipboardHistoryHelper.serialize(entries)).apply();
    }

    public void addClipboardClip(String text, boolean isSensitive) {
        if (!isClipboardEnabled()) return;
        List<ClipboardHistoryHelper.ClipEntry> updated = ClipboardHistoryHelper.addClip(
                getClipboardHistory(), text, isSensitive, System.currentTimeMillis());
        setClipboardHistory(updated);
    }

    public List<String> getRecentEmojis() {
        return EmojiCatalog.deserializeRecents(prefs.getString(KEY_RECENT_EMOJIS, ""));
    }

    public void recordRecentEmoji(String emoji) {
        List<String> updated = EmojiCatalog.recordRecent(getRecentEmojis(), emoji);
        prefs.edit().putString(KEY_RECENT_EMOJIS, EmojiCatalog.serializeRecents(updated)).apply();
    }

    public void clearRecentEmojis() {
        prefs.edit().remove(KEY_RECENT_EMOJIS).apply();
    }

    public String getLanguageLayout(String langId) {
        if (langId == null) return "";
        return prefs.getString(KEY_LANG_LAYOUT_PREFIX + langId, "");
    }

    public void setLanguageLayout(String langId, String layoutId) {
        if (langId == null) return;
        prefs.edit().putString(KEY_LANG_LAYOUT_PREFIX + langId,
                (layoutId != null && !layoutId.isEmpty()) ? layoutId : "").apply();
    }

    public Map<String, String> getCustomDictionary() {
        Map<String, String> map = new LinkedHashMap<>();
        String raw = prefs.getString(KEY_CUSTOM_DICT, "{}");
        try {
            JSONObject obj = new JSONObject(raw);
            Iterator<String> keys = obj.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                map.put(k, obj.optString(k, ""));
            }
        } catch (JSONException ignored) {
        }
        return map;
    }

    public void putCustomWord(String source, String target) {
        if (source == null || source.trim().isEmpty() || target == null || target.trim().isEmpty()) {
            return;
        }
        Map<String, String> map = getCustomDictionary();
        map.put(source.trim(), target.trim());
        saveCustomDictionary(map);
    }

    public void removeCustomWord(String source) {
        Map<String, String> map = getCustomDictionary();
        map.remove(source);
        saveCustomDictionary(map);
    }

    private void saveCustomDictionary(Map<String, String> map) {
        JSONObject obj = new JSONObject();
        try {
            for (Map.Entry<String, String> entry : map.entrySet()) {
                obj.put(entry.getKey(), entry.getValue());
            }
        } catch (JSONException ignored) {
        }
        prefs.edit().putString(KEY_CUSTOM_DICT, obj.toString()).apply();
    }
}
