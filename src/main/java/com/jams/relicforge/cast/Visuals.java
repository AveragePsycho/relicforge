package com.jams.relicforge.cast;

import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.visual.PowerCue;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.VfxPacket;
import com.jams.relicforge.network.VfxPacket.Kind;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;

/**
 * Server-side visual triggers. Each call sends one small packet to players nearby; the client
 * draws it with Lodestone particles, styled from the relic's genome (see client.vfx.RelicVfx).
 */
public final class Visuals {
    private Visuals() {}

    private static final double VIEW_RANGE = 72;

    public static void send(ServerLevel level, Kind kind, RelicGenome genome, Vec3 a, Vec3 b, float radius, float strength) {
        VfxPacket packet = new VfxPacket(kind, genome.seed(), genome.rarity().ordinal(), genome.delivery(), genome.elements(),
                a, b, radius, strength);
        ModNetwork.CHANNEL.send(PacketDistributor.NEAR.with(PacketDistributor.TargetPoint.p(a.x, a.y, a.z, VIEW_RANGE, level.dimension())),
                packet);
    }

    /** The same, for something that kept only the relic's look (rf256, RelicLook). */
    public static void send(ServerLevel level, Kind kind, long seed, int rarity, String delivery, java.util.List<String> elements,
                            Vec3 a, Vec3 b, float radius, float strength) {
        VfxPacket packet = new VfxPacket(kind, seed, rarity, delivery, elements, a, b, radius, strength);
        ModNetwork.CHANNEL.send(PacketDistributor.NEAR.with(PacketDistributor.TargetPoint.p(a.x, a.y, a.z, VIEW_RANGE, level.dimension())),
                packet);
    }

    /** A conjured block crumbling (rf82). Needs no relic: the block's state says what it was made of. */
    public static void crumble(ServerLevel level, net.minecraft.core.BlockPos pos, net.minecraft.world.level.block.state.BlockState state) {
        Vec3 c = Vec3.atCenterOf(pos);
        VfxPacket packet = new VfxPacket(Kind.CRUMBLE, 0, 0, "", java.util.List.of(), c, c, 0,
                net.minecraft.world.level.block.Block.getId(state));
        ModNetwork.CHANNEL.send(PacketDistributor.NEAR.with(PacketDistributor.TargetPoint.p(c.x, c.y, c.z, VIEW_RANGE, level.dimension())),
                packet);
    }

    // --- the newer powers' moments (rf256, core.visual.PowerCue; drawn by client.vfx.PowerCueVfx) ----------------

    /** Cues that repeat while something lasts: only seen up close. */
    private static final java.util.Set<PowerCue> IDLE = java.util.EnumSet.of(PowerCue.SUMMON_BOUND, PowerCue.VENTING, PowerCue.AIM_HELD,
            PowerCue.BOON, PowerCue.RESOURCE_GAIN, PowerCue.SOUL_WAIT, PowerCue.DAZED, PowerCue.CLOUD,
            PowerCue.WOUND_BARBS, PowerCue.WOUND_BLEED, PowerCue.WOUND_GRIEVOUS, PowerCue.WOUND_HAYMAKER);

    private static void cue(ServerLevel level, long seed, int rarity, String delivery, java.util.List<String> elements, PowerCue cue,
                            Vec3 a, Vec3 b, float radius, int theme) {
        VfxPacket packet = new VfxPacket(Kind.CUE, seed, rarity, delivery, elements, a, b, radius, cue.ordinal() + 256f * Math.max(0, theme));
        double range = IDLE.contains(cue) ? 32 : VIEW_RANGE;
        ModNetwork.CHANNEL.send(PacketDistributor.NEAR.with(PacketDistributor.TargetPoint.p(a.x, a.y, a.z, range, level.dimension())), packet);
    }

    /** A power's moment in the colours of the relic it comes from; {@code theme} as the cue says (0 when it has none). */
    public static void cue(ServerLevel level, RelicGenome genome, PowerCue cue, Vec3 a, Vec3 b, float radius, int theme) {
        cue(level, genome.seed(), genome.rarity().ordinal(), genome.delivery(), genome.elements(), cue, a, b, radius, theme);
    }

