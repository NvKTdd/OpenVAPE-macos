package gg.vape.mac;

import gg.vape.input.GlfwToVirtualKeyCodeMap;
import gg.vape.input.InputEventDispatcher;
import gg.vape.mac.bootstrap.MacAgent;
import java.lang.reflect.Method;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/**
 * Input bridge for the Minecraft 1.21.11 Fabric runtime (LWJGL 3 / GLFW).
 * MacInput hooks LWJGL 2 classes that do not exist here, so this bridge
 * rewrites the client-thread GLFW callback handlers of Minecraft instead.
 */
public final class MacFabricInput {
    private static final String KEYBOARD = "net/minecraft/class_309";
    private static final String MOUSE = "net/minecraft/class_312";
    private static final String WINDOW = "net/minecraft/class_1041";
    private static final String MINECRAFT = "net/minecraft/class_310";
    private static final String BRIDGE = "gg/vape/mac/MacFabricInput";

    private static boolean active, focused;
    private static int lastMouseX, lastMouseY;
    public static long keyboardEvents, mouseEvents, frames;

    private MacFabricInput() {
    }

    interface Entry {
        void emit(MethodVisitor mv);
    }

    /** Installs the hooks. Must run on the client thread after the mapping pass. */
    public static void install() throws Exception {
        // Keyboard.onKey(long window, int action, KeyInput input)
        hook(KEYBOARD, "method_1466", "(JILnet/minecraft/class_11908;)V");
        // Keyboard.onChar(long window, CharInput input)
        hook(KEYBOARD, "method_1457", "(JLnet/minecraft/class_11905;)V");
        // Mouse.onMouseButton(long window, MouseInput input, int action)
        hook(MOUSE, "method_1601", "(JLnet/minecraft/class_11910;I)V");
        // Mouse.onCursorPos(long window, double x, double y)
        hook(MOUSE, "method_1600", "(JDD)V");
        // Mouse.onMouseScroll(long window, double xOffset, double yOffset)
        hook(MOUSE, "method_1598", "(JDD)V");
        // Window.onWindowFocusChanged(long window, boolean focused)
        hook(WINDOW, "method_4494", "(JZ)V");
        // Minecraft.render(boolean) - frame boundary for pending UI work and heartbeats.
        hook(MINECRAFT, "method_1523", "(Z)V");
        active = true;
        InputEventDispatcher.getInstance().setWindowHandle(0L);
    }

    public static void resume() {
        keyboardEvents = 0;
        mouseEvents = 0;
        frames = 0;
        active = true;
    }

    public static void stop() {
        active = false;
    }

    private static Entry entryFor(String name, String desc) {
        if (name.equals("method_1466") && desc.equals("(JILnet/minecraft/class_11908;)V")) {
            return new Entry() {
                public void emit(MethodVisitor mv) {
                    mv.visitVarInsn(Opcodes.ILOAD, 3);
                    mv.visitVarInsn(Opcodes.ALOAD, 4);
                    mv.visitMethodInsn(Opcodes.INVOKESTATIC, BRIDGE, "onKey", "(ILjava/lang/Object;)Z", false);
                    cancelIfTrue(mv);
                }
            };
        }
        if (name.equals("method_1457") && desc.equals("(JLnet/minecraft/class_11905;)V")) {
            return new Entry() {
                public void emit(MethodVisitor mv) {
                    mv.visitVarInsn(Opcodes.ALOAD, 3);
                    mv.visitMethodInsn(Opcodes.INVOKESTATIC, BRIDGE, "onChar", "(Ljava/lang/Object;)Z", false);
                    cancelIfTrue(mv);
                }
            };
        }
        if (name.equals("method_1601") && desc.equals("(JLnet/minecraft/class_11910;I)V")) {
            return new Entry() {
                public void emit(MethodVisitor mv) {
                    mv.visitVarInsn(Opcodes.ALOAD, 3);
                    mv.visitVarInsn(Opcodes.ILOAD, 4);
                    mv.visitMethodInsn(Opcodes.INVOKESTATIC, BRIDGE, "onMouseButton", "(Ljava/lang/Object;I)Z", false);
                    cancelIfTrue(mv);
                }
            };
        }
        if (name.equals("method_1600") && desc.equals("(JDD)V")) {
            return new Entry() {
                public void emit(MethodVisitor mv) {
                    mv.visitVarInsn(Opcodes.DLOAD, 3);
                    mv.visitVarInsn(Opcodes.DLOAD, 5);
                    mv.visitMethodInsn(Opcodes.INVOKESTATIC, BRIDGE, "onCursorPos", "(DD)V", false);
                }
            };
        }
        if (name.equals("method_1598") && desc.equals("(JDD)V")) {
            return new Entry() {
                public void emit(MethodVisitor mv) {
                    mv.visitVarInsn(Opcodes.DLOAD, 3);
                    mv.visitVarInsn(Opcodes.DLOAD, 5);
                    mv.visitMethodInsn(Opcodes.INVOKESTATIC, BRIDGE, "onScroll", "(DD)Z", false);
                    cancelIfTrue(mv);
                }
            };
        }
        if (name.equals("method_4494") && desc.equals("(JZ)V")) {
            return new Entry() {
                public void emit(MethodVisitor mv) {
                    mv.visitVarInsn(Opcodes.ILOAD, 3);
                    mv.visitMethodInsn(Opcodes.INVOKESTATIC, BRIDGE, "onFocus", "(Z)V", false);
                }
            };
        }
        if (name.equals("method_1523") && desc.equals("(Z)V")) {
            return new Entry() {
                public void emit(MethodVisitor mv) {
                    mv.visitMethodInsn(Opcodes.INVOKESTATIC, BRIDGE, "frame", "()V", false);
                }
            };
        }
        return null;
    }

