package com.nyalium.ctthudfork;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 「快捷指令绑定」的运行时：把「按下某个键 → 松开」变成「发一条指令」。
 *
 * <p>口径与原版「按键绑定」一致：<b>只认单个键</b>，没有组合键。按下时把命中的绑定记进
 * {@link #ARMED}，松开同一个键时依次执行（同键多条时按列表顺序全部执行，原版允许多个操作共用一键）。</p>
 *
 * <p>26.3 的键盘事件走 SDL：{@code action} = {@code 1 按下 / 0 松开 / -1 长按重复}；
 * 键身份用 {@link InputConstants#getKey(KeyEvent)} 的键名。</p>
 *
 * <p>不触发：任何界面打开、未连接 / 不在世界、指令为空；Alt+Tab 收不到 release 时由 tick 丢弃（不补发）。</p>
 */
public final class CommandBindEngine {

    /** SDL 动作：{@code keyPress} 的第二个参数。 */
    private static final int ACTION_RELEASE = 0;
    private static final int ACTION_PRESS = 1;

    /** 已按下、等待松开的键名 → 命中的绑定列表（同键多条）。 */
    private static final Map<String, List<CommandBinds.Binding>> ARMED = new HashMap<>();

    private CommandBindEngine() {}

    /** 由 {@code KeyboardHandlerMixin} 在每次键盘事件时调用。 */
    public static void onKey(int action, KeyEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || event == null) return;
        if (screenOpen(mc) || mc.player == null || mc.getConnection() == null) {
            ARMED.clear();
            return;
        }
        // F3（原版「调试修饰键」）组合不参与快捷指令：例如绑了 B，按 F3+B（显示碰撞箱）时
        // 不应同时触发 B 对应的命令。调试修饰键本身按下时清掉挂起项，避免「先按 B、再按 F3、
        // 松开 B」时补发。
        KeyMapping debug = mc.options != null ? mc.options.keyDebugModifier : null;
        boolean debugDown = debug != null && debug.isDown();
        int debugKey = debug != null ? CommandBinds.keyValueOf(debug) : -1;
        if (ignoresForDebug(debugDown, event.key(), debugKey)) {
            if (action == ACTION_PRESS) ARMED.clear();
            return;
        }

        String keyName = InputConstants.getKey(event).getName();
        if (action == ACTION_PRESS) {
            List<CommandBinds.Binding> hit = CommandBinds.matchesAll(keyName);
            if (!hit.isEmpty()) ARMED.put(keyName, hit);
        } else if (action == ACTION_RELEASE) {
            List<CommandBinds.Binding> hit = ARMED.remove(keyName);
            if (hit != null) {
                for (CommandBinds.Binding binding : hit) execute(mc, binding);
            }
        }
        // 长按重复（-1）忽略：不会重复触发。
    }

    /**
     * 纯函数：这个按键事件是不是「调试组合键」的一部分。
     *
     * @param debugDown 调试修饰键（默认 F3）当前是否按着
     * @param eventKey  本次事件的键值（SDL scancode）
     * @param debugKey  调试修饰键的键值；{@code < 0} 表示拿不到
     */
    static boolean ignoresForDebug(boolean debugDown, int eventKey, int debugKey) {
        return debugDown || (debugKey >= 0 && eventKey == debugKey);
    }

    /** 每 tick 兜底：界面打开 / 键其实已松开（收不到 release）时清掉挂起的条目。 */
    public static void tick(Minecraft mc) {
        if (ARMED.isEmpty()) return;
        if (mc == null || screenOpen(mc) || mc.player == null || mc.getConnection() == null) {
            ARMED.clear();
            return;
        }
        ARMED.keySet().removeIf(name -> {
            InputConstants.Key key = CommandBinds.key(name);
            return key == InputConstants.UNKNOWN || !InputConstants.isKeyDown(key.getValue());
        });
    }

    private static void execute(Minecraft mc, CommandBinds.Binding binding) {
        if (binding == null) return;
        String cmd = CommandBinds.normalizeCommand(binding.command);
        if (cmd.isEmpty()) return;
        if (mc.player == null || mc.getConnection() == null) return;
        mc.player.connection.sendCommand(cmd);
    }

    /** 26.3 的当前界面在 {@code mc.gui.screen()} 上。 */
    private static boolean screenOpen(Minecraft mc) {
        return mc.gui != null && mc.gui.screen() != null;
    }

    /** 换服 / 自检时清空挂起状态。 */
    public static void reset() {
        ARMED.clear();
    }
}
