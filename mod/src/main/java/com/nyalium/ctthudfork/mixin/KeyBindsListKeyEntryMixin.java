package com.nyalium.ctthudfork.mixin;

import com.nyalium.ctthudfork.CommandBinds;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * 让<b>原版「按键绑定」界面</b>也认识本模组的「快捷指令绑定」：撞同一个键时同样显示成黄色
 * {@code [按键]}、左侧黄色竖线，悬停提示里列出本模组的指令。
 *
 * <p>原版 {@code KeyEntry} 的冲突判定只扫 {@code options.keyMappings}，看不到本模组的绑定，
 * 所以：</p>
 * <ul>
 *   <li>在 {@code updateChangeButtonMessage} 的 HEAD 把 {@code hasCollision} 补上 true
 *       （原版在 {@code refreshEntry} 里算完自己的冲突后才调它）；</li>
 *   <li>在 {@code refreshEntry} 的 TAIL 用 {@link CommandBinds#conflictListFor} 重建提示
 *       （原版同键映射 + 本模组指令）。</li>
 * </ul>
 */
@Mixin(targets = "net.minecraft.client.gui.screens.options.controls.KeyBindsList$KeyEntry")
public abstract class KeyBindsListKeyEntryMixin {

    @Shadow
    @Final
    private KeyMapping key;

    @Shadow
    private boolean hasCollision;

    @Shadow
    private Button changeButton;

    @Inject(method = "updateChangeButtonMessage", at = @At("HEAD"))
    private void cttHudFork$markQuickCommandCollision(CallbackInfo ci) {
        if (CommandBinds.usesKeyValue(CommandBinds.keyValueOf(this.key))) {
            this.hasCollision = true;
        }
    }

    @Inject(method = "refreshEntry", at = @At("TAIL"))
    private void cttHudFork$rebuildCollisionTooltip(CallbackInfo ci) {
        if (!this.hasCollision) return;
        List<Component> names = CommandBinds.conflictListFor(this.key);
        if (names.isEmpty()) return;
        this.changeButton.setTooltip(Tooltip.create(CommandBinds.conflictTooltip(names)));
    }
}
