package com.nyalium.ctthudfork;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CommandSuggestions;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 「快捷指令绑定」界面：布局照抄原版「按键绑定」——{@link OptionsSubScreen} 提供标题、列表区与底部按钮条，
 * 列表是自定义的 {@link ContainerObjectSelectionList}（310 宽、20 行高、滚动条）。
 *
 * <p>每行 = <b>移除</b>按钮 + 指令输入框（{@link EditBox}）+ 按键按钮：</p>
 * <ul>
 *   <li>点按键按钮进入监听态：按钮显示 {@code > … <}（原版选中态），先按修饰键会显示
 *       {@code > Shift <}；按到普通键即完成绑定；<b>Esc</b> = 解绑并退出监听（原版行为）；</li>
 *   <li>组合键<b>严格匹配</b>（见 {@link CommandBinds}）；</li>
 *   <li>冲突（别的快捷指令 / <b>原版按键绑定</b>占用了同一个键）：按键按原版做法显示成
 *       <b>黄色 {@code [按键]}</b>、左侧一条黄色竖线，悬停显示原版
 *       {@code controls.keybinds.duplicateKeybinds} 列表；</li>
 *   <li>顶部「＋ 添加快捷指令」行（满 32 条置灰），没有「重置」按钮。</li>
 * </ul>
 */
public final class CommandBindsScreen extends OptionsSubScreen {

    /** 行宽上限 / 下限 / 行高 / 控件高（窗口变窄时行宽会收缩，见 {@link #rowWidthFor(int)}）。 */
    private static final int MAX_ROW_WIDTH = 420;
    private static final int MIN_ROW_WIDTH = 220;
    private static final int ROW_HEIGHT = 30;
    private static final int WIDGET_HEIGHT = 20;

    /** 正在监听按键的行下标；-1 = 不在监听。 */
    private int listening = -1;

    /** 监听时已经按下的修饰键预览（如 "Shift"），用于按钮文字。 */
    private String listeningPreview = "";


    /** 每行右侧的按键按钮（与 {@link CommandBinds#bindings()} 同一个下标）。 */
    private final Map<Integer, Button> keyButtons = new HashMap<>();

    private BindList bindList;

    /**
     * 每个指令输入框的原版命令补全器：上面一份、下面一份。
     *
     * <p>原版 {@code CommandSuggestions} 的 {@code anchorToBottom} 是构造时固定的：true = 画在输入框上方，
     * false = 画在下方。为了「上方空间不够就翻到下方」，这里两份都建、输入变化时都更新，
     * 渲染/键盘/鼠标只走当前方向那一份。</p>
     */
    private final Map<EditBox, CommandSuggestions> suggestionsAbove = new HashMap<>();
    private final Map<EditBox, CommandSuggestions> suggestionsBelow = new HashMap<>();

    /** 建议列表高度预留（7 行 × 12 px + 边距），用于判断上方放不放得下。 */
    private static final int SUGGESTIONS_HEIGHT = 132;

    /** 所有指令输入框（按行顺序）。 */
    private final List<EditBox> commandBoxes = new ArrayList<>();

    public CommandBindsScreen(Screen lastScreen) {
        super(lastScreen, Minecraft.getInstance().options,
                Component.translatable("ctt_hud_fork.binds.title"));
    }

    // ── 列表内容 ──

    @Override
    protected void addOptions() {
        // 内容在 addContents() 里建（要用自定义行）。
    }

    @Override
    protected void addContents() {
        this.bindList = new BindList(this, this.minecraft);
        if (CommandBinds.canAdd()) {
            Button add = Button.builder(Component.translatable("ctt_hud_fork.binds.add"), b -> {
                CommandBinds.add();
                CommandBinds.save();
                this.refreshScreen();
            }).build();
            this.bindList.addRow(new AddRow(add));
        } else {
            Button full = Button.builder(Component.translatable("ctt_hud_fork.binds.full"), b -> {
            }).build();
            full.active = false;
            this.bindList.addRow(new AddRow(full));
        }
        this.keyButtons.clear();
        this.commandBoxes.clear();
        this.suggestionsAbove.clear();
        this.suggestionsBelow.clear();
        for (int i = 0; i < CommandBinds.bindings().size(); i++) {
            KeyRow row = new KeyRow(i, this);
            this.keyButtons.put(i, row.keyButton);
            this.commandBoxes.add(row.commandBox);
            this.bindList.addRow(row);
            this.hookSuggestions(row.commandBox);
        }
        this.layout.addToContents(this.bindList);
        this.refreshKeyButtons();
    }

