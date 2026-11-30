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

                s = findViewById(R.id.privateModeToggle);
                if (s.isChecked()){
                    editor.putBoolean("privateMode", true);
                } else {
                    editor.putBoolean("privateMode", false);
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
                boolean privateChanged = ((Switch) findViewById(R.id.privateModeToggle)).isChecked()
                        != getSharedPreferences("settingsPrefs", MODE_PRIVATE)
                        .getBoolean("privateMode", false);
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
                EditText e;

                e = findViewById(R.id.userAgentEditText);
                editor.putString("userAgent", e.getText().toString());

                e = findViewById(R.id.searchEngineEditText);
                editor.putString("searchEngine", e.getText().toString());

                e = findViewById(R.id.homepageEditText);
                editor.putString("homepage", e.getText().toString().trim());

                editor.commit(); //needs to be commit otherwise its stopped by restart

                // Engine prefs and session settings only apply to a fresh process.
                restartApp(liteModeChanged || tabModeChanged || privateChanged || blockAdsChanged
                        || ytLowChanged || oledChanged || videoPlayerChanged
                        || savePasswordsChanged);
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

        s = findViewById(R.id.privateModeToggle);
        s.setChecked(prefs.getBoolean("privateMode", false));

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

    private void restartApp(boolean restartProcess) {
        Intent intent = new Intent(this, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        if (restartProcess) {
            // Gecko reads engine prefs only at startup, so restart the whole process.
            android.app.AlarmManager alarmManager =
                    (android.app.AlarmManager) getSystemService(ALARM_SERVICE);
            int flags = android.app.PendingIntent.FLAG_CANCEL_CURRENT;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                flags |= android.app.PendingIntent.FLAG_IMMUTABLE;
            }
            alarmManager.set(android.app.AlarmManager.RTC,
                    System.currentTimeMillis() + 500,
                    android.app.PendingIntent.getActivity(this, 2, intent, flags));
            finishAffinity();
            android.os.Process.killProcess(android.os.Process.myPid());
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