package com.jams.relicforge.village;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.artifact.ArtifactNbt;
import com.jams.relicforge.core.artifact.ArtifactGenerator;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.item.RelicShardItem;
import com.jams.relicforge.registry.ModItems;
import com.jams.relicforge.registry.ModVillagers;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerTrades;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.village.VillagerTradesEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.function.Supplier;

/**
 * The village Warden's shop (rf321, Jams: "it should sell uninfluenced relic shards and other mod related materials").
 * A plain right-click still opens the Ledger (blight.Ledger); a sneaking right-click opens these trades instead. Shards
 * here carry no affinity (no creature dropped them), so they stack with each other and fuse to any element. Trading
 * levels the Warden up as any villager, which also keeps it at its job for good.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class WardenTrades {
    private WardenTrades() {}

    @SubscribeEvent
    public static void trades(VillagerTradesEvent event) {
        if (event.getType() != ModVillagers.LEDGER_WARDEN.get()) return;
        var t = event.getTrades();
        // Novice: common shards, and it takes Facsimile remains off your hands.
        t.get(1).add(sell(() -> shards(Rarity.COMMON, 2), 5, 8, 2));
        t.get(1).add(buy(ModItems.FACSIMILE_REMAINS::get, 6, 1, 16, 2));
        t.get(1).add(sell(() -> new ItemStack(ModItems.LEDGER_BOARD.get()), 8, 4, 2));
        // Sundries (design v2.1): a Common one, rolled fresh each restock; an Uncommon one at Apprentice.
        t.get(1).add(sundry(Rarity.COMMON, 6, 3, 2));
        // Apprentice: uncommon shards, forge flux, and Ichor taken as pay.
        t.get(2).add(sell(() -> shards(Rarity.UNCOMMON, 1), 8, 6, 5));
        t.get(2).add(sell(() -> new ItemStack(ModItems.FORGE_FLUX.get(), 4), 5, 12, 5));
        t.get(2).add(buy(ModItems.BLIGHT_ICHOR::get, 4, 1, 16, 5));
        t.get(2).add(sundry(Rarity.UNCOMMON, 12, 2, 5));
        // Journeyman: rare shards (emeralds alone never buy one: rf396, they take Ichor too) and Facsimile plate.
        t.get(3).add(sellFor(() -> shards(Rarity.RARE, 1), 20, () -> new ItemStack(ModItems.BLIGHT_ICHOR.get(), 4), 4, 10));
        t.get(3).add(sell(() -> new ItemStack(ModItems.FACSIMILE_PLATE.get(), 3), 7, 12, 10));
        // Expert: the Mutant's parts, and rare shards for Ichor.
        t.get(4).add(sell(() -> new ItemStack(ModItems.MUTANT_CARAPACE.get()), 24, 4, 15));
        t.get(4).add(sellFor(() -> shards(Rarity.RARE, 2), 24, () -> new ItemStack(ModItems.BLIGHT_ICHOR.get(), 8), 3, 15));
        // Master: the heart, rarely.
        t.get(5).add(sell(() -> new ItemStack(ModItems.MUTANT_HEART.get()), 32, 2, 30));
        // rf322 (Jams's U6): a Staff Key, one at a time, rolled fresh each time the Warden restocks its shelf.
        t.get(5).add((trader, random) -> RelicContent.artifactGenerator().generate(random.nextLong(),
                        ArtifactGenerator.Request.of(Rarity.RARE, ArtifactGenerator.Source.FORGE).kind(ArtifactKind.KEY))
                .map(g -> new MerchantOffer(new ItemStack(Items.EMERALD, 40), new ItemStack(ModItems.BLIGHT_ICHOR.get(), 12),
                        ArtifactNbt.toStack(g), 1, 30, 0.05f))
                .orElse(null));
    }

    /** Uninfluenced shards: a rarity and no affinity. */
    public static ItemStack shards(Rarity rarity, int count) {
        return RelicShardItem.create(rarity, java.util.Set.of(), count);
    }

    private static VillagerTrades.ItemListing sundry(Rarity rank, int emeralds, int uses, int xp) {
        return (trader, random) -> new MerchantOffer(new ItemStack(Items.EMERALD, emeralds), com.jams.relicforge.sundry.SundryNbt.toStack(
                com.jams.relicforge.sundry.Sundries.found(rank, random.nextLong(), java.util.Set.of(), com.jams.relicforge.core.artifact.Quality.PLAIN, "")),
                uses, xp, 0.05f);
    }

    private static VillagerTrades.ItemListing sell(Supplier<ItemStack> what, int emeralds, int uses, int xp) {
        return (trader, random) -> new MerchantOffer(new ItemStack(Items.EMERALD, emeralds), what.get(), uses, xp, 0.05f);
    }

    private static VillagerTrades.ItemListing sellFor(Supplier<ItemStack> what, int emeralds, Supplier<ItemStack> also, int uses, int xp) {
        return (trader, random) -> new MerchantOffer(new ItemStack(Items.EMERALD, emeralds), also.get(), what.get(), uses, xp, 0.05f);
    }

    private static VillagerTrades.ItemListing buy(Supplier<? extends net.minecraft.world.level.ItemLike> what, int count, int emeralds, int uses, int xp) {
        return (trader, random) -> new MerchantOffer(new ItemStack(what.get(), count), new ItemStack(Items.EMERALD, emeralds), uses, xp, 0.05f);
    }

    /** Sneaking: the shop, before the Ledger's handler (which opens the book) sees the click. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onInteract(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getTarget() instanceof Villager v) || v.getVillagerData().getProfession() != ModVillagers.LEDGER_WARDEN.get()
                || v.isBaby() || !event.getEntity().isShiftKeyDown()) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide));
        if (!(event.getEntity() instanceof ServerPlayer p) || event.getHand() != InteractionHand.MAIN_HAND) return;
        if (v.isTrading() || v.isSleeping()) return;
        if (v.getOffers().isEmpty()) {
            p.displayClientMessage(Component.translatable("message.relicforge.warden.no_trades"), true);
            return;
        }
        stockShards(p, v);
        v.setTradingPlayer(p);
        v.openTradingScreen(p, v.getDisplayName(), v.getVillagerData().getLevel());
    }

    // --- shard stock (rf396) --------------------------------------------------------------------------------

    /*
     * A Warden restocks like any villager, so an emerald farm and a hall of Wardens would buy shards without end (and the
     * fusion ladder past them, around the chunk budget). Shard offers instead keep a stock per player across every Warden:
     * each offer's uses are what that player may buy of it in SHARD_DAYS, and it refills only when the window passes.
     * Every way into the shop runs through onInteract, so the offer is set to the player's stock as the screen opens.
     */
    /** How long a player's shard stock takes to refill, in game days. */
    public static final int SHARD_DAYS = 3;
    private static final long SHARD_WINDOW = SHARD_DAYS * 24000L;
    /** Kept under the player's persisted data so dying doesn't refill it: {offer key: {"Bought", "Since"}}. */
    private static final String STOCK = "relicforge_warden_shards";

    /** The same offer on every Warden shares a key: what it sells and what it costs. */
    private static String key(MerchantOffer o) {
        return RelicShardItem.rarity(o.getResult()).map(r -> r.id()).orElse("?") + "x" + o.getResult().getCount()
                + "/" + net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(o.getBaseCostA().getItem())
                + "/" + (o.getCostB().isEmpty() ? "" : net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(o.getCostB().getItem()));
    }

    private static boolean shardOffer(MerchantOffer o) {
        return RelicShardItem.rarity(o.getResult()).isPresent();
    }

    private static net.minecraft.nbt.CompoundTag stock(ServerPlayer p) {
        var persisted = p.getPersistentData().getCompound(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG);
        var stock = persisted.getCompound(STOCK);
        persisted.put(STOCK, stock);
        p.getPersistentData().put(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG, persisted);
        return stock;
    }

    /** How many of an offer the player has bought in the current window (0 once it has passed). */
    private static int bought(ServerPlayer p, String key) {
        var e = stock(p).getCompound(key);
        long now = p.server.overworld().getGameTime();
        return now - e.getLong("Since") >= SHARD_WINDOW ? 0 : e.getInt("Bought");
    }

    /** Sets each shard offer's uses to what this player has already bought of it this window. */
    static void stockShards(ServerPlayer p, Villager v) {
        for (MerchantOffer o : v.getOffers()) {
            if (!shardOffer(o)) continue;
            int used = Math.min(o.getMaxUses(), bought(p, key(o)));
            o.resetUses();
            for (int i = 0; i < used; i++) o.increaseUses();
        }
    }

    /** Counts a shard purchase against the player's stock. */
    @SubscribeEvent
    public static void onTrade(net.minecraftforge.event.entity.player.TradeWithVillagerEvent event) {
        // Bought from it (not sold to it: an offer that pays out emeralds is the Warden buying your remains).
        if (event.getEntity() instanceof ServerPlayer buyer && event.getAbstractVillager() instanceof Villager w
                && w.getVillagerData().getProfession() == ModVillagers.LEDGER_WARDEN.get()
                && !event.getMerchantOffer().getResult().is(net.minecraft.world.item.Items.EMERALD))
            com.jams.relicforge.advancement.CodeAdvancements.award(buyer, "personnel/warden_shop");
        if (!(event.getEntity() instanceof ServerPlayer p) || !(event.getAbstractVillager() instanceof Villager v)
                || v.getVillagerData().getProfession() != ModVillagers.LEDGER_WARDEN.get() || !shardOffer(event.getMerchantOffer())) return;
        String key = key(event.getMerchantOffer());
        int n = bought(p, key);
        var stock = stock(p);
        var e = stock.getCompound(key);
        if (n == 0) e.putLong("Since", p.server.overworld().getGameTime());
        e.putInt("Bought", n + 1);
        stock.put(key, e);
    }
}
