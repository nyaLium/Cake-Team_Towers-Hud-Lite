package com.nyalium.ctthudfork;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonSyntaxException;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 「快捷指令绑定」的数据层：最多 {@value #MAX} 条，每条 = <b>一个按键</b> + 一条指令。
 *
 * <p><b>口径与原版「按键绑定」一致</b>：一个条目只绑一个键（键盘键，含 Shift / Ctrl / Alt 这类修饰键本身），
 * 没有「组合键」（不存在 Shift+O 这种）。<b>按下并松开</b>时发送指令。</p>
 *
 * <p>键一律用 {@link InputConstants} 的键名（{@code key.keyboard.o}）存储与比较，
 * 显示走 {@code getDisplayName()}：26.3 的键盘事件走 SDL，{@code KeyEvent.key()} 是 SDL scancode，
 * 不能直接当键值用。</p>
 *
 * <p>冲突：与原版 Key Binds 一致 —— 只要<b>键相同</b>就算冲突（原版 {@code KeyMapping.matches} 只看键值）。
 * 冲突显示成黄色 {@code [按键]}，悬停用原版 {@code controls.keybinds.duplicateKeybinds} 列出所有占用该键的操作；
 * 原版界面同样会列出本模组的条目（见 {@code KeyBindsListKeyEntryMixin}）。</p>
 */
public final class CommandBinds {

    /** 条目上限。 */
    public static final int MAX = 32;

    /** 指令最大长度（字符）。 */
    public static final int MAX_COMMAND = 256;

    /** 原版「未绑定」的键名。 */
    public static final String UNKNOWN_KEY = "key.keyboard.unknown";

    private static final String FILE_NAME = "ctt-hud-fork-binds.json";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /** 一条绑定。字段名即 JSON 字段名（不要随意改名，老配置要能读）。 */
    public static final class Binding {
        /** 指令（不含前导 {@code /}）。 */
        public String command = "";
        /** 键名（{@code key.keyboard.o}）；空串 / {@link #UNKNOWN_KEY} = 未绑定。 */
        public String keyName = "";

        public boolean bound() {
            return keyName != null && !keyName.isBlank() && !UNKNOWN_KEY.equals(keyName);
        }

        Binding copy() {
            Binding b = new Binding();
            b.command = command;
            b.keyName = keyName;
            return b;
        }
    }

    private static final List<Binding> BINDINGS = new ArrayList<>();
    private static Path file;

    private CommandBinds() {}

    public static List<Binding> bindings() {
        return BINDINGS;
    }

    // ── 读写 ──

    private static Path file() {
        if (file == null) {
            file = FabricLoader.getInstance().getConfigDir().resolve(FILE_NAME);
        }
        return file;
    }

    public static void load() {
        BINDINGS.clear();
        try {
            Path path = file();
            if (!Files.exists(path)) return;
            BINDINGS.addAll(fromJson(Files.readString(path, StandardCharsets.UTF_8)));
        } catch (IOException | RuntimeException e) {
            // 坏文件当作空配置：宁可没绑定，也不要启动崩溃。
            BINDINGS.clear();
        }
    }

    public static void save() {
        try {
            Path path = file();
            Files.createDirectories(path.getParent());
            Files.writeString(path, toJson(), StandardCharsets.UTF_8);
        } catch (IOException ignored) {
            // 写失败无副作用：下次改设置再试。
        }
    }

    /** 纯函数：序列化成 JSON（自检用）。 */
    public static String toJson() {
        Doc doc = new Doc();
        for (Binding b : BINDINGS) doc.bindings.add(b.copy());
        return GSON.toJson(doc);
    }

    /** 纯函数：从 JSON 读并校验（自检用；坏数据不抛异常，只丢弃）。 */
    public static List<Binding> fromJson(String json) {
        List<Binding> out = new ArrayList<>();
        if (json == null || json.isBlank()) return out;
        Doc doc;
        try {
            doc = GSON.fromJson(json, Doc.class);
        } catch (JsonSyntaxException e) {
            return out;
        }
        if (doc == null || doc.bindings == null) return out;
        for (Binding b : doc.bindings) {
            if (b == null) continue;
            Binding n = new Binding();
            n.command = normalizeCommand(b.command);
            n.keyName = b.keyName == null ? "" : b.keyName;
            if (!n.bound()) n.keyName = "";
            if (!n.bound() && n.command.isEmpty()) continue;   // 空行丢弃
            out.add(n);
            if (out.size() >= MAX) break;
        }
        return out;
    }

    /** 兼容旧版（有 key/shift/ctrl/alt 字段的配置）：Gson 会忽略未声明字段，只读 keyName。 */
    private static final class Doc {
        List<Binding> bindings = new ArrayList<>();
    }

    // ── 编辑 ──

    public static boolean canAdd() {
        return BINDINGS.size() < MAX;
    }

    /** 新加一条空绑定；已满返回 {@code null}。 */
    public static Binding add() {
        if (!canAdd()) return null;
        Binding b = new Binding();
        BINDINGS.add(b);
        return b;
    }

    public static void removeAt(int index) {
        if (index >= 0 && index < BINDINGS.size()) BINDINGS.remove(index);
    }

    /** 清空全部绑定（自检 / 重置用）。 */
    public static void resetAll() {
        BINDINGS.clear();
    }

    /** 绑定第 {@code index} 条的按键（单键，原版口径）。 */
    public static void bind(int index, String keyName) {
        if (index < 0 || index >= BINDINGS.size() || keyName == null || keyName.isBlank()) return;
        BINDINGS.get(index).keyName = keyName;
    }

    /** 绑定第 {@code index} 条的按键。 */
    public static void bind(int index, InputConstants.Key key) {
        if (key == null) return;
        bind(index, key.getName());
    }

    /** 解绑第 {@code index} 条的按键（指令保留）。 */
    public static void clearKey(int index) {
        if (index < 0 || index >= BINDINGS.size()) return;
        BINDINGS.get(index).keyName = "";
    }

    // ── 键 ──

    /** 键名 → 键（未知键名返回 {@link InputConstants#UNKNOWN}）。 */
    public static InputConstants.Key key(String keyName) {
        if (keyName == null || keyName.isBlank()) return InputConstants.UNKNOWN;
        try {
            return InputConstants.getKey(keyName);
        } catch (Throwable t) {
            return InputConstants.UNKNOWN;
        }
    }

    /** 指令规范化：去空白、去前导 {@code /}、截断到 {@link #MAX_COMMAND}。 */
    public static String normalizeCommand(String raw) {
        if (raw == null) return "";
        String s = raw.strip();
        while (s.startsWith("/")) s = s.substring(1).stripLeading();
        if (s.length() > MAX_COMMAND) s = s.substring(0, MAX_COMMAND);
        return s;
    }

    /** 单键匹配（原版口径：只看键，不涉及修饰键组合）。 */
    public static boolean matches(Binding b, String keyName) {
        return b != null && b.bound() && keyName != null && b.keyName.equals(keyName);
    }

    /** 所有命中该键的绑定（允许同键多条，按列表顺序）。 */
    public static List<Binding> matchesAll(String keyName) {
        List<Binding> out = new ArrayList<>(1);
        for (Binding b : BINDINGS) {
            if (matches(b, keyName)) out.add(b);
        }
        return out;
    }

    // ── 冲突 ──

    /** 该键是否被任意快捷指令占用（给原版 Key Binds 界面用）。 */
    public static boolean usesKeyValue(int keyValue) {
        for (Binding b : BINDINGS) {
            if (!b.bound()) continue;
            InputConstants.Key k = key(b.keyName);
            if (k != InputConstants.UNKNOWN && k.getValue() == keyValue) return true;
        }
        return false;
    }

    /** 原版映射当前的键值（{@code KeyMapping} 没有公开 getter，走 accessor mixin）。 */
    public static int keyValueOf(KeyMapping mapping) {
        if (mapping == null) return -1;
        try {
            return ((com.nyalium.ctthudfork.mixin.KeyMappingAccessor) (Object) mapping).cttHudFork$key().getValue();
        } catch (Throwable t) {
            return -1;
        }
    }

    /** 第 {@code index} 条是否冲突：别的快捷指令同键，或原版按键绑定用了同一个键。 */
    public static boolean hasConflict(int index) {
        if (hasQuickConflict(index)) return true;
        if (index < 0 || index >= BINDINGS.size()) return false;
        Binding a = BINDINGS.get(index);
        if (!a.bound()) return false;
        InputConstants.Key key = key(a.keyName);
        if (key == InputConstants.UNKNOWN) return false;
        return vanillaUsesKey(key.getValue());
    }

    /** 纯函数：是否和别的快捷指令撞同一个键（不碰 Minecraft，自检用）。 */
    public static boolean hasQuickConflict(int index) {
        if (index < 0 || index >= BINDINGS.size()) return false;
        Binding a = BINDINGS.get(index);
        if (!a.bound()) return false;
        for (int i = 0; i < BINDINGS.size(); i++) {
            if (i != index && matches(BINDINGS.get(i), a.keyName)) return true;
        }
        return false;
    }

    /** 原版按键绑定里是否有映射占用了这个键值。 */
    public static boolean vanillaUsesKey(int keyValue) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.options == null) return false;
        for (KeyMapping mapping : mc.options.keyMappings) {
            if (mapping.isUnbound()) continue;
            if (keyValueOf(mapping) == keyValue) return true;
        }
        return false;
    }

    /** 第 {@code index} 条的冲突列表（悬停提示）：原版操作 + 其他快捷指令。 */
    public static List<Component> conflictList(int index) {
        List<Component> out = new ArrayList<>();
        if (index < 0 || index >= BINDINGS.size()) return out;
        Binding a = BINDINGS.get(index);
        if (!a.bound()) return out;
        InputConstants.Key key = key(a.keyName);
        if (key == InputConstants.UNKNOWN) return out;
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.options != null) {
            for (KeyMapping mapping : mc.options.keyMappings) {
                if (mapping.isUnbound()) continue;
                if (keyValueOf(mapping) == key.getValue()) {
                    out.add(Component.translatable(mapping.getName()));
                }
            }
        }
        for (int i = 0; i < BINDINGS.size(); i++) {
            if (i != index && matches(BINDINGS.get(i), a.keyName)) out.add(quickEntry(BINDINGS.get(i)));
        }
        return out;
    }

    /** 原版 Key Binds 界面的某个映射的冲突列表：原版同键映射 + 本模组的快捷指令。 */
    public static List<Component> conflictListFor(KeyMapping mapping) {
        List<Component> out = new ArrayList<>();
        if (mapping == null || mapping.isUnbound()) return out;
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.options != null) {
            for (KeyMapping other : mc.options.keyMappings) {
                if (other == mapping || other.isUnbound()) continue;
                if (other.same(mapping)) out.add(Component.translatable(other.getName()));
            }
        }
        int value = keyValueOf(mapping);
        for (Binding b : BINDINGS) {
            if (!b.bound()) continue;
            InputConstants.Key k = key(b.keyName);
            if (k != InputConstants.UNKNOWN && k.getValue() == value) out.add(quickEntry(b));
        }
        return out;
    }

    private static Component quickEntry(Binding b) {
        String cmd = normalizeCommand(b.command);
        if (cmd.isEmpty()) cmd = Component.translatable("ctt_hud_fork.binds.emptyCommand").getString();
        return Component.translatable("ctt_hud_fork.binds.tooltipEntry", cmd);
    }

    /** 原版式冲突提示：{@code controls.keybinds.duplicateKeybinds} + 逐行列表。 */
    public static Component conflictTooltip(List<Component> names) {
        Component joined = Component.empty();
        for (int i = 0; i < names.size(); i++) {
            if (i > 0) joined = joined.copy().append(Component.literal("\n"));
            joined = joined.copy().append(names.get(i).copy());
        }
        return Component.translatable("controls.keybinds.duplicateKeybinds", joined);
    }

    // ── 显示 ──

    /** 按键文本：原版口径，单个键的显示名（如「O」「左Shift」）。 */
    public static String keyText(Binding b) {
        if (b == null || !b.bound()) return "";
        return key(b.keyName).getDisplayName().getString();
    }

    /** 原版式按键文字：冲突时黄色 {@code [按键]}，否则普通按键 / 未绑定。 */
    public static Component keyButtonText(int index) {
        Binding b = BINDINGS.get(index);
        if (!b.bound()) {
            return Component.translatable("ctt_hud_fork.binds.unbound");
        }
        Component base = Component.literal(keyText(b));
        if (hasConflict(index)) {
            return Component.literal("[")
                    .append(base.copy().withStyle(ChatFormatting.YELLOW))
                    .append(Component.literal("]"))
                    .withStyle(ChatFormatting.YELLOW);
        }
        return base;
    }
}
