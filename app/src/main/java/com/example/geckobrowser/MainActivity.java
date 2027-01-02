package com.example.geckobrowser;

import android.app.Activity;
import android.app.DownloadManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Notification;
import android.app.PendingIntent;
import android.media.AudioManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;
import android.view.KeyEvent;
import android.view.KeyCharacterMap;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.ImageButton;
import android.widget.ListView;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.Toast;

import android.support.v4.media.MediaMetadataCompat;
import android.support.v4.media.session.MediaSessionCompat;
import android.support.v4.media.session.PlaybackStateCompat;
import androidx.core.app.NotificationCompat;
import androidx.media.app.NotificationCompat.MediaStyle;
import android.app.AlertDialog;
import android.view.ContextThemeWrapper;
import androidx.appcompat.app.AppCompatActivity;
import androidx.cardview.widget.CardView;

import org.mozilla.geckoview.GeckoResult;
import org.mozilla.geckoview.GeckoRuntime;
import org.mozilla.geckoview.GeckoRuntimeSettings;
import org.mozilla.geckoview.GeckoSession;
import org.mozilla.geckoview.GeckoSessionSettings;
import org.mozilla.geckoview.GeckoView;
import org.mozilla.geckoview.MediaSession;
import org.mozilla.geckoview.StorageController;
import org.mozilla.geckoview.WebResponse;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.io.File;
import java.io.FileOutputStream;
//TODO undo and redo

public class MainActivity extends AppCompatActivity {

    private static final int MENU_RELOAD = 1;
    private static final int MENU_DESKTOP_MODE = 2;
    private static final int MENU_CLEAR_SITE_DATA = 3;
    private static final int MENU_SETTINGS = 4;
    private static final int MENU_EXIT = 5;
    private static final int MENU_ADD_FAVORITE = 6;
    private static final int MENU_SHOW_FAVORITES = 7;
    private static final int MENU_DOWNLOADS = 8;
    private static final int MENU_DEFAULT_BROWSER = 9;
    private static final int MEDIA_NOTIFICATION_ID = 1042;
    private static final int NOTIFICATION_PERMISSION_REQUEST = 1043;
    private static final String MEDIA_NOTIFICATION_CHANNEL = "media_playback";
    private static GeckoSession sRetainedSession;
    private static MainActivity sActiveInstance;
    private static MediaSessionCompat sAndroidMediaSession;
    private static MediaSession sGeckoMediaSession;

    // No SYSTEM_UI_FLAG_LAYOUT_* flags: they leave stale status-bar insets behind
    // (white bar in fullscreen, page shifted/cut off after leaving it).
    private static final int FULLSCREEN_UI_FLAGS = View.SYSTEM_UI_FLAG_FULLSCREEN
            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;
    /** Optional boolean intent extra to launch the browser directly in full-screen mode. */
    public static final String EXTRA_FULLSCREEN = "com.example.geckobrowser.EXTRA_FULLSCREEN";
    public String SEARCH_URI_BASE = "https://duckduckgo.com/?q=";
    public String INITIAL_URL = "https://start.duckduckgo.com";
    boolean autoHideBar;
    boolean fullScreenMode;
    boolean hideWhiteSplash;
    boolean searchSuggestions;
    boolean homepageForNewTabs = true;
    private GeckoView mGeckoView;
    private Extensions extensions;
    private GeckoSession mGeckoSession;
    private static GeckoRuntime sGeckoRuntime;
    private GeckoSessionSettings.Builder settingsBuilder = new GeckoSessionSettings.Builder();
    private EditText urlEditText;
    private ImageButton browserBackButton;
    private ImageButton browserForwardButton;
    private ImageButton bookmarksButton;
    private boolean canGoForward;

    /** Live tabs: every tab keeps its own page loaded (for more capable devices). */
    private boolean liveTabs;
    /** Live mode only: one session per tab, aligned with tabURLs; null = not loaded yet. */
    private final ArrayList<GeckoSession> tabSessions = new ArrayList<>();
    private final java.util.IdentityHashMap<GeckoSession, TabState> tabStates =
            new java.util.IdentityHashMap<>();

