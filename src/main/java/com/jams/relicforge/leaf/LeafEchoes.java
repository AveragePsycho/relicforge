package com.jams.relicforge.leaf;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.leaf.Echo;
import com.jams.relicforge.core.leaf.EchoRules;
import com.jams.relicforge.core.leaf.Path;
import com.jams.relicforge.core.leaf.PathRules;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * New Leaf: what each Echo does, game side (numbers in {@link EchoRules}). Echoes are small and sideways: none adds a
 * combat number for its holder; the Kin Echoes help the players beside them.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class LeafEchoes {
    private LeafEchoes() {}

    /** Whether {@code e} is a player carrying {@code echo}. */
    public static boolean has(net.minecraft.world.entity.Entity e, Echo echo) {
        return e instanceof ServerPlayer p && NewLeaf.has(p, echo);
    }

    /** A played forging stage's score: Smith-Born lifts it a quarter of the way to perfect, Steady Hand a tenth. */
    public static double forging(ServerPlayer p, double score) {
        double lift = (NewLeaf.walks(p, Path.SMITH_BORN) ? PathRules.SMITH_LIFT + com.jams.relicforge.leaf.ascend.AscendSmith.lift(p) : 0)
                + (NewLeaf.has(p, Echo.STEADY_HAND) ? EchoRules.STEADY_LIFT : 0);
        return lift <= 0 ? score : PathRules.lift(score, lift);
    }

    /** Alembic Blood: what a dose's toxicity is multiplied by. */
    public static double toxicity(LivingEntity drinker) {
        return has(drinker, Echo.ALEMBIC_BLOOD) ? EchoRules.ALEMBIC_TOXICITY : 1;
    }

    /** Hungry Core: what a sacrifice at the altar is worth, multiplied. */
    public static double sacrifice(ServerPlayer p) {
        return NewLeaf.has(p, Echo.HUNGRY_CORE) ? EchoRules.HUNGRY_SACRIFICE : 1;
    }

    /** Deep Inkwell: what the research fund's capacity and refill are multiplied by. */
    public static double inkwell(ServerPlayer p) {
        return NewLeaf.has(p, Echo.DEEP_INKWELL) ? EchoRules.INKWELL : 1;
    }

    /** Second Sight: what a first find's XP and Renown are multiplied by. */
    public static double firstFind(ServerPlayer p) {
        return NewLeaf.has(p, Echo.SECOND_SIGHT) ? EchoRules.SECOND_SIGHT : 1;
    }

    /** Wayworn: what a Backrooms exit's or slipstream's open time is multiplied by. */
    public static double wayworn(ServerPlayer p) {
        return NewLeaf.has(p, Echo.WAYWORN) ? EchoRules.WAYWORN : 1;
    }

    // --- what the run leans on (weights the next page's Echoes) ------------------------------------------------------

    /** A kill with your own hands leans Body; one with a Crew-mate close by leans Kin. */
    @SubscribeEvent
    public static void onKill(net.minecraftforge.event.entity.living.LivingDeathEvent event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer p) || event.getEntity() == p || !(event.getEntity() instanceof Mob)) return;
        if (event.getSource().getDirectEntity() == p) NewLeaf.lean(p, Echo.Family.BODY, com.jams.relicforge.core.leaf.Leaves.LEAN_KILL);
        for (ServerPlayer o : p.serverLevel().getPlayers(o -> o != p && o.distanceToSqr(p) <= 16 * 16)) {
            if (com.jams.relicforge.party.Crews.same(p, o)) {
                NewLeaf.lean(p, Echo.Family.KIN, com.jams.relicforge.core.leaf.Leaves.LEAN_CREW_KILL);
                break;
            }
        }
    }

    /** Going somewhere else leans World. */
    @SubscribeEvent
    public static void onTravel(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) NewLeaf.lean(p, Echo.Family.WORLD, com.jams.relicforge.core.leaf.Leaves.LEAN_TRAVEL);
    }

    /** Pressure-Born: what the Abyss's breath and pressure allowances are multiplied by. */
    public static double pressure(ServerPlayer p) {
        return NewLeaf.has(p, Echo.PRESSURE_BORN) ? EchoRules.PRESSURE : 1;
    }

    /**
     * Mentor: Assimilation XP {@code p} earns, multiplied, when an ally carrying it stands within range and {@code p}'s
     * level is below that ally's peak (one Mentor's worth, however many stand there).
     */
    public static double mentored(ServerPlayer p, int level) {
        for (ServerPlayer m : p.serverLevel().getPlayers(o -> o != p && o.distanceToSqr(p) <= EchoRules.MENTOR_RANGE * EchoRules.MENTOR_RANGE)) {
            if (!NewLeaf.has(m, Echo.MENTOR) || !com.jams.relicforge.support.Allies.of(m, p)) continue;
            int peak = SpatialCore.get(m).map(c -> c.stats().peak()).orElse(1);
            if (level < peak) return EchoRules.MENTOR_XP;
        }
        return 1;
    }

    /**
     * Smith's Eye: an alloy made writes one more named alloy into the Smith's Guide, one not yet found that calls for a
     * metal of this clutch (picked by the work's seed).
     */
    public static void glimpse(ServerPlayer p, java.util.Collection<String> clutch, long seed) {
        if (!NewLeaf.has(p, Echo.SMITHS_EYE)) return;
        var pool = com.jams.relicforge.RelicContent.artifacts();
        java.util.List<String> found = com.jams.relicforge.artifact.AlloyBook.found(p);
        java.util.List<com.jams.relicforge.core.artifact.ArtifactAlloy> near = new java.util.ArrayList<>();
        for (com.jams.relicforge.core.artifact.ArtifactAlloy a : pool.alloys()) {
            if (found.contains(a.id())) continue;
            boolean shares = false;
            for (var part : a.parts()) for (String m : part.materials()) for (String id : clutch) {
                var mat = pool.material(id).orElse(null);
                if (mat != null && (m.startsWith("#") ? m.substring(1).equals(mat.set()) : m.equals(id))) shares = true;
            }
            if (shares) near.add(a);
        }
        if (near.isEmpty()) return;
        com.jams.relicforge.artifact.AlloyBook.made(p, near.get((int) Math.floorMod(seed, (long) near.size())).id());
    }

    // --- events ----------------------------------------------------------------------------------------------------

    /** Light Step: falls hurt less. */
    @SubscribeEvent
    public static void onFall(LivingFallEvent event) {
        if (has(event.getEntity(), Echo.LIGHT_STEP)) event.setDamageMultiplier(event.getDamageMultiplier() * (float) EchoRules.LIGHT_FALL);
    }

    /** Light Step: footsteps quieter. */
    @SubscribeEvent
    public static void onSound(net.minecraftforge.event.PlayLevelSoundEvent.AtEntity event) {
        if (event.getSound() == null || !has(event.getEntity(), Echo.LIGHT_STEP)) return;
        if (event.getSound().get().getLocation().getPath().endsWith(".step")) event.setNewVolume(event.getNewVolume() * (float) EchoRules.LIGHT_STEP_VOLUME);
    }

    /** Warden's Oath: allies near a holder take less from creatures scaled above their own level. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onHurt(LivingHurtEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer victim) || !(event.getSource().getEntity() instanceof Mob mob)) return;
        int theirs = SpatialCore.get(victim).map(c -> c.stats().level()).orElse(1);
        if (com.jams.relicforge.bearer.MobLevels.level(mob) <= com.jams.relicforge.core.bearer.MobScaling.level(theirs)) return;
        for (ServerPlayer w : victim.serverLevel().getPlayers(o -> o != victim && o.distanceToSqr(victim) <= EchoRules.OATH_RANGE * EchoRules.OATH_RANGE)) {
            if (NewLeaf.has(w, Echo.WARDENS_OATH) && com.jams.relicforge.support.Allies.of(w, victim)) {
                event.setAmount(event.getAmount() * (float) EchoRules.OATH_TAKEN);
                return;
            }
        }
    }

    /** Hearthkeeper: players who respawn near a holder (their ally) regenerate a while. */
    private static final Set<UUID> RESPAWNED = new HashSet<>();

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (!event.isEndConquered() && event.getEntity() instanceof ServerPlayer p) RESPAWNED.add(p.getUUID());
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || RESPAWNED.isEmpty() || !RESPAWNED.remove(p.getUUID())) return;
        for (ServerPlayer h : p.serverLevel().getPlayers(o -> o != p && o.distanceToSqr(p) <= EchoRules.HEARTH_RANGE * EchoRules.HEARTH_RANGE)) {
            if (NewLeaf.has(h, Echo.HEARTHKEEPER) && com.jams.relicforge.support.Allies.of(h, p)) {
                p.addEffect(new MobEffectInstance(MobEffects.REGENERATION, EchoRules.HEARTH_TICKS, 0));
                return;
            }
        }
    }

    /** Pressure-Born: under the Abyss's water, breath runs out a third slower (half again as long). */
    @SubscribeEvent
    public static void onBreath(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % 3 != 0) return;
        if (p.getAirSupply() >= p.getMaxAirSupply() || !p.isEyeInFluid(net.minecraft.tags.FluidTags.WATER)) return;
        if (!NewLeaf.has(p, Echo.PRESSURE_BORN) || !com.jams.relicforge.backrooms.AbyssEvents.abyss(p.level())) return;
        p.setAirSupply(Math.min(p.getMaxAirSupply(), p.getAirSupply() + (int) Math.round(EchoRules.PRESSURE - 0.5)));
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        RESPAWNED.remove(event.getEntity().getUUID());
    }
}
