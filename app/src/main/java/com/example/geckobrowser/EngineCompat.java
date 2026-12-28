package com.example.geckobrowser;

import android.os.Build;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.EditorInfo;

/** Called from the engine library; see EngineFixes in buildSrc. */
public final class EngineCompat {
    private EngineCompat() {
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
}
