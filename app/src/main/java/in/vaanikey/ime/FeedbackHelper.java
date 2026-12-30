package in.vaanikey.ime;

import android.content.Context;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.view.View;
import android.view.accessibility.AccessibilityManager;
import android.view.accessibility.AccessibilityNodeInfo;

/**
 * Central accessibility, TalkBack announcement, haptic, and audio cue helper.
 * Prevents TalkBack announcements from talking into the active microphone.
 */
public final class FeedbackHelper {

    private final Context context;
    private final AccessibilityManager accessibilityManager;
    private final AudioManager audioManager;
    private final Vibrator vibrator;
    private ToneGenerator toneGenerator;

    public FeedbackHelper(Context context) {
        this.context = context.getApplicationContext();
        this.accessibilityManager = (AccessibilityManager)
                this.context.getSystemService(Context.ACCESSIBILITY_SERVICE);
        this.audioManager = (AudioManager)
                this.context.getSystemService(Context.AUDIO_SERVICE);
        this.vibrator = resolveVibrator(this.context);
        try {
            this.toneGenerator = new ToneGenerator(AudioManager.STREAM_NOTIFICATION, 45);
        } catch (RuntimeException ignored) {
            this.toneGenerator = null;
        }
    }

    @SuppressWarnings("deprecation")
    private static Vibrator resolveVibrator(Context ctx) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            VibratorManager vm = (VibratorManager) ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
            return vm != null ? vm.getDefaultVibrator() : null;
        }
        return (Vibrator) ctx.getSystemService(Context.VIBRATOR_SERVICE);
    }

    public boolean isTalkBackActive() {
        return accessibilityManager != null
                && accessibilityManager.isEnabled()
                && accessibilityManager.isTouchExplorationEnabled();
    }

    public void vibrateKey(boolean enabled) {
        vibrateKey(enabled, 18);
    }

    public void vibrateKey(boolean enabled, int durationMs) {
        if (!enabled || vibrator == null || !vibrator.hasVibrator()) return;
        int ms = Math.max(5, Math.min(60, durationMs));
        int amp = ms <= 10 ? 55 : (ms <= 22 ? 85 : 140);
        vibrateMs(ms, amp);
    }

    public void playKeyClick(boolean enabled) {
        if (!enabled || audioManager == null) return;
        try {
            audioManager.playSoundEffect(AudioManager.FX_KEYPRESS_STANDARD, -1f);
        } catch (RuntimeException ignored) {
        }
    }

    public void vibrateMicStart(boolean enabled) {
        if (!enabled || vibrator == null || !vibrator.hasVibrator()) return;
        vibrateMs(45, 160);
    }

    public void vibrateMicStop(boolean enabled) {
        if (!enabled || vibrator == null || !vibrator.hasVibrator()) return;
        vibrateMs(30, 120);
    }

    public void vibrateError(boolean enabled) {
        if (!enabled || vibrator == null || !vibrator.hasVibrator()) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createWaveform(new long[]{0, 40, 60, 40}, -1));
        } else {
            vibrateLegacy(80);
        }
    }

    private void vibrateMs(long ms, int amplitude) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(ms, amplitude));
            } else {
                vibrateLegacy(ms);
            }
        } catch (RuntimeException ignored) {
        }
    }

    @SuppressWarnings("deprecation")
    private void vibrateLegacy(long ms) {
        vibrator.vibrate(ms);
    }

    public void playMicStartCue(boolean enabled) {
        if (!enabled || toneGenerator == null) return;
        try {
            toneGenerator.startTone(ToneGenerator.TONE_PROP_ACK, 90);
        } catch (RuntimeException ignored) {
        }
    }

    public void playMicStopCue(boolean enabled) {
        if (!enabled || toneGenerator == null) return;
        try {
            toneGenerator.startTone(ToneGenerator.TONE_PROP_BEEP, 80);
        } catch (RuntimeException ignored) {
        }
    }

    public void playChunkCommitCue(boolean enabled) {
        if (!enabled || toneGenerator == null) return;
        try {
            toneGenerator.startTone(ToneGenerator.TONE_PROP_BEEP2, 55);
        } catch (RuntimeException ignored) {
        }
    }

    public void playErrorCue(boolean enabled) {
        if (!enabled || toneGenerator == null) return;
        try {
            toneGenerator.startTone(ToneGenerator.TONE_PROP_NACK, 120);
        } catch (RuntimeException ignored) {
        }
    }

    /**
     * Announces a message to TalkBack unless mic listening is active and suppression is enabled.
     */
    @SuppressWarnings("deprecation")
    public void announce(View view, CharSequence message, boolean isMicListening, boolean silenceDuringMic) {
        if (view == null || message == null || message.length() == 0) return;
        if (isMicListening && silenceDuringMic) return;
        if (accessibilityManager != null && accessibilityManager.isEnabled()) {
            view.announceForAccessibility(message);
        }
    }

    /**
     * Attaches explicit TalkBack click and long-click action descriptions so users know
     * what double-tap and double-tap-and-hold will perform.
     */
    public static void applyActionLabels(View view, final String clickLabel, final String longClickLabel) {
        view.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName("android.widget.Button");
                if (clickLabel != null && !clickLabel.isEmpty()) {
                    info.addAction(new AccessibilityNodeInfo.AccessibilityAction(
                            AccessibilityNodeInfo.ACTION_CLICK, clickLabel));
                }
                if (longClickLabel != null && !longClickLabel.isEmpty()) {
                    info.addAction(new AccessibilityNodeInfo.AccessibilityAction(
                            AccessibilityNodeInfo.ACTION_LONG_CLICK, longClickLabel));
                }
            }
        });
    }

    public void release() {
        if (toneGenerator != null) {
            try {
                toneGenerator.release();
            } catch (RuntimeException ignored) {
            }
            toneGenerator = null;
        }
    }
}
