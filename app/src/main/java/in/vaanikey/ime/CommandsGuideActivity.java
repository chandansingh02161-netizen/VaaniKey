package in.vaanikey.ime;

import android.app.Activity;
import android.graphics.Typeface;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Material 3 accessible reference list of spoken voice commands (Light / Dark / Dynamic).
 */
public class CommandsGuideActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        SettingsUi.Tokens t = SettingsUi.tokens(this);

        LinearLayout shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setBackgroundColor(t.pageBg);
        shell.addView(SettingsUi.buildTopBar(this,
                "Voice commands guide",
                "Spoken punctuation, editing & language switches"),
                SettingsUi.matchWrap());

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(t.pageBg);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, SettingsUi.dp(this, 6), 0, SettingsUi.dp(this, 28));

        TextView sub = new TextView(this);
        sub.setText("Speak these phrases during voice typing for hands-free punctuation, editing, and language switching.");
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        sub.setTextColor(t.textSecondary);
        sub.setPadding(SettingsUi.dp(this, 20), SettingsUi.dp(this, 6),
                SettingsUi.dp(this, 20), SettingsUi.dp(this, 10));
        body.addView(sub);

        LinearLayout card = SettingsUi.groupCard(this);
        String[][] entries = VoiceCommandProcessor.getGuideEntries();
        for (int i = 0; i < entries.length; i++) {
            String[] entry = entries[i];
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(SettingsUi.dp(this, 18), SettingsUi.dp(this, 12),
                    SettingsUi.dp(this, 18), SettingsUi.dp(this, 12));

            TextView cmd = new TextView(this);
            cmd.setText(entry[0]);
            cmd.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            cmd.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            cmd.setTextColor(t.textPrimary);
            row.addView(cmd);

            TextView desc = new TextView(this);
            desc.setText(entry[1]);
            desc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            desc.setTextColor(t.textSecondary);
            desc.setPadding(0, SettingsUi.dp(this, 2), 0, 0);
            row.addView(desc);

            card.addView(row, SettingsUi.matchWrap());
            if (i < entries.length - 1) {
                card.addView(SettingsUi.fullDivider(this));
            }
        }
        body.addView(card, SettingsUi.cardMargins(this));

        scroll.addView(body);
        shell.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(shell);
    }
}
