package com.jams.relicforge.client.blight;

import com.jams.relicforge.blight.LedgerData;
import com.jams.relicforge.core.blight.ledger.Contract;
import com.jams.relicforge.network.LedgerHudPacket;
import com.jams.relicforge.network.LedgerOpenPacket;
import net.minecraft.client.Minecraft;

/** The client's side of the Ledger (rf228): the book when the server sends it, and the tracked contract's HUD line. */
public final class ClientLedger {
    private ClientLedger() {}

    /** The tracked contract (null: none), and its target's name. */
    static Contract tracked;
    static String trackedName;

    /** The carriers pass: a line in the margin in a second hand (House Script glyphs), or empty. */
    static int[] margin = new int[0];

    public static void book(LedgerOpenPacket msg) {
        Minecraft mc = Minecraft.getInstance();
        if (msg.open()) margin = msg.book().getIntArray("Margin");
        var book = LedgerData.book(msg.book());
        var data = book.withResearch(com.jams.relicforge.client.research.ClientResearch.words(book.research()));
        if (mc.screen instanceof LedgerScreen s) s.update(data);
        else if (msg.open()) mc.setScreen(new LedgerScreen(data));
    }

    public static void hud(LedgerHudPacket msg) {
        tracked = msg.contract().isEmpty() ? null : LedgerData.contract(msg.contract());
        trackedName = msg.contract().contains("Name") ? msg.contract().getString("Name") : null;
    }
}
