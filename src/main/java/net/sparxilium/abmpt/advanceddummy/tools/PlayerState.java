// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.tools;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.sparxilium.abmpt.advanceddummy.mixin.ItemCooldownsAccessor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** bot-status 的玩家狀態：護甲、吸收、經驗、藥水效果、屬性、物品冷卻。只在 client 執行緒呼叫。 */
final class PlayerState {
    private PlayerState() {}

    static void append(StringBuilder sb, LocalPlayer pl) {
        sb.append(String.format(Locale.ROOT, "armor: %d, absorption: %.1f%n", pl.getArmorValue(), pl.getAbsorptionAmount()));
        sb.append(String.format(Locale.ROOT, "experience: level %d, %.0f%% to next, %d total%n",
                pl.experienceLevel, pl.experienceProgress * 100, pl.totalExperience));

        List<String> effects = new ArrayList<>();
        for (MobEffectInstance e : pl.getActiveEffects()) {
            String id = e.getEffect().unwrapKey().map(k -> k.identifier().getPath()).orElse("?");
            String time = e.isInfiniteDuration() ? "infinite" : String.format(Locale.ROOT, "%.1fs", e.getDuration() / 20.0);
            effects.add(id + " " + (e.getAmplifier() + 1) + " (" + time + (e.isAmbient() ? ", ambient" : "") + ")");
        }
        if (!effects.isEmpty()) sb.append("effects: ").append(String.join(", ", effects)).append('\n');

        List<String> attrs = new ArrayList<>();
        BuiltInRegistries.ATTRIBUTE.listElements().forEach(h -> {
            AttributeInstance inst = pl.getAttribute(h);
            if (inst == null) return;
            var defaults = net.minecraft.world.entity.ai.attributes.DefaultAttributes.getSupplier(playerType(pl));
            double def = defaults.hasAttribute(h) ? defaults.getBaseValue(h) : h.value().getDefaultValue();
            // 只列出伺服器或插件改過的：有修飾值，或基礎值和玩家預設不同
            if (inst.getModifiers().isEmpty() && Math.abs(inst.getBaseValue() - def) < 1e-9) return;
            attrs.add(String.format(Locale.ROOT, "%s %s (base %s%s)", h.key().identifier().getPath(), num(inst.getValue()),
                    num(inst.getBaseValue()), inst.getModifiers().isEmpty() ? "" : ", " + inst.getModifiers().size() + " modifier(s)"));
        });
        if (!attrs.isEmpty()) sb.append("attributes: ").append(String.join(", ", attrs)).append('\n');

        List<String> cooldowns = new ArrayList<>();
        ItemCooldownsAccessor cd = (ItemCooldownsAccessor) pl.getCooldowns();
        int now = cd.advanceddummy$tickCount();
        for (Map.Entry<Identifier, ?> e : cd.advanceddummy$cooldowns().entrySet()) {
            Integer end = endTime(e.getValue());
            cooldowns.add(e.getKey().getPath() + (end == null ? "" : String.format(Locale.ROOT, " %.1fs", Math.max(0, end - now) / 20.0)));
        }
        if (!cooldowns.isEmpty()) sb.append("cooldowns: ").append(String.join(", ", cooldowns)).append('\n');
    }

    @SuppressWarnings("unchecked")
    private static net.minecraft.world.entity.EntityType<? extends net.minecraft.world.entity.LivingEntity> playerType(LocalPlayer pl) {
        return (net.minecraft.world.entity.EntityType<? extends net.minecraft.world.entity.LivingEntity>) pl.getType();
    }

    private static String num(double v) {
        return v == Math.rint(v) && Math.abs(v) < 1e9 ? Long.toString((long) v) : String.format(Locale.ROOT, "%.4g", v);
    }

    private static Integer endTime(Object cooldownInstance) {
        try {
            var m = cooldownInstance.getClass().getDeclaredMethod("endTime");
            m.setAccessible(true);
            return (Integer) m.invoke(cooldownInstance);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }
}
