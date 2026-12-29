package in.vaanikey.ime;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Accessible reference list of Hindi and English voice typing commands.
 */
public class CommandsGuideActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.parseColor("#F4F7F8"));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(16), dp(16), dp(24));

        TextView header = new TextView(this);
        header.setText("Spoken Voice Commands (Hindi & English)");
        header.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        header.setTypeface(Typeface.DEFAULT_BOLD);
        header.setTextColor(Color.parseColor("#0F5C6E"));
        header.setPadding(0, 0, 0, dp(8));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            header.setAccessibilityHeading(true);
        }
        root.addView(header);

        TextView sub = new TextView(this);
        sub.setText("Speak these phrases during voice typing for hands-free punctuation, editing, and language switching.");
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        sub.setTextColor(Color.parseColor("#334E58"));
        sub.setPadding(0, 0, 0, dp(12));
        root.addView(sub);

        for (String[] entry : VoiceCommandProcessor.getGuideEntries()) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(14), dp(10), dp(14), dp(10));
            GradientDrawable gd = new GradientDrawable();
            gd.setColor(Color.WHITE);
            gd.setCornerRadius(dp(10));
            gd.setStroke(dp(1), Color.parseColor("#D0DCE2"));
            card.setBackground(gd);

            TextView cmd = new TextView(this);
            cmd.setText(entry[0]);
            cmd.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            cmd.setTypeface(Typeface.DEFAULT_BOLD);
            cmd.setTextColor(Color.parseColor("#122026"));
            card.addView(cmd);

            TextView desc = new TextView(this);
            desc.setText(entry[1]);
            desc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            desc.setTextColor(Color.parseColor("#4A606A"));
            desc.setPadding(0, dp(2), 0, 0);
            card.addView(desc);

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 0, 0, dp(8));
            root.addView(card, lp);
        }

        scroll.addView(root);
        setContentView(scroll);
    }

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics()));
    }
}
