package com.example.geckobrowser;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.core.app.NotificationCompat;

import org.json.JSONObject;
import org.mozilla.geckoview.GeckoRuntime;
import org.mozilla.geckoview.GeckoWebExecutor;
import org.mozilla.geckoview.WebRequest;
import org.mozilla.geckoview.WebResponse;

import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Every 10 hours while the browser is running: downloads newer site rules and looks for a
 * newer release on GitHub. Uses Gecko's network stack, because old Android versions cannot
 * open a connection to GitHub themselves.
 */
final class OnlineUpdates {

    static final String REPOSITORY = "Basket5125/Gecko-Browser";
    private static final String RELEASE_API =
            "https://api.github.com/repos/" + REPOSITORY + "/releases/latest";
    private static final String RELEASE_PAGE = "https://github.com/" + REPOSITORY + "/releases/";
    private static final long INTERVAL_MS = 10 * 60 * 60 * 1000L;
    private static final long FIRST_CHECK_MS = 20 * 1000L;
    private static final long RETRY_MS = 30 * 60 * 1000L;
    private static final int TIMEOUT_MS = 30000;
    private static final String PREFS = "onlineUpdates";
    private static final int NOTIFICATION_ID = 1051;
    private static final String CHANNEL = "updates";

    /** Result of a rules update; runs on the UI thread. */
    interface Done {
        void run(boolean ok);
    }

    private static final Handler handler = new Handler(Looper.getMainLooper());
    private static Runnable timer;

    private OnlineUpdates() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Starts the timer (once per process). */
    static void schedule(Context activity, final GeckoRuntime runtime, final Runnable onNewRules) {
        final Context context = activity.getApplicationContext();
        if (timer != null) {
            handler.removeCallbacks(timer);
        }
        timer = new Runnable() {
            @Override
            public void run() {
                long since = System.currentTimeMillis() - prefs(context).getLong("lastCheck", 0);
                if (since >= 0 && since < INTERVAL_MS) {
                    handler.postDelayed(this, INTERVAL_MS - since + 1000);
                    return;
                }
                checkRelease(context, runtime);
                updateRules(context, runtime, onNewRules, ok -> { });
                handler.postDelayed(this, RETRY_MS); // finds out then whether it worked
            }
        };
        handler.postDelayed(timer, FIRST_CHECK_MS);
    }

    private static String download(GeckoRuntime runtime, String url) throws IOException {
        WebResponse response = null;
        try {
            response = new GeckoWebExecutor(runtime).fetch(
                    new WebRequest.Builder(url).cacheMode(WebRequest.CACHE_MODE_NO_CACHE).build(),
                    GeckoWebExecutor.FETCH_FLAGS_ANONYMOUS).poll(TIMEOUT_MS);
            if (response == null || response.statusCode != 200 || response.body == null) {
                throw new IOException("HTTP " + (response == null ? "no response" : response.statusCode));
            }
            response.setReadTimeoutMillis(TIMEOUT_MS);
            return SiteRules.read(response.body);
        } catch (IOException e) {
            throw e;
        } catch (Throwable e) {
            throw new IOException(String.valueOf(e));
        } finally {
            if (response != null && response.body != null) {
                response.body.close();
            }
        }
    }

    static void updateRules(final Context activity, final GeckoRuntime runtime,
            final Runnable onNewRules, final Done done) {
        final Context context = activity.getApplicationContext();
        new Thread(() -> {
            boolean ok = false;
            boolean changed = false;
            try {
                changed = SiteRules.store(context, download(runtime, SiteRules.URL));
                ok = true;
                prefs(context).edit().putLong("lastCheck", System.currentTimeMillis()).apply();
            } catch (IOException e) {
                Log.w("GeckoBrowser", "Site rules not updated: " + e.getMessage());
            }
            final boolean result = ok;
            final boolean notify = changed;
            handler.post(() -> {
                if (notify && onNewRules != null) {
                    onNewRules.run();
                }
                done.run(result);
            });
        }, "site-rules").start();
    }

    private static void checkRelease(final Context context, final GeckoRuntime runtime) {
        if (!isReleaseCheckOn(context)) {
            return;
        }
        new Thread(() -> {
            try {
                JSONObject release = new JSONObject(download(runtime, RELEASE_API));
                String tag = release.getString("tag_name");
                String installed = context.getPackageManager()
                        .getPackageInfo(context.getPackageName(), 0).versionName;
                if (isNewer(tag, installed)
                        && !tag.equals(prefs(context).getString("notified", ""))) {
                    handler.post(() -> notifyRelease(context, tag));
                }
            } catch (Exception e) {
                Log.w("GeckoBrowser", "Release check failed: " + e.getMessage());
            }
        }, "release-check").start();
    }

    static boolean isReleaseCheckOn(Context context) {
        return context.getSharedPreferences("settingsPrefs", Context.MODE_PRIVATE)
                .getBoolean("notifyUpdates", true);
    }

    /**
     * Compares the leading numbers, then betas: "v0.10.0" is newer than "0.9.1-gecko118...",
     * "v1.0" than "1.0-beta2", and that than "1.0-beta-gecko162...".
     */
    static boolean isNewer(String candidate, String installed) {
        int[] a = numbers(candidate);
        int[] b = numbers(installed);
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            int x = i < a.length ? a[i] : 0;
            int y = i < b.length ? b[i] : 0;
            if (x != y) {
                return x > y;
            }
        }
        return beta(candidate) > beta(installed);
    }

    /** Number of the beta ("-beta" is the first), or the highest number for a full release. */
    private static int beta(String version) {
        Matcher m = Pattern.compile("^v?[\\d.]+-beta\\.?(\\d{0,8})(?:-|$)").matcher(version);
        if (!m.find()) {
            return Integer.MAX_VALUE;
        }
        return m.group(1).isEmpty() ? 1 : Integer.parseInt(m.group(1));
    }

    private static int[] numbers(String version) {
        Matcher m = Pattern.compile("^v?(\\d{1,8}(?:\\.\\d{1,8})*)").matcher(version);
        if (!m.find()) {
            return new int[0];
        }
        String[] parts = m.group(1).split("\\.");
        int[] out = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            out[i] = Integer.parseInt(parts[i]);
        }
        return out;
    }

    private static void notifyRelease(Context context, String tag) {
        NotificationManager manager =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(new NotificationChannel(CHANNEL,
                    context.getString(R.string.updates_channel),
                    NotificationManager.IMPORTANCE_DEFAULT));
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && !manager.areNotificationsEnabled()) {
            return; // tell the user once notifications are allowed
        }
        Intent open = new Intent(context, MainActivity.class).setAction(Intent.ACTION_VIEW)
                .setData(Uri.parse(RELEASE_PAGE + "tag/" + Uri.encode(tag)))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        Notification notification = new NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle(context.getString(R.string.update_available, tag))
                .setContentText(context.getString(R.string.update_available_text))
                .setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(context, 3, open, flags))
                .build();
        manager.notify(NOTIFICATION_ID, notification);
        prefs(context).edit().putString("notified", tag).apply();
    }
}