    public static void cue(CastContext ctx, PowerCue cue, Vec3 a, Vec3 b, float radius, int theme) {
        cue(ctx.level(), ctx.genome(), cue, a, b, radius, theme);
    }

    /** The same, for something that outlived its cast and kept only the relic's look. */
    public static void cue(ServerLevel level, RelicLook look, PowerCue cue, Vec3 a, Vec3 b, float radius, int theme) {
        cue(level, look.seed(), look.rarity(), look.delivery(), look.elements(), cue, a, b, radius, theme);
    }

    /** A resource's moment ({@code PowerCue.RESOURCE_*}, OVERHEAT, VENTING), in the resource's own colour. */
    public static void resource(ServerLevel level, int rgb, PowerCue cue, Vec3 a, float radius) {
        cue(level, rgb & 0xFFFFFFL, 0, "", java.util.List.of(), cue, a, a, radius, 0);
    }

    /** A cue with no relic behind it (PowerCue's "colour" cues: the immune shrug, broken controls, crits...), in {@code rgb}. */
    public static void tinted(ServerLevel level, int rgb, PowerCue cue, Vec3 a, Vec3 b, float radius, int theme) {
        cue(level, rgb & 0xFFFFFFL, 0, "", java.util.List.of(), cue, a, b, radius, theme);
    }

    /** A rule going off in its look (core.visual.ProcTheme): on a creature struck from {@code from}. */
    public static void proc(CastContext ctx, LivingEntity target, Vec3 from, com.jams.relicforge.core.visual.ProcTheme theme) {
        cue(ctx, PowerCue.PROC, target.getBoundingBox().getCenter(), from, target.getBbWidth(), theme.ordinal());
    }

    private static void send(CastContext ctx, Kind kind, Vec3 a, Vec3 b, float radius, float strength) {
        send(ctx.level(), kind, ctx.genome(), a, b, radius, strength);
    }

    /** A martial art's world visual (the ART_* kinds; see VfxPacket.Kind for each one's fields). */
    public static void art(CastContext ctx, Kind kind, Vec3 a, Vec3 b, double radius, double strength) {
        send(ctx, kind, a, b, (float) radius, (float) strength);
    }

        /** Muzzle flash and the element's cast sound at the hand. */
    public static void cast(CastContext ctx, Vec3 hand, Vec3 look) {
        send(ctx, Kind.CAST, hand, look, 0, (float) ctx.intensity());
    }

    /** What a shot is doing when it sends {@link Kind#SHOT} (rf201): see VfxPacket.Kind.SHOT for each one's fields. */
    public static final int SHOT_BOUNCE = 0, SHOT_GLANCE = 1, SHOT_STICK = 2, SHOT_TURN = 3, SHOT_CATCH = 4, SHOT_SPLIT = 5,
            SHOT_FIZZLE = 6,
            /** rf257: a falling volley loosed high (a the hand, b the aim point, radius the patch). */
            SHOT_LOOSE = 7,
            /** rf257: a mine arming (a where, b its surface's normal, radius how near sets it off). */
            SHOT_ARM = 8,
            /** rf257: a mine set off by a creature coming near (a where, b the creature, radius its trip reach). */
            SHOT_TRIP = 9;

    /**
     * What a {@link Kind#WORKS} cue shows (rf254): the sky called (radius the sky it turns to: 0 clear, 1 rain, 2 thunder,
     * 3 sun, 4 moon; a the caster's feet); an enchantment lent (a the caster's feet, b their look, radius 0 the held item,
     * 1 the armour); a body made stronger or weaker (a its feet, b (width, height, 0), radius 1 up or -1 down); a
     * damage resisted or a weakness laid (a its feet, b (width, height, 0), radius the share, negative a weakness).
     */
    public static final int WORKS_SKY = 0, WORKS_ENCHANT = 1, WORKS_BODY = 2, WORKS_WARD = 3;

    /** One of the {@link #WORKS_SKY world-works cues}: see there for each one's fields. */
    public static void works(CastContext ctx, int what, Vec3 a, Vec3 b, double radius) {
        send(ctx.level(), Kind.WORKS, ctx.genome(), a, b, (float) radius, what);
    }

