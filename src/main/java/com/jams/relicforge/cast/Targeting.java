package com.jams.relicforge.cast;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.entity.RelicProjectile;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.entity.PartEntity;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Works out what a firing hits, per delivery shape, and draws its placeholder visuals.
 * Projectile deliveries launch entities and resolve later, on impact.
 * Deliveries without a known id fall back on their tags, so datapack deliveries still work.
 */
public final class Targeting {
    private Targeting() {}

    /** MARTIAL: a martial art (cast.martial.Martial), which swings the held weapon and resolves its own hits. */
    public enum Shape { PROJECTILE, HITSCAN, BEAM, CONE, AREA_AT_POINT, AROUND_SELF, TOUCH, SELF, DASH, BLINK, WALL, TRAP, ARC, SUMMON, RITE, GRAPPLE, TELEKINESIS, KINESIS, MARTIAL }

    /**
     * @param targets        creatures hit now (empty for projectiles, which resolve on impact)
     * @param point          where ground effects (spikes, residue) belong, or null
     * @param intensityScale damage scale for this firing, below 1 when a split cast divides it
     * @param avoidCenter    true when the point is the caster, so spikes don't trap them
     */
    public record Hit(List<LivingEntity> targets, @Nullable Vec3 point, double intensityScale, boolean avoidCenter) {
        public static Hit none() {
            return new Hit(List.of(), null, 1.0, false);
        }
    }

    /** Vertical reach of area effects below and above their centre. */
    public static final double AREA_BELOW = 1.5, AREA_ABOVE = 3.0;
    private static final double SPLIT_CONE_COS = Math.cos(Math.toRadians(25));
    /** Sweeping arcs cut 140 degrees in front of the caster. */

    /** A delivery's settings (rf240, core.cast.DeliverySpec), or NONE. */
    public static com.jams.relicforge.core.cast.DeliverySpec settings(String delivery) {
        return RelicContent.pool().get(AxisType.DELIVERY, delivery).map(AxisEntry::settings)
                .orElse(com.jams.relicforge.core.cast.DeliverySpec.NONE);
    }

    public static Shape shapeOf(String delivery) {
        if (com.jams.relicforge.core.martial.MartialArt.is(delivery)) return Shape.MARTIAL; // Sweeping Arc included
        // rf240: a delivery that names its shape in its settings has it, whatever its id or tags.
        String set = settings(delivery).shape();
        if (!set.isEmpty()) return switch (set) {
            case "beam" -> Shape.BEAM;
            case "cone" -> Shape.CONE;
            case "area" -> Shape.AREA_AT_POINT;
            case "around" -> Shape.AROUND_SELF;
            case "arc" -> Shape.ARC;
            case "touch" -> Shape.TOUCH;
            case "dash" -> Shape.DASH;
            case "blink" -> Shape.BLINK;
            case "self" -> Shape.SELF;
            case "trap" -> Shape.TRAP;
            case "wall" -> Shape.WALL;
            case "sentinel" -> Shape.SUMMON;
            default -> Shape.HITSCAN; // ray, chain
        };
        return switch (delivery) {
            case "bolt", "thrown_spear", "lobbed_flask" -> Shape.PROJECTILE;
            case "beam" -> Shape.BEAM;
            case "chain" -> Shape.HITSCAN;
            case "ground_eruption", "rain_zone" -> Shape.AREA_AT_POINT;
            case "cone" -> Shape.CONE;
            case "aura", "orbiting_constructs", "domain" -> Shape.AROUND_SELF;
            case "touch" -> Shape.TOUCH;
            case "self_transform", "veil", "vanish", "survey", "waymark", "world_shaper", "metamorph" -> Shape.SELF;
            case "dash_strike" -> Shape.DASH;
            case "blink" -> Shape.BLINK;
            case "grapple" -> Shape.GRAPPLE;
            case "telekinesis" -> Shape.TELEKINESIS;
            case "wall", "rampart" -> Shape.WALL;
            case "ground_trap" -> Shape.TRAP;
            case "sweeping_arc" -> Shape.ARC;
            case "sentinel" -> Shape.SUMMON;
            case "fold", "raise_dead" -> Shape.RITE; // the signature's rite is the cast (rf58)
            case "kinesis" -> Shape.KINESIS; // rf99: a held mass of real material (Kinesis)
            default -> {
                Set<String> tags = RelicContent.pool().get(AxisType.DELIVERY, delivery).map(AxisEntry::provides).orElse(Set.of());
                if (tags.contains("rite_cast")) yield Shape.RITE; // a datapack rite delivery
                if (tags.contains("missile")) yield Shape.PROJECTILE; // rf201: a shot delivery (a datapack's too)
                if (tags.contains("telekinesis")) yield Shape.TELEKINESIS;
                if (tags.contains("channel")) yield Shape.BEAM;
                if (tags.contains("touch")) yield Shape.TOUCH;
                if (tags.contains("dash")) yield Shape.DASH;
                if (tags.contains("blink")) yield Shape.BLINK;
                if (tags.contains("grapple")) yield Shape.GRAPPLE;
                if (tags.contains("trap")) yield Shape.TRAP;
                if (tags.contains("arc")) yield Shape.ARC;
                if (tags.contains("summon")) yield Shape.SUMMON;
                if (tags.contains("self_only")) yield Shape.SELF;
                if (tags.contains("centered")) yield Shape.AROUND_SELF;
                if (tags.contains("projectile")) yield Shape.PROJECTILE;
                if (tags.contains("area")) yield Shape.AREA_AT_POINT;
                yield Shape.HITSCAN;
            }
        };
    }

