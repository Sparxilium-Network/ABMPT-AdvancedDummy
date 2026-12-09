// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.mixin;

import net.minecraft.world.entity.Interaction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** 互動實體（插件用來做可點擊的區域）的大小。 */
@Mixin(Interaction.class)
public interface InteractionAccessor {
    @Invoker("getWidth")
    float advanceddummy$getWidth();

    @Invoker("getHeight")
    float advanceddummy$getHeight();
}
