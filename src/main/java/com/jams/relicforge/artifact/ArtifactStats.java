package com.jams.relicforge.artifact;

import com.jams.relicforge.core.stats.Attribute;
import com.jams.relicforge.core.stats.Stats;
import com.jams.relicforge.registry.ModAttributes;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.LivingEntity;

import javax.annotation.Nullable;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * Artifact stats onto attributes: a core attribute ("might") is added to its attribute, a derived
 * stat goes where the character sheet reads it (our own attribute, or the vanilla one it maps onto,
 * as +x% for multipliers). Same mapping as the stat sheet's own feeds (stats.StatService).
 */
public final class ArtifactStats {
    private ArtifactStats() {}

    @Nullable
    public static net.minecraft.world.entity.ai.attributes.Attribute attribute(String stat) {
        for (Attribute a : Attribute.values()) if (a.id().equals(stat)) return ModAttributes.CORE.get(a).get();
        return ModAttributes.statAttribute(stat);
    }

    public static AttributeModifier.Operation operation(String stat) {
        for (Attribute a : Attribute.values()) if (a.id().equals(stat)) return AttributeModifier.Operation.ADDITION;
        return Stats.def(stat).kind() == Stats.Kind.MULTIPLIER ? AttributeModifier.Operation.MULTIPLY_BASE : AttributeModifier.Operation.ADDITION;
    }

    /** Every stat id an artifact can grant: the core attributes and every derived stat. */
    public static List<String> all() {
        List<String> out = new ArrayList<>();
        for (Attribute a : Attribute.values()) out.add(a.id());
        for (Stats.Def d : Stats.all()) out.add(d.id());
        return out;
    }

    /** A modifier for {@code stat}, handed to {@code into} with its attribute (skipped for unknown stats). */
    public static void modifier(String stat, double amount, String key,
                                BiConsumer<net.minecraft.world.entity.ai.attributes.Attribute, AttributeModifier> into) {
        net.minecraft.world.entity.ai.attributes.Attribute attr = attribute(stat);
        if (attr == null || Math.abs(amount) < 1e-9) return;
        into.accept(attr, new AttributeModifier(uuid(key + "/" + stat), "Artifact", amount, operation(stat)));
    }

    public static UUID uuid(String name) {
        return UUID.nameUUIDFromBytes(("relicforge:artifact/" + name).getBytes(StandardCharsets.UTF_8));
    }

    /** Sets (or clears, at 0) one transient modifier on a living entity. */
    public static void set(LivingEntity e, net.minecraft.world.entity.ai.attributes.Attribute attribute, UUID id, double amount,
                           AttributeModifier.Operation op) {
        AttributeInstance inst = e.getAttribute(attribute);
        if (inst == null) return;
        AttributeModifier current = inst.getModifier(id);
        if (current != null && Math.abs(current.getAmount() - amount) < 1e-9 && current.getOperation() == op) return;
        if (current != null) inst.removeModifier(id);
        if (Math.abs(amount) > 1e-9) inst.addTransientModifier(new AttributeModifier(id, "Artifact", amount, op));
    }
}