    private static void cancelIfTrue(MethodVisitor mv) {
        Label proceed = new Label();
        mv.visitJumpInsn(Opcodes.IFEQ, proceed);
        mv.visitInsn(Opcodes.RETURN);
        mv.visitLabel(proceed);
        // The branch target has the same locals as the implicit entry frame.
        mv.visitFrame(Opcodes.F_SAME, 0, null, 0, null);
    }

    /** Visible for the offline bytecode test; returns null when the target method is absent. */
    static byte[] transform(byte[] original, String name, String desc) {
        final Entry entry = entryFor(name, desc);
        if (entry == null) return null;
        ClassReader reader = new ClassReader(original);
        final ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
        final boolean[] found = {false};
        reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public MethodVisitor visitMethod(int access, String n, String d, String sig, String[] exceptions) {
                MethodVisitor parent = super.visitMethod(access, n, d, sig, exceptions);
                if (!n.equals(name) || !d.equals(desc)) return parent;
                found[0] = true;
                return new MethodVisitor(Opcodes.ASM9, parent) {
                    @Override
                    public void visitCode() {
                        super.visitCode();
                        entry.emit(this);
                    }
                };
            }
        }, 0);
        return found[0] ? writer.toByteArray() : null;
    }

    private static void hook(String owner, String name, String desc) throws Exception {
        Class<?> target = Class.forName(owner.replace('/', '.'), false, MacFabricInput.class.getClassLoader());
        byte[] transformed = transform(MacAgent.bytes(target), name, desc);
        if (transformed == null) throw new IllegalStateException("Fabric input hook target missing: " + owner + "." + name + desc);
        if (MacAgent.redefine(target, transformed) != 0) throw new IllegalStateException("Cannot install Fabric input bridge: " + owner);
    }

    private static int intMember(Object input, String name) {
        try {
            Method method = input.getClass().getMethod(name);
            return ((Number)method.invoke(input)).intValue();
        } catch (Exception failure) {
            throw new IllegalStateException("Fabric input record is missing " + name, failure);
        }
    }

    public static boolean onKey(int action, Object input) {
        if (!active || input == null) return false;
        keyboardEvents++;
        int key = intMember(input, "comp_4795");
        int scancode = intMember(input, "comp_4796");
        int virtualKey = GlfwToVirtualKeyCodeMap.toVirtualKey(key);
        if (virtualKey == 0) return false;
        long metadata = ((long)scancode) << 16;
        if (action == 1) return InputEventDispatcher.getInstance().dispatch(256, virtualKey, metadata);
        if (action == 0) return InputEventDispatcher.getInstance().dispatch(257, virtualKey, metadata);
        return false;
    }

    public static boolean onChar(Object input) {
        if (!active || input == null) return false;
        int codepoint = intMember(input, "comp_4793");
        if (codepoint <= 0) return false;
        return InputEventDispatcher.getInstance().dispatch(258, codepoint, 0L);
    }

    public static boolean onMouseButton(Object input, int action) {
        if (!active || input == null) return false;
        mouseEvents++;
        int button = intMember(input, "comp_4801");
        boolean down = action == 1;
        long coordinates = coordinates();
        if (button == 0 || button == 1 || button == 2) {
            int code = button == 0 ? (down ? 513 : 514) : button == 1 ? (down ? 516 : 517) : (down ? 519 : 520);
            return InputEventDispatcher.getInstance().dispatch(code, 0L, coordinates);
        }
        if (button == 3 || button == 4) {
            return InputEventDispatcher.getInstance().dispatch(down ? 523 : 524, button == 3 ? 131072L : 65536L, coordinates);
        }
        return false;
    }

    public static void onCursorPos(double x, double y) {
        if (!active) return;
        mouseEvents++;
        lastMouseX = (int)Math.round(x);
        lastMouseY = (int)Math.round(y);
        InputEventDispatcher.getInstance().dispatch(512, 0L, coordinates());
    }

    public static boolean onScroll(double xOffset, double yOffset) {
        if (!active) return false;
        // GLFW reports one notch as 1.0; the dispatcher uses the Win32 wheel delta (120).
        int wheel = (int)Math.round(yOffset * 120.0);
        if (wheel == 0) return false;
        return InputEventDispatcher.getInstance().dispatch(522, ((long)(wheel & 0xFFFF)) << 16, coordinates());
    }

    public static void onFocus(boolean now) {
        if (!active) return;
        if (now != focused) {
            focused = now;
            InputEventDispatcher.getInstance().dispatch(now ? 7 : 8, 0L, 0L);
        }
    }

    public static void frame() {
        if (!active) return;
        frames++;
        gg.vape.event.impl.EventRenderWorldPassExecutorDrain.EXECUTOR.runPending();
        MacLifecycle.frameObserved();
    }

    private static long coordinates() {
        return (lastMouseX & 0xFFFFL) | ((lastMouseY & 0xFFFFL) << 16);
    }
}
