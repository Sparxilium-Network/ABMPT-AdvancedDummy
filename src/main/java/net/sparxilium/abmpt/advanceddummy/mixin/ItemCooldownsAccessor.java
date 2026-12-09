// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.mixin;

import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemCooldowns;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;

/** 物品冷卻（伺服器送來的，例如終界珍珠、插件技能）。值是 package-private 的 record，以反射讀 endTime。 */
@Mixin(ItemCooldowns.class)
public interface ItemCooldownsAccessor {
    @Accessor("cooldowns")
    Map<Identifier, ?> advanceddummy$cooldowns();

    @Accessor("tickCount")
    int advanceddummy$tickCount();
}
