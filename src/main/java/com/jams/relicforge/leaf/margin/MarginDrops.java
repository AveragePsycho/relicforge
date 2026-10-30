package com.jams.relicforge.leaf.margin;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.core.leaf.ascend.Ascends;
import com.jams.relicforge.core.leaf.margin.Inkstone;
import com.jams.relicforge.core.leaf.margin.MarginContent;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.registry.ModItems;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.items.ItemHandlerHelper;

import java.util.ArrayList;
import java.util.List;

/**
 * Where Inkstones, Quires and Erasure Slips come from (New Leaf step 6): only ever for players who have turned a page,
 * straight into their pack with a chime. A relic-bearer killed now and then; every Department Head, Hold Sovereign and
 * Hegemon (and any other boss) for each page turner who saw it fall, better the bigger the boss.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class MarginDrops {
    private MarginDrops() {}

    /** A relic-bearer's chances, for its killer. */
    static final double ELITE_STONE = 0.04, ELITE_SLIP = 0.02, ELITE_QUIRE = 0.015;
    /** A boss's: a stone each, a slip each, and a Quire half the time. */
    static final double BOSS_QUIRE = 0.5;
    /** How often a stone of Rare or better comes named. */
    static final double NAMED = 0.15;
    static final double SAW_IT = 48;

    static boolean turned(ServerPlayer p) {
        return SpatialCore.get(p).map(core -> core.stats().leaf().leaves() > 0).orElse(false);
    }

    static List<String> rubrics() {
        List<String> out = new ArrayList<>();
        for (String[] s : MarginContent.RUBRICS) out.addAll(List.of(s));
        return out;
    }

    /** A stone as it drops at {@code lift} (0 a relic-bearer, 1 a Head or Sovereign, 2 a Hegemon or worse). */
    public static Inkstone stone(int lift, SeededRandom rng) {
        return Inkstone.roll(Inkstone.rollRank(lift, rng), NAMED, new ArrayList<>(new java.util.TreeSet<>(Ascends.BORROWABLE)), rubrics(), rng);
    }

    static void give(ServerPlayer p, ItemStack stack) {
        ItemHandlerHelper.giveItemToPlayer(p, stack);
        p.level().playSound(null, p.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1f, 0.6f);
        p.level().playSound(null, p.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.8f, 0.8f);
    }

    static int lift(LivingEntity dead) {
        if (dead instanceof com.jams.relicforge.entity.BlightHegemon || dead.getType().is(net.minecraftforge.common.Tags.EntityTypes.BOSSES)) return 2;
        return 1;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void died(LivingDeathEvent event) {
        LivingEntity dead = event.getEntity();
        if (event.isCanceled() || dead instanceof ServerPlayer || !(dead.level() instanceof ServerLevel level)) return;
        SeededRandom rng = new SeededRandom(level.getRandom().nextLong());
        if (EffectPrimitives.boss(dead)) {
            int lift = lift(dead);
            for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, dead.getBoundingBox().inflate(SAW_IT), x -> x.isAlive() && turned(x))) {
                give(p, InkstoneItem.of(stone(lift, rng)));
                give(p, new ItemStack(ModItems.ERASURE_SLIP.get()));
                if (rng.chance(BOSS_QUIRE)) Quires.drop(p, lift, rng);
            }
            return;
        }
        if (!com.jams.relicforge.bearer.RelicBearer.get(dead).map(com.jams.relicforge.bearer.RelicBearer::elite).orElse(false)) return;
        if (!(event.getSource().getEntity() instanceof ServerPlayer k) || !turned(k)) return;
        if (rng.chance(ELITE_STONE)) give(k, InkstoneItem.of(stone(0, rng)));
        if (rng.chance(ELITE_SLIP)) give(k, new ItemStack(ModItems.ERASURE_SLIP.get()));
        if (rng.chance(ELITE_QUIRE)) Quires.drop(k, 0, rng);
    }
}
