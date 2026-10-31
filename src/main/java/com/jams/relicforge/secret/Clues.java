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
    /** Step 8: places that happened to players (kept across seasons). */
    List<com.jams.relicforge.core.secret.Reactions.Place> places = new ArrayList<>();
    /** Step 8, this season: clues pinned up in frames at those places (and where), clues housekeeping made loud, Facts tidied,
     *  every clue anyone has pinned, and the shared-clock tick of the last new one. */
    final Map<Integer, Spot> framed = new HashMap<>();
    final Set<Integer> loud = new java.util.HashSet<>(), tidied = new java.util.HashSet<>(), pinnedEver = new java.util.HashSet<>();
    /** The carriers pass: Facsimile clues worn on a badge by one now (freed when it dies or is gone). */
    final Set<Integer> worn = new java.util.HashSet<>();
    long lastPin;

    record Spot(ResourceLocation dim, BlockPos pos) {}

    public static Clues of(MinecraftServer server) {
        Clues d = server.overworld().getDataStorage().computeIfAbsent(Clues::load, Clues::new, "relicforge_clues");
        int roll = WorldSecrets.of(server).roll();
        if (d.roll != roll) {
            d.roll = roll;
            d.newSeason(server);
        }
        return d;
    }

    /** Season turn: the old clues stay where they are as keepsakes; the new secret's go somewhere new. */
    public static void seasonReset(MinecraftServer server) {
        of(server).newSeason(server);
    }

    void newSeason(MinecraftServer server) {
        spots.clear();
        framed.clear();
        loud.clear();
        tidied.clear();
        pinnedEver.clear();
        worn.clear();
        lastPin = WorldSecrets.clock(server).ticks;
        setDirty();
    }

    /** Step 8: whether the server has gone four shared hours with no new clue pinned. */
    static boolean stalled(MinecraftServer server) {
        return com.jams.relicforge.core.secret.Reactions.stalled(WorldSecrets.clock(server).ticks, of(server).lastPin);
    }

    /** How a clue is written now: plain (its whole line) once housekeeping made it loud or the server stalled. */
    static boolean loud(MinecraftServer server, int clue) {
        return of(server).loud.contains(clue) || stalled(server);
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
            // Step 8: out in the world, a page pinned up somewhere that happened to someone.
            if (Haunting.frame(level, p, rng, eager)) {
                set++;
                continue;
            }
            // The carriers pass: an Index label beside a specimen case in the Annex.
            if (Carriers.index(level, p, rng)) {
                set++;
                continue;
            }
            d.check(level);
            List<SecretWeb.Clue> want = new ArrayList<>();
            for (SecretWeb.Clue c : w.clues) {
                if (!SealRules.placed(c) || d.spots.containsKey(c.id()) || !SealRules.reachable(w, c, open)) continue;
                // A copy-room clue waits to be found in a copy (now and then, for a home with none, on a wall instead).
                if (c.carrier() == Carrier.MIMIC && BackroomsLevels.of(level) != null && rng.nextDouble() >= MIMIC_ELSEWHERE) continue;
                if (fits(level, SealRules.home(w, c))) want.add(c);
            }
            if (want.isEmpty()) continue;
            SecretWeb.Clue c = want.get(rng.nextInt(want.size()));
            if (set(server, d, w, level, c, p, rng, null)) set++;
        }
        return set;
    }

    /** Odds, each pass, that a MIMIC clue still waiting for a copy room goes up on a wall instead. */
    static final double MIMIC_ELSEWHERE = 0.1;

    /**
     * Sets clue {@code c} up near {@code p} on its carrier: a notice or flaps on a wall, a bell on a floor, a cut stone in
     * a wall, a stencil lamp beside a floor. {@code room} (a mimic copy's box, min and max) keeps it inside there.
     */
    static boolean set(MinecraftServer server, Clues d, SecretWeb w, ServerLevel level, SecretWeb.Clue c, ServerPlayer p,
                       RandomSource rng, @Nullable BlockPos[] room) {
        Carrier carrier = SealRules.inGame(c.carrier());
        boolean bell = carrier == Carrier.SOUND;
        BlockPos at = room != null ? inside(level, room, rng, bell) : bell ? floorSpot(level, p, rng) : wallSpot(level, p, rng);
        if (at == null) return false;
        if (bell) {
            level.setBlock(at, ModBlocks.HOUSE_BELL.get().defaultBlockState()
                    .setValue(ClueBlock.FACING, Direction.Plane.HORIZONTAL.getRandomDirection(rng)), Block.UPDATE_ALL);
        } else {
            Direction facing = facing(level, at);
            if (facing == null) return false;
            switch (carrier) {
                case PLAQUE -> level.setBlock(at, ModBlocks.HOUSE_FLAPS.get().defaultBlockState().setValue(ClueBlock.FACING, facing), Block.UPDATE_ALL);
                case LIGHT -> level.setBlock(at, ModBlocks.STENCIL_LAMP.get().defaultBlockState().setValue(ClueBlock.FACING, facing), Block.UPDATE_ALL);
                case WRIT_WALL -> {
                    // The wall block behind the spot, cut.
                    BlockPos wall = at.relative(facing.getOpposite());
                    if (level.getBlockEntity(wall) != null || !level.getBlockState(wall).isCollisionShapeFullBlock(level, wall)) return false;
                    at = wall;
                    level.setBlock(at, ModBlocks.CUT_STONE.get().defaultBlockState().setValue(ClueBlock.FACING, facing), Block.UPDATE_ALL);
                }
                default -> level.setBlock(at, ModBlocks.HOUSE_NOTICE.get().defaultBlockState().setValue(ClueBlock.FACING, facing), Block.UPDATE_ALL);
            }
        }
        if (!(level.getBlockEntity(at) instanceof ClueBlockEntity be)) return false;
        boolean louder = loud(server, c.id());
        be.set(c.id(), WorldSecrets.of(server).roll(), louder ? com.jams.relicforge.core.secret.Reactions.plain(w, c) : w.glyphs(c), louder);
        be.dress(carrier == Carrier.LIGHT ? SealRules.clueHour(w, c) : -1, CarrierItems.of(server, w, c));
        level.sendBlockUpdated(at, level.getBlockState(at), level.getBlockState(at), Block.UPDATE_CLIENTS);
        d.spots.put(c.id(), new Spot(level.dimension().location(), at.immutable()));
        d.setDirty();
        return true;
    }

    /**
     * {@code p} just walked into a copy of somewhere (a mimic room, {@code min}..{@code max}): a MIMIC clue for this level,
     * if one waits, goes up in there, the one thing theirs doesn't have.
     */
    public static void inMimic(ServerLevel level, ServerPlayer p, BlockPos min, BlockPos max) {
        MinecraftServer server = level.getServer();
        if (WorldSecrets.off(server)) return;
        SecretWeb w = WorldSecrets.web(server);
        Set<Integer> open = WorldSecrets.openSeals(server);
        Clues d = of(server);
        RandomSource rng = level.getRandom();
        for (SecretWeb.Clue c : w.clues) {
            if (c.carrier() != Carrier.MIMIC || d.spots.containsKey(c.id()) || !SealRules.reachable(w, c, open)) continue;
            if (!fits(level, SealRules.home(w, c))) continue;
            if (set(server, d, w, level, c, p, rng, new BlockPos[] {min, max})) return;
        }
    }

    /** A spot inside a box: open floor for a bell, else air at head height against a wall. */
    @Nullable
    static BlockPos inside(ServerLevel level, BlockPos[] box, RandomSource rng, boolean floor) {
        BlockPos a = box[0], b = box[1];
        for (int t = 0; t < 48; t++) {
            BlockPos at = new BlockPos(a.getX() + rng.nextInt(Math.max(1, b.getX() - a.getX() + 1)), a.getY() + rng.nextInt(Math.max(1, b.getY() - a.getY() + 1)),
                    a.getZ() + rng.nextInt(Math.max(1, b.getZ() - a.getZ() + 1)));
            if (!level.isLoaded(at) || !level.getBlockState(at).isAir()) continue;
            if (floor) {
                if (level.getBlockState(at.above()).isAir() && level.getBlockState(at.below()).isFaceSturdy(level, at.below(), Direction.UP)) return at;
            } else if (level.getBlockState(at.below()).isAir() && level.getBlockState(at.below(2)).isFaceSturdy(level, at.below(2), Direction.UP)
                    && facing(level, at) != null) return at;
        }
        return null;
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
        double odds = (backrooms ? PAGE_BACKROOMS : PAGE_ELSEWHERE) * (stalled(server) ? com.jams.relicforge.core.secret.Reactions.STALLED_PAGES : 1);
        if (rng.nextDouble() >= odds) return null;
        SecretWeb w = WorldSecrets.web(server);
        Set<Integer> open = WorldSecrets.openSeals(server);
        List<SecretWeb.Clue> pages = new ArrayList<>();
        for (SecretWeb.Clue c : w.clues) if (SealRules.paged(c) && SealRules.reachable(w, c, open)) pages.add(c);
        if (pages.isEmpty()) return null;
        // Housekeeping's loud clues come first: a Fact is never lost.
        List<SecretWeb.Clue> loudPages = new ArrayList<>();
        for (SecretWeb.Clue c : pages) if (of(server).loud.contains(c.id())) loudPages.add(c);
        if (!loudPages.isEmpty() && rng.nextBoolean()) pages = loudPages;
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
        ListTag pl = new ListTag();
        for (com.jams.relicforge.core.secret.Reactions.Place p : places) {
            CompoundTag t = new CompoundTag();
            t.putString("Dim", p.dim());
            t.putIntArray("At", new int[] {p.x(), p.y(), p.z()});
            t.putString("Kind", p.kind().name());
            t.putLong("When", p.at());
            pl.add(t);
        }
        tag.put("Places", pl);
        ListTag fl = new ListTag();
        for (Map.Entry<Integer, Spot> e : framed.entrySet()) {
            CompoundTag t = new CompoundTag();
            t.putInt("Clue", e.getKey());
            t.putString("Dim", e.getValue().dim().toString());
            t.putLong("Pos", e.getValue().pos().asLong());
            fl.add(t);
        }
        tag.put("Framed", fl);
        tag.putIntArray("Loud", loud.stream().mapToInt(Integer::intValue).toArray());
        tag.putIntArray("Tidied", tidied.stream().mapToInt(Integer::intValue).toArray());
        tag.putIntArray("Pinned", pinnedEver.stream().mapToInt(Integer::intValue).toArray());
        tag.putLong("LastPin", lastPin);
        tag.putIntArray("Worn", worn.stream().mapToInt(Integer::intValue).toArray());
        return tag;
    }

    static Clues load(CompoundTag tag) {
        Clues d = new Clues();
        d.roll = tag.getInt("Roll");
        for (int c : tag.getIntArray("Worn")) d.worn.add(c);
        for (Tag x : tag.getList("Spots", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) x;
            ResourceLocation dim = ResourceLocation.tryParse(t.getString("Dim"));
            if (dim != null) d.spots.put(t.getInt("Clue"), new Spot(dim, BlockPos.of(t.getLong("Pos"))));
        }
        for (Tag x : tag.getList("Places", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) x;
            int[] at = t.getIntArray("At");
            if (at.length != 3) continue;
            try {
                d.places.add(new com.jams.relicforge.core.secret.Reactions.Place(t.getString("Dim"), at[0], at[1], at[2],
                        com.jams.relicforge.core.secret.Reactions.Kind.valueOf(t.getString("Kind")), t.getLong("When")));
            } catch (IllegalArgumentException ignored) {
            }
        }
        for (Tag x : tag.getList("Framed", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) x;
            ResourceLocation dim = ResourceLocation.tryParse(t.getString("Dim"));
            if (dim != null) d.framed.put(t.getInt("Clue"), new Spot(dim, BlockPos.of(t.getLong("Pos"))));
        }
        for (int i : tag.getIntArray("Loud")) d.loud.add(i);
        for (int i : tag.getIntArray("Tidied")) d.tidied.add(i);
        for (int i : tag.getIntArray("Pinned")) d.pinnedEver.add(i);
        d.lastPin = tag.getLong("LastPin");
        return d;
    }
}
