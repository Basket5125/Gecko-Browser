package com.example.geckobrowser;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Switch;



public class SettingsActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        UiTheme ui = UiTheme.current(this);
        setTheme(ui.dark ? android.R.style.Theme_DeviceDefault
                : android.R.style.Theme_DeviceDefault_Light);
        super.onCreate(savedInstanceState);
        if (UiTheme.OLED.equals(ui.name)) {
            getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(
                    android.graphics.Color.BLACK));
        }
        setContentView(R.layout.activity_settings);

        findViewById(R.id.setDefaultBrowserButton).setOnClickListener(view -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                android.app.role.RoleManager roleManager =
                        getSystemService(android.app.role.RoleManager.class);
                if (roleManager != null && roleManager.isRoleAvailable(
                        android.app.role.RoleManager.ROLE_BROWSER)) {
                    startActivityForResult(roleManager.createRequestRoleIntent(
                            android.app.role.RoleManager.ROLE_BROWSER), 1045);
                    return;
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                try {
                    startActivity(new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS));
                    return;
                } catch (android.content.ActivityNotFoundException ignored) {
                }
            }
            Intent browserIntent = new Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"));
            startActivity(Intent.createChooser(browserIntent,
                    getString(R.string.choose_default_browser)));
        });

        Button b = findViewById(R.id.settingsSaveButton);
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {

                String proxy = ((EditText) findViewById(R.id.proxyEditText)).getText()
                        .toString().trim();
                if (!proxy.isEmpty() && ProxySetting.parse(proxy) == null) {
                    // Saving it anyway would open pages without the proxy.
                    android.widget.Toast.makeText(SettingsActivity.this, R.string.proxy_bad,
                            android.widget.Toast.LENGTH_LONG).show();
                    findViewById(R.id.proxyEditText).requestFocus();
                    return;
                }
                SharedPreferences.Editor editor = getSharedPreferences("settingsPrefs", MODE_PRIVATE).edit();

                Switch s;

                s = findViewById(R.id.desktopToggle);
                if (s.isChecked()){
                    editor.putBoolean("desktopMode", true);
                } else {
                    editor.putBoolean("desktopMode", false);
                }

                s = findViewById(R.id.disableJavascriptToggle);
                if (s.isChecked()){
                    editor.putBoolean("javascript", false);
                } else {
                    editor.putBoolean("javascript", true);

                }

                s = findViewById(R.id.autoHideBarToggle);
                if (s.isChecked()){
                    editor.putBoolean("autoHideBar", true);
                } else {
                    editor.putBoolean("autoHideBar", false);
                }

                s = findViewById(R.id.fullScreenModeToggle);
                editor.putBoolean("fullScreenMode", s.isChecked());

                s = findViewById(R.id.disableTPToggle);
                if (s.isChecked()){
                    editor.putBoolean("trackingProtection", false);
                } else {
                    editor.putBoolean("trackingProtection", true);
                }

                s = findViewById(R.id.hideWhiteSplashToggle);
                if (s.isChecked()){
                    editor.putBoolean("hideWhiteSplash", true);
                } else {
                    editor.putBoolean("hideWhiteSplash", false);
                }

                s = findViewById(R.id.searchSuggestionsToggle);
                if (s.isChecked()){
                    editor.putBoolean("searchSuggestions", true);
                } else {
                    editor.putBoolean("searchSuggestions", false);
                }

                s = findViewById(R.id.homepageForNewTabsToggle);
                editor.putBoolean("homepageForNewTabs", s.isChecked());

                int checkedTheme = ((android.widget.RadioGroup) findViewById(R.id.themeRadioGroup))
                        .getCheckedRadioButtonId();
                String newTheme = checkedTheme == R.id.themeDark ? UiTheme.DARK
                        : checkedTheme == R.id.themeOled ? UiTheme.OLED : UiTheme.LIGHT;
                // Switching to/from OLED adds/removes a page extension: needs a fresh engine.
                boolean oledChanged = UiTheme.OLED.equals(newTheme)
                        != UiTheme.OLED.equals(UiTheme.currentName(SettingsActivity.this));
                editor.putString("uiTheme", newTheme);

                boolean liveTabs = ((android.widget.RadioGroup) findViewById(R.id.tabModeRadioGroup))
                        .getCheckedRadioButtonId() == R.id.tabModeLive;
                boolean tabModeChanged = liveTabs != MainActivity.isLiveTabsMode(SettingsActivity.this);
                editor.putString("tabMode", liveTabs ? "live" : "classic");
                editor.putBoolean("clearTabsOnExit",
                        ((Switch) findViewById(R.id.clearTabsOnExitToggle)).isChecked());
                boolean blockAds = ((Switch) findViewById(R.id.blockAdsToggle)).isChecked();
                boolean blockAdsChanged = blockAds != getSharedPreferences("settingsPrefs",
                        MODE_PRIVATE).getBoolean("blockAds", false);
                editor.putBoolean("blockAds", blockAds);
                boolean ytLow = ((Switch) findViewById(R.id.ytLowThumbsToggle)).isChecked();
                boolean ytLowChanged = ytLow != getSharedPreferences("settingsPrefs",
                        MODE_PRIVATE).getBoolean("ytLowThumbs", false);
                editor.putBoolean("ytLowThumbs", ytLow);
                boolean videoPlayer = ((Switch) findViewById(R.id.videoPlayerToggle)).isChecked();
                boolean videoPlayerChanged = videoPlayer != MainActivity.isVideoPlayerOn(
                        SettingsActivity.this);
                editor.putBoolean("videoPlayer", videoPlayer);
                boolean savePasswords = ((Switch) findViewById(R.id.savePasswordsToggle)).isChecked();
                boolean savePasswordsChanged = savePasswords != MainActivity.isPasswordSavingOn(
                        SettingsActivity.this);
                editor.putBoolean("savePasswords", savePasswords);

                int checkedLite = ((android.widget.RadioGroup) findViewById(R.id.liteLevelGroup))
                        .getCheckedRadioButtonId();
                int liteLevel = checkedLite == R.id.liteLevel1 ? MainActivity.LITE
                        : checkedLite == R.id.liteLevel2 ? MainActivity.MORE_LITE
                        : checkedLite == R.id.liteLevel3 ? MainActivity.EXTRA_LITE
                        : MainActivity.LITE_OFF;
                boolean liteModeChanged = liteLevel != MainActivity.liteLevel(SettingsActivity.this);
                editor.putInt("liteLevel", liteLevel);
                editor.remove("liteMode");
                // Switches without special handling; true = needs a fresh engine.
                boolean engineChanged = false;
                for (Object[] item : SIMPLE_SWITCHES) {
                    boolean on = ((Switch) findViewById((Integer) item[0])).isChecked();
                    boolean before = getSharedPreferences("settingsPrefs", MODE_PRIVATE)
                            .getBoolean((String) item[1], (Boolean) item[2]);
                    editor.putBoolean((String) item[1], on);
                    engineChanged |= on != before && (Boolean) item[3];
                }
                if (!proxy.equals(getSharedPreferences("settingsPrefs", MODE_PRIVATE)
                        .getString("proxy", ""))) {
                    engineChanged = true;
                    editor.putString("proxy", proxy);
                }
                editor.putString("ownBlocks",
                        ((EditText) findViewById(R.id.ownBlocksEditText)).getText().toString());
                int checkedFont = ((android.widget.RadioGroup) findViewById(R.id.pageFontGroup))
                        .getCheckedRadioButtonId();
                String font = checkedFont == R.id.pageFontBuiltIn ? PageFont.BUILT_IN
                        : checkedFont == R.id.pageFontOwn ? PageFont.OWN : PageFont.SYSTEM;
                engineChanged |= ownFontPicked
                        || !font.equals(PageFont.mode(SettingsActivity.this));
                editor.putString("pageFont", font);
                int checkedDrawing = ((android.widget.RadioGroup)
                        findViewById(R.id.pageDrawingGroup)).getCheckedRadioButtonId();
                String drawing = checkedDrawing == R.id.pageDrawingGpu ? PageDrawing.GPU
                        : checkedDrawing == R.id.pageDrawingCpu ? PageDrawing.CPU
                        : PageDrawing.AUTO;
                if (!drawing.equals(PageDrawing.mode(SettingsActivity.this))) {
                    engineChanged = true;
                    editor.putString("pageDrawing", drawing);
                    PageDrawing.forgetFailures(editor);
                }
                EditText e;

                e = findViewById(R.id.userAgentEditText);
                editor.putString("userAgent", e.getText().toString().replace('\n', ' ').trim());

                e = findViewById(R.id.searchEngineEditText);
                editor.putString("searchEngine", e.getText().toString());

                e = findViewById(R.id.homepageEditText);
                editor.putString("homepage", e.getText().toString().trim());

                editor.commit(); //needs to be commit otherwise its stopped by restart

                MainActivity.sendSiteRules(SettingsActivity.this);

                // Engine prefs and session settings only apply to a fresh process.
                restartApp(liteModeChanged || tabModeChanged || blockAdsChanged
                        || ytLowChanged || oledChanged || videoPlayerChanged
                        || savePasswordsChanged || engineChanged);
            }
        });

        SharedPreferences prefs = getSharedPreferences("settingsPrefs", MODE_PRIVATE);
        Switch s;

        s = findViewById(R.id.desktopToggle);
        s.setChecked(prefs.getBoolean("desktopMode", false));

        s = findViewById(R.id.disableJavascriptToggle);
        s.setChecked(!prefs.getBoolean("javascript", true)); //reversed with !

        s = findViewById(R.id.autoHideBarToggle);
        s.setChecked(prefs.getBoolean("autoHideBar", false));

        s = findViewById(R.id.fullScreenModeToggle);
        s.setChecked(prefs.getBoolean("fullScreenMode", false));

        s = findViewById(R.id.disableTPToggle);
        s.setChecked(!prefs.getBoolean("trackingProtection", true)); //reversed with !

        s = findViewById(R.id.searchSuggestionsToggle);
        s.setChecked(prefs.getBoolean("searchSuggestions", true));

        s = findViewById(R.id.hideWhiteSplashToggle);
        s.setChecked(prefs.getBoolean("hideWhiteSplash", false));

        s = findViewById(R.id.homepageForNewTabsToggle);
        s.setChecked(prefs.getBoolean("homepageForNewTabs", true));

        int liteLevel = MainActivity.liteLevel(this);
        ((android.widget.RadioGroup) findViewById(R.id.liteLevelGroup)).check(
                liteLevel == MainActivity.LITE ? R.id.liteLevel1
                        : liteLevel == MainActivity.MORE_LITE ? R.id.liteLevel2
                        : liteLevel == MainActivity.EXTRA_LITE ? R.id.liteLevel3
                        : R.id.liteLevelOff);

        ((android.widget.RadioGroup) findViewById(R.id.tabModeRadioGroup)).check(
                MainActivity.isLiveTabsMode(this) ? R.id.tabModeLive : R.id.tabModeClassic);
        ((Switch) findViewById(R.id.clearTabsOnExitToggle)).setChecked(
                prefs.getBoolean("clearTabsOnExit", false));
        ((Switch) findViewById(R.id.blockAdsToggle)).setChecked(
                prefs.getBoolean("blockAds", false));
        ((Switch) findViewById(R.id.ytLowThumbsToggle)).setChecked(
                prefs.getBoolean("ytLowThumbs", false));
        ((Switch) findViewById(R.id.videoPlayerToggle)).setChecked(
                MainActivity.isVideoPlayerOn(this));
        ((Switch) findViewById(R.id.savePasswordsToggle)).setChecked(
                MainActivity.isPasswordSavingOn(this));
        setUpParentalToggle();
        for (Object[] item : SIMPLE_SWITCHES) {
            ((Switch) findViewById((Integer) item[0])).setChecked(
                    prefs.getBoolean((String) item[1], (Boolean) item[2]));
        }
        ((EditText) findViewById(R.id.ownBlocksEditText)).setText(prefs.getString("ownBlocks", ""));
        ((EditText) findViewById(R.id.proxyEditText)).setText(prefs.getString("proxy", ""));
        setUpRulesUpdate();
        setUpPageFont();

        String themeName = UiTheme.currentName(this);
        ((android.widget.RadioGroup) findViewById(R.id.themeRadioGroup)).check(
                UiTheme.DARK.equals(themeName) ? R.id.themeDark
                        : UiTheme.OLED.equals(themeName) ? R.id.themeOled : R.id.themeLight);

        EditText e;
        e = findViewById(R.id.userAgentEditText);
        e.setText(prefs.getString("userAgent", ""));

        e = findViewById(R.id.searchEngineEditText);
        e.setText(prefs.getString("searchEngine", ""));

        e = findViewById(R.id.homepageEditText);
        e.setText(prefs.getString("homepage", "https://start.duckduckgo.com"));
    }

    /** {switch id, setting, default, whether Gecko has to be restarted for it} */
    private static final Object[][] SIMPLE_SWITCHES = {
            {R.id.videoProxyToggle, "videoProxy", true, false},
            {R.id.videoExternalToggle, "videoExternal", false, false},
            {R.id.alwaysMenuButtonToggle, "alwaysMenuButton", false, false},
            {R.id.hideNavButtonsToggle, "hideNavButtons", false, false},
            {R.id.notifyUpdatesToggle, "notifyUpdates", true, false},
            {R.id.pageFontForceToggle, "pageFontForce", false, true},
            {R.id.hideLocalIpToggle, "hideLocalIp", true, true},
            {R.id.blockThirdPartyCookiesToggle, "blockThirdPartyCookies", false, true},
            {R.id.resistFingerprintingToggle, "resistFingerprinting", false, true},
    };

    private static final int PICK_FONT = 1046;
    /** A new font file was chosen on this visit, so the engine has to load it. */
    private boolean ownFontPicked;

    private void setUpPageFont() {
        String drawing = PageDrawing.mode(this);
        ((android.widget.RadioGroup) findViewById(R.id.pageDrawingGroup)).check(
                PageDrawing.GPU.equals(drawing) ? R.id.pageDrawingGpu
                : PageDrawing.CPU.equals(drawing) ? R.id.pageDrawingCpu : R.id.pageDrawingAuto);
        String mode = PageFont.mode(this);
        final android.widget.RadioGroup group = findViewById(R.id.pageFontGroup);
        group.check(PageFont.BUILT_IN.equals(mode) ? R.id.pageFontBuiltIn
                : PageFont.OWN.equals(mode) ? R.id.pageFontOwn : R.id.pageFontSystem);
        // A click, not a check: tapping it again picks another file.
        findViewById(R.id.pageFontOwn).setOnClickListener(view -> {
            Intent pick = new Intent(Intent.ACTION_GET_CONTENT);
            pick.setType("*/*");
            pick.addCategory(Intent.CATEGORY_OPENABLE);
            try {
                startActivityForResult(Intent.createChooser(pick,
                        getString(R.string.page_font_own)), PICK_FONT);
            } catch (android.content.ActivityNotFoundException e) {
                fontNotPicked(R.string.page_font_no_picker);
            }
        });
    }

    private void fontNotPicked(int message) {
        if (message != 0) {
            android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_LONG).show();
        }
        if (!PageFont.ownFile(this).exists()) {
            ((android.widget.RadioGroup) findViewById(R.id.pageFontGroup))
                    .check(R.id.pageFontSystem);
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK_FONT) {
            return;
        }
        if (result != RESULT_OK || data == null || data.getData() == null) {
            fontNotPicked(0);
            return;
        }
        try {
            java.io.InputStream in = getContentResolver().openInputStream(data.getData());
            if (in != null && PageFont.importOwn(this, in)) {
                ownFontPicked = true;
                return;
            }
        } catch (java.io.IOException | SecurityException e) {
            android.util.Log.w("GeckoBrowser", "Font not read", e);
        }
        fontNotPicked(R.string.page_font_bad);
    }

    private void showRulesVersion() {
        ((android.widget.TextView) findViewById(R.id.rulesVersionText)).setText(getString(
                R.string.rules_version, String.valueOf(SiteRules.version(SiteRules.current(this)))));
    }

    private void setUpRulesUpdate() {
        showRulesVersion();
        final Button update = findViewById(R.id.updateRulesButton);
        update.setOnClickListener(view -> {
            if (MainActivity.runtime() == null) {
                android.widget.Toast.makeText(this, R.string.rules_need_browser,
                        android.widget.Toast.LENGTH_LONG).show();
                return;
            }
            update.setEnabled(false);
            update.setText(R.string.rules_updating);
            final android.content.Context context = getApplicationContext();
            OnlineUpdates.updateRules(context, MainActivity.runtime(),
                    () -> MainActivity.sendSiteRules(context), ok -> {
                        update.setEnabled(true);
                        update.setText(R.string.update_rules);
                        showRulesVersion();
                        if (!ok) {
                            android.widget.Toast.makeText(context, R.string.rules_update_failed,
                                    android.widget.Toast.LENGTH_LONG).show();
                        }
                    });
        });
    }

    /**
     * Parental control applies at once (it is not part of "Save"): turning it on asks for a
     * new PIN, turning it off asks for the current one.
     */
    private void setUpParentalToggle() {
        final Switch toggle = findViewById(R.id.parentalToggle);
        toggle.setChecked(ParentalControl.isEnabled(this));
        toggle.setOnCheckedChangeListener((button, checked) -> {
            if (checked == ParentalControl.isEnabled(this)) {
                return; // our own revert below
            }
            if (checked) {
                ParentalDialogs.askNewPin(this, () -> { }, () -> toggle.setChecked(false));
            } else {
                ParentalDialogs.askPin(this, () -> {
                    ParentalControl.disable(this);
                    android.widget.Toast.makeText(this, R.string.parental_disabled,
                            android.widget.Toast.LENGTH_SHORT).show();
                }, () -> toggle.setChecked(true));
            }
        });
    }

    /** Gecko reads engine prefs only at startup, so some changes restart the whole process. */
    static void restartProcess(Activity activity) {
        Intent intent = new Intent(activity, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        android.app.AlarmManager alarmManager =
                (android.app.AlarmManager) activity.getSystemService(ALARM_SERVICE);
        int flags = android.app.PendingIntent.FLAG_CANCEL_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= android.app.PendingIntent.FLAG_IMMUTABLE;
        }
        alarmManager.set(android.app.AlarmManager.RTC, System.currentTimeMillis() + 500,
                android.app.PendingIntent.getActivity(activity, 2, intent, flags));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN) {
            activity.finishAffinity();
        } else {
            activity.finish();
        }
        android.os.Process.killProcess(android.os.Process.myPid());
    }

    private void restartApp(boolean restartProcess) {
        Intent intent = new Intent(this, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        if (restartProcess) {
            restartProcess(this);
            return;
        }
        this.startActivity(intent);
    }

    public void hideKeyboard(View v) {
        InputMethodManager imm = (InputMethodManager) this.getSystemService(Activity.INPUT_METHOD_SERVICE);

        View view = this.getCurrentFocus();
        if (view == null) {
            view = new View(this);
        }
        imm.hideSoftInputFromWindow(view.getWindowToken(), 0);
    }
}