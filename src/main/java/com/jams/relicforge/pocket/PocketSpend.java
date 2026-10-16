package com.jams.relicforge.pocket;

import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.pocket.PocketPiles;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.item.RelicShardItem;
import com.jams.relicforge.menu.RelicForgeMenu;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.PickerOpenPacket;
import com.jams.relicforge.registry.ModItems;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.PacketDistributor;

/**
 * Spending from the Pocket (P7 B, P10 B): nothing leaves it unless the player chose it. A station short of something
 * opens the pile picker; a station the player told to remember picks from unkept piles on its own and says what it
 * took. Kept piles are never offered.
 */
public final class PocketSpend {
    private PocketSpend() {}

    /** Stations and other places that spend; the picker's context. */
    public static final String UPGRADE_TEMPERED = "upgrade_tempered", UPGRADE_RESONANT = "upgrade_resonant",
            FLUX = "flux", ESSENCE = "essence", HEARTH = "hearth", FUSE = "fuse";
    /** The stations a player can tell to remember (the others always ask). */
    public static final List<String> REMEMBERABLE = List.of(UPGRADE_TEMPERED, UPGRADE_RESONANT, FLUX, ESSENCE);

    public enum Cover { READY, ASKED, SHORT }

    /** What the picker is waiting on, per player, so a confirm can't spend for anything it wasn't asked for. */
    private record Request(String context, int need) {}

    private static final Map<UUID, Request> PENDING = new WeakHashMap<>();

    public static Predicate<ItemStack> fits(String context, ServerPlayer p) {
        return switch (context) {
            case UPGRADE_TEMPERED, ESSENCE -> s -> RelicShardItem.rarity(s).isPresent();
            case UPGRADE_RESONANT -> s -> RelicShardItem.rarity(s).filter(r -> r.atLeast(Rarity.RARE)).isPresent();
            case FLUX -> s -> s.is(ModItems.FORGE_FLUX.get());
            case HEARTH -> s -> p.containerMenu instanceof RelicForgeMenu m && m.acceptsInput(s);
            default -> {
                if (context.startsWith(FUSE + ":")) {
                    Rarity r = rarityOf(context);
                    yield r == null ? s -> false : s -> RelicShardItem.rarity(s).filter(x -> x == r).isPresent();
                }
                yield s -> false;
            }
        };
    }

    private static Rarity rarityOf(String context) {
        try {
            return Rarity.byId(context.substring(FUSE.length() + 1));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static int count(Inventory inv, Predicate<ItemStack> fits) {
        int n = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) if (fits.test(inv.getItem(i))) n += inv.getItem(i).getCount();
        return n;
    }

    /**
     * Makes sure the inventory holds {@code need} of what {@code station} spends, before the station takes it from
     * the inventory as it always has. READY: it does now (a remembered station moved its share out of the Pocket).
     * ASKED: the picker is open; the station should stop quietly. SHORT: there isn't enough anywhere.
     */
    public static Cover cover(ServerPlayer p, String station, int need) {
        if (p.isCreative()) return Cover.READY;
        Predicate<ItemStack> fits = fits(station, p);
        int have = count(p.getInventory(), fits);
        if (have >= need) return Cover.READY;
        Pocket pocket = Pocket.get(p).orElse(null);
        int shortBy = need - have;
        if (pocket == null || pocket.spendable(fits) < shortBy) return Cover.SHORT;
        if (pocket.remembers(station)) {
            Map<PocketKey, Long> picks = pocket.autoPick(fits, shortBy, Map.of());
            if (!pocket.takeAll(picks)) return Cover.SHORT;
            int moved = give(p, pocket, picks);
            p.displayClientMessage(Component.translatable("message.relicforge.pocket.took", moved,
                    Component.translatable("pocket.relicforge.station." + station)).withStyle(ChatFormatting.LIGHT_PURPLE), true);
            return count(p.getInventory(), fits) >= need ? Cover.READY : Cover.SHORT;
        }
        ask(p, station, shortBy);
        return Cover.ASKED;
    }

    /**
     * For an optional aid (flux, an essence quench): only a remembered station reaches into the Pocket, and nothing
     * asks. True if the inventory holds {@code need} now.
     */
    public static boolean coverQuietly(ServerPlayer p, String station, int need) {
        Pocket pocket = Pocket.get(p).orElse(null);
        if (pocket == null || !pocket.remembers(station)) return count(p.getInventory(), fits(station, p)) >= need;
        return cover(p, station, need) == Cover.READY;
    }

    /** Whether a remembered station could find {@code need} in the inventory and the Pocket together. */
    public static boolean couldCover(ServerPlayer p, String station, int need) {
        Predicate<ItemStack> fits = fits(station, p);
        int have = count(p.getInventory(), fits);
        if (have >= need) return true;
        Pocket pocket = Pocket.get(p).orElse(null);
        return pocket != null && pocket.remembers(station) && pocket.spendable(fits) >= need - have;
    }

    /** Opens the pile picker for {@code context}; {@code need} below 1 means "as many as you like" (the Hearth). */
    public static void ask(ServerPlayer p, String context, int need) {
        Pocket pocket = Pocket.get(p).orElse(null);
        if (pocket == null) return;
        Predicate<ItemStack> fits = fits(context, p);
        List<PickerOpenPacket.Entry> entries = new ArrayList<>();
        for (PocketPiles.Pile<PocketKey> pile : pocket.piles().piles()) {
            if (fits.test(pile.key.view())) entries.add(new PickerOpenPacket.Entry(pile.key.view(), pile.count(), pile.kept()));
        }
        PENDING.put(p.getUUID(), new Request(context, need));
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new PickerOpenPacket(context, need,
                REMEMBERABLE.contains(context), pocket.remembers(context), entries));
    }

