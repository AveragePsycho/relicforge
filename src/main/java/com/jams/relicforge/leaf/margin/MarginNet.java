package com.jams.relicforge.leaf.margin;

import com.jams.relicforge.core.leaf.LeafBook;
import com.jams.relicforge.core.leaf.margin.MarginView;
import com.jams.relicforge.network.MarginOpenPacket;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.stats.PlayerStats;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.PacketDistributor;

import java.util.List;

/**
 * The Margin's screen, server side (New Leaf depth pass, step 2): sends the book to the client, opened from the
 * Ledger's Pages tab, and answers what the quill did. A board (the Ledger opened at a Ledger board, the reader within
 * 12 blocks of it) writes in ink and inks in any pencil the moment the Margin opens there.
 */
public final class MarginNet {
    private MarginNet() {}

    private static final String BOARD = "ledger.relicforge.source.board";

    /** Whether the book was opened at a Ledger board the reader still stands by. */
    public static boolean atBoard(ServerPlayer p, BlockPos at, String source) {
        return BOARD.equals(source) && p.blockPosition().closerThan(at, 12)
                && p.level().getBlockState(at).getBlock() instanceof com.jams.relicforge.blight.block.LedgerBoardBlock;
    }

    /** Sends the Margin (opening its screen when {@code open}); pencil inks in first at a board. */
    public static void send(ServerPlayer p, BlockPos at, String source, boolean open) {
        SpatialCore.get(p).ifPresent(core -> {
            PlayerStats st = core.stats();
            if (MarginService.pages(st) <= 0) return;
            boolean board = atBoard(p, at, source);
            if (board) MarginService.inkIn(p);
            List<LeafBook.Page> pages = st.leaf().pages();
            int[] inks = new int[pages.size()];
            for (int i = 0; i < inks.length; i++) inks[i] = pages.get(i).path().ink;
            ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new MarginOpenPacket(PlayerStats.saveMargin(MarginService.book(st)),
                    st.level(), MarginService.pages(st), inks, board, MarginService.freeErase(p, st, board), MarginService.slips(p), at, source, open,
                    PlayerStats.saveAscend(st.leaf().ascend()), st.leaf().path() == null ? "" : st.leaf().path().id(), MarginService.stones(p)));
        });
    }

    /** What the client's quill did, then the book again. */
    public static void act(ServerPlayer p, MarginView.Action.Kind kind, List<String> keys, int value, BlockPos at, String source) {
        boolean board = atBoard(p, at, source);
        switch (kind) {
            case OPEN -> MarginService.open(p, value);
            case WRITE -> {
                for (String k : keys) if (MarginService.write(p, k, board) != com.jams.relicforge.core.leaf.margin.Margins.Result.OK) break;
            }
            case ERASE -> {
                if (!keys.isEmpty()) MarginService.erase(p, keys.get(0), board, false);
            }
            case HAND -> {
                if (!keys.isEmpty()) MarginService.choose(p, keys.get(0), value, board);
            }
            case SOCKET -> {
                if (!keys.isEmpty()) MarginService.socket(p, keys.get(0), value, board);
            }
            case TAKE -> {
                if (!keys.isEmpty()) com.jams.relicforge.leaf.ascend.AscendService.take(p, keys.get(0));
            }
        }
        send(p, at, source, false);
    }
}
