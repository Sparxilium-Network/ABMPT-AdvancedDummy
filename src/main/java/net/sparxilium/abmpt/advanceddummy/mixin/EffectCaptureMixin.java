// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.protocol.game.ClientboundSoundEntityPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.world.entity.Entity;
import net.sparxilium.abmpt.advanceddummy.game.EffectLog;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Locale;

/** 記錄伺服器送來的音效與粒子（TAIL：只在 client 執行緒處理完時記一次）。 */
@Mixin(ClientPacketListener.class)
abstract class EffectCaptureMixin {
    @Inject(method = "handleSoundEvent", at = @At("TAIL"))
    private void advanceddummy$sound(ClientboundSoundPacket p, CallbackInfo ci) {
        EffectLog.INSTANCE.add("sound", p.getSound().value().location().toString(),
                String.format(Locale.ROOT, "%s, volume %.2f, pitch %.2f", p.getSource().getName(), p.getVolume(), p.getPitch()),
                p.getX(), p.getY(), p.getZ(), -1);
    }

    @Inject(method = "handleSoundEntityEvent", at = @At("TAIL"))
    private void advanceddummy$entitySound(ClientboundSoundEntityPacket p, CallbackInfo ci) {
        var level = Minecraft.getInstance().level;
        Entity e = level == null ? null : level.getEntity(p.getId());
        EffectLog.INSTANCE.add("sound", p.getSound().value().location().toString(),
                String.format(Locale.ROOT, "%s, volume %.2f, pitch %.2f", p.getSource().getName(), p.getVolume(), p.getPitch()),
                e == null ? Double.NaN : e.getX(), e == null ? Double.NaN : e.getY(), e == null ? Double.NaN : e.getZ(), p.getId());
    }

    @Inject(method = "handleParticleEvent", at = @At("TAIL"))
    private void advanceddummy$particle(ClientboundLevelParticlesPacket p, CallbackInfo ci) {
        var key = BuiltInRegistries.PARTICLE_TYPE.getKey(p.particle().getType());
        EffectLog.INSTANCE.add("particle", key == null ? "?" : key.toString(),
                String.format(Locale.ROOT, "count %d, spread %.2f/%.2f/%.2f, speed %.2f", p.count(), p.xDist(), p.yDist(), p.zDist(),
                        p.xMaxSpeed()),
                p.x(), p.y(), p.z(), -1);
    }
}
