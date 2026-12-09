// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.mixin;

import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

@Mixin(SystemToast.class)
public interface SystemToastAccessor {
    @Accessor("titleLines")
    List<FormattedCharSequence> advanceddummy$titleLines();

    @Accessor("messageLines")
    List<FormattedCharSequence> advanceddummy$messageLines();
}
