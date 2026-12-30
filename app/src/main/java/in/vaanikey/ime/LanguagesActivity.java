package in.vaanikey.ime;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Exact Gboard-style Languages screen:
 * - Shows enabled keyboards (tap any row to pick layout, reorder, set active, or remove)
 * - Prominent "+ Add keyboard" pill launching AddLanguageActivity (57 languages + search)
 * - Script separation mode, multilingual typing toggle, and Purna Viram setting
 */
public class LanguagesActivity extends Activity {

    private VaaniPrefs prefs;
    private LinearLayout enabledListContainer;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new VaaniPrefs(this);
        buildUi();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshEnabledList();
    }

    private void buildUi() {
        SettingsUi.Tokens t = SettingsUi.tokens(this);
        LinearLayout shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setBackgroundColor(t.pageBg);

        shell.addView(SettingsUi.buildTopBar(this,
                "Languages",
                LanguageProfile.getAll().size() + " keyboards available • All 22 Indian languages"),
                SettingsUi.matchWrap());

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(t.pageBg);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, SettingsUi.dp(this, 4), 0, SettingsUi.dp(this, 28));

        // Enabled keyboards (Gboard top list)
        body.addView(SettingsUi.groupHeader(this, "Your keyboards"));
        enabledListContainer = SettingsUi.groupCard(this);
        body.addView(enabledListContainer, SettingsUi.cardMargins(this));

        // Prominent "+ Add keyboard" pill button (Gboard signature placement)
        LinearLayout addWrap = new LinearLayout(this);
        addWrap.setGravity(Gravity.CENTER_HORIZONTAL);
        addWrap.setPadding(SettingsUi.dp(this, 16), SettingsUi.dp(this, 10),
                SettingsUi.dp(this, 16), SettingsUi.dp(this, 8));
        addWrap.addView(SettingsUi.primaryButton(this, "＋  Add keyboard", v ->
                startActivity(new Intent(this, AddLanguageActivity.class))),
                SettingsUi.matchWrap());
        body.addView(addWrap, SettingsUi.matchWrap());

        // Multilingual & Script Separation settings
        body.addView(SettingsUi.groupHeader(this, "Multilingual & mixed script"));
        LinearLayout modeCard = SettingsUi.contentCard(this);
        RadioGroup modeGroup = new RadioGroup(this);
        RadioButton rbMixed = SettingsUi.radioRow(this,
                "Mixed Script (Recommended)\nNative script + English words separately across 10 Indic/Urdu scripts",
                "MIXED");
        RadioButton rbNative = SettingsUi.radioRow(this,
                "Pure Native Script\nStrictly keeps the selected language's native script",
                "PURE_NATIVE");
        RadioButton rbEn = SettingsUi.radioRow(this,
                "Pure English\nStrictly English Latin script",
                "PURE_ENGLISH");
        modeGroup.addView(rbMixed);
        modeGroup.addView(rbNative);
        modeGroup.addView(rbEn);

        ScriptSeparatorEngine.ScriptMode activeMode = prefs.getScriptMode();
        if (activeMode == ScriptSeparatorEngine.ScriptMode.PURE_NATIVE) rbNative.setChecked(true);
        else if (activeMode == ScriptSeparatorEngine.ScriptMode.PURE_ENGLISH) rbEn.setChecked(true);
        else rbMixed.setChecked(true);

        modeGroup.setOnCheckedChangeListener((g, id) -> {
            RadioButton b = g.findViewById(id);
            if (b != null && b.getTag() != null) {
                prefs.setScriptMode(ScriptSeparatorEngine.ScriptMode.fromString(b.getTag().toString()));
            }
        });
        modeCard.addView(modeGroup);
        body.addView(modeCard, SettingsUi.cardMargins(this));

        LinearLayout multiCard = SettingsUi.groupCard(this);
        multiCard.addView(SettingsUi.switchRow(this,
                "Multilingual typing & voice pairing",
                "Uses paired English locale hints when auto language switch is enabled",
                prefs.isMultilingualTyping(), prefs::setMultilingualTyping));
        multiCard.addView(SettingsUi.fullDivider(this));
        multiCard.addView(SettingsUi.switchRow(this,
                "Use Purna Viram (।) for Hindi/Indic",
                "Turn off to use standard full stop (.) instead",
                prefs.isUsePurnaViram(), prefs::setUsePurnaViram));
        body.addView(multiCard, SettingsUi.cardMargins(this));

        // Honest scope note
        TextView note = new TextView(this);
        note.setText("Note: Gboard supports 900+ language varieties across 70+ writing systems. "
                + "VaaniKey v" + AppUpdater.getCurrentVersionName(this)
                + " includes " + LanguageProfile.getAll().size()
                + " verified working keyboards (all 22 official Indian languages, Hinglish, "
                + "and major world languages) with zero bloat.");
        note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        note.setTextColor(t.textSecondary);
        note.setPadding(SettingsUi.dp(this, 20), SettingsUi.dp(this, 10),
                SettingsUi.dp(this, 20), SettingsUi.dp(this, 6));
        body.addView(note);

        scroll.addView(body);
        shell.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(shell);
        refreshEnabledList();
    }

    private void refreshEnabledList() {
        if (enabledListContainer == null) return;
        enabledListContainer.removeAllViews();

        List<String> enabled = new ArrayList<>(prefs.getEnabledLanguages());
        String activeId = prefs.getActiveLanguage();

        for (int i = 0; i < enabled.size(); i++) {
            final int index = i;
            final String langId = enabled.get(i);
            final LanguageProfile lp = LanguageProfile.getById(langId);
            String layout = lp.resolveLayoutId(prefs.getLanguageLayout(langId));
            String layoutLabel = LanguageProfile.getLayoutDisplayName(layout, lp.scriptName);
            boolean isActive = lp.id.equals(activeId);

            String summary = layoutLabel + "  •  " + lp.voiceLocale
                    + (isActive ? "  •  Active" : "");

            SettingsUi.NavRow row = SettingsUi.navRow(
                    this,
                    lp.shortLabel,
                    lp.getDisplayLabel(),
                    summary,
                    v -> showLanguageDetailDialog(lp, index, enabled.size()));
            enabledListContainer.addView(row.root);
            if (i < enabled.size() - 1) {
                enabledListContainer.addView(SettingsUi.divider(this));
            }
        }
    }

    private void showLanguageDetailDialog(LanguageProfile lp, int index, int totalCount) {
        String currentLayout = lp.resolveLayoutId(prefs.getLanguageLayout(lp.id));
        String[] layoutIds = lp.availableLayouts;
        String[] layoutNames = new String[layoutIds.length];
        int checked = 0;
        for (int i = 0; i < layoutIds.length; i++) {
            layoutNames[i] = LanguageProfile.getLayoutDisplayName(layoutIds[i], lp.scriptName);
            if (layoutIds[i].equals(currentLayout)) checked = i;
        }
        final int[] selectedIdx = {checked};

        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(lp.getDisplayLabel())
                .setSingleChoiceItems(layoutNames, checked, (d, which) -> selectedIdx[0] = which)
                .setPositiveButton("Done", (d, w) -> {
                    prefs.setLanguageLayout(lp.id, layoutIds[selectedIdx[0]]);
                    prefs.setActiveLanguage(lp.id);
                    refreshEnabledList();
                    Toast.makeText(this,
                            lp.nativeName + " set to " + layoutNames[selectedIdx[0]],
                            Toast.LENGTH_SHORT).show();
                });

        if (totalCount > 1) {
            b.setNeutralButton("Move / Remove", (d, w) -> showManageOptions(lp, index, totalCount));
        }
        b.setNegativeButton("Cancel", null).show();
    }

    private void showManageOptions(LanguageProfile lp, int index, int totalCount) {
        List<String> options = new ArrayList<>();
        options.add("Set as active keyboard");
        if (index > 0) options.add("Move up");
        if (index < totalCount - 1) options.add("Move down");
        if (totalCount > 1) options.add("Remove language");

        new AlertDialog.Builder(this)
                .setTitle("Manage " + lp.englishName)
                .setItems(options.toArray(new String[0]), (d, which) -> {
                    String action = options.get(which);
                    List<String> list = new ArrayList<>(prefs.getEnabledLanguages());
                    if ("Set as active keyboard".equals(action)) {
                        prefs.setActiveLanguage(lp.id);
                    } else if ("Move up".equals(action) && index > 0) {
                        Collections.swap(list, index, index - 1);
                        prefs.setEnabledLanguages(list);
                    } else if ("Move down".equals(action) && index < list.size() - 1) {
                        Collections.swap(list, index, index + 1);
                        prefs.setEnabledLanguages(list);
                    } else if ("Remove language".equals(action)) {
                        if (list.size() <= 1) {
                            Toast.makeText(this, "Keep at least one language enabled.", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        list.remove(lp.id);
                        prefs.setEnabledLanguages(list);
                    }
                    refreshEnabledList();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }
}
