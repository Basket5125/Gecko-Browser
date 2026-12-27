package com.example.geckobrowser;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * The font web pages use for plain text. Our GeckoView takes files named "override-*" in the
 * profile's "fonts" directory instead of the phone's Roboto. Some phones ship a Roboto with
 * letters missing, which then come from another font and look out of place.
 */
final class PageFont {
    static final String SYSTEM = "system";
    static final String BUILT_IN = "builtin";
    static final String OWN = "own";

    private static final String[] STYLES = {"Regular", "Bold", "Italic", "BoldItalic"};
    private static final long MAX_BYTES = 30L * 1024 * 1024;

    private PageFont() {
    }

    static String mode(Context context) {
        String mode = prefs(context).getString("pageFont", SYSTEM);
        return OWN.equals(mode) && !ownFile(context).exists() ? SYSTEM : mode;
    }

    /** Web pages may not replace the chosen font with their own (icon fonts still work). */
    static boolean isForced(Context context) {
        return prefs(context).getBoolean("pageFontForce", false) && !SYSTEM.equals(mode(context));
    }

    static File ownFile(Context context) {
        return new File(context.getFilesDir(), "own-font.ttf");
    }

    /** Keeps a copy of the picked file. False when it is not a font Android can read. */
    static boolean importOwn(Context context, InputStream in) throws IOException {
        File target = ownFile(context);
        File part = new File(target.getPath() + ".part");
        try {
            copy(in, part);
            FileInputStream check = new FileInputStream(part);
            byte[] magic = new byte[4];
            int n = check.read(magic);
            check.close();
            int tag = n < 4 ? 0 : (magic[0] & 255) << 24 | (magic[1] & 255) << 16
                    | (magic[2] & 255) << 8 | magic[3] & 255;
            // TrueType, "true" and "OTTO" (OpenType)
            if (tag != 0x00010000 && tag != 0x74727565 && tag != 0x4f54544f) {
                return false;
            }
            Typeface.createFromFile(part);
            return part.renameTo(target);
        } catch (RuntimeException e) {
            return false; // Typeface could not read it
        } finally {
            //noinspection ResultOfMethodCallIgnored
            part.delete();
        }
    }

    /** Puts the chosen font where Gecko looks for it; call before Gecko starts. */
    static void apply(Context context, File profileDir) {
        File dir = new File(profileDir, "fonts");
        String mode = mode(context);
        // The installed files are replaced only when the choice or the browser changed.
        String wanted = mode + (OWN.equals(mode) ? ownFile(context).lastModified() : "")
                + "/" + BuildConfig.VERSION_CODE;
        File[] files = dir.listFiles();
        boolean installed = files != null && files.length > 0;
        if (wanted.equals(prefs(context).getString("pageFontInstalled", ""))
                && installed != SYSTEM.equals(mode)) {
            return;
        }
        for (File file : files == null ? new File[0] : files) {
            if (file.getName().startsWith("override-")) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
        }
        try {
            if (!SYSTEM.equals(mode) && !dir.isDirectory() && !dir.mkdirs()) {
                throw new IOException("Cannot create " + dir);
            }
            if (BUILT_IN.equals(mode)) {
                for (String style : STYLES) {
                    copy(context.getAssets().open("fonts/Roboto-" + style + ".ttf"),
                            new File(dir, "override-" + style + ".ttf"));
                }
            } else if (OWN.equals(mode)) {
                copy(new FileInputStream(ownFile(context)), new File(dir, "override-Own.ttf"));
            }
            prefs(context).edit().putString("pageFontInstalled", wanted).commit();
        } catch (IOException e) {
            android.util.Log.w("GeckoBrowser", "Page font not installed", e);
        }
    }

    private static void copy(InputStream in, File target) throws IOException {
        OutputStream out = new FileOutputStream(target);
        try {
            byte[] buffer = new byte[16384];
            long total = 0;
            for (int n = in.read(buffer); n > 0; n = in.read(buffer)) {
                total += n;
                if (total > MAX_BYTES) {
                    throw new IOException("Font file too big");
                }
                out.write(buffer, 0, n);
            }
        } finally {
            in.close();
            out.close();
        }
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("settingsPrefs", Context.MODE_PRIVATE);
    }
}
