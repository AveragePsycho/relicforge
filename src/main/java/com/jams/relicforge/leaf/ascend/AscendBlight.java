package com.jams.relicforge.leaf.ascend;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.blight.Blight;
import com.jams.relicforge.blight.Holds;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.core.cast.ResourceKind;
import com.jams.relicforge.core.leaf.Path;
import com.jams.relicforge.registry.ModItems;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.support.Allies;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.living.LivingExperienceDropEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The Blightborn Ascendancy (New Leaf depth pass, step 5d). Roots: Chitin Skin, Hive Sense, Strain Blood. Hivekin turns
 * the Blight's creatures (Kin Scent: its grudge passes quicker; Swarm Tongue: Blight near you goes for what you strike;
 * Crowned: one blighted creature follows you and fights for you), Spore spreads it (Spore Touch, Mycelial; Bloom: what
 * you kill gets up blighted and fights for you half a minute), Siphon feeds on it (Ichor Tap, Drain Strain; Ichor Heart:
 * Blight Ichor heals you as you gather it). Trials: two minutes on a Hold's floors untouched, a hundred blighted
 * creatures killed, a blighted boss brought down, sixty-four Blight Ichor gathered. Tells: violet motes, a chitin click.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class AscendBlight {
    private AscendBlight() {}

    static final int VIOLET = 0x7A3A8A;
    /** Kin Scent: how long the Blight's grudge lasts, multiplied. */
    public static final double KIN_SCENT = 0.5;
    /** Swarm Tongue: how far, and how many, blighted creatures go for what the walker strikes. */
    static final double SWARM_RANGE = 12;
    static final int SWARM_MAX = 3;
    /** Crowned: how far a creature is looked for, how often; and how far a follower strays before it is brought back. */
    static final double CROWN_RANGE = 12;
    static final int CROWN_EVERY = 200;
    /** Bloom: how long a bloom fights, and how many at once. */
    static final int BLOOM_TICKS = 600, BLOOM_MAX = 3;
    /** Spore Touch: poison on a relic hit (ticks). Mycelial: slowness round a kill (ticks, blocks). */
    static final int SPORE_TICKS = 60, MYCELIAL_TICKS = 80;
    static final double MYCELIAL_RANGE = 4;
    /** Ichor Tap: a share of what is dealt to blighted creatures, healed. Drain Strain: a share of Mana and Stamina back. */
    static final double ICHOR_TAP = 0.03, DRAIN = 0.10;
    /** Ichor Heart: health per Blight Ichor gathered, and a blighted kill's share. */
    static final float ICHOR_HEAL = 2;
    static final double HEART_KILL = 0.05;
    /** How long after a relic hit a kill is still the walker's (ticks). */
    static final int CREDIT = 10;

    private static final class Live {
        long lastCrown;
    }

    private static final AscendKit.States<Live> LIVE = new AscendKit.States<>(Live::new);

    private static boolean has(ServerPlayer p, String id) {
        return AscendKit.has(p, Path.BLIGHTBORN, id);
    }

    private static boolean blighted(LivingEntity e) {
        return Blight.get(e) != null;
    }

    /** Kin Scent: the grudge's length, multiplied. */
    public static double grudge(ServerPlayer p) {
        return has(p, "kin_scent") ? KIN_SCENT : 1;
    }

    static double relicHit(ServerPlayer p, CastContext ctx, LivingEntity target) {
        if (target != p && has(p, "spore_touch") && !AscendKit.boss(target) && Allies.foe(p, target))
            target.addEffect(new MobEffectInstance(MobEffects.POISON, SPORE_TICKS, 0));
        return 1;
    }

    // ---- fighting ------------------------------------------------------------------------------------------------------

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void hurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) return;
        if (victim instanceof ServerPlayer p && AscendKit.walks(p, Path.BLIGHTBORN)) AscendService.reset(p, "blightborn_hold");
        if (!(event.getSource().getEntity() instanceof ServerPlayer p) || p == victim || !AscendKit.walks(p, Path.BLIGHTBORN)) return;
        if (blighted(victim) && has(p, "ichor_tap")) p.heal((float) (event.getAmount() * ICHOR_TAP));
        // Swarm Tongue: the Blight round you goes for it too.
        if (!blighted(victim) && has(p, "swarm_tongue")) {
            int n = 0;
            for (Mob m : p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(SWARM_RANGE))) {
                if (n >= SWARM_MAX) break;
                if (m == victim || !blighted(m) || AscendFollow.following(m) || m.getTarget() instanceof Player || AscendKit.boss(m)) continue;
                m.setTarget(victim);
                n++;
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void died(LivingDeathEvent event) {
        if (event.isCanceled() || event.getEntity() instanceof Player) return;
        LivingEntity dead = event.getEntity();
        boolean was = AscendFollow.following(dead);
        boolean blight = blighted(dead);
        if (blight && AscendKit.boss(dead))
            for (ServerPlayer p : AscendKit.walkersNear(dead, Path.BLIGHTBORN)) AscendService.advance(p, "blightborn_boss", 1);
        if (was) return;
        ServerPlayer k = event.getSource().getEntity() instanceof ServerPlayer sp ? sp : AscendKit.who(dead, AscendKit.credit(dead, CREDIT));
        if (k == null || !AscendKit.walks(k, Path.BLIGHTBORN)) return;
        if (blight) {
            AscendService.advance(k, "blightborn_kills", 1);
            if (has(k, "drain_strain")) {
                EffectPrimitives.restore(k, ResourceKind.MANA, SpatialCore.max(k, ResourceKind.MANA) * DRAIN);
                EffectPrimitives.restore(k, ResourceKind.STAMINA, SpatialCore.max(k, ResourceKind.STAMINA) * DRAIN);
            }
            if (has(k, "ichor_heart")) k.heal((float) (k.getMaxHealth() * HEART_KILL));
        }
        if (has(k, "mycelial")) {
            for (Mob m : dead.level().getEntitiesOfClass(Mob.class, dead.getBoundingBox().inflate(MYCELIAL_RANGE)))
                if (m != dead && !AscendFollow.following(m) && Allies.foe(k, m)) m.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, MYCELIAL_TICKS, 1));
            AscendKit.motes(dead, VIOLET, 10, 1f);
        }
        // Bloom: it gets up again, blighted, on your side.
        if (has(k, "bloom") && dead instanceof Mob m && !AscendKit.boss(dead) && Blight.canTake(dead) && AscendFollow.count(k, "bloom") < BLOOM_MAX
                && dead.level() instanceof ServerLevel level) {
            Entity made = m.getType().create(level);
            if (made instanceof Mob bloom) {
                Vec3 at = dead.position();
                bloom.moveTo(at.x, at.y, at.z, dead.getYRot(), 0);
                level.addFreshEntity(bloom);
                Blight.blight(bloom, 1, Blight.aspectAt(bloom));
                AscendFollow.follow(k, bloom, Path.BLIGHTBORN, "bloom", level.getGameTime() + BLOOM_TICKS, true, VIOLET, SoundEvents.SCULK_CLICKING);
            }
        }
    }

    /** Ichor Heart: gathered Blight Ichor heals. Gathering it counts for the trial. */
    @SubscribeEvent
    public static void picked(PlayerEvent.ItemPickupEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !AscendKit.walks(p, Path.BLIGHTBORN)) return;
        var stack = event.getStack();
        if (!stack.is(ModItems.BLIGHT_ICHOR.get())) return;
        AscendService.advance(p, "blightborn_ichor", stack.getCount());
        if (has(p, "ichor_heart")) {
            p.heal(ICHOR_HEAL * stack.getCount());
            AscendKit.motes(p, VIOLET, 6, 0.8f);
        }
    }

    // ---- every so often ---------------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % 20 != 9) return;
        if (!AscendKit.walks(p, Path.BLIGHTBORN) || !p.isAlive() || !(p.level() instanceof ServerLevel level)) return;
        if (Holds.within(level, p.blockPosition())) AscendService.advance(p, "blightborn_hold", 1);
        // Crowned: one of the Blight's takes to following you.
        Live l = LIVE.of(p);
        long now = level.getGameTime();
        if (!has(p, "crowned") || AscendFollow.count(p, "crowned") > 0 || now - l.lastCrown < CROWN_EVERY) return;
        l.lastCrown = now;
        Mob best = null;
        double bestD = Double.MAX_VALUE;
        for (Mob m : level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(CROWN_RANGE))) {
            if (!m.isAlive() || !blighted(m) || AscendFollow.following(m) || AscendKit.boss(m) || m.getTarget() == p) continue;
            double d = m.distanceToSqr(p) - (AscendKit.elite(m) ? 1000 : 0);
            if (d < bestD) {
                bestD = d;
                best = m;
            }
        }
        if (best != null) AscendFollow.follow(p, best, Path.BLIGHTBORN, "crowned", Long.MAX_VALUE, false, VIOLET, SoundEvents.SCULK_CLICKING);
    }
}