    public static Hit find(CastContext ctx) {
        LivingEntity caster = ctx.caster();
        Vec3 eye = ctx.eye();
        Vec3 look = ctx.look();
        Vec3 feet = ctx.feet();
        double range = ctx.profile().range();
        int count = 1 + ctx.profile().extraTargets();
        String delivery = ctx.genome().delivery();
        Shape shape = shapeOf(delivery);
        boolean split = ctx.effects().split();
        var set = settings(delivery);
        int tier = ctx.genome().rarity().ordinal();

        // An afterimage only re-fires what leaves the hand; anything that acts on the caster's body stays with them.
        if (ctx.fromAfar() && (Conjured.conjures(ctx) || shape == Shape.TOUCH || shape == Shape.DASH || shape == Shape.BLINK
                || shape == Shape.SELF || shape == Shape.KINESIS)) {
            return Hit.none();
        }

        // Conjured deliveries hand the caster an item; its uses deliver the relic (see Conjured).
        if (Conjured.conjures(ctx)) {
            Conjured.arm(ctx);
            return Hit.none();
        }

        return switch (shape) {
            case PROJECTILE -> {
                // rf201: the relic's own shot (core.cast.ProjectileSpec) decides how many fly and how they spread.
                java.util.List<RelicProjectile> shots = RelicProjectile.volley(ctx, look, ctx.intensity(), split);
                // P7b: paper planes leave the hand with a papery whoosh.
                if (!shots.isEmpty() && RelicProjectile.specFor(ctx).look() == com.jams.relicforge.core.cast.ProjectileSpec.Look.PLANE) {
                    Vec3 h = ctx.hand();
                    com.jams.relicforge.effect.RelicSounds.play(ctx.level(), h.x, h.y, h.z, com.jams.relicforge.registry.ModSounds.look("plane"),
                            net.minecraft.sounds.SoundSource.PLAYERS, 0.9f, 1f);
                }
                yield Hit.none();
            }
            case HITSCAN, BEAM -> {
                // P7b: the Peephole looks through what a door viewer would: doors, trapdoors and glass.
                Vec3 end = set.look().equals("peephole") ? throughGlass(ctx, eye, look, range) : blockEnd(ctx, eye, look, range);
                // rf518: the ray hits as wide as it's drawn (core.visual.BeamLook); railshots and chains keep the thin line.
                double reach = beamReach(ctx, shape, set, delivery, split ? 0.5 : 1.0);
                List<LivingEntity> hits = alongRay(ctx, eye, end, reach);
                List<LivingEntity> picked = new ArrayList<>(hits.subList(0, Math.min(count, hits.size())));
                double scale = 1.0;
                if (split) {
                    LivingEntity second = secondTarget(ctx, eye, look, range, picked);
                    if (second != null) picked.add(second);
                    scale = 0.5;
                }
                boolean chained = (delivery.equals("chain") || set.shape().equals("chain")) && !picked.isEmpty();
                if (chained) {
                    // Chains jump from the first target to its neighbours instead of piercing.
                    // rf257: the hop is the profile's (settings, then tweaks and affixes).
                    picked = chainFrom(ctx, picked.get(0), Math.max(count, picked.size()),
                            ctx.profile().hop() > 0 ? ctx.profile().hop() : com.jams.relicforge.core.cast.DeliveryRules.CHAIN_HOP);
                }
                int density = shape == Shape.BEAM ? 3 : 2;
                if (set.look().equals("hall") && shape == Shape.HITSCAN) {
                    // P7b: the Endless Hall. A corridor of humming tube-light to the last it strikes (or where the aim
                    // stops), hitting harder the further down the hall the first one stands.
                    Vec3 to = picked.isEmpty() ? end : picked.get(picked.size() - 1).getBoundingBox().getCenter();
                    Visuals.look(ctx, "hall", ctx.hand(), to, picked.size(), 0);
                    for (LivingEntity t : picked) Visuals.burst(ctx, t.getBoundingBox().getCenter(), 8);
                    if (!picked.isEmpty()) {
                        scale *= com.jams.relicforge.core.cast.DeliveryRules.hallScale(eye.distanceTo(picked.get(0).getBoundingBox().getCenter()), range);
                    }
                } else if (set.look().equals("rail") && shape == Shape.HITSCAN) {
                    // rf257: a railshot is one hard straight line to where the aim stops, through all it strikes.
                    Visuals.look(ctx, "rail", ctx.hand(), end, picked.size(), 0);
                    for (LivingEntity t : picked) Visuals.burst(ctx, t.getBoundingBox().getCenter(), 8);
                } else if (shape == Shape.BEAM && ctx.sustained() && !chained) {
                    // rf476: a channelled beam is one beam held on between pulses (client.vfx.HeldBeams), as wide as it
                    // hits hard; rf257's searing lance is its white-hot style.
                    double power = com.jams.relicforge.core.visual.BeamLook.channelPower(ctx.profile().damage(), ctx.intensity(),
                            ctx.pulseTicks()) * scale;
                    int style = switch (set.look()) {
                        case "searing" -> com.jams.relicforge.core.visual.BeamLook.SEARING;
                        // P7b: the Parkade's streetlight and the Hotel's door viewer have their own (client.vfx.HeldBeams).
                        case "sodium" -> com.jams.relicforge.core.visual.BeamLook.SODIUM;
                        case "peephole" -> com.jams.relicforge.core.visual.BeamLook.PEEPHOLE;
                        default -> 0;
                    };
                    if (picked.isEmpty()) Visuals.heldBeam(ctx, ctx.hand(), end, power, 0, style);
                    for (int i = 0; i < picked.size(); i++) {
                        Vec3 to = picked.get(i).getBoundingBox().getCenter();
                        Visuals.heldBeam(ctx, ctx.hand(), to, power, i, style);
                        Visuals.burst(ctx, to, 5);
                    }
                    if (set.look().equals("sodium")) sodiumGlare(ctx, picked);
                } else if ((set.look().equals("searing") || set.look().equals("sodium") || set.look().equals("peephole")) && shape == Shape.BEAM) {
                    // rf257: a searing lance draws its own white-hot beam to each it holds (P7b: a sodium lamp its orange
                    // glare from overhead, a peephole its thread and fish-eye).
                    if (picked.isEmpty()) Visuals.look(ctx, set.look(), ctx.hand(), end, 0, 0);
                    for (LivingEntity t : picked) {
                        Visuals.look(ctx, set.look(), ctx.hand(), t.getBoundingBox().getCenter(), 0, 1);
                        Visuals.burst(ctx, t.getBoundingBox().getCenter(), 8);
                    }
                    if (set.look().equals("sodium")) sodiumGlare(ctx, picked);
                } else {
                    // rf476: a shot carries its damage so it's drawn as heavy as it hits.
                    double power = ctx.profile().damage() * ctx.intensity() * scale;
                    if (picked.isEmpty()) Visuals.ray(ctx, ctx.hand(), end, density, power);
                    Vec3 from = ctx.hand();
                    for (LivingEntity t : picked) {
                        Vec3 to = t.getBoundingBox().getCenter();
                        // rf256: a chain jumps creature to creature, crackling whatever its element.
                        if (chained && set.look().equals("rope")) Visuals.look(ctx, "rope", from, to, 0, 0);
                        else if (chained) Visuals.cue(ctx, com.jams.relicforge.core.visual.PowerCue.ARC_HOP, from, to, 0, 0);
                        else Visuals.ray(ctx, ctx.hand(), to, density, power);
                        Visuals.burst(ctx, to, 8);
                        if (chained) from = to;
                    }
                }
                // Withheld Index S2: a claim ticket sticks on what it strikes.
                if (delivery.equals("claim_ticket")) for (LivingEntity t : picked) com.jams.relicforge.withheld.confiscation.ConfiscationFx.ticket(ctx, t);
                // Withheld Index S3: a laid line lays its pipe along the shot (the last one's far end sprays too).
                // Withheld Index S8: the walls round what it hits punch out at it; a drawer slides out and shuts on it.
                if (delivery.equals("extrude")) for (LivingEntity t : picked) com.jams.relicforge.withheld.extrude.ExtrudeFx.extrude(ctx, t);
                if (delivery.equals("drawer")) for (LivingEntity t : picked) com.jams.relicforge.withheld.extrude.ExtrudeFx.drawer(ctx, t);
                // Withheld Index S7: a misfiled shot sends its target off a way; cut and paste sets it down before you.
                if (delivery.equals("misfiled")) for (LivingEntity t : picked) com.jams.relicforge.withheld.refiling.RefilingFx.misfiled(ctx, t);
                if (delivery.equals("cut_and_paste")) for (LivingEntity t : picked) com.jams.relicforge.withheld.refiling.RefilingFx.cutAndPaste(ctx, t);
                // Withheld Index S6: a rivet pins what it strikes to the wall behind it.
                if (delivery.equals("rivet_gun")) for (LivingEntity t : picked) com.jams.relicforge.withheld.ablative.AblativeFx.rivet(ctx, t, 40);
                if (delivery.equals("air_bubble")) for (LivingEntity t : picked) com.jams.relicforge.withheld.ballast.BallastFx.bubble(ctx, t);
                if (delivery.equals("strand_shot")) for (LivingEntity t : picked) com.jams.relicforge.withheld.cradle.CradleFx.strandShot(ctx, t);
                if (delivery.equals("laid_line")) com.jams.relicforge.withheld.pipework.PipeworkFx.laidLine(ctx, ctx.hand(), picked.isEmpty() ? end : picked.get(0).getBoundingBox().getCenter());
                // rf282: a lane rope hauls in what it strung together.
                if (chained && set.look().equals("rope")) reel(ctx, picked);
                Vec3 point = picked.isEmpty() ? end : picked.get(0).position();
                yield new Hit(picked, point, scale, false);
            }
            case CONE -> {
                // rf240: a cone's reach and width can be set (rf257: the built-in cone's 7 blocks is its profile range).
                double r = range;
                // rf257: the width is the profile's (settings or the cone's own, then tweaks and affixes).
                double angle = ctx.profile().angle() > 0 ? ctx.profile().angle() : com.jams.relicforge.core.cast.DeliverySpec.CONE_ANGLE;
                double cos = Math.cos(Math.toRadians(angle / 2));
                List<LivingEntity> hits = around(ctx, feet, r).stream()
                        .filter(e -> e.getBoundingBox().getCenter().subtract(eye).normalize().dot(look) > cos)
                        .toList();
                if (set.look().equals("breath") || set.look().equals("steam")) Visuals.look(ctx, set.look(), eye, look.scale(angle), r, 0);
                else Visuals.cone(ctx, eye, look, r, angle);
                Vec3 coneMid = feet.add(look.multiply(1, 0, 1).scale(r * 0.6));
                // P7b: a burst pipe's steam hangs where it vented a moment, scalding what walks into it.
                if (set.look().equals("steam") && !ctx.sustained()) steamCloud(ctx, coneMid);
                // The Bloom's Cap Breath: the gill spores hang where they were breathed.
                if (set.look().equals("spores")) com.jams.relicforge.bloom.relic.BloomRelicFx.spores(ctx, coneMid, r);
                // Withheld Index S6: spall is a cone of shrapnel.
                if (delivery.equals("spall")) com.jams.relicforge.withheld.ablative.AblativeFx.spall(ctx, hits, eye, look, r);
                yield new Hit(hits, coneMid, 1.0, false);
            }
            case AREA_AT_POINT -> {
                Vec3 point = blockEnd(ctx, eye, look, range);
                double radius = ctx.profile().radius();
                if (set.look().equals("meteor")) {
                    // rf257: a meteor is seen coming and lands a moment later; the hit waits for it.
                    meteor(ctx, point, radius);
                    yield Hit.none();
                }
                if (set.has("belt")) {
                    // rf282: a conveyor runs from your feet towards the aim; the hit stamps down at its end when it stops.
                    conveyor(ctx, feet, point, radius, set.num("belt", ctx.genome().rarity().ordinal(), 6));
                    yield Hit.none();
                }
                // P7b: the floor stock's areas that land over time.
                if (set.look().equals("pages")) {
                    pages(ctx, point, radius);
                    yield Hit.none();
                }
                // Withheld Index S1: from the roof or the loft.
                // Withheld Index S4: a guy line's post (its line lands the relic, not the cast).
                if (set.look().equals("guy_post")) {
                    com.jams.relicforge.withheld.cradle.CradleFx.guyPost(ctx, point);
                    yield Hit.none();
                }
                if (set.look().equals("flyline")) yield com.jams.relicforge.withheld.rigging.RiggingLooks.flyline(ctx, point, radius);
                if (set.look().equals("sandbag")) {
                    com.jams.relicforge.withheld.rigging.RiggingLooks.sandbag(ctx, point, radius);
                    yield Hit.none();
                }
                // The Bloom's Pod Volley: the pods burst as they come down, a moment on.
                if (set.look().equals("pods")) {
                    com.jams.relicforge.bloom.relic.BloomRelicFx.pods(ctx, point, radius);
                    yield Hit.none();
                }
                if (set.look().equals("wave")) yield wave(ctx, point, radius, false);
                if (set.look().equals("tannoy")) {
                    tannoy(ctx, point, radius, false);
                    yield Hit.none();
                }
                if (set.look().equals("nova") || set.look().equals("thorns")) Visuals.look(ctx, set.look(), point, point, radius, 0);
                else if (delivery.equals("rain_zone") || set.look().equals("rain")) Visuals.rain(ctx, point, radius);
                else if (delivery.equals("ground_eruption") || set.look().equals("eruption")) Visuals.eruption(ctx, point, radius);
                else if (set.look().equals("cataclysm")) Visuals.cue(ctx, com.jams.relicforge.core.visual.PowerCue.CATACLYSM, point, point, (float) radius, 0);
                else Visuals.ring(ctx, point, radius);
                // Withheld Index S5: a depth charge bursts up a moment after it lands.
                if (delivery.equals("depth_charge")) com.jams.relicforge.withheld.ballast.BallastFx.depthCharge(ctx, point, radius);
                yield new Hit(inArea(ctx, point, radius), point, 1.0, false);
            }
            case AROUND_SELF -> {
                double radius = ctx.profile().radius();
                if (delivery.equals("orbiting_constructs")) {
                    // rf89: the constructs hit what they pass through themselves, tick by tick (Orbits).
                    Orbits.pulse(ctx);
                    yield new Hit(List.of(), feet, 1.0, true);
                }
                // The Bloom's Smokestack: the plume and its haze do the work.
                if (set.look().equals("smokestack")) {
                    if (!ctx.sustained()) com.jams.relicforge.bloom.relic.BloomRelicFx.smokestack(ctx, feet, radius);
                    yield new Hit(List.of(), null, 1.0, true);
                }
                if (set.look().equals("wave")) yield wave(ctx, feet, radius, true);
                if (set.look().equals("tannoy")) {
                    tannoy(ctx, feet, radius, true);
                    yield new Hit(List.of(), null, 1.0, true);
                }
                if (set.look().equals("pages")) {
                    pages(ctx, feet, radius);
                    yield new Hit(List.of(), null, 1.0, true);
                }
                if (set.look().equals("nova") || set.look().equals("thorns")) Visuals.look(ctx, set.look(), feet, feet, radius, 0);
                else if (set.look().equals("rain")) Visuals.rain(ctx, feet, radius);
                else if (set.look().equals("eruption")) Visuals.eruption(ctx, feet, radius);
                else if (set.look().equals("cataclysm")) Visuals.cue(ctx, com.jams.relicforge.core.visual.PowerCue.CATACLYSM, feet, feet, (float) radius, 0);
                else Visuals.ring(ctx, feet.add(0, 0.2, 0), radius);
                yield new Hit(inArea(ctx, feet, radius), feet, 1.0, true);
            }
            case SELF -> {
                // rf100: vanishing is the toggle itself (stealth.Vanish follows it); nothing to hit or show.
                if (delivery.equals("vanish")) yield new Hit(List.of(), null, 1.0, true);
                // rf122: shapes are the toggle itself (shape.ShapeService follows it); its payloads ride on the arms' blows.
                if (delivery.equals(com.jams.relicforge.core.shape.ShapeRoll.DELIVERY)) yield new Hit(List.of(), null, 1.0, true);
                // rf101: a survey shows the land; it touches nothing.
                if (delivery.equals("survey") || delivery.equals("world_shaper")) {
                    if (caster instanceof net.minecraft.server.level.ServerPlayer sp) com.jams.relicforge.nav.Survey.cast(sp, ctx.genome());
                    yield new Hit(List.of(), null, 1.0, true);
                }
                // rf107: a waymark relic rolls the thread to your stake.
                if (delivery.equals("waymark")) {
                    if (caster instanceof net.minecraft.server.level.ServerPlayer sp) com.jams.relicforge.nav.Survey.thread(sp, ctx.genome());
                    yield new Hit(List.of(), null, 1.0, true);
                }
                if (delivery.equals("veil")) {
                    // rf87: a parry. The form draws itself; its payloads go back at whatever strikes through it
                    // (form.FormService.onAttacked), not at anything now.
                    if (caster instanceof net.minecraft.server.level.ServerPlayer sp) {
                        com.jams.relicforge.form.FormService.phase(sp, ctx.genome(),
                                com.jams.relicforge.core.form.VeilForm.parryTicks(ctx.genome().rarity()));
                    }
                    yield new Hit(List.of(), null, 1.0, true);
                }
                Visuals.swirl(ctx, feet);
                yield new Hit(List.of(), feet, 1.0, true);
            }
            case TOUCH -> {
                // Charged strikes: the hands take the power; melee hits deliver it (see Infusions).
                Infusions.start(ctx);
                yield Hit.none();
            }
            case DASH -> Movement.dash(ctx);
            case BLINK -> Movement.blink(ctx);
            case GRAPPLE -> com.jams.relicforge.effect.ChainService.grapple(ctx);
            case TELEKINESIS -> com.jams.relicforge.effect.Telekinesis.pulse(ctx);
            case WALL -> {
                Vec3 point = blockEnd(ctx, eye, look, range);
                yield Conjuring.wall(ctx, point, look);
            }
            case TRAP -> {
                Conjuring.trap(ctx, blockEnd(ctx, eye, look, range));
                yield Hit.none();
            }
            case ARC -> {
                double radius = ctx.profile().radius();
                Vec3 flatLook = new Vec3(look.x, 0, look.z);
                Vec3 dir = flatLook.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : flatLook.normalize();
                double angle = ctx.profile().angle() > 0 ? ctx.profile().angle() : com.jams.relicforge.core.cast.DeliverySpec.ARC_ANGLE;
                double arcCos = Math.cos(Math.toRadians(angle / 2));
                List<LivingEntity> hits = inArea(ctx, feet, radius).stream().filter(e -> {
                    Vec3 to = new Vec3(e.getX() - feet.x, 0, e.getZ() - feet.z);
                    return to.lengthSqr() < 1.0 || to.normalize().dot(dir) > arcCos;
                }).toList();
                if (set.look().equals("swing")) {
                    // rf256: a heavy weapon's swing (cleave), not the element's sweep (rf257: as wide as the profile's angle).
                    Visuals.cue(ctx, com.jams.relicforge.core.visual.PowerCue.SWING, feet.add(0, caster.getBbHeight() * 0.55, 0), dir, (float) radius,
                            (int) Math.round(angle));
                } else Visuals.sweep(ctx, feet.add(0, caster.getBbHeight() * 0.55, 0), dir, radius, angle);
                // Withheld Index S2: a pat-down takes one thing off each it touches.
                if (delivery.equals("pat_down")) for (LivingEntity t : hits) com.jams.relicforge.withheld.confiscation.ConfiscationFx.takeOne(ctx, t);
                yield new Hit(hits, feet.add(dir.scale(radius * 0.6)), 1.0, true);
            }
            case SUMMON -> {
                Conjuring.sentinel(ctx, blockEnd(ctx, eye, look, Math.min(range, 6)));
                yield Hit.none();
            }
            case RITE -> com.jams.relicforge.rite.RiteRuntime.cast(ctx);
            case MARTIAL -> com.jams.relicforge.cast.martial.Martial.fire(ctx);
            case KINESIS -> {
                // rf99: the mass strikes what it touches itself; letting go throws or shapes it (Kinesis).
                Kinesis.pulse(ctx);
                yield new Hit(List.of(), null, 1.0, true);
            }
        };
    }

