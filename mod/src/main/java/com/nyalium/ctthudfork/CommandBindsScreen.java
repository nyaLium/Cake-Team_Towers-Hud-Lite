package com.nyalium.ctthudfork;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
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

    /** 行宽 / 行高 / 控件高 / 行内间隙（比原版选项行更松一点，方便点）。 */
    private static final int ROW_WIDTH = 420;
    private static final int ROW_HEIGHT = 30;
    private static final int WIDGET_HEIGHT = 20;

    /** 正在监听按键的行下标；-1 = 不在监听。 */
    private int listening = -1;

    /** 监听时已经按下的修饰键预览（如 "Shift"），用于按钮文字。 */
    private String listeningPreview = "";


    /** 每行右侧的按键按钮（与 {@link CommandBinds#bindings()} 同一个下标）。 */
    private final Map<Integer, Button> keyButtons = new HashMap<>();

    private BindList bindList;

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
        for (int i = 0; i < CommandBinds.bindings().size(); i++) {
            KeyRow row = new KeyRow(i, this);
            this.keyButtons.put(i, row.keyButton);
            this.bindList.addRow(row);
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
        if (this.bindList != null) this.bindList.updateSize(this.width, this.layout);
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
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (this.listening >= 0) {
            // 点到别处 = 结束监听（原版也是这个手感），这次点击继续交给控件处理。
            this.stopListening();
            this.refreshKeyButtons();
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
        super.removed();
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

    /** 结构变了（增删行 / 换绑）时整体重建界面：列表不支持原地清空，重建最省事。 */
    private void refreshScreen() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.gui == null) return;
        mc.gui.setScreen(new CommandBindsScreen(this.lastScreen));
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
            return ROW_WIDTH;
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
            this.commandBox.setValue(binding.command);
            this.commandBox.setResponder(text -> binding.command = text);
            this.keyButton = Button.builder(Component.empty(), b -> screen.startListening(this.index)).build();
            this.widgets = List.of(this.removeButton, this.commandBox, this.keyButton);
        }

        @Override
        public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean hovered, float partial) {
            // 注意：extractContent 的两个 int 是 **鼠标坐标**，行的 y 要用 getContentY()。
            int x = this.getContentX();
            int y = this.getY() + (ROW_HEIGHT - WIDGET_HEIGHT) / 2;
            int total = this.getContentRight() - x;
            int removeWidth = 56;
            int keyWidth = 120;
            int gap = 8;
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
