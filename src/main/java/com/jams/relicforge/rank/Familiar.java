package com.jams.relicforge.rank;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.ElementStyle;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.facsimile.BodyGenerator;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.rite.FamiliarRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.summon.Remains;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.network.VfxPacket;
import com.jams.relicforge.rite.RiteHandler;
import com.jams.relicforge.summon.ThrallService;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/**
 * The Familiar in play (rf126, core.rite.FamiliarRite). Cast: the relic hatches its familiar beside you, a minion-
 * sized Facsimile grown from the relic's own seed (so the same relic always hatches the same creature) and tinted
 * its element's colour. It is a thrall with the kin perk: it follows, defends you, and every bite lays the relic's
 * stacks; ThrallSpec grows it with the relic's level. Cast again while it's out and it goes back into the relic.
 */
public final class Familiar {
    private Familiar() {}

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (ctx.echo() || ctx.depth() > 0) return Targeting.Hit.none();
            for (Facsimile f : ThrallService.thralls(ctx.caster())) {
                if (f.thrallRelic() == ctx.genome().seed()) {
                    recall(ctx, f);
                    return Targeting.Hit.none();
                }
            }
            hatch(ctx, rite);
            return Targeting.Hit.none();
        }
    };

    private static void hatch(CastContext ctx, Rite rite) {
        if (!RelicContent.bodies().complete()) return;
        long seed = ctx.genome().seed();
        BodyGenome b = BodyGenerator.minion(RelicContent.bodies(), seed);
        String lead = ctx.genome().elements().isEmpty() ? "" : ctx.genome().elements().get(0);
        int tint = ElementStyle.of(lead).color();
        BodyGenome body = new BodyGenome(b.seed(), b.plan(), b.torso(), b.segments(), b.head(), b.armL(), b.armR(), b.legL(), b.legR(),
                b.growths(), b.skin(), b.gait(), b.quirks(), b.scale(), tint, b.fixtures());
        Remains beast = new Remains("relicforge:familiar", "Familiar", FamiliarRite.BASE_HEALTH, FamiliarRite.BASE_ATTACK, 0.6, 0.9,
                Remains.LAND, "", seed);
        Rite as = Rite.of(FamiliarRite.ID, Rite.CAST, "thralls", 1, "power", rite.num("power", 0.6), "seconds", rite.integer("seconds", 600),
                "perk", "kin", "perk_power", (double) rite.integer("stacks", 1));
        Vec3 side = ctx.caster().getLookAngle().multiply(1, 0, 1).normalize().yRot((float) Math.PI / 2);
        Vec3 at = ctx.caster().position().add(side.scale(1.2));
        Facsimile f = ThrallService.raise(ctx.caster(), ctx.genome(), as, beast, body, ctx.level(), at);
        if (f == null) return;
        f.setCustomName(Component.translatable("entity.relicforge.familiar", ctx.caster().getName()));
        Visuals.send(ctx.level(), VfxPacket.Kind.FAMILIAR, ctx.genome(), at, ctx.caster().getBoundingBox().getCenter(), f.getBbHeight(), 1);
        RelicSounds.play(ctx.level(), at.x, at.y, at.z, SoundEvents.SNIFFER_EGG_HATCH, SoundSource.PLAYERS, 1.2f, 1.1f);
        RelicSounds.play(ctx.level(), at.x, at.y, at.z, SoundEvents.ALLAY_ITEM_TAKEN, SoundSource.PLAYERS, 0.8f, 0.8f);
    }

    private static void recall(CastContext ctx, Facsimile f) {
        Vec3 at = f.position();
        Visuals.send(ctx.level(), VfxPacket.Kind.FAMILIAR, ctx.genome(), at, ctx.caster().getBoundingBox().getCenter(), f.getBbHeight(), 0);
        RelicSounds.play(ctx.level(), at.x, at.y, at.z, SoundEvents.ALLAY_ITEM_GIVEN, SoundSource.PLAYERS, 1.0f, 0.7f);
        ThrallService.forget(f);
        f.discard();
    }
}
