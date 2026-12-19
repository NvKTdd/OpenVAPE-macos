package gg.vape.mac;

import gg.vape.input.GlfwToVirtualKeyCodeMap;
import gg.vape.input.InputEventDispatcher;

/** Implements the Win32-facing NativeBridge contracts on the Fabric 1.21.11 runtime. */
public final class MacFabricPlatformBridge {
    private MacFabricPlatformBridge() {
    }

    public static short keyState(int virtualKey) {
        boolean down;
        if (virtualKey == 1 || virtualKey == 2 || virtualKey == 4 || virtualKey == 5 || virtualKey == 6) {
            int button = virtualKey == 1 ? 0 : virtualKey == 2 ? 1 : virtualKey == 4 ? 2 : virtualKey == 5 ? 3 : 4;
            down = InputEventDispatcher.getInstance().getMouseState().getButtonState(button);
        } else if (virtualKey == 16) {
            down = InputEventDispatcher.getInstance().getKeyboardState().isKeyDown(160) || InputEventDispatcher.getInstance().getKeyboardState().isKeyDown(161);
        } else if (virtualKey == 17) {
            down = InputEventDispatcher.getInstance().getKeyboardState().isKeyDown(162) || InputEventDispatcher.getInstance().getKeyboardState().isKeyDown(163);
        } else if (virtualKey == 18) {
            down = InputEventDispatcher.getInstance().getKeyboardState().isKeyDown(164) || InputEventDispatcher.getInstance().getKeyboardState().isKeyDown(165);
        } else {
            down = InputEventDispatcher.getInstance().getKeyboardState().isKeyDown(virtualKey);
        }
        return (short)(down ? 0x100 : 0);
    }

    public static String keyName(long keyData) {
        int virtualKey = (int)((keyData >>> 16) & 0xFF);
        if (virtualKey == 0) return "Unknown";
        try {
            String name = java.awt.event.KeyEvent.getKeyText(virtualKey);
            if (name != null && !name.isEmpty() && !name.startsWith("Unknown")) return name;
        } catch (Throwable ignored) {
        }
        return "Key" + virtualKey;
    }

    public static int mapKey(int code, int mode) {
        if (mode == 0) return code;
        if (mode == 1 || mode == 3) return code > 255 ? GlfwToVirtualKeyCodeMap.toVirtualKey(code) : code;
        if (mode == 2) return code >= 32 && code <= 126 ? code : code == 8 || code == 9 || code == 13 || code == 27 ? code : 0;
        throw new IllegalArgumentException("Unsupported key mapping mode " + mode);
    }

    public static void mouseMessage(int mask, int message) {
        InputEventDispatcher.getInstance().dispatch(message, mask, 0L);
    }

    public static void releaseSynthetic() {
    }
}
