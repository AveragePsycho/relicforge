package com.jams.relicforge.rite;

import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.rite.ComposedRiteKind;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.rite.Rites;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Runs a datapack rite (core.rite.ComposedRiteKind): its effects for the trigger, with the rite's
 * numbers filled in, through the same primitives payloads and motifs use. On a cast they land where
 * the caster aims; on a kill, mark or consume, on the creature it happened to.
 */
public final class ComposedRiteHandler implements RiteHandler {
    public static final ComposedRiteHandler INSTANCE = new ComposedRiteHandler();

    private ComposedRiteHandler() {}

    @Override
    public Targeting.Hit cast(CastContext ctx, Rite rite) {
        Vec3 point = Targeting.blockEnd(ctx, ctx.eye(), ctx.look(), ctx.profile().range());
        for (EffectSpec e : effects(rite, Rite.CAST)) EffectPrimitives.apply(ctx, e, null, point);
        return Targeting.Hit.none();
    }

    @Override
    public void trigger(CastContext ctx, Rite rite, String trigger, LivingEntity subject) {
        Vec3 at = subject.position();
        for (EffectSpec e : effects(rite, trigger)) EffectPrimitives.apply(ctx, e, subject.isAlive() ? subject : null, at);
    }

    private static List<EffectSpec> effects(Rite rite, String trigger) {
        return Rites.get(rite.kind()).filter(k -> k instanceof ComposedRiteKind).map(k -> ((ComposedRiteKind) k).effects(rite, trigger))
                .orElse(List.of());
    }
}
