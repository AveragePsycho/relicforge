package com.jams.relicforge.sundry;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.artifact.Quality;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.data.PoolLoader;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.sundry.SundryRules;
import com.jams.relicforge.core.sundry.SetPiece;
import com.jams.relicforge.core.sundry.SundryGenome;
import com.jams.relicforge.core.sundry.SundryPool;
import com.jams.relicforge.core.sundry.SundryRoller;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The live sundry content (design v2.1): datapack overrides on the axis files, the set pieces, and a roller over the sundry
 * pool, rebuilt whenever the relic pool is. Installed with the rest of the relic data (data.AxisDataLoader).
 */
public final class Sundries {
    private Sundries() {}

    /** One set piece in this many found sundries, where one may be found at all. */
    public static final double SET_PIECE_CHANCE = 0.12;

    private static volatile Map<String, SundryPool.Override> overrides = Map.of();
    private static volatile Map<String, SetPiece> setPieces = Map.of();
    private static volatile AxisPool rolledFrom;
    private static volatile SundryRoller roller;

    /** From the relic data files: the "sundry" lines and relicforge/sundry/*.json. */
    public static List<String> install(List<PoolLoader.RawFile> files) {
        SetPiece.Result r = SetPiece.load(files);
        overrides = SundryPool.overrides(files);
        setPieces = r.pieces();
        roller = null;
        return r.errors();
    }

    public static Map<String, SetPiece> setPieces() {
        return setPieces;
    }

    /** The roller for the live pool. */
    public static synchronized SundryRoller roller() {
        AxisPool full = RelicContent.pool();
        if (roller == null || rolledFrom != full) {
            roller = new SundryRoller(full, SundryPool.of(full, overrides));
            rolledFrom = full;
        }
        return roller;
    }

    /**
     * A found sundry of {@code rarity}: now and then a set piece (one that may be found {@code where}, "" for the overworld's
     * anywhere ones), otherwise a roll.
     */
    public static SundryGenome found(Rarity rarity, long seed, Set<String> affinity, Quality quality, String where) {
        SeededRandom rng = new SeededRandom(seed).fork("found");
        if (rng.chance(SET_PIECE_CHANCE)) {
            List<SetPiece> fits = new ArrayList<>();
            for (SetPiece sp : setPieces.values()) {
                if (rarity.atLeast(sp.minRarity()) && (sp.anywhere() || sp.origin().equals(where))) fits.add(sp);
            }
            SetPiece sp = rng.fork("piece").pickWeighted(fits, SetPiece::weight);
            if (sp != null) return roller().setPiece(sp, rarity, seed, quality);
        }
        return roller().roll(rarity, seed, affinity, quality);
    }

    /** Where a sundry found in {@code level} is found, for set pieces' origins: its Backrooms level ("hotel"), or "" anywhere else. */
    public static String where(net.minecraft.world.level.Level level) {
        var d = com.jams.relicforge.backrooms.BackroomsLevels.of(level);
        return d == null ? "" : d.id();
    }

    /** A Backrooms level's own stock: one of its set pieces, or null if it has none. */
    public static SundryGenome stock(String level, Rarity rarity, long seed, Quality quality) {
        List<SetPiece> fits = new ArrayList<>();
        for (SetPiece sp : setPieces.values()) if (sp.origin().equals(level)) fits.add(sp);
        SetPiece sp = new SeededRandom(seed).fork("stock").pickWeighted(fits, SetPiece::weight);
        return sp == null ? null : roller().setPiece(sp, rarity, seed, quality);
    }

    /**
     * What a sundry forging makes (HearthPlan's SUNDRY work, {@code how} one of its SUNDRY_* kinds): a batch of three from the
     * shards' one roll, three of the pressed relic's ability, or (with a Mainspring) one wound sundry that keeps its uses.
     * Empty if nothing fits a chassis.
     */
    public static List<net.minecraft.world.item.ItemStack> make(List<net.minecraft.world.item.ItemStack> inputs, String how, Rarity rank,
                                                              Quality quality, long seed) {
        RelicGenome relic = null;
        List<Set<String>> shards = new ArrayList<>();
        for (net.minecraft.world.item.ItemStack s : inputs) {
            var g = com.jams.relicforge.item.RelicNbt.fromStack(s);
            if (g.isPresent()) relic = g.get();
            else if (com.jams.relicforge.item.RelicShardItem.rarity(s).isPresent()) {
                for (int k = 0; k < s.getCount(); k++) shards.add(com.jams.relicforge.item.RelicShardItem.affinity(s));
            }
        }
        SundryGenome made = relic != null ? roller().press(relic, rank, seed, quality)
                : roller().roll(rank, seed, SundryRoller.affinity(shards), quality);
        if (made == null) return List.of();
        List<net.minecraft.world.item.ItemStack> out = new ArrayList<>();
        if (com.jams.relicforge.workshop.HearthPlan.SUNDRY_WOUND.equals(how)) {
            out.add(SundryNbt.toStack(made.asWound()));
            return out;
        }
        for (int i = 0; i < SundryRules.BATCH_SIZE; i++) out.add(SundryNbt.toStack(made.asMade()));
        return out;
    }
}
