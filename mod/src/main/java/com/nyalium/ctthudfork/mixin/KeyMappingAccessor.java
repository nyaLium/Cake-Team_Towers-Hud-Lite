package com.nyalium.ctthudfork.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * 读出 {@link KeyMapping} 当前绑定的键（{@code KeyMapping} 没有公开 getter，{@code key} 是 protected 字段）。
 *
 * <p>「快捷指令绑定」要判断是否和原版按键绑定撞键（原版 {@code KeyMapping.matches} 只看键值、
 * 不看修饰键），必须拿到 {@code key}；用 accessor mixin 比反射稳。</p>
 */
@Mixin(KeyMapping.class)
public interface KeyMappingAccessor {

    @Accessor("key")
    InputConstants.Key cttHudFork$key();
}
