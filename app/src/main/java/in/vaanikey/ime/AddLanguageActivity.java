package in.vaanikey.ime;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * Gboard-style "Add keyboard" picker with live search across 57 verified working languages:
 * Suggested (India), All 22 Indian languages, and World languages.
 * Tapping any language opens its layout selector (Native / QWERTY / QWERTZ / AZERTY / Mix).
 */
public class AddLanguageActivity extends Activity {

    private VaaniPrefs prefs;
    private LinearLayout listContainer;
    private String currentQuery = "";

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
                "Add keyboard",
                LanguageProfile.getAll().size() + " languages available"),
                SettingsUi.matchWrap());

        // Material 3 pill search bar
        EditText search = new EditText(this);
        search.setHint("Search language, script, or locale (e.g. Tamil, Arabic, fr)");
        search.setContentDescription("Search languages");
        search.setMinimumHeight(SettingsUi.dp(this, 48));
        search.setSingleLine(true);
        search.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        search.setTextColor(t.textPrimary);
        search.setHintTextColor(t.textSecondary);
        search.setPadding(SettingsUi.dp(this, 18), SettingsUi.dp(this, 12),
                SettingsUi.dp(this, 18), SettingsUi.dp(this, 12));
        search.setBackground(SettingsUi.roundedBox(this, t.cardBg, t.cardBorder, 24, 1));
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                currentQuery = s != null ? s.toString() : "";
                renderList();
            }
        });
        LinearLayout.LayoutParams sLp = SettingsUi.matchWrapMargin(
                SettingsUi.dp(this, 14), SettingsUi.dp(this, 8),
                SettingsUi.dp(this, 14), SettingsUi.dp(this, 8));
        shell.addView(search, sLp);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(t.pageBg);

        listContainer = new LinearLayout(this);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        listContainer.setPadding(0, 0, 0, SettingsUi.dp(this, 28));
        scroll.addView(listContainer);

        shell.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(shell);
        renderList();
    }

    private void renderList() {
        listContainer.removeAllViews();
        List<String> enabled = prefs.getEnabledLanguages();

        if (currentQuery != null && !currentQuery.trim().isEmpty()) {
            List<LanguageProfile> matches = LanguageProfile.search(currentQuery);
            listContainer.addView(SettingsUi.groupHeader(this, "Search results (" + matches.size() + ")"));
            if (matches.isEmpty()) {
                TextView empty = new TextView(this);
                empty.setText("No matching language found.");
                empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                empty.setTextColor(SettingsUi.tokens(this).textSecondary);
                empty.setPadding(SettingsUi.dp(this, 22), SettingsUi.dp(this, 12),
                        SettingsUi.dp(this, 22), SettingsUi.dp(this, 12));
                listContainer.addView(empty);
                return;
            }
            addGroupCard(matches, enabled);
            return;
        }

        for (LanguageProfile.Region region : LanguageProfile.Region.values()) {
            List<LanguageProfile> group = LanguageProfile.getByRegion(region);
            if (!group.isEmpty()) {
                listContainer.addView(SettingsUi.groupHeader(this, region.displayTitle));
                addGroupCard(group, enabled);
            }
        }
    }

    private void addGroupCard(List<LanguageProfile> profiles, List<String> enabled) {
        LinearLayout card = SettingsUi.groupCard(this);
        for (int i = 0; i < profiles.size(); i++) {
            LanguageProfile lp = profiles.get(i);
            boolean alreadyAdded = enabled.contains(lp.id);
            String summary = lp.scriptName + "  •  " + lp.voiceLocale
                    + (lp.isRtl ? "  •  RTL" : "")
                    + (alreadyAdded ? "  •  Added ✓" : "");
            SettingsUi.NavRow row = SettingsUi.navRow(
                    this, lp.shortLabel, lp.getDisplayLabel(), summary,
                    v -> openLayoutPicker(lp, alreadyAdded));
            card.addView(row.root);
            if (i < profiles.size() - 1) {
                card.addView(SettingsUi.divider(this));
            }
        }
        listContainer.addView(card, SettingsUi.cardMargins(this));
    }

    private void openLayoutPicker(LanguageProfile lp, boolean alreadyAdded) {
        String current = lp.resolveLayoutId(prefs.getLanguageLayout(lp.id));
        String[] layoutIds = lp.availableLayouts;
        String[] labels = new String[layoutIds.length];
        int checked = 0;
        for (int i = 0; i < layoutIds.length; i++) {
            labels[i] = LanguageProfile.getLayoutDisplayName(layoutIds[i], lp.scriptName);
            if (layoutIds[i].equals(current)) checked = i;
        }
        final int[] picked = {checked};

        new AlertDialog.Builder(this)
                .setTitle(lp.getDisplayLabel() + " — Choose layout")
                .setSingleChoiceItems(labels, checked, (d, which) -> picked[0] = which)
                .setPositiveButton("Done", (d, w) -> {
                    prefs.setLanguageLayout(lp.id, layoutIds[picked[0]]);
                    List<String> list = new ArrayList<>(prefs.getEnabledLanguages());
                    if (!list.contains(lp.id)) {
                        list.add(lp.id);
                        prefs.setEnabledLanguages(list);
                    }
                    prefs.setActiveLanguage(lp.id);
                    Toast.makeText(this,
                            (alreadyAdded ? "Updated " : "Added ") + lp.englishName
                                    + " (" + labels[picked[0]] + ")",
                            Toast.LENGTH_SHORT).show();
                    finish();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }
}
