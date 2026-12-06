package com.jams.relicforge.plenum;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.interstice.NetherEndDeeds;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.item.RelicShardItem;
import com.jams.relicforge.loot.UtilityLootModifier;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Piglins and bastions (Nether/End design 3.7, step 7). A relic with a gold motif (Midas, Gold Star) dropped near piglins
 * is admired like gold: a piglin walks over, takes it, turns it over in its hand for a while, and throws back a
 * bastion-tier roll (a shard or a utility artifact). The relic is gone. And a bastion's treasure chest keeps a Hoard:
 * one relic for each player the first time they open it, leaning to gold and greed, so a late joiner opening a looted
 * chest still finds theirs.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Piglins {
    private Piglins() {}

    /** Motifs that make a relic gold to a piglin. */
    public static final Set<String> GOLD = Set.of("midas", "gold_star");
    /** What a Hoard leans to: the gold motifs, and greed (payloads that pay out). */
    public static final Set<String> GREED = Set.of("midas", "gold_star", "fortunes_favour", "gift_wrap");
    /** How near a piglin notices a gold relic on the ground, and takes it. */
    static final double NOTICE = 8, TAKE = 1.6;
    /** How long a piglin admires a relic (ticks), as long as it would a gold ingot. */
    static final int ADMIRE = 120;
    /** Hoard relics are at least Rare, now and then Fabled. */
    static final double HOARD_FABLED = 0.25;
    /** Tries at a Hoard relic with a greed entry before taking whatever came. */
    static final int HOARD_TRIES = 6;
    /** In a relic held by an admiring piglin: whose it was. */
    static final String MARK = "RelicforgeBarter";

    /** Piglins admiring a relic now: who dropped it, and when they're done. Not saved (a relic left in hand is dropped). */
    private record Admiring(UUID by, long until, net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> level) {}

    private static final Map<UUID, Admiring> ADMIRING = new HashMap<>();

    /** Whether a relic is gold to a piglin. */
    public static boolean gold(RelicGenome g) {
        for (String m : g.motifs()) if (GOLD.contains(m)) return true;
        for (String m : g.payloads()) if (GOLD.contains(m)) return true;
        return false;
    }

    // ---- bartering ----------------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level) || level.getGameTime() % 10 != 3) return;
        long now = level.getGameTime();
        // Done admiring: the relic goes, the barter comes back.
        for (Iterator<Map.Entry<UUID, Admiring>> it = ADMIRING.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Admiring> e = it.next();
            if (e.getValue().level() != level.dimension()) continue; // audit 2026-11-04 finding 12: each level its own piglins
            if (!(level.getEntity(e.getKey()) instanceof Piglin pig)) {
                if (now > e.getValue().until() + 6000) it.remove(); // unloaded long since: onJoin clears its hand
                continue;
            }
            if (now < e.getValue().until()) continue;
            it.remove();
            pig.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
            pig.getBrain().eraseMemory(MemoryModuleType.ADMIRING_ITEM);
            ServerPlayer by = level.getServer().getPlayerList().getPlayer(e.getValue().by());
            Vec3 to = by != null && by.level() == level && by.distanceTo(pig) < 24 ? by.position() : pig.position().add(pig.getLookAngle());
            BehaviorUtils.throwItem(pig, barter(level), to.add(0, 1, 0));
            level.playSound(null, pig.blockPosition(), SoundEvents.PIGLIN_CELEBRATE, SoundSource.NEUTRAL, 1f, 1f);
            if (by != null) NetherEndDeeds.award(by, "plenum/barter");
        }
        if (level.players().isEmpty()) return;
        // Gold relics on the ground near piglins.
        for (ServerPlayer p : level.players()) {
            AABB round = p.getBoundingBox().inflate(32);
            for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, round, i -> i.isAlive() && goldRelic(i.getItem()))) {
                Piglin best = null;
                double bd = NOTICE * NOTICE;
                for (Piglin pig : level.getEntitiesOfClass(Piglin.class, item.getBoundingBox().inflate(NOTICE), Piglins::free)) {
                    double d = pig.distanceToSqr(item);
                    if (d < bd) {
                        bd = d;
                        best = pig;
                    }
                }
                if (best == null) continue;
                if (bd <= TAKE * TAKE) take(level, best, item, now);
                else best.getNavigation().moveTo(item, 1.0);
            }
        }
    }

    private static boolean goldRelic(ItemStack s) {
        return s.getCount() == 1 && RelicNbt.fromStack(s).map(Piglins::gold).orElse(false);
    }

    /** A piglin free to admire: grown, calm, its offhand empty, not already admiring. */
    private static boolean free(Piglin pig) {
        return pig.isAlive() && !pig.isBaby() && pig.getOffhandItem().isEmpty() && !ADMIRING.containsKey(pig.getUUID())
                && pig.getBrain().getMemory(MemoryModuleType.ANGRY_AT).isEmpty()
                && pig.getBrain().getMemory(MemoryModuleType.ADMIRING_ITEM).isEmpty();
    }

    private static void take(ServerLevel level, Piglin pig, ItemEntity item, long now) {
        ItemStack relic = item.getItem().copy();
        UUID by = item.getOwner() != null ? item.getOwner().getUUID() : null;
        relic.getOrCreateTag().putBoolean(MARK, true);
        item.discard();
        pig.getNavigation().stop();
        pig.setItemSlot(EquipmentSlot.OFFHAND, relic);
        pig.setGuaranteedDrop(EquipmentSlot.OFFHAND);
        pig.getBrain().setMemoryWithExpiry(MemoryModuleType.ADMIRING_ITEM, true, ADMIRE + 40);
        pig.swing(InteractionHand.OFF_HAND);
        level.playSound(null, pig.blockPosition(), SoundEvents.PIGLIN_ADMIRING_ITEM, SoundSource.NEUTRAL, 1f, 1f);
        ADMIRING.put(pig.getUUID(), new Admiring(by == null ? new UUID(0, 0) : by, now + ADMIRE, level.dimension()));
    }

    /** A bastion-tier roll: half the time a shard (Uncommon, now and then Rare), else a utility artifact. */
    static ItemStack barter(ServerLevel level) {
        var rng = level.getRandom();
        if (rng.nextBoolean()) {
            return RelicShardItem.create(rng.nextDouble() < 0.3 ? Rarity.RARE : Rarity.UNCOMMON, GREED, 1);
        }
        String kind = List.of("key", "lantern", "compass", "rebreather").get(rng.nextInt(4));
        return UtilityLootModifier.chestPiece(kind, rng).orElseGet(() -> RelicShardItem.create(Rarity.UNCOMMON, GREED, 1));
    }

    /** An admiring piglin killed: the relic was spent the moment it took it; nothing of it drops. */
    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof Piglin pig && ADMIRING.remove(pig.getUUID()) != null) {
            pig.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        }
    }

    /** One loaded back mid-admire (the server stopped): the relic was spent; its hand is cleared before vanilla keeps it. */
    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof Piglin pig)) return;
        ItemStack off = pig.getOffhandItem();
        if (!ADMIRING.containsKey(pig.getUUID()) && off.hasTag() && off.getTag().getBoolean(MARK)) {
            pig.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
            pig.getBrain().eraseMemory(MemoryModuleType.ADMIRING_ITEM);
        }
    }

    // ---- the Hoard ----------------------------------------------------------------------------------------------------

    /** The bastion treasure tables a Hoard sits in. */
    public static boolean hoardTable(String table) {
        return table.equals("minecraft:chests/bastion_treasure");
    }

    /** A Hoard relic: Rare (now and then Fabled), leaning to gold and greed. */
    public static ItemStack hoardRelic(long seed) {
        SeededRandom rng = new SeededRandom(seed);
        Rarity r = rng.nextDouble() < HOARD_FABLED ? Rarity.FABLED : Rarity.RARE;
        RelicGenome got = null;
        for (int k = 0; k < HOARD_TRIES; k++) {
            got = RelicContent.generator().generate(r, rng.nextLong(), GREED);
            if (greedy(got)) break;
        }
        return RelicNbt.toStack(got);
    }

    private static boolean greedy(RelicGenome g) {
        for (String m : g.motifs()) if (GREED.contains(m)) return true;
        for (String m : g.payloads()) if (GREED.contains(m)) return true;
        return false;
    }

    /** The chest at {@code pos} rolled its bastion treasure for {@code p}: their Hoard is in it. */
    public static ItemStack rolled(ServerLevel level, BlockPos pos, ServerPlayer p) {
        Hoards.of(level).took(pos, p.getUUID());
        NetherEndDeeds.award(p, "plenum/hoard");
        return hoardRelic(level.getRandom().nextLong());
    }

    /** Someone opens a Hoard's chest it already rolled for someone else: theirs comes out of it, once. */
    @SubscribeEvent
    public static void onUse(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !(p.level() instanceof ServerLevel level) || p.isSpectator()) return;
        if (level.dimension() != Level.NETHER) return;
        BlockPos pos = event.getPos();
        Hoards h = Hoards.of(level);
        if (!h.known(pos) || h.has(pos, p.getUUID())) return;
        BlockEntity be = level.getBlockEntity(pos);
        if (!(be instanceof RandomizableContainerBlockEntity)) return;
        h.took(pos, p.getUUID());
        ItemStack relic = hoardRelic(level.getRandom().nextLong());
        if (!p.getInventory().add(relic)) p.drop(relic, false);
        level.playSound(null, pos, SoundEvents.ARMOR_EQUIP_GOLD, SoundSource.BLOCKS, 1f, 0.8f);
        SceneFx.play(level, SceneVerb.FLICKER, SceneLook.PIPE_HEAT, new Vec3(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5), 0.45f, 4); // was WAX_OFF
        NetherEndDeeds.award(p, "plenum/hoard");
    }

    /** The Hoards in a level's bastions: which chests have one, and who has taken theirs. */
    static final class Hoards extends SavedData {
        static final String NAME = "relicforge_hoards";
        private final Map<Long, Set<UUID>> took = new HashMap<>();

        static Hoards of(ServerLevel level) {
            return level.getDataStorage().computeIfAbsent(Hoards::load, Hoards::new, NAME);
        }

        boolean known(BlockPos pos) {
            return took.containsKey(pos.asLong());
        }

        boolean has(BlockPos pos, UUID who) {
            Set<UUID> s = took.get(pos.asLong());
            return s != null && s.contains(who);
        }

        void took(BlockPos pos, UUID who) {
            if (took.computeIfAbsent(pos.asLong(), k -> new HashSet<>()).add(who)) setDirty();
        }

        @Override
        public CompoundTag save(CompoundTag tag) {
            ListTag l = new ListTag();
            for (Map.Entry<Long, Set<UUID>> e : took.entrySet()) {
                for (UUID u : e.getValue()) {
                    CompoundTag t = new CompoundTag();
                    t.putLong("Pos", e.getKey());
                    t.putUUID("Who", u);
                    l.add(t);
                }
            }
            tag.put("Took", l);
            return tag;
        }

        static Hoards load(CompoundTag tag) {
            Hoards h = new Hoards();
            for (Tag t : tag.getList("Took", Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) t;
                h.took.computeIfAbsent(c.getLong("Pos"), k -> new HashSet<>()).add(c.getUUID("Who"));
            }
            return h;
        }
    }

    /** Admirers a stopping server leaves behind. */
    @SubscribeEvent
    public static void onStopping(net.minecraftforge.event.server.ServerStoppingEvent event) {
        ADMIRING.clear();
    }
}
