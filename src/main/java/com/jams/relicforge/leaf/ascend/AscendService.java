package com.jams.relicforge.leaf.ascend;

import com.jams.relicforge.core.leaf.Path;
import com.jams.relicforge.core.leaf.ascend.AscendBook;
import com.jams.relicforge.core.leaf.ascend.AscendTree;
import com.jams.relicforge.core.leaf.ascend.AscendTrees;
import com.jams.relicforge.core.leaf.ascend.Ascends;
import com.jams.relicforge.core.leaf.margin.MarginContent;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.stats.PlayerStats;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import org.joml.Vector3f;

import java.util.List;
import java.util.Map;

/**
 * The Ascendancies, server side (New Leaf depth pass, step 5): a run's Path tree, its Marks and hidden trials. What a
 * taken node gives goes onto the stats with the Margin's ({@link com.jams.relicforge.leaf.margin.MarginService#steady},
 * {@link com.jams.relicforge.leaf.margin.MarginLive}); the rules are coded per Path ({@link AscendBlood}). A trial
 * cleared counts for crewmates on the same Path within {@link Ascends#CREW_RANGE} blocks, and says so only by the
 * blot lifting: a splash of the Path's ink off the reader and a page's rustle.
 */
public final class AscendService {
    private AscendService() {}

    /** A take that borrows a kept Crown instead (Unbound). */
    public static final String BORROW = "borrow:";

    public static AscendBook book(PlayerStats st) {
        return st.leaf().ascend();
    }

    /** The tree of the Path walked now (null before a page, or while that Path's is unwritten). */
    public static AscendTree tree(PlayerStats st) {
        return AscendTrees.tree(st.leaf().path());
    }

    /** Whether {@code p} has taken node {@code id} this run, on the Path they walk. */
    public static boolean has(Player p, String id) {
        if (!(p instanceof ServerPlayer sp)) return false;
        return SpatialCore.get(sp).map(core -> has(core.stats(), id)).orElse(false);
    }

    public static boolean has(PlayerStats st, String id) {
        AscendBook b = book(st);
        if (b.taken().isEmpty()) return false;
        AscendTree t = tree(st);
        return t != null && t.node(id) != null && b.has(id);
    }

    /** The Crown each reader's lit Forbidden Margin Inkstone lends (set by the Margin's tick). */
    private static final java.util.Map<java.util.UUID, String> FORBIDDEN = new java.util.concurrent.ConcurrentHashMap<>();

    public static void forbidden(Player p, String crown) {
        if (crown == null || crown.isEmpty()) FORBIDDEN.remove(p.getUUID());
        else FORBIDDEN.put(p.getUUID(), crown);
    }

    /** Whether a lit Forbidden Margin lends {@code p} Crown {@code id}. */
    public static boolean forbids(Player p, String id) {
        return !FORBIDDEN.isEmpty() && id.equals(FORBIDDEN.get(p.getUUID()));
    }

    /**
     * Whether {@code p} walks Unbound wearing kept Crown {@code id} (Borrowed Crown, Palimpsest Soul), or a Forbidden
     * Margin lends it.
     */
    public static boolean borrows(Player p, String id) {
        if (!(p instanceof ServerPlayer sp)) return false;
        if (forbids(p, id)) return true;
        return SpatialCore.get(sp).map(core -> {
            PlayerStats st = core.stats();
            return st.leaf().path() == Path.UNBOUND && !book(st).borrowed().isEmpty() && Ascends.borrowing(book(st)).contains(id);
        }).orElse(false);
    }

    /** What the taken nodes give all the time. */
    public static Map<String, Double> steady(PlayerStats st) {
        return Ascends.steady(tree(st), book(st));
    }

    /** The taken nodes that hold only sometimes or have a proc, as Glosses. */
    public static List<MarginContent.Gloss> conditional(PlayerStats st) {
        if (book(st).taken().isEmpty()) return List.of();
        return Ascends.conditional(tree(st), book(st));
    }

    /** Takes a node with a Mark ({@code "borrow:<crown>"}: borrows a kept Crown, or gives it back). */
    public static Ascends.Result take(ServerPlayer p, String id) {
        return SpatialCore.get(p).map(core -> {
            PlayerStats st = core.stats();
            boolean borrow = id.startsWith(BORROW);
            Ascends.Result r = borrow ? Ascends.borrow(tree(st), book(st), id.substring(BORROW.length())) : Ascends.take(tree(st), book(st), id);
            // Every Page: the next page's first new Echo, lent for this run.
            if (r == Ascends.Result.OK && "every_page".equals(id)) {
                for (com.jams.relicforge.core.leaf.Echo e : com.jams.relicforge.leaf.NewLeaf.offers(p, st))
                    if (!st.leaf().has(e)) {
                        book(st).lend(e.id());
                        break;
                    }
            }
            if (r == Ascends.Result.OK) {
                st.markDirty();
                core.refreshLoadout(); // a place can light a seat (Fourth Hand)
                if (p.level() instanceof ServerLevel level)
                    level.playSound(null, p.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.7f, 0.7f);
            }
            return r;
        }).orElse(Ascends.Result.UNKNOWN);
    }

    /**
     * {@code by} more toward a trial, for {@code p} and the crewmates on their Path within {@link Ascends#CREW_RANGE}
     * blocks. Trials of other Paths are ignored, so callers needn't check whose it is.
     */
    public static void advance(ServerPlayer p, String trial, int by) {
        Path path = com.jams.relicforge.leaf.NewLeaf.path(p);
        AscendTree tree = AscendTrees.tree(path);
        if (tree == null || tree.trial(trial) == null) return;
        for (ServerPlayer o : com.jams.relicforge.party.Crews.near(p, p.position(), Ascends.CREW_RANGE)) {
            if (o != p && com.jams.relicforge.leaf.NewLeaf.path(o) != path) continue;
            SpatialCore.get(o).ifPresent(core -> {
                PlayerStats st = core.stats();
                if (book(st).cleared(trial)) return;
                boolean cleared = Ascends.advance(tree, book(st), trial, AscendUnbound.crib(st, by));
                st.markDirty();
                if (cleared) {
                    lifted(o, path);
                    com.jams.relicforge.journey.Journeys.touch(o, "illumination");
                }
            });
        }
    }

    /** A streak trial broken for {@code p} alone (back to nothing). */
    public static void reset(ServerPlayer p, String trial) {
        SpatialCore.get(p).ifPresent(core -> {
            PlayerStats st = core.stats();
            AscendTree tree = tree(st);
            if (tree == null || tree.trial(trial) == null || book(st).progress(trial) == 0) return;
            Ascends.reset(book(st), trial);
            st.markDirty();
        });
    }

    /** A blot lifts: the Path's ink splashes off the reader, and a page rustles. */
    private static void lifted(ServerPlayer p, Path path) {
        if (!(p.level() instanceof ServerLevel level)) return;
        int c = path.ink;
        level.sendParticles(new DustParticleOptions(new Vector3f(((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f), 1.4f),
                p.getX(), p.getY() + 1.2, p.getZ(), 30, 0.5, 0.6, 0.5, 0.02);
        level.playSound(null, p.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1f, 0.6f);
        level.playSound(null, p.blockPosition(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.6f, 0.8f);
    }
}
