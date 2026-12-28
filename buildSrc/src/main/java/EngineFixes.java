import com.android.build.api.instrumentation.AsmClassVisitorFactory;
import com.android.build.api.instrumentation.ClassContext;
import com.android.build.api.instrumentation.ClassData;
import com.android.build.api.instrumentation.InstrumentationParameters;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/**
 * Corrects the Java part of the engine library while the app is built, so the engine itself does
 * not have to be built again. Two things are used there without a check of the Android version:
 * AccessibilityNodeInfo.setInputType() came with Android 4.4; on 4.1-4.3 the browser crashed when
 * a screen reader met a password box. EditorInfo.contentMimeTypes came with Android 7.1; before
 * that the browser crashed when an editable part of a page (contenteditable) got the focus.
 * MediaCodecInfo.getCapabilitiesForType() is replaced for another reason: the engine asks every
 * codec at start, and on some devices with Android 4.1 that crashes in the system's native code.
 */
public abstract class EngineFixes
        implements AsmClassVisitorFactory<InstrumentationParameters.None> {

    private static final String NODE = "android/view/accessibility/AccessibilityNodeInfo";
    private static final String EDITOR = "android/view/inputmethod/EditorInfo";
    private static final String CODEC = "android/media/MediaCodecInfo";
    private static final String COMPAT = "com/example/geckobrowser/EngineCompat";

    @Override
    public boolean isInstrumentable(ClassData classData) {
        final String name = classData.getClassName();
        return "org.mozilla.geckoview.SessionAccessibility$NativeProvider".equals(name)
                || "org.mozilla.geckoview.GeckoEditable".equals(name)
                || "org.mozilla.gecko.util.HardwareCodecCapabilityUtils".equals(name);
    }

    @Override
    public ClassVisitor createClassVisitor(ClassContext context, ClassVisitor next) {
        final int api = getInstrumentationContext().getApiVersion().get();
        return new ClassVisitor(api, next) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor,
                    String signature, String[] exceptions) {
                return new MethodVisitor(api,
                        super.visitMethod(access, name, descriptor, signature, exceptions)) {
                    @Override
                    public void visitMethodInsn(int opcode, String owner, String method,
                            String type, boolean isInterface) {
                        if (NODE.equals(owner) && "setInputType".equals(method)) {
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, COMPAT, "setInputType",
                                    "(L" + NODE + ";I)V", false);
                        } else if (CODEC.equals(owner)
                                && "getCapabilitiesForType".equals(method)) {
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, COMPAT,
                                    "getCapabilitiesForType",
                                    type.replace("(", "(L" + CODEC + ";"), false);
                        } else {
                            super.visitMethodInsn(opcode, owner, method, type, isInterface);
                        }
                    }

                    @Override
                    public void visitFieldInsn(int opcode, String owner, String field,
                            String type) {
                        if (opcode == Opcodes.PUTFIELD && EDITOR.equals(owner)
                                && "contentMimeTypes".equals(field)) {
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, COMPAT,
                                    "setContentMimeTypes", "(L" + EDITOR + ";" + type + ")V",
                                    false);
                        } else {
                            super.visitFieldInsn(opcode, owner, field, type);
                        }
                    }
                };
            }
        };
    }
}
