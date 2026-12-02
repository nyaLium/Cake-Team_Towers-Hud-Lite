package com.nyalium.ctthudfork.mixin;

import com.nyalium.ctthudfork.CommandBindEngine;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 把原版的键盘事件转给 {@link CommandBindEngine}（「快捷指令绑定」）。
 *
 * <p>为什么不走 Fabric 的按键事件：原版 {@code KeyMapping} 只能存<b>单个键</b>、
 * 而且只提供「按下」没有「松开」；用 tick 轮询 {@code InputConstants.isKeyDown} 又会漏掉
 * 快速点按。{@code KeyboardHandler.keyPress(long window, int action, KeyEvent event)}
 * 是 GLFW 键盘回调的入口，{@code action} 就是 {@code GLFW_PRESS / RELEASE / REPEAT}，
 * 这里在 HEAD 观察、不做任何修改。</p>
 */
@Mixin(KeyboardHandler.class)
public abstract class KeyboardHandlerMixin {

    @Inject(method = "keyPress", at = @At("HEAD"))
    private void cttHudFork$keyPress(long window, int action, KeyEvent event, CallbackInfo ci) {
        CommandBindEngine.onKey(action, event);
    }
}
