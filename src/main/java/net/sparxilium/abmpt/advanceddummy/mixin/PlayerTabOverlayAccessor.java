// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.mixin;

import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.List;

@Mixin(PlayerTabOverlay.class)
public interface PlayerTabOverlayAccessor {
    @Accessor("header")
    Component advanceddummy$header();

    @Accessor("footer")
    Component advanceddummy$footer();

    /** 客戶端 Tab 列表實際顯示的玩家（已排序，最多 80 人）。 */
    @Invoker("getPlayerInfos")
    List<PlayerInfo> advanceddummy$playerInfos();
}
