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
import com.android.build.api.instrumentation.AsmClassVisitorFactory;
import com.android.build.api.instrumentation.ClassContext;
import com.android.build.api.instrumentation.ClassData;
import com.android.build.api.instrumentation.InstrumentationParameters;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.SimpleRemapper;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * AGP 8 ASM transform that rewrites Android 4.1 (API 16) framework references inside
 * stock GeckoView 118 classes to Android 4.0 (ICS, API 14-15) compatible shims.
 */
public abstract class IcsCompatAsmFactory
        implements AsmClassVisitorFactory<InstrumentationParameters.None> {

    private static final String ICS_COMPAT = "com/example/geckobrowser/icscompat/IcsCompat";
    private static final String ICS_CHOREOGRAPHER = "com/example/geckobrowser/icscompat/IcsChoreographer";
    private static final String ICS_INPUT_MANAGER = "com/example/geckobrowser/icscompat/IcsInputManager";

    private static final Set<String> TARGET_CLASSES = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "org.mozilla.gecko.gfx.AndroidVsync",
            "org.mozilla.gecko.gfx.AndroidVsync$1",
            "org.mozilla.gecko.gfx.GeckoSurfaceTexture",
            "org.mozilla.gecko.gfx.SurfaceAllocator",
            "org.mozilla.gecko.gfx.SurfaceAllocator$1",
            "org.mozilla.gecko.GeckoAppShell",
            "org.mozilla.gecko.GeckoSystemStateListener",
            "org.mozilla.gecko.AndroidGamepadManager",
            "org.mozilla.gecko.AndroidGamepadManager$4",
            "org.mozilla.gecko.Clipboard",
            "org.mozilla.gecko.util.HardwareCodecCapabilityUtils",
            "org.mozilla.geckoview.GeckoView",
            "org.mozilla.geckoview.GeckoView$3",
            "org.mozilla.geckoview.SessionAccessibility"
    )));

    private static final Map<String, String> TYPE_REMAP;
    static {
        Map<String, String> m = new HashMap<>();
        m.put("android/view/Choreographer", ICS_CHOREOGRAPHER);
        m.put("android/view/Choreographer$FrameCallback", ICS_CHOREOGRAPHER + "$FrameCallback");
        m.put("android/util/LongSparseArray", "androidx/collection/LongSparseArray");
        m.put("android/hardware/input/InputManager", ICS_INPUT_MANAGER);
        m.put("android/hardware/input/InputManager$InputDeviceListener", ICS_INPUT_MANAGER + "$InputDeviceListener");
        TYPE_REMAP = Collections.unmodifiableMap(m);
    }

    @Override
    public boolean isInstrumentable(ClassData classData) {
        return TARGET_CLASSES.contains(classData.getClassName());
    }

    @Override
    public ClassVisitor createClassVisitor(ClassContext classContext, ClassVisitor nextClassVisitor) {
        String className = classContext.getCurrentClassData().getClassName();
        int api = getInstrumentationContext().getApiVersion().get();
        ClassVisitor remapper = new ClassRemapper(nextClassVisitor, new SimpleRemapper(TYPE_REMAP));
        return new IcsMethodRewriter(api, remapper, className);
    }

    private static final class IcsMethodRewriter extends ClassVisitor {
        private final String className;

        IcsMethodRewriter(int api, ClassVisitor cv, String className) {
            super(api, cv);
            this.className = className;
        }

        @Override
        public MethodVisitor visitMethod(int access, String name, String descriptor,
                                         String signature, String[] exceptions) {
            MethodVisitor mv = super.visitMethod(access, name, descriptor, signature, exceptions);
            if (mv == null) {
                return null;
            }
            return new MethodVisitor(api, mv) {
                @Override
                public void visitCode() {
                    super.visitCode();
                    // Short-circuit HardwareCodecCapabilityUtils on API < 16 so MediaCodec/MediaCodecInfo
                    // are never loaded on ICS and Gecko falls back to its bundled software decoders.
                    if ("org.mozilla.gecko.util.HardwareCodecCapabilityUtils".equals(className)) {
                        if ("()[Ljava/lang/String;".equals(descriptor)
                                && ("getDecoderSupportedMimeTypes".equals(name)
                                || "getDecoderSupportedMimeTypesWithAccelInfo".equals(name))) {
                            Label cont = new Label();
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, ICS_COMPAT,
                                    "isJellyBeanOrLater", "()Z", false);
                            super.visitJumpInsn(Opcodes.IFNE, cont);
                            super.visitInsn(Opcodes.ICONST_0);
                            super.visitTypeInsn(Opcodes.ANEWARRAY, "java/lang/String");
                            super.visitInsn(Opcodes.ARETURN);
                            super.visitLabel(cont);
                        } else if (descriptor.endsWith(")Z")
                                && ("getHWCodecCapability".equals(name)
                                || "hasHWVP8".equals(name)
                                || "hasHWVP9".equals(name)
                                || "hasHWH264".equals(name)
                                || "decodes10Bit".equals(name))) {
                            Label cont = new Label();
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, ICS_COMPAT,
                                    "isJellyBeanOrLater", "()Z", false);
                            super.visitJumpInsn(Opcodes.IFNE, cont);
                            super.visitInsn(Opcodes.ICONST_0);
                            super.visitInsn(Opcodes.IRETURN);
                            super.visitLabel(cont);
                        }
                    } else if ("org.mozilla.geckoview.SessionAccessibility".equals(className)
                            && "getNodeProvider".equals(name)
                            && descriptor.endsWith(")Landroid/view/accessibility/AccessibilityNodeProvider;")) {
                        Label cont = new Label();
                        super.visitMethodInsn(Opcodes.INVOKESTATIC, ICS_COMPAT,
                                "isJellyBeanOrLater", "()Z", false);
                        super.visitJumpInsn(Opcodes.IFNE, cont);
                        super.visitInsn(Opcodes.ACONST_NULL);
                        super.visitInsn(Opcodes.ARETURN);
                        super.visitLabel(cont);
                    }
                }

                @Override
                public void visitTypeInsn(int opcode, String type) {
                    // Replace `(InputManager) context.getSystemService("input")` cast with IcsInputManager.wrap(Object)
                    if (opcode == Opcodes.CHECKCAST && "android/hardware/input/InputManager".equals(type)) {
                        super.visitMethodInsn(
                                Opcodes.INVOKESTATIC,
                                ICS_INPUT_MANAGER,
                                "wrap",
                                "(Ljava/lang/Object;)L" + ICS_INPUT_MANAGER + ";",
                                false
                        );
                        return;
                    }
                    super.visitTypeInsn(opcode, type);
                }

                @Override
                public void visitFieldInsn(int opcode, String owner, String fieldName, String fieldDesc) {
                    if (opcode == Opcodes.GETFIELD
                            && "android/app/ActivityManager$MemoryInfo".equals(owner)
                            && "totalMem".equals(fieldName)
                            && "J".equals(fieldDesc)) {
                        super.visitMethodInsn(
                                Opcodes.INVOKESTATIC,
                                ICS_COMPAT,
                                "getTotalMem",
                                "(Landroid/app/ActivityManager$MemoryInfo;)J",
                                false
                        );
                        return;
                    }
                    super.visitFieldInsn(opcode, owner, fieldName, fieldDesc);
                }

                @Override
                public void visitMethodInsn(int opcode, String owner, String methodName,
                                            String methodDesc, boolean isInterface) {
                    // SurfaceTexture.detachFromGLContext() / attachToGLContext(int)
                    if ("detachFromGLContext".equals(methodName)
                            && "()V".equals(methodDesc)
                            && "android/graphics/SurfaceTexture".equals(owner)) {
                        super.visitMethodInsn(
                                Opcodes.INVOKESTATIC,
                                ICS_COMPAT,
                                "detachFromGLContext",
                                "(Landroid/graphics/SurfaceTexture;)V",
                                false
                        );
                        return;
                    }
                    if ("attachToGLContext".equals(methodName)
                            && "(I)V".equals(methodDesc)
                            && ("android/graphics/SurfaceTexture".equals(owner)
                            || "org/mozilla/gecko/gfx/GeckoSurfaceTexture".equals(owner))) {
                        super.visitMethodInsn(
                                Opcodes.INVOKESTATIC,
                                ICS_COMPAT,
                                "attachToGLContext",
                                "(Landroid/graphics/SurfaceTexture;I)V",
                                false
                        );
                        return;
                    }

                    // Clipboard HTML helpers
                    if (opcode == Opcodes.INVOKESTATIC
                            && "android/content/ClipData".equals(owner)
                            && "newHtmlText".equals(methodName)
                            && "(Ljava/lang/CharSequence;Ljava/lang/CharSequence;Ljava/lang/String;)Landroid/content/ClipData;".equals(methodDesc)) {
                        super.visitMethodInsn(
                                Opcodes.INVOKESTATIC,
                                ICS_COMPAT,
                                "newHtmlText",
                                methodDesc,
                                false
                        );
                        return;
                    }
                    if (opcode == Opcodes.INVOKEVIRTUAL
                            && "android/content/ClipData$Item".equals(owner)
                            && "getHtmlText".equals(methodName)
                            && "()Ljava/lang/String;".equals(methodDesc)) {
                        super.visitMethodInsn(
                                Opcodes.INVOKESTATIC,
                                ICS_COMPAT,
                                "getHtmlText",
                                "(Landroid/content/ClipData$Item;)Ljava/lang/String;",
                                false
                        );
                        return;
                    }

                    // AccessibilityEvent.setSource(View, int)
                    if (opcode == Opcodes.INVOKEVIRTUAL
                            && "android/view/accessibility/AccessibilityEvent".equals(owner)
                            && "setSource".equals(methodName)
                            && "(Landroid/view/View;I)V".equals(methodDesc)) {
                        super.visitMethodInsn(
                                Opcodes.INVOKESTATIC,
                                ICS_COMPAT,
                                "setAccessibilityEventSource",
                                "(Landroid/view/accessibility/AccessibilityEvent;Landroid/view/View;I)V",
                                false
                        );
                        return;
                    }

                    // View.setImportantForAccessibility(int) & postInvalidateOnAnimation()
                    if (opcode == Opcodes.INVOKEVIRTUAL
                            && "setImportantForAccessibility".equals(methodName)
                            && "(I)V".equals(methodDesc)
                            && ("org/mozilla/geckoview/GeckoView".equals(owner)
                            || "android/widget/FrameLayout".equals(owner)
                            || "android/view/View".equals(owner))) {
                        super.visitMethodInsn(
                                Opcodes.INVOKESTATIC,
                                ICS_COMPAT,
                                "setImportantForAccessibility",
                                "(Landroid/view/View;I)V",
                                false
                        );
                        return;
                    }
                    if (opcode == Opcodes.INVOKEVIRTUAL
                            && "postInvalidateOnAnimation".equals(methodName)
                            && "()V".equals(methodDesc)
                            && ("org/mozilla/geckoview/GeckoView".equals(owner)
                            || "android/widget/FrameLayout".equals(owner)
                            || "android/view/View".equals(owner))) {
                        super.visitMethodInsn(
                                Opcodes.INVOKESTATIC,
                                ICS_COMPAT,
                                "postInvalidateOnAnimation",
                                "(Landroid/view/View;)V",
                                false
                        );
                        return;
                    }

                    super.visitMethodInsn(opcode, owner, methodName, methodDesc, isInterface);
                }
            };
        }
    }
}
