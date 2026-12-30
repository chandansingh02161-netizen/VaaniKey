package in.vaanikey.ime;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Set;

/**
 * Transparent foreground fallback activity for Android phones/OEM ROMs where
 * background SpeechRecognizer inside an InputMethodService is blocked or errors out.
 *
 * Uses the standard foreground RecognizerIntent dialog and returns the spoken
 * result directly to VaaniInputMethodService for script separation, auto-punctuation,
 * and automatic commit into the active text box.
 */
public class VoiceCaptureActivity extends Activity {

    public static final String EXTRA_LOCALE = "extra_locale";
    public static final String EXTRA_PREFER_OFFLINE = "extra_prefer_offline";
    public static final String EXTRA_AUTO_FORMATTING = "extra_auto_formatting";
    public static final String EXTRA_SILENCE_MS = "extra_silence_ms";
    private static final int REQ_SPEECH = 4201;

    private long launchMs = 0L;
    private boolean gotResult = false;
    private String popupId = "P0";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        VaaniLogger.init(this);
        launchMs = System.currentTimeMillis();
        popupId = "P" + (launchMs % 10000L);

        String locale = getIntent() != null ? getIntent().getStringExtra(EXTRA_LOCALE) : "hi-IN";
        if (locale == null || locale.isEmpty()) {
            locale = "hi-IN";
        }
        boolean preferOffline = getIntent() != null
                && getIntent().getBooleanExtra(EXTRA_PREFER_OFFLINE, false);
        boolean autoFormatting = getIntent() == null
                || getIntent().getBooleanExtra(EXTRA_AUTO_FORMATTING, true);
        long silenceMs = getIntent() != null
                ? getIntent().getLongExtra(EXTRA_SILENCE_MS, 3500L)
                : 3500L;

        Intent speechIntent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        speechIntent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        speechIntent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale);
        speechIntent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, locale);
        speechIntent.putExtra(RecognizerIntent.EXTRA_PROMPT,
                "Speak now (" + locale + ") • VaaniKey");
        speechIntent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5);
        // Pass long values per Android RecognizerIntent spec for longer natural pauses
        speechIntent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 4000L);
        speechIntent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, silenceMs);
        speechIntent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS,
                Math.max(1500L, silenceMs - 1000L));
        if (preferOffline) {
            speechIntent.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && autoFormatting) {
            speechIntent.putExtra(
                    RecognizerIntent.EXTRA_ENABLE_FORMATTING,
                    RecognizerIntent.FORMATTING_OPTIMIZE_QUALITY);
        }

        VaaniLogger.popup("LAUNCH", popupId
                + " locale=" + locale
                + " offline=" + preferOffline
                + " autoFmt=" + autoFormatting
                + " silenceMs=" + silenceMs);

        try {
            startActivityForResult(speechIntent, REQ_SPEECH);
        } catch (ActivityNotFoundException e) {
            VaaniLogger.error("POPUP_ERR", popupId + " ActivityNotFound: " + e.getMessage());
            Toast.makeText(this,
                    "No voice input app found. Please enable Google App or install FUTO Voice Input.",
                    Toast.LENGTH_LONG).show();
            gotResult = true;
            finish();
        } catch (RuntimeException e) {
            VaaniLogger.error("POPUP_ERR", popupId + " RuntimeException: " + e.getClass().getSimpleName() + ":" + e.getMessage());
            Toast.makeText(this,
                    "Could not open voice popup: " + e.getMessage(),
                    Toast.LENGTH_LONG).show();
            gotResult = true;
            finish();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_SPEECH) {
            gotResult = true;
            long durMs = Math.max(0L, System.currentTimeMillis() - launchMs);
            ArrayList<String> results = (data != null)
                    ? data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                    : null;
            float[] scores = (data != null)
                    ? data.getFloatArrayExtra(RecognizerIntent.EXTRA_CONFIDENCE_SCORES)
                    : null;
            String keys = "null";
            if (data != null && data.getExtras() != null) {
                Set<String> ks = data.getExtras().keySet();
                keys = ks != null ? ks.toString() : "[]";
            }
            VaaniLogger.popup("RESULT", popupId
                    + " result=" + describeResultCode(resultCode)
                    + " dur=" + durMs + "ms"
                    + " keys=" + keys
                    + " candidates=" + VaaniLogger.describeCandidates(results, scores, false));

            if (resultCode == RESULT_OK && results != null && !results.isEmpty() && results.get(0) != null) {
                String top = results.get(0);
                VaaniInputMethodService.enqueueExternalVoiceResult(top, top, popupId);
            }
        }
        finish();
        overridePendingTransition(0, 0);
    }

    @Override
    protected void onDestroy() {
        if (!gotResult) {
            long durMs = Math.max(0L, System.currentTimeMillis() - launchMs);
            VaaniLogger.popup("DESTROY_NO_RESULT", popupId + " dur=" + durMs + "ms");
        }
        super.onDestroy();
    }

    static String describeResultCode(int code) {
        if (code == RESULT_OK) return "RESULT_OK(-1)";
        if (code == RESULT_CANCELED) return "RESULT_CANCELED(0)";
        return "CODE(" + code + ")";
    }
}
