package com.jams.relicforge.archivist;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.archivist.fight.WallCracks;
import com.jams.relicforge.core.archivist.Journal;
import com.jams.relicforge.core.archivist.JournalPage;
import com.jams.relicforge.core.archivist.Stage;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * The finale's prelude on the Ledger (rf418, design section 3): the Kernel the board wants sent upstairs once the gate
 * is met, and the Archivist's journal surfacing among the contracts, one entry at a time, gone once read. What the
 * reader sees is a {@link JournalPage} in their book.
 */
public final class Prelude {
    private Prelude() {}

    /** Where each player last opened the Ledger (a board, a Warden, the Bargainer): READ and SEND are only taken there. */
    private static final java.util.Map<java.util.UUID, net.minecraft.core.GlobalPos> OPENED = new java.util.concurrent.ConcurrentHashMap<>();
    /** How far from where the book was opened a SEND is taken. */
    static final int REACH = 12;

    /** Called when {@code p} opens the Ledger at {@code at}. */
    public static void opened(ServerPlayer p, net.minecraft.core.BlockPos at) {
        OPENED.put(p.getUUID(), net.minecraft.core.GlobalPos.of(p.level().dimension(), at.immutable()));
    }

    /** Whether {@code p} is still at the book they opened. */
    private static boolean atBook(ServerPlayer p) {
        net.minecraft.core.GlobalPos g = OPENED.get(p.getUUID());
        return g != null && g.dimension() == p.level().dimension() && p.blockPosition().closerThan(g.pos(), REACH);
    }

    /** The journal and the Kernel, as {@code p} sees them in the Ledger. */
    public static JournalPage page(ServerPlayer p) {
        MinecraftServer server = p.getServer();
        ArchivistState s = ArchivistState.of(server);
        List<Integer> waiting = new ArrayList<>();
        int up = s.surfaced(server);
        for (int n = 1; n <= up; n++) if (!s.hasRead(p.getUUID(), n)) waiting.add(n);
        // While it's fought, the cracks in the wall: the way outside.
        List<JournalPage.Crack> cracks = new ArrayList<>();
        if (s.stage().fighting()) for (WallCracks.Site c : WallCracks.open(server)) cracks.add(new JournalPage.Crack(c.foot().getX(), c.foot().getZ()));
        return new JournalPage(s.corruption(server), waiting, s.readMask(p.getUUID()), s.stage() == Stage.GATED, kernel(p) >= 0, cracks,
                s.stage() == Stage.CURED);
    }

    /** {@code p} put down an entry they read (the key is its number). */
    public static void read(ServerPlayer p, String key) {
        int n;
        try {
            n = Integer.parseInt(key);
        } catch (NumberFormatException e) {
            return;
        }
        // Only an entry on this reader's board, read in a book they opened.
        if (n < 1 || n > Journal.ENTRIES || !atBook(p) || !page(p).waiting().contains(n)) return;
        if (ArchivistState.markRead(p.getServer(), p.getUUID(), n)) {
            com.jams.relicforge.advancement.CodeAdvancements.award(p, "beyond/journal");
            if (ArchivistState.of(p.getServer()).readMask(p.getUUID()) == (1 << Journal.ENTRIES) - 1) com.jams.relicforge.advancement.CodeAdvancements.award(p, "beyond/all_journal");
        }
    }

    /** {@code p} sends a Hegemon Kernel upstairs from the board: the prelude begins. */
    public static void send(ServerPlayer p) {
        MinecraftServer server = p.getServer();
        if (ArchivistState.of(server).stage() != Stage.GATED || !atBook(p) || !com.jams.relicforge.config.ServerConfig.archivistEnabled()) return;
        int slot = kernel(p);
        if (slot < 0) return;
        String who = p.getGameProfile().getName();
        if (!ArchivistState.sendKernel(server, who)) return;
        p.getInventory().getItem(slot).shrink(1);
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "beyond/kernel_sent");
        p.sendSystemMessage(Component.translatable("archivist.relicforge.kernel.sent"));
        p.playNotifySound(SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 0.6f, 0.5f);
        for (ServerPlayer o : server.getPlayerList().getPlayers())
            if (o != p) o.sendSystemMessage(Component.translatable("archivist.relicforge.kernel.sent_other", who));
        RelicForge.LOGGER.info("Archivist finale: {} sent a Hegemon Kernel upstairs; the prelude begins", who);
    }

    /** The inventory slot of a Hegemon Kernel {@code p} carries, or -1. */
    private static int kernel(ServerPlayer p) {
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack st = p.getInventory().getItem(i);
            if (st.is(ModItems.HEGEMON_KERNEL.get())) return i;
        }
        return -1;
    }

    /**
     * An Under-Archivist let go in the prelude leaves a torn page of an entry already surfaced (design 3.3), or
     * nothing. Once the Archivist is cured, a page of what it remembers of the Climb (Journal 13 to 17, otherwise only in
     * the Fallen Ladders' chests), so the rite's lore never hangs on finding a ruin.
     */
    public static ItemStack tornPage(MinecraftServer server, net.minecraft.util.RandomSource rng) {
        ArchivistState s = ArchivistState.of(server);
        if (s.stage() == Stage.CURED) return ArchivistPageItem.of(Journal.CLIMB_FIRST + rng.nextInt(Journal.LAST - Journal.CLIMB_FIRST + 1));
        int up = s.surfaced(server);
        if (s.stage() != Stage.PRELUDE || up <= 0) return ItemStack.EMPTY;
        return ArchivistPageItem.of(1 + rng.nextInt(up));
    }
}
