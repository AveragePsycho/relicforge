package com.jams.relicforge.client.pocket;

import com.jams.relicforge.core.pocket.PocketFacets;
import com.jams.relicforge.network.PickerOpenPacket;
import com.jams.relicforge.network.PocketContentsPacket;
import com.jams.relicforge.pocket.Drawer;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.world.item.ItemStack;

/** The Pocket as the open screen last heard it from the server. */
public final class ClientPocket {
    private ClientPocket() {}

    /** One pile on the client: its item, how many, Kept, its drawer, and what search can match in it. */
    public record Pile(ItemStack stack, long count, boolean kept, Drawer drawer, PocketFacets facets) {}

    private static List<Pile> piles = List.of();
    private static long capacity = 1000, total;
    private static int tier, autoStow;
    private static Set<String> remembered = Set.of();
    private static int version;

    public static void apply(PocketContentsPacket msg) {
        List<Pile> out = new ArrayList<>(msg.piles().size());
        for (PickerOpenPacket.Entry e : msg.piles()) {
            out.add(new Pile(e.stack(), e.count(), e.kept(), Drawer.of(e.stack()), Facets.of(e.stack(), e.kept())));
        }
        piles = out;
        capacity = msg.capacity();
        total = msg.total();
        tier = msg.tier();
        autoStow = msg.autoStow();
        remembered = Set.copyOf(msg.remembered());
        version++;
    }

    public static List<Pile> piles() {
        return piles;
    }

    public static long capacity() {
        return capacity;
    }

    public static long total() {
        return total;
    }

    public static int tier() {
        return tier;
    }

    public static boolean stows(Drawer d) {
        return (autoStow >> d.ordinal() & 1) != 0;
    }

    public static boolean remembers(String station) {
        return remembered.contains(station);
    }

    /** Goes up by one with every update, so the screen knows to refilter. */
    public static int version() {
        return version;
    }
}
