package com.jams.relicforge.blight.spine;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.blight.Hives;
import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.HiveGrowth;
import com.jams.relicforge.core.blight.spine.SpineRules;
import com.jams.relicforge.core.blight.spine.Step;
import com.jams.relicforge.entity.MutantFacsimile;
import com.jams.relicforge.party.Crews;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The thread in the sky (A1', G1-G2): when a player's own Mutant falls (or they reach level 20), a filament in hive
 * colour lances up from there and arcs over the horizon to a Hive that fits their Crew, or to a place where one roots
 * for them when they come near. Only that Crew sees it whole (and whoever joins the Crew while it's up); bystanders and
 * mates already past it see an echo ({@link SpineSync}). It stays up until one of them reaches the Heart. No text.
 * Threads are only drawn in the overworld, where the first Hives grow; a player awoken elsewhere gets theirs there.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class SpineThreads {
    private SpineThreads() {}

    /** Pending: the thread points at a place, and its Hive hasn't rooted yet. */
    static final long PENDING = Long.MIN_VALUE;
    /** How often players are looked at (owed threads, arrivals, level 20). */
    private static final int LOOK_EVERY = 100;

    /** One Crew's thread. */
    static final class Thread {
        final int id;
        final Set<UUID> members;
        final double fx, fy, fz;
        double tx, ty, tz;
        long hive;
        int colour;
        final int strain;
        final long start;
        int tries;

        Thread(int id, Set<UUID> members, double fx, double fy, double fz, double tx, double ty, double tz, long hive, int colour, int strain, long start) {
            this.id = id;
            this.members = members;
            this.fx = fx;
            this.fy = fy;
            this.fz = fz;
            this.tx = tx;
            this.ty = ty;
            this.tz = tz;
            this.hive = hive;
            this.colour = colour;
            this.strain = strain;
            this.start = start;
        }

        Vec3 from() {
            return new Vec3(fx, fy, fz);
        }

        Vec3 to() {
            return new Vec3(tx, ty, tz);
        }

        boolean pending() {
            return hive == PENDING;
        }

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putInt("Id", id);
            net.minecraft.nbt.ListTag m = new net.minecraft.nbt.ListTag();
            for (UUID u : members) m.add(net.minecraft.nbt.NbtUtils.createUUID(u));
            t.put("Members", m);
            t.putDouble("Fx", fx);
            t.putDouble("Fy", fy);
            t.putDouble("Fz", fz);
            t.putDouble("Tx", tx);
            t.putDouble("Ty", ty);
            t.putDouble("Tz", tz);
            t.putLong("Hive", hive);
            t.putInt("Colour", colour);
            t.putInt("Strain", strain);
            t.putLong("Start", start);
            t.putInt("Tries", tries);
            return t;
        }

        static Thread load(CompoundTag t) {
            Set<UUID> m = new HashSet<>();
            for (net.minecraft.nbt.Tag u : t.getList("Members", net.minecraft.nbt.Tag.TAG_INT_ARRAY)) m.add(net.minecraft.nbt.NbtUtils.loadUUID(u));
            Thread th = new Thread(t.getInt("Id"), m, t.getDouble("Fx"), t.getDouble("Fy"), t.getDouble("Fz"), t.getDouble("Tx"), t.getDouble("Ty"),
                    t.getDouble("Tz"), t.getLong("Hive"), t.getInt("Colour"), t.getInt("Strain"), t.getLong("Start"));
            th.tries = t.getInt("Tries");
            return th;
        }
    }

    static List<Thread> all(MinecraftServer server) {
        return Spine.of(server).threads;
    }

    // --- who sees a thread ----------------------------------------------------------------------------------------

    /** Whether {@code p} is one of the thread's Crew: someone it went up for, or a Crew-mate of one of them now. */
    static boolean crewOf(ServerPlayer p, Thread t) {
        if (t.members.contains(p.getUUID())) return true;
        Crews crews = Crews.of(p.server);
        for (UUID u : t.members) if (crews.same(p.getUUID(), u)) return true;
        return false;
    }

    /** The thread {@code p} is following (their own or their Crew's), or null. */
    static Thread following(ServerPlayer p) {
        for (Thread t : all(p.server)) if (crewOf(p, t)) return t;
        return null;
    }

    // --- awakening ------------------------------------------------------------------------------------------------

    /** A Mutant fell: whoever killed it and their Crew-mates near take the first step, and their thread goes up there. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof MutantFacsimile mutant) || !(mutant.level() instanceof ServerLevel level)) return;
        Entity killer = event.getSource().getEntity();
        UUID side = killer == null ? null : Crews.side(killer);
        ServerPlayer p = side == null ? null : level.getServer().getPlayerList().getPlayer(side);
        if (p == null || p.level() != level) return;
        awaken(Spine.present(p, mutant.position()), mutant.position().add(0, 1, 0), level);
    }

    /** {@code present} take the first step at {@code at}; if it was new for any of them, their thread goes up (overworld). */
    /** New Leaf, Blightborn: {@code p} wakes to the Blight now, whatever their level (no-op once awake). */
    public static void awakenNow(ServerPlayer p) {
        if (Spine.has(p, com.jams.relicforge.core.blight.spine.Step.AWOKEN) || !(p.level() instanceof ServerLevel level)) return;
        awaken(Spine.present(p, p.position()), p.position().add(0, 1, 0), level);
    }

    static void awaken(List<ServerPlayer> present, Vec3 at, ServerLevel level) {
        if (!com.jams.relicforge.secret.Containment.blightOut(level.getServer())) return; // secrets step 4: still under glass
        List<ServerPlayer> fresh = Spine.reach(present, Step.AWOKEN);
        if (fresh.isEmpty()) return;
        if (level.dimension() != Level.OVERWORLD) return; // their thread goes up when they're next in the overworld
        for (ServerPlayer p : fresh) if (following(p) != null) return;
        raise(level, fresh, at);
    }

    /** A thread goes up for {@code who} from {@code at}: to a Hive that fits them, or to where one will root. */
    static Thread raise(ServerLevel level, List<ServerPlayer> who, Vec3 at) {
        Spine s = Spine.of(level.getServer());
        int[] levels = new int[who.size()];
        Set<UUID> members = new HashSet<>();
        for (int i = 0; i < who.size(); i++) {
            levels[i] = Spine.level(who.get(i));
            members.add(who.get(i).getUUID());
        }
        int strain = SpineRules.crewStrain(levels);
        long now = level.getGameTime();
        Hives.Hive best = null;
        double bd = (double) SpineRules.SEEK * SpineRules.SEEK;
        for (Hives.Hive h : Hives.of(level).all()) {
            if (!SpineRules.fits(h.strain(now), strain)) continue;
            double d = h.heart.distToCenterSqr(at);
            if (d < bd) {
                bd = d;
                best = h;
            }
        }
        Thread t;
        if (best != null) {
            t = new Thread(s.nextThread++, members, at.x, at.y, at.z, best.heart.getX() + 0.5, best.heart.getY() + 1.5, best.heart.getZ() + 0.5,
                    best.id, best.aspect.colour, strain, now);
        } else {
            RandomSource rng = level.getRandom();
            BlockPos spawn = level.getSharedSpawnPos();
            double[] site = SpineRules.site(at.x, at.z, rng.nextDouble() * Math.PI * 2, rng.nextDouble(), spawn.getX(), spawn.getZ());
            double y = level.isLoaded(BlockPos.containing(site[0], 64, site[1]))
                    ? level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) site[0], (int) site[1]) + 1 : level.getSeaLevel() + 8;
            Aspect a = Aspect.of(level.dimension().location().toString(), y, false);
            t = new Thread(s.nextThread++, members, at.x, at.y, at.z, site[0], y, site[1], PENDING, a.colour, strain, now);
        }
        s.threads.add(t);
        s.setDirty();
        level.playSound(null, at.x, at.y, at.z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.AMBIENT, 4f, 0.5f);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.BEACON_ACTIVATE, SoundSource.AMBIENT, 2f, 0.6f);
        SpineSync.dirty();
        return t;
    }

    // --- ticking --------------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) return;
        if (level.getGameTime() % LOOK_EVERY != 0) return;
        MinecraftServer server = level.getServer();
        Spine s = Spine.of(server);
        Hives hs = Hives.of(level);
        // Threads whose Hive died before anyone got there go out; whoever still owes one gets a new one below.
        boolean changed = s.threads.removeIf(t -> !t.pending() && hs.byId(t.hive) == null);
        for (Thread t : List.copyOf(s.threads)) if (t.pending()) changed |= root(level, hs, t);
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || p.isCreative()) continue;
            changed |= look(level, hs, s, p);
        }
        if (changed) {
            s.setDirty();
            SpineSync.dirty();
        }
    }

    /** One player: level 20 wakes them; reaching a Heart is a first; an owed thread goes up. */
    private static boolean look(ServerLevel level, Hives hs, Spine s, ServerPlayer p) {
        Set<Step> done = Spine.steps(p);
        if (!done.contains(Step.AWOKEN)) {
            if (Spine.level(p) < HiveGrowth.UNLOCK_LEVEL) return false;
            if (!com.jams.relicforge.secret.Containment.blightOut(level.getServer())) return false; // secrets step 4
            // Someone who already worked the Blight before the spine existed: they're past the start, no thread.
            if (com.jams.relicforge.blight.Ledger.renown(p) > 0) {
                Spine.reach(List.of(p), Step.AWOKEN);
                Spine.reach(List.of(p), Step.HIVE);
                return false;
            }
            awaken(Spine.present(p, p.position()), p.position().add(0, 1, 0), level);
            return true;
        }
        // At a Heart (any Hive's): the thread's done for the Crew there.
        Hives.Hive near = hs.nearest(p.blockPosition());
        if (near != null && near.heart.distToCenterSqr(p.position()) <= (double) SpineRules.ARRIVE * SpineRules.ARRIVE) {
            List<ServerPlayer> there = Spine.present(p, p.position());
            boolean fresh = !Spine.reach(there, Step.HIVE).isEmpty();
            Thread t = following(p);
            if (t != null && (t.hive == near.id || t.pending())) {
                s.threads.remove(t);
                return true;
            }
            return fresh;
        }
        if (done.contains(Step.HIVE) || following(p) != null) return false;
        // Owed: awoken, never reached a Hive, no thread up (awoken elsewhere, or their Hive died first).
        List<ServerPlayer> crew = new ArrayList<>();
        for (ServerPlayer o : Spine.present(p, p.position())) if (!Spine.has(o, Step.HIVE) && Spine.has(o, Step.AWOKEN)) crew.add(o);
        raise(level, crew, p.position().add(0, 1, 0));
        return true;
    }

    /** A pending thread: once a Crew-mate is near and the ground is loaded, its Hive roots there. */
    private static boolean root(ServerLevel level, Hives hs, Thread t) {
        boolean near = false;
        for (ServerPlayer p : level.players()) {
            if (!crewOf(p, t)) continue;
            if (Math.hypot(p.getX() - t.tx, p.getZ() - t.tz) <= SpineRules.ROOT_NEAR) {
                near = true;
                break;
            }
        }
        if (!near) return false;
        int x = (int) Math.floor(t.tx), z = (int) Math.floor(t.tz);
        if (!level.isLoaded(new BlockPos(x, 64, z))) return false;
        BlockPos site = null;
        // Where it pointed, or a little round it (water, a slope, someone's house).
        int ring = 24 + Math.min(4, t.tries) * 24;
        for (int i = 0; i < 9 && site == null; i++) {
            int ox = i == 0 ? 0 : (int) Math.round(Math.cos(i * Math.PI / 4) * ring), oz = i == 0 ? 0 : (int) Math.round(Math.sin(i * Math.PI / 4) * ring);
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x + ox, z + oz);
            site = Hives.site(level, hs, x + ox, z + oz, y);
        }
        if (site == null) {
            t.tries++;
            return true;
        }
        Hives.Hive h = Hives.create(level, site, t.strain);
        if (com.jams.relicforge.archivist.godbox.Cure.dormant(level)) h.lingering = true; // I1: a cured dish, a lingering Hive
        t.hive = h.id;
        t.tx = h.heart.getX() + 0.5;
        t.ty = h.heart.getY() + 1.5;
        t.tz = h.heart.getZ() + 0.5;
        t.colour = h.aspect.colour;
        level.playSound(null, h.heart, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.HOSTILE, 6f, 0.4f);
        return true;
    }
}