    /** A {@link #WORKS_BODY} or {@link #WORKS_WARD} cue on a creature. */
    public static void worksOn(CastContext ctx, int what, LivingEntity on, double radius) {
        works(ctx, what, on.position(), new Vec3(on.getBbWidth(), on.getBbHeight(), 0), radius);
    }

    /** A shot bouncing, glancing, clinging, turning for home, caught, splitting or giving out (rf201). */
    public static void shot(CastContext ctx, Vec3 a, Vec3 b, float radius, int what) {
        send(ctx, Kind.SHOT, a, b, radius, what);
    }

    /**
     * rf257: a delivery's own look from its settings (core.cast.DeliverySpec.LOOKS), drawn by client.vfx.DeliveryLooks.
     * What {@code a}, {@code b} and {@code radius} mean is the look's (see VfxPacket.Kind.LOOK); {@code variant} picks a
     * moment of it (a meteor's warning, then its landing).
     */
    public static void look(CastContext ctx, String look, Vec3 a, Vec3 b, double radius, int variant) {
        send(ctx, Kind.LOOK, a, b, (float) radius, lookCode(look, variant));
    }

    /** {@code look} and {@code variant} packed into a packet's strength. */
    public static int lookCode(String look, int variant) {
        return com.jams.relicforge.core.cast.DeliverySpec.LOOKS.indexOf(look) * 16 + Math.max(0, Math.min(15, variant));
    }

    /** A projectile landing; {@code splash} is its area radius (0 for a direct hit). */
    public static void impact(CastContext ctx, Vec3 at, Vec3 motion, double splash) {
        send(ctx, Kind.IMPACT, at, motion, (float) splash, 1);
    }

    public static void infuse(CastContext ctx, Vec3 hand, Vec3 look) {
        send(ctx, Kind.INFUSE, hand, look, 0, 1);
    }

    /** A charged touch strike landing on {@code target}, swung from {@code from}. */
    public static void strike(CastContext ctx, LivingEntity target, Vec3 from) {
        send(ctx, Kind.STRIKE, target.getBoundingBox().getCenter(), from, target.getBbWidth(), 1);
    }

    public static void dash(CastContext ctx, Vec3 from, Vec3 to) {
        send(ctx, Kind.DASH, from, to, 1, 1);
    }

    public static void blink(CastContext ctx, Vec3 from, Vec3 to, double radius) {
        send(ctx, Kind.BLINK, from, to, (float) radius, 1);
    }

    /** {@code along} is the wall's direction, {@code halfLength} half its length. */
    public static void wall(CastContext ctx, Vec3 center, Vec3 along, double halfLength) {
        send(ctx, Kind.WALL, center, along, (float) halfLength, 1);
    }

    public static void trap(ServerLevel level, RelicGenome genome, Vec3 at, double radius, boolean triggered) {
        send(level, triggered ? Kind.TRAP_TRIGGER : Kind.TRAP, genome, at, at, (float) radius, 1);
    }

    public static void sweep(CastContext ctx, Vec3 origin, Vec3 look, double radius) {
        send(ctx, Kind.SWEEP, origin, look, (float) radius, 1);
    }

    /** An arc of a set width (rf240, a delivery's settings): {@code angle} degrees across. */
    public static void sweep(CastContext ctx, Vec3 origin, Vec3 look, double radius, double angle) {
        send(ctx, Kind.SWEEP, origin, look, (float) radius, (float) angle);
    }

    /** A sentinel arriving or leaving ({@code burst}), or its idle shimmer every half second. */
    public static void summon(ServerLevel level, RelicGenome genome, Vec3 at, boolean burst) {
        send(level, Kind.SUMMON, genome, at, at, 1, burst ? 1 : 0);
    }

    /** Density 3 or more draws a beam (thicker, continuous between pulses). */
    public static void line(CastContext ctx, Vec3 from, Vec3 to, int density) {
        send(ctx, density >= 3 ? Kind.BEAM : Kind.LINE, from, to, 0, density);
    }

    /** rf476: an attack's ray, drawn as heavy as {@code power} (its damage, core.visual.BeamLook) says it hits. */
    public static void ray(CastContext ctx, Vec3 from, Vec3 to, int density, double power) {
        send(ctx, density >= 3 ? Kind.BEAM : Kind.LINE, from, to, (float) Math.max(0, power), density);
    }

