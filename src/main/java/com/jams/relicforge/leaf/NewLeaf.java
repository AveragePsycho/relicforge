package com.jams.relicforge.leaf;

import com.jams.relicforge.core.leaf.Echo;
import com.jams.relicforge.core.leaf.LeafBook;
import com.jams.relicforge.core.leaf.LeafPage;
import com.jams.relicforge.core.leaf.Leaves;
import com.jams.relicforge.core.leaf.Path;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.stats.PlayerStats;
import com.jams.relicforge.stats.StatService;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

import java.util.ArrayList;
import java.util.List;

/**
 * New Leaf, server side (2026-10-26, Jams all A): a player at level 60 turns a fresh page of their Ledger at a board.
 * Assimilation back to 1 and every point with it; gear, relics, titles, Renown and research stay. They walk a new Path
 * and carry one more Echo. Nothing is said in chat: the book, a banner and the ink on their skin tell it.
 */
public final class NewLeaf {
    private NewLeaf() {}

    /** The player's pages, or null with no Spatial Core. */
    public static LeafBook book(ServerPlayer p) {
        return SpatialCore.get(p).map(c -> c.stats().leaf()).orElse(null);
    }

    /** The Path {@code p} walks now (null before their first page). */
    public static Path path(ServerPlayer p) {
        LeafBook b = book(p);
        return b == null ? null : b.path();
    }

    /** Whether {@code p} walks {@code path} this run. */
    public static boolean walks(ServerPlayer p, Path path) {
        LeafBook b = book(p);
        return b != null && b.walks(path);
    }

    /** Whether {@code p} carries {@code e}. */
    public static boolean has(ServerPlayer p, Echo e) {
        LeafBook b = book(p);
        return b != null && b.has(e);
    }

    /** This run leaned {@code by} toward {@code f} (weights the next page's Echoes). */
    public static void lean(ServerPlayer p, Echo.Family f, int by) {
        LeafBook b = book(p);
        if (b != null) b.lean(f, by);
    }

    /** The Echoes {@code p}'s next page offers. */
    public static List<Echo> offers(ServerPlayer p, PlayerStats st) {
        LeafBook b = st.leaf();
        long seed = Seeds.combine(com.jams.relicforge.research.Research.seed(p), 0x5EAFL);
        return Leaves.offers(seed, b.leaves(), b.echoes(), b.tally(), Leaves.offerCount(Leaves.paragon(st.xp())));
    }

    /** What the Ledger's Pages tab shows {@code p}; {@code atBoard}: opened at a board (where a page can be turned). */
    public static LeafPage page(ServerPlayer p, boolean atBoard) {
        return SpatialCore.get(p).map(c -> {
            PlayerStats st = c.stats();
            LeafBook b = st.leaf();
            boolean can = Leaves.canTurn(st.level(), b.leaves());
            List<String> echoes = new ArrayList<>();
            for (Echo e : b.echoes()) echoes.add(e.id());
            List<String> offers = new ArrayList<>();
            if (can) for (Echo e : offers(p, st)) offers.add(e.id());
            return new LeafPage(st.level(), st.peak(), b.leaves(), can && atBoard, st.totalSpent() + st.unspent(), Leaves.paragon(st.xp()),
                    b.path() == null ? "" : b.path().id(), echoes, offers, b.pages());
        }).orElse(LeafPage.EMPTY);
    }

    /**
     * Turns {@code p}'s page: {@code path} for the new run, {@code echo} from the offer (null only when nothing is
     * offered). False, and nothing changed, if they can't.
     */
    public static boolean turn(ServerPlayer p, Path path, Echo echo) {
        if (path == null) return false;
        return SpatialCore.get(p).map(core -> {
            PlayerStats st = core.stats();
            LeafBook b = st.leaf();
            if (!Leaves.canTurn(st.level(), b.leaves())) return false;
            List<Echo> offered = offers(p, st);
            if (echo == null ? !offered.isEmpty() : !offered.contains(echo)) return false;
            long day = p.server.overworld().getDayTime() / 24000L;
            LeafBook.Page page = st.newLeaf(path, echo, Leaves.paragon(st.xp()), day);
            StatService.sync(p, core);
            p.playNotifySound(SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1f, 0.6f);
            com.jams.relicforge.juice.Juice.banner(p, Component.translatable("leaf.relicforge.turned", Leaves.roman(page.number())),
                    Component.translatable("leaf.relicforge.path." + page.path().id()), page.path().ink & 0xFFFFFF, null);
            LeafPaths.turned(p, page.path());
            com.jams.relicforge.advancement.CodeAdvancements.award(p, "relics/new_leaf");
            return true;
        }).orElse(false);
    }
}