    /** rf257: ticks a meteor (the "meteor" look) is seen falling before it lands. */
    public static final int METEOR_TICKS = com.jams.relicforge.core.cast.DeliveryRules.METEOR_TICKS;

    /**
     * rf257: a stone of the relic's own material comes down out of the sky behind the caster onto {@code point} and
     * lands {@link #METEOR_TICKS} later: everything within {@code radius} then takes the cast, with its ground effects,
     * and is thrown up and out. A ring on the ground shows where while it falls. It needs no open sky: under a roof it
     * still comes down, a rite's meteor in small.
     */
    private static void meteor(CastContext ctx, Vec3 point, double radius) {
        Vec3 flat = new Vec3(ctx.look().x, 0, ctx.look().z);
        flat = flat.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : flat.normalize();
        Vec3 from = point.add(flat.scale(-12)).add(0, 30, 0);
        float crater = (float) Math.max(1, radius * 0.4);
        Visuals.look(ctx, "meteor", point, new Vec3(METEOR_TICKS, 0, 0), radius, 0);
        Visuals.send(ctx.level(), com.jams.relicforge.network.VfxPacket.Kind.STAR_FALL, ctx.genome(), from, point, crater, METEOR_TICKS);
        com.jams.relicforge.effect.RelicScheduler.later(METEOR_TICKS, () -> {
            if (ctx.caster().isRemoved() || ctx.caster().level() != ctx.level()) return;
            Visuals.look(ctx, "meteor", point, point, radius, 1);
            com.jams.relicforge.effect.RelicSounds.play(ctx.level(), point.x, point.y, point.z, net.minecraft.sounds.SoundEvents.GENERIC_EXPLODE,
                    net.minecraft.sounds.SoundSource.PLAYERS, 2f, 0.7f);
            List<LivingEntity> hit = inArea(ctx, point, radius);
            com.jams.relicforge.cast.EffectRunner.resolve(ctx, hit, point, false);
            for (LivingEntity e : hit) {
                Vec3 away = e.position().subtract(point).multiply(1, 0, 1);
                away = away.lengthSqr() < 1e-4 ? Vec3.ZERO : away.normalize();
                e.push(away.x * 0.6, 0.45, away.z * 0.6);
                e.hurtMarked = true;
            }
        });
    }