    /**
     * rf476: one pulse of a channelled beam held on (Kind.HELD_BEAM, client.vfx.HeldBeams): the client keeps it lit
     * between pulses and follows the caster's aim. {@code power} is its damage per second, {@code index} which of the
     * cast's targets it holds; an afterimage's beam stays where it was cast from.
     */
    public static void heldBeam(CastContext ctx, Vec3 from, Vec3 to, double power, int index, boolean searing) {
        heldBeam(ctx, from, to, power, index, searing ? com.jams.relicforge.core.visual.BeamLook.SEARING : 0);
    }

    /** As above in a style of its own (core.visual.BeamLook's style bits: SEARING, P7b's SODIUM and PEEPHOLE). */
    public static void heldBeam(CastContext ctx, Vec3 from, Vec3 to, double power, int index, int style) {
        style |= ctx.fromAfar() ? com.jams.relicforge.core.visual.BeamLook.DETACHED : 0;
        send(ctx, Kind.HELD_BEAM, from, to, com.jams.relicforge.core.visual.BeamLook.pack(power, index, style), ctx.caster().getId());
    }


    public static void burst(CastContext ctx, Vec3 at, int count) {
        send(ctx, Kind.BURST, at, at, 0.4f, count);
    }

    public static void ring(CastContext ctx, Vec3 center, double radius) {
        send(ctx, Kind.RING, center, center, (float) radius, 1);
    }

    public static void cone(CastContext ctx, Vec3 eye, Vec3 look, double range) {
        send(ctx, Kind.CONE, eye, look, (float) range, 1);
    }

    /** A cone of a set width (rf240, a delivery's settings): {@code angle} degrees across. */
    public static void cone(CastContext ctx, Vec3 eye, Vec3 look, double range, double angle) {
        send(ctx, Kind.CONE, eye, look, (float) range, (float) angle);
    }

    public static void rain(CastContext ctx, Vec3 center, double radius) {
        send(ctx, Kind.RAIN, center, center, (float) radius, 1);
    }

    public static void eruption(CastContext ctx, Vec3 center, double radius) {
        send(ctx, Kind.ERUPTION, center, center, (float) radius, 1);
    }

    /** The orbit's ring is up (rf89): who carries it, which constructs are away, and whether it just formed. */
    public static void orbit(CastContext ctx, double radius, int missingMask, int form, boolean fresh) {
        LivingEntity c = ctx.caster();
        send(ctx, Kind.ORBIT, c.position(), new Vec3(c.getId(), missingMask, form + (fresh ? 16 : 0)), (float) radius, 0);
    }

    public static void orbitHit(CastContext ctx, Vec3 at, Vec3 motion, int form, boolean swat) {
        send(ctx, Kind.ORBIT_HIT, at, motion, 0, form + (swat ? 8 : 0));
    }

    public static void orbitLoose(CastContext ctx, Vec3 from, Vec3 to, int ticks, int construct, int form, boolean onBlock) {
        send(ctx, Kind.ORBIT_LOOSE, from, to, ticks, construct * 16 + (onBlock ? 8 : 0) + form);
    }

    /** Vines holding {@code target} for {@code ticks} (rf96): b is (its width, its height, ticks). */
    public static void vines(CastContext ctx, LivingEntity target, int ticks) {
        send(ctx, Kind.VINES, target.position(), new Vec3(target.getBbWidth(), target.getBbHeight(), ticks), 0, target.getId());
    }

    /**
     * A data element's hit landing on a creature (rf255, client.vfx.ElementHitFx): a its feet, b (its width, its height, the
     * cue's index in ElementBook.HIT_CUES, -1 for a plain burst), strength its entity id. Drawn in {@code element}'s look, so
     * a two-element relic shows each element's own.
     */
    public static void elementHit(CastContext ctx, LivingEntity target, String element, String cue) {
        RelicGenome g = ctx.genome();
        VfxPacket packet = new VfxPacket(Kind.ELEMENT_HIT, g.seed(), g.rarity().ordinal(), g.delivery(), java.util.List.of(element),
                target.position(), new Vec3(target.getBbWidth(), target.getBbHeight(),
                com.jams.relicforge.core.element.ElementBook.HIT_CUES.indexOf(cue)), 0, target.getId());
        Vec3 a = target.position();
        ModNetwork.CHANNEL.send(PacketDistributor.NEAR.with(PacketDistributor.TargetPoint.p(a.x, a.y, a.z, VIEW_RANGE,
                ctx.level().dimension())), packet);
    }

