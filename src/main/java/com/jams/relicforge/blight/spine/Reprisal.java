package com.jams.relicforge.blight.spine;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.blight.Convergences;
import com.jams.relicforge.core.blight.hegemon.HegemonSpawn;
import com.jams.relicforge.core.blight.spine.SpineRules;
import com.jams.relicforge.core.blight.spine.Step;
import com.jams.relicforge.party.Crews;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The Hive Mind answers (B1', G3-G4): hurting the Blight (a Sovereign dethroned, a Hive's Heart broken) fills each
 * present player's Reprisal. When a Crew-mate's is full, a Convergence gathers toward them, 160-280 blocks off, at
 * their Crew's band, clear of spawn and of anyone a band below them who isn't in it. Neglect still raises Hegemons too
 * (Convergences, Holds); this is the way forward for the ones who keep clearing. Nothing is said: filaments arc across
 * the sky for a day, then the Spire rises. Since the tone-down (T6A) it waits at the calm pace: a full Reprisal grows a
 * {@link Summons} at the last Heart they broke, and only striking it calls the Convergence.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Reprisal {
    private Reprisal() {}

    /** Looked at this often (ticks), in the overworld, where Spires rise. */
    private static final int EVERY = 400;

    /** A Sovereign fell with {@code below} on its floors: each of them and their Crew-mates near take the step, and fill. */
    public static void dethroned(List<ServerPlayer> below, ServerLevel home, BlockPos heart) {
        List<ServerPlayer> present = Spine.presentAround(below);
        Spine.reach(present, Step.SOVEREIGN);
        Spine.reach(present, Step.HIVE_CLEARED); // its Hive's Heart breaks with it
        add(present, SpineRules.REPRISAL_SOVEREIGN);
        broke(present, home, heart);
    }

    /** {@code by} broke a Hive's Heart: they and their Crew-mates near take the step, and fill. */
    public static void hiveCleared(ServerPlayer by, ServerLevel level, BlockPos heart) {
        List<ServerPlayer> present = Spine.present(by, by.position());
        Spine.reach(present, Step.HIVE_CLEARED);
        add(present, SpineRules.REPRISAL_HIVE);
        broke(present, level, heart);
    }

    /** Tone-down T6: where they last broke an overworld Heart, for their Summons to grow. */
    private static void broke(List<ServerPlayer> present, ServerLevel level, BlockPos heart) {
        if (level == null || heart == null || level.dimension() != Level.OVERWORLD) return;
        for (ServerPlayer p : present) Spine.setLastHeart(p.server, p.getUUID(), heart.asLong());
    }

    static void add(List<ServerPlayer> present, int by) {
        for (ServerPlayer p : present) Spine.setReprisal(p.server, p.getUUID(), Spine.reprisal(p.server, p.getUUID()) + by);
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) return;
        if (level.getGameTime() % EVERY != EVERY / 3) return;
        if (com.jams.relicforge.secret.Containment.contained(level.getServer())) return; // final review 1: nothing answers under glass
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || p.isCreative()) continue;
            if (Spine.reprisal(p.server, p.getUUID()) < SpineRules.REPRISAL_FULL) continue;
            if (Convergences.answering(p.server, p.getUUID())) continue;
            // Tone-down T6: calm, the Hive Mind waits to be called: a Summons grows, and striking it answers.
            if (com.jams.relicforge.core.blight.BlightPace.answersAtOnce(com.jams.relicforge.blight.Hives.pace(level))) answer(level, p);
            else Summons.tend(level, p);
        }
    }

    /** {@code p}'s Reprisal is full: the Hive Mind answers their Crew near them, if it can find a place. */
    static boolean answer(ServerLevel level, ServerPlayer p) {
        List<ServerPlayer> crew = new ArrayList<>();
        crew.add(p);
        for (ServerPlayer o : Crews.mates(p)) if (o.level() == level) crew.add(o);
        int[] levels = new int[crew.size()];
        Set<UUID> ids = new HashSet<>();
        for (int i = 0; i < crew.size(); i++) {
            levels[i] = Spine.level(crew.get(i));
            ids.add(crew.get(i).getUUID());
        }
        int strain = SpineRules.crewStrain(levels);
        int band = SpineRules.band(strain);
        BlockPos spawn = level.getSharedSpawnPos();
        RandomSource rng = level.getRandom();
        double turn = rng.nextDouble() * Math.PI * 2;
        for (int i = 0; i < 8; i++) {
            double[] at = SpineRules.reprisalSite(p.getX(), p.getZ(), turn + i * Math.PI / 4, rng.nextDouble(), spawn.getX(), spawn.getZ(),
                    HegemonSpawn.SPAWN_CLEAR + 32);
            if (!spared(level, ids, band, at)) continue;
            int x = (int) Math.floor(at[0]), z = (int) Math.floor(at[1]);
            int y = level.isLoaded(new BlockPos(x, 64, z)) ? level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) : level.getSeaLevel() + 8;
            if (!Convergences.answer(level, ids, new BlockPos(x, y, z), strain + SpineRules.REPRISAL_BONUS)) continue;
            for (ServerPlayer c : crew) Spine.setReprisal(c.server, c.getUUID(), 0);
            for (ServerPlayer c : crew) com.jams.relicforge.advancement.CodeAdvancements.award(c, "ledger/summons");
            return true;
        }
        return false;
    }

    /** Whether ({@code at}) is clear of everyone of a lower band not in the Crew: where they stand, and their bed. */
    private static boolean spared(ServerLevel level, Set<UUID> crew, int band, double[] at) {
        double r2 = (double) SpineRules.SPARE * SpineRules.SPARE;
        for (ServerPlayer o : level.getServer().getPlayerList().getPlayers()) {
            if (crew.contains(o.getUUID()) || o.isSpectator()) continue;
            if (SpineRules.band(SpineRules.crewStrain(new int[]{Spine.level(o)})) >= band) continue;
            if (o.level() == level && sq(o.getX() - at[0], o.getZ() - at[1]) <= r2) return false;
            BlockPos bed = o.getRespawnPosition();
            if (bed != null && o.getRespawnDimension() == Level.OVERWORLD && sq(bed.getX() - at[0], bed.getZ() - at[1]) <= r2) return false;
        }
        return true;
    }

    private static double sq(double x, double z) {
        return x * x + z * z;
    }
}
