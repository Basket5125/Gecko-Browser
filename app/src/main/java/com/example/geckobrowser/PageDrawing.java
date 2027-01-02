package com.example.geckobrowser;

import android.app.ActivityManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.util.List;

/** Chooses whether the graphics chip or the CPU draws pages. */
final class PageDrawing {
    static final String AUTO = "auto";
    static final String GPU = "gpu";
    static final String CPU = "cpu";

    private static final String UNFINISHED_STARTS = "gpuUnfinishedStarts";
    /** This many starts in a row without a drawn page mean that the driver crashes. */
    private static final int MAX_UNFINISHED_STARTS = 2;

    private static final String GPU_DIED = "gpuDied";
    /** So long after the first page the GPU process must still be the same one. */
    private static final long TRIAL_MS = 10000;

    /** This process draws with the GPU and no page has appeared yet. */
    private static boolean gpuUnproven;

    private PageDrawing() {
    }

    static String mode(Context context) {
        return prefs(context).getString("pageDrawing", AUTO);
    }

    /** Call once for each start of the engine: it also counts the starts. */
    static boolean useGpu(Context context) {
        String mode = mode(context);
        boolean gpu = GPU.equals(mode) || AUTO.equals(mode) && isKnownGood(context);
        if (AUTO.equals(mode)
                && prefs(context).getInt(GPU_DIED, 0) >= MAX_UNFINISHED_STARTS) {
            return false;
        }
        int unfinished = prefs(context).getInt(UNFINISHED_STARTS, 0);
        if (!gpu || unfinished >= MAX_UNFINISHED_STARTS) {
            return false;
        }
        prefs(context).edit().putInt(UNFINISHED_STARTS, unfinished + 1).commit();
        gpuUnproven = true;
        return true;
    }

    /** A page has been drawn, so the driver works. */
    static void drawn(Context context) {
        // When the CPU has drawn it, stay with the CPU until the setting changes.
        if (gpuUnproven) {
            gpuUnproven = false;
            prefs(context).edit().putInt(UNFINISHED_STARTS, 0).apply();
            watchGpuProcess(context);
        }
    }

    /**
     * From Android 5 on, a driver that crashes takes only the GPU process with it: the engine
     * starts that process again and again, and the browser itself lives on without a picture.
     */
    private static void watchGpuProcess(final Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) {
            return; // there the driver runs in the browser's own process
        }
        final int before = gpuProcess(context);
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            int died = prefs(context).getInt(GPU_DIED, 0);
            if (before == 0 || gpuProcess(context) != before) {
                prefs(context).edit().putInt(GPU_DIED, died + 1).apply();
            } else if (died != 0) {
                prefs(context).edit().remove(GPU_DIED).apply();
            }
        }, TRIAL_MS);
    }

    /** The number of the running GPU process, or 0. */
    private static int gpuProcess(Context context) {
        List<ActivityManager.RunningAppProcessInfo> all = ((ActivityManager)
                context.getSystemService(Context.ACTIVITY_SERVICE)).getRunningAppProcesses();
        if (all != null) {
            for (ActivityManager.RunningAppProcessInfo process : all) {
                if (process.processName.startsWith(context.getPackageName() + ":gpu")) {
                    return process.pid;
                }
            }
        }
        return 0;
    }

    static void forgetFailures(SharedPreferences.Editor editor) {
        editor.remove(UNFINISHED_STARTS).remove(GPU_DIED);
    }

    private static boolean isKnownGood(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            return true;
        }
        // The engine needs OpenGL ES 3. Of the chips in Android 4.4 phones, its shaders have
        // been adapted to Adreno 3xx (this file is that chip's shader compiler).
        ActivityManager manager =
                (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT
                && manager.getDeviceConfigurationInfo().reqGlEsVersion >= 0x30000
                && (new File("/system/vendor/lib/libsc-a3xx.so").exists()
                        || new File("/system/lib/libsc-a3xx.so").exists());
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("settingsPrefs", Context.MODE_PRIVATE);
    }
}
