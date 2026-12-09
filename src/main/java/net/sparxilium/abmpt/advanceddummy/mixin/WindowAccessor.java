// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.mixin;

import com.mojang.blaze3d.platform.Window;
import net.minecraft.server.packs.resources.IoSupplier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

/** 呼叫 Window 的私有 setIcon(List)：用我們自己的 PNG 設定視窗圖示。 */
@Mixin(Window.class)
public interface WindowAccessor {
    @Invoker("setIcon")
    void advanceddummy$setIcon(List<IoSupplier<InputStream>> icons) throws IOException;
}
