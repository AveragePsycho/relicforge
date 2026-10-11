package com.jams.relicforge.role;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.role.BoonCue;
import com.jams.relicforge.core.role.RoleLoadout;
import com.jams.relicforge.registry.ModDamageTypes;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.variant.VariantHealth;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The always-on boons and riders that hook into vanilla events: slow fall, quarry, thorns,
 * bloodthirst, evasion, water walking, and the corrosive, force, blood and void riders.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class BoonEvents {
    private BoonEvents() {}

    /** Moved within this many ticks counts as moving, for evasion. */
    private static final int MOVING_TICKS = 6;
    /** Corrosive rider: acid splashed on whatever strikes you (book-scale damage). */
    private static final double ACID_DAMAGE = 20;
    /** Blood rider: health back for each kill (vanilla points: one heart). */
    private static final float BLOOD_HEAL = 2;
    /** Void rider: creatures notice you from this share of the usual distance. */
    private static final double VOID_VISIBILITY = 0.7;
    /** Force rider: falls hurt this much. */
    private static final float FORCE_FALL = 2f / 3f;

    @SubscribeEvent
    public static void fall(LivingFallEvent event) {
        LivingEntity who = event.getEntity();
        if (who.level().isClientSide()) return;
        RoleLoadout l = Loadouts.of(who);
        float m = event.getDamageMultiplier();
        if (l.has("slow_fall")) m *= (float) (1 - l.magnitude("slow_fall"));
        if (l.rider("force")) m *= FORCE_FALL;
        event.setDamageMultiplier(m);
    }

    /** Runs on both sides: the client predicts how fast a block breaks. */
    @SubscribeEvent
    public static void breakSpeed(PlayerEvent.BreakSpeed event) {
        RoleLoadout l = Loadouts.of(event.getEntity());
        if (l.has("quarry")) event.setNewSpeed((float) (event.getNewSpeed() * (1 + l.magnitude("quarry"))));
    }

    /** Evasion: sometimes a hit simply misses while you're on the move. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void attacked(LivingAttackEvent event) {
        LivingEntity who = event.getEntity();
        if (who.level().isClientSide()) return;
        DamageSource source = event.getSource();
        if (source.getEntity() == null || source.getEntity() == who || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        RoleLoadout l = Loadouts.of(who);
        if (!l.has("evasion")) return;
        // Players: moved lately (their motion isn't known on the server); mobs: their own motion.
        boolean moving = who instanceof ServerPlayer player
                ? SpatialCore.get(player).map(c -> player.tickCount - c.lastMovedTick() <= MOVING_TICKS).orElse(false)
                : who.getDeltaMovement().horizontalDistanceSqr() > 0.0004;
        if (moving && who.getRandom().nextDouble() < l.magnitude("evasion")) {
            event.setCanceled(true);
            cue(who, l, "evasion", BoonCue.EVADE, who.position().add(0, 1, 0), Vec3.ZERO); // carries its own sound
            if (who instanceof ServerPlayer p) {
                com.jams.relicforge.artifact.ArtifactRules.fire(p, "dodge",
                        source.getEntity() instanceof LivingEntity a ? a : null, null);
                ReactiveService.dodged(p, source.getEntity() instanceof LivingEntity a ? a : null);
                com.jams.relicforge.artifact.ArtifactRules.fire(p, "boon_used", null, null);
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void hurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide()) return;
        DamageSource source = event.getSource();

        // Thorns (players and bearers) and the corrosive rider (players) answer whoever struck you.
        if (source.getEntity() instanceof LivingEntity attacker && attacker != victim && !source.is(DamageTypes.THORNS)) {
            RoleLoadout l = Loadouts.of(victim);
            if (l.has("thorns") && event.getAmount() > 0) {
                attacker.hurt(victim.damageSources().thorns(victim), (float) (event.getAmount() * l.magnitude("thorns")));
                cue(victim, l, "thorns", BoonCue.THORNS, victim.position().add(0, 1, 0), attacker.getBoundingBox().getCenter());
            }
        }
        if (victim instanceof ServerPlayer player && source.getEntity() instanceof LivingEntity attacker
                && attacker != player && !source.is(DamageTypes.THORNS)) {
            RoleLoadout l = Loadouts.of(player);
            // Only real blows: never relic damage, so two corrosive players can't splash each other forever.
            if (l.rider("corrosive") && attacker.isAlive() && source.getDirectEntity() == attacker
                    && !source.is(ModDamageTypes.VARIANT)) {
                VariantHealth.hurt(attacker, ModDamageTypes.source(player.level(), ModDamageTypes.CORROSIVE, player), ACID_DAMAGE);
            }
        }

        // Bloodthirst: your own melee blows heal you (not thorns, acid or relic damage). Bearers too.
        boolean melee = source.is(DamageTypes.PLAYER_ATTACK) || source.is(DamageTypes.MOB_ATTACK);
        if (melee && source.getEntity() instanceof LivingEntity striker && source.getDirectEntity() == striker && victim != striker) {
            RoleLoadout l = Loadouts.of(striker);
            if (l.has("bloodthirst") && event.getAmount() > 0) {
                striker.heal((float) (Math.min(event.getAmount(), victim.getHealth()) * l.magnitude("bloodthirst")));
                cue(striker, l, "bloodthirst", BoonCue.BLOODTHIRST, victim.getBoundingBox().getCenter(), striker.position().add(0, 1, 0));
            }
        }
    }

    private static void cue(LivingEntity who, RoleLoadout l, String boon, BoonCue cue, Vec3 a, Vec3 b) {
        Loadouts.show(who, l.boon(boon), cue, a, b, null);
    }

    /** Blood rider: kills heal you a little. */
    @SubscribeEvent
    public static void death(LivingDeathEvent event) {
        if (event.getEntity().level().isClientSide()) return;
        if (event.getSource().getEntity() instanceof ServerPlayer player && player != event.getEntity()
                && Loadouts.of(player).rider("blood")) {
            player.heal(BLOOD_HEAL);
        }
        if (event.getEntity() instanceof ServerPlayer player) BoonService.cleanUp(player);
    }

    /** Void rider: you're harder to notice. */
    @SubscribeEvent
    public static void visibility(LivingEvent.LivingVisibilityEvent event) {
        if (event.getEntity() instanceof Player player && !player.level().isClientSide() && Loadouts.of(player).rider("void")) {
            event.modifyVisibility(VOID_VISIBILITY);
        }
    }

    /**
     * Water walking, on both sides (the client moves the player; the server keeps the fall honest).
     * Standing on a water surface holds you up; sneak to sink in.
     */
    @SubscribeEvent
    public static void playerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Player player = event.player;
        if (player.isSpectator() || player.getAbilities().flying || player.isShiftKeyDown() || player.isPassenger()) return;
        if (player.level().isClientSide() && !player.isLocalPlayer()) return;
        if (!Loadouts.of(player).has("water_walk")) return;
        if (player.isInWater() || player.isUnderWater()) return;
        Vec3 v = player.getDeltaMovement();
        if (v.y > 0) return;
        BlockPos below = BlockPos.containing(player.getX(), player.getY() - 0.05, player.getZ());
        FluidState fluid = player.level().getFluidState(below);
        if (!fluid.is(FluidTags.WATER)) return;
        double surface = below.getY() + fluid.getHeight(player.level(), below);
        if (player.getY() - surface > 0.3 || surface - player.getY() > 0.2) return;
        if (player.level().isClientSide() && player.getY() < surface) player.setPos(player.getX(), surface, player.getZ());
        player.setDeltaMovement(v.x, 0, v.z);
        player.setOnGround(true);
        player.resetFallDistance();
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) BoonService.cleanUp(player);
    }

    /** A lantern left by a crash or a lost connection is taken away when the player is next seen. */
    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) Lantern.clear(player);
    }

    @SubscribeEvent
    public static void changeDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) BoonService.cleanUp(player);
    }
}