    /**
     * rf282 (the Boiler Rooms' Conveyor): a belt laid into the ground from the caster's feet towards {@code point}, straight
     * along the nearest of the four ways and as long as the aim reaches (at most DeliverySpec.BELT_LENGTH), running flat
     * out for {@code seconds} and carrying whatever stands on it (the caster too) to its far end, where everything within
     * {@code radius} then takes the cast, stamped as by a press. The belt is lent to the world (effect.LentBlocks) and
     * needs a caster who may change the ground there; without one the stamp still comes down at the end.
     */
    private static void conveyor(CastContext ctx, Vec3 feet, Vec3 point, double radius, double seconds) {
        net.minecraft.core.Direction dir = net.minecraft.core.Direction.getNearest(point.x - feet.x, 0, point.z - feet.z);
        if (dir.getAxis().isVertical()) dir = ctx.caster().getDirection();
        double reach = (point.x - feet.x) * dir.getStepX() + (point.z - feet.z) * dir.getStepZ();
        int length = (int) Math.max(2, Math.min(com.jams.relicforge.core.cast.DeliverySpec.BELT_LENGTH, Math.round(reach) + 1));
        int ticks = (int) Math.round(seconds * 20);
        com.jams.relicforge.core.compose.EffectSpec belt = com.jams.relicforge.core.compose.EffectSpec.of("set_block",
                "block", "relicforge:process_line", "state", java.util.Map.of("facing", dir.getSerializedName(),
                        "variant", com.jams.relicforge.core.backrooms.Tile.LINE_BELT, "running", true),
                "shape", "line", "width", length, "replace", List.of("ground"), "target", "self");
        com.jams.relicforge.effect.BlockWorks.lay(ctx, belt, feet, ticks, dir.getStepX(), dir.getStepZ());
        Vec3 end = new Vec3(Math.floor(feet.x) + 0.5 + dir.getStepX() * (length - 1), feet.y, Math.floor(feet.z) + 0.5 + dir.getStepZ() * (length - 1));
        Visuals.ring(ctx, end, radius);
        com.jams.relicforge.effect.RelicSounds.play(ctx.level(), feet.x, feet.y, feet.z, net.minecraft.sounds.SoundEvents.PISTON_EXTEND,
                net.minecraft.sounds.SoundSource.PLAYERS, 1.2f, 0.6f);
        com.jams.relicforge.effect.RelicScheduler.later(ticks, () -> {
            if (ctx.caster().isRemoved() || ctx.caster().level() != ctx.level()) return;
            Visuals.ring(ctx, end, radius);
            Visuals.burst(ctx, end, 12);
            com.jams.relicforge.effect.RelicSounds.play(ctx.level(), end.x, end.y, end.z, net.minecraft.sounds.SoundEvents.ANVIL_LAND,
                    net.minecraft.sounds.SoundSource.PLAYERS, 1.5f, 0.5f);
            List<LivingEntity> hit = inArea(ctx, end, radius);
            com.jams.relicforge.cast.EffectRunner.resolve(ctx, hit, end, false);
        });
    }

