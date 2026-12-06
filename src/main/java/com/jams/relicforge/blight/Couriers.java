package com.jams.relicforge.blight;

import net.minecraft.world.phys.Vec3;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.blight.spine.Spine;
import com.jams.relicforge.core.blight.Strain;
import com.jams.relicforge.core.blight.spine.SpineRules;
import com.jams.relicforge.core.blight.spine.Step;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.entity.AnnexConstruct;
import com.jams.relicforge.party.Crews;
import com.jams.relicforge.registry.ModEntities;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Couriers (mid-game spine C1', G5-G6): on a Convergence's day of arcs, Annex Constructs walk the ground under its
 * filaments carrying food to the Spire's site, the first Annex enemy most players meet, in their own world. A public
 * event: anyone may join, each player meets them at their own strain (blows scale both ways), and everyone who struck
 * one gets a Kernel shard of their own (five a Convergence at most; five make a Kernel, so a day of Couriers can open a
 * first Breach without the Hegemon). Food walked in strengthens the coming Hegemon; each Courier broken weakens it.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Couriers {
    private Couriers() {}

    /** Who struck each Courier (by entity), and the shards each player has taken from each Convergence. Not saved. */
    private static final Map<UUID, Set<UUID>> STRUCK = new HashMap<>();
    private static final Map<String, Integer> TAKEN = new HashMap<>();

    // --- setting out ----------------------------------------------------------------------------------------------

    /** A Convergence arcing: along each filament, now and then, a Courier sets out where a player is near its ground. */
    static void send(ServerLevel level, Convergences.Convergence c, long now) {
        int n = c.hearts.size();
        if (n == 0) return;
        AABB round = new AABB(c.x - 700, level.getMinBuildHeight(), c.z - 700, c.x + 700, level.getMaxBuildHeight(), c.z + 700);
        List<AnnexConstruct> out = level.getEntities(ModEntities.ANNEX_CONSTRUCT.get(), round, a -> a.errandOf() == c.id);
        List<ServerPlayer> near = new ArrayList<>();
        for (ServerPlayer p : level.players()) {
            if (!p.isSpectator() && Math.hypot(p.getX() - c.x, p.getZ() - c.z) <= 700) near.add(p);
        }
        if (near.isEmpty() || out.size() >= SpineRules.couriersOut(near.size())) return;
        for (int i = 0; i < n; i++) {
            // Each filament on its own beat, staggered round the ring.
            if ((now + (long) i * SpineRules.COURIER_EVERY / n) % SpineRules.COURIER_EVERY >= 20) continue;
            BlockPos h = c.hearts.get(i);
            BlockPos at = ground(level, h, c, near);
            if (at == null) continue;
            int strain = Math.min(c.strain, meets(level, at));
            AnnexConstruct a = AnnexConstruct.make(level, at, Seeds.combine(c.seed, now * 31 + i), strain);
            if (a == null) continue;
            a.courier(new BlockPos(c.x, at.getY(), c.z), c.id);
            level.playSound(null, at, SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 2f, 0.5f);
            if (out.size() + 1 >= SpineRules.couriersOut(near.size())) return;
        }
    }

    /** The ground under the filament from {@code heart} to the site nearest a player within reach, loaded; null if none. */
    private static BlockPos ground(ServerLevel level, BlockPos heart, Convergences.Convergence c, List<ServerPlayer> near) {
        BlockPos best = null;
        double bd = (double) SpineRules.COURIER_NEAR * SpineRules.COURIER_NEAR;
        for (int k = 1; k <= 9; k++) {
            double t = 0.1 + 0.8 * k / 10.0;
            double x = heart.getX() + (c.x - heart.getX()) * t, z = heart.getZ() + (c.z - heart.getZ()) * t;
            for (ServerPlayer p : near) {
                double d = (p.getX() - x) * (p.getX() - x) + (p.getZ() - z) * (p.getZ() - z);
                if (d > bd || d < 24 * 24) continue; // not on top of them: it comes walking
                BlockPos col = BlockPos.containing(x, 64, z);
                if (!level.isLoaded(col)) continue;
                bd = d;
                best = new BlockPos(col.getX(), level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, col.getX(), col.getZ()), col.getZ());
            }
        }
        return best;
    }

    /** The strain the players round {@code at} meet (a Courier sets out at theirs, never above its Convergence's). */
    private static int meets(ServerLevel level, BlockPos at) {
        List<Integer> levels = new ArrayList<>();
        for (ServerPlayer p : level.players()) if (p.blockPosition().closerThan(at, SpineRules.COURIER_NEAR)) levels.add(Spine.level(p));
        return SpineRules.crewStrain(levels.stream().mapToInt(Integer::intValue).toArray());
    }

    // --- on its way -----------------------------------------------------------------------------------------------

    /** Each tick of a Courier: its Convergence gone, it goes; at the site, its food goes in. */
    public static void tick(ServerLevel level, AnnexConstruct a, BlockPos to, int of) {
        if (a.tickCount % 20 != 0) return;
        Convergences.Convergence c = Convergences.byId(level.getServer(), of);
        if (c == null || c.stage != Convergences.ARCING) {
            fade(level, a);
            return;
        }
        if (Math.hypot(a.getX() - to.getX() - 0.5, a.getZ() - to.getZ() - 0.5) <= SpineRules.COURIER_ARRIVE) {
            c.shift = SpineRules.shift(c.shift, true);
            Convergences.of(level.getServer()).setDirty();
            level.playSound(null, a.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.HOSTILE, 3f, 0.5f);
            fade(level, a);
        }
    }

    private static void fade(ServerLevel level, AnnexConstruct a) {
        SceneFx.play(level, SceneVerb.RISE, SceneLook.MILL_SPARK, new Vec3(a.getX(), a.getY() + a.getBbHeight() / 2, a.getZ()), (float) Math.max(0.2, a.getBbWidth() / 2 * 1.5), 10); // was END_ROD
        STRUCK.remove(a.getUUID());
        a.discard();
    }

    // --- blows, both ways -----------------------------------------------------------------------------------------

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onHurt(LivingHurtEvent event) {
        if (event.getEntity().level().isClientSide()) return;
        Entity src = event.getSource().getEntity();
        if (event.getEntity() instanceof AnnexConstruct a && a.errandOf() >= 0) {
            UUID side = src == null ? null : Crews.side(src);
            ServerPlayer p = side == null ? null : a.getServer().getPlayerList().getPlayer(side);
            if (p == null) return;
            STRUCK.computeIfAbsent(a.getUUID(), k -> new LinkedHashSet<>()).add(p.getUUID());
            int theirs = SpineRules.crewStrain(new int[]{Spine.level(p)});
            event.setAmount((float) (event.getAmount() * SpineRules.hitScale(Strain.health(a.strain()), Strain.health(theirs))));
        } else if (event.getEntity() instanceof ServerPlayer p && src instanceof AnnexConstruct a && a.errandOf() >= 0) {
            int theirs = SpineRules.crewStrain(new int[]{Spine.level(p)});
            event.setAmount((float) (event.getAmount() * SpineRules.harmScale(Strain.damage(a.strain()), Strain.damage(theirs))));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof AnnexConstruct a) || a.errandOf() < 0 || !(a.level() instanceof ServerLevel level)) return;
        Set<UUID> struck = STRUCK.remove(a.getUUID());
        Convergences.Convergence c = Convergences.byId(level.getServer(), a.errandOf());
        if (c != null) {
            c.shift = SpineRules.shift(c.shift, false);
            Convergences.of(level.getServer()).setDirty();
        }
        if (struck == null) return;
        List<ServerPlayer> strikers = new ArrayList<>();
        for (UUID u : struck) {
            ServerPlayer p = level.getServer().getPlayerList().getPlayer(u);
            if (p != null && p.level() == level) strikers.add(p);
        }
        for (ServerPlayer p : strikers) {
            String key = a.errandOf() + ":" + p.getUUID();
            int had = TAKEN.getOrDefault(key, 0);
            if (had >= SpineRules.SHARDS_MOST) continue;
            TAKEN.put(key, had + 1);
            com.jams.relicforge.party.CrewLoot.dropFor(p, a, new ItemStack(ModItems.HEGEMON_KERNEL_SHARD.get()));
        }
        Spine.reach(Spine.present(strikers, a.position()), Step.COURIER);
    }

    /** The Convergences arcing now, anywhere, as {id, strain} (End step 6: their Couriers walk the Annex's Strand too). */
    public static List<int[]> arcing(net.minecraft.server.MinecraftServer server) {
        List<int[]> out = new ArrayList<>();
        for (Convergences.Convergence c : Convergences.of(server).all()) if (c.stage == Convergences.ARCING) out.add(new int[] {c.id, c.strain});
        return out;
    }

    /** The strain a Courier sets out at round {@code at}: the players' there, never above its Convergence's. */
    public static int meets(ServerLevel level, BlockPos at, int convergenceStrain) {
        return Math.min(convergenceStrain, meets(level, at));
    }

    /** Forget a Convergence's shard counts once it's over (called as it rises). */
    static void forget(int convergence) {
        TAKEN.keySet().removeIf(k -> k.startsWith(convergence + ":"));
    }
}
