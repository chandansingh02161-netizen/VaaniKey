package in.vaanikey.ime;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Map;

/**
 * Lets users add/remove custom word mappings for Mixed Script Mode
 * (for example: "टॉकबैक" -> "TalkBack", "व्हाट्सऐप" -> "WhatsApp").
 */
public class DictionaryActivity extends Activity {

    private VaaniPrefs prefs;
    private LinearLayout customListContainer;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new VaaniPrefs(this);
        buildUi();
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.parseColor("#F4F7F8"));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(16), dp(16), dp(24));

        TextView intro = new TextView(this);
        intro.setText("Add custom words so VaaniKey automatically writes them in the exact script you want during voice typing.");
        intro.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        intro.setTextColor(Color.parseColor("#334E58"));
        intro.setPadding(0, 0, 0, dp(12));
        root.addView(intro);

        // Add New Word Card
        LinearLayout addCard = card();
        TextView addTitle = heading("Add Custom Word Mapping");
        addCard.addView(addTitle);

        EditText sourceInput = new EditText(this);
        sourceInput.setHint("Spoken word (e.g. पायथन or टॉकबैक)");
        sourceInput.setMinHeight(dp(48));
        addCard.addView(sourceInput);

        EditText targetInput = new EditText(this);
        targetInput.setHint("Write as (e.g. Python or TalkBack)");
        targetInput.setMinHeight(dp(48));
        addCard.addView(targetInput);

        Button addBtn = new Button(this);
        addBtn.setText("Save Mapping");
        addBtn.setAllCaps(false);
        addBtn.setTextColor(Color.WHITE);
        addBtn.setMinimumHeight(dp(48));
        addBtn.setBackground(box(Color.parseColor("#0F5C6E"), Color.parseColor("#093E4A"), 10));
        addBtn.setOnClickListener(v -> {
            String src = sourceInput.getText().toString().trim();
            String tgt = targetInput.getText().toString().trim();
            if (src.isEmpty() || tgt.isEmpty()) {
                Toast.makeText(this, "Please fill both fields.", Toast.LENGTH_SHORT).show();
                return;
            }
            prefs.putCustomWord(src, tgt);
            sourceInput.setText("");
            targetInput.setText("");
            refreshCustomList();
            Toast.makeText(this, "Saved: " + src + " → " + tgt, Toast.LENGTH_SHORT).show();
        });
        LinearLayout.LayoutParams btnLp = matchWrap();
        btnLp.setMargins(0, dp(8), 0, 0);
        addCard.addView(addBtn, btnLp);
        root.addView(addCard, cardLp());

        // Custom entries list
        LinearLayout listCard = card();
        listCard.addView(heading("Your Custom Words"));
        customListContainer = new LinearLayout(this);
        customListContainer.setOrientation(LinearLayout.VERTICAL);
        listCard.addView(customListContainer);
        root.addView(listCard, cardLp());

        // Sample built-in entries
        LinearLayout builtInCard = card();
        builtInCard.addView(heading("Sample Built-in Dictionary ("
                + ScriptSeparatorEngine.getBuiltInDictionarySize() + "+ words)"));
        for (Map.Entry<String, String> e : ScriptSeparatorEngine.getSampleBuiltInEntries().entrySet()) {
            TextView tv = new TextView(this);
            tv.setText(e.getKey() + "  →  " + e.getValue());
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            tv.setTextColor(Color.parseColor("#122026"));
            tv.setPadding(0, dp(4), 0, dp(4));
            builtInCard.addView(tv);
        }
        root.addView(builtInCard, cardLp());

        refreshCustomList();
        scroll.addView(root);
        setContentView(scroll);
    }

    private void refreshCustomList() {
        customListContainer.removeAllViews();
        Map<String, String> dict = prefs.getCustomDictionary();
        if (dict.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("No custom words added yet.");
            empty.setTextColor(Color.parseColor("#546E7A"));
            empty.setPadding(0, dp(6), 0, dp(6));
            customListContainer.addView(empty);
            return;
        }
        for (Map.Entry<String, String> e : dict.entrySet()) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, dp(4), 0, dp(4));

            TextView tv = new TextView(this);
            tv.setText(e.getKey() + "  →  " + e.getValue());
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            tv.setTextColor(Color.parseColor("#122026"));
            row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            Button del = new Button(this);
            del.setText("Delete");
            del.setAllCaps(false);
            del.setContentDescription("Delete mapping " + e.getKey() + " to " + e.getValue());
            del.setMinimumHeight(dp(44));
            del.setOnClickListener(v -> {
                prefs.removeCustomWord(e.getKey());
                refreshCustomList();
            });
            row.addView(del);
            customListContainer.addView(row);
        }
    }

    private LinearLayout card() {
        LinearLayout ll = new LinearLayout(this);
        ll.setOrientation(LinearLayout.VERTICAL);
        ll.setPadding(dp(16), dp(14), dp(16), dp(14));
        ll.setBackground(box(Color.WHITE, Color.parseColor("#D0DCE2"), 12));
        return ll;
    }

    private TextView heading(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setTextColor(Color.parseColor("#0F5C6E"));
        tv.setPadding(0, 0, 0, dp(8));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            tv.setAccessibilityHeading(true);
        }
        return tv;
    }

    private GradientDrawable box(int fill, int stroke, int radiusDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(fill);
        gd.setCornerRadius(dp(radiusDp));
        gd.setStroke(dp(1), stroke);
        return gd;
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private LinearLayout.LayoutParams cardLp() {
        LinearLayout.LayoutParams lp = matchWrap();
        lp.setMargins(0, 0, 0, dp(14));
        return lp;
    }

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics()));
    }
}