    /** Tendrils bursting out of the ground round a verdant strike (rf96). */
    public static void sprout(CastContext ctx, Vec3 at, double radius) {
        send(ctx, Kind.SPROUT, at, at, (float) radius, 0);
    }

    /** A kinesis mass's state (rf99), each pulse: b is (caster id, volume, material index), radius how full it is. */
    public static void kinesisMass(CastContext ctx, Vec3 center, int casterId, double volume, int material, float fill) {
        send(ctx, Kind.KINESIS_MASS, center, new Vec3(casterId, volume, material), fill, 0);
    }

    /** Material torn from {@code from} toward the mass at {@code to} (rf99): strength its block state id, -1 for blood. */
    public static void kinesisPull(CastContext ctx, Vec3 from, Vec3 to, int casterId, int stateId) {
        send(ctx, Kind.KINESIS_PULL, from, to, casterId, stateId);
    }

    /** The mass let go (rf99): a where it goes, b (caster id, volume, mode: 0 hurled, 1 slammed into a wall, 2 dropped). */
    public static void kinesisThrow(CastContext ctx, Vec3 to, int casterId, double volume, int mode) {
        send(ctx, Kind.KINESIS_THROW, to, new Vec3(casterId, volume, mode), 0, 0);
    }

    /** A liquid mass cracked as a whip (rf99): a the shoulder, b the way ahead, radius its reach, strength the caster's id. */
    public static void kinesisWhip(CastContext ctx, Vec3 origin, Vec3 dir, double reach, int casterId, int material) {
        send(ctx, Kind.KINESIS_WHIP, origin, dir, (float) reach, casterId);
    }

    /** A borrowed block knitting back into its place (rf99). Needs no relic: the state says what it is. */
    public static void kinesisReturn(ServerLevel level, net.minecraft.core.BlockPos pos, net.minecraft.world.level.block.state.BlockState state) {
        Vec3 c = Vec3.atCenterOf(pos);
        VfxPacket packet = new VfxPacket(Kind.KINESIS_RETURN, 0, 0, "", java.util.List.of(), c, c, 0,
                net.minecraft.world.level.block.Block.getId(state));
        ModNetwork.CHANNEL.send(PacketDistributor.NEAR.with(PacketDistributor.TargetPoint.p(c.x, c.y, c.z, VIEW_RANGE, level.dimension())),
                packet);
    }

    public static void orbitEnd(CastContext ctx) {
        LivingEntity c = ctx.caster();
        send(ctx, Kind.ORBIT_END, c.position(), new Vec3(c.getId(), 0, 0), 0, 0);
    }

    public static void swirl(CastContext ctx, Vec3 feet) {
        send(ctx, Kind.SWIRL, feet, feet, 0.8f, 1);
    }

    public static void shatter(CastContext ctx, Vec3 at, double radius) {
        send(ctx, Kind.SHATTER, at, at, (float) radius, 1);
    }

    public static void rupture(CastContext ctx, Vec3 at, double radius) {
        send(ctx, Kind.RUPTURE, at, at, (float) radius, 1);
    }

    public static void charge(CastContext ctx, Vec3 hand, float fraction) {
        send(ctx, Kind.CHARGE, hand, hand, 1.2f, fraction);
    }

    /** Healing knitting into {@code who}: thrown from the caster's hand when it's someone else (b), else from around them. */
    public static void heal(CastContext ctx, LivingEntity who) {
        Vec3 from = who == ctx.caster() ? who.position() : ctx.hand();
        send(ctx, Kind.HEAL, who.position(), from, who.getBbWidth(), who.getBbHeight());
    }

    // --- conjuration ----------------------------------------------------------------------------

    /** The form gathering in the hand. */
    public static void conjure(ServerLevel level, RelicGenome genome, Vec3 hand, Vec3 look) {
        send(level, Kind.CONJURE, genome, hand, look, 1, 1);
    }

