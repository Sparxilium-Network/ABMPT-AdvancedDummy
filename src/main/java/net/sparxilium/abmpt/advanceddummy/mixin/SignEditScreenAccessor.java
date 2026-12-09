// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignTextSlot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 告示牌編輯畫面：玩家輸入的文字（關閉畫面時送給伺服器）、告示牌與正反面。 */
@Mixin(AbstractSignEditScreen.class)
public interface SignEditScreenAccessor {
    @Accessor("messages")
    String[] advanceddummy$messages();

    @Accessor("sign")
    SignBlockEntity advanceddummy$sign();

    @Accessor("slot")
    SignTextSlot advanceddummy$slot();
}
