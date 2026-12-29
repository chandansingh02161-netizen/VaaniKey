package in.vaanikey.ime;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.widget.Toast;

import java.util.ArrayList;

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
    private static final int REQ_SPEECH = 4201;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        String locale = getIntent() != null ? getIntent().getStringExtra(EXTRA_LOCALE) : "hi-IN";
        if (locale == null || locale.isEmpty()) {
            locale = "hi-IN";
        }
        boolean preferOffline = getIntent() != null
                && getIntent().getBooleanExtra(EXTRA_PREFER_OFFLINE, false);

        Intent speechIntent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        speechIntent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        speechIntent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale);
        speechIntent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, locale);
        speechIntent.putExtra(RecognizerIntent.EXTRA_PROMPT,
                "Speak now (" + locale + ") • VaaniKey");
        speechIntent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 2);
        // Allow longer natural pauses during long-form dictation
        speechIntent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 4000);
        speechIntent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 3500);
        speechIntent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 2500);
        if (preferOffline) {
            speechIntent.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true);
        }

        try {
            startActivityForResult(speechIntent, REQ_SPEECH);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this,
                    "No voice input app found. Please enable Google App or install FUTO Voice Input.",
                    Toast.LENGTH_LONG).show();
            finish();
        } catch (RuntimeException e) {
            Toast.makeText(this,
                    "Could not open voice popup: " + e.getMessage(),
                    Toast.LENGTH_LONG).show();
            finish();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_SPEECH && resultCode == RESULT_OK && data != null) {
            ArrayList<String> results =
                    data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (results != null && !results.isEmpty() && results.get(0) != null) {
                String formatted = results.get(0);
                String raw = (results.size() > 1 && results.get(1) != null)
                        ? results.get(1)
                        : formatted;
                VaaniInputMethodService.enqueueExternalVoiceResult(formatted, raw);
            }
        }
        finish();
        overridePendingTransition(0, 0);
    }
}