    /** The picker's "Use these": checks the picks against what was asked, then moves exactly those. */
    public static void confirm(ServerPlayer p, String context, List<ItemStack> keys, List<Long> counts, boolean remember) {
        Request req = PENDING.remove(p.getUUID());
        Pocket pocket = Pocket.get(p).orElse(null);
        if (req == null || pocket == null || !req.context().equals(context) || keys.size() != counts.size()) return;
        Predicate<ItemStack> fits = fits(context, p);
        Map<PocketKey, Long> picks = new LinkedHashMap<>();
        long total = 0;
        for (int i = 0; i < keys.size(); i++) {
            long n = counts.get(i);
            if (n <= 0) continue;
            if (!fits.test(keys.get(i))) return;
            picks.merge(PocketKey.of(keys.get(i)), n, Long::sum);
            total += n;
        }
        if (req.need() > 0 && total > req.need()) return;
        if (REMEMBERABLE.contains(context)) pocket.setRemembered(context, remember);
        if (total == 0 || !pocket.takeAll(picks)) return;
        if (context.startsWith(FUSE + ":")) {
            if (total != RelicGenerator.SHARDS_PER_RELIC) {
                for (Map.Entry<PocketKey, Long> e : picks.entrySet()) pocket.piles().insert(e.getKey(), e.getValue(), false);
                return;
            }
            List<ItemStack> shards = new ArrayList<>();
            picks.forEach((k, n) -> shards.add(k.stack((int) (long) n)));
            RelicShardItem.fuse(p, shards);
            return;
        }
        int moved = 0;
        if (context.equals(HEARTH) && p.containerMenu instanceof RelicForgeMenu menu) {
            for (Map.Entry<PocketKey, Long> e : picks.entrySet()) {
                PocketKey key = e.getKey();
                for (long left = e.getValue(); left > 0; ) {
                    int c = (int) Math.min(left, key.view().getMaxStackSize());
                    left -= c;
                    ItemStack rest = menu.insertInputs(key.stack(c));
                    moved += c - rest.getCount();
                    p.getInventory().add(rest);          // what the inputs can't hold goes to the inventory...
                    if (!rest.isEmpty()) pocket.piles().insert(key, rest.getCount(), false); // ...or back into its pile
                }
            }
            menu.broadcastChanges();
            pocket.markDirty();
        } else {
            moved = give(p, pocket, picks);
            p.displayClientMessage(Component.translatable("message.relicforge.pocket.ready", moved,
                    Component.translatable("pocket.relicforge.station." + context)).withStyle(ChatFormatting.LIGHT_PURPLE), true);
        }
    }

    /** Gives picked items to the inventory; whatever doesn't fit goes back into its pile. Returns how many were given. */
    private static int give(ServerPlayer p, Pocket pocket, Map<PocketKey, Long> picks) {
        int given = 0;
        for (Map.Entry<PocketKey, Long> e : picks.entrySet()) {
            long left = e.getValue();
            while (left > 0) {
                int c = (int) Math.min(left, e.getKey().view().getMaxStackSize());
                ItemStack s = e.getKey().stack(c);
                p.getInventory().add(s);
                given += c - s.getCount();
                if (!s.isEmpty()) pocket.piles().insert(e.getKey(), s.getCount(), false);
                left -= c;
            }
        }
        pocket.markDirty();
        return given;
    }
}