    // --- P7b: the Backrooms floor deliveries -------------------------------------------------------------------

    /**
     * The Wave Machine: a swell races out from {@code centre} to {@code radius} over DeliveryRules.WAVE_TICKS, and each
     * creature takes the cast as it reaches them, thrown on outward (a boss only takes the hit). What stands at the centre
     * is caught at once; the rest a tick or so later the further out they are.
     */
    private static Hit wave(CastContext ctx, Vec3 centre, double radius, boolean aroundSelf) {
        Visuals.look(ctx, "wave", centre, centre, radius, 0);
        int ticks = com.jams.relicforge.core.cast.DeliveryRules.WAVE_TICKS;
        java.util.Map<Integer, List<LivingEntity>> byTick = new java.util.TreeMap<>();
        for (LivingEntity e : inArea(ctx, centre, radius)) {
            double d = Math.sqrt((e.getX() - centre.x) * (e.getX() - centre.x) + (e.getZ() - centre.z) * (e.getZ() - centre.z));
            byTick.computeIfAbsent((int) Math.round(Math.min(1, d / Math.max(0.5, radius)) * ticks), k -> new ArrayList<>()).add(e);
        }
        List<LivingEntity> now = byTick.getOrDefault(0, List.of());
        swept(now, centre);
        for (var e : byTick.entrySet()) {
            if (e.getKey() == 0) continue;
            List<LivingEntity> caught = e.getValue();
            com.jams.relicforge.effect.RelicScheduler.later(e.getKey(), () -> {
                if (ctx.caster().isRemoved() || ctx.caster().level() != ctx.level()) return;
                List<LivingEntity> still = caught.stream().filter(t -> t.isAlive() && t.level() == ctx.level()).toList();
                if (still.isEmpty()) return;
                EffectRunner.resolve(ctx, still, null, aroundSelf);
                swept(still, centre);
            });
        }
        return new Hit(now, centre, 1.0, aroundSelf);
    }

