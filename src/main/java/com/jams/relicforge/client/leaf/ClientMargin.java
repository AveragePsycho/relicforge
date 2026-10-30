package com.jams.relicforge.client.leaf;

import com.jams.relicforge.core.leaf.margin.MarginBook;
import com.jams.relicforge.core.leaf.margin.MarginView;
import com.jams.relicforge.network.MarginOpenPacket;
import com.jams.relicforge.stats.PlayerStats;
import net.minecraft.client.Minecraft;

/** The client's side of the Margin: its screen when the server sends the book, or the open one refreshed. */
public final class ClientMargin {
    private ClientMargin() {}

    public static void open(MarginOpenPacket msg) {
        Minecraft mc = Minecraft.getInstance();
        MarginBook book = new MarginBook();
        PlayerStats.loadMargin(book, msg.book());
        var ascend = new com.jams.relicforge.core.leaf.ascend.AscendBook();
        PlayerStats.loadAscend(ascend, msg.ascend());
        book.extraKeystones(com.jams.relicforge.core.leaf.ascend.Ascends.extraKeystones(com.jams.relicforge.core.leaf.Path.byId(msg.path()), ascend));
        MarginView.Data data = new MarginView.Data(book, msg.level(), msg.pages(), msg.inks(), msg.atBoard(), msg.freeErase(), msg.slips(),
                ascend, msg.path(), msg.stones());
        if (mc.screen instanceof MarginScreen s) s.update(data);
        else if (msg.open()) mc.setScreen(new MarginScreen(data, msg.at(), msg.source(), mc.screen));
    }
}
