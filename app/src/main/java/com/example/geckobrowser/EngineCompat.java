package com.example.geckobrowser;

import android.os.Build;
import android.view.accessibility.AccessibilityNodeInfo;

/** Called from the engine library; see EngineFixes in buildSrc. */
public final class EngineCompat {
    private EngineCompat() {
    }

    public static void setInputType(AccessibilityNodeInfo node, int type) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
            node.setInputType(type);
        }
    }
}
