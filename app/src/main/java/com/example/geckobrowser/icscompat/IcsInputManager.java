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
import android.hardware.input.InputManager;
import android.os.Build;
import android.os.Handler;

import java.util.HashMap;
import java.util.Map;

/**
 * Android 4.0 (API 14-15) compatible replacement for {@link android.hardware.input.InputManager}.
 * Delegates to the real framework InputManager on API 16+, and acts as a safe no-op on ICS.
 */
public final class IcsInputManager {
    public interface InputDeviceListener {
        void onInputDeviceAdded(int deviceId);
        void onInputDeviceRemoved(int deviceId);
        void onInputDeviceChanged(int deviceId);
    }

    private static final IcsInputManager NOOP = new IcsInputManager(null);

    private final Object mDelegate; // V16Bridge on API 16+, null on ICS

    private IcsInputManager(Object delegate) {
        mDelegate = delegate;
    }

    public static IcsInputManager wrap(Object systemService) {
        if (Build.VERSION.SDK_INT >= 16 && systemService != null) {
            return new IcsInputManager(new V16Bridge(systemService));
        }
        return NOOP;
    }

    public void registerInputDeviceListener(InputDeviceListener listener, Handler handler) {
        if (mDelegate != null && listener != null && Build.VERSION.SDK_INT >= 16) {
            ((V16Bridge) mDelegate).register(listener, handler);
        }
    }

    public void unregisterInputDeviceListener(InputDeviceListener listener) {
        if (mDelegate != null && listener != null && Build.VERSION.SDK_INT >= 16) {
            ((V16Bridge) mDelegate).unregister(listener);
        }
    }

    @TargetApi(16)
    private static final class V16Bridge {
        private final InputManager mInputManager;
        private final Map<InputDeviceListener, InputManager.InputDeviceListener> mAdapters = new HashMap<>();

        V16Bridge(Object systemService) {
            mInputManager = (InputManager) systemService;
        }

        synchronized void register(final InputDeviceListener listener, Handler handler) {
            InputManager.InputDeviceListener adapter = mAdapters.get(listener);
            if (adapter == null) {
                adapter = new InputManager.InputDeviceListener() {
                    @Override
                    public void onInputDeviceAdded(int deviceId) {
                        listener.onInputDeviceAdded(deviceId);
                    }

                    @Override
                    public void onInputDeviceRemoved(int deviceId) {
                        listener.onInputDeviceRemoved(deviceId);
                    }

                    @Override
                    public void onInputDeviceChanged(int deviceId) {
                        listener.onInputDeviceChanged(deviceId);
                    }
                };
                mAdapters.put(listener, adapter);
            }
            mInputManager.registerInputDeviceListener(adapter, handler);
        }

        synchronized void unregister(InputDeviceListener listener) {
            InputManager.InputDeviceListener adapter = mAdapters.remove(listener);
            if (adapter != null) {
                mInputManager.unregisterInputDeviceListener(adapter);
            }
        }
    }
}