    @Override
    protected void addFooter() {
        this.layout.addToFooter(Button.builder(CommonComponents.GUI_DONE, b -> this.onClose()).build());
    }

    @Override
    protected void repositionElements() {
        this.layout.arrangeElements();
        if (this.bindList != null) {
            this.bindList.updateSize(this.width, this.layout);
            this.bindList.relayout();
        }
    }

    // ── 按键监听 ──

    void startListening(int index) {
        this.listening = index;
        this.listeningPreview = "";
        this.refreshKeyButtons();
    }

    private void stopListening() {
        this.listening = -1;
        this.listeningPreview = "";
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (this.listening >= 0) {
            if (event.isEscape()) {
                // 原版行为：Esc = 把这条的按键清掉。
                CommandBinds.clearKey(this.listening);
                this.stopListening();
                CommandBinds.save();
                this.refreshScreen();
                return true;
            }
            // 原版口径：按到哪个键就绑哪个键（Shift / Ctrl 这类修饰键也直接绑）。
            InputConstants.Key key = InputConstants.getKey(event);
            CommandBinds.bind(this.listening, key);
            this.stopListening();
            CommandBinds.save();
            this.refreshScreen();
            return true;
        }
        SuggestionTarget target = this.activeSuggestions(this.focusedCommandBox());
        if (target != null && target.suggestions != null && target.suggestions.keyPressed(event)) {
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (this.listening >= 0) {
            // 点到别处 = 结束监听（原版也是这个手感），这次点击继续交给控件处理。
            this.stopListening();
            this.refreshKeyButtons();
        }
        EditBox box = this.focusedCommandBox();
        SuggestionTarget target = this.activeSuggestions(box);
        if (target != null && target.suggestions != null) {
            int dy = this.suggestionOffsetY(target, box);
            MouseButtonEvent shifted = new MouseButtonEvent(
                    event.x(), event.y() - dy, event.buttonInfo());
            if (target.suggestions.mouseClicked(shifted)) return true;
        }
        return super.mouseClicked(event, doubled);
    }

    @Override
    public void onClose() {
        CommandBinds.save();
        super.onClose();
    }

    @Override
    public void removed() {
        CommandBinds.save();
        this.suggestionsAbove.values().forEach(CommandSuggestions::hide);
        this.suggestionsBelow.values().forEach(CommandSuggestions::hide);
        super.removed();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        SuggestionTarget target = this.activeSuggestions(this.focusedCommandBox());
        if (target != null && target.suggestions != null
                && target.suggestions.isVisible() && target.suggestions.mouseScrolled(scrollY)) {
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        EditBox box = this.focusedCommandBox();
        SuggestionTarget target = this.activeSuggestions(box);
        if (target != null && target.suggestions != null) {
            int dy = this.suggestionOffsetY(target, box);
            graphics.pose().pushMatrix();
            graphics.pose().translate(0f, dy);
            // 只画建议列表；extractRenderState 还会画聊天栏专属的「命令用法」框（固定画在屏幕底部），
            // 在我们的界面里会变成贴屏底的残影。鼠标坐标也要跟着平移，否则高亮对不上。
            target.suggestions.extractSuggestions(graphics, mouseX, (int) (mouseY - dy));
            graphics.pose().popMatrix();
        }
    }

    // ── 刷新 ──

    /** 按钮文字：正常 = 组合键 / 未绑定（冲突时黄色 [ ]）；监听中 = {@code > … <}。 */
    private void refreshKeyButtons() {
        for (Map.Entry<Integer, Button> entry : this.keyButtons.entrySet()) {
            int index = entry.getKey();
            Button button = entry.getValue();
            if (index == this.listening) {
                button.setMessage(Component.literal("> "
                                + Component.translatable("ctt_hud_fork.binds.listening").getString() + " <")
                        .withStyle(ChatFormatting.WHITE, ChatFormatting.UNDERLINE));
                button.setTooltip(null);
            } else {
                button.setMessage(CommandBinds.keyButtonText(index));
                List<Component> conflicts = CommandBinds.conflictList(index);
                button.setTooltip(conflicts.isEmpty() ? null
                        : Tooltip.create(CommandBinds.conflictTooltip(conflicts)));
            }
        }
    }

    /** 给一个指令输入框挂上原版命令补全（只有连了服务器才有命令树）。 */
    private void hookSuggestions(EditBox box) {
        Minecraft mc = this.minecraft;
        if (mc == null || mc.getConnection() == null) return;
        try {
            // 与原版聊天栏同口径：commandsOnly=false ⇒ 只有输入以 / 开头才会解析出命令并给补全；
            // lineStartOffset=1 跳过前导 /；fillColor 用聊天栏的 -805306368（半透明黑）。
            // 方向两份：anchorToBottom=true 画在输入框上方，false 画在下方（上方放不下时用）。
            CommandSuggestions above = new CommandSuggestions(
                    mc, this, box, mc.font, false, false, 1, 10, true, -805306368);
            CommandSuggestions below = new CommandSuggestions(
                    mc, this, box, mc.font, false, false, 1, 10, false, -805306368);
            for (CommandSuggestions suggestions : new CommandSuggestions[]{above, below}) {
                suggestions.setAllowSuggestions(true);
                suggestions.setAllowHiding(false);
                suggestions.setRestrictions(false, true);
                suggestions.updateCommandInfo();
            }
            this.suggestionsAbove.put(box, above);
            this.suggestionsBelow.put(box, below);
        } catch (Throwable ignored) {
            // 补全不可用不影响手输。
        }
    }

    /** 当前补全器 + 方向（true = 画在输入框上方）。 */
    private record SuggestionTarget(CommandSuggestions suggestions, boolean above) {
    }

    /** 当前该用哪个补全器：输入框上方放得下就用「上方」，否则翻到下方。 */
    private SuggestionTarget activeSuggestions(EditBox box) {
        if (box == null) return null;
        CommandSuggestions above = this.suggestionsAbove.get(box);
        if (above == null) return null;
        boolean fitsAbove = box.getY() - SUGGESTIONS_HEIGHT >= 30;
        return fitsAbove ? new SuggestionTarget(above, true)
                : new SuggestionTarget(this.suggestionsBelow.get(box), false);
    }

    /**
     * 原版 {@code CommandSuggestions} 内部的纵向锚点是写死的：
     * {@code anchorToBottom=true} → {@code screen.height - 12}（聊天栏：输入框在屏幕底部），
     * {@code anchorToBottom=false} → {@code 72}（命令方块）。它并不知道我们的输入框在哪，
     * 所以这里把绘制整体平移，让列表贴到输入框正上方 / 正下方。
     */
    private int suggestionOffsetY(SuggestionTarget target, EditBox box) {
        if (target == null || box == null) return 0;
        return target.above
                ? (box.getY() - 2) - (this.height - 12)
                : (box.getY() + box.getHeight() + 2) - 72;
    }

    private EditBox focusedCommandBox() {
        for (EditBox box : this.commandBoxes) {
            if (box.isFocused()) return box;
        }
        return null;
    }

    /** 结构变了（增删行 / 换绑）时整体重建界面：列表不支持原地清空，重建最省事。 */
    private void refreshScreen() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.gui == null) return;
        mc.gui.setScreen(new CommandBindsScreen(this.lastScreen));
    }

