package com.example.geckobrowser;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.widget.EditText;
import android.widget.Toast;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.pm.ShortcutInfoCompat;
import androidx.core.content.pm.ShortcutManagerCompat;
import androidx.core.graphics.drawable.IconCompat;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import org.mozilla.geckoview.GeckoWebExecutor;
import org.mozilla.geckoview.WebRequest;

/** Puts a page on the home screen, with the icon of its site. */
final class HomeShortcut {
    private static final int MAX_ICON_BYTES = 1 << 20;
    private static final long ICON_WAIT_MS = 6000;

    private final Activity activity;
    private final int theme;
    private final GeckoWebExecutor web;
    private final Handler main = new Handler(Looper.getMainLooper());

    private Bitmap siteIcon;
    private boolean iconDone;
    private Runnable waiting;

    HomeShortcut(Activity activity, int theme, GeckoWebExecutor web) {
        this.activity = activity;
        this.theme = theme;
        this.web = web;
    }

    void ask(final String url, String title) {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(activity)) {
            Toast.makeText(activity, R.string.home_screen_failed, Toast.LENGTH_LONG).show();
            return;
        }
        loadIcon(Uri.parse(url));
        final EditText name = new EditText(new android.view.ContextThemeWrapper(activity, theme));
        name.setSingleLine(true);
        final String host = Uri.parse(url).getHost();
        name.setText(title == null || title.trim().isEmpty() ? host : title.trim());
        name.setSelectAllOnFocus(true);
        int edge = Math.round(20 * activity.getResources().getDisplayMetrics().density);
        new AlertDialog.Builder(activity, theme).setTitle(R.string.home_screen_name)
                .setView(name, edge, edge / 2, edge, 0)
                .setNegativeButton(R.string.dialog_cancel, null)
                .setPositiveButton(R.string.home_screen_add, (dialog, which) -> {
                    String typed = name.getText().toString().trim();
                    final String label = typed.isEmpty() ? host : typed;
                    waiting = () -> add(url, label);
                    if (iconDone) {
                        runWaiting();
                    } else {
                        main.postDelayed(this::runWaiting, ICON_WAIT_MS);
                    }
                })
                .show();
    }

    private void runWaiting() {
        if (waiting != null) {
            Runnable next = waiting;
            waiting = null;
            next.run();
        }
    }

    private void add(String url, String label) {
        Context context = activity.getApplicationContext();
        Intent open = new Intent(Intent.ACTION_VIEW, Uri.parse(url), context, MainActivity.class);
        boolean added = ShortcutManagerCompat.requestPinShortcut(context,
                new ShortcutInfoCompat.Builder(context, "page:" + url)
                        .setShortLabel(label)
                        .setIcon(IconCompat.createWithBitmap(icon(label)))
                        .setIntent(open).build(), null);
        // From Android 8 on, the system asks and shows the result itself.
        if (!added || android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.O) {
            Toast.makeText(context, added ? R.string.home_screen_added
                    : R.string.home_screen_failed, Toast.LENGTH_SHORT).show();
        }
    }

    /** First the big icon that sites have for home screens, then the small one of their tabs. */
    private void loadIcon(final Uri page) {
        final String site = page.getScheme() + "://" + page.getEncodedAuthority();
        new Thread(() -> {
            Bitmap best = null;
            for (String path : new String[] {"/apple-touch-icon.png", "/favicon.ico"}) {
                best = fetch(site + path);
                if (best != null) {
                    break;
                }
            }
            final Bitmap found = best;
            main.post(() -> {
                siteIcon = found;
                iconDone = true;
                runWaiting();
            });
        }, "shortcut icon").start();
    }

    private Bitmap fetch(String url) {
        try {
            org.mozilla.geckoview.WebResponse response =
                    web.fetch(new WebRequest(url)).poll(ICON_WAIT_MS);
            if (response == null || response.body == null) {
                return null;
            }
            try (InputStream in = response.body) {
                if (response.statusCode != 200) {
                    return null;
                }
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                int read;
                while ((read = in.read(buffer)) > 0) {
                    bytes.write(buffer, 0, read);
                    if (bytes.size() > MAX_ICON_BYTES) {
                        return null;
                    }
                }
                return decode(bytes.toByteArray());
            }
        } catch (Throwable e) { // poll() declares Throwable; without an icon a letter is drawn
            return null;
        }
    }

    private static Bitmap decode(byte[] data) {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, options);
        if (options.outWidth < 16 || options.outHeight < 16) {
            return null;
        }
        options.inJustDecodeBounds = false;
        while (options.outWidth / (options.inSampleSize + 1) > 512) {
            options.inSampleSize++;
        }
        return BitmapFactory.decodeByteArray(data, 0, data.length, options);
    }

    private Bitmap icon(String label) {
        int size = ((ActivityManager) activity.getSystemService(Context.ACTIVITY_SERVICE))
                .getLauncherLargeIconSize();
        Bitmap result = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(result);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        RectF all = new RectF(0, 0, size, size);
        if (siteIcon != null && siteIcon.getWidth() * 2 >= size) {
            canvas.drawBitmap(siteIcon, null, all, paint);
            return result;
        }
        paint.setColor(siteIcon != null ? Color.WHITE : 0xFF2E7D6B);
        canvas.drawRoundRect(all, size / 6f, size / 6f, paint);
        if (siteIcon != null) {
            // A small icon stays sharp in the middle of a tile.
            float edge = size / 4f;
            canvas.drawBitmap(siteIcon, null, new RectF(edge, edge, size - edge, size - edge),
                    paint);
        } else {
            paint.setColor(Color.WHITE);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(size * 0.6f);
            String letter = label.substring(0, label.offsetByCodePoints(0, 1))
                    .toUpperCase(java.util.Locale.getDefault());
            canvas.drawText(letter, size / 2f,
                    size / 2f - (paint.ascent() + paint.descent()) / 2, paint);
        }
        return result;
    }
}