    /** The swell carries what it passes on out with it. */
    private static void swept(List<LivingEntity> caught, Vec3 centre) {
        for (LivingEntity t : caught) {
            if (EffectPrimitives.boss(t)) continue;
            Vec3 away = t.position().subtract(centre).multiply(1, 0, 1);
            away = away.lengthSqr() < 1e-4 ? Vec3.ZERO : away.normalize();
            t.push(away.x * 0.55, 0.22, away.z * 0.55);
            t.hurtMarked = true;
        }
    }

    /**
     * The PA System: the chime goes out at once, and DeliveryRules.TANNOY_TICKS later the announcement: everything then in
     * reach of the speaker (the caster, wherever they've got to; the spot it was cast at for one at a point) takes the cast.
     */
    private static void tannoy(CastContext ctx, Vec3 centre, double radius, boolean aroundSelf) {
        Visuals.look(ctx, "tannoy", centre, centre, radius, 0);
        com.jams.relicforge.effect.RelicScheduler.later(com.jams.relicforge.core.cast.DeliveryRules.TANNOY_TICKS, () -> {
            if (ctx.caster().isRemoved() || ctx.caster().level() != ctx.level()) return;
            Vec3 at = aroundSelf ? ctx.caster().position() : centre;
            Visuals.look(ctx, "tannoy", at, at, radius, 1);
            EffectRunner.resolve(ctx, inArea(ctx, at, radius), at, aroundSelf);
        });
    }

    /**
     * Torn Pages: pages flutter down over the spot for a second and a half and cut what stands under them twice
     * (DeliveryRules.PAGES_TICKS), each cut DeliveryRules.PAGES_SHARE of the cast. Its ground effects land with the first.
     */
    private static void pages(CastContext ctx, Vec3 point, double radius) {
        Visuals.look(ctx, "pages", point, point, radius, 0);
        CastContext cut = ctx.withIntensity(ctx.intensity() * com.jams.relicforge.core.cast.DeliveryRules.PAGES_SHARE);
        int[] when = com.jams.relicforge.core.cast.DeliveryRules.PAGES_TICKS;
        for (int i = 0; i < when.length; i++) {
            final boolean first = i == 0;
            com.jams.relicforge.effect.RelicScheduler.later(when[i], () -> {
                if (ctx.caster().isRemoved() || ctx.caster().level() != ctx.level()) return;
                List<LivingEntity> under = inArea(cut, point, radius);
                for (LivingEntity e : under) e.invulnerableTime = 0;
                EffectRunner.resolve(cut, under, first ? point : null, false);
            });
        }
    }

    /** The Steam Line's cloud where it vented: twice a second it scalds (steam damage) what stands in it. */
    private static void steamCloud(CastContext ctx, Vec3 at) {
        com.jams.relicforge.core.compose.EffectSpec cloud = com.jams.relicforge.core.compose.EffectSpec.of("cloud",
                "radius", com.jams.relicforge.core.cast.DeliveryRules.STEAM_RADIUS, "seconds", com.jams.relicforge.core.cast.DeliveryRules.STEAM_SECONDS,
                "effects", List.of(com.jams.relicforge.core.compose.EffectSpec.of("damage", "share", com.jams.relicforge.core.cast.DeliveryRules.STEAM_SHARE,
                        "type", "steam")));
        EffectPrimitives.apply(ctx, cloud, null, at);
    }

