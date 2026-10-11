package com.jams.relicforge.cast;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.entity.RelicProjectile;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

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
    private static final double ARC_COS = Math.cos(Math.toRadians(70));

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
                RelicProjectile.volley(ctx, look, ctx.intensity(), split);
                yield Hit.none();
            }
            case HITSCAN, BEAM -> {
                Vec3 end = blockEnd(ctx, eye, look, range);
                List<LivingEntity> hits = alongRay(ctx, eye, end);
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
                    picked = chainFrom(ctx, picked.get(0), Math.max(count, picked.size()),
                            set.num("hop", tier, com.jams.relicforge.core.cast.DeliveryRules.CHAIN_HOP));
                }
                int density = shape == Shape.BEAM ? 3 : 2;
                if (picked.isEmpty()) Visuals.line(ctx, ctx.hand(), end, density);
                Vec3 from = ctx.hand();
                for (LivingEntity t : picked) {
                    Vec3 to = t.getBoundingBox().getCenter();
                    // rf252: a chain jumps creature to creature, crackling whatever its element.
                    if (chained) Visuals.cue(ctx, com.jams.relicforge.core.visual.PowerCue.ARC_HOP, from, to, 0, 0);
                    else Visuals.line(ctx, ctx.hand(), to, density);
                    Visuals.burst(ctx, to, 8);
                    if (chained) from = to;
                }
                Vec3 point = picked.isEmpty() ? end : picked.get(0).position();
                yield new Hit(picked, point, scale, false);
            }
            case CONE -> {
                // rf240: a cone's reach and width can be set; the built-in cone stops at 7 blocks.
                double r = set.has("range") ? range : Math.min(range, 7);
                double cos = Math.cos(Math.toRadians(set.num("angle", tier, com.jams.relicforge.core.cast.DeliverySpec.CONE_ANGLE) / 2));
                List<LivingEntity> hits = around(ctx, feet, r).stream()
                        .filter(e -> e.getBoundingBox().getCenter().subtract(eye).normalize().dot(look) > cos)
                        .toList();
                if (set.has("angle")) Visuals.cone(ctx, eye, look, r, set.num("angle", tier, com.jams.relicforge.core.cast.DeliverySpec.CONE_ANGLE));
                else Visuals.cone(ctx, eye, look, r);
                yield new Hit(hits, feet.add(look.multiply(1, 0, 1).scale(r * 0.6)), 1.0, false);
            }
            case AREA_AT_POINT -> {
                Vec3 point = blockEnd(ctx, eye, look, range);
                double radius = ctx.profile().radius();
                if (delivery.equals("rain_zone") || set.look().equals("rain")) Visuals.rain(ctx, point, radius);
                else if (delivery.equals("ground_eruption") || set.look().equals("eruption")) Visuals.eruption(ctx, point, radius);
                else if (set.look().equals("cataclysm")) Visuals.cue(ctx, com.jams.relicforge.core.visual.PowerCue.CATACLYSM, point, point, (float) radius, 0);
                else Visuals.ring(ctx, point, radius);
                yield new Hit(inArea(ctx, point, radius), point, 1.0, false);
            }
            case AROUND_SELF -> {
                double radius = ctx.profile().radius();
                if (delivery.equals("orbiting_constructs")) {
                    // rf89: the constructs hit what they pass through themselves, tick by tick (Orbits).
                    Orbits.pulse(ctx);
                    yield new Hit(List.of(), feet, 1.0, true);
                }
                if (set.look().equals("rain")) Visuals.rain(ctx, feet, radius);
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
                double arcCos = set.has("angle") ? Math.cos(Math.toRadians(set.num("angle", tier, 140) / 2)) : ARC_COS;
                List<LivingEntity> hits = inArea(ctx, feet, radius).stream().filter(e -> {
                    Vec3 to = new Vec3(e.getX() - feet.x, 0, e.getZ() - feet.z);
                    return to.lengthSqr() < 1.0 || to.normalize().dot(dir) > arcCos;
                }).toList();
                if (set.look().equals("swing")) {
                    // rf252: a heavy weapon's swing (cleave), not the element's sweep.
                    Visuals.cue(ctx, com.jams.relicforge.core.visual.PowerCue.SWING, feet.add(0, caster.getBbHeight() * 0.55, 0), dir, (float) radius,
                            (int) Math.round(set.num("angle", tier, 140)));
                } else if (set.has("angle")) Visuals.sweep(ctx, feet.add(0, caster.getBbHeight() * 0.55, 0), dir, radius, set.num("angle", tier, 140));
                else Visuals.sweep(ctx, feet.add(0, caster.getBbHeight() * 0.55, 0), dir, radius);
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

    public static Vec3 handPos(LivingEntity caster) {
        return Casters.hand(caster);
    }

    /** Where the aim ray stops: the first solid block, or full range. */
    public static Vec3 blockEnd(CastContext ctx, Vec3 eye, Vec3 look, double range) {
        Vec3 end = eye.add(look.scale(range));
        BlockHitResult hit = ctx.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, ctx.caster()));
        return hit.getLocation();
    }

    /** Valid targets whose hitbox the segment passes through, nearest first. */
    public static List<LivingEntity> alongRay(CastContext ctx, Vec3 from, Vec3 to) {
        AABB box = new AABB(from, to).inflate(1.0);
        List<LivingEntity> hits = new ArrayList<>();
        for (LivingEntity e : ctx.level().getEntitiesOfClass(LivingEntity.class, box, e -> isValidTarget(ctx, e))) {
            if (e.getBoundingBox().inflate(0.3).clip(from, to).isPresent()) hits.add(e);
        }
        hits.sort(Comparator.comparingDouble(e -> e.distanceToSqr(from)));
        return hits;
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
            Visuals.line(ctx, from.getBoundingBox().getCenter(), next.getBoundingBox().getCenter(), 2);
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
     * Never the caster or its thralls, nor anyone a mob caster spares (see {@link Casters#spares}). With the enemies_only modifier, also never allies or the caster's pets;
     * without it, area effects are indiscriminate, as the book's are.
     */
    public static boolean isValidTarget(CastContext ctx, LivingEntity e) {
        LivingEntity caster = ctx.caster();
        if (e == caster || !e.isAlive() || e.isSpectator()) return false;
        if (Casters.spares(caster, e)) return false;
        // Your own thralls (rf58) are never in the way of your own powers.
        if (e instanceof com.jams.relicforge.entity.Facsimile f && caster.getUUID().equals(f.thrallOwner())) return false;
        // Nor are creatures whose will it has taken (rf63).
        if (com.jams.relicforge.rite.DominionService.serves(e, caster)) return false;
        // Nor are the creatures it summoned (rf204).
        if (com.jams.relicforge.effect.Summons.serves(e, caster)) return false;
        // Nor its own doubles and decoys (rf249): they stand in for it, not against it.
        if (e instanceof com.jams.relicforge.entity.Doppelganger d && d.ownerId().map(caster.getUUID()::equals).orElse(false)) return false;
        if (ctx.profile().enemiesOnly()) {
            if (caster.isAlliedTo(e)) return false;
            if (e instanceof TamableAnimal pet && pet.isOwnedBy(caster)) return false;
        }
        return true;
    }
}
