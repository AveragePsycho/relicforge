package com.jams.relicforge.stats;

import com.jams.relicforge.core.stats.Attribute;
import com.jams.relicforge.core.stats.StatRules;
import com.jams.relicforge.core.stats.Stats;
import com.jams.relicforge.registry.ModAttributes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.player.Player;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;

/**
 * Reads a player's stats off their attributes, on either side (the attributes are synced): the
 * core attribute values (points plus gear), and the derived stats (our own attributes' values; for
 * stats that live on existing attributes, the part the core attributes feed).
 */
public final class StatValues {
    private StatValues() {}

    public static Map<Attribute, Double> attributes(LivingEntity e) {
        Map<Attribute, Double> out = new EnumMap<>(Attribute.class);
        for (Attribute a : Attribute.values()) {
            AttributeInstance inst = e.getAttribute(ModAttributes.CORE.get(a).get());
            out.put(a, inst == null ? 0 : inst.getValue());
        }
        return out;
    }

    public static Map<String, Double> derived(LivingEntity e) {
        Map<String, Double> out = new HashMap<>();
        if (!(e instanceof Player)) return out; // only players have stats
        Map<String, Double> fed = StatRules.fromAttributes(attributes(e));
        for (Stats.Def d : Stats.all()) {
            if (d.vanilla().isEmpty()) {
                AttributeInstance inst = e.getAttribute(ModAttributes.DERIVED.get(d.id()).get());
                out.put(d.id(), inst == null ? d.base() : inst.getValue());
            } else {
                out.put(d.id(), fed.getOrDefault(d.id(), 0.0) + fromArtifacts(e, d));
            }
        }
        return out;
    }

    /** One derived stat's raw value (before its soft cap); 0 for creatures without stats. */
    public static double raw(LivingEntity e, String stat) {
        if (!(e instanceof Player)) return Stats.def(stat).base();
        var attr = ModAttributes.DERIVED.get(stat);
        if (attr == null) return derived(e).getOrDefault(stat, 0.0);
        AttributeInstance inst = e.getAttribute(attr.get());
        return inst == null ? Stats.def(stat).base() : inst.getValue();
    }

    /** One derived stat after its soft cap. */
    public static double effective(LivingEntity e, String stat) {
        return Stats.effective(stat, raw(e, stat));
    }

    /** What worn artifacts add to a stat that lives on an existing attribute (their modifiers are named "Artifact"). */
    private static double fromArtifacts(LivingEntity e, Stats.Def d) {
        net.minecraft.world.entity.ai.attributes.Attribute attr = ModAttributes.statAttribute(d.id());
        AttributeInstance inst = attr == null ? null : e.getAttribute(attr);
        if (inst == null) return 0;
        net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation op = d.kind() == Stats.Kind.MULTIPLIER
                ? net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.MULTIPLY_BASE
                : net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADDITION;
        double sum = 0;
        for (var m : inst.getModifiers()) {
            if (m.getOperation() == op && "Artifact".equals(m.getName())) sum += m.getAmount();
        }
        return sum;
    }
}
