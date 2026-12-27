import com.android.build.api.instrumentation.AsmClassVisitorFactory;
import com.android.build.api.instrumentation.ClassContext;
import com.android.build.api.instrumentation.ClassData;
import com.android.build.api.instrumentation.InstrumentationParameters;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/**
 * Corrects the Java part of the engine library while the app is built, so the engine itself does
 * not have to be built again. AccessibilityNodeInfo.setInputType() came with Android 4.4 and is
 * called without a check: on 4.1-4.3 the browser crashed when a screen reader met a password box.
 */
public abstract class EngineFixes
        implements AsmClassVisitorFactory<InstrumentationParameters.None> {

    private static final String NODE = "android/view/accessibility/AccessibilityNodeInfo";

    @Override
    public boolean isInstrumentable(ClassData classData) {
        return "org.mozilla.geckoview.SessionAccessibility$NativeProvider"
                .equals(classData.getClassName());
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
                            super.visitMethodInsn(Opcodes.INVOKESTATIC,
                                    "com/example/geckobrowser/EngineCompat", "setInputType",
                                    "(L" + NODE + ";I)V", false);
                        } else {
                            super.visitMethodInsn(opcode, owner, method, type, isInterface);
                        }
                    }
                };
            }
        };
    }
}
