package in.vaanikey.ime;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;
import java.util.Map;

/**
 * Gboard-style Material 3 Personal Dictionary screen (full Light / Dark / Material You).
 * Lets users add, search, edit, and delete custom word mappings for Mixed Script voice typing.
 */
public class DictionaryActivity extends Activity {

    private VaaniPrefs prefs;
    private LinearLayout customListContainer;
    private String searchQuery = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new VaaniPrefs(this);
        buildUi();
    }

    private void buildUi() {
        SettingsUi.Tokens t = SettingsUi.tokens(this);
        LinearLayout shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setBackgroundColor(t.pageBg);

        shell.addView(SettingsUi.buildTopBar(this,
                "Dictionary",
                "Personal dictionary"),
                SettingsUi.matchWrap());

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(t.pageBg);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, SettingsUi.dp(this, 6), 0, SettingsUi.dp(this, 28));

        // Add word card
        body.addView(SettingsUi.groupHeader(this, "Add word mapping"));
        LinearLayout addCard = SettingsUi.contentCard(this);

        TextView intro = new TextView(this);
        intro.setText("Map a spoken word to the exact script or spelling you want during voice typing.");
        intro.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        intro.setTextColor(t.textSecondary);
        intro.setPadding(0, 0, 0, SettingsUi.dp(this, 10));
        addCard.addView(intro);

        EditText sourceInput = styledInput(t, "Spoken word (e.g. पायथन or टॉकबैक)");
        addCard.addView(sourceInput, SettingsUi.matchWrapMargin(0, 0, 0, SettingsUi.dp(this, 8)));

        EditText targetInput = styledInput(t, "Type as (e.g. Python or TalkBack)");
        addCard.addView(targetInput, SettingsUi.matchWrapMargin(0, 0, 0, SettingsUi.dp(this, 10)));

        Button saveBtn = SettingsUi.primaryButton(this, "Save word", v -> {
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
        addCard.addView(saveBtn, SettingsUi.matchWrap());
        body.addView(addCard, SettingsUi.cardMargins(this));

        // Personal dictionary list with live search
        body.addView(SettingsUi.groupHeader(this, "Personal dictionary"));
        LinearLayout listCard = SettingsUi.groupCard(this);

        EditText searchInput = styledInput(t, "Search your words…");
        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                searchQuery = s != null ? s.toString().trim().toLowerCase(Locale.ROOT) : "";
                refreshCustomList();
            }
        });
        listCard.addView(searchInput, SettingsUi.matchWrapMargin(
                SettingsUi.dp(this, 14), SettingsUi.dp(this, 10),
                SettingsUi.dp(this, 14), SettingsUi.dp(this, 6)));

        customListContainer = new LinearLayout(this);
        customListContainer.setOrientation(LinearLayout.VERTICAL);
        listCard.addView(customListContainer, SettingsUi.matchWrap());
        body.addView(listCard, SettingsUi.cardMargins(this));

        // Built-in dictionary sample
        body.addView(SettingsUi.groupHeader(this,
                "Built-in dictionary (" + ScriptSeparatorEngine.getTotalBuiltInDictionarySize() + " entries)"));
        LinearLayout builtInCard = SettingsUi.contentCard(this);
        TextView note = new TextView(this);
        note.setText("Covers " + MultiScriptDictionaries.getSupportedScriptCount()
                + " Indian & Urdu scripts. Sample mappings:");
        note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        note.setTextColor(t.textSecondary);
        note.setPadding(0, 0, 0, SettingsUi.dp(this, 8));
        builtInCard.addView(note);

        for (Map.Entry<String, String> e : ScriptSeparatorEngine.getSampleBuiltInEntries().entrySet()) {
            TextView tv = new TextView(this);
            tv.setText(e.getKey() + "  →  " + e.getValue());
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            tv.setTextColor(t.textPrimary);
            tv.setPadding(0, SettingsUi.dp(this, 4), 0, SettingsUi.dp(this, 4));
            builtInCard.addView(tv);
        }
        body.addView(builtInCard, SettingsUi.cardMargins(this));

        scroll.addView(body);
        shell.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(shell);
        refreshCustomList();
    }

    private EditText styledInput(SettingsUi.Tokens t, String hint) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setSingleLine(true);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        et.setTextColor(t.textPrimary);
        et.setHintTextColor(t.textSecondary);
        et.setMinHeight(SettingsUi.dp(this, 48));
        et.setContentDescription(hint);
        et.setPadding(SettingsUi.dp(this, 14), SettingsUi.dp(this, 10),
                SettingsUi.dp(this, 14), SettingsUi.dp(this, 10));
        et.setBackground(SettingsUi.roundedBox(this, t.pageBg, t.cardBorder, 14, 1));
        return et;
    }

    private void refreshCustomList() {
        SettingsUi.Tokens t = SettingsUi.tokens(this);
        customListContainer.removeAllViews();
        Map<String, String> dict = prefs.getCustomDictionary();

        int shown = 0;
        for (Map.Entry<String, String> e : dict.entrySet()) {
            String k = e.getKey();
            String v = e.getValue();
            if (!searchQuery.isEmpty()
                    && !k.toLowerCase(Locale.ROOT).contains(searchQuery)
                    && !v.toLowerCase(Locale.ROOT).contains(searchQuery)) {
                continue;
            }
            if (shown > 0) {
                customListContainer.addView(SettingsUi.fullDivider(this));
            }
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(SettingsUi.dp(this, 56));
            row.setPadding(SettingsUi.dp(this, 18), SettingsUi.dp(this, 6),
                    SettingsUi.dp(this, 10), SettingsUi.dp(this, 6));

            LinearLayout textCol = new LinearLayout(this);
            textCol.setOrientation(LinearLayout.VERTICAL);
            TextView tvTitle = new TextView(this);
            tvTitle.setText(v);
            tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            tvTitle.setTextColor(t.textPrimary);
            textCol.addView(tvTitle);

            TextView tvSub = new TextView(this);
            tvSub.setText("Spoken: " + k);
            tvSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            tvSub.setTextColor(t.textSecondary);
            textCol.addView(tvSub);

            textCol.setFocusable(true);
            textCol.setMinimumHeight(SettingsUi.dp(this, 48));
            textCol.setGravity(Gravity.CENTER_VERTICAL);
            textCol.setContentDescription("Edit mapping " + v + " from " + k + ". Double tap to edit.");
            textCol.setOnClickListener(view -> showEditDialog(k, v));
            row.addView(textCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            Button del = SettingsUi.secondaryButton(this, "Delete", view -> {
                prefs.removeCustomWord(k);
                refreshCustomList();
            });
            del.setMinHeight(SettingsUi.dp(this, 48));
            del.setMinimumHeight(SettingsUi.dp(this, 48));
            del.setContentDescription("Delete mapping " + k + " to " + v);
            del.setPadding(SettingsUi.dp(this, 14), 0, SettingsUi.dp(this, 14), 0);
            row.addView(del, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, SettingsUi.dp(this, 48)));

            customListContainer.addView(row, SettingsUi.matchWrap());
            shown++;
        }

        if (shown == 0) {
            TextView empty = new TextView(this);
            empty.setText(dict.isEmpty() ? "No custom words added yet." : "No matching words found.");
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            empty.setTextColor(t.textSecondary);
            empty.setPadding(SettingsUi.dp(this, 18), SettingsUi.dp(this, 14),
                    SettingsUi.dp(this, 18), SettingsUi.dp(this, 14));
            customListContainer.addView(empty);
        }
    }

    private void showEditDialog(String oldSrc, String oldTarget) {
        SettingsUi.Tokens t = SettingsUi.tokens(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(SettingsUi.dp(this, 20), SettingsUi.dp(this, 10),
                SettingsUi.dp(this, 20), SettingsUi.dp(this, 4));

        EditText srcEt = styledInput(t, "Spoken word");
        srcEt.setText(oldSrc);
        box.addView(srcEt, SettingsUi.matchWrapMargin(0, 0, 0, SettingsUi.dp(this, 8)));

        EditText tgtEt = styledInput(t, "Type as");
        tgtEt.setText(oldTarget);
        box.addView(tgtEt, SettingsUi.matchWrap());

        new AlertDialog.Builder(this)
                .setTitle("Edit word mapping")
                .setView(box)
                .setPositiveButton("Save", (d, w) -> {
                    String newSrc = srcEt.getText().toString().trim();
                    String newTgt = tgtEt.getText().toString().trim();
                    if (newSrc.isEmpty() || newTgt.isEmpty()) return;
                    if (!newSrc.equals(oldSrc)) {
                        prefs.removeCustomWord(oldSrc);
                    }
                    prefs.putCustomWord(newSrc, newTgt);
                    refreshCustomList();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }
}