    /** What the toolbar shows for a tab; kept per session so background tabs stay correct. */
    private static final class TabState {
        String url;
        String title;
        boolean canGoBack;
        boolean canGoForward;
        boolean loading;
        int progress = 100;
        GeckoSession.ProgressDelegate.SecurityInformation security;
    }
    private ProgressBar mProgressView;
    private ImageButton sslIndicatorView;
    private String sslStatusMessage;
    private String[] tabURLs;
    private AlertDialog downloadsDialog;
    private LinearLayout downloadRows;
    private final Handler downloadsHandler = new Handler(Looper.getMainLooper());
    private final java.util.HashMap<Long, long[]> downloadSamples = new java.util.HashMap<>();
    private boolean downloadsDialogVisible;
    private WebResponse pendingDownloadResponse;
    private static final int DOWNLOAD_STORAGE_PERMISSION_REQUEST = 1044;
    private static final int MAX_RECENT_DOWNLOADS = 20;
    private String currentPageUrl;
    private String currentPageTitle;
    private int activeTab = 0;
    private boolean browserFullScreen;
    private boolean pageFullScreen;
    private boolean intentFullScreen;
    private boolean canGoBack;
    private MediaSessionCompat androidMediaSession;
    private MediaSession geckoMediaSession;
    private static long mediaFeatures;
    private static long mediaPositionMs;
    private static long mediaDurationMs;
    private static int mediaPlaybackState = PlaybackStateCompat.STATE_NONE;
    private static String mediaTitle;
    private static String mediaArtist;
    private static boolean mediaNotificationPermissionRequested;
    private static boolean playbackServiceStarted;
    private AudioManager audioManager;
    private static final AudioManager.OnAudioFocusChangeListener AUDIO_FOCUS_CHANGE_LISTENER =
            focusChange -> {
        if (focusChange <= AudioManager.AUDIOFOCUS_LOSS_TRANSIENT && sGeckoMediaSession != null) {
            sGeckoMediaSession.pause();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        MainActivity previous = sActiveInstance;
        sActiveInstance = this;
        if (previous != null && previous.mGeckoView != null) {
            // Old instance may not be destroyed yet; free the shared session for this one.
            previous.mGeckoView.releaseSession();
            if (previous.mGeckoSession != null && previous.mGeckoSession.isOpen()) {
                sRetainedSession = previous.mGeckoSession;
            }
            for (GeckoSession other : previous.tabSessions) {
                if (other != null && other != previous.mGeckoSession) {
                    other.close();
                }
            }
            previous.tabSessions.clear();
            previous.closeNormalSessions();
            previous.mGeckoSession = null;
        }
        startPrivateModeOfOlderVersion();
        ui = privateMode ? UiTheme.current(this).forPrivateMode() : UiTheme.current(this);
        setContentView(R.layout.activity_main);

        browserBackButton = findViewById(R.id.browserBackButton);
        browserBackButton.setEnabled(false);
        browserForwardButton = findViewById(R.id.browserForwardButton);
        browserForwardButton.setEnabled(false);
        browserForwardButton.setOnClickListener(view -> {
            if (canGoForward) {
                mGeckoSession.goForward();
            }
        });
        // Tap: add / remove the current page from favorites. Long press: open the list.
        bookmarksButton = findViewById(R.id.bookmarksButton);
        bookmarksButton.setOnClickListener(view -> toggleCurrentFavorite());
        bookmarksButton.setOnLongClickListener(view -> {
            showFavorites();
            return true;
        });
        browserBackButton.setOnClickListener(view -> {
            if (canGoBack) {
                mGeckoSession.goBack();
            }
        });

        final View decorView = getWindow().getDecorView();
        decorView.setOnSystemUiVisibilityChangeListener(visibility -> {
            int hiddenBars = View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION;
            if (browserFullScreen && (visibility & hiddenBars) != hiddenBars) {
                hideSystemBars();
            }
        });

        mProgressView = findViewById(R.id.pageProgressView);
        setupAndroidMediaSession();

        setupUrlEditText();
        setupSettings();
        setupGeckoView();
        setupTabs();
        if (liveTabs) {
            tabSessions.clear();
            ensureTabSessionSlots();
            tabSessions.set(activeTab, mGeckoSession);
        }
        applyUiTheme();
        setupSuggestions();
        browserBackButton.setAlpha(canGoBack ? 1f : 0.4f);
        browserForwardButton.setAlpha(canGoForward ? 1f : 0.4f);
        // Dark / OLED themes also ask websites for their dark style (prefers-color-scheme).
        sGeckoRuntime.getSettings().setPreferredColorScheme(ui.dark
                ? GeckoRuntimeSettings.COLOR_SCHEME_DARK
                : GeckoRuntimeSettings.COLOR_SCHEME_LIGHT);

        Intent mIntent = getIntent();
        applyFullScreenFromIntent(mIntent);
        if (isAlwaysFullScreen()) {
            setBrowserFullScreen(true);
        }
        if (Intent.ACTION_VIEW.equals(mIntent.getAction()) && mIntent.getData() != null) {
            commitURL(mIntent.getData().toString());
        } else {
            commitURL(tabURLs[activeTab]);
        }

    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        applyFullScreenFromIntent(intent);
        if (browserFullScreen != (pageFullScreen || isAlwaysFullScreen())) {
            setBrowserFullScreen(pageFullScreen || isAlwaysFullScreen());
        }
        if (Intent.ACTION_VIEW.equals(intent.getAction()) && intent.getData() != null
                && mGeckoSession != null) {
            captureCurrentTabPreview();
            openInNewTab(intent.getData().toString());
        }
    }

    private void setupTabs() {
        loadSavedTabs();
        TextView tabsCountView = findViewById(R.id.tabsCountView);
        tabsCountView.setOnClickListener(view -> showTabsDialog());
        refreshTabCount();
    }

    private void loadSavedTabs() {
        if (privateMode) {
            // Same process, new activity (after saving settings): the private tabs go on.
            tabURLs = privateTabs != null ? privateTabs : new String[] {newTabUrl()};
            activeTab = Math.max(0, Math.min(privateActiveTab, tabURLs.length - 1));
            return;
        }
        SharedPreferences prefs = getSharedPreferences("dataPrefs", MODE_PRIVATE);
        String savedTabs = prefs.getString("tabURLs", "");
        if (savedTabs.startsWith("[")) {
            try {
                JSONArray savedArray = new JSONArray(savedTabs);
                tabURLs = new String[savedArray.length()];
                for (int i = 0; i < savedArray.length(); i++) {
                    tabURLs[i] = savedArray.optString(i, "");
                }
            } catch (JSONException e) {
                tabURLs = new String[]{""};
            }
        } else if (!savedTabs.isEmpty()) {
            String[] legacyTabs = savedTabs.split(", ");
            int length = legacyTabs.length;
            if (length > 1 && legacyTabs[length - 1].isEmpty()) {
                length--;
            }
            tabURLs = Arrays.copyOf(legacyTabs, Math.max(length, 1));
        } else {
            tabURLs = new String[]{""};
        }
        if (tabURLs.length == 0) {
            tabURLs = new String[]{""};
        }
        activeTab = prefs.getInt("activeTab", 0);
        if (activeTab < 0 || activeTab >= tabURLs.length) {
            activeTab = 0;
        }
    }

    // ---- Full-screen tab switcher -------------------------------------------------------

    /** Card preview height relative to its width (portrait page crop). */
    private static final float PREVIEW_ASPECT = 1.2f;
    private static final int PREVIEW_WIDTH = 360;
    private View tabSwitcher;
    private LinearLayout tabSwitcherGrid;

    private boolean isTabSwitcherVisible() {
        return tabSwitcher != null && tabSwitcher.getVisibility() == View.VISIBLE;
    }

    private void showTabsDialog() {
        hideBottomMenu();
        if (urlEditText.hasFocus()) {
            urlEditText.clearFocus();
        }
        if (tabSwitcher == null) {
            tabSwitcher = findViewById(R.id.tabSwitcher);
            tabSwitcherGrid = findViewById(R.id.tabSwitcherGrid);
            findViewById(R.id.tabSwitcherBack).setOnClickListener(view -> hideTabSwitcher());
            findViewById(R.id.tabSwitcherNew).setOnClickListener(view -> {
                hideTabSwitcher();
                createNewTab();
            });
        }
        // Theme colours.
        tabSwitcher.setBackgroundColor(ui.sectionBackground);
        findViewById(R.id.tabSwitcherHeader).setBackgroundColor(ui.toolbar);
        ((TextView) findViewById(R.id.tabSwitcherTitle)).setTextColor(ui.toolbarIcon);
        ((ImageView) findViewById(R.id.tabSwitcherBack)).setColorFilter(ui.toolbarIcon);
        ((ImageView) findViewById(R.id.tabSwitcherNew)).setColorFilter(ui.toolbarIcon);

        renderTabSwitcher();
        tabSwitcher.setVisibility(View.VISIBLE);
        tabSwitcher.bringToFront();
        tabSwitcher.setAlpha(0f);
        tabSwitcher.animate().alpha(1f).setDuration(150).start();
        // Refresh the active tab's picture, then redraw its card.
        captureCurrentTabPreview(() -> {
            if (isTabSwitcherVisible()) {
                renderTabSwitcher();
            }
        });
    }

    private static void startWithEndAction(android.view.ViewPropertyAnimator animator, Runnable endAction) {
        animator.setListener(new android.animation.AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override
            public void onAnimationCancel(android.animation.Animator animation) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                animator.setListener(null);
                if (!cancelled && endAction != null) {
                    endAction.run();
                }
            }
        }).start();
    }

    private void hideTabSwitcher() {
        if (isTabSwitcherVisible()) {
            startWithEndAction(tabSwitcher.animate().alpha(0f).setDuration(120),
                    () -> tabSwitcher.setVisibility(View.GONE));
        }
    }

    private void renderTabSwitcher() {
        ((TextView) findViewById(R.id.tabSwitcherTitle))
                .setText(getString(R.string.tabs_with_count, tabURLs.length));
        tabSwitcherGrid.removeAllViews();
        android.util.DisplayMetrics metrics = getResources().getDisplayMetrics();
        int columns = metrics.widthPixels > metrics.heightPixels ? 3 : 2;
        int gap = dp(6);
        int cardWidth = (metrics.widthPixels - dp(12) - gap * 2 * columns) / columns;
        LinearLayout row = null;
        for (int i = 0; i < tabURLs.length; i++) {
            if (i % columns == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                tabSwitcherGrid.addView(row, new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT));
            }
            LinearLayout.LayoutParams params =
                    new LinearLayout.LayoutParams(cardWidth, LinearLayout.LayoutParams.WRAP_CONTENT);
            params.setMargins(gap, gap, gap, gap);
            row.addView(buildTabCard(i, cardWidth), params);
        }
        if (activeTab >= columns * 2) {
            // Keep the active tab in view.
            final int activeRow = activeTab / columns;
            tabSwitcherGrid.post(() -> {
                View target = tabSwitcherGrid.getChildAt(activeRow);
                if (target != null) {
                    ((ScrollView) findViewById(R.id.tabSwitcherScroll))
                            .scrollTo(0, Math.max(0, target.getTop() - dp(40)));
                }
            });
        }
    }

    private View buildTabCard(final int index, int cardWidth) {
        final String tabUrl = tabURLs[index];
        boolean active = index == activeTab;

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        int stroke = active ? dp(3) : Math.max(1, dp(1));
        android.graphics.drawable.GradientDrawable background =
                new android.graphics.drawable.GradientDrawable();
        background.setColor(ui.cardBackground);
        background.setCornerRadius(dp(6));
        background.setStroke(stroke, active ? ui.accent : ui.separator);
        card.setBackgroundDrawable(background);
        card.setPadding(stroke, stroke, stroke, stroke);

        // Title row: page title + close button.
        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setText(tabLabel(tabUrl));
        title.setTextSize(14);
        title.setTextColor(ui.primaryText);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setPadding(dp(10), 0, dp(2), 0);
        titleRow.addView(title, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        ImageButton close = new ImageButton(this);
        close.setImageDrawable(androidx.appcompat.content.res.AppCompatResources
                .getDrawable(this, R.drawable.ic_nav_clear));
        close.setColorFilter(ui.secondaryText);
        close.setBackgroundResource(R.drawable.bottom_menu_item);
        close.setScaleType(ImageView.ScaleType.FIT_CENTER);
        close.setPadding(dp(10), dp(10), dp(10), dp(10));
        close.setContentDescription(getString(R.string.close_tab));
        titleRow.addView(close, new LinearLayout.LayoutParams(dp(40), dp(40)));
        card.addView(titleRow, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(40)));

        // Page picture, or the site name when there is none yet.
        int innerWidth = cardWidth - stroke * 2;
        FrameLayout preview = new FrameLayout(this);
        preview.setBackgroundColor(ui.previewBackground);
        card.addView(preview, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Math.round(innerWidth * PREVIEW_ASPECT)));
        Bitmap picture = loadTabPreview(tabUrl, innerWidth);
        if (picture != null) {
            ImageView image = new ImageView(this);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            image.setImageBitmap(picture);
            preview.addView(image, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        } else {
            TextView letter = new TextView(this);
            String host = tabDomain(tabUrl);
            letter.setText(host.isEmpty() ? "+" : host.substring(0, 1).toUpperCase(
                    java.util.Locale.getDefault()));
            letter.setTextSize(44);
            letter.setTextColor(ui.accent);
            letter.setGravity(Gravity.CENTER);
            preview.addView(letter, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        }

        // Footer: domain.
        TextView domain = new TextView(this);
        domain.setText(tabDomain(tabUrl).isEmpty() ? getString(R.string.new_tab) : tabDomain(tabUrl));
        domain.setTextSize(12);
        domain.setTextColor(ui.secondaryText);
        domain.setSingleLine(true);
        domain.setEllipsize(android.text.TextUtils.TruncateAt.END);
        domain.setGravity(Gravity.CENTER_VERTICAL);
        domain.setPadding(dp(10), 0, dp(10), 0);
        card.addView(domain, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(30)));

        card.setClickable(true);
        card.setOnClickListener(view -> {
            if (index != activeTab) {
                captureCurrentTabPreview(null);
                selectTab(index);
            }
            hideTabSwitcher();
        });
        close.setOnClickListener(view -> startWithEndAction(
                card.animate().alpha(0f).scaleX(0.85f).scaleY(0.85f).setDuration(140),
                () -> closeTab(index)));
        return card;
    }

    /** Domain for card footers, without "www.". */
    private String tabDomain(String url) {
        if (url == null || url.isEmpty() || "about:blank".equals(url)) {
            return "";
        }
        String host = Uri.parse(url).getHost();
        if (host == null || host.isEmpty()) {
            return url;
        }
        return host.startsWith("www.") ? host.substring(4) : host;
    }

    private Bitmap loadTabPreview(String url, int targetWidth) {
        File file = tabPreviewFile(url);
        if (!file.isFile()) {
            return null;
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inPreferredConfig = Bitmap.Config.RGB_565;
        options.inSampleSize = targetWidth > 0 && PREVIEW_WIDTH / targetWidth >= 2 ? 2 : 1;
        return BitmapFactory.decodeFile(file.getAbsolutePath(), options);
    }

    private String newTabUrl() {
        return homepageForNewTabs ? INITIAL_URL : "about:blank";
    }

    private void createNewTab() {
        openInNewTab(newTabUrl());
    }

    void openInNewTab(String url) {
        if (liveTabs) {
            ensureTabSessionSlots();
        }
        ArrayList<String> updatedTabs = new ArrayList<>(Arrays.asList(tabURLs));
        updatedTabs.add(url);
        tabURLs = updatedTabs.toArray(new String[0]);
        if (liveTabs) {
            tabSessions.add(null);
        }
        selectTab(tabURLs.length - 1);
        refreshTabCount();
    }

    private void closeTab(int index) {
        if (liveTabs) {
            closeLiveTab(index);
            refreshTabCount();
            if (isTabSwitcherVisible()) {
                renderTabSwitcher();
            }
            return;
        }
        if (tabURLs.length == 1) {
            tabURLs[0] = homepageForNewTabs ? INITIAL_URL : "about:blank";
            activeTab = 0;
            commitURL(tabURLs[0]);
        } else {
            ArrayList<String> updatedTabs = new ArrayList<>(Arrays.asList(tabURLs));
            updatedTabs.remove(index);
            tabURLs = updatedTabs.toArray(new String[0]);
            if (index < activeTab) {
                activeTab--;
            } else if (index == activeTab) {
                activeTab = Math.min(index, tabURLs.length - 1);
                commitURL(tabURLs[activeTab]);
            }
        }
        refreshTabCount();
        if (isTabSwitcherVisible()) {
            renderTabSwitcher();
        }
    }

    private void closeLiveTab(int index) {
        ensureTabSessionSlots();
        String home = homepageForNewTabs ? INITIAL_URL : "about:blank";
        if (tabURLs.length == 1) {
            tabURLs[0] = home;
            selectTab(0);
            commitURL(home);
            return;
        }
        GeckoSession closing = tabSessions.remove(index);
        ArrayList<String> updatedTabs = new ArrayList<>(Arrays.asList(tabURLs));
        updatedTabs.remove(index);
        tabURLs = updatedTabs.toArray(new String[0]);
        if (closing != null) {
            if (closing == mGeckoSession) {
                mGeckoView.releaseSession();
                mGeckoSession = null;
            }
            closing.close();
            tabStates.remove(closing);
        }
        if (index < activeTab) {
            activeTab--;
        } else if (index == activeTab) {
            selectTab(Math.min(index, tabURLs.length - 1));
        }
    }

    private String tabLabel(String url) {
        if (url == null || url.isEmpty() || "about:blank".equals(url)) {
            return getString(R.string.new_tab);
        }
        if (url.equals(currentPageUrl) && currentPageTitle != null
                && !currentPageTitle.trim().isEmpty()) {
            return currentPageTitle;
        }
        String saved = HistoryStore.get(this).titleFor(url);
        if (saved != null && !saved.trim().isEmpty()) {
            return saved;
        }
        String domain = tabDomain(url);
        return domain.isEmpty() ? url : domain;
    }

    private File tabPreviewFile(String url) {
        String key = Integer.toHexString(url == null ? 0 : url.hashCode());
        return new File(getCacheDir(), "tab-preview-" + key + ".jpg");
    }

    private void captureCurrentTabPreview() {
        captureCurrentTabPreview(null);
    }

    /** Saves a picture of the top of the current page; onSaved runs on the main thread. */
    private void captureCurrentTabPreview(final Runnable onSaved) {
        if (mGeckoView == null || currentPageUrl == null || currentPageUrl.isEmpty()
                || isPrivateMode()) {
            return;
        }
        final File outputFile = tabPreviewFile(currentPageUrl);
        final Handler mainHandler = new Handler(Looper.getMainLooper());
        try {
            mGeckoView.capturePixels().accept(bitmap -> new Thread(() -> {
                // Crop the top of the page to the card's portrait shape instead of squashing it.
                int cropHeight = Math.min(bitmap.getHeight(),
                        Math.round(bitmap.getWidth() * PREVIEW_ASPECT));
                Bitmap cropped = Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), cropHeight);
                Bitmap thumbnail = Bitmap.createScaledBitmap(cropped, PREVIEW_WIDTH,
                        Math.round(PREVIEW_WIDTH * cropHeight / (float) bitmap.getWidth()), true);
                if (cropped != bitmap && cropped != thumbnail) {
                    cropped.recycle();
                }
                try (FileOutputStream output = new FileOutputStream(outputFile)) {
                    thumbnail.compress(Bitmap.CompressFormat.JPEG, 75, output);
                } catch (Exception e) {
                    Log.w("GeckoBrowser", "Unable to save tab preview", e);
                } finally {
                    if (thumbnail != bitmap) {
                        thumbnail.recycle();
                    }
                    bitmap.recycle();
                }
                if (onSaved != null) {
                    mainHandler.post(onSaved);
                }
            }).start(), error -> Log.d("GeckoBrowser", "Page preview failed", error));
        } catch (IllegalStateException e) {
            Log.d("GeckoBrowser", "Page preview is not available yet", e);
        }
    }

    /** Current light / dark / OLED palette; dialogs use the phone's own matching theme. */
    private UiTheme ui;

    int dialogTheme() {
        return ui.dialogTheme();
    }

    /** Context with the device's theme, for list rows inside dialogs. */
    private android.content.Context dialogContext() {
        return new ContextThemeWrapper(this, ui.contextTheme());
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    /**
     * The menu opens with the hardware menu key; without one there is an on-screen button.
     * Some tablets claim to have the key but do not, so they always get the button.
     */
    private boolean isMenuButtonShown() {
        return !android.view.ViewConfiguration.get(this).hasPermanentMenuKey()
                || getResources().getConfiguration().smallestScreenWidthDp >= 600
                || getSharedPreferences("settingsPrefs", MODE_PRIVATE)
                        .getBoolean("alwaysMenuButton", false);
    }

    private void setupSettings() {
        ImageButton settingsButton = findViewById(R.id.settingsButton);
        settingsButton.setOnClickListener(this::toggleBrowserMenu);
        // Menu lives on the hardware menu key; show an on-screen button only without one.
        settingsButton.setVisibility(isMenuButtonShown() ? View.VISIBLE : View.GONE);
        if (getSharedPreferences("settingsPrefs", MODE_PRIVATE).getBoolean("hideNavButtons", false)) {
            int[] navigation = {R.id.browserBackButton, R.id.toolbarDivider1,
                    R.id.browserForwardButton};
            for (int id : navigation) {
                findViewById(id).setVisibility(View.GONE);
            }
        }
        SharedPreferences prefs = getSharedPreferences("settingsPrefs", MODE_PRIVATE);

//        if (cookieStoreId != null) {
//            settingsBuilder.contextId(cookieStoreId);
//        }
        settingsBuilder.allowJavascript(prefs.getBoolean("javascript", true));
        // Ad blocking needs the session-level filter switched on as well.
        settingsBuilder.useTrackingProtection(prefs.getBoolean("trackingProtection", true)
                || isAdBlockingOn(this));
        settingsBuilder.usePrivateMode(privateMode);

        if (prefs.getBoolean("desktopMode", false)) {
            settingsBuilder.userAgentMode(GeckoSessionSettings.USER_AGENT_MODE_DESKTOP);
            settingsBuilder.displayMode(GeckoSessionSettings.DISPLAY_MODE_BROWSER);
            settingsBuilder.viewportMode(GeckoSessionSettings.VIEWPORT_MODE_DESKTOP);
        } else {
            String customUserAgent = prefs.getString("userAgent", "");
            if (!customUserAgent.isEmpty()) {
                settingsBuilder.userAgentOverride(customUserAgent);
            }
            settingsBuilder.userAgentMode(GeckoSessionSettings.USER_AGENT_MODE_MOBILE);
            settingsBuilder.displayMode(GeckoSessionSettings.DISPLAY_MODE_BROWSER);
            settingsBuilder.viewportMode(GeckoSessionSettings.VIEWPORT_MODE_MOBILE);
        }

        autoHideBar = prefs.getBoolean("autoHideBar", false);
        fullScreenMode = prefs.getBoolean("fullScreenMode", false);
        liveTabs = isLiveTabsMode(this);
        hideWhiteSplash = prefs.getBoolean("hideWhiteSplash", false);
        searchSuggestions = prefs.getBoolean("searchSuggestions", true);

        if (!prefs.getString("searchEngine", "").equals("")) {
            SEARCH_URI_BASE = prefs.getString("searchEngine", "https://duckduckgo.com/?q=");
        }
        String configuredHomepage = prefs.getString("homepage", "").trim();
        if (!configuredHomepage.isEmpty()) {
            INITIAL_URL = configuredHomepage.matches("^[a-zA-Z][a-zA-Z0-9+.-]*:.*")
                    ? configuredHomepage : "https://" + configuredHomepage;
        }
        homepageForNewTabs = prefs.getBoolean("homepageForNewTabs", true);
    }

    private void setupGeckoView() {
        mGeckoView = findViewById(R.id.geckoView);
        if (BuildConfig.DEBUG && new File(getFilesDir(), "keep-awake").exists()) {
            getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        // Troubleshooting: an empty files/texture-view draws pages through a TextureView (the
        // Android 4.1 emulator shows any OpenGL SurfaceView as black).
        if (new File(getFilesDir(), "texture-view").exists()) {
            mGeckoView.setViewBackend(GeckoView.BACKEND_TEXTURE_VIEW);
        }
        if (sGeckoRuntime == null) {
            EngineCompat.codecs(getApplicationContext());
            sGeckoRuntime = GeckoRuntime.create(getApplicationContext(), buildRuntimeSettings());
            FileUploads.clear(this);
            extensions = new Extensions(this, sGeckoRuntime);
            applyLiteExtension();
            applyAdBlocker();
            applyYouTubeThumbnails();
            applyOledPages();
            applyVideoPlayer();
            applySiteRules();
        }
        if (extensions == null) {
            extensions = new Extensions(this, sGeckoRuntime); // new activity, same Gecko
        }
        OnlineUpdates.schedule(this, sGeckoRuntime, () -> sendSiteRules(getApplicationContext()));
        sGeckoRuntime.setAutocompleteStorageDelegate(new PasswordStorage());
        // Lets pages (and the built-in video player) turn the screen in full screen.
        sGeckoRuntime.getOrientationController().setDelegate(
                new org.mozilla.geckoview.OrientationController.OrientationDelegate() {
                    @Override
                    public GeckoResult<org.mozilla.geckoview.AllowOrDeny> onOrientationLock(
                            int orientation) {
                        setRequestedOrientation(orientation);
                        return GeckoResult.allow();
                    }

                    @Override
                    public void onOrientationUnlock() {
                        setRequestedOrientation(
                                android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
                    }
                });
        sslIndicatorView = findViewById(R.id.sslIndicatorView);
        sslIndicatorView.setVisibility(View.GONE);
        sslIndicatorView.setOnClickListener(view -> new AlertDialog.Builder(this, dialogTheme())
            .setTitle(R.string.connection_security)
            .setMessage(sslStatusMessage == null ? getString(R.string.ssl_unknown)
                : sslStatusMessage)
            .setPositiveButton(R.string.dialog_ok, null)
            .show());
        openGeckoSession();
    }

    private GeckoRuntimeSettings buildRuntimeSettings() {
        // GeckoView ignores configFilePath below API 21, so engine prefs go into user.js.
        int level = liteLevel(this);
        java.util.LinkedHashMap<String, String> prefs = new java.util.LinkedHashMap<>();
        boolean gpu = PageDrawing.useGpu(this);
        prefs.put("gfx.webrender.software", String.valueOf(!gpu));
        prefs.put("gfx.webrender.all", String.valueOf(gpu));
        // Old Adreno drivers (Galaxy S4) leave out small slanted gradients when the shader also
        // dithers them. Without it they are drawn, and there is less work for the GPU.
        prefs.put("gfx.webrender.dithering", "false");
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) {
            // Touch scrolling (APZ) did nothing on Android 4.4 when the compositor lived in the
            // separate :gpu process. In the main process it works, and there is one process less.
            prefs.put("layers.gpu-process.enabled", "false");
        }
        prefs.put("network.lna.skip-domains", "\"" + HostsRedirects.names() + "\"");
        if (isSmallPhone(this)) {
            putSmallPhonePrefs(prefs);
        }
        if (isLowMemory(this)) {
            // Up to ~1.5 GB of RAM: one page process and small caches, so Android does not
            // have to kill the browser.
            prefs.put("dom.ipc.processCount", "1");
            prefs.put("browser.sessionhistory.max_total_viewers", "0");
            prefs.put("browser.sessionhistory.max_entries", "20");
            prefs.put("browser.cache.memory.capacity", "8192");
            prefs.put("image.mem.surfacecache.max_size_kb", "65536");
            prefs.put("image.mem.surfacecache.min_expiration_ms", "15000");
            prefs.put("media.memory_cache_max_size", "4096");
            prefs.put("media.memory_caches_combined_limit_kb", "16384");
            prefs.put("media.mediasource.eviction_threshold.video", "31457280");
            prefs.put("media.mediasource.eviction_threshold.audio", "5242880");
        }
        SharedPreferences privacy = getSharedPreferences("settingsPrefs", MODE_PRIVATE);
        if (privacy.getBoolean("hideLocalIp", true)) {
            // WebRTC: no local network addresses for websites. Calls keep working.
            prefs.put("media.peerconnection.ice.default_address_only", "true");
            prefs.put("media.peerconnection.ice.no_host", "true");
        }
        ProxySetting proxy = ProxySetting.parse(privacy.getString("proxy", ""));
        if (proxy != null) {
            proxy.putPrefs(prefs);
        }
        if (privacy.getBoolean("resistFingerprinting", false)) {
            prefs.put("privacy.resistFingerprinting", "true");
        }
        if (level >= LITE) {
            // Sites that honour prefers-reduced-motion drop their own animations.
            prefs.put("ui.prefersReducedMotion", "1");
            // Animated GIF/APNG play once instead of looping forever.
            prefs.put("image.animation_mode", "\"once\"");
            // Block all autoplay (also muted background video).
            prefs.put("media.autoplay.default", "5");
            // No AV1: YouTube & co. fall back to H.264, decoded in hardware.
            prefs.put("media.av1.enabled", "false");
            // Don't keep whole pages of back/forward history alive in RAM.
            prefs.put("browser.sessionhistory.max_total_viewers", "0");
            prefs.put("network.prefetch-next", "false");
            prefs.put("general.smoothScroll", "false");
            prefs.put("layout.css.backdrop-filter.enabled", "false");
        }
        if (level >= MORE_LITE) {
            // Videos fetch nothing until you press play (1 = PRELOAD_NONE).
            prefs.put("media.preload.default", "1");
            prefs.put("media.preload.auto", "1");
            // No background pings to trackers.
            prefs.put("beacon.enabled", "false");
            // No speculative DNS lookups / connections for links you may never open.
            prefs.put("network.dns.disablePrefetch", "true");
            prefs.put("network.http.speculative-parallel-limit", "0");
            // No overscroll stretch effect to draw at the page edges.
            prefs.put("apz.overscroll.enabled", "false");
        }
        if (level >= EXTRA_LITE) {
            // GIF/APNG show their first frame only.
            prefs.put("image.animation_mode", "\"none\"");
            // Don't download the page's own fonts (80% of sites load ~10 font files);
            // icon fonts stay so buttons keep their symbols.
            prefs.put("browser.display.use_document_fonts", "0");
            prefs.put("browser.display.use_document_fonts.icon_font_allowlist", "\"" + ICON_FONTS + "\"");
            // No background workers, pre-caching or push prompts.
            prefs.put("dom.serviceWorkers.enabled", "false");
            prefs.put("dom.push.enabled", "false");
            prefs.put("dom.webnotifications.enabled", "false");
            // Pages draw at most 30 times a second: half the work for scripts and compositor.
            prefs.put("layout.frame_rate", "30");
            // Motion sensors stay off, notifications are not even asked for.
            prefs.put("device.sensors.enabled", "false");
            // First paint a little later, but far fewer half-finished ones.
            prefs.put("nglayout.initialpaint.delay", "250");
            // Lazy images start loading closer to the screen (default 600px ahead).
            prefs.put("dom.lazy-loading.margin.bottom", "\"300\"");
        }
        if (PageFont.isForced(this)) {
            prefs.put("browser.display.use_document_fonts", "0");
            prefs.put("browser.display.use_document_fonts.icon_font_allowlist", "\"" + ICON_FONTS + "\"");
        }
        StringBuilder userJs = new StringBuilder();
        for (java.util.Map.Entry<String, String> pref : prefs.entrySet()) {
            userJs.append(userPref(pref.getKey(), pref.getValue()));
        }
        // Advanced / troubleshooting: extra Gecko prefs from files/extra-prefs.js
        // (user_pref(...) lines), appended last so they win.
        String extra = readTextFile(new File(getFilesDir(), "extra-prefs.js"));
        if (extra != null) {
            userJs.append(extra.endsWith("\n") ? extra : extra + "\n");
        }
        // A proxy that was only set in about:config is left alone.
        java.util.List<String> managed = new ArrayList<>(Arrays.asList(MANAGED_PREFS));
        if (privacy.contains("proxy")) {
            managed.addAll(Arrays.asList(ProxySetting.PREFS));
        }
        writeGeckoUserPrefs(userJs.toString(), prefs.keySet(), managed);
        // Troubleshooting: an empty files/remote-debug (created over adb/root) turns on
        // Gecko's remote debugger socket.
        return new GeckoRuntimeSettings.Builder()
                .debugLogging(false)
                .consoleOutput(extra != null)
                .extensionsProcessEnabled(Extensions.needOwnProcess(this))
                .remoteDebuggingEnabled(new File(getFilesDir(), "remote-debug").exists())
                .loginAutofillEnabled(isPasswordSavingOn(this))
                // GeckoView sets this pref itself at start, whatever user.js says.
                .webFontsEnabled(!"0".equals(prefs.get("browser.display.use_document_fonts")))
                .aboutConfigEnabled(true)
                .build();
    }

    static final int LITE_OFF = 0;
    static final int LITE = 1;
    static final int MORE_LITE = 2;
    static final int EXTRA_LITE = 3;

    /** Icon fonts that keep loading in Extra lite (Gecko's Material list plus common ones). */
    private static final String ICON_FONTS = "Material Icons, Material Icons Extended, "
            + "Material Icons Outlined, Material Icons Round, Material Icons Sharp, "
            + "Material Icons Two Tone, Google Material Icons, Material Symbols Outlined, "
            + "Material Symbols Round, Material Symbols Rounded, Material Symbols Sharp, "
            + "Google Material Icons Filled, Google Symbols, "
            + "FontAwesome, Font Awesome 5 Free, Font Awesome 5 Brands, Font Awesome 5 Pro, "
            + "Font Awesome 6 Free, Font Awesome 6 Brands, Font Awesome 6 Pro, "
            + "Font Awesome 7 Free, Font Awesome 7 Brands, bootstrap-icons, "
            + "Glyphicons Halflings, dashicons, icomoon, fontello, Ionicons, remixicon, "
            + "tabler-icons, feather, Phosphor, boxicons, IcoFont, Line Awesome Free, "
            + "Line Awesome Brands, la-solid-900, la-brands-400";

    /**
     * Engine prefs set by the browser: dropped from prefs.js when not wanted. The last lines are
     * prefs of older versions, which still have to disappear from updated profiles.
     */
    private static final String[] MANAGED_PREFS = {
            "ui.prefersReducedMotion", "image.animation_mode", "media.autoplay.default",
            "media.mediasource.webm.enabled", "media.av1.enabled",
            "browser.sessionhistory.max_total_viewers", "content.notify.interval",
            "network.prefetch-next", "general.smoothScroll", "layout.css.backdrop-filter.enabled",
            "media.preload.default", "media.preload.auto", "network.dns.disablePrefetch",
            "network.predictor.enabled", "network.http.speculative-parallel-limit",
            "cookiebanners.service.mode", "cookiebanners.service.mode.privateBrowsing",
            "apz.overscroll.enabled", "browser.display.use_document_fonts",
            "browser.display.use_document_fonts.icon_font_allowlist",
            "dom.serviceWorkers.enabled", "dom.push.enabled", "dom.webnotifications.enabled",
            "gfx.webrender.dithering",
            "dom.lazy-loading.margin.bottom", "beacon.enabled",
            "layout.frame_rate", "device.sensors.enabled", "nglayout.initialpaint.delay",
            "nglayout.initialpaint.delay_in_oopif", "dom.ipc.processCount",
            "dom.ipc.processCount.webIsolated", "browser.sessionhistory.max_entries",
            "browser.cache.memory.capacity", "image.mem.surfacecache.max_size_kb",
            "image.mem.surfacecache.min_expiration_ms", "media.memory_cache_max_size",
            "media.memory_caches_combined_limit_kb",
            "media.mediasource.eviction_threshold.video",
            "media.mediasource.eviction_threshold.audio",
            "media.peerconnection.ice.default_address_only", "media.peerconnection.ice.no_host",
            "privacy.resistFingerprinting", "fission.autostart",
            "fission.webContentIsolationStrategy", "dom.ipc.processPrelaunch.enabled",
            "media.utility-process.enabled", "javascript.options.mem.nursery.max_kb",
            "javascript.options.mem.gc_high_frequency_small_heap_growth",
            "javascript.options.mem.gc_low_frequency_heap_growth",
            "javascript.options.mem.gc_allocation_threshold_mb",
            "javascript.options.mem.gc_malloc_threshold_base_mb",
            "javascript.options.mem.gc_min_empty_chunk_count",
            "apz.y_stationary_size_multiplier", "apz.y_skate_size_multiplier",
            "network.http.http3.enable", "browser.translations.enable", "browser.ml.enable",
            "extensions.ml.enabled", "browser.ipProtection.enabled",
            "extensions.systemAddon.update.enabled",
            "dom.image-lazy-loading.root-margin.bottom", "image.avif.enabled",
            "xpinstall.signatures.required", "extensions.webapi.enabled"
    };

    /** Android 4.x or less than 3 GB of RAM: few processes and small caches from the start. */
    static boolean isSmallPhone(android.content.Context context) {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP
                || totalMemory(context) < 3000L * 1024 * 1024;
    }

    /** What GeckoView 162 does by default is meant for phones with much more RAM. */
    private static void putSmallPhonePrefs(java.util.Map<String, String> prefs) {
        // One process for all pages, and none started in advance. (The one for decoding sound
        // cannot be avoided: this engine refuses to do it elsewhere.)
        prefs.put("fission.autostart", "false");
        prefs.put("dom.ipc.processCount", "1");
        prefs.put("dom.ipc.processPrelaunch.enabled", "false");
        // Collect script garbage earlier and keep fewer free chunks.
        prefs.put("javascript.options.mem.nursery.max_kb", "4096");
        prefs.put("javascript.options.mem.gc_high_frequency_small_heap_growth", "150");
        prefs.put("javascript.options.mem.gc_low_frequency_heap_growth", "120");
        prefs.put("javascript.options.mem.gc_allocation_threshold_mb", "12");
        prefs.put("javascript.options.mem.gc_malloc_threshold_base_mb", "16");
        prefs.put("javascript.options.mem.gc_min_empty_chunk_count", "0");
        // Decoded images: a limit, and off-screen ones are dropped sooner.
        prefs.put("image.mem.surfacecache.max_size_kb", "98304");
        prefs.put("image.mem.surfacecache.min_expiration_ms", "20000");
        prefs.put("browser.cache.memory.capacity", "12288");
        prefs.put("browser.sessionhistory.max_total_viewers", "0");
        prefs.put("browser.sessionhistory.max_entries", "25");
        // Draw less beyond the edges of the screen.
        prefs.put("apz.y_stationary_size_multiplier", "\"2.0\"");
        prefs.put("apz.y_skate_size_multiplier", "\"2.5\"");
        // HTTP/3 encrypts every packet in the browser itself: slow without AES in the CPU.
        prefs.put("network.http.http3.enable", "false");
        // Services this browser does not use.
        prefs.put("browser.translations.enable", "false");
        prefs.put("browser.ml.enable", "false");
        prefs.put("browser.ipProtection.enabled", "false");
        prefs.put("extensions.systemAddon.update.enabled", "false");
    }

    private static long totalMemory(android.content.Context context) {
        android.app.ActivityManager.MemoryInfo memory = new android.app.ActivityManager.MemoryInfo();
        ((android.app.ActivityManager) context.getSystemService(ACTIVITY_SERVICE))
                .getMemoryInfo(memory);
        return memory.totalMem;
    }

    private static boolean isLowMemory(android.content.Context context) {
        return totalMemory(context) < 1600L * 1024 * 1024;
    }

    /** Live tabs by default on Android 5+; classic (one loaded page) on older phones. */
    static boolean isLiveTabsMode(android.content.Context context) {
        String mode = context.getSharedPreferences("settingsPrefs", MODE_PRIVATE)
                .getString("tabMode", "");
        if (mode.isEmpty()) {
            return Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP;
        }
        return "live".equals(mode);
    }

    static boolean isLiteMode(android.content.Context context) {
        return liteLevel(context) > LITE_OFF;
    }

    /**
     * 0 = off, 1 = Lite, 2 = More lite (everyday), 3 = Extra lite. Older installs stored an
     * on/off "liteMode" flag, which maps to Lite / off.
     */
    static int liteLevel(android.content.Context context) {
        SharedPreferences prefs = context.getSharedPreferences("settingsPrefs", MODE_PRIVATE);
        if (prefs.contains("liteLevel")) {
            return prefs.getInt("liteLevel", LITE_OFF);
        }
        if (prefs.contains("liteMode")) {
            return prefs.getBoolean("liteMode", false) ? LITE : LITE_OFF;
        }
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP ? MORE_LITE : LITE_OFF;
    }

    /** More/Extra lite always block ads and trackers; otherwise the setting decides. */
    static boolean isAdBlockingOn(android.content.Context context) {
        return liteLevel(context) >= MORE_LITE || context.getSharedPreferences("settingsPrefs",
                MODE_PRIVATE).getBoolean("blockAds", false);
    }

    private static String userPref(String name, String value) {
        return "user_pref(\"" + name + "\", " + value + ");\n";
    }

    static final String UBLOCK_ID = "uBlock0@raymondhill.net";

    /**
     * Optional ad blocking with uBlock Origin from addons.mozilla.org (signed by Mozilla).
     * Ads and their scripts are the main cause of scroll lag on many streaming sites.
     */
    private void applyAdBlocker() {
        final boolean blockAds = isAdBlockingOn(this);
        // Gecko's own block lists (Mozilla / Disconnect): ad, analytics, social, cryptomining
        // and fingerprinting hosts. Works everywhere, including Android 4.4. CONTENT is left
        // out on purpose: it can block embedded video players.
        sGeckoRuntime.getSettings().getContentBlocking().setAntiTracking(blockAds
                ? org.mozilla.geckoview.ContentBlocking.AntiTracking.AD
                        | org.mozilla.geckoview.ContentBlocking.AntiTracking.ANALYTIC
                        | org.mozilla.geckoview.ContentBlocking.AntiTracking.SOCIAL
                        | org.mozilla.geckoview.ContentBlocking.AntiTracking.CRYPTOMINING
                        | org.mozilla.geckoview.ContentBlocking.AntiTracking.FINGERPRINTING
                : org.mozilla.geckoview.ContentBlocking.AntiTracking.DEFAULT);
        if (getSharedPreferences("settingsPrefs", MODE_PRIVATE)
                .getBoolean("blockThirdPartyCookies", false)) {
            sGeckoRuntime.getSettings().getContentBlocking().setCookieBehavior(
                    org.mozilla.geckoview.ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY);
        }
        // uBlock Origin on top; too heavy for the phones that still run Android 4.
        final boolean wanted = blockAds && Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP;
        final SharedPreferences data = getSharedPreferences("dataPrefs", MODE_PRIVATE);
        final org.mozilla.geckoview.WebExtensionController controller =
                sGeckoRuntime.getWebExtensionController();
        controller.list().accept(extensions -> {
            org.mozilla.geckoview.WebExtension installed = null;
            if (extensions != null) {
                for (org.mozilla.geckoview.WebExtension extension : extensions) {
                    if (UBLOCK_ID.equals(extension.id)) {
                        installed = extension;
                    }
                }
            }
            if (wanted && installed == null) {
                downloadAdBlocker(file -> {
                    if (file == null) {
                        Toast.makeText(this, R.string.ad_blocker_failed, Toast.LENGTH_LONG).show();
                        return;
                    }
                    controller.install(Uri.fromFile(file).toString()).accept(extension -> {
                            file.delete();
                            data.edit().putBoolean("ublockAuto", true).apply();
                            controller.setAllowedInPrivateBrowsing(extension, true)
                                    .accept(ignored -> this.extensions.refresh(null));
                            Toast.makeText(this, R.string.ad_blocker_installed,
                                    Toast.LENGTH_SHORT).show();
                        },
                        error -> {
                            file.delete();
                            Log.w("GeckoBrowser", "Ad blocker install failed", error);
                            Toast.makeText(this, R.string.ad_blocker_failed,
                                    Toast.LENGTH_LONG).show();
                        });
                });
            } else if (!wanted && installed != null && data.getBoolean("ublockAuto", false)) {
                // Only the copy this setting installed, not one the user added.
                data.edit().remove("ublockAuto").apply();
                controller.uninstall(installed).accept(ignored -> this.extensions.refresh(null));
            }
        });
    }

    /** Plain callback: Consumer and friends only exist from Android 7. */
    private interface FileCallback {
        void accept(File file);
    }

    /** Fetches uBlock Origin from addons.mozilla.org; null when that fails. */
    private void downloadAdBlocker(final FileCallback done) {
        final File target = new File(getCacheDir(), "ublock-origin.xpi");
        final Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            File ready = null;
            try {
                ready = ExtensionPackage.download(sGeckoRuntime, UBLOCK_ID, target);
            } catch (java.io.IOException e) {
                Log.w("GeckoBrowser", "Ad blocker not downloaded", e);
            }
            final File file = ready;
            main.post(() -> done.accept(file));
        }).start();
    }

    private static final String OLED_ID = "oled@geckobrowser";

    /** OLED theme: turn near-black page backgrounds into pure black. */
    private void applyOledPages() {
        final org.mozilla.geckoview.WebExtensionController controller =
                sGeckoRuntime.getWebExtensionController();
        if (UiTheme.OLED.equals(UiTheme.currentName(this))) {
            controller.ensureBuiltIn("resource://android/assets/oled/", OLED_ID)
                    .accept(extension -> Log.d("GeckoBrowser", "OLED page darkening active"),
                            error -> Log.w("GeckoBrowser", "OLED page darkening failed", error));
        } else {
            controller.list().accept(extensions -> {
                if (extensions == null) {
                    return;
                }
                for (org.mozilla.geckoview.WebExtension extension : extensions) {
                    if (OLED_ID.equals(extension.id)) {
                        controller.uninstall(extension);
                    }
                }
            });
        }
    }

    private static final String YT_LOW_ID = "ytlow@geckobrowser";

    /** Optional: force the smallest YouTube thumbnails (default.jpg) to save data. */
    private void applyYouTubeThumbnails() {
        final org.mozilla.geckoview.WebExtensionController controller =
                sGeckoRuntime.getWebExtensionController();
        boolean wanted = getSharedPreferences("settingsPrefs", MODE_PRIVATE)
                .getBoolean("ytLowThumbs", false);
        if (wanted) {
            controller.ensureBuiltIn("resource://android/assets/ytlow/", YT_LOW_ID)
                    .accept(extension -> Log.d("GeckoBrowser", "YouTube thumbnail saver active"),
                            error -> Log.w("GeckoBrowser", "YouTube thumbnail saver failed", error));
        } else {
            controller.list().accept(extensions -> {
                if (extensions == null) {
                    return;
                }
                for (org.mozilla.geckoview.WebExtension extension : extensions) {
                    if (YT_LOW_ID.equals(extension.id)) {
                        controller.uninstall(extension);
                    }
                }
            });
        }
    }

    /* ---------------- Password manager ---------------- */

    /** Offer to save / fill in passwords; on unless switched off in settings. */
    static boolean isPasswordSavingOn(android.content.Context context) {
        return context.getSharedPreferences("settingsPrefs", MODE_PRIVATE)
                .getBoolean("savePasswords", true);
    }

    /** Sites whose "unlock to fill in?" question was declined in this run. */
    private static final java.util.Set<String> passwordPromptDeclined = new java.util.HashSet<>();

    private static org.mozilla.geckoview.Autocomplete.LoginEntry[] toEntries(
            java.util.List<PasswordVault.Login> logins) {
        org.mozilla.geckoview.Autocomplete.LoginEntry[] out =
                new org.mozilla.geckoview.Autocomplete.LoginEntry[logins.size()];
        for (int i = 0; i < out.length; i++) {
            PasswordVault.Login l = logins.get(i);
            out[i] = new org.mozilla.geckoview.Autocomplete.LoginEntry.Builder()
                    .guid(l.guid).origin(l.origin).formActionOrigin(l.formActionOrigin)
                    .httpRealm(l.httpRealm).username(l.username).password(l.password).build();
        }
        return out;
    }

    /** Gecko asks here for saved logins (to fill forms) and hands over logins to save. */
    private class PasswordStorage implements org.mozilla.geckoview.Autocomplete.StorageDelegate {
        @Override
        public GeckoResult<org.mozilla.geckoview.Autocomplete.LoginEntry[]> onLoginFetch(
                final String domain) {
            final org.mozilla.geckoview.Autocomplete.LoginEntry[] none =
                    new org.mozilla.geckoview.Autocomplete.LoginEntry[0];
            if (!PasswordVault.exists(MainActivity.this)) {
                return GeckoResult.fromValue(none);
            }
            java.util.List<PasswordVault.Login> logins =
                    PasswordVault.forFilling(MainActivity.this, domain);
            if (logins != null) {
                return GeckoResult.fromValue(toEntries(logins));
            }
            // Only for passwords saved by 0.7.0: unlocking once makes the copy for filling in.
            if (domain == null || passwordPromptDeclined.contains(domain)
                    || !PasswordVault.mightHaveLogin(MainActivity.this, domain)) {
                return GeckoResult.fromValue(none);
            }
            // Something is saved for this site: offer to unlock and fill it in.
            final GeckoResult<org.mozilla.geckoview.Autocomplete.LoginEntry[]> result =
                    new GeckoResult<>();
            PasswordUi.ensureUnlocked(MainActivity.this,
                    getString(R.string.pw_unlock_for_site, domain),
                    () -> result.complete(toEntries(PasswordVault.forDomain(domain))),
                    () -> {
                        passwordPromptDeclined.add(domain);
                        result.complete(none);
                    });
            return result;
        }

        @Override
        public GeckoResult<org.mozilla.geckoview.Autocomplete.LoginEntry[]> onLoginFetch() {
            return GeckoResult.fromValue(toEntries(PasswordVault.all()));
        }

        @Override
        public void onLoginSave(org.mozilla.geckoview.Autocomplete.LoginEntry entry) {
            if (!PasswordVault.isUnlocked()) {
                return;
            }
            PasswordVault.Login login = new PasswordVault.Login();
            login.guid = entry.guid;
            login.origin = entry.origin;
            login.formActionOrigin = entry.formActionOrigin;
            login.httpRealm = entry.httpRealm;
            login.username = entry.username == null ? "" : entry.username;
            login.password = entry.password == null ? "" : entry.password;
            try {
                PasswordVault.put(MainActivity.this, login);
            } catch (Exception e) {
                Log.w("GeckoBrowser", "Saving a password failed", e);
                Toast.makeText(MainActivity.this, R.string.pw_error, Toast.LENGTH_LONG).show();
            }
        }
    }

    // ---- Choosing files ----------------------------------------------------------------

    private static final int FILE_PROMPT_REQUEST = 1046;
    private static final int EXTENSION_FILE_REQUEST = 1047;
    private GeckoSession.PromptDelegate.FilePrompt filePrompt;
    private GeckoResult<GeckoSession.PromptDelegate.PromptResponse> filePromptResult;

    /** A page's "choose file" field. */
    private GeckoResult<GeckoSession.PromptDelegate.PromptResponse> askForFiles(
            GeckoSession.PromptDelegate.FilePrompt prompt) {
        dismissFilePrompt();
        try {
            startActivityForResult(FileUploads.picker(prompt), FILE_PROMPT_REQUEST);
        } catch (android.content.ActivityNotFoundException e) {
            Toast.makeText(this, R.string.file_no_app, Toast.LENGTH_LONG).show();
            return GeckoResult.fromValue(prompt.dismiss());
        }
        filePrompt = prompt;
        filePromptResult = new GeckoResult<>();
        return filePromptResult;
    }

    private void dismissFilePrompt() {
        if (filePrompt != null) {
            filePromptResult.complete(filePrompt.dismiss());
            filePrompt = null;
            filePromptResult = null;
        }
    }

    void pickExtensionFile() {
        try {
            // Few apps know the .xpi type, so any file can be chosen.
            startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), EXTENSION_FILE_REQUEST);
        } catch (android.content.ActivityNotFoundException e) {
            Toast.makeText(this, R.string.file_no_app, Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        java.util.List<Uri> chosen = result == RESULT_OK ? FileUploads.chosen(data)
                : new ArrayList<Uri>();
        if (request == EXTENSION_FILE_REQUEST && !chosen.isEmpty()) {
            extensions.installFromFile(chosen.get(0));
        } else if (request == FILE_PROMPT_REQUEST && filePrompt != null) {
            if (chosen.isEmpty()) {
                dismissFilePrompt();
                return;
            }
            final GeckoSession.PromptDelegate.FilePrompt prompt = filePrompt;
            final GeckoResult<GeckoSession.PromptDelegate.PromptResponse> answer = filePromptResult;
            filePrompt = null;
            filePromptResult = null;
            boolean multiple = prompt.type
                    == GeckoSession.PromptDelegate.FilePrompt.Type.MULTIPLE;
            FileUploads.copy(this, multiple ? chosen : chosen.subList(0, 1), copies -> {
                if (copies == null) {
                    Toast.makeText(this, R.string.file_unreadable, Toast.LENGTH_LONG).show();
                    answer.complete(prompt.dismiss());
                } else {
                    answer.complete(multiple ? prompt.confirm(this, copies)
                            : prompt.confirm(this, copies[0]));
                }
            });
        }
    }

    private static String loginHost(String origin) {
        String host = origin == null ? null : Uri.parse(origin).getHost();
        return host == null ? (origin == null ? "" : origin) : host;
    }

    /** "Save password?" after a login form was sent. */
    private GeckoResult<GeckoSession.PromptDelegate.PromptResponse> askSaveLogin(
            final GeckoSession.PromptDelegate.AutocompleteRequest<
                    org.mozilla.geckoview.Autocomplete.LoginSaveOption> request) {
        final GeckoResult<GeckoSession.PromptDelegate.PromptResponse> result = new GeckoResult<>();
        if (request.options.length == 0) {
            result.complete(request.dismiss());
            return result;
        }
        final org.mozilla.geckoview.Autocomplete.LoginSaveOption option = request.options[0];
        org.mozilla.geckoview.Autocomplete.LoginEntry entry = option.value;
        boolean update = entry.guid != null && !entry.guid.isEmpty();
        String user = entry.username == null || entry.username.isEmpty()
                ? getString(R.string.pw_no_username) : entry.username;
        final boolean[] answered = {false};
        AlertDialog dialog = new AlertDialog.Builder(this, dialogTheme())
                .setTitle(update ? R.string.pw_update_title : R.string.pw_save_title)
                .setMessage(getString(R.string.pw_save_text, user, loginHost(entry.origin)))
                .setPositiveButton(R.string.pw_save, (d, w) -> {
                    answered[0] = true;
                    PasswordUi.ensureUnlocked(this, null,
                            () -> result.complete(request.confirm(option)),
                            () -> result.complete(request.dismiss()));
                })
                .setNegativeButton(R.string.pw_not_now, null)
                .create();
        dialog.setOnDismissListener(d -> {
                    if (!answered[0]) {
                        result.complete(request.dismiss());
                    }
                }); // the builder has it only from Android 4.2
        dialog.show();
        return result;
    }

    /** Several saved logins for a form: let the user pick one. */
    private GeckoResult<GeckoSession.PromptDelegate.PromptResponse> askSelectLogin(
            final GeckoSession.PromptDelegate.AutocompleteRequest<
                    org.mozilla.geckoview.Autocomplete.LoginSelectOption> request) {
        final GeckoResult<GeckoSession.PromptDelegate.PromptResponse> result = new GeckoResult<>();
        if (request.options.length == 0) {
            result.complete(request.dismiss());
            return result;
        }
        String[] names = new String[request.options.length];
        for (int i = 0; i < names.length; i++) {
            String u = request.options[i].value.username;
            names[i] = u == null || u.isEmpty() ? getString(R.string.pw_no_username) : u;
        }
        final boolean[] answered = {false};
        AlertDialog dialog = new AlertDialog.Builder(this, dialogTheme())
                .setTitle(R.string.pw_select_title)
                .setItems(names, (d, which) -> {
                    answered[0] = true;
                    result.complete(request.confirm(request.options[which]));
                })
                .create();
        dialog.setOnDismissListener(d -> {
                    if (!answered[0]) {
                        result.complete(request.dismiss());
                    }
                }); // the builder has it only from Android 4.2
        dialog.show();
        return result;
    }

    private static final String PLAYER_ID = "player@geckobrowser";

    static GeckoRuntime runtime() {
        return sGeckoRuntime;
    }

    /* ---------------- Site rules ---------------- */

    private static final String RULES_ID = "rules@geckobrowser";
    private static org.mozilla.geckoview.WebExtension.Port sRulesPort;
    /**
     * Page loads waiting for the rules engine on the first start of this app version; null when
     * nothing has to wait. Later starts need no waiting here: the engine remembers the blocking
     * listeners of installed extensions and holds requests until their background page runs.
     */
    private static java.util.List<Runnable> sLoadsWaiting = new ArrayList<>();

    /** The engine that stops blocked files before they are requested (assets/webrules). */
    private void applySiteRules() {
        final android.content.Context context = getApplicationContext();
        final SharedPreferences data = getSharedPreferences("dataPrefs", MODE_PRIVATE);
        if (data.getInt("rulesInstalledBy", 0) == BuildConfig.VERSION_CODE) {
            releaseWaitingLoads();
        }
        sGeckoRuntime.getWebExtensionController()
                .ensureBuiltIn("resource://android/assets/webrules/", RULES_ID)
                .accept(extension -> {
                    data.edit().putInt("rulesInstalledBy", BuildConfig.VERSION_CODE).apply();
                    extension.setMessageDelegate(new org.mozilla.geckoview.WebExtension.MessageDelegate() {
                        @Override
                        public void onConnect(org.mozilla.geckoview.WebExtension.Port port) {
                            sRulesPort = port;
                            sendSiteRules(context);
                        }
                    }, "browser");
                    releaseWaitingLoads();
                }, error -> {
                    Log.w("GeckoBrowser", "Site rules engine failed", error);
                    releaseWaitingLoads();
                });
        new Handler(Looper.getMainLooper()).postDelayed(MainActivity::releaseWaitingLoads, 5000);
    }

    private static void releaseWaitingLoads() {
        java.util.List<Runnable> waiting = sLoadsWaiting;
        sLoadsWaiting = null;
        if (waiting != null) {
            for (Runnable load : waiting) {
                load.run();
            }
        }
    }

    static void sendSiteRules(android.content.Context context) {
        if (sRulesPort == null) {
            return;
        }
        try {
            sRulesPort.postMessage(SiteRules.config(context));
        } catch (JSONException e) {
            Log.w("GeckoBrowser", "Site rules not sent", e);
        }
    }

    /* ---------------- Videos in the native player ---------------- */

    private static org.mozilla.geckoview.WebExtension sPlayerExtension;
    private static final long PLAYER_BUTTON_MS = 7000;
    private TextView playerButton;
    private org.mozilla.geckoview.WebExtension.Port videoPort;
    private boolean videoPlaying;
    private final Handler playerButtonHandler = new Handler(Looper.getMainLooper());

    private void listenForVideos(final GeckoSession session) {
        if (session == null || sPlayerExtension == null) {
            return;
        }
        session.getWebExtensionController().setMessageDelegate(sPlayerExtension,
                new org.mozilla.geckoview.WebExtension.MessageDelegate() {
            @Override
            public void onConnect(org.mozilla.geckoview.WebExtension.Port port) {
                port.setDelegate(new org.mozilla.geckoview.WebExtension.PortDelegate() {
                    @Override
                    public void onPortMessage(Object message,
                            org.mozilla.geckoview.WebExtension.Port from) {
                        if (session != mGeckoSession || !(message instanceof JSONObject)) {
                            return;
                        }
                        JSONObject video = (JSONObject) message;
                        if ("playing".equals(video.optString("type"))) {
                            videoPort = from;
                            videoPlaying = true;
                            showPlayerButton();
                        } else if ("stopped".equals(video.optString("type"))) {
                            if (from == videoPort) {
                                videoPlaying = false; // the button stays for its 7 seconds
                            }
                        } else if ("open".equals(video.optString("type"))) {
                            openInPlayer(video);
                        }
                    }

                    @Override
                    public void onDisconnect(org.mozilla.geckoview.WebExtension.Port from) {
                        if (from == videoPort) {
                            videoPlaying = false;
                            hidePlayerButton();
                        }
                    }
                });
            }
        }, "browser");
    }

    /** While a video plays, touching the screen brings the button back. */
    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent event) {
        if (videoPlaying && event.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) {
            showPlayerButton();
        }
        return super.dispatchTouchEvent(event);
    }

    private void showPlayerButton() {
        if (playerButton == null) {
            playerButton = new TextView(this);
            playerButton.setText(R.string.player_button);
            playerButton.setTextColor(Color.WHITE);
            playerButton.setTextSize(16);
            playerButton.setPadding(dp(16), dp(10), dp(16), dp(10));
            playerButton.setBackgroundDrawable(glossy(0xFF3A3A3C, 0xFF1C1C1E, 0xFF636366));
            playerButton.setOnClickListener(view -> {
                hidePlayerButton();
                if (videoPort != null) {
                    try {
                        // The page pauses its video and answers with the addresses.
                        videoPort.postMessage(new JSONObject().put("type", "open"));
                    } catch (JSONException ignored) {
                        // constant keys
                    }
                }
            });
            RelativeLayout.LayoutParams lp = new RelativeLayout.LayoutParams(
                    RelativeLayout.LayoutParams.WRAP_CONTENT, RelativeLayout.LayoutParams.WRAP_CONTENT);
            lp.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
            lp.addRule(RelativeLayout.ALIGN_PARENT_RIGHT);
            lp.setMargins(0, 0, dp(14), dp(18));
            ((RelativeLayout) findViewById(R.id.mainRelativeLayout)).addView(playerButton, lp);
        }
        playerButton.setVisibility(View.VISIBLE);
        playerButtonHandler.removeCallbacksAndMessages(null);
        playerButtonHandler.postDelayed(this::hidePlayerButton, PLAYER_BUTTON_MS);
    }

    private TextView installButton;

    /** On an add-on's page at addons.mozilla.org: a button that installs it here. */
    private void updateInstallButton() {
        final String slug = ExtensionPackage.slugOf(currentPageUrl);
        if (slug == null) {
            if (installButton != null) {
                installButton.setVisibility(View.GONE);
            }
            return;
        }
        if (installButton == null) {
            installButton = new TextView(this);
            installButton.setText(R.string.ext_install_button);
            installButton.setTextColor(Color.WHITE);
            installButton.setTextSize(16);
            installButton.setPadding(dp(16), dp(10), dp(16), dp(10));
            installButton.setBackgroundDrawable(glossy(0xFF3A7BD5, 0xFF2459A8, 0xFF1C4685));
            RelativeLayout.LayoutParams lp = new RelativeLayout.LayoutParams(
                    RelativeLayout.LayoutParams.WRAP_CONTENT, RelativeLayout.LayoutParams.WRAP_CONTENT);
            lp.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
            lp.addRule(RelativeLayout.CENTER_HORIZONTAL);
            lp.setMargins(0, 0, 0, dp(18));
            // Below the menu and the tab list, which come to the front when they open.
            ((RelativeLayout) findViewById(R.id.mainRelativeLayout)).addView(installButton, lp);
        }
        installButton.setOnClickListener(view -> extensions.installFromSite(slug));
        installButton.setVisibility(View.VISIBLE);
    }

    private void hidePlayerButton() {
        playerButtonHandler.removeCallbacksAndMessages(null);
        if (playerButton != null) {
            playerButton.setVisibility(View.GONE);
        }
    }

    private void openInPlayer(JSONObject video) {
        ArrayList<String> urls = new ArrayList<>();
        JSONArray list;
        try {
            list = new JSONArray(video.optString("urls"));
        } catch (JSONException e) {
            list = new JSONArray();
        }
        for (int i = 0; i < list.length(); i++) {
            String url = list.optString(i);
            if (url.startsWith("http://") || url.startsWith("https://")) {
                urls.add(url);
            }
        }
        if (urls.isEmpty()) {
            Toast.makeText(this, R.string.player_no_address, Toast.LENGTH_LONG).show();
            return;
        }
        if (pageFullScreen) {
            mGeckoSession.exitFullScreen();
        }
        startActivity(PlayerActivity.intent(this, urls, video.optString("page"),
                video.optString("title"), video.optInt("position"), isPrivateMode()));
    }

    /* ---------------- Page process crashes ---------------- */

    private static final long CRASH_WINDOW_MS = 60 * 1000L;
    private final ArrayList<Long> recentCrashes = new ArrayList<>();
    private boolean reopenOnResume;
    private boolean resumed;

    /**
     * Android killed the page's process (low memory) or it crashed. Without this the tab
     * stays blank for good. Reloads the page, unless it keeps happening.
     */
    private void onPageProcessGone(GeckoSession session) {
        tabState(session).loading = false;
        if (session != mGeckoSession) {
            return; // background tabs reload when they are opened again
        }
        if (resumed) {
            reopenCurrentPage();
        } else {
            reopenOnResume = true;
        }
    }

    private void reopenCurrentPage() {
        reopenOnResume = false;
        if (mGeckoSession == null) {
            return;
        }
        String url = tabState(mGeckoSession).url;
        // A new session: reopening the old one leaves it without a display.
        GeckoSession gone = mGeckoSession;
        GeckoSession fresh = new GeckoSession(settingsBuilder.build());
        configureSession(fresh);
        fresh.open(sGeckoRuntime);
        mGeckoView.releaseSession();
        gone.close();
        tabStates.remove(gone);
        int slot = tabSessions.indexOf(gone);
        if (slot >= 0) {
            tabSessions.set(slot, fresh);
        }
        mGeckoSession = fresh;
        sRetainedSession = fresh;
        pageFullScreen = false;
        setBrowserFullScreen(isAlwaysFullScreen());
        mGeckoView.setSession(fresh);
        markActiveTab(fresh);
        canGoBack = false;
        canGoForward = false;
        updateNavButtons();
        long now = SystemClock.elapsedRealtime();
        while (!recentCrashes.isEmpty() && now - recentCrashes.get(0) > CRASH_WINDOW_MS) {
            recentCrashes.remove(0);
        }
        recentCrashes.add(now);
        if (recentCrashes.size() > 2) {
            mGeckoSession.loadUri(ErrorPages.buildCrashed(this, url));
        } else {
            commitURL(url == null || url.startsWith("data:") ? "" : url);
        }
    }

    /** Low memory: give up pages of background tabs before Android kills the browser. */
    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (!liveTabs || (level != TRIM_MEMORY_RUNNING_CRITICAL && level < TRIM_MEMORY_MODERATE)) {
            return;
        }
        closeNormalSessions();
        for (int i = 0; i < tabSessions.size(); i++) {
            GeckoSession tab = tabSessions.get(i);
            if (tab != null && tab != mGeckoSession && tab.isOpen()) {
                tab.close();
                tabStates.remove(tab);
                tabSessions.set(i, null);
            }
        }
    }

    /** Built-in video player button; on unless switched off in settings. */
    static boolean isVideoPlayerOn(android.content.Context context) {
        return context.getSharedPreferences("settingsPrefs", MODE_PRIVATE)
                .getBoolean("videoPlayer", true);
    }

    private void applyVideoPlayer() {
        final org.mozilla.geckoview.WebExtensionController controller =
                sGeckoRuntime.getWebExtensionController();
        if (isVideoPlayerOn(this)) {
            controller.ensureBuiltIn("resource://android/assets/player/", PLAYER_ID)
                    .accept(extension -> {
                        sPlayerExtension = extension;
                        MainActivity activity = sActiveInstance;
                        if (activity != null) {
                            activity.listenForVideos(activity.mGeckoSession);
                            for (GeckoSession session : activity.tabSessions) {
                                activity.listenForVideos(session);
                            }
                        }
                    }, error -> Log.w("GeckoBrowser", "Video finder failed", error));
        } else {
            controller.list().accept(extensions -> {
                if (extensions == null) {
                    return;
                }
                for (org.mozilla.geckoview.WebExtension extension : extensions) {
                    if (PLAYER_ID.equals(extension.id)) {
                        controller.uninstall(extension);
                    }
                }
            });
        }
    }

    /* ---------------- Parental control ---------------- */

    private static final java.util.concurrent.ExecutorService parentalExecutor =
            java.util.concurrent.Executors.newCachedThreadPool();
    private View blockedOverlay;
    private GeckoSession blockedSession;

    /** Top-level loads: ask the family filter first when parental control is on. */
    private GeckoResult<org.mozilla.geckoview.AllowOrDeny> parentalCheck(
            final GeckoSession session, final String uri) {
        if (session == blockedSession) {
            hideBlockedPage();
        }
        if (!ParentalControl.isEnabled(this)) {
            return GeckoResult.allow();
        }
        final String host = ParentalControl.hostToCheck(uri);
        if (host == null || ParentalControl.isAllowedByParent(this, host)) {
            return GeckoResult.allow();
        }
        final GeckoResult<org.mozilla.geckoview.AllowOrDeny> result = new GeckoResult<>();
        final Handler main = new Handler(Looper.getMainLooper());
        parentalExecutor.execute(() -> {
            final boolean blocked = ParentalControl.isBlocked(host);
            main.post(() -> {
                if (blocked) {
                    result.complete(org.mozilla.geckoview.AllowOrDeny.DENY);
                    showBlockedPage(session, uri, host);
                } else {
                    result.complete(org.mozilla.geckoview.AllowOrDeny.ALLOW);
                }
            });
        });
        return result;
    }

    private boolean isBlockedPageVisible() {
        return blockedOverlay != null && blockedOverlay.getParent() != null;
    }

    private void hideBlockedPage() {
        if (blockedOverlay != null && blockedOverlay.getParent() != null) {
            ((android.view.ViewGroup) blockedOverlay.getParent()).removeView(blockedOverlay);
        }
        blockedOverlay = null;
        blockedSession = null;
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    /** Glossy 2013-style button background (normal and pressed). */
    private android.graphics.drawable.Drawable glossy(int top, int bottom, int border) {
        android.graphics.drawable.GradientDrawable normal = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {top, bottom});
        normal.setCornerRadius(dp(6));
        normal.setStroke(dp(1), border);
        android.graphics.drawable.GradientDrawable pressed = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {bottom, bottom});
        pressed.setCornerRadius(dp(6));
        pressed.setStroke(dp(1), border);
        android.graphics.drawable.StateListDrawable states =
                new android.graphics.drawable.StateListDrawable();
        states.addState(new int[] {android.R.attr.state_pressed}, pressed);
        states.addState(new int[0], normal);
        return states;
    }

    private TextView blockedButton(int text, int top, int bottom, int border, int textColor) {
        TextView button = new TextView(this);
        button.setText(text);
        button.setTextColor(textColor);
        button.setTextSize(17);
        button.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(12), dp(13), dp(12), dp(13));
        button.setClickable(true);
        button.setBackgroundDrawable(glossy(top, bottom, border));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        button.setLayoutParams(lp);
        return button;
    }

    /** "This page may not be suitable for children" screen over the page area. */
    private void showBlockedPage(final GeckoSession session, final String uri, final String host) {
        if (session != mGeckoSession) {
            return;
        }
        hideBlockedPage();
        blockedSession = session;

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundDrawable(new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {0xFF8FD3F4, 0xFF84A9F5}));
        scroll.setClickable(true); // swallow touches meant for the page underneath

        FrameLayout center = new FrameLayout(this);
        center.setPadding(dp(18), dp(24), dp(18), dp(24));
        scroll.addView(center, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(22), dp(26), dp(22), dp(20));
        android.graphics.drawable.GradientDrawable cardBg = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {0xFFFFFFFF, 0xFFF3F6F9});
        cardBg.setCornerRadius(dp(10));
        cardBg.setStroke(dp(1), 0xFFB0C4DE);
        card.setBackgroundDrawable(cardBg);
        int cardWidth = Math.min(getResources().getDisplayMetrics().widthPixels - dp(36), dp(380));
        center.addView(card, new FrameLayout.LayoutParams(cardWidth,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        // Round glossy "!" badge.
        TextView badge = new TextView(this);
        badge.setText("!");
        badge.setTextColor(Color.WHITE);
        badge.setTextSize(44);
        badge.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        badge.setGravity(Gravity.CENTER);
        android.graphics.drawable.GradientDrawable badgeBg = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {0xFFFFC46B, 0xFFF57C00});
        badgeBg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        badgeBg.setStroke(dp(3), 0xFFFFFFFF);
        badge.setBackgroundDrawable(badgeBg);
        card.addView(badge, new LinearLayout.LayoutParams(dp(84), dp(84)));

        TextView title = new TextView(this);
        title.setText(R.string.blocked_title);
        title.setTextColor(0xFF263238);
        title.setTextSize(21);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, dp(16), 0, dp(6));
        card.addView(title);

        TextView site = new TextView(this);
        site.setText(host);
        site.setTextColor(0xFF1565C0);
        site.setTextSize(15);
        site.setGravity(Gravity.CENTER);
        site.setSingleLine(true);
        site.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        card.addView(site);

        TextView text = new TextView(this);
        text.setText(R.string.blocked_text);
        text.setTextColor(0xFF546E7A);
        text.setTextSize(15);
        text.setGravity(Gravity.CENTER);
        text.setPadding(0, dp(12), 0, dp(10));
        card.addView(text);

        TextView back = blockedButton(R.string.blocked_back,
                0xFF6CC3F7, 0xFF1E88E5, 0xFF1565C0, Color.WHITE);
        back.setOnClickListener(view -> blockedGoBack());
        card.addView(back);

        TextView pin = blockedButton(R.string.blocked_enter_pin,
                0xFFFFFFFF, 0xFFE3E8EC, 0xFFB0BEC5, 0xFF37474F);
        pin.setOnClickListener(view -> ParentalDialogs.askPin(this, () -> {
            String[] choices = {getString(R.string.allow_now), getString(R.string.allow_today),
                    getString(R.string.allow_always)};
            new AlertDialog.Builder(this, dialogTheme())
                    .setTitle(getString(R.string.allow_title, host))
                    .setItems(choices, (dialog, which) -> {
                        ParentalControl.allow(this, host,
                                which == 0 ? ParentalControl.ALLOW_NOW
                                        : which == 1 ? ParentalControl.ALLOW_TODAY
                                        : ParentalControl.ALLOW_ALWAYS);
                        hideBlockedPage();
                        session.loadUri(uri);
                    })
                    .setNegativeButton(R.string.dialog_cancel, null)
                    .show();
        }, null));
        card.addView(pin);

        RelativeLayout.LayoutParams lp = new RelativeLayout.LayoutParams(
                RelativeLayout.LayoutParams.MATCH_PARENT, RelativeLayout.LayoutParams.MATCH_PARENT);
        lp.addRule(RelativeLayout.BELOW, R.id.toolbarView);
        ((RelativeLayout) findViewById(R.id.mainRelativeLayout)).addView(scroll, lp);
        blockedOverlay = scroll;
        hideKeyboard(this);
    }

    /** "Go back": stay on the page that was open, or go home from an empty tab. */
    private void blockedGoBack() {
        GeckoSession session = blockedSession;
        hideBlockedPage();
        if (session != null && (currentPageUrl == null || currentPageUrl.isEmpty()
                || currentPageUrl.equals("about:blank"))) {
            session.loadUri(INITIAL_URL);
        }
    }

    /** Lite extensions per level, plus the id used before levels existed. */
    private static final String[] LITE_EXTENSION_IDS = {
            "lite@geckobrowser", "lite1@geckobrowser", "lite2@geckobrowser", "lite3@geckobrowser"
    };

    private void applyLiteExtension() {
        final org.mozilla.geckoview.WebExtensionController controller =
                sGeckoRuntime.getWebExtensionController();
        final int level = liteLevel(this);
        final String wanted = level > LITE_OFF ? "lite" + level + "@geckobrowser" : null;
        controller.list().accept(extensions -> {
            if (extensions != null) {
                for (org.mozilla.geckoview.WebExtension extension : extensions) {
                    if (java.util.Arrays.asList(LITE_EXTENSION_IDS).contains(extension.id)
                            && !extension.id.equals(wanted)) {
                        controller.uninstall(extension);
                    }
                }
            }
            if (wanted != null) {
                controller.ensureBuiltIn("resource://android/assets/lite" + level + "/", wanted)
                        .accept(extension -> Log.d("GeckoBrowser", "Lite extension active: " + wanted),
                                error -> Log.w("GeckoBrowser", "Lite extension failed", error));
            }
        });
    }

    private void writeGeckoUserPrefs(String prefs, java.util.Set<String> active,
            java.util.List<String> managed) {
        File mozillaDir = new File(getFilesDir(), "mozilla");
        File profilesIni = new File(mozillaDir, "profiles.ini");
        try {
            String profilePath = null;
            if (profilesIni.isFile()) {
                try (java.io.BufferedReader reader = new java.io.BufferedReader(
                        new java.io.FileReader(profilesIni))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        if (line.startsWith("Path=")) {
                            profilePath = line.substring(5).trim();
                            break;
                        }
                    }
                }
            }
            if (profilePath == null || profilePath.isEmpty()) {
                profilePath = "geckobrowser.default";
                if (!mozillaDir.isDirectory() && !mozillaDir.mkdirs()) {
                    return;
                }
                writeTextFile(profilesIni, "[Profile0]\nName=default\nIsRelative=1\nPath="
                        + profilePath + "\nDefault=1\n\n[General]\nStartWithLastProfile=1\nVersion=2\n");
            }
            File profileDir = new File(mozillaDir, profilePath);
            if (!profileDir.isDirectory() && !profileDir.mkdirs()) {
                return;
            }
            PageFont.apply(this, profileDir);
            File userJs = new File(profileDir, "user.js");
            if (!prefs.equals(readTextFile(userJs))) {
                writeTextFile(userJs, prefs);
            }
            // user.js values are copied into prefs.js; drop the lite prefs that are no
            // longer wanted so Gecko's own defaults apply again.
            File prefsJs = new File(profileDir, "prefs.js");
            String current = readTextFile(prefsJs);
            if (current != null) {
                StringBuilder kept = new StringBuilder();
                boolean changed = false;
                for (String line : current.split("\n", -1)) {
                    boolean drop = false;
                    for (String name : managed) {
                        if (!active.contains(name)
                                && line.startsWith("user_pref(\"" + name + "\",")) {
                            drop = true;
                            break;
                        }
                    }
                    if (drop) {
                        changed = true;
                    } else {
                        kept.append(line).append('\n');
                    }
                }
                if (changed) {
                    writeTextFile(prefsJs, kept.substring(0, Math.max(0, kept.length() - 1)));
                }
            }
        } catch (Exception e) {
            Log.w("GeckoBrowser", "Unable to write Gecko user prefs", e);
        }
    }

    private static String readTextFile(File file) {
        if (!file.isFile()) {
            return null;
        }
        StringBuilder text = new StringBuilder();
        try (java.io.InputStreamReader reader = new java.io.InputStreamReader(
                new java.io.FileInputStream(file), "UTF-8")) {
            char[] buffer = new char[2048];
            int read;
            while ((read = reader.read(buffer)) > 0) {
                text.append(buffer, 0, read);
            }
        } catch (java.io.IOException e) {
            return null;
        }
        return text.toString();
    }

    private static void writeTextFile(File file, String text) throws java.io.IOException {
        try (FileOutputStream output = new FileOutputStream(file)) {
            output.write(text.getBytes("UTF-8"));
        }
    }

    private void openGeckoSession() {
        if (sRetainedSession != null && sRetainedSession.isOpen()) {
            mGeckoSession = sRetainedSession;
        } else {
            mGeckoSession = new GeckoSession(settingsBuilder.build());
            sRetainedSession = mGeckoSession;
        }
        configureSession(mGeckoSession);

        if (!mGeckoSession.isOpen()) {
            mGeckoSession.open(sGeckoRuntime);
        }
        try {
            mGeckoView.setSession(mGeckoSession);
            markActiveTab(mGeckoSession);
        } catch (IllegalStateException e) {
            // Retained session still attached elsewhere: start with a fresh one.
            Log.w("GeckoBrowser", "Retained session unavailable", e);
            sRetainedSession = null;
            openGeckoSession();
            return;
        }
        if (sGeckoMediaSession != null && sGeckoMediaSession.isActive()) {
            geckoMediaSession = sGeckoMediaSession;
            androidMediaSession.setActive(true);
            publishMediaMetadata(null);
            publishMediaPlaybackState();
        }
    }

    /** Attaches all browser delegates; callbacks only touch the toolbar for the visible tab. */
    private void configureSession(final GeckoSession target) {
        target.setProgressDelegate(new createProgressDelegate());
        listenForVideos(target);
        if (extensions != null) {
            extensions.connect(target);
        }
        target.setContentDelegate(new GeckoSession.ContentDelegate() {
            @Override
            public void onFirstComposite(GeckoSession session) {
                PageDrawing.drawn(getApplicationContext());
                EngineCompat.codecsFine();
            }

            @Override
            public void onFullScreen(GeckoSession session, boolean fullScreen) {
                if (session == mGeckoSession) {
                    pageFullScreen = fullScreen;
                    setBrowserFullScreen(pageFullScreen || isAlwaysFullScreen());
                }
            }

            @Override
            public void onTitleChange(GeckoSession session, String title) {
                TabState state = tabState(session);
                state.title = title;
                if (!isPrivate(session)) {
                    HistoryStore.get(MainActivity.this).updateTitle(state.url, title);
                }
                if (session == mGeckoSession) {
                    currentPageTitle = title;
                }
            }

            @Override
            public void onCrash(GeckoSession session) {
                onPageProcessGone(session);
            }

            @Override
            public void onKill(GeckoSession session) {
                onPageProcessGone(session);
            }

            @Override
            public void onExternalResponse(GeckoSession session, WebResponse response) {
                enqueueDownload(response);
            }

            @Override
            public void onContextMenu(GeckoSession session, int screenX, int screenY,
                    ContextElement element) {
                if (session == mGeckoSession) {
                    showContextMenu(element);
                }
            }
        });
        target.setNavigationDelegate(new GeckoSession.NavigationDelegate() {
            @Override
            public void onCanGoBack(GeckoSession session, boolean value) {
                tabState(session).canGoBack = value;
                if (session == mGeckoSession) {
                    canGoBack = value;
                    updateNavButtons();
                }
            }

            @Override
            public void onCanGoForward(GeckoSession session, boolean value) {
                tabState(session).canGoForward = value;
                if (session == mGeckoSession) {
                    canGoForward = value;
                    updateNavButtons();
                }
            }

            @Override
            public GeckoResult<org.mozilla.geckoview.AllowOrDeny> onLoadRequest(
                    GeckoSession session, LoadRequest request) {
                if (session == mGeckoSession) {
                    videoPlaying = false;
                    hidePlayerButton();
                }
                if (request.uri.startsWith("about:support")
                        && Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) {
                    // The page tries the microphone; the sound system of Android 4 then
                    // crashes the whole browser.
                    Toast.makeText(MainActivity.this, R.string.page_unavailable,
                            Toast.LENGTH_LONG).show();
                    return GeckoResult.deny();
                }
                if (ExtensionPackage.isAddonDownload(request.uri)) {
                    String slug = ExtensionPackage.slugOf(tabState(session).url);
                    if (slug != null && session == mGeckoSession) {
                        extensions.installFromSite(slug);
                        return GeckoResult.deny();
                    }
                }
                if (sLoadsWaiting == null) {
                    return parentalCheck(session, request.uri);
                }
                // First start: hold the page until the rules engine can filter it.
                final GeckoResult<org.mozilla.geckoview.AllowOrDeny> result = new GeckoResult<>();
                sLoadsWaiting.add(() -> parentalCheck(session, request.uri).accept(
                        result::complete, result::completeExceptionally));
                return result;
            }

            /** A page instead of a blank screen when there is no connection etc. */
            @Override
            public GeckoResult<String> onLoadError(GeckoSession session, String uri,
                    org.mozilla.geckoview.WebRequestError error) {
                return GeckoResult.fromValue(ErrorPages.build(MainActivity.this, uri, error));
            }

            /** target="_blank" links and window.open(): without this nothing happens. */
            @Override
            public GeckoResult<GeckoSession> onNewSession(GeckoSession session, String uri) {
                return tabIndexOf(session) < 0 ? null : openNewWindow(uri);
            }

            @Override
            public void onLocationChange(GeckoSession session, String url,
                    java.util.List<GeckoSession.PermissionDelegate.ContentPermission> perms,
                    Boolean hasUserGesture) {
                // Fires for redirects and in-page navigation (history.pushState),
                // which onPageStart does not report.
                if (url == null || url.isEmpty()) {
                    return;
                }
                TabState state = tabState(session);
                boolean changed = !url.equals(state.url);
                state.url = url;
                int index = tabIndexOf(session);
                if (index >= 0 && tabURLs != null && index < tabURLs.length) {
                    tabURLs[index] = url;
                }
                if (session != mGeckoSession) {
                    if (changed && !state.loading) {
                        recordHistory(session, url);
                    }
                    return;
                }
                if (url.equals(currentPageUrl)) {
                    return;
                }
                currentPageUrl = url;
                updateBookmarkButton();
                if (!pageLoading) {
                    // In-page navigation (history.pushState); full loads are recorded on stop.
                    recordHistory(session, url);
                }
                if (!urlEditText.hasFocus()) {
                    urlEditText.setText(displayUrl(url));
                }
                if (!url.regionMatches(true, 0, "https://", 0, 8)) {
                    updateSslIndicator(url, null);
                }
            }
        });
        target.setPromptDelegate(new GeckoSession.PromptDelegate() {
            @Override
            public GeckoResult<PromptResponse> onFilePrompt(GeckoSession session,
                    FilePrompt prompt) {
                return askForFiles(prompt);
            }

            @Override
            public GeckoResult<PromptResponse> onChoicePrompt(GeckoSession session,
                    ChoicePrompt prompt) {
                return showChoicePrompt(prompt);
            }

            @Override
            public GeckoResult<PromptResponse> onAlertPrompt(GeckoSession session,
                    AlertPrompt prompt) {
                return new PagePrompts(MainActivity.this, dialogTheme()).alert(prompt);
            }

            @Override
            public GeckoResult<PromptResponse> onButtonPrompt(GeckoSession session,
                    ButtonPrompt prompt) {
                return new PagePrompts(MainActivity.this, dialogTheme()).confirm(prompt);
            }

            @Override
            public GeckoResult<PromptResponse> onTextPrompt(GeckoSession session,
                    TextPrompt prompt) {
                return new PagePrompts(MainActivity.this, dialogTheme()).text(prompt);
            }

            @Override
            public GeckoResult<PromptResponse> onAuthPrompt(GeckoSession session,
                    AuthPrompt prompt) {
                return new PagePrompts(MainActivity.this, dialogTheme()).login(prompt);
            }

            @Override
            public GeckoResult<PromptResponse> onBeforeUnloadPrompt(GeckoSession session,
                    BeforeUnloadPrompt prompt) {
                return new PagePrompts(MainActivity.this, dialogTheme()).leave(prompt);
            }

            @Override
            public GeckoResult<PromptResponse> onRepostConfirmPrompt(GeckoSession session,
                    RepostConfirmPrompt prompt) {
                return new PagePrompts(MainActivity.this, dialogTheme()).sendAgain(prompt);
            }

            @Override
            public GeckoResult<PromptResponse> onDateTimePrompt(GeckoSession session,
                    DateTimePrompt prompt) {
                return new PagePrompts(MainActivity.this, dialogTheme()).dateTime(prompt);
            }

            @Override
            public GeckoResult<PromptResponse> onColorPrompt(GeckoSession session,
                    ColorPrompt prompt) {
                return new PagePrompts(MainActivity.this, dialogTheme()).color(prompt);
            }

            @Override
            public GeckoResult<PromptResponse> onLoginSave(GeckoSession session,
                    AutocompleteRequest<org.mozilla.geckoview.Autocomplete.LoginSaveOption> request) {
                return askSaveLogin(request);
            }

            @Override
            public GeckoResult<PromptResponse> onLoginSelect(GeckoSession session,
                    AutocompleteRequest<org.mozilla.geckoview.Autocomplete.LoginSelectOption> request) {
                return askSelectLogin(request);
            }
        });
        target.setMediaSessionDelegate(new MediaSession.Delegate() {
            /** Landscape videos in full screen turn the screen sideways. */
            @Override
            public void onFullscreen(GeckoSession session, MediaSession mediaSession,
                    boolean enabled, MediaSession.ElementMetadata meta) {
                if (session != mGeckoSession) {
                    return;
                }
                if (enabled && meta != null && meta.width > meta.height) {
                    setRequestedOrientation(
                            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
                } else if (!enabled) {
                    setRequestedOrientation(
                            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
                }
            }

            @Override
            public void onActivated(GeckoSession session, MediaSession mediaSession) {
                geckoMediaSession = mediaSession;
                sGeckoMediaSession = mediaSession;
                mediaFeatures = MediaSession.Feature.PLAY | MediaSession.Feature.PAUSE
                        | MediaSession.Feature.STOP;
                mediaPlaybackState = PlaybackStateCompat.STATE_PAUSED;
                requestMusicAudioFocus();
                androidMediaSession.setActive(true);
                publishMediaPlaybackState();
                publishMediaMetadata(null);
                showMediaNotification();
            }

            @Override
            public void onDeactivated(GeckoSession session, MediaSession mediaSession) {
                if (geckoMediaSession == mediaSession) {
                    geckoMediaSession = null;
                    sGeckoMediaSession = null;
                    mediaFeatures = MediaSession.Feature.NONE;
                    mediaPlaybackState = PlaybackStateCompat.STATE_NONE;
                    androidMediaSession.setActive(false);
                    publishMediaPlaybackState();
                    dismissMediaNotification();
                    releaseMusicAudioFocus();
                }
            }

            @Override
            public void onMetadata(GeckoSession session, MediaSession mediaSession,
                    MediaSession.Metadata metadata) {
                mediaTitle = metadata.title;
                mediaArtist = metadata.artist;
                publishMediaMetadata(metadata);
                showMediaNotification();
            }

            @Override
            public void onFeatures(GeckoSession session, MediaSession mediaSession,
                    long features) {
                mediaFeatures = features;
                publishMediaPlaybackState();
            }

            @Override
            public void onPositionState(GeckoSession session, MediaSession mediaSession,
                    MediaSession.PositionState state) {
                mediaPositionMs = Math.max(0, Math.round(state.position * 1000));
                mediaDurationMs = Math.max(0, Math.round(state.duration * 1000));
                publishMediaMetadata(null);
                publishMediaPlaybackState();
                showMediaNotification();
            }

            @Override
            public void onPlay(GeckoSession session, MediaSession mediaSession) {
                if (!requestMusicAudioFocus()) {
                    mediaSession.pause();
                    return;
                }
                mediaPlaybackState = PlaybackStateCompat.STATE_PLAYING;
                publishMediaPlaybackState();
                showMediaNotification();
            }

            @Override
            public void onPause(GeckoSession session, MediaSession mediaSession) {
                mediaPlaybackState = PlaybackStateCompat.STATE_PAUSED;
                publishMediaPlaybackState();
                showMediaNotification();
            }

            @Override
            public void onStop(GeckoSession session, MediaSession mediaSession) {
                mediaPlaybackState = PlaybackStateCompat.STATE_STOPPED;
                publishMediaPlaybackState();
                showMediaNotification();
                releaseMusicAudioFocus();
            }
        });
        target.setScrollDelegate(new GeckoSession.ScrollDelegate() {
            @Override
            public void onScrollChanged(GeckoSession session, int scrollX, int scrollY) {
                if (session == mGeckoSession) {
                    onPageScrolled(scrollY);
                }
            }
        });
    }

    /**
     * Live tabs: hand Gecko a fresh (unopened) session so the page keeps its link to the
     * opener (window.opener, postMessage); it becomes a new tab. Classic mode has only one
     * loaded page, so the address simply opens in a new tab.
     */
    GeckoResult<GeckoSession> openNewWindow(String uri) {
        if (!liveTabs) {
            final String target = uri == null || uri.isEmpty() ? "about:blank" : uri;
            new Handler(Looper.getMainLooper()).post(() -> openInNewTab(target));
            return null;
        }
        ensureTabSessionSlots();
        GeckoSession created = new GeckoSession(settingsBuilder.build());
        configureSession(created);
        tabState(created).url = uri;
        ArrayList<String> updatedTabs = new ArrayList<>(Arrays.asList(tabURLs));
        updatedTabs.add(uri == null ? "about:blank" : uri);
        tabURLs = updatedTabs.toArray(new String[0]);
        tabSessions.add(created);
        refreshTabCount();
        showNewWindowWhenOpen(created, 0);
        return GeckoResult.fromValue(created);
    }

    /** Gecko opens the returned session itself; switch to it once that has happened. */
    private void showNewWindowWhenOpen(final GeckoSession created, final int attempt) {
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            int index = tabIndexOf(created);
            if (index < 0) {
                return; // closed meanwhile
            }
            if (created.isOpen() || attempt >= 40) {
                // After ~2 s without Gecko opening it, selectTab opens and loads it itself.
                captureCurrentTabPreview(null);
                selectTab(index);
            } else {
                showNewWindowWhenOpen(created, attempt + 1);
            }
        }, 50);
    }

    private static GeckoSession sActiveTab;

    /** Extensions ask for "the current tab"; Gecko has to be told which one that is. */
    private static void markActiveTab(GeckoSession session) {
        org.mozilla.geckoview.WebExtensionController controller =
                sGeckoRuntime.getWebExtensionController();
        if (sActiveTab != null && sActiveTab != session && sActiveTab.isOpen()) {
            controller.setTabActive(sActiveTab, false);
        }
        sActiveTab = session;
        controller.setTabActive(session, true);
    }

    ArrayList<GeckoSession> openSessions() {
        ArrayList<GeckoSession> sessions = new ArrayList<>();
        for (GeckoSession session : tabSessions) {
            if (session != null) {
                sessions.add(session);
            }
        }
        if (mGeckoSession != null && !sessions.contains(mGeckoSession)) {
            sessions.add(mGeckoSession);
        }
        return sessions;
    }

    /** For extensions; false when this is no open tab. */
    boolean closeTabOf(GeckoSession session) {
        final int index = tabIndexOf(session);
        if (index < 0) {
            return false;
        }
        new Handler(Looper.getMainLooper()).post(() -> {
            int now = tabIndexOf(session);
            if (now >= 0) {
                closeTab(now);
            }
        });
        return true;
    }

    private TabState tabState(GeckoSession session) {
        TabState state = tabStates.get(session);
        if (state == null) {
            state = new TabState();
            tabStates.put(session, state);
        }
        return state;
    }

    private int tabIndexOf(GeckoSession session) {
        if (!liveTabs) {
            return session == mGeckoSession ? activeTab : -1;
        }
        for (int i = 0; i < tabSessions.size(); i++) {
            if (tabSessions.get(i) == session) {
                return i;
            }
        }
        return -1;
    }

    private void updateNavButtons() {
        if (browserBackButton != null) {
            browserBackButton.setEnabled(canGoBack);
            browserBackButton.setAlpha(canGoBack ? 1f : 0.4f);
        }
        if (browserForwardButton != null) {
            browserForwardButton.setEnabled(canGoForward);
            browserForwardButton.setAlpha(canGoForward ? 1f : 0.4f);
        }
    }

    private void ensureTabSessionSlots() {
        while (tabSessions.size() < tabURLs.length) {
            tabSessions.add(null);
        }
        while (tabSessions.size() > tabURLs.length) {
            GeckoSession extra = tabSessions.remove(tabSessions.size() - 1);
            if (extra != null && extra != mGeckoSession) {
                extra.close();
                tabStates.remove(extra);
            }
        }
    }

    /**
     * Shows tab {@code index}. Classic mode reloads its address in the single session;
     * live mode swaps in that tab's own session, so its page stays exactly where it was.
     */
    private void selectTab(int index) {
        index = Math.max(0, Math.min(index, tabURLs.length - 1));
        activeTab = index;
        if (!liveTabs) {
            commitURL(tabURLs[index]);
            return;
        }
        ensureTabSessionSlots();
        GeckoSession target = tabSessions.get(index);
        boolean fresh = target == null || !target.isOpen();
        if (fresh) {
            target = new GeckoSession(settingsBuilder.build());
            configureSession(target);
            target.open(sGeckoRuntime);
            tabSessions.set(index, target);
        }
        if (target != mGeckoSession) {
            hideBlockedPage();
            videoPlaying = false;
            hidePlayerButton();
            if (pageFullScreen && mGeckoSession != null) {
                mGeckoSession.exitFullScreen();
                pageFullScreen = false;
            }
            if (browserFullScreen != isAlwaysFullScreen()) {
                setBrowserFullScreen(isAlwaysFullScreen());
            }
            mGeckoView.releaseSession();
            mGeckoSession = target;
            sRetainedSession = target;
            mGeckoView.setSession(target);
            markActiveTab(target);
        }
        restoreUiFromState(tabState(target));
        if (fresh) {
            commitURL(tabURLs[index]);
        }
    }

    private void restoreUiFromState(TabState state) {
        currentPageUrl = state.url;
        currentPageTitle = state.title;
        pageLoading = state.loading;
        canGoBack = state.canGoBack;
        canGoForward = state.canGoForward;
        updateNavButtons();
        if (!urlEditText.hasFocus()) {
            urlEditText.setText(displayUrl(state.url));
        }
        updateSslIndicator(state.url, state.security);
        applyPageProgress(state.loading ? state.progress : 100);
        updateBookmarkButton();
        showToolbarForAutoHide();
    }

    /** Long-press menu for images and links. */
    private void showContextMenu(final GeckoSession.ContentDelegate.ContextElement element) {
        final boolean isImage = element.type
                == GeckoSession.ContentDelegate.ContextElement.TYPE_IMAGE
                && element.srcUri != null;
        final String link = element.linkUri;
        if (!isImage && link == null) {
            return;
        }
        final ArrayList<String> labels = new ArrayList<>();
        final ArrayList<Runnable> actions = new ArrayList<>();
        if (link != null) {
            labels.add(getString(R.string.context_open_new_tab));
            actions.add(() -> openInNewTab(link));
            labels.add(getString(R.string.context_copy_link));
            actions.add(() -> copyToClipboard(link));
        }
        if (isImage) {
            labels.add(getString(R.string.context_save_image));
            actions.add(() -> downloadUrl(element.srcUri));
            labels.add(getString(R.string.context_copy_image));
            actions.add(() -> copyImageToClipboard(element.srcUri));
            labels.add(getString(R.string.context_open_image));
            actions.add(() -> openInNewTab(element.srcUri));
        }
        labels.add(getString(R.string.share_page));
        final String shareTarget = isImage && link == null ? element.srcUri : link;
        actions.add(() -> startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND)
                .setType("text/plain").putExtra(Intent.EXTRA_TEXT, shareTarget),
                getString(R.string.share_page))));
        String title = element.title != null && !element.title.isEmpty() ? element.title
                : element.altText != null && !element.altText.isEmpty() ? element.altText
                : isImage && link == null ? element.srcUri : link;
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle(title)
                .setItems(labels.toArray(new String[0]), (dialog, which) -> actions.get(which).run())
                .show();
    }

    @SuppressWarnings("deprecation")
    private void copyToClipboard(String text) {
        android.content.ClipboardManager clipboard =
                (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("link", text));
        Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show();
    }

    /**
     * Copies the picture itself: fetched through Gecko, cached in the app's cache and shared
     * via a content:// URI so other apps can paste it; the address is included as text too.
     */
    private void copyImageToClipboard(final String imageUrl) {
        if (webExecutor == null) {
            webExecutor = new org.mozilla.geckoview.GeckoWebExecutor(sGeckoRuntime);
        }
        final Handler main = new Handler(Looper.getMainLooper());
        webExecutor.fetch(new org.mozilla.geckoview.WebRequest.Builder(imageUrl)
                        .referrer(currentPageUrl).build())
                .accept(response -> new Thread(() -> {
                    Uri contentUri = null;
                    try {
                        File dir = new File(getCacheDir(), "clipboard");
                        dir.mkdirs();
                        String mime = response.headers.get("Content-Type");
                        String ext = mime == null ? null : android.webkit.MimeTypeMap.getSingleton()
                                .getExtensionFromMimeType(mime.split(";")[0].trim());
                        File file = new File(dir, "image." + (ext == null ? "png" : ext));
                        try (FileOutputStream out = new FileOutputStream(file)) {
                            byte[] buffer = new byte[32 * 1024];
                            int read;
                            while ((read = response.body.read(buffer)) > 0) {
                                out.write(buffer, 0, read);
                            }
                        }
                        response.body.close();
                        contentUri = androidx.core.content.FileProvider.getUriForFile(
                                MainActivity.this, getPackageName() + ".files", file);
                    } catch (Exception e) {
                        Log.w("GeckoBrowser", "Unable to copy image", e);
                    }
                    final Uri uri = contentUri;
                    main.post(() -> {
                        android.content.ClipboardManager clipboard =
                                (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                        if (uri != null) {
                            android.content.ClipData clip = android.content.ClipData.newUri(
                                    getContentResolver(), "image", uri);
                            clip.addItem(new android.content.ClipData.Item(imageUrl));
                            clipboard.setPrimaryClip(clip);
                        } else {
                            clipboard.setPrimaryClip(
                                    android.content.ClipData.newPlainText("image", imageUrl));
                        }
                        Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show();
                    });
                }).start(), error -> copyToClipboard(imageUrl));
    }

    /** Native list dialog for HTML &lt;select&gt; (single, multiple) and menus. */
    private GeckoResult<GeckoSession.PromptDelegate.PromptResponse> showChoicePrompt(
            GeckoSession.PromptDelegate.ChoicePrompt prompt) {
        final GeckoResult<GeckoSession.PromptDelegate.PromptResponse> result = new GeckoResult<>();
        final ArrayList<GeckoSession.PromptDelegate.ChoicePrompt.Choice> choices = new ArrayList<>();
        final ArrayList<Integer> depths = new ArrayList<>();
        flattenChoices(prompt.choices, 0, choices, depths);
        if (choices.isEmpty()) {
            result.complete(prompt.dismiss());
            return result;
        }
        final boolean multiple =
                prompt.type == GeckoSession.PromptDelegate.ChoicePrompt.Type.MULTIPLE;
        final boolean single =
                prompt.type == GeckoSession.PromptDelegate.ChoicePrompt.Type.SINGLE;
        final boolean[] done = {false};

        int rowLayout = multiple ? android.R.layout.simple_list_item_multiple_choice
                : single ? android.R.layout.simple_list_item_single_choice
                : android.R.layout.simple_list_item_1;
        ArrayAdapter<GeckoSession.PromptDelegate.ChoicePrompt.Choice> adapter =
                new ArrayAdapter<GeckoSession.PromptDelegate.ChoicePrompt.Choice>(
                        dialogContext(), rowLayout, choices) {
            @Override
            public boolean areAllItemsEnabled() {
                return false;
            }

            @Override
            public boolean isEnabled(int position) {
                GeckoSession.PromptDelegate.ChoicePrompt.Choice choice = getItem(position);
                return !choice.disabled && !choice.separator && choice.items == null;
            }

            @Override
            public int getViewTypeCount() {
                return 2;
            }

            @Override
            public int getItemViewType(int position) {
                GeckoSession.PromptDelegate.ChoicePrompt.Choice choice = getItem(position);
                return choice.items != null || choice.separator ? 1 : 0;
            }

            @Override
            public View getView(int position, View convertView, android.view.ViewGroup parent) {
                GeckoSession.PromptDelegate.ChoicePrompt.Choice choice = getItem(position);
                if (getItemViewType(position) == 1) {
                    // Optgroup header or separator: plain row, no radio/checkbox.
                    TextView header = convertView instanceof TextView
                            ? (TextView) convertView : new TextView(getContext());
                    if (choice.separator) {
                        header.setText("");
                        header.setMinHeight(0);
                        header.setHeight(dp(1));
                        header.setPadding(0, 0, 0, 0);
                        header.setBackgroundColor(ui.separator);
                    } else {
                        header.setText(choice.label);
                        header.setTextSize(14);
                        header.setTextColor(ui.accent);
                        header.setTypeface(null, android.graphics.Typeface.BOLD);
                        header.setBackgroundColor(ui.sectionBackground);
                        header.setMinHeight(dp(36));
                        header.setGravity(Gravity.CENTER_VERTICAL);
                        header.setPadding(dp(16 + 16 * depths.get(position)), dp(6), dp(16), dp(6));
                    }
                    return header;
                }
                TextView view = (TextView) super.getView(position, convertView, parent);
                view.setText(choice.label);
                view.setEnabled(isEnabled(position));
                view.setAlpha(isEnabled(position) ? 1f : 0.4f);
                view.setPadding(dp(16 + 16 * depths.get(position)), view.getPaddingTop(),
                        dp(16), view.getPaddingBottom());
                return view;
            }
        };

        ListView listView = new ListView(dialogContext());
        listView.setAdapter(adapter);
        listView.setChoiceMode(multiple ? ListView.CHOICE_MODE_MULTIPLE
                : single ? ListView.CHOICE_MODE_SINGLE : ListView.CHOICE_MODE_NONE);
        int firstSelected = -1;
        for (int i = 0; i < choices.size(); i++) {
            if (choices.get(i).selected && choices.get(i).items == null) {
                listView.setItemChecked(i, true);
                if (firstSelected < 0) {
                    firstSelected = i;
                }
            }
        }
        if (firstSelected > 0) {
            listView.setSelection(Math.max(0, firstSelected - 2));
        }

        String title = prompt.title != null && !prompt.title.isEmpty() ? prompt.title
                : prompt.message;
        AlertDialog.Builder builder = new AlertDialog.Builder(this, dialogTheme()).setView(listView);
        if (title != null && !title.isEmpty()) {
            builder.setTitle(title);
        }
        if (multiple) {
            builder.setNegativeButton(R.string.dialog_cancel, null);
            builder.setPositiveButton(R.string.dialog_ok, (d, which) -> {
                ArrayList<String> ids = new ArrayList<>();
                android.util.SparseBooleanArray checked = listView.getCheckedItemPositions();
                for (int i = 0; i < choices.size(); i++) {
                    if (checked.get(i) && choices.get(i).items == null) {
                        ids.add(choices.get(i).id);
                    }
                }
                done[0] = true;
                result.complete(prompt.confirm(ids.toArray(new String[0])));
            });
        }
        final AlertDialog dialog = builder.create();
        if (!multiple) {
            listView.setOnItemClickListener((parent, view, position, id) -> {
                done[0] = true;
                result.complete(prompt.confirm(choices.get(position)));
                dialog.dismiss();
            });
        }
        dialog.setOnDismissListener(d -> {
            if (!done[0]) {
                done[0] = true;
                result.complete(prompt.dismiss());
            }
        });
        // The page can close the <select> itself (e.g. navigation, script).
        prompt.setDelegate(new GeckoSession.PromptDelegate.PromptInstanceDelegate() {
            @Override
            public void onPromptDismiss(GeckoSession.PromptDelegate.BasePrompt basePrompt) {
                done[0] = true;
                dialog.dismiss();
            }
        });
        dialog.show();
        return result;
    }

    private static void flattenChoices(GeckoSession.PromptDelegate.ChoicePrompt.Choice[] source,
            int depth, ArrayList<GeckoSession.PromptDelegate.ChoicePrompt.Choice> out,
            ArrayList<Integer> depths) {
        if (source == null) {
            return;
        }
        for (GeckoSession.PromptDelegate.ChoicePrompt.Choice choice : source) {
            out.add(choice);
            depths.add(depth);
            if (choice.items != null) {
                flattenChoices(choice.items, depth + 1, out, depths);
            }
        }
    }

    private void showMediaNotification() {
        if (androidMediaSession == null || geckoMediaSession == null || !androidMediaSession.isActive()) {
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            if (!mediaNotificationPermissionRequested) {
                mediaNotificationPermissionRequested = true;
                requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},
                        NOTIFICATION_PERMISSION_REQUEST);
            }
            return;
        }

        createMediaNotificationChannel();
        boolean playing = mediaPlaybackState == PlaybackStateCompat.STATE_PLAYING;
        int actionIcon = playing ? android.R.drawable.ic_media_pause
                : android.R.drawable.ic_media_play;
        String actionTitle = getString(playing ? R.string.pause_playback : R.string.playback_play);
        int actionKeyCode = playing ? KeyEvent.KEYCODE_MEDIA_PAUSE : KeyEvent.KEYCODE_MEDIA_PLAY;

        NotificationCompat.Builder builder = new NotificationCompat.Builder(
                this, MEDIA_NOTIFICATION_CHANNEL)
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle(mediaTitle == null || mediaTitle.trim().isEmpty()
                        ? (currentPageUrl == null ? getString(R.string.app_name) : currentPageUrl)
                        : mediaTitle)
                .setContentText(mediaArtist == null || mediaArtist.trim().isEmpty()
                        ? getString(R.string.app_name) : mediaArtist)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setOnlyAlertOnce(true)
                .setOngoing(playing)
                .setContentIntent(getMediaSessionActivityIntent())
                .addAction(actionIcon, actionTitle, buildMediaAction(actionKeyCode, 10))
                .setStyle(new MediaStyle()
                        .setMediaSession(androidMediaSession.getSessionToken())
                    .setShowActionsInCompactView(0));

        NotificationManager notificationManager =
                (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        Notification notification = builder.build();
        notificationManager.notify(MEDIA_NOTIFICATION_ID, notification);
        Intent serviceIntent = new Intent(this, BrowserPlaybackService.class)
            .setAction(BrowserPlaybackService.ACTION_START)
            .putExtra(BrowserPlaybackService.EXTRA_NOTIFICATION, notification);
        if (!playbackServiceStarted) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    startForegroundService(serviceIntent);
                } else {
                    startService(serviceIntent);
                }
                playbackServiceStarted = true;
            } catch (RuntimeException e) {
                // e.g. ForegroundServiceStartNotAllowedException while in background (API 31+)
                Log.w("GeckoBrowser", "Unable to start playback service", e);
            }
        }
    }

    private void createMediaNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager notificationManager =
                    (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (notificationManager.getNotificationChannel(MEDIA_NOTIFICATION_CHANNEL) == null) {
                NotificationChannel channel = new NotificationChannel(
                        MEDIA_NOTIFICATION_CHANNEL,
                        getString(R.string.media_playback_channel),
                        NotificationManager.IMPORTANCE_LOW);
                channel.setLockscreenVisibility(android.app.Notification.VISIBILITY_PUBLIC);
                channel.setShowBadge(false);
                notificationManager.createNotificationChannel(channel);
            }
        }
    }

    private PendingIntent buildMediaAction(int keyCode, int requestCode) {
        Intent intent = new Intent(Intent.ACTION_MEDIA_BUTTON)
                .setClass(this, MediaButtonEventReceiver.class)
                .putExtra(Intent.EXTRA_KEY_EVENT, new KeyEvent(KeyEvent.ACTION_DOWN, keyCode));
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        return PendingIntent.getBroadcast(this, requestCode, intent, flags);
    }

    private PendingIntent getMediaSessionActivityIntent() {
        Intent intent = new Intent(this, MainActivity.class);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        return PendingIntent.getActivity(this, 0, intent, flags);
    }

    private void dismissMediaNotification() {
        NotificationManager notificationManager =
                (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        notificationManager.cancel(MEDIA_NOTIFICATION_ID);
        releaseMusicAudioFocus();
        stopService(new Intent(this, BrowserPlaybackService.class)
                .setAction(BrowserPlaybackService.ACTION_STOP));
        playbackServiceStarted = false;
    }

    private boolean requestMusicAudioFocus() {
        if (audioManager == null) {
            audioManager = (AudioManager) getSystemService(AUDIO_SERVICE);
        }
        return audioManager.requestAudioFocus(AUDIO_FOCUS_CHANGE_LISTENER,
                AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
                == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
    }

    private void releaseMusicAudioFocus() {
        if (audioManager != null) {
            audioManager.abandonAudioFocus(AUDIO_FOCUS_CHANGE_LISTENER);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == DOWNLOAD_STORAGE_PERMISSION_REQUEST) {
            WebResponse response = pendingDownloadResponse;
            pendingDownloadResponse = null;
            if (grantResults.length > 0
                    && grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED
                    && response != null) {
                enqueueDownload(response);
            } else if (response != null) {
                closeResponseBody(response);
                Toast.makeText(this, R.string.download_storage_permission_denied,
                        Toast.LENGTH_LONG).show();
            }
            return;
        }
        if (requestCode == NOTIFICATION_PERMISSION_REQUEST
                && grantResults.length > 0
                && grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            showMediaNotification();
        }
    }

    private void setupAndroidMediaSession() {
        if (sAndroidMediaSession == null) {
            Intent receiverIntent = new Intent(Intent.ACTION_MEDIA_BUTTON)
                    .setClass(getApplicationContext(), MediaButtonEventReceiver.class);
            int receiverFlags = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                    ? PendingIntent.FLAG_MUTABLE : 0;
            // Explicit receiver PendingIntent: the implicit one in androidx.media 1.0
            // has no mutability flag and crashes on Android 12+.
            sAndroidMediaSession = new MediaSessionCompat(getApplicationContext(), "GeckoBrowser",
                    new android.content.ComponentName(getApplicationContext(),
                            MediaButtonEventReceiver.class),
                    PendingIntent.getBroadcast(getApplicationContext(), 1, receiverIntent,
                            receiverFlags));
            sAndroidMediaSession.setFlags(MediaSessionCompat.FLAG_HANDLES_MEDIA_BUTTONS
                | MediaSessionCompat.FLAG_HANDLES_TRANSPORT_CONTROLS);
            sAndroidMediaSession.setPlaybackToLocal(AudioManager.STREAM_MUSIC);
        }
        androidMediaSession = sAndroidMediaSession;
        androidMediaSession.setCallback(new MediaSessionCompat.Callback() {
            @Override
            public void onPlay() {
                if (geckoMediaSession != null) {
                    geckoMediaSession.play();
                }
            }

            @Override
            public void onPause() {
                if (geckoMediaSession != null) {
                    geckoMediaSession.pause();
                }
            }

            @Override
            public void onStop() {
                if (geckoMediaSession != null) {
                    geckoMediaSession.stop();
                }
            }

            @Override
            public void onSeekTo(long position) {
                if (geckoMediaSession != null
                        && (mediaFeatures & MediaSession.Feature.SEEK_TO) != 0) {
                    geckoMediaSession.seekTo(position / 1000.0, false);
                }
            }
        });
        Intent openBrowserIntent = new Intent(this, MainActivity.class);
        int pendingIntentFlags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            pendingIntentFlags |= PendingIntent.FLAG_IMMUTABLE;
        }
        androidMediaSession.setSessionActivity(PendingIntent.getActivity(
                this, 0, openBrowserIntent, pendingIntentFlags));
        Intent mediaButtonIntent = new Intent(Intent.ACTION_MEDIA_BUTTON)
            .setClass(this, MediaButtonEventReceiver.class);
        int mediaButtonPendingIntentFlags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            mediaButtonPendingIntentFlags |= PendingIntent.FLAG_MUTABLE;
        }
        androidMediaSession.setMediaButtonReceiver(PendingIntent.getBroadcast(
            this, 1, mediaButtonIntent, mediaButtonPendingIntentFlags));
        MediaButtonEventReceiver.mediaSession = androidMediaSession;
        if (sGeckoMediaSession == null || !sGeckoMediaSession.isActive()) {
            androidMediaSession.setActive(false);
        } else {
            androidMediaSession.setActive(true);
        }
    }

    private void publishMediaMetadata(MediaSession.Metadata metadata) {
        if (androidMediaSession == null || geckoMediaSession == null) {
            return;
        }
        String title = metadata == null ? mediaTitle : metadata.title;
        String artist = metadata == null ? mediaArtist : metadata.artist;
        if (title == null || title.trim().isEmpty()) {
            title = currentPageUrl == null ? getString(R.string.app_name) : currentPageUrl;
        }
        MediaMetadataCompat.Builder builder = new MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, title)
                .putString(MediaMetadataCompat.METADATA_KEY_ARTIST,
                        artist == null || artist.isEmpty() ? getString(R.string.app_name) : artist)
                .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, mediaDurationMs);
        androidMediaSession.setMetadata(builder.build());
    }

    private void publishMediaPlaybackState() {
        if (androidMediaSession == null) {
            return;
        }
        long actions = 0;
        if ((mediaFeatures & MediaSession.Feature.PLAY) != 0) {
            actions |= PlaybackStateCompat.ACTION_PLAY;
        }
        if ((mediaFeatures & MediaSession.Feature.PAUSE) != 0) {
            actions |= PlaybackStateCompat.ACTION_PAUSE;
        }
        if ((mediaFeatures & (MediaSession.Feature.PLAY | MediaSession.Feature.PAUSE))
                == (MediaSession.Feature.PLAY | MediaSession.Feature.PAUSE)) {
            actions |= PlaybackStateCompat.ACTION_PLAY_PAUSE;
        }
        if ((mediaFeatures & MediaSession.Feature.STOP) != 0) {
            actions |= PlaybackStateCompat.ACTION_STOP;
        }
        if ((mediaFeatures & MediaSession.Feature.SEEK_TO) != 0) {
            actions |= PlaybackStateCompat.ACTION_SEEK_TO;
        }
        androidMediaSession.setPlaybackState(new PlaybackStateCompat.Builder()
                .setActions(actions)
                .setState(mediaPlaybackState, mediaPositionMs, 1.0f,
                        SystemClock.elapsedRealtime())
                .build());
    }

    private static final int MENU_NEW_TAB = 10;
    private static final int MENU_HISTORY = 11;
    private static final int MENU_SHARE = 12;
    private static final int MENU_PASSWORDS = 13;
    private static final int MENU_FULL_SITE = 14;
    private static final int MENU_PLAIN_SITE = 15;
    private static final int MENU_PRIVATE = 16;
    private static final int MENU_EXTENSIONS = 17;
    private static final int MENU_HOME_SCREEN = 18;
    private static final int MENU_COLUMNS = 4;
    /** id, icon, label for the bottom menu grid. */
    private static final int[][] BOTTOM_MENU_ITEMS = {
            {MENU_NEW_TAB, R.drawable.ic_menu_new_tab, R.string.menu_new_tab},
            {MENU_PRIVATE, R.drawable.ic_menu_private, R.string.menu_private_on},
            {MENU_ADD_FAVORITE, R.drawable.ic_menu_add_bookmark, R.string.menu_add_bookmark},
            {MENU_SHOW_FAVORITES, R.drawable.ic_menu_bookmarks, R.string.menu_bookmarks},
            {MENU_HISTORY, R.drawable.ic_menu_history, R.string.menu_history},
            {MENU_DOWNLOADS, R.drawable.ic_menu_downloads, R.string.menu_downloads},
            {MENU_PASSWORDS, R.drawable.ic_menu_passwords, R.string.menu_passwords},
            {MENU_EXTENSIONS, R.drawable.ic_menu_extensions, R.string.menu_extensions},
            {MENU_SHARE, R.drawable.ic_menu_share, R.string.menu_share},
            {MENU_HOME_SCREEN, R.drawable.ic_menu_home_screen, R.string.menu_home_screen},
            {MENU_DESKTOP_MODE, R.drawable.ic_menu_desktop, R.string.menu_desktop},
            {MENU_FULL_SITE, R.drawable.ic_nav_reload, R.string.menu_full_site},
            {MENU_PLAIN_SITE, R.drawable.ic_menu_plain, R.string.menu_plain_site},
            {MENU_CLEAR_SITE_DATA, R.drawable.ic_menu_clear_data, R.string.menu_clear_data},
            {MENU_DEFAULT_BROWSER, R.drawable.ic_menu_default_browser, R.string.menu_default_browser},
            {MENU_SETTINGS, R.drawable.ic_menu_settings, R.string.menu_settings},
            {MENU_EXIT, R.drawable.ic_menu_exit, R.string.menu_exit},
    };
    private boolean pageLoading;
    private View menuOverlay;
    private View bottomMenuScroll;
    private LinearLayout bottomMenuPanel;
    private View desktopMenuCheck;
    private TextView fullSiteLabel;
    private View fullSiteRow;
    private TextView plainSiteLabel;
    private View plainSiteRow;

    /** Menu as a list rising from the bottom: icon + label rows separated by thin lines. */
    private void setupBottomMenu() {
        menuOverlay = findViewById(R.id.menuOverlay);
        menuOverlay.setOnClickListener(view -> hideBottomMenu());
        bottomMenuScroll = findViewById(R.id.bottomMenuScroll);
        bottomMenuPanel = findViewById(R.id.bottomMenuPanel);
        bottomMenuPanel.removeAllViews();
        bottomMenuPanel.setBackgroundColor(ui.menuBackground);
        for (int i = 0; i < BOTTOM_MENU_ITEMS.length; i++) {
            final int[] item = BOTTOM_MENU_ITEMS[i];
            if (i > 0) {
                View divider = new View(this);
                divider.setBackgroundColor(ui.menuDivider);
                bottomMenuPanel.addView(divider, new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(1) / 2)));
            }
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackgroundResource(R.drawable.bottom_menu_item);
            row.setPadding(dp(16), 0, dp(14), 0);
            row.setClickable(true);
            row.setFocusable(true);

            ImageView icon = new ImageView(this);
            icon.setImageDrawable(androidx.appcompat.content.res.AppCompatResources
                    .getDrawable(this, item[1]));
            icon.setColorFilter(ui.menuIcon);
            row.addView(icon, new LinearLayout.LayoutParams(dp(26), dp(26)));

            TextView label = new TextView(this);
            label.setText(item[0] == MENU_PRIVATE && isPrivateMode()
                    ? R.string.menu_private_off : item[2]);
            label.setTextSize(18);
            label.setTextColor(ui.menuText);
            label.setSingleLine(true);
            label.setPadding(dp(18), 0, 0, 0);
            row.addView(label, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            if (item[0] == MENU_FULL_SITE) {
                fullSiteLabel = label;
                fullSiteRow = row;
            } else if (item[0] == MENU_PLAIN_SITE) {
                plainSiteLabel = label;
                plainSiteRow = row;
            }
            if (item[0] == MENU_DESKTOP_MODE) {
                desktopMenuCheck = new View(this);
                row.addView(desktopMenuCheck, new LinearLayout.LayoutParams(dp(22), dp(22)));
            }
            row.setOnClickListener(view -> {
                hideBottomMenu();
                performMenuAction(item[0]);
            });
            bottomMenuPanel.addView(row, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(52)));
        }
    }

    private boolean isBottomMenuVisible() {
        return menuOverlay != null && menuOverlay.getVisibility() == View.VISIBLE;
    }

    private void toggleBrowserMenu(View ignored) {
        if (isBottomMenuVisible()) {
            hideBottomMenu();
        } else {
            showBottomMenu();
        }
    }

    private void showBottomMenu() {
        hideKeyboard(this);
        if (menuOverlay == null) {
            setupBottomMenu(); // not at start: it takes time and is often not needed
        }
        boolean desktop = getSharedPreferences("settingsPrefs", MODE_PRIVATE)
                .getBoolean("desktopMode", false);
        android.graphics.drawable.GradientDrawable box =
                new android.graphics.drawable.GradientDrawable();
        box.setStroke(Math.max(1, dp(1)), desktop ? ui.accent : ui.menuIcon);
        box.setColor(desktop ? ui.accent : 0x00000000);
        desktopMenuCheck.setBackgroundDrawable(box);
        String host = currentHost();
        fullSiteRow.setVisibility(host != null && isLiteMode(this) ? View.VISIBLE : View.GONE);
        fullSiteLabel.setText(host != null
                && SiteRules.sites(this, SiteRules.FULL_SITES).contains(host)
                ? R.string.menu_lite_site : R.string.menu_full_site);
        plainSiteRow.setVisibility(host != null ? View.VISIBLE : View.GONE);
        plainSiteLabel.setText(host != null
                && SiteRules.sites(this, SiteRules.PLAIN_SITES).contains(host)
                ? R.string.menu_scripts_site : R.string.menu_plain_site);
        menuOverlay.setVisibility(View.VISIBLE);
        menuOverlay.bringToFront();
        bottomMenuScroll.scrollTo(0, 0);
        bottomMenuScroll.post(() -> {
            bottomMenuScroll.setTranslationY(bottomMenuScroll.getHeight());
            bottomMenuScroll.animate().translationY(0).setDuration(180).start();
        });
    }

    private void hideBottomMenu() {
        if (!isBottomMenuVisible()) {
            return;
        }
        startWithEndAction(
                bottomMenuScroll.animate().translationY(bottomMenuScroll.getHeight()).setDuration(140),
                () -> menuOverlay.setVisibility(View.GONE));
    }

    /** Colours every piece of browser chrome from the selected light / dark / OLED palette. */
    private void applyUiTheme() {
        findViewById(R.id.mainRelativeLayout).setBackgroundColor(ui.pageBackground);
        findViewById(R.id.toolbarView).setBackgroundColor(ui.toolbar);
        findViewById(R.id.toolbarDivider1).setBackgroundColor(ui.toolbarDivider);
        findViewById(R.id.toolbarDivider2).setBackgroundColor(ui.toolbarDivider);
        int[] toolbarIcons = {R.id.browserBackButton, R.id.browserForwardButton,
                R.id.tabsCountViewImage, R.id.bookmarksButton, R.id.settingsButton};
        for (int id : toolbarIcons) {
            ((ImageView) findViewById(id)).setColorFilter(ui.toolbarIcon);
        }
        ((TextView) findViewById(R.id.tabsCountView)).setTextColor(ui.toolbarIcon);
        updateBookmarkButton();

        android.graphics.drawable.GradientDrawable field =
                new android.graphics.drawable.GradientDrawable();
        field.setColor(ui.addressBackground);
        field.setStroke(Math.max(1, dp(1)), ui.addressBorder);
        field.setCornerRadius(dp(3));
        findViewById(R.id.addressField).setBackgroundDrawable(field);
        urlEditText.setTextColor(ui.addressText);
        urlEditText.setHintTextColor(ui.addressHint);
        ((ImageView) findViewById(R.id.reloadButton)).setColorFilter(ui.addressIcon);
        // Tint only the filled part; tinting the whole LayerDrawable also painted the track
        // in the accent colour, so the bar always looked 100% loaded.
        android.graphics.drawable.Drawable progress = mProgressView.getProgressDrawable();
        if (progress instanceof android.graphics.drawable.LayerDrawable) {
            android.graphics.drawable.LayerDrawable layers =
                    (android.graphics.drawable.LayerDrawable) progress;
            android.graphics.drawable.Drawable track =
                    layers.findDrawableByLayerId(android.R.id.background);
            android.graphics.drawable.Drawable fill =
                    layers.findDrawableByLayerId(android.R.id.progress);
            if (track != null) {
                track.setColorFilter(ui.toolbarDivider, android.graphics.PorterDuff.Mode.SRC_IN);
            }
            if (fill != null) {
                fill.setColorFilter(ui.accent, android.graphics.PorterDuff.Mode.SRC_IN);
            }
        }
    }

    private void performMenuAction(int id) {
        switch (id) {
            case MENU_NEW_TAB:
                captureCurrentTabPreview();
                createNewTab();
                break;
            case MENU_PRIVATE:
                togglePrivateMode();
                break;
            case MENU_RELOAD:
                mGeckoSession.reload();
                break;
            case MENU_DESKTOP_MODE:
                toggleDesktopMode();
                break;
            case MENU_ADD_FAVORITE:
                addCurrentPageToFavorites();
                break;
            case MENU_SHOW_FAVORITES:
                showFavorites();
                break;
            case MENU_HISTORY:
                showHistory();
                break;
            case MENU_DOWNLOADS:
                showDownloads();
                break;
            case MENU_FULL_SITE:
                toggleSite(SiteRules.FULL_SITES, R.string.full_site_on, R.string.full_site_off);
                break;
            case MENU_PLAIN_SITE:
                toggleSite(SiteRules.PLAIN_SITES, R.string.plain_site_on, R.string.plain_site_off);
                break;
            case MENU_EXTENSIONS:
                extensions.showList();
                break;
            case MENU_PASSWORDS:
                PasswordUi.showManager(this, dialogTheme());
                break;
            case MENU_SHARE:
                shareCurrentPage();
                break;
            case MENU_HOME_SCREEN:
                addCurrentPageToHomeScreen();
                break;
            case MENU_DEFAULT_BROWSER:
                showDefaultBrowserSettings();
                break;
            case MENU_CLEAR_SITE_DATA:
                confirmClearSiteData();
                break;
            case MENU_SETTINGS:
                startActivity(new Intent(this, SettingsActivity.class));
                break;
            case MENU_EXIT:
                exitBrowser();
                break;
            default:
                break;
        }
    }

    private String currentHost() {
        String host = currentPageUrl != null && HistoryStore.isRecordable(currentPageUrl)
                ? Uri.parse(currentPageUrl).getHost() : null;
        if (host == null) {
            return null;
        }
        host = host.toLowerCase(java.util.Locale.ROOT);
        // Mobile and desktop addresses are the same site.
        String site = host.replaceFirst("^(www|m)\\.", "");
        return site.indexOf('.') > 0 ? site : host;
    }

    /**
     * Per-site choices next to the lite level: everything (when lite mode leaves out
     * something the site needs), or no scripts at all (for reading very heavy sites).
     */
    private void toggleSite(String setting, int onMessage, int offMessage) {
        String host = currentHost();
        if (host == null) {
            return;
        }
        boolean on = !SiteRules.sites(this, setting).contains(host);
        SiteRules.setSite(this, host, setting, on);
        sendSiteRules(this);
        Toast.makeText(this, getString(on ? onMessage : offMessage, host),
                Toast.LENGTH_LONG).show();
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (mGeckoSession != null) {
                mGeckoSession.reload(GeckoSession.LOAD_FLAGS_BYPASS_CACHE);
            }
        }, 300);
    }

    private void addCurrentPageToHomeScreen() {
        if (currentPageUrl == null || !HistoryStore.isRecordable(currentPageUrl)) {
            Toast.makeText(this, R.string.favorite_requires_webpage, Toast.LENGTH_SHORT).show();
            return;
        }
        if (webExecutor == null) {
            webExecutor = new org.mozilla.geckoview.GeckoWebExecutor(sGeckoRuntime);
        }
        new HomeShortcut(this, dialogTheme(), webExecutor).ask(currentPageUrl, currentPageTitle);
    }

    private void shareCurrentPage() {
        if (currentPageUrl == null || !HistoryStore.isRecordable(currentPageUrl)) {
            return;
        }
        Intent share = new Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, currentPageUrl);
        if (currentPageTitle != null) {
            share.putExtra(Intent.EXTRA_SUBJECT, currentPageTitle);
        }
        startActivity(Intent.createChooser(share, getString(R.string.share_page)));
    }

    private void recordHistory(GeckoSession session, String url) {
        if (!isPrivate(session)) {
            HistoryStore.get(this).recordVisit(url, null);
        }
    }

    // ---- Private mode ------------------------------------------------------------------

    /** Only in memory: a new start of the browser is never private and shows the normal tabs. */
    private static boolean privateMode;
    private static String[] privateTabs;
    private static int privateActiveTab;
    /** The normal tabs while private mode is on; null = read them from the saved tabs. */
    private String[] normalTabs;
    private int normalActiveTab;
    private ArrayList<GeckoSession> normalSessions;

    private boolean isPrivateMode() {
        return privateMode;
    }

    /** Asks the page's own session: pages can still report something after a switch. */
    private static boolean isPrivate(GeckoSession session) {
        return session.getSettings().getUsePrivateMode();
    }

    /** Private mode used to be a setting. Whoever had it on starts in private mode once more. */
    private void startPrivateModeOfOlderVersion() {
        SharedPreferences prefs = getSharedPreferences("settingsPrefs", MODE_PRIVATE);
        if (prefs.contains("privateMode")) {
            privateMode |= prefs.getBoolean("privateMode", false);
            prefs.edit().remove("privateMode").apply();
        }
    }

    /**
     * On: the normal tabs step aside and one new private tab opens. Off: all private tabs
     * close (Gecko then forgets their cookies) and the normal tabs come back.
     */
    private void togglePrivateMode() {
        if (mGeckoSession == null) {
            return; // site data is being cleared
        }
        if (!privateMode) {
            captureCurrentTabPreview();
            saveTabs();
        }
        hideBlockedPage();
        videoPlaying = false;
        videoPort = null;
        hidePlayerButton();
        if (pageFullScreen) {
            mGeckoSession.exitFullScreen();
            pageFullScreen = false;
        }
        if (sGeckoMediaSession != null) {
            sGeckoMediaSession.pause();
        }
        mGeckoView.releaseSession();
        ArrayList<GeckoSession> leaving = new ArrayList<>(tabSessions);
        if (!leaving.contains(mGeckoSession)) {
            leaving.add(mGeckoSession);
        }
        tabSessions.clear();
        mGeckoSession = null;
        sRetainedSession = null;
        reopenOnResume = false;

        privateMode = !privateMode;
        settingsBuilder.usePrivateMode(privateMode);
        if (privateMode) {
            normalTabs = tabURLs;
            normalActiveTab = activeTab;
            if (liveTabs) {
                normalSessions = leaving; // stay loaded, unless memory runs low
            } else {
                closeSessions(leaving);
            }
            privateTabs = null;
            privateActiveTab = 0;
            loadSavedTabs();
        } else {
            closeSessions(leaving);
            privateTabs = null;
            if (normalTabs != null) {
                tabURLs = normalTabs;
                activeTab = normalActiveTab;
                if (normalSessions != null) {
                    tabSessions.addAll(normalSessions);
                }
            } else {
                loadSavedTabs();
            }
            normalTabs = null;
            normalSessions = null;
        }

        UiTheme theme = UiTheme.current(this);
        ui = privateMode ? theme.forPrivateMode() : theme;
        setupBottomMenu();
        applyUiTheme();
        setBrowserFullScreen(isAlwaysFullScreen());
        if (liveTabs) {
            selectTab(activeTab);
        } else {
            openGeckoSession();
            restoreUiFromState(tabState(mGeckoSession));
            commitURL(tabURLs[activeTab]);
        }
        refreshTabCount();
        Toast.makeText(this, privateMode ? R.string.private_mode_on : R.string.private_mode_off,
                Toast.LENGTH_SHORT).show();
    }

    private void closeSessions(java.util.List<GeckoSession> sessions) {
        for (GeckoSession session : sessions) {
            if (session != null) {
                session.close();
                tabStates.remove(session);
            }
        }
    }

    /** Frees the pages behind private mode; their addresses stay and load again later. */
    private void closeNormalSessions() {
        if (normalSessions != null) {
            closeSessions(normalSessions);
            normalSessions = null;
        }
    }

    private void showHistory() {
        final java.util.List<HistoryStore.Entry> entries = HistoryStore.get(this).recent(500);
        if (entries.isEmpty()) {
            new AlertDialog.Builder(this, dialogTheme())
                    .setTitle(R.string.menu_history)
                    .setMessage(R.string.history_empty)
                    .setPositiveButton(R.string.dialog_ok, null)
                    .show();
            return;
        }
        // Flatten into day headers (String) and entries.
        final ArrayList<Object> rows = new ArrayList<>();
        String lastDay = null;
        for (HistoryStore.Entry entry : entries) {
            String day = historyDayLabel(entry.visited);
            if (!day.equals(lastDay)) {
                rows.add(day);
                lastDay = day;
            }
            rows.add(entry);
        }
        final android.content.Context themed = dialogContext();
        BaseAdapter adapter = new BaseAdapter() {
            @Override public int getCount() { return rows.size(); }
            @Override public Object getItem(int position) { return rows.get(position); }
            @Override public long getItemId(int position) { return position; }
            @Override public int getViewTypeCount() { return 2; }
            @Override public int getItemViewType(int position) {
                return rows.get(position) instanceof String ? 0 : 1;
            }
            @Override public boolean areAllItemsEnabled() { return false; }
            @Override public boolean isEnabled(int position) {
                return rows.get(position) instanceof HistoryStore.Entry;
            }

            @Override
            public View getView(int position, View convertView, android.view.ViewGroup parent) {
                Object row = rows.get(position);
                if (row instanceof String) {
                    TextView header = convertView instanceof TextView
                            ? (TextView) convertView : new TextView(themed);
                    header.setText((String) row);
                    header.setTextSize(13);
                    header.setTypeface(null, android.graphics.Typeface.BOLD);
                    header.setTextColor(ui.accent);
                    header.setBackgroundColor(ui.sectionBackground);
                    header.setPadding(dp(14), dp(6), dp(14), dp(6));
                    return header;
                }
                HistoryStore.Entry entry = (HistoryStore.Entry) row;
                View view = convertView != null ? convertView : android.view.LayoutInflater
                        .from(themed).inflate(android.R.layout.simple_list_item_2, parent, false);
                TextView title = view.findViewById(android.R.id.text1);
                TextView url = view.findViewById(android.R.id.text2);
                title.setText(entry.title == null || entry.title.isEmpty() ? entry.url : entry.title);
                title.setSingleLine(true);
                title.setEllipsize(android.text.TextUtils.TruncateAt.END);
                url.setText(java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT)
                        .format(new java.util.Date(entry.visited)) + "  " + entry.url);
                url.setSingleLine(true);
                url.setEllipsize(android.text.TextUtils.TruncateAt.END);
                return view;
            }
        };
        ListView list = new ListView(themed);
        list.setAdapter(adapter);
        final AlertDialog dialog = new AlertDialog.Builder(this, dialogTheme())
                .setTitle(R.string.menu_history)
                .setView(list)
                .setNegativeButton(R.string.dialog_cancel, null)
                .setNeutralButton(R.string.clear_history, (d, which) ->
                        new AlertDialog.Builder(this, dialogTheme())
                                .setMessage(R.string.clear_history_confirmation)
                                .setNegativeButton(R.string.dialog_cancel, null)
                                .setPositiveButton(R.string.clear, (d2, w2) ->
                                        HistoryStore.get(this).clear())
                                .show())
                .create();
        list.setOnItemClickListener((parent, view, position, id) -> {
            dialog.dismiss();
            commitURL(((HistoryStore.Entry) rows.get(position)).url);
        });
        list.setOnItemLongClickListener((parent, view, position, id) -> {
            final HistoryStore.Entry entry = (HistoryStore.Entry) rows.get(position);
            new AlertDialog.Builder(this, dialogTheme())
                    .setMessage(entry.url)
                    .setNegativeButton(R.string.dialog_cancel, null)
                    .setPositiveButton(R.string.remove_history_entry, (d, which) -> {
                        HistoryStore.get(this).delete(entry.id);
                        dialog.dismiss();
                        list.postDelayed(this::showHistory, 150);
                    })
                    .show();
            return true;
        });
        dialog.show();
    }

    private String historyDayLabel(long time) {
        java.util.Calendar today = java.util.Calendar.getInstance();
        java.util.Calendar day = java.util.Calendar.getInstance();
        day.setTimeInMillis(time);
        int diff = (today.get(java.util.Calendar.YEAR) - day.get(java.util.Calendar.YEAR)) * 366
                + today.get(java.util.Calendar.DAY_OF_YEAR) - day.get(java.util.Calendar.DAY_OF_YEAR);
        if (diff == 0) {
            return getString(R.string.history_today);
        }
        if (diff == 1) {
            return getString(R.string.history_yesterday);
        }
        return java.text.DateFormat.getDateInstance(java.text.DateFormat.LONG)
                .format(new java.util.Date(time));
    }

    private JSONArray readFavorites() {
        String savedFavorites = getSharedPreferences("dataPrefs", MODE_PRIVATE)
                .getString("favorites", "[]");
        try {
            return new JSONArray(savedFavorites);
        } catch (JSONException e) {
            return new JSONArray();
        }
    }

    /** Gold bookmark icon marks pages already in favorites. */
    private static final int FAVORITE_ICON_COLOR = 0xFFFFC21A;

    private boolean isFavorite(String url) {
        if (url == null) {
            return false;
        }
        JSONArray favorites = readFavorites();
        for (int i = 0; i < favorites.length(); i++) {
            JSONObject favorite = favorites.optJSONObject(i);
            if (favorite != null && url.equals(favorite.optString("url"))) {
                return true;
            }
        }
        return false;
    }

    private void updateBookmarkButton() {
        if (bookmarksButton == null || ui == null) {
            return;
        }
        updateInstallButton();
        boolean favorite = isFavorite(currentPageUrl);
        bookmarksButton.setColorFilter(favorite ? FAVORITE_ICON_COLOR : ui.toolbarIcon);
        bookmarksButton.setContentDescription(getString(favorite
                ? R.string.remove_favorite : R.string.add_favorite));
    }

    private void toggleCurrentFavorite() {
        if (isFavorite(currentPageUrl)) {
            removeFavorite(currentPageUrl);
        } else {
            addCurrentPageToFavorites();
        }
    }

    private void addCurrentPageToFavorites() {
        String pageUrl = currentPageUrl;
        if (pageUrl == null || !(pageUrl.startsWith("http://") || pageUrl.startsWith("https://"))) {
            Toast.makeText(this, R.string.favorite_requires_webpage, Toast.LENGTH_SHORT).show();
            return;
        }

        JSONArray favorites = readFavorites();
        for (int i = 0; i < favorites.length(); i++) {
            JSONObject favorite = favorites.optJSONObject(i);
            if (favorite != null && pageUrl.equals(favorite.optString("url"))) {
                Toast.makeText(this, R.string.favorite_already_saved, Toast.LENGTH_SHORT).show();
                return;
            }
        }

        String title = currentPageTitle == null || currentPageTitle.trim().isEmpty()
                ? pageUrl : currentPageTitle.trim();
        JSONObject favorite = new JSONObject();
        try {
            favorite.put("title", title);
            favorite.put("url", pageUrl);
            favorites.put(favorite);
            getSharedPreferences("dataPrefs", MODE_PRIVATE).edit()
                    .putString("favorites", favorites.toString()).apply();
            Toast.makeText(this, R.string.favorite_added, Toast.LENGTH_SHORT).show();
            updateBookmarkButton();
        } catch (JSONException e) {
            Toast.makeText(this, R.string.favorite_save_failed, Toast.LENGTH_SHORT).show();
        }
    }

    private void showFavorites() {
        JSONArray favorites = readFavorites();
        if (favorites.length() == 0) {
            new AlertDialog.Builder(this, dialogTheme())
                    .setTitle(R.string.show_favorites)
                    .setMessage(R.string.favorites_empty)
                    .setPositiveButton(R.string.dialog_ok, null)
                    .show();
            return;
        }

        ArrayList<String> labels = new ArrayList<>();
        for (int i = 0; i < favorites.length(); i++) {
            JSONObject favorite = favorites.optJSONObject(i);
            if (favorite != null) {
                labels.add(favorite.optString("title", favorite.optString("url"))
                        + "\n" + favorite.optString("url"));
            }
        }

        ListView favoritesList = new ListView(dialogContext());
        favoritesList.setAdapter(new ArrayAdapter<>(dialogContext(),
                android.R.layout.simple_list_item_1, labels));
        AlertDialog dialog = new AlertDialog.Builder(this, dialogTheme())
                .setTitle(R.string.show_favorites)
                .setView(favoritesList)
                .setNegativeButton(R.string.dialog_cancel, null)
                .create();
        favoritesList.setOnItemClickListener((parent, view, position, id) -> {
            JSONObject favorite = favorites.optJSONObject(position);
            if (favorite != null) {
                dialog.dismiss();
                commitURL(favorite.optString("url", ""));
            }
        });
        favoritesList.setOnItemLongClickListener((parent, view, position, id) -> {
            JSONObject favorite = favorites.optJSONObject(position);
            if (favorite == null) {
                return true;
            }
            new AlertDialog.Builder(this, dialogTheme())
                    .setMessage(getString(R.string.remove_favorite_confirmation,
                            favorite.optString("title", favorite.optString("url"))))
                    .setNegativeButton(R.string.dialog_cancel, null)
                    .setPositiveButton(R.string.remove_favorite,
                            (removeDialog, which) -> {
                                removeFavorite(favorite.optString("url"));
                                dialog.dismiss();
                                showFavorites();
                            })
                    .show();
            return true;
        });
        dialog.show();
    }

    private void removeFavorite(String url) {
        JSONArray currentFavorites = readFavorites();
        JSONArray updatedFavorites = new JSONArray();
        for (int i = 0; i < currentFavorites.length(); i++) {
            JSONObject favorite = currentFavorites.optJSONObject(i);
            if (favorite != null && !url.equals(favorite.optString("url"))) {
                updatedFavorites.put(favorite);
            }
        }
        getSharedPreferences("dataPrefs", MODE_PRIVATE).edit()
                .putString("favorites", updatedFavorites.toString()).apply();
        Toast.makeText(this, R.string.favorite_removed, Toast.LENGTH_SHORT).show();
        updateBookmarkButton();
    }

    /**
     * Saves a download straight from Gecko's own connection. Handing the URL to the system
     * DownloadManager made it fetch the file a second time without the page's cookies and,
     * on Android 4.x, with an outdated TLS stack and certificate store, so most current
     * sites failed.
     */
    private void enqueueDownload(WebResponse response) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                && Build.VERSION.SDK_INT <= Build.VERSION_CODES.P
                && checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            // Keep the stream open; it is saved once the permission is granted.
            pendingDownloadResponse = response;
            requestPermissions(new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE},
                    DOWNLOAD_STORAGE_PERMISSION_REQUEST);
            return;
        }
        String contentType = response.headers.get("Content-Type");
        String mime = contentType == null ? null : contentType.split(";")[0].trim();
        long total = -1;
        try {
            String length = response.headers.get("Content-Length");
            if (length != null) {
                total = Long.parseLong(length.trim());
            }
        } catch (NumberFormatException ignored) {
        }
        if (response.body == null) {
            Toast.makeText(this, R.string.download_start_failed, Toast.LENGTH_LONG).show();
            return;
        }
        startStreamDownload(response.uri, downloadFileName(response), mime, response.body, total);
    }

    /** In-progress downloads: temp id -> {status, downloaded, total}. */
    private static final java.util.concurrent.ConcurrentHashMap<Long, long[]> sActiveDownloads =
            new java.util.concurrent.ConcurrentHashMap<>();

    private void startStreamDownload(final String url, final String requestedName,
            final String mime, final java.io.InputStream body, final long total) {
        final long tempId = -System.currentTimeMillis();
        final String fileName = uniqueDownloadName(requestedName);
        sActiveDownloads.put(tempId, new long[]{DownloadManager.STATUS_RUNNING, 0, total});
        addRecentDownload(tempId, fileName, url, null);
        Toast.makeText(this, R.string.download_started, Toast.LENGTH_SHORT).show();
        if (downloadsDialogVisible) {
            renderDownloads();
        }
        final android.content.Context appContext = getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            String savedUri = null;
            long finalId = tempId;
            long written = 0;
            java.io.OutputStream output = null;
            File targetFile = null;
            Uri mediaUri = null;
            Uri legacyMediaUri = null;
            try {
                if (Build.VERSION.SDK_INT >= 29) {
                    android.content.ContentValues values = new android.content.ContentValues();
                    values.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, fileName);
                    if (mime != null) {
                        values.put(android.provider.MediaStore.MediaColumns.MIME_TYPE, mime);
                    }
                    values.put(android.provider.MediaStore.MediaColumns.IS_PENDING, 1);
                    mediaUri = appContext.getContentResolver().insert(
                            android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                    output = appContext.getContentResolver().openOutputStream(mediaUri);
                } else {
                    File dir = Environment.getExternalStoragePublicDirectory(
                            Environment.DIRECTORY_DOWNLOADS);
                    if (!dir.isDirectory()) {
                        dir.mkdirs();
                    }
                    targetFile = new File(dir, fileName);
                    try {
                        output = new FileOutputStream(targetFile);
                    } catch (java.io.FileNotFoundException denied) {
                        Log.w("GeckoBrowser", "Direct write denied, saving through MediaProvider: "
                                + denied.getMessage());
                        // Some ROMs (sdcardfs without derived permissions) only let system
                        // services write to shared storage. MediaProvider runs as one of them,
                        // so let it create and open the file for us.
                        android.content.ContentValues values = new android.content.ContentValues();
                        values.put(android.provider.MediaStore.MediaColumns.DATA,
                                targetFile.getAbsolutePath());
                        values.put(android.provider.MediaStore.MediaColumns.TITLE, fileName);
                        values.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, fileName);
                        if (mime != null) {
                            values.put(android.provider.MediaStore.MediaColumns.MIME_TYPE, mime);
                        }
                        legacyMediaUri = appContext.getContentResolver().insert(
                                android.provider.MediaStore.Files.getContentUri("external"), values);
                        if (legacyMediaUri == null) {
                            throw denied;
                        }
                        output = appContext.getContentResolver().openOutputStream(legacyMediaUri);
                    }
                }
                byte[] buffer = new byte[64 * 1024];
                int read;
                while ((read = body.read(buffer)) > 0) {
                    output.write(buffer, 0, read);
                    written += read;
                    sActiveDownloads.put(tempId,
                            new long[]{DownloadManager.STATUS_RUNNING, written, total});
                }
                output.close();
                output = null;
                if (mediaUri != null) {
                    android.content.ContentValues done = new android.content.ContentValues();
                    done.put(android.provider.MediaStore.MediaColumns.IS_PENDING, 0);
                    appContext.getContentResolver().update(mediaUri, done, null, null);
                    savedUri = mediaUri.toString();
                } else {
                    // Register with the system so it shows in Downloads with a notification.
                    DownloadManager manager =
                            (DownloadManager) appContext.getSystemService(DOWNLOAD_SERVICE);
                    finalId = manager.addCompletedDownload(fileName, url, true,
                            mime == null ? "application/octet-stream" : mime,
                            targetFile.getAbsolutePath(), written, true);
                }
                sActiveDownloads.put(tempId,
                        new long[]{DownloadManager.STATUS_SUCCESSFUL, written, written});
            } catch (Exception e) {
                Log.e("GeckoBrowser", "Download failed: " + url, e);
                sActiveDownloads.put(tempId,
                        new long[]{DownloadManager.STATUS_FAILED, written, total});
                if (legacyMediaUri != null) {
                    appContext.getContentResolver().delete(legacyMediaUri, null, null);
                } else if (targetFile != null) {
                    targetFile.delete();
                }
                if (mediaUri != null) {
                    appContext.getContentResolver().delete(mediaUri, null, null);
                }
            } finally {
                try {
                    body.close();
                } catch (java.io.IOException ignored) {
                }
                if (output != null) {
                    try {
                        output.close();
                    } catch (java.io.IOException ignored) {
                    }
                }
            }
            final boolean ok = sActiveDownloads.get(tempId)[0] == DownloadManager.STATUS_SUCCESSFUL;
            final long resultId = finalId;
            final String resultUri = savedUri;
            main.post(() -> {
                if (ok) {
                    replaceRecentDownload(tempId, resultId, resultUri);
                    sActiveDownloads.remove(tempId);
                }
                Toast.makeText(appContext, ok
                        ? getString(R.string.download_finished, fileName)
                        : getString(R.string.download_failed), Toast.LENGTH_LONG).show();
                if (downloadsDialogVisible) {
                    renderDownloads();
                }
            });
        }, "download-" + fileName).start();
    }

    /** Avoids overwriting: "file.pdf" -> "file-1.pdf" when the name is taken. */
    private String uniqueDownloadName(String name) {
        if (Build.VERSION.SDK_INT >= 29) {
            return name; // MediaStore picks a free name itself.
        }
        File dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        if (!new File(dir, name).exists()) {
            return name;
        }
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        String ext = dot > 0 ? name.substring(dot) : "";
        for (int i = 1; i < 1000; i++) {
            String candidate = base + "-" + i + ext;
            if (!new File(dir, candidate).exists()) {
                return candidate;
            }
        }
        return base + "-" + System.currentTimeMillis() + ext;
    }

    private void addRecentDownload(long id, String title, String url, String uri) {
        try {
            JSONArray downloads = readRecentDownloads();
            JSONObject item = new JSONObject();
            item.put("id", id);
            item.put("title", title);
            item.put("url", url);
            item.put("created", System.currentTimeMillis());
            if (uri != null) {
                item.put("uri", uri);
            }
            JSONArray updated = new JSONArray();
            updated.put(item);
            for (int i = 0; i < downloads.length() && updated.length() < MAX_RECENT_DOWNLOADS; i++) {
                updated.put(downloads.get(i));
            }
            saveRecentDownloads(updated);
        } catch (JSONException e) {
            Log.w("GeckoBrowser", "Unable to record download", e);
        }
    }

    private void replaceRecentDownload(long tempId, long newId, String uri) {
        JSONArray downloads = readRecentDownloads();
        for (int i = 0; i < downloads.length(); i++) {
            JSONObject item = downloads.optJSONObject(i);
            if (item != null && item.optLong("id") == tempId) {
                try {
                    item.put("id", newId);
                    if (uri != null) {
                        item.put("uri", uri);
                    }
                } catch (JSONException ignored) {
                }
            }
        }
        saveRecentDownloads(downloads);
    }

    /** Saves an image (or any URL) through Gecko's network stack, e.g. from the long-press menu. */
    private void downloadUrl(final String url) {
        if (url == null || url.isEmpty()) {
            return;
        }
        if (url.startsWith("data:")) {
            saveDataUrl(url);
            return;
        }
        if (webExecutor == null) {
            webExecutor = new org.mozilla.geckoview.GeckoWebExecutor(sGeckoRuntime);
        }
        org.mozilla.geckoview.WebRequest request = new org.mozilla.geckoview.WebRequest.Builder(url)
                .referrer(currentPageUrl)
                .build();
        webExecutor.fetch(request, org.mozilla.geckoview.GeckoWebExecutor.FETCH_FLAGS_NONE)
                .accept(response -> {
                    if (response == null || response.statusCode >= 400) {
                        Toast.makeText(this, R.string.download_failed, Toast.LENGTH_LONG).show();
                        return;
                    }
                    enqueueDownload(response);
                }, error -> Toast.makeText(this, R.string.download_failed,
                        Toast.LENGTH_LONG).show());
    }

    private void saveDataUrl(String dataUrl) {
        int comma = dataUrl.indexOf(',');
        if (comma < 0) {
            return;
        }
        String meta = dataUrl.substring(5, comma);
        String mime = meta.split(";")[0];
        byte[] bytes = meta.contains(";base64")
                ? android.util.Base64.decode(dataUrl.substring(comma + 1), android.util.Base64.DEFAULT)
                : Uri.decode(dataUrl.substring(comma + 1)).getBytes();
        String ext = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mime);
        startStreamDownload(currentPageUrl, "image-" + System.currentTimeMillis()
                        + (ext == null ? "" : "." + ext), mime,
                new java.io.ByteArrayInputStream(bytes), bytes.length);
    }

    private String downloadFileName(WebResponse response) {
        String disposition = response.headers.get("Content-Disposition");
        if (disposition != null) {
            java.util.regex.Matcher matcher = java.util.regex.Pattern
                    .compile("filename\\*?=(?:UTF-8''|\\\")?([^;\\\"]+)",
                            java.util.regex.Pattern.CASE_INSENSITIVE)
                    .matcher(disposition);
            if (matcher.find()) {
                String candidate = Uri.decode(matcher.group(1).trim());
                if (!candidate.isEmpty()) {
                    return sanitizeFileName(candidate);
                }
            }
        }
        String path = Uri.parse(response.uri).getLastPathSegment();
        return sanitizeFileName(path == null || path.isEmpty()
                ? getString(R.string.download_file_fallback) : path);
    }

    private String sanitizeFileName(String name) {
        String safeName = name.replaceAll("[/\\\\\\p{Cntrl}]", "_").trim();
        return safeName.isEmpty() ? getString(R.string.download_file_fallback) : safeName;
    }

    private void closeResponseBody(WebResponse response) {
        if (response.body != null) {
            try {
                response.body.close();
            } catch (java.io.IOException e) {
                Log.w("GeckoBrowser", "Unable to close download response", e);
            }
        }
    }

    private JSONArray readRecentDownloads() {
        try {
            return new JSONArray(getSharedPreferences("dataPrefs", MODE_PRIVATE)
                    .getString("recentDownloads", "[]"));
        } catch (JSONException e) {
            return new JSONArray();
        }
    }

    private void saveRecentDownloads(JSONArray downloads) {
        getSharedPreferences("dataPrefs", MODE_PRIVATE).edit()
                .putString("recentDownloads", downloads.toString()).apply();
    }

    private void showDownloads() {
        ScrollView scrollView = new ScrollView(this);
        LinearLayout rows = new LinearLayout(this);
        downloadRows = rows;
        rows.setOrientation(LinearLayout.VERTICAL);
        int padding = dp(10);
        rows.setPadding(padding, padding, padding, padding);
        scrollView.addView(rows);
        downloadsDialog = new AlertDialog.Builder(this, dialogTheme())
                .setTitle(R.string.downloads)
                .setView(scrollView)
                .setNegativeButton(R.string.dialog_cancel, null)
                .create();
        downloadsDialog.setOnShowListener(dialog -> {
            downloadsDialogVisible = true;
            renderDownloads();
        });
        downloadsDialog.setOnDismissListener(dialog -> {
            downloadsDialogVisible = false;
            downloadsDialog = null;
            downloadRows = null;
            downloadsHandler.removeCallbacks(downloadsRefreshRunnable);
        });
        downloadsDialog.show();
    }

    private final Runnable downloadsRefreshRunnable = new Runnable() {
        @Override
        public void run() {
            if (downloadsDialogVisible) {
                renderDownloads();
                downloadsHandler.postDelayed(this, 1500);
            }
        }
    };

    private void renderDownloads() {
        if (downloadsDialog == null || !downloadsDialogVisible) {
            return;
        }
        LinearLayout rows = downloadRows;
        if (rows == null) {
            return;
        }
        downloadsHandler.removeCallbacks(downloadsRefreshRunnable);
        rows.removeAllViews();
        JSONArray downloads = readRecentDownloads();
        if (downloads.length() == 0) {
            TextView empty = new TextView(this);
            empty.setText(R.string.downloads_empty);
            empty.setPadding(dp(12), dp(20), dp(12), dp(20));
            rows.addView(empty);
        }

        DownloadManager manager = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
        java.util.HashMap<Long, long[]> states = queryDownloadStates(manager, downloads);
        for (int i = 0; i < downloads.length(); i++) {
            JSONObject item = downloads.optJSONObject(i);
            if (item != null) {
                long id = item.optLong("id", -1);
                long[] state = id < 0 ? sActiveDownloads.get(id) : states.get(id);
                if (state == null && item.has("uri")) {
                    state = new long[]{DownloadManager.STATUS_SUCCESSFUL, 0, 0};
                }
                rows.addView(createDownloadRow(manager, item, state == null
                        ? new long[]{DownloadManager.STATUS_FAILED, 0, -1} : state));
            }
        }
        downloadsHandler.postDelayed(downloadsRefreshRunnable, 1500);
    }

    private java.util.HashMap<Long, long[]> queryDownloadStates(
            DownloadManager manager, JSONArray downloads) {
        java.util.HashMap<Long, long[]> states = new java.util.HashMap<>();
        ArrayList<Long> validIds = new ArrayList<>();
        for (int i = 0; i < downloads.length(); i++) {
            JSONObject item = downloads.optJSONObject(i);
            long id = item == null ? -1 : item.optLong("id", -1);
            if (id >= 0) {
                validIds.add(id);
            }
        }
        if (validIds.isEmpty()) {
            return states;
        }
        long[] ids = new long[validIds.size()];
        for (int i = 0; i < validIds.size(); i++) {
            ids[i] = validIds.get(i);
        }
        try (android.database.Cursor cursor = manager.query(
                new DownloadManager.Query().setFilterById(ids))) {
            if (cursor != null) {
                int idColumn = cursor.getColumnIndex(DownloadManager.COLUMN_ID);
                int statusColumn = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS);
                int downloadedColumn = cursor.getColumnIndex(
                        DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR);
                int totalColumn = cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES);
                while (cursor.moveToNext()) {
                    states.put(cursor.getLong(idColumn), new long[]{
                            cursor.getLong(statusColumn), cursor.getLong(downloadedColumn),
                            cursor.getLong(totalColumn)});
                }
            }
        } catch (Exception e) {
            Log.w("GeckoBrowser", "Unable to query recent downloads", e);
        }
        return states;
    }

    private View createDownloadRow(DownloadManager manager, JSONObject item, long[] status) {
        long id = item.optLong("id", -1);
        String title = item.optString("title", getString(R.string.download_file_fallback));
        long downloaded = status[1];
        long total = status[2];
        long speed = estimateDownloadSpeed(id, downloaded);
        long elapsedMs = Math.max(0, System.currentTimeMillis() - item.optLong("created",
            System.currentTimeMillis()));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(10), dp(8), dp(10), dp(8));
        row.setBackgroundResource(R.drawable.address_bar_background);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rowParams.bottomMargin = dp(8);
        row.setLayoutParams(rowParams);

        TextView titleView = new TextView(this);
        titleView.setText(title);
        titleView.setTextSize(15);
        titleView.setTextColor(ui.primaryText);
        titleView.setMaxLines(1);
        row.addView(titleView);

        TextView detailView = new TextView(this);
        detailView.setText(downloadDetail(status[0], downloaded, total, speed, elapsedMs));
        detailView.setTextSize(12);
        detailView.setTextColor(ui.secondaryText);
        row.addView(detailView);

        ProgressBar progress = new ProgressBar(this, null,
                android.R.attr.progressBarStyleHorizontal);
        progress.setMax(1000);
        if (total > 0 && status[0] == DownloadManager.STATUS_RUNNING) {
            progress.setIndeterminate(false);
            progress.setProgress((int) Math.min(1000, downloaded * 1000 / total));
        } else {
            progress.setIndeterminate(status[0] == DownloadManager.STATUS_PENDING
                    || status[0] == DownloadManager.STATUS_RUNNING
                    || status[0] == DownloadManager.STATUS_PAUSED);
            progress.setProgress(status[0] == DownloadManager.STATUS_SUCCESSFUL ? 1000 : 0);
        }
        row.addView(progress, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(4)));

        row.setOnClickListener(view -> {
            if (status[0] == DownloadManager.STATUS_SUCCESSFUL) {
                Uri fileUri = item.has("uri") ? Uri.parse(item.optString("uri"))
                        : id >= 0 ? manager.getUriForDownloadedFile(id) : null;
                if (fileUri != null) {
                    Intent openIntent = new Intent(Intent.ACTION_VIEW).setDataAndType(fileUri,
                            item.has("uri") ? getContentResolver().getType(fileUri)
                                    : manager.getMimeTypeForDownloadedFile(id));
                    openIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                            | Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    try {
                        startActivity(openIntent);
                    } catch (android.content.ActivityNotFoundException e) {
                        Toast.makeText(this, R.string.download_no_handler, Toast.LENGTH_SHORT).show();
                    }
                }
            }
        });
        row.setOnLongClickListener(view -> {
            new AlertDialog.Builder(this, dialogTheme())
                    .setMessage(getString(R.string.remove_download_confirmation, title))
                    .setNegativeButton(R.string.dialog_cancel, null)
                    .setPositiveButton(R.string.remove_download, (dialog, which) -> {
                        if (id >= 0) {
                            manager.remove(id);
                        } else if (item.has("uri")) {
                            getContentResolver().delete(Uri.parse(item.optString("uri")), null, null);
                        }
                        removeRecentDownload(id);
                        renderDownloads();
                    })
                    .show();
            return true;
        });
        return row;
    }

    private long estimateDownloadSpeed(long id, long downloaded) {
        long now = android.os.SystemClock.elapsedRealtime();
        long[] sample = downloadSamples.get(id);
        downloadSamples.put(id, new long[]{downloaded, now});
        if (sample == null || now <= sample[1] || downloaded < sample[0]) {
            return 0;
        }
        return (downloaded - sample[0]) * 1000 / (now - sample[1]);
    }

        private String downloadDetail(long status, long downloaded, long total, long speed,
            long elapsedMs) {
        if (status == DownloadManager.STATUS_SUCCESSFUL) {
            return getString(R.string.download_complete_size, formatBytes(downloaded));
        }
        if (status == DownloadManager.STATUS_FAILED) {
            return getString(R.string.download_failed);
        }
        if (status == DownloadManager.STATUS_PENDING) {
            return getString(R.string.download_pending);
        }
        if (status == DownloadManager.STATUS_PAUSED) {
            return getString(R.string.download_paused, formatBytes(downloaded));
        }
        String sizeText = total > 0
                ? getString(R.string.download_size_pair, formatBytes(downloaded), formatBytes(total))
                : getString(R.string.download_size_unknown, formatBytes(downloaded));
        String speedText = speed > 0 ? getString(R.string.download_speed, formatBytes(speed)) : "";
        String etaText = total > downloaded && speed > 0
                ? getString(R.string.download_eta, formatDuration((total - downloaded) / speed)) : "";
        String elapsedText = status == DownloadManager.STATUS_RUNNING
            ? getString(R.string.download_elapsed, formatDuration(elapsedMs / 1000)) : "";
        return sizeText + "  " + speedText + "  " + etaText + "  " + elapsedText;
    }

    private String formatBytes(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        double value = bytes;
        String[] units = {"KB", "MB", "GB"};
        int unit = -1;
        do {
            value /= 1024.0;
            unit++;
        } while (value >= 1024 && unit < units.length - 1);
        return String.format(java.util.Locale.getDefault(), "%.1f %s", value, units[unit]);
    }

    private String formatDuration(long seconds) {
        long minutes = seconds / 60;
        long hours = minutes / 60;
        if (hours > 0) {
            return hours + "h " + (minutes % 60) + "m";
        }
        if (minutes > 0) {
            return minutes + "m " + (seconds % 60) + "s";
        }
        return Math.max(seconds, 1) + "s";
    }

    private void removeRecentDownload(long id) {
        JSONArray oldItems = readRecentDownloads();
        JSONArray keptItems = new JSONArray();
        for (int i = 0; i < oldItems.length(); i++) {
            JSONObject item = oldItems.optJSONObject(i);
            if (item != null && item.optLong("id", -1) != id) {
                keptItems.put(item);
            }
        }
        getSharedPreferences("dataPrefs", MODE_PRIVATE).edit()
                .putString("recentDownloads", keptItems.toString()).apply();
    }

    private void showDefaultBrowserSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            android.app.role.RoleManager roleManager = getSystemService(android.app.role.RoleManager.class);
            if (roleManager != null && roleManager.isRoleAvailable(android.app.role.RoleManager.ROLE_BROWSER)) {
                startActivityForResult(roleManager.createRequestRoleIntent(
                        android.app.role.RoleManager.ROLE_BROWSER), 1045);
                return;
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            try {
                startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS));
                return;
            } catch (android.content.ActivityNotFoundException ignored) {
            }
        }
        Intent browserIntent = new Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"));
        startActivity(browserIntent);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getKeyCode() == KeyEvent.KEYCODE_MENU) {
            if (event.getAction() == KeyEvent.ACTION_UP) {
                toggleBrowserMenu(findViewById(R.id.settingsButton));
            }
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    private void toggleDesktopMode() {
        SharedPreferences prefs = getSharedPreferences("settingsPrefs", MODE_PRIVATE);
        boolean desktopMode = !prefs.getBoolean("desktopMode", false);
        prefs.edit().putBoolean("desktopMode", desktopMode).apply();

        GeckoSessionSettings sessionSettings = mGeckoSession.getSettings();
        sessionSettings.setUserAgentMode(desktopMode
                ? GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
                : GeckoSessionSettings.USER_AGENT_MODE_MOBILE);
        sessionSettings.setViewportMode(desktopMode
                ? GeckoSessionSettings.VIEWPORT_MODE_DESKTOP
                : GeckoSessionSettings.VIEWPORT_MODE_MOBILE);
        sessionSettings.setDisplayMode(GeckoSessionSettings.DISPLAY_MODE_BROWSER);
        String customUserAgent = prefs.getString("userAgent", "");
        sessionSettings.setUserAgentOverride(desktopMode || customUserAgent.isEmpty()
                ? null : customUserAgent);
        // New tabs (live mode) get the same mode.
        settingsBuilder.userAgentMode(desktopMode ? GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
                : GeckoSessionSettings.USER_AGENT_MODE_MOBILE);
        settingsBuilder.viewportMode(desktopMode ? GeckoSessionSettings.VIEWPORT_MODE_DESKTOP
                : GeckoSessionSettings.VIEWPORT_MODE_MOBILE);
        settingsBuilder.userAgentOverride(desktopMode || customUserAgent.isEmpty()
                ? null : customUserAgent);
        mGeckoSession.reload();
        Toast.makeText(this, desktopMode ? R.string.desktop_mode_enabled
                : R.string.desktop_mode_disabled, Toast.LENGTH_SHORT).show();
    }

    private void confirmClearSiteData() {
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle(R.string.clear_site_data)
                .setMessage(R.string.clear_site_data_confirmation)
                .setNegativeButton(R.string.dialog_cancel, null)
                .setPositiveButton(R.string.clear, (dialog, which) -> clearSiteData())
                .show();
    }

    private void clearSiteData() {
        String currentUri = tabURLs != null && activeTab >= 0 && activeTab < tabURLs.length
                ? tabURLs[activeTab] : urlEditText.getText().toString();
        if (currentUri == null || currentUri.isEmpty()) {
            currentUri = INITIAL_URL;
        }
        final String uriToRestore = currentUri;
        canGoBack = false;
        mGeckoView.releaseSession();
        tabStates.remove(mGeckoSession);
        mGeckoSession.close();
        sRetainedSession = null;
        sGeckoMediaSession = null;
        mGeckoSession = null;

        sGeckoRuntime.getStorageController()
                .clearData(StorageController.ClearFlags.SITE_DATA)
                .accept(ignored -> {
                    restoreSessionAfterDataClear(uriToRestore);
                    Toast.makeText(this, R.string.site_data_cleared, Toast.LENGTH_SHORT).show();
                }, error -> {
                    Log.e("GeckoBrowser", "Failed to clear site data", error);
                    restoreSessionAfterDataClear(uriToRestore);
                    Toast.makeText(this, R.string.site_data_clear_failed, Toast.LENGTH_LONG).show();
                });
    }

    private void restoreSessionAfterDataClear(String uri) {
        boolean activityDestroyed = Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1
                && isDestroyed();
        if (isFinishing() || activityDestroyed) {
            return;
        }
        openGeckoSession();
        if (liveTabs) {
            ensureTabSessionSlots();
            tabSessions.set(activeTab, mGeckoSession);
        }
        commitURL(uri);
    }

    void restartBrowser() {
        if (!isPrivateMode()) {
            saveTabs(); // the normal tabs behind private mode are saved already
        }
        SettingsActivity.restartProcess(this);
    }

    private void exitBrowser() {
        if (clearTabsOnExit()) {
            saveSingleHomeTab();
        }
        dismissMediaNotification();
        mediaPlaybackState = PlaybackStateCompat.STATE_NONE;
        geckoMediaSession = null;
        sGeckoMediaSession = null;
        if (androidMediaSession != null) {
            androidMediaSession.setActive(false);
        }
        if (mGeckoView != null) {
            mGeckoView.releaseSession();
        }
        for (GeckoSession other : tabSessions) {
            if (other != null && other != mGeckoSession) {
                other.close();
            }
        }
        tabSessions.clear();
        closeNormalSessions();
        if (mGeckoSession != null) {
            mGeckoSession.close();
            mGeckoSession = null;
        }
        sRetainedSession = null;
        sGeckoMediaSession = null;
        if (sGeckoRuntime != null) {
            sGeckoRuntime.shutdown();
            sGeckoRuntime = null;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            finishAndRemoveTask();
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN) {
            finishAffinity();
        } else {
            finish();
        }
        // A GeckoRuntime cannot be created again in a process where it was shut down,
        // so end the process; the next launch starts clean instead of crashing.
        new Handler(Looper.getMainLooper()).postDelayed(
                () -> android.os.Process.killProcess(android.os.Process.myPid()), 300);
    }

    @Override
    public void onBackPressed() {
        if (isBlockedPageVisible()) {
            blockedGoBack();
        } else if (isBottomMenuVisible()) {
            hideBottomMenu();
        } else if (isTabSwitcherVisible()) {
            hideTabSwitcher();
        } else if (pageFullScreen && mGeckoSession != null) {
            mGeckoSession.exitFullScreen();
        } else if (canGoBack && mGeckoSession != null) {
            mGeckoSession.goBack();
        } else {
            super.onBackPressed();
        }
    }

    private void setBrowserFullScreen(boolean fullScreen) {
        browserFullScreen = fullScreen;
        toolbarAutoHidden = false;
        View toolbar = findViewById(R.id.toolbarView);
        toolbar.setVisibility(fullScreen ? View.GONE : View.VISIBLE);
        mProgressView.setVisibility(fullScreen ? View.GONE : mProgressView.getVisibility());

        RelativeLayout.LayoutParams layoutParams =
                (RelativeLayout.LayoutParams) mGeckoView.getLayoutParams();
        View root = findViewById(R.id.mainRelativeLayout);
        View decorView = getWindow().getDecorView();
        if (fullScreen) {
            hideKeyboard(this);
            removeRelativeLayoutRule(layoutParams, RelativeLayout.BELOW);
            layoutParams.addRule(RelativeLayout.ALIGN_PARENT_TOP);
            root.setBackgroundColor(Color.BLACK);
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            hideSystemBars();
        } else {
            removeRelativeLayoutRule(layoutParams, RelativeLayout.ALIGN_PARENT_TOP);
            layoutParams.addRule(RelativeLayout.BELOW, R.id.toolbarView);
            setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
            root.setBackgroundColor(ui.pageBackground);
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            decorView.setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
        }
        mGeckoView.setLayoutParams(layoutParams);
        // Recompute window insets so the layout matches the bars actually on screen.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT_WATCH) {
            decorView.requestApplyInsets();
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN) {
            decorView.requestFitSystemWindows();
        }
        root.requestLayout();
    }

    private void removeRelativeLayoutRule(RelativeLayout.LayoutParams layoutParams, int rule) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1) {
            layoutParams.removeRule(rule);
        } else {
            layoutParams.addRule(rule, 0);
        }
    }

    private boolean isAlwaysFullScreen() {
        return fullScreenMode || intentFullScreen;
    }

    private void applyFullScreenFromIntent(Intent intent) {
        if (intent != null && intent.hasExtra(EXTRA_FULLSCREEN)) {
            intentFullScreen = intent.getBooleanExtra(EXTRA_FULLSCREEN, false);
        }
    }

    private void hideSystemBars() {
        getWindow().getDecorView().setSystemUiVisibility(FULLSCREEN_UI_FLAGS);
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        if (browserFullScreen) {
            hideSystemBars();
        }
        if (reopenOnResume) {
            reopenCurrentPage();
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && browserFullScreen) {
            hideSystemBars();
        }
    }

    private void setupUrlEditText() {
        urlEditText = findViewById(R.id.urlEditText);

        urlEditText.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView exampleView, int actionId, KeyEvent event) {
                // Hardware Enter fires DOWN and UP; load only once.
                if (event == null || event.getAction() == KeyEvent.ACTION_DOWN) {
                    commitURL(urlEditText.getText().toString());
                }
                return true;
            }
        });
        urlEditText.setOnFocusChangeListener((view, hasFocus) -> setAddressBarExpanded(hasFocus));
        // Inside the field: reload while browsing, clear the text while editing.
        findViewById(R.id.reloadButton).setOnClickListener(view -> {
            if (urlEditText.hasFocus()) {
                urlEditText.setText("");
            } else if (mGeckoSession != null) {
                mGeckoSession.reload();
            }
        });
    }

    /** Collapsed bar shows only the domain; the full address appears while editing. */
    private static String displayUrl(String url) {
        if (url == null) {
            return "";
        }
        if (url.regionMatches(true, 0, "http://", 0, 7)
                || url.regionMatches(true, 0, "https://", 0, 8)) {
            Uri parsed = Uri.parse(url);
            String host = parsed.getHost();
            if (host != null && !host.isEmpty()) {
                return parsed.getPort() > 0 ? host + ":" + parsed.getPort() : host;
            }
        }
        return url;
    }

    private boolean addressBarExpanded;

    private void setAddressBarExpanded(boolean expanded) {
        if (expanded == addressBarExpanded) {
            return;
        }
        addressBarExpanded = expanded;
        int visibility = expanded ? View.GONE : View.VISIBLE;
        findViewById(R.id.browserBackButton).setVisibility(visibility);
        findViewById(R.id.toolbarDivider1).setVisibility(visibility);
        findViewById(R.id.browserForwardButton).setVisibility(visibility);
        findViewById(R.id.tabsButtonFrame).setVisibility(visibility);
        findViewById(R.id.toolbarDivider2).setVisibility(visibility);
        findViewById(R.id.bookmarksButton).setVisibility(visibility);
        if (isMenuButtonShown()) {
            findViewById(R.id.settingsButton).setVisibility(visibility);
        }
        ImageView actionButton = findViewById(R.id.reloadButton);
        actionButton.setImageDrawable(androidx.appcompat.content.res.AppCompatResources
                .getDrawable(this, expanded ? R.drawable.ic_nav_clear : R.drawable.ic_nav_reload));
        actionButton.setContentDescription(getString(expanded
                ? R.string.dialog_cancel : R.string.reload_page));
        if (expanded) {
            urlEditText.setText(currentPageUrl == null || "about:blank".equals(currentPageUrl)
                    ? "" : currentPageUrl);
            urlEditText.post(urlEditText::selectAll);
        } else {
            hideSuggestions();
            urlEditText.setText(displayUrl(currentPageUrl));
            hideKeyboard(this);
        }
    }

    private void commitURL(String url) {
        String address = url == null ? "" : url.trim();
        boolean hasScheme = address.matches("^[a-zA-Z][a-zA-Z0-9+.-]*://.*")
                || address.matches("^(about|data|file|javascript|mailto):.*");
        if (address.isEmpty()) {
            mGeckoSession.loadUri(INITIAL_URL);
        } else if (hasScheme
                || ((address.contains(".") || address.equalsIgnoreCase("localhost"))
                && !address.contains(" "))) {
            if (!hasScheme) {
                address = "https://" + address;
            }
            mGeckoSession.loadUri(address);
        } else {
            mGeckoSession.loadUri(SEARCH_URI_BASE + Uri.encode(address));
        }

        hideSuggestions();
        mGeckoView.requestFocus();
        hideKeyboard(this);
    }

    private void refreshTabCount() {
        TextView tabsCountView = findViewById(R.id.tabsCountView);
        tabsCountView.setText("" + tabURLs.length);
    }

    // ---- Auto-hide address bar ---------------------------------------------------------

    private int lastScrollY;
    private int scrollTravel;
    private boolean toolbarAutoHidden;

    private void onPageScrolled(int scrollY) {
        int delta = scrollY - lastScrollY;
        lastScrollY = scrollY;
        if (!autoHideBar || browserFullScreen || addressBarExpanded || delta == 0) {
            return;
        }
        if ((delta > 0) != (scrollTravel > 0)) {
            scrollTravel = 0;
        }
        scrollTravel += delta;
        if (scrollY <= dp(8)) {
            setToolbarAutoHidden(false);
        } else if (scrollTravel > dp(48)) {
            setToolbarAutoHidden(true);
        } else if (scrollTravel < -dp(24)) {
            setToolbarAutoHidden(false);
        }
    }

    private void setToolbarAutoHidden(boolean hidden) {
        if (hidden == toolbarAutoHidden || browserFullScreen) {
            return;
        }
        toolbarAutoHidden = hidden;
        findViewById(R.id.toolbarView).setVisibility(hidden ? View.GONE : View.VISIBLE);
        if (hidden) {
            mProgressView.setVisibility(View.GONE);
        }
    }

    private void showToolbarForAutoHide() {
        scrollTravel = 0;
        setToolbarAutoHidden(false);
    }

    // ---- Address bar suggestions ------------------------------------------------------

    private ListView suggestionsList;
    /** Rows: {kind, label, detail, target}; kind = history | bookmark | search. */
    private final ArrayList<String[]> suggestionRows = new ArrayList<>();
    private BaseAdapter suggestionsAdapter;
    private int suggestionRequest;
    private final Handler suggestionsHandler = new Handler(Looper.getMainLooper());
    private org.mozilla.geckoview.GeckoWebExecutor webExecutor;

    private void setupSuggestions() {
        suggestionsList = findViewById(R.id.suggestionsList);
        suggestionsList.setBackgroundColor(ui.cardBackground);
        suggestionsList.setDivider(new android.graphics.drawable.ColorDrawable(ui.separator));
        suggestionsList.setDividerHeight(Math.max(1, dp(1) / 2));
        suggestionsAdapter = new BaseAdapter() {
            @Override public int getCount() { return suggestionRows.size(); }
            @Override public Object getItem(int position) { return suggestionRows.get(position); }
            @Override public long getItemId(int position) { return position; }

            @Override
            public View getView(int position, View convertView, android.view.ViewGroup parent) {
                String[] row = suggestionRows.get(position);
                LinearLayout view = new LinearLayout(MainActivity.this);
                view.setOrientation(LinearLayout.HORIZONTAL);
                view.setGravity(Gravity.CENTER_VERTICAL);
                view.setPadding(dp(14), 0, dp(14), 0);
                view.setMinimumHeight(dp(52));
                ImageView icon = new ImageView(MainActivity.this);
                int iconRes = "history".equals(row[0]) ? R.drawable.ic_menu_history
                        : "bookmark".equals(row[0]) ? R.drawable.ic_menu_bookmarks
                        : R.drawable.ic_suggest_search;
                icon.setImageDrawable(androidx.appcompat.content.res.AppCompatResources
                        .getDrawable(MainActivity.this, iconRes));
                icon.setColorFilter(ui.secondaryText);
                view.addView(icon, new LinearLayout.LayoutParams(dp(20), dp(20)));
                LinearLayout texts = new LinearLayout(MainActivity.this);
                texts.setOrientation(LinearLayout.VERTICAL);
                texts.setPadding(dp(14), dp(6), 0, dp(6));
                TextView label = new TextView(MainActivity.this);
                label.setText(row[1]);
                label.setTextSize(16);
                label.setTextColor(ui.primaryText);
                label.setSingleLine(true);
                label.setEllipsize(android.text.TextUtils.TruncateAt.END);
                texts.addView(label);
                if (row[2] != null && !row[2].isEmpty()) {
                    TextView detail = new TextView(MainActivity.this);
                    detail.setText(row[2]);
                    detail.setTextSize(12);
                    detail.setTextColor(ui.accent);
                    detail.setSingleLine(true);
                    detail.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    texts.addView(detail);
                }
                view.addView(texts, new LinearLayout.LayoutParams(0,
                        LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                return view;
            }
        };
        suggestionsList.setAdapter(suggestionsAdapter);
        suggestionsList.setOnItemClickListener((parent, view, position, id) -> {
            String target = suggestionRows.get(position)[3];
            hideSuggestions();
            commitURL(target);
        });
        urlEditText.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }

            @Override
            public void afterTextChanged(android.text.Editable text) {
                scheduleSuggestions(text.toString());
            }
        });
    }

    private void scheduleSuggestions(final String text) {
        suggestionsHandler.removeCallbacksAndMessages(null);
        final String query = text.trim();
        if (!addressBarExpanded || query.isEmpty() || query.equals(currentPageUrl)) {
            hideSuggestions();
            return;
        }
        suggestionsHandler.postDelayed(() -> loadSuggestions(query), 180);
    }

    private void loadSuggestions(final String query) {
        final int request = ++suggestionRequest;
        final ArrayList<String[]> local = new ArrayList<>();
        java.util.HashSet<String> seen = new java.util.HashSet<>();
        String lower = query.toLowerCase(java.util.Locale.getDefault());
        JSONArray favorites = readFavorites();
        for (int i = 0; i < favorites.length() && local.size() < 2; i++) {
            JSONObject favorite = favorites.optJSONObject(i);
            if (favorite == null) {
                continue;
            }
            String url = favorite.optString("url");
            String title = favorite.optString("title", url);
            if ((url.toLowerCase(java.util.Locale.getDefault()).contains(lower)
                    || title.toLowerCase(java.util.Locale.getDefault()).contains(lower))
                    && seen.add(url)) {
                local.add(new String[]{"bookmark", title, url, url});
            }
        }
        if (!isPrivateMode()) {
            for (HistoryStore.Entry entry : HistoryStore.get(this).search(query, 4)) {
                if (seen.add(entry.url)) {
                    local.add(new String[]{"history",
                            entry.title == null || entry.title.isEmpty() ? entry.url : entry.title,
                            entry.url, entry.url});
                }
            }
        }
        showSuggestions(local);
        boolean looksLikeAddress = query.contains("://")
                || (query.contains(".") && !query.contains(" "));
        if (searchSuggestions && !isPrivateMode() && !looksLikeAddress) {
            fetchSearchSuggestions(query, request, local);
        }
    }

    /** Search-engine suggestions, fetched through Gecko (modern TLS even on Android 4.4). */
    private void fetchSearchSuggestions(final String query, final int request,
            final ArrayList<String[]> local) {
        if (webExecutor == null) {
            webExecutor = new org.mozilla.geckoview.GeckoWebExecutor(sGeckoRuntime);
        }
        String base = SEARCH_URI_BASE.contains("google.")
                ? "https://suggestqueries.google.com/complete/search?client=firefox&q="
                : SEARCH_URI_BASE.contains("bing.")
                ? "https://api.bing.com/osjson.aspx?query="
                : "https://duckduckgo.com/ac/?type=list&q=";
        try {
            webExecutor.fetch(new org.mozilla.geckoview.WebRequest(base + Uri.encode(query)))
                    .accept(response -> new Thread(() -> {
                        final ArrayList<String[]> rows = new ArrayList<>(local);
                        try {
                            if (response.body != null) {
                                java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
                                byte[] buffer = new byte[4096];
                                int read;
                                while ((read = response.body.read(buffer)) > 0) {
                                    bytes.write(buffer, 0, read);
                                }
                                response.body.close();
                                JSONArray list = new JSONArray(bytes.toString("UTF-8")).getJSONArray(1);
                                for (int i = 0; i < list.length() && i < 5; i++) {
                                    String phrase = list.optString(i, "");
                                    if (!phrase.isEmpty()) {
                                        rows.add(new String[]{"search", phrase, "", phrase});
                                    }
                                }
                            }
                        } catch (Exception e) {
                            Log.d("GeckoBrowser", "Search suggestions unavailable", e);
                        }
                        suggestionsHandler.post(() -> {
                            if (request == suggestionRequest && addressBarExpanded) {
                                showSuggestions(rows);
                            }
                        });
                    }).start(), error -> Log.d("GeckoBrowser", "Suggestion request failed", error));
        } catch (Exception e) {
            Log.d("GeckoBrowser", "Suggestion request failed", e);
        }
    }

    private void showSuggestions(ArrayList<String[]> rows) {
        suggestionRows.clear();
        suggestionRows.addAll(rows);
        suggestionsAdapter.notifyDataSetChanged();
        suggestionsList.setVisibility(rows.isEmpty() ? View.GONE : View.VISIBLE);
        if (!rows.isEmpty()) {
            suggestionsList.bringToFront();
        }
    }

    private void hideSuggestions() {
        suggestionRequest++;
        suggestionsHandler.removeCallbacksAndMessages(null);
        if (suggestionsList != null) {
            suggestionsList.setVisibility(View.GONE);
        }
    }

    private void hideKeyboard(Activity activity) {
        InputMethodManager imm = (InputMethodManager) activity.getSystemService(Activity.INPUT_METHOD_SERVICE);
        //Find the currently focused view, so we can grab the correct window token from it.
        View view = activity.getCurrentFocus();
        //If no view currently has focus, create a new one, just so we can grab a window token from it
        if (view == null) {
            view = new View(activity);
        }
        imm.hideSoftInputFromWindow(view.getWindowToken(), 0);
    }

    private void updateSslIndicator(String url,
            GeckoSession.ProgressDelegate.SecurityInformation securityInfo) {
        boolean isHttps = url != null && url.regionMatches(true, 0, "https://", 0, 8);
        boolean isHttp = url != null && url.regionMatches(true, 0, "http://", 0, 7);

        if (isHttp) {
            showSslIndicator(R.color.sslInsecure, R.string.ssl_insecure);
        } else if (!isHttps) {
            sslIndicatorView.setVisibility(View.GONE);
            sslStatusMessage = getString(R.string.ssl_unknown);
            sslIndicatorView.setContentDescription(sslStatusMessage);
        } else if (securityInfo == null) {
            showSslIndicator(R.color.sslWarning, R.string.ssl_warning);
        } else if (!securityInfo.isSecure || securityInfo.isException
                || securityInfo.mixedModeActive
                == GeckoSession.ProgressDelegate.SecurityInformation.CONTENT_LOADED
                || securityInfo.mixedModePassive
                == GeckoSession.ProgressDelegate.SecurityInformation.CONTENT_LOADED) {
            showSslIndicator(R.color.sslWarning, R.string.ssl_warning);
        } else {
            showSslIndicator(R.color.sslSecure, R.string.ssl_secure);
        }
    }

    private void showSslIndicator(int colorResource, int messageResource) {
        sslIndicatorView.setColorFilter(getResources().getColor(colorResource));
        sslIndicatorView.setContentDescription(getString(messageResource));
        sslIndicatorView.setVisibility(View.VISIBLE);
        sslStatusMessage = getString(messageResource);
    }

    @Override
    protected void onDestroy() {
        downloadsHandler.removeCallbacksAndMessages(null);
        if (sActiveInstance != this) {
            // A newer activity already owns the shared sessions; only drop our view.
            if (mGeckoView != null && mGeckoView.getSession() == mGeckoSession) {
                mGeckoView.releaseSession();
            }
            super.onDestroy();
            return;
        }
        sActiveInstance = null;
        for (GeckoSession other : tabSessions) {
            if (other != null && other != mGeckoSession) {
                other.close();
            }
        }
        tabSessions.clear();
        closeNormalSessions();
        boolean keepMediaSession = geckoMediaSession != null
                && geckoMediaSession.isActive()
                && mediaPlaybackState == PlaybackStateCompat.STATE_PLAYING;
        if (keepMediaSession && mGeckoSession != null) {
            if (mGeckoView != null) {
                mGeckoView.releaseSession();
            }
            sRetainedSession = mGeckoSession;
        } else {
            if (mGeckoSession != null) {
                mGeckoSession.close();
            }
            if (androidMediaSession != null) {
                androidMediaSession.setActive(false);
                androidMediaSession.release();
                sAndroidMediaSession = null;
                MediaButtonEventReceiver.mediaSession = null;
                androidMediaSession = null;
            }
            sRetainedSession = null;
            sGeckoMediaSession = null;
            dismissMediaNotification();
            releaseMusicAudioFocus();
        }
        super.onDestroy();
    }

    @Override
    protected void onPause() {
        if (isPrivateMode()) {
            // Private tabs are never written to disk.
            privateTabs = tabURLs.clone();
            privateActiveTab = activeTab;
        }
        if (isFinishing() && clearTabsOnExit()) {
            saveSingleHomeTab();
        } else if (!isPrivateMode()) {
            saveTabs();
        }
        super.onPause();
        resumed = false;
    }

    private boolean clearTabsOnExit() {
        return getSharedPreferences("settingsPrefs", MODE_PRIVATE)
                .getBoolean("clearTabsOnExit", false);
    }

    private void saveTabs() {
        JSONArray savedTabs = new JSONArray();
        if (tabURLs != null) {
            for (String tabURL : tabURLs) {
                savedTabs.put(tabURL);
            }
        }
        getSharedPreferences("dataPrefs", MODE_PRIVATE).edit()
                .putString("tabURLs", savedTabs.toString())
                .putInt("activeTab", activeTab)
                .commit();
    }

    private void saveSingleHomeTab() {
        tabURLs = new String[]{homepageForNewTabs ? INITIAL_URL : "about:blank"};
        activeTab = 0;
        saveTabs();
    }

    private void applyPageProgress(int progress) {
        mProgressView.setProgress(progress);
        if (progress > 0 && progress < 100) {
            if (!browserFullScreen && !toolbarAutoHidden) {
                mProgressView.setVisibility(View.VISIBLE);
            }
            if (hideWhiteSplash) {
                mGeckoView.setVisibility(View.INVISIBLE);
            }
        } else {
            mProgressView.setVisibility(View.GONE);
            mGeckoView.setVisibility(View.VISIBLE);
        }
    }

    private class createProgressDelegate implements GeckoSession.ProgressDelegate {

        @Override
        public void onPageStart(GeckoSession session, String url) {
            TabState state = tabState(session);
            state.url = url;
            state.title = null;
            state.loading = true;
            state.security = null;
            int index = tabIndexOf(session);
            if (index >= 0 && tabURLs != null && index < tabURLs.length) {
                tabURLs[index] = url;
            }
            if (session != mGeckoSession) {
                return;
            }
            showToolbarForAutoHide();
            if (!urlEditText.hasFocus()) {
                // Don't overwrite what the user is typing.
                urlEditText.setText(displayUrl(url));
            }
            currentPageUrl = url;
            pageLoading = true;
            updateBookmarkButton();
            currentPageTitle = null;
            updateSslIndicator(url, null);
            refreshTabCount();
        }

        @Override
        public void onPageStop(GeckoSession session, boolean success) {
            TabState state = tabState(session);
            state.loading = false;
            // Recorded here so intermediate redirect URLs don't end up in history.
            if (success) {
                recordHistory(session, state.url);
                if (state.title != null && !isPrivate(session)) {
                    HistoryStore.get(MainActivity.this).updateTitle(state.url, state.title);
                }
            }
            if (session != mGeckoSession) {
                return;
            }
            pageLoading = false;
            // Full-screen pixel readback is slow with software rendering; in lite mode
            // previews are only taken when the tab switcher opens.
            if (success && !isLiteMode(MainActivity.this)) {
                captureCurrentTabPreview();
            }
        }

        @Override
        public void onSecurityChange(GeckoSession session,
                GeckoSession.ProgressDelegate.SecurityInformation securityInfo) {
            tabState(session).security = securityInfo;
            if (session == mGeckoSession) {
                updateSslIndicator(currentPageUrl, securityInfo);
            }
        }

        @Override
        public void onProgressChange(GeckoSession session, int progress) {
            tabState(session).progress = progress;
            if (session == mGeckoSession) {
                applyPageProgress(progress);
            }
        }
    }

}