    /** A conjured item coming apart. */
    public static void dissolve(ServerLevel level, RelicGenome genome, Vec3 at) {
        send(level, Kind.DISSOLVE, genome, at, at, 0.6f, 1);
    }

    /** The chakram in flight, one frame: where it is, which way it's moving, how far through its spin. */
    public static void chakram(ServerLevel level, RelicGenome genome, Vec3 at, Vec3 motion, int tick) {
        send(level, Kind.CHAKRAM, genome, at, motion, 0.55f, tick);
    }

    /** A ground shockwave: hammer blows, mines, aftershocks, last rites. */
    public static void shockwave(CastContext ctx, Vec3 at, double radius) {
        send(ctx, Kind.SHOCKWAVE, at, at, (float) radius, 1);
    }

    /** A conjured structure rising out of the ground. */
    public static void rise(CastContext ctx, Vec3 base, double height) {
        send(ctx, Kind.RISE, base, base, 1, (float) height);
    }

    /** Binding lines: harpoon pulls, snares, tethers. */
    public static void tether(CastContext ctx, Vec3 from, Vec3 to) {
        send(ctx, Kind.TETHER, from, to, 0, 1);
    }

    // --- boons and triggers (core.role.BoonCue) ---------------------------------------------

    /**
     * A boon or trigger moment, drawn in the colours of the relic it comes from. {@code except} is a
     * player whose own client already drew it (movement boons are shown at once on the mover's screen).
     */
    public static void boon(ServerLevel level, RelicGenome genome, com.jams.relicforge.core.role.BoonCue cue, Vec3 a, Vec3 b,
                            float r, @javax.annotation.Nullable net.minecraft.server.level.ServerPlayer except) {
        // The faint idle cues only matter up close.
        double range = cue.ordinal() >= com.jams.relicforge.core.role.BoonCue.MAGNET.ordinal()
                && cue != com.jams.relicforge.core.role.BoonCue.TRIGGER ? 32 : VIEW_RANGE;
        VfxPacket packet = new VfxPacket(Kind.BOON, genome.seed(), genome.rarity().ordinal(), genome.delivery(), genome.elements(),
                a, b, r, cue.ordinal());
        ModNetwork.CHANNEL.send(PacketDistributor.NEAR.with(
                () -> new PacketDistributor.TargetPoint(except, a.x, a.y, a.z, range, level.dimension())), packet);
    }

    /**
     * What a trigger's flash carries besides its happening (rf256): b.x is the look of its conditions or its kind
     * (core.visual.ProcTheme; a nocturnal trigger glows like the moon, a cratering one breaks the ground).
     */
    public static Vec3 triggerTheme(com.jams.relicforge.core.role.Triggers.Spec t) {
        return new Vec3(com.jams.relicforge.core.visual.ProcTheme.ofTrigger(t.event(), t.conditions(), t.fall(),
                com.jams.relicforge.core.role.Triggers.LANDING_FALL, t.cue()).ordinal(), 0, 0);
    }

        // --- visuals without a live cast (afflictions, zones) ---------------------------------

    public static void zone(ServerLevel level, RelicGenome genome, Vec3 center, double radius, boolean rain) {
        send(level, rain ? Kind.ZONE_RAIN : Kind.ZONE_PUDDLE, genome, center, center, (float) radius, 1);
    }

    /** Stack markers above a creature's head. */
    public static void marks(ServerLevel level, RelicGenome genome, LivingEntity target, int stacks) {
        Vec3 head = target.position().add(0, target.getBbHeight() + 0.35, 0);
        send(level, Kind.MARKS, genome, head, head, target.getBbWidth(), stacks);
    }

    public static void prison(ServerLevel level, RelicGenome genome, LivingEntity target) {
        send(level, Kind.PRISON, genome, target.position(), target.position(), target.getBbWidth(), target.getBbHeight());
    }

    public static void sunder(ServerLevel level, RelicGenome genome, LivingEntity target) {
        Vec3 mid = target.getBoundingBox().getCenter();
        send(level, Kind.SUNDER, genome, mid, mid, target.getBbWidth(), target.getBbHeight());
    }
}