    /** The Sodium Lamp: what it holds in its glare is lit up for everyone (Glowing a moment, renewed while it's held). */
    private static void sodiumGlare(CastContext ctx, List<LivingEntity> held) {
        for (LivingEntity t : held) {
            if (!com.jams.relicforge.support.Allies.pvp(ctx.caster(), t)) continue;
            t.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.GLOWING, 20, 0, false, false),
                    ctx.caster());
        }
    }

    /**
     * P7b: where a Peephole's aim stops. It looks straight through doors, trapdoors, glass and panes (as many as three of
     * them), stopping at the first other solid block or full range.
     */
    public static Vec3 throughGlass(CastContext ctx, Vec3 eye, Vec3 look, double range) {
        Vec3 from = eye, end = eye.add(look.scale(range));
        for (int seen = 0; seen <= 3; seen++) {
            BlockHitResult hit = ctx.level().clip(new ClipContext(from, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, ctx.caster()));
            if (hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS) return hit.getLocation();
            var state = ctx.level().getBlockState(hit.getBlockPos());
            boolean viewer = state.is(net.minecraft.tags.BlockTags.DOORS) || state.is(net.minecraft.tags.BlockTags.TRAPDOORS)
                    || state.is(net.minecraftforge.common.Tags.Blocks.GLASS) || state.is(net.minecraftforge.common.Tags.Blocks.GLASS_PANES);
            if (!viewer || seen == 3) return hit.getLocation();
            // On past the door: from just beyond the block it met.
            net.minecraft.world.phys.AABB box = new net.minecraft.world.phys.AABB(hit.getBlockPos());
            var out = box.clip(end, hit.getLocation());
            from = out.map(v -> v.add(look.scale(0.02))).orElse(hit.getLocation().add(look.scale(1.0)));
            if (from.distanceToSqr(eye) >= range * range) return end;
        }
        return end;
    }

    public static Vec3 handPos(LivingEntity caster) {
        return Casters.hand(caster);
    }

    /** Where the aim ray stops: the first solid block, or full range. */
    public static Vec3 blockEnd(CastContext ctx, Vec3 eye, Vec3 look, double range) {
        Vec3 end = eye.add(look.scale(range));
        BlockHitResult hit = ctx.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, ctx.caster()));
        return hit.getLocation();
    }

    /**
     * Valid targets whose hitbox the segment passes through, nearest first. rf296: a Facsimile's arms, head and legs
     * (its part entities) count as its body, so a beam meets it where melee and arrows do.
     */
    public static List<LivingEntity> alongRay(CastContext ctx, Vec3 from, Vec3 to) {
        return alongRay(ctx, from, to, com.jams.relicforge.core.visual.BeamLook.HIT_PAD);
    }

    /** As above, hitting whatever comes within {@code reach} blocks of the line (rf518: a beam's drawn half-width). */
    public static List<LivingEntity> alongRay(CastContext ctx, Vec3 from, Vec3 to, double reach) {
        AABB box = new AABB(from, to).inflate(1.0 + reach);
        java.util.Map<LivingEntity, Double> nearest = new java.util.LinkedHashMap<>();
        for (Entity e : ctx.level().getEntities((Entity) null, box, e -> {
            if (e instanceof PartEntity<?> && !e.isPickable()) return false; // an empty part slot has no box
            LivingEntity body = living(e);
            return body != null && isValidTarget(ctx, body);
        })) {
            var at = e.getBoundingBox().inflate(reach).clip(from, to);
            if (at.isEmpty()) continue;
            nearest.merge(living(e), at.get().distanceToSqr(from), Math::min);
            if (e instanceof com.jams.relicforge.entity.FacsimilePart part && (part.piece() == com.jams.relicforge.core.facsimile.HitParts.Piece.ARM
                    || part.piece() == com.jams.relicforge.core.facsimile.HitParts.Piece.LEG) && ctx.caster() instanceof net.minecraft.server.level.ServerPlayer sp)
                com.jams.relicforge.advancement.CodeAdvancements.award(sp, "field/limb");
        }
        List<LivingEntity> hits = new ArrayList<>(nearest.keySet());
        hits.sort(Comparator.comparingDouble(nearest::get));
        return hits;
    }

    /**
     * rf518: how far from its line a hitscan or beam cast hits, matching how wide it's drawn (see {@link #find}): a held
     * channel by its damage per second, a one-off ray by its damage per hit, scaled down like its look when split.
     */
    private static double beamReach(CastContext ctx, Shape shape, com.jams.relicforge.core.cast.DeliverySpec set, String delivery, double scale) {
        boolean chain = delivery.equals("chain") || set.shape().equals("chain");
        if (chain || (set.look().equals("rail") || set.look().equals("hall")) && shape == Shape.HITSCAN) return com.jams.relicforge.core.visual.BeamLook.HIT_PAD;
        if (shape == Shape.BEAM && ctx.sustained())
            return com.jams.relicforge.core.visual.BeamLook.heldReach(com.jams.relicforge.core.visual.BeamLook.channelPower(
                    ctx.profile().damage(), ctx.intensity(), ctx.pulseTicks()) * scale);
        if ((set.look().equals("searing") || set.look().equals("sodium") || set.look().equals("peephole")) && shape == Shape.BEAM)
            return com.jams.relicforge.core.visual.BeamLook.HIT_PAD;
        return com.jams.relicforge.core.visual.BeamLook.rayReach(ctx.profile().damage() * ctx.intensity() * scale, shape == Shape.BEAM);
    }

    /** rf296: the creature an entity belongs to: a Facsimile for one of its hit parts, else the entity itself. */
    public static Entity body(Entity e) {
        return e instanceof PartEntity<?> part ? part.getParent() : e;
    }

    /** rf296: the living creature a look or shot met, through its parts (see {@link #body}), or null. */
    @Nullable
    public static LivingEntity living(@Nullable Entity e) {
        return e != null && body(e) instanceof LivingEntity le ? le : null;
    }

    /** rf296: a mimic sitting still as its disguise: homing and "nearest foe" picks don't see through it. */
    public static boolean disguised(Entity e) {
        return e instanceof com.jams.relicforge.entity.MimicFacsimile m && m.disguised();
    }

    /** split_cast: the valid target closest to the aim line, inside a narrow cone, that isn't already hit. */
    @Nullable
    private static LivingEntity secondTarget(CastContext ctx, Vec3 eye, Vec3 look, double range, List<LivingEntity> already) {
        return around(ctx, eye, range).stream()
                .filter(e -> !already.contains(e))
                .filter(e -> e.getBoundingBox().getCenter().subtract(eye).normalize().dot(look) > SPLIT_CONE_COS)
                .max(Comparator.comparingDouble(e -> e.getBoundingBox().getCenter().subtract(eye).normalize().dot(look)))
                .orElse(null);
    }

    /**
     * A lane rope's haul (rf282): those it strung are pulled in toward their middle; one alone, toward the caster.
     * A boss is too heavy to haul.
     */
    private static void reel(CastContext ctx, List<LivingEntity> strung) {
        if (strung.isEmpty()) return;
        Vec3 mid = Vec3.ZERO;
        for (LivingEntity t : strung) mid = mid.add(t.position());
        mid = strung.size() == 1 ? ctx.caster().position() : mid.scale(1.0 / strung.size());
        for (LivingEntity t : strung) {
            if (EffectPrimitives.boss(t)) continue;
            Vec3 to = mid.subtract(t.position()).multiply(1, 0, 1);
            double d = to.length();
            if (d < 1.2) continue;
            Vec3 pull = to.scale(Math.min(1.1, 0.25 + d * 0.08) / d);
            t.setDeltaMovement(t.getDeltaMovement().add(pull.x, 0.2, pull.z));
            t.hurtMarked = true;
        }
    }

    private static List<LivingEntity> chainFrom(CastContext ctx, LivingEntity first, int count, double hop) {
        List<LivingEntity> chain = new ArrayList<>();
        chain.add(first);
        LivingEntity current = first;
        while (chain.size() < count) {
            final LivingEntity from = current;
            LivingEntity next = around(ctx, from.position(), hop).stream()
                    .filter(e -> !chain.contains(e))
                    .min(Comparator.comparingDouble(e -> e.distanceToSqr(from)))
                    .orElse(null);
            if (next == null) break;
            chain.add(next);
            current = next;
        }
        return chain;
    }

    /**
     * Area effects: a cylinder, so what's hit matches the border drawn on the ground exactly.
     * Anything whose feet are within {@code radius} horizontally and roughly level with the centre.
     */
    public static List<LivingEntity> inArea(CastContext ctx, Vec3 center, double radius) {
        AABB box = new AABB(center.x - radius, center.y - AREA_BELOW, center.z - radius,
                center.x + radius, center.y + AREA_ABOVE, center.z + radius);
        double r2 = radius * radius;
        return ctx.level().getEntitiesOfClass(LivingEntity.class, box, e -> {
            if (!isValidTarget(ctx, e)) return false;
            double dx = e.getX() - center.x, dz = e.getZ() - center.z;
            return dx * dx + dz * dz <= r2;
        });
    }

    public static List<LivingEntity> around(CastContext ctx, Vec3 center, double radius) {
        AABB box = new AABB(center, center).inflate(radius);
        double r2 = radius * radius;
        return ctx.level().getEntitiesOfClass(LivingEntity.class, box,
                e -> isValidTarget(ctx, e) && e.getBoundingBox().getCenter().distanceToSqr(center) <= r2);
    }

    /**
     * Never the caster, its mount or its thralls, nor anyone a mob caster spares (see {@link Casters#spares}). With the enemies_only modifier, also never allies or the caster's pets;
     * without it, area effects are indiscriminate, as the book's are.
     */
    public static boolean isValidTarget(CastContext ctx, LivingEntity e) {
        LivingEntity caster = ctx.caster();
        if (e == caster || !e.isAlive() || e.isSpectator()) return false;
        if (Casters.spares(caster, e)) return false;
        // Nor the horse (or Behemoth, boat-mate, possessed body) under it: see Allies.mount.
        if (com.jams.relicforge.support.Allies.mount(caster, e)) return false;
        // Crews (G4A): a Crew-mate, or anything a Crew-mate owns, is never caught in your powers.
        if (com.jams.relicforge.party.Crews.same(caster, e)) return false;
        // Nor a player PvP spares (the overworld, an arrival grace): never picked, so nothing of a power lands on them.
        if (e instanceof net.minecraft.world.entity.player.Player && !com.jams.relicforge.support.Allies.pvp(caster, e)) return false;
        // Your own thralls (rf58) are never in the way of your own powers.
        if (e instanceof com.jams.relicforge.entity.Facsimile f && caster.getUUID().equals(f.thrallOwner())) return false;
        // Nor are creatures whose will it has taken (rf63).
        if (com.jams.relicforge.rite.DominionService.serves(e, caster)) return false;
        // Nor are the creatures it summoned (rf204).
        if (com.jams.relicforge.effect.Summons.serves(e, caster)) return false;
        // Nor its own doubles and decoys (rf249): they stand in for it, not against it.
        // A Release spirit you challenged is bound to you but fights you (Doppelganger.foe): your powers must reach it.
        if (e instanceof com.jams.relicforge.entity.Doppelganger d && !d.foe() && d.ownerId().map(caster.getUUID()::equals).orElse(false)) return false;
        // Nor its Manifest spirit, which is part of it.
        if (com.jams.relicforge.manifest.ManifestService.serves(e, caster)) return false;
        // Nor anyone's tamed pet (wolf, cat, parrot, tamed horse) whose owner it would spare: always its own, and another
        // player's wherever PvP spares that player. Auras and other area powers used to cut down the caster's own dogs.
        if (sparedPet(caster, e)) return false;
        if (ctx.profile().enemiesOnly()) {
            if (caster.isAlliedTo(e)) return false;
            if (e instanceof TamableAnimal pet && pet.isOwnedBy(caster)) return false;
        }
        return true;
    }

    /**
     * A player's tamed pet that a power by {@code caster} must leave alone: the caster's own (or, for a pet or summon
     * casting, its player's), or one whose owner {@link com.jams.relicforge.support.Allies#pvp} spares (an offline
     * owner's too, unless the caster is a creature with no player behind it). Hostile creatures someone owns aren't pets.
     */
    public static boolean sparedPet(LivingEntity caster, LivingEntity e) {
        if (!(e instanceof net.minecraft.world.entity.OwnableEntity o) || e instanceof net.minecraft.world.entity.monster.Enemy) return false;
        java.util.UUID owner = o.getOwnerUUID();
        if (owner == null) return false;
        if (owner.equals(caster.getUUID())) return true;
        Player by = caster instanceof Player p ? p : com.jams.relicforge.pvp.PvpZones.playerBehind(caster);
        if (by == null) return false;
        if (owner.equals(by.getUUID())) return true;
        Player keeper = caster.level().getPlayerByUUID(owner);
        return keeper == null || !com.jams.relicforge.support.Allies.pvp(by, keeper);
    }
}