    /** 行宽：不超过 420，也永远比窗口窄一点（窗口变窄 / GUI 缩放变化时自适应）。 */
    private static int rowWidthFor(int listWidth) {
        return Math.min(MAX_ROW_WIDTH, Math.max(MIN_ROW_WIDTH, listWidth - 24));
    }

    /** 输入框显示值：非空指令前面补一个 /（补全只认 / 开头的输入，和聊天栏一致）。 */
    private static String withSlash(String command) {
        String cmd = CommandBinds.normalizeCommand(command);
        return cmd.isEmpty() ? "" : "/" + cmd;
    }

    // ── 列表 ──

    private static final class BindList extends ContainerObjectSelectionList<Row> {
        BindList(CommandBindsScreen screen, Minecraft mc) {
            super(mc, screen.width, screen.layout.getContentHeight(),
                    screen.layout.getHeaderHeight(), ROW_HEIGHT);
        }

        void addRow(Row row) {
            this.addEntry(row);
        }

        @Override
        public int getRowWidth() {
            return rowWidthFor(this.width);
        }

        /** 窗口 / GUI 缩放变化后重新给每一行定 x/宽（否则命中的还是旧矩形）。 */
        void relayout() {
            int rowWidth = rowWidthFor(this.width);
            for (Row row : this.children()) {
                row.setX(this.getRowLeft());
                row.setWidth(rowWidth);
            }
        }
    }

    /** 行基类（两种行：全宽按钮行 / 三控件行）。 */
    private abstract static class Row extends ContainerObjectSelectionList.Entry<Row> {
    }

