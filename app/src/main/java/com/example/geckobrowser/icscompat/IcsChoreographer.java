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
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.Choreographer;

import java.util.HashMap;
import java.util.Map;

/**
 * Android 4.0 (API 14-15) compatible replacement for {@link android.view.Choreographer}.
 * Delegates to the real framework Choreographer on API 16+, and emulates ~60 Hz vsync
 * callbacks on the calling thread's Looper via {@link Handler#postDelayed} on ICS.
 */
public final class IcsChoreographer {
    private static final long ICS_FRAME_DELAY_MS = 16L;

    public interface FrameCallback {
        void doFrame(long frameTimeNanos);
    }

    private static final ThreadLocal<IcsChoreographer> sThreadInstance =
            new ThreadLocal<IcsChoreographer>() {
                @Override
                protected IcsChoreographer initialValue() {
                    if (Build.VERSION.SDK_INT >= 16) {
                        return new IcsChoreographer(new V16Impl());
                    }
                    return new IcsChoreographer(new IcsImpl());
                }
            };

    private interface Impl {
        void postFrameCallback(FrameCallback callback);
        void removeFrameCallback(FrameCallback callback);
    }

    private final Impl mImpl;

    private IcsChoreographer(Impl impl) {
        mImpl = impl;
    }

    public static IcsChoreographer getInstance() {
        return sThreadInstance.get();
    }

    public void postFrameCallback(FrameCallback callback) {
        if (callback != null) {
            mImpl.postFrameCallback(callback);
        }
    }

    public void removeFrameCallback(FrameCallback callback) {
        if (callback != null) {
            mImpl.removeFrameCallback(callback);
        }
    }

    @TargetApi(16)
    private static final class V16Impl implements Impl {
        private final Choreographer mChoreographer = Choreographer.getInstance();
        private final Map<FrameCallback, Choreographer.FrameCallback> mAdapters = new HashMap<>();

        @Override
        public synchronized void postFrameCallback(final FrameCallback callback) {
            Choreographer.FrameCallback adapter = mAdapters.get(callback);
            if (adapter == null) {
                adapter = new Choreographer.FrameCallback() {
                    @Override
                    public void doFrame(long frameTimeNanos) {
                        callback.doFrame(frameTimeNanos);
                    }
                };
                mAdapters.put(callback, adapter);
            }
            mChoreographer.postFrameCallback(adapter);
        }

        @Override
        public synchronized void removeFrameCallback(FrameCallback callback) {
            Choreographer.FrameCallback adapter = mAdapters.remove(callback);
            if (adapter != null) {
                mChoreographer.removeFrameCallback(adapter);
            }
        }
    }

    private static final class IcsImpl implements Impl {
        private final Handler mHandler;
        private final Map<FrameCallback, Runnable> mRunnables = new HashMap<>();

        IcsImpl() {
            Looper looper = Looper.myLooper();
            if (looper == null) {
                looper = Looper.getMainLooper();
            }
            mHandler = new Handler(looper);
        }

        @Override
        public synchronized void postFrameCallback(final FrameCallback callback) {
            Runnable existing = mRunnables.get(callback);
            if (existing != null) {
                mHandler.removeCallbacks(existing);
            }
            Runnable r = new Runnable() {
                @Override
                public void run() {
                    synchronized (IcsImpl.this) {
                        mRunnables.remove(callback);
                    }
                    callback.doFrame(System.nanoTime());
                }
            };
            mRunnables.put(callback, r);
            mHandler.postDelayed(r, ICS_FRAME_DELAY_MS);
        }

        @Override
        public synchronized void removeFrameCallback(FrameCallback callback) {
            Runnable existing = mRunnables.remove(callback);
            if (existing != null) {
                mHandler.removeCallbacks(existing);
            }
        }
    }
}
