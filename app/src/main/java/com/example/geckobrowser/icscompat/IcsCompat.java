/*
 * MIT License
 *
 * Copyright (c) 2026 Lynden Lewis
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */
package com.example.geckobrowser.icscompat;

import android.annotation.TargetApi;
import android.app.ActivityManager;
import android.content.ClipData;
import android.graphics.SurfaceTexture;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.accessibility.AccessibilityEvent;

import java.io.BufferedReader;
import java.io.FileReader;
import java.io.IOException;

/**
 * Static compatibility shims for Android 4.1 (API 16) framework APIs invoked by GeckoView 118.
 */
public final class IcsCompat {
    private static volatile long sCachedTotalMem = -1L;

    private IcsCompat() {}

    public static long getTotalMem(ActivityManager.MemoryInfo info) {
        if (Build.VERSION.SDK_INT >= 16) {
            return V16.getTotalMem(info);
        }
        long cached = sCachedTotalMem;
        if (cached > 0L) {
            return cached;
        }
        long mem = readProcMemTotalBytes();
        sCachedTotalMem = mem;
        return mem;
    }

    private static long readProcMemTotalBytes() {
        BufferedReader br = null;
        try {
            br = new BufferedReader(new FileReader("/proc/meminfo"));
            String line;
            while ((line = br.readLine()) != null) {
                if (line.startsWith("MemTotal:")) {
                    String[] parts = line.trim().split("\\s+");
                    if (parts.length >= 2) {
                        return Long.parseLong(parts[1]) * 1024L;
                    }
                    break;
                }
            }
        } catch (Exception ignored) {
            // Fall through to safe default.
        } finally {
            if (br != null) {
                try {
                    br.close();
                } catch (IOException ignored) {
                }
            }
        }
        return 512L * 1024L * 1024L;
    }

    public static ClipData newHtmlText(CharSequence label, CharSequence text, String htmlText) {
        if (Build.VERSION.SDK_INT >= 16) {
            return V16.newHtmlText(label, text, htmlText);
        }
        return ClipData.newPlainText(label, text);
    }

    public static String getHtmlText(ClipData.Item item) {
        if (Build.VERSION.SDK_INT >= 16 && item != null) {
            return V16.getHtmlText(item);
        }
        return null;
    }

    public static void detachFromGLContext(SurfaceTexture st) {
        if (Build.VERSION.SDK_INT >= 16 && st != null) {
            V16.detachFromGLContext(st);
        }
    }

    public static void attachToGLContext(SurfaceTexture st, int texName) {
        if (Build.VERSION.SDK_INT >= 16 && st != null) {
            V16.attachToGLContext(st, texName);
        }
    }

    public static void setAccessibilityEventSource(AccessibilityEvent event, View root, int virtualDescendantId) {
        if (Build.VERSION.SDK_INT >= 16 && event != null) {
            V16.setSource(event, root, virtualDescendantId);
        } else if (event != null) {
            event.setSource(root);
        }
    }

    public static boolean performAccessibilityAction(View view, int action, Bundle arguments) {
        if (Build.VERSION.SDK_INT >= 16 && view != null) {
            return V16.performAccessibilityAction(view, action, arguments);
        }
        return false;
    }

    public static void setImportantForAccessibility(View view, int mode) {
        if (Build.VERSION.SDK_INT >= 16 && view != null) {
            V16.setImportantForAccessibility(view, mode);
        }
    }

    public static void postInvalidateOnAnimation(View view) {
        if (view == null) {
            return;
        }
        if (Build.VERSION.SDK_INT >= 16) {
            V16.postInvalidateOnAnimation(view);
        } else {
            view.postInvalidate();
        }
    }

    public static boolean isJellyBeanOrLater() {
        return Build.VERSION.SDK_INT >= 16;
    }

    @TargetApi(16)
    private static final class V16 {
        static long getTotalMem(ActivityManager.MemoryInfo info) {
            return info.totalMem;
        }

        static ClipData newHtmlText(CharSequence label, CharSequence text, String htmlText) {
            return ClipData.newHtmlText(label, text, htmlText);
        }

        static String getHtmlText(ClipData.Item item) {
            return item.getHtmlText();
        }

        static void detachFromGLContext(SurfaceTexture st) {
            st.detachFromGLContext();
        }

        static void attachToGLContext(SurfaceTexture st, int texName) {
            st.attachToGLContext(texName);
        }

        static void setSource(AccessibilityEvent event, View root, int virtualDescendantId) {
            event.setSource(root, virtualDescendantId);
        }

        static boolean performAccessibilityAction(View view, int action, Bundle arguments) {
            return view.performAccessibilityAction(action, arguments);
        }

        static void setImportantForAccessibility(View view, int mode) {
            view.setImportantForAccessibility(mode);
        }

        static void postInvalidateOnAnimation(View view) {
            view.postInvalidateOnAnimation();
        }
    }
}
