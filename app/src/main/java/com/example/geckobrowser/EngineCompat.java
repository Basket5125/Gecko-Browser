package com.example.geckobrowser;

import android.media.MediaCodecInfo;
import android.media.MediaCodecInfo.CodecCapabilities;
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

    /**
     * Before Android 4.3 the codecs are not asked, because the question itself crashes on some
     * phones (issue 9). Only H.264 is then taken as possible in hardware, with the usual colours.
     */
    public static CodecCapabilities getCapabilitiesForType(MediaCodecInfo info, String type) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR2) {
            return info.getCapabilitiesForType(type);
        }
        CodecCapabilities result = new CodecCapabilities();
        result.profileLevels = new MediaCodecInfo.CodecProfileLevel[0];
        result.colorFormats = "video/avc".equalsIgnoreCase(type)
                ? new int[] {CodecCapabilities.COLOR_FormatYUV420SemiPlanar} : new int[0];
        return result;
    }
}
