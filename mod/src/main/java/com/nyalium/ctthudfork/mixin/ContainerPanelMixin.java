package com.nyalium.ctthudfork.mixin;

import com.nyalium.ctthudfork.SelfStatsPanel;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 「在容器界面显示」模式：把属性面板画在容器界面（箱子 / 背包 / 商店 / 附魔台…）之上。
 *
 * <p>属性面板本身是 HUD 元素，打开任何 Screen 时 HUD 就不再绘制；这个 mixin 负责在
 * 容器界面里补画，并使用<b>容器那一套</b>位置 / 列数 / 不透明度
 * （见 {@code HudConfig.panel(mode, true, guiW, guiH)}）。</p>
 *
 * <h2>为什么挂在 {@code extractRenderStateWithTooltipAndSubtitles}</h2>
 * <p>以前挂在 {@code AbstractContainerScreen.extractRenderState} 的 TAIL —— 箱子之类没问题，
 * 但<b>玩家背包/合成台</b>走的是 {@code AbstractRecipeBookScreen.extractRenderState}，
 * 它<b>不调用 super</b>（内部直接调 {@code extractContents}），于是那一支根本不会触发，
 * 表现为「背包里看不到属性面板」。而附魔台 / 合成器 / 创造模式背包又各自 override。</p>
 *
 * <p>26.3 里所有 Screen 的渲染最后都会经过
 * {@link Screen#extractRenderStateWithTooltipAndSubtitles}（<b>final</b>，不可被覆盖），
 * 它在「背景 → 屏幕内容 → deferred（tooltip / 字幕）」之间串起来。这里在
 * {@code extractDeferredElements} 之前插入：<b>所有</b>容器界面都覆盖到、只画一次，
 * 且面板位于物品名 / tooltip 之下（不会盖住提示框）。</p>
 */
@Mixin(Screen.class)
public abstract class ContainerPanelMixin {

    @Inject(method = "extractRenderStateWithTooltipAndSubtitles",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;extractDeferredElements(IIF)V"))
    private void cttHudFork$drawSelfStatsOnContainer(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
                                                      float partialTick, CallbackInfo ci) {
        if (!((Object) this instanceof AbstractContainerScreen<?>)) return;
        SelfStatsPanel.drawOnContainer(graphics, mouseX, mouseY);
    }
}
