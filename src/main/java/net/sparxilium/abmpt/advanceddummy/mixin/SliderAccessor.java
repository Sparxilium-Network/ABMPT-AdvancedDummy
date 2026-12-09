// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.mixin;

import net.minecraft.client.gui.components.AbstractSliderButton;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** get-screen 用：讀畫面上的元件與內容。 */
@Mixin(AbstractSliderButton.class)
public interface SliderAccessor {
    @Accessor("value")
    double advanceddummy$value();

    @Invoker("setValue")
    void advanceddummy$setValue(double value);
}
