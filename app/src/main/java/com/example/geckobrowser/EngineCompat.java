package com.example.geckobrowser;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.MediaCodecInfo;
import android.media.MediaCodecInfo.CodecCapabilities;
import android.os.Build;
import android.text.TextUtils;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.EditorInfo;
import java.io.File;

/** Called from the engine library; see EngineFixes in buildSrc. */
public final class EngineCompat {
    /** What the codecs of this phone can do; null until {@link #codecs} and in the processes of the pages. */
    private static SharedPreferences codecs;
    /** Starts in a row that asked the codecs and did not get to a page. */
    private static int asked;
    private static boolean counted;

    private EngineCompat() {
    }

    /** The codecs belong to the system, so the answers are good until the system changes. */
    static void codecs(Context context) {
        SharedPreferences p = context.getSharedPreferences("codecs", Context.MODE_PRIVATE);
        String system = Build.FINGERPRINT + " " + new File("/system/etc/media_codecs.xml").lastModified();
        if (!system.equals(p.getString("system", null))) {
            p.edit().clear().putString("system", system).commit();
        }
        codecs = p;
        // On some phones the question kills the browser. After two starts that ended before a page
        // was drawn, the codecs are not asked any more.
        asked = p.getInt("asked", 0);
    }

    /** The first question of this process: counted before it is asked. */
    private static synchronized boolean mayAsk() {
        SharedPreferences p = codecs;
        if (p == null) {
            // A process of the pages: it only looks at what the browser's process has found out.
            Context context = org.mozilla.gecko.GeckoAppShell.getApplicationContext();
            return context == null || context.getSharedPreferences("codecs", Context.MODE_PRIVATE)
                    .getInt("asked", 0) < 2;
        }
        if (counted) {
            return true;
        }
        if (asked >= 2) {
            return false;
        }
        counted = true;
        p.edit().putInt("asked", asked + 1).commit();
        return true;
    }

    /** A page has been drawn, so the questions did no harm. */
    static synchronized void codecsFine() {
        if (counted) {
            counted = false;
            asked = 0;
            codecs.edit().remove("asked").apply();
        }
    }

    public static String[] knownList(String question) {
        SharedPreferences p = codecs;
        String s = p == null ? null : p.getString(question, null);
        return s == null ? null : s.split("\n");
    }

    public static String[] keep(String[] answer, String question) {
        SharedPreferences p = codecs;
        // An empty answer may come from a media server that is just starting.
        if (p != null && answer != null && answer.length > 0) {
            p.edit().putString(question, TextUtils.join("\n", answer)).apply();
        }
        return answer;
    }

    /** 1 yes, 0 no, -1 not known yet. */
    public static int known(String type, boolean encoder) {
        SharedPreferences p = codecs;
        return p == null ? -1 : p.getInt(type + " " + encoder, -1);
    }

    public static boolean yes(int known) {
        return known > 0;
    }

    public static boolean keep(boolean answer, String type, boolean encoder) {
        SharedPreferences p = codecs;
        if (p != null) {
            p.edit().putInt(type + " " + encoder, answer ? 1 : 0).apply();
        }
        return answer;
    }

    public static void setInputType(AccessibilityNodeInfo node, int type) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
            node.setInputType(type);
        }
    }

    public static void setContentMimeTypes(EditorInfo info, String[] types) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1) {
            info.contentMimeTypes = types;
        }
    }

    /**
     * Before Android 4.3, and where it has crashed (see mayAsk), the codecs are not asked, because
     * the question itself crashes on some phones (issue 9). Only H.264 is then taken as possible in hardware, with the usual colours.
     */
    public static CodecCapabilities getCapabilitiesForType(MediaCodecInfo info, String type) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR2 && mayAsk()) {
            return info.getCapabilitiesForType(type);
        }
        CodecCapabilities result = new CodecCapabilities();
        result.profileLevels = new MediaCodecInfo.CodecProfileLevel[0];
        result.colorFormats = "video/avc".equalsIgnoreCase(type)
                ? new int[] {CodecCapabilities.COLOR_FormatYUV420SemiPlanar} : new int[0];
        return result;
    }
}
