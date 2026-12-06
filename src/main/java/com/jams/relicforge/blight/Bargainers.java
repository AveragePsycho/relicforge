package com.jams.relicforge.blight;

import net.minecraft.world.phys.Vec3;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicContent;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.blight.BlightLoot;
import com.jams.relicforge.core.blight.ledger.BargainerStock;
import com.jams.relicforge.core.blight.ledger.Renown;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.entity.Bargainer;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.registry.ModEntities;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Set;

/**
 * When and where the Bargainer comes (rf232), and what he has for each customer. He seeks out players the Ledger has
 * heard of (Renown rank Noted or better) in the overworld now and then, when none of his kind is near them, and stays a
 * day and a half.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Bargainers {
    private Bargainers() {}

    /** How often he might come, the chance each time, and how long he stays. */
    static final int EVERY = 6000, STAYS = 36000;
    static final double CHANCE = 0.2;

    /** One customer's stock: the wares their rank opens, rolls fixed per Bargainer and customer. */
    public static MerchantOffers stock(ServerPlayer p, Bargainer b) {
        MerchantOffers out = new MerchantOffers();
        int rank = Renown.rank(Ledger.renown(p));
        long seed = b.getUUID().getMostSignificantBits() ^ p.getUUID().getLeastSignificantBits();
        int i = 0;
        for (BargainerStock.Ware w : BargainerStock.forRank(rank)) {
            ItemStack result = ware(w, new SeededRandom(seed + 31L * i++));
            if (result.isEmpty()) continue;
            out.add(new MerchantOffer(new ItemStack(ModItems.BLIGHT_ICHOR.get(), w.price()), result, w.uses(), 0, 0));
        }
        return out;
    }

    private static ItemStack ware(BargainerStock.Ware w, SeededRandom rng) {
        if (w.id().startsWith("relic:")) {
            RelicGenome g = RelicContent.generator().generate(BlightLoot.prizeRarity(w.level(), rng), rng.nextLong(), Set.of());
            int level = BlightLoot.level(w.level());
            return RelicNbt.toStack(level > 1 ? g.withLevel(level) : g);
        }
        if (w.id().startsWith("artifact:")) return BlightRewards.artifact(rng, BlightLoot.prizeRarity(w.level(), rng)).orElse(ItemStack.EMPTY);
        // Key imprints (part 5, step 5): add a risk to a Breach Key, or reroll its risks.
        if (w.id().startsWith("imprint:")) return com.jams.relicforge.blight.annex.KeyImprintItem.of(w.id().substring(8));
        var item = BuiltInRegistries.ITEM.get(new ResourceLocation(w.id()));
        return item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item, w.count());
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.getServer() == null) return;
        MinecraftServer server = event.getServer();
        ServerLevel level = server.overworld();
        if (level.getGameTime() % EVERY != 1234 % EVERY) return;
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || Renown.rank(Ledger.renown(p)) < 1 || level.getRandom().nextDouble() >= CHANCE) continue;
            if (!level.getEntitiesOfClass(Bargainer.class, new AABB(p.blockPosition()).inflate(256, 128, 256)).isEmpty()) continue;
            // P4: a far chime, as a wandering trader's, instead of a chat line explaining how to use him.
            if (come(level, p) != null) p.playNotifySound(net.minecraft.sounds.SoundEvents.WANDERING_TRADER_REAPPEARED, net.minecraft.sounds.SoundSource.NEUTRAL, 0.8f, 0.8f);
        }
    }

    /** He turns up on the surface some way off from {@code p}. */
    public static Bargainer come(ServerLevel level, ServerPlayer p) {
        var rng = level.getRandom();
        for (int tries = 0; tries < 12; tries++) {
            double a = rng.nextDouble() * Math.PI * 2, d = 20 + rng.nextDouble() * 16;
            int x = (int) Math.floor(p.getX() + Math.cos(a) * d), z = (int) Math.floor(p.getZ() + Math.sin(a) * d);
            if (!level.isLoaded(new BlockPos(x, 0, z))) continue;
            BlockPos at = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
            if (!level.getBlockState(at.below()).isFaceSturdy(level, at.below(), net.minecraft.core.Direction.UP) || !level.getFluidState(at.below()).isEmpty())
                continue;
            return place(level, at);
        }
        return null;
    }

    public static Bargainer place(ServerLevel level, BlockPos at) {
        Bargainer b = ModEntities.BARGAINER.get().create(level);
        if (b == null) return null;
        b.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360, 0);
        b.finalizeSpawn(level, level.getCurrentDifficultyAt(at), MobSpawnType.EVENT, null, null);
        b.setDespawnDelay(STAYS);
        b.setCustomName(Component.translatable("entity.relicforge.bargainer"));
        if (!level.addFreshEntity(b)) return null;
        SceneFx.play(level, SceneVerb.RISE, SceneLook.CHITIN, new Vec3(b.getX(), b.getY() + 1, b.getZ()), 0.45f, 7); // was SCULK_SOUL
        level.playSound(null, at, SoundEvents.WANDERING_TRADER_REAPPEARED, SoundSource.NEUTRAL, 1, 0.7f);
        return b;
    }
}
