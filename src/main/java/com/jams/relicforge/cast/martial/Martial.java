package com.jams.relicforge.cast.martial;

import com.jams.relicforge.artifact.ArtifactItem;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectRunner;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.core.martial.ArtMotion;
import com.jams.relicforge.core.martial.MartialArt;
import com.jams.relicforge.core.martial.MartialRules;
import com.jams.relicforge.core.martial.WeaponClass;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.item.ConjuredWeaponItem;
import com.jams.relicforge.network.ArtPacket;
import com.jams.relicforge.network.ModNetwork;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The martial arts (core.martial.MartialArt): special attacks that swing what the caster holds. Every strike deals the
 * held weapon's own damage times the art's multiplier (a real melee hit: enchantments count, the weapon wears, a
 * conjured weapon delivers its own relic too) and the relic's payloads at a share of a full hit. A favoured weapon
 * adds {@link MartialRules#AFFINITY_BONUS}; a creature in the air takes {@link MartialRules#AIRBORNE_BONUS} more.
 * The arts themselves live in {@link Strikes}, {@link Reach} and {@link Footwork}; things that fly or follow up over
 * several ticks in {@link ArtTicker}.
 */
public final class Martial {
    private Martial() {}

    @Nullable
    public static MartialArt art(RelicGenome g) {
        return MartialArt.byId(g.delivery());
    }

    public static boolean is(RelicGenome g) {
        return art(g) != null;
    }

    /** Fires the art for this firing (a cast, a channel pulse, a charged release). Hits resolve themselves. */
    public static Targeting.Hit fire(CastContext ctx) {
        return fire(ctx, art(ctx.genome()));
    }

    /**
     * Fires {@code art} for this firing whatever the relic's own delivery is: a Release blade's techniques (release.ReleaseService)
     * are arts its spirit taught, swung with the blade in hand and carrying the blade relic's payloads.
     */
    public static Targeting.Hit fire(CastContext ctx, @Nullable MartialArt art) {
        if (art == null) return Targeting.Hit.none();
        // Only the crescent wave leaves the blade: an afterimage can't swing your weapon for you.
        if (ctx.fromAfar() && art != MartialArt.CRESCENT_WAVE) return Targeting.Hit.none();
        Swing s = new Swing(ctx, art);
        if (ctx.caster() instanceof ServerPlayer sp) com.jams.relicforge.advancement.CodeAdvancements.award(sp, "relics/martial");
        switch (art) {
            case SWEEPING_ARC -> Strikes.sweep(s);
            case HEAVY_BLOW -> Strikes.heavyBlow(s);
            case FLURRY -> Strikes.flurry(s);
            case WHIRLWIND -> Strikes.whirlwind(s);
            case LAUNCHER -> Strikes.launcher(s);
            case REND -> Strikes.rend(s);
            case EXECUTE -> Strikes.execute(s);
            case RIPOSTE -> Strikes.riposte(s);
            case CRESCENT_WAVE -> Reach.wave(s);
            case WEAPON_THROW -> Reach.weaponThrow(s);
            case IMPALE -> Reach.impale(s);
            case SEVERANCE -> Reach.severance(s);
            case SHOVE -> Footwork.shove(s);
            case LEAP_SLAM -> Footwork.leap(s);
            case GRAB -> Footwork.grab(s);
            case WARCRY -> Footwork.warcry(s);
            case BLADE_DANCE -> Footwork.bladeDance(s);
            case THOUSAND_CUTS -> Footwork.thousandCuts(s);
            case LURCH -> BloomArts.lurch(s);
            case SHOULDER_SHOVE -> BloomArts.shoulderShove(s);
        }
        return Targeting.Hit.none();
    }

    /**
     * One cast of an art: who swings what, and which creatures have already felt the weapon this cast (it wears and a
     * conjured weapon delivers its own relic once per creature, not once per blow of a flurry).
     */
    static final class Swing {
        final CastContext ctx;
        final MartialArt art;
        final LivingEntity caster;
        final ItemStack stack;
        final WeaponClass weapon;
        final double affinity;
        private final Set<UUID> felt = new HashSet<>();

        Swing(CastContext ctx, MartialArt art) {
            this.ctx = ctx;
            this.art = art;
            this.caster = ctx.caster();
            this.stack = caster.getMainHandItem().copy();
            this.weapon = weaponClass(caster.getMainHandItem());
            this.affinity = MartialRules.affinity(art, weapon);
        }

        boolean favoured() {
            return art.favours(weapon);
        }

        /** How far this swing reaches. */
        double reach() {
            return Martial.reach(caster, weapon);
        }

        /**
         * One blow on one creature: {@code weapon} times the held weapon's damage and {@code relic} of a full relic
         * hit (scaled by the firing's intensity). {@code point}, when given, is where ground effects (spikes, residue)
         * belong; pass it on one blow of a cast, not every one.
         */
        void hit(LivingEntity target, double weapon, double relic, @Nullable Vec3 point) {
            if (!target.isAlive() || !Targeting.isValidTarget(ctx, target)) return;
            double k = affinity * (airborne(target) ? 1 + MartialRules.AIRBORNE_BONUS : 1);
            // Instant casts scale with their intensity (overcharge, motifs); a channel pulse's weapon share is its own.
            double w = weapon * (ctx.sustained() ? 1 : ctx.intensity()) * k;
            if (w > 0) {
                float amount = (float) (Martial.weaponDamage(caster, target) * w);
                target.invulnerableTime = 0;
                com.jams.relicforge.role.ReactiveService.relicBlow(() -> target.hurt(source(caster), amount));
                if (felt.add(target.getUUID()) && caster instanceof Player p && !stack.isEmpty()) {
                    // A real hit with the weapon: it wears, and a conjured weapon delivers its own relic.
                    ItemStack held = p.getMainHandItem();
                    if (!held.isEmpty()) held.hurtEnemy(target, p);
                }
            }
            // New Leaf, Iron Hands: arts carry more of their relic.
            if (relic > 0 && com.jams.relicforge.leaf.LeafPaths.walks(caster, com.jams.relicforge.core.leaf.Path.IRON_HANDS))
                relic = com.jams.relicforge.core.leaf.PathRules.ironArt(relic);
            if (relic > 0 && target.isAlive()) {
                EffectRunner.resolve(ctx.withIntensity(ctx.intensity() * relic * k), List.of(target), point);
            }
        }

        /** Tells watchers to play this art's motion. */
        void pose(ArtMotion.Phase phase, int hits) {
            Martial.pose(caster, ctx.genome(), art, phase, hits, weapon);
        }

        void pose(ArtMotion.Phase phase) {
            pose(phase, 0);
        }
    }

    // --- the weapon ---------------------------------------------------------------------------------

    /** What the item in hand swings as. */
    public static WeaponClass weaponClass(ItemStack stack) {
        if (stack.isEmpty()) return WeaponClass.FISTS;
        if (stack.getItem() instanceof ArtifactItem a) return WeaponClass.of(a.kind());
        if (stack.getItem() instanceof ConjuredWeaponItem c) {
            WeaponClass w = WeaponClass.ofForm(c.form());
            return w != null ? w : WeaponClass.OTHER;
        }
        if (stack.getItem() instanceof SwordItem) return WeaponClass.BLADE;
        if (stack.getItem() instanceof AxeItem) return WeaponClass.BATTLEAXE;
        if (stack.getItem() instanceof TridentItem) return WeaponClass.SPEAR;
        return WeaponClass.OTHER;
    }

    /** A melee hit's damage with what's in hand, in vanilla health: attack damage plus enchantments against the target. */
    static double weaponDamage(LivingEntity caster, LivingEntity target) {
        AttributeInstance attack = caster.getAttribute(Attributes.ATTACK_DAMAGE);
        double base = attack != null ? attack.getValue() : MartialRules.FIST_DAMAGE;
        return Math.max(1, base) + EnchantmentHelper.getDamageBonus(caster.getMainHandItem(), target.getMobType());
    }

    static DamageSource source(LivingEntity caster) {
        return caster instanceof Player p ? caster.damageSources().playerAttack(p) : caster.damageSources().mobAttack(caster);
    }

    /** How far a strike reaches: the caster's own reach (a player's entity reach), the weapon's length, a little more. */
    static double reach(LivingEntity caster, WeaponClass weapon) {
        double own = caster instanceof Player p ? p.getEntityReach() : MartialRules.MOB_REACH;
        // Long weapons that don't already lengthen your reach (vanilla ones, conjured with Better Combat) reach further.
        double extra = caster.getMainHandItem().getItem() instanceof ArtifactItem ? 0 : weapon.reachBonus();
        return own + extra + MartialRules.REACH_PAD;
    }

    static boolean airborne(LivingEntity e) {
        return !e.onGround() && !e.isInWater() && !e.onClimbable() && e.fallDistance > 0.2f
                || e.getDeltaMovement().y > 0.25 && !e.onGround();
    }

    // --- finding what a swing meets ------------------------------------------------------------------

    /** Valid creatures within {@code reach} whose middle is in front of the aim by more than {@code dot}, nearest first. */
    static List<LivingEntity> inFront(CastContext ctx, double reach, double dot) {
        Vec3 eye = ctx.eye();
        Vec3 look = ctx.look();
        List<LivingEntity> out = new ArrayList<>();
        for (LivingEntity e : Targeting.around(ctx, eye, reach + 1.5)) {
            Vec3 c = closestPoint(e, eye);
            Vec3 to = c.subtract(eye);
            double d = to.length();
            if (d > reach) continue;
            if (d < 0.8 || to.normalize().dot(look) > dot) out.add(e);
        }
        out.sort(Comparator.comparingDouble(e -> e.distanceToSqr(eye)));
        return out;
    }

    /** The creature the caster is aiming at within reach, else the nearest one in a narrow cone, else null. */
    @Nullable
    static LivingEntity aimed(CastContext ctx, double reach) {
        Vec3 eye = ctx.eye();
        List<LivingEntity> ray = Targeting.alongRay(ctx, eye, eye.add(ctx.look().scale(reach)));
        if (!ray.isEmpty()) return ray.get(0);
        List<LivingEntity> front = inFront(ctx, reach, MartialRules.NARROW_DOT);
        return front.isEmpty() ? null : front.get(0);
    }

    /** The point of a creature's hitbox nearest {@code from}: what a swing measures its reach to. */
    static Vec3 closestPoint(LivingEntity e, Vec3 from) {
        var b = e.getBoundingBox();
        return new Vec3(Math.max(b.minX, Math.min(from.x, b.maxX)), Math.max(b.minY, Math.min(from.y, b.maxY)),
                Math.max(b.minZ, Math.min(from.z, b.maxZ)));
    }

    /** The aim flattened onto the ground (falls back to the body's facing when looking straight up or down). */
    static Vec3 flatLook(CastContext ctx) {
        Vec3 l = ctx.look();
        Vec3 flat = new Vec3(l.x, 0, l.z);
        if (flat.lengthSqr() < 1e-4) {
            float yaw = ctx.caster().getYRot();
            return new Vec3(-Math.sin(Math.toRadians(yaw)), 0, Math.cos(Math.toRadians(yaw)));
        }
        return flat.normalize();
    }

    // --- poses ------------------------------------------------------------------------------------------

    /** Tells everyone watching (and the caster) to play an art's motion. */
    static void pose(LivingEntity caster, RelicGenome g, MartialArt art, ArtMotion.Phase phase, int hits, WeaponClass weapon) {
        boolean two = switch (weapon) {
            case GREATSWORD, BATTLEAXE, HAMMER, POLEARM, SCYTHE, STAFF -> true;
            default -> false;
        };
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> caster),
                new ArtPacket(caster.getId(), art.ordinal(), phase.ordinal(), hits, two, weapon.ordinal(),
                        g.seed(), g.rarity().ordinal(), g.elements()));
    }

    /** A charged art started drawing back (CastingService). */
    public static void draw(ServerPlayer player, RelicGenome g) {
        MartialArt art = art(g);
        if (art != null) pose(player, g, art, ArtMotion.Phase.DRAW, 0, weaponClass(player.getMainHandItem()));
    }

    /** True for arts whose cast key is pressed to draw and released to strike. */
    public static boolean charged(RelicGenome g) {
        MartialArt art = art(g);
        return art != null && art.mode == MartialArt.Mode.CHARGED;
    }

    /** A held art's key came up, or it ran dry (CastingService.endSustained): a grab throws, a spin stops. */
    public static void endChannel(LivingEntity caster, RelicGenome g) {
        MartialArt art = art(g);
        if (art == MartialArt.GRAB) Footwork.release(caster, g);
        else if (art == MartialArt.WHIRLWIND) Strikes.stopSpin(caster, g);
    }

    /** An execute that killed: its Stamina comes back and its cooldown is spent (CastingService, after the cast). */
    public static boolean consumeRefund(LivingEntity caster) {
        return Strikes.REFUNDS.remove(caster.getUUID());
    }

    /** Everything an art left running for this caster (logout, death, unload). */
    public static void forget(LivingEntity caster) {
        Strikes.forget(caster);
        Reach.forget(caster);
        Footwork.forget(caster);
    }

    public static void clear() {
        Strikes.clear();
        Reach.clear();
        Footwork.clear();
        ArtTicker.clear();
    }
}