    /** 「＋ 添加快捷指令」整行按钮。 */
    private static final class AddRow extends Row {
        private final Button button;

        AddRow(Button button) {
            this.button = button;
        }

        @Override
        public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean hovered, float partial) {
            // 注意：extractContent 的两个 int 是 **鼠标坐标**，行的 y 要用 getContentY()。
            int x = this.getContentX();
            int y = this.getY() + (ROW_HEIGHT - WIDGET_HEIGHT) / 2;
            this.button.setSize(this.getContentRight() - x, WIDGET_HEIGHT);
            this.button.setPosition(x, y);
            this.button.extractRenderState(graphics, mouseX, mouseY, partial);
        }

        @Override
        public List<? extends GuiEventListener> children() {
            return List.of(this.button);
        }

        @Override
        public List<? extends NarratableEntry> narratables() {
            return List.of(this.button);
        }
    }

    /** 一条绑定：[移除] [指令输入框] [按键]。 */
    private static final class KeyRow extends Row {
        private final int index;
        private final Button removeButton;
        private final EditBox commandBox;
        private final Button keyButton;
        private final List<AbstractWidget> widgets;

        KeyRow(int index, CommandBindsScreen screen) {
            this.index = index;
            CommandBinds.Binding binding = CommandBinds.bindings().get(index);
            this.removeButton = Button.builder(Component.translatable("ctt_hud_fork.binds.remove"), b -> {
                CommandBinds.removeAt(this.index);
                CommandBinds.save();
                screen.refreshScreen();
            }).build();
            this.commandBox = new EditBox(screen.minecraft.font, 0, 0, 150, 20,
                    Component.translatable("ctt_hud_fork.binds.command"));
            this.commandBox.setMaxLength(CommandBinds.MAX_COMMAND);
            this.commandBox.setHint(Component.translatable("ctt_hud_fork.binds.command"));
            this.commandBox.setValue(withSlash(binding.command));
            this.commandBox.setResponder(text -> {
                // 输入框里带 /（和聊天栏一致），配置里只存去掉 / 的指令。
                binding.command = CommandBinds.normalizeCommand(text);
                CommandSuggestions above = screen.suggestionsAbove.get(this.commandBox);
                if (above != null) above.updateCommandInfo();
                CommandSuggestions below = screen.suggestionsBelow.get(this.commandBox);
                if (below != null) below.updateCommandInfo();
            });
            this.keyButton = Button.builder(Component.empty(), b -> screen.startListening(this.index)).build();
            this.widgets = List.of(this.removeButton, this.commandBox, this.keyButton);
        }

        @Override
        public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean hovered, float partial) {
            // 注意：extractContent 的两个 int 是 **鼠标坐标**，行的 y 要用 getContentY()。
            int x = this.getContentX();
            int y = this.getY() + (ROW_HEIGHT - WIDGET_HEIGHT) / 2;
            int total = this.getContentRight() - x;
            // 窗口窄时收缩：行内三件套按比例让位，保证「移除 / 指令框 / 按键」都看得见。
            boolean wide = total >= 380;
            int removeWidth = wide ? 56 : 40;
            int keyWidth = wide ? 120 : Math.max(64, total / 3);
            int gap = wide ? 8 : 4;
            int commandWidth = Math.max(40, total - removeWidth - keyWidth - gap * 2);
            this.removeButton.setSize(removeWidth, WIDGET_HEIGHT);
            this.removeButton.setPosition(x, y);
            this.commandBox.setSize(commandWidth, WIDGET_HEIGHT);
            this.commandBox.setPosition(x + removeWidth + gap, y);
            this.keyButton.setSize(keyWidth, WIDGET_HEIGHT);
            this.keyButton.setPosition(x + removeWidth + gap + commandWidth + gap, y);
            this.removeButton.extractRenderState(graphics, mouseX, mouseY, partial);
            this.commandBox.extractRenderState(graphics, mouseX, mouseY, partial);
            this.keyButton.extractRenderState(graphics, mouseX, mouseY, partial);
            // 原版 Key Binds 的冲突标记：按键按钮左侧一条黄色竖线。
            if (CommandBinds.hasConflict(this.index)) {
                int barX = this.keyButton.getX() - 7;
                graphics.fill(barX, y - 1, barX + 3, y + WIDGET_HEIGHT, 0xFFFFFF00);
            }
        }

        @Override
        public List<? extends GuiEventListener> children() {
            return this.widgets;
        }

        @Override
        public List<? extends NarratableEntry> narratables() {
            return this.widgets;
        }
    }
}
