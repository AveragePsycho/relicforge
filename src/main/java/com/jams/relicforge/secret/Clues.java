package com.jams.relicforge.secret;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.backrooms.BackroomsLevels;
import com.jams.relicforge.core.secret.Carrier;
import com.jams.relicforge.core.secret.SealRules;
import com.jams.relicforge.core.secret.SecretWeb;
import com.jams.relicforge.item.TornPageItem;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Where the world's clues are (secrets step 6). Lazily, near where players go: every so often each player in the
 * Backrooms (or on the Research Floor, or an Off-Plan floor) may have one clue not yet set anywhere set somewhere down a
 * hall from them, a notice on a wall or a bell on a floor, once its seal (if it's behind one) is open. It stays there, saved,
 * for the season. Torn Pages turn up in chests instead ({@link #page}). Nothing points at either.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Clues extends SavedData {
    /** Ticks between placing passes; most clues set in one pass; how far down a hall a clue lands. */
    static final int EVERY = 600, PER_PASS = 3, NEAR = 10, FAR = 32;
    /** Odds a chest has a clue page: in the Backrooms, elsewhere. */
    static final double PAGE_BACKROOMS = 0.15, PAGE_ELSEWHERE = 0.04;

    /** Where each set clue is (by clue id). */
    final Map<Integer, Spot> spots = new HashMap<>();
    /** The season they were set for. */
    int roll;

    record Spot(ResourceLocation dim, BlockPos pos) {}

    public static Clues of(MinecraftServer server) {
        Clues d = server.overworld().getDataStorage().computeIfAbsent(Clues::load, Clues::new, "relicforge_clues");
        int roll = WorldSecrets.of(server).roll();
        if (d.roll != roll) {
            d.roll = roll;
            d.spots.clear();
            d.setDirty();
        }
        return d;
    }

    /** Season turn: the old clues stay where they are as keepsakes; the new secret's go somewhere new. */
    public static void seasonReset(MinecraftServer server) {
        Clues d = of(server);
        d.spots.clear();
        d.setDirty();
    }

    /** The level a clue's home names, or whether a level will do for a clue with none. */
    static boolean fits(ServerLevel level, @Nullable String home) {
        if (level.dimension() == ResearchFloor.LEVEL) return SealRules.RESEARCH_FLOOR.equals(home);
        if (level.dimension() == OffPlan.level()) return SealRules.OFF_PLAN.equals(home);
        BackroomsLevels.Def d = BackroomsLevels.of(level);
        if (d == null) return false;
        return home == null || home.equals(d.id());
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % EVERY != 17 || WorldSecrets.off(server)) return;
        pass(server, false);
    }

    /** One placing pass; with {@code eager}, one clue for every player who can take one (the admin command). */
    public static int pass(MinecraftServer server, boolean eager) {
        SecretWeb w = WorldSecrets.web(server);
        Set<Integer> open = WorldSecrets.openSeals(server);
        Clues d = of(server);
        RandomSource rng = server.overworld().getRandom();
        int set = 0;
        List<ServerPlayer> players = new ArrayList<>(server.getPlayerList().getPlayers());
        java.util.Collections.shuffle(players, new java.util.Random(rng.nextLong()));
        for (ServerPlayer p : players) {
            if (set >= PER_PASS && !eager) break;
            if (p.isSpectator() || !(p.level() instanceof ServerLevel level)) continue;
            if (!eager && !rng.nextBoolean()) continue;   // not every pass, not every player
            d.check(level);
            List<SecretWeb.Clue> want = new ArrayList<>();
            for (SecretWeb.Clue c : w.clues) {
                if (!SealRules.placed(c) || d.spots.containsKey(c.id()) || !SealRules.reachable(w, c, open)) continue;
                if (fits(level, SealRules.home(w, c))) want.add(c);
            }
            if (want.isEmpty()) continue;
            SecretWeb.Clue c = want.get(rng.nextInt(want.size()));
            boolean bell = SealRules.inGame(c.carrier()) == Carrier.SOUND;
            BlockPos at = bell ? floorSpot(level, p, rng) : wallSpot(level, p, rng);
            if (at == null) continue;
            if (!bell) {
                Direction facing = facing(level, at);
                if (facing == null) continue;
                level.setBlock(at, ModBlocks.HOUSE_NOTICE.get().defaultBlockState().setValue(ClueBlock.FACING, facing), Block.UPDATE_ALL);
            } else {
                level.setBlock(at, ModBlocks.HOUSE_BELL.get().defaultBlockState()
                        .setValue(ClueBlock.FACING, Direction.Plane.HORIZONTAL.getRandomDirection(rng)), Block.UPDATE_ALL);
            }
            if (!(level.getBlockEntity(at) instanceof ClueBlockEntity be)) continue;
            be.set(c.id(), WorldSecrets.of(server).roll(), w.glyphs(c));
            level.sendBlockUpdated(at, level.getBlockState(at), level.getBlockState(at), Block.UPDATE_CLIENTS);
            d.spots.put(c.id(), new Spot(level.dimension().location(), at.immutable()));
            d.setDirty();
            set++;
        }
        return set;
    }

    /** A set clue gone (a Backrooms region regrown over it, a wall knocked out from under it) is free to go again. */
    void check(ServerLevel level) {
        ResourceLocation dim = level.dimension().location();
        var it = spots.entrySet().iterator();
        while (it.hasNext()) {
            Spot s = it.next().getValue();
            if (!s.dim().equals(dim) || !level.isLoaded(s.pos())) continue;
            if (!(level.getBlockState(s.pos()).getBlock() instanceof ClueBlock)) {
                it.remove();
                setDirty();
            }
        }
    }

    /** Air at about eye height down a hall from {@code p}, against a wall. */
    @Nullable
    static BlockPos wallSpot(ServerLevel level, ServerPlayer p, RandomSource rng) {
        for (int t = 0; t < 32; t++) {
            BlockPos at = near(p, rng).above(1);
            if (!level.isLoaded(at) || !level.getBlockState(at).isAir()) continue;
            // Standing height below it: a floor one block down from the plate's foot.
            if (level.getBlockState(at.below()).isAir() && level.getBlockState(at.below(2)).isFaceSturdy(level, at.below(2), Direction.UP)
                    && facing(level, at) != null) return at;
        }
        return null;
    }

    /** Open floor down a hall from {@code p}, room to stand above it. */
    @Nullable
    static BlockPos floorSpot(ServerLevel level, ServerPlayer p, RandomSource rng) {
        for (int t = 0; t < 32; t++) {
            BlockPos at = near(p, rng);
            if (!level.isLoaded(at)) continue;
            for (int dy = 2; dy >= -3; dy--) {
                BlockPos q = at.above(dy);
                if (level.getBlockState(q).isAir() && level.getBlockState(q.above()).isAir()
                        && level.getBlockState(q.below()).isFaceSturdy(level, q.below(), Direction.UP)) return q;
            }
        }
        return null;
    }

    static BlockPos near(ServerPlayer p, RandomSource rng) {
        double a = rng.nextDouble() * Math.PI * 2, r = NEAR + rng.nextDouble() * (FAR - NEAR);
        return BlockPos.containing(p.getX() + Math.cos(a) * r, p.getY(), p.getZ() + Math.sin(a) * r);
    }

    /** Which way a plate at {@code at} faces: out of a sturdy wall beside it, or null. */
    @Nullable
    static Direction facing(ServerLevel level, BlockPos at) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos wall = at.relative(d);
            BlockState s = level.getBlockState(wall);
            if (s.isFaceSturdy(level, wall, d.getOpposite()) && level.getBlockState(at.relative(d.getOpposite())).isAir())
                return d.getOpposite();
        }
        return null;
    }

    // --- Torn Pages ----------------------------------------------------------------------------------

    /**
     * A chest being filled at {@code level}: now and then, a Torn Page carrying a clue (one not behind a shut seal). Null
     * for none.
     */
    @Nullable
    public static ItemStack page(ServerLevel level, RandomSource rng) {
        MinecraftServer server = level.getServer();
        if (WorldSecrets.off(server)) return null;
        boolean backrooms = BackroomsLevels.is(level) || level.dimension() == ResearchFloor.LEVEL || level.dimension() == OffPlan.level();
        if (rng.nextDouble() >= (backrooms ? PAGE_BACKROOMS : PAGE_ELSEWHERE)) return null;
        SecretWeb w = WorldSecrets.web(server);
        Set<Integer> open = WorldSecrets.openSeals(server);
        List<SecretWeb.Clue> pages = new ArrayList<>();
        for (SecretWeb.Clue c : w.clues) if (!SealRules.placed(c) && SealRules.reachable(w, c, open)) pages.add(c);
        if (pages.isEmpty()) return null;
        SecretWeb.Clue c = pages.get(rng.nextInt(pages.size()));
        return TornPageItem.clue(c.id(), WorldSecrets.of(server).roll());
    }

    // --- saving --------------------------------------------------------------------------------------

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.putInt("Roll", roll);
        ListTag l = new ListTag();
        for (Map.Entry<Integer, Spot> e : spots.entrySet()) {
            CompoundTag t = new CompoundTag();
            t.putInt("Clue", e.getKey());
            t.putString("Dim", e.getValue().dim().toString());
            t.putLong("Pos", e.getValue().pos().asLong());
            l.add(t);
        }
        tag.put("Spots", l);
        return tag;
    }

    static Clues load(CompoundTag tag) {
        Clues d = new Clues();
        d.roll = tag.getInt("Roll");
        for (Tag x : tag.getList("Spots", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) x;
            ResourceLocation dim = ResourceLocation.tryParse(t.getString("Dim"));
            if (dim != null) d.spots.put(t.getInt("Clue"), new Spot(dim, BlockPos.of(t.getLong("Pos"))));
        }
        return d;
    }
}
