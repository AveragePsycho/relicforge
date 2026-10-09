package com.jams.relicforge.rune;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.backrooms.BackroomsLevels;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rune.Focus;
import com.jams.relicforge.core.rune.RuneBook;
import com.jams.relicforge.core.rune.TrapBlueprint;
import com.jams.relicforge.core.rune.TrapData;
import com.jams.relicforge.core.rune.TrapPlanner;
import com.jams.relicforge.core.rune.TrapSite;
import com.jams.relicforge.item.RelicNbt;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Wild traps (rf148): rune arrays the world carves into its own ruins. When a chunk is first generated
 * inside a place a {@link TrapSite} names (a structure, a monster room, the Backrooms), a few traps
 * ({@link TrapBlueprint}s) are carved into its floors, walls and ceilings, each worked out by
 * {@link TrapPlanner} with a relic of the place's danger set in it as its focus. They're ordinary arrays
 * carved by {@link Inscription#WILD}: they hunt players whatever the PvP setting, run dry as they fire,
 * and can be disarmed with an awl (take the relic, scrape the runes) or by breaking the stone, but only
 * an awl gets the relic out: broken or blasted, it's lost with the stone. Chunks are carved the tick after they load, a couple a tick, never during generation.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class RuneTraps {
    private RuneTraps() {}

    /** Chunks carved per level per tick. */
    static final int PER_TICK = 2;
    /** Columns of a region looked down for somewhere to stand. */
    static final int COLUMNS = 28;
    /** No two traps closer than this (their links aside), in blocks. */
    static final double APART = 4;
    /** A link sits this near its trap, and within signal range of it. */
    static final double LINK_MIN = 2, LINK_MAX = 6;
    /** Relics rolled for a trap before giving it up. */
    static final int FOCUS_TRIES = 6;

    private static final Map<ResourceKey<Level>, LinkedHashSet<Long>> PENDING = new HashMap<>();

    /** One face of a block that could be carved. */
    record Spot(BlockPos pos, Direction face) {
        Vec3 at() {
            return ArrayRuntime.faceCentre(pos, face);
        }
    }

    /** A place's boxes in this chunk, from one site. */
    record Region(TrapSite site, BoundingBox box) {}

    /** An array ready to be cut: where, how, and the relic set in it. */
    record Cut(Spot spot, TrapPlanner.Carving carving, ItemStack focus) {}

    // --- when chunks are new ---------------------------------------------------------------------------

    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load event) {
        if (!event.isNewChunk() || !(event.getLevel() instanceof ServerLevel level) || !(event.getChunk() instanceof LevelChunk chunk)) return;
        queue(level, chunk.getPos().toLong());
    }

    /** Carves this chunk's traps soon (a new chunk; a Backrooms chunk redrawn). */
    public static void queue(ServerLevel level, long chunk) {
        synchronized (PENDING) {
            PENDING.computeIfAbsent(level.dimension(), k -> new LinkedHashSet<>()).add(chunk);
        }
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;
        List<Long> now = new ArrayList<>();
        synchronized (PENDING) {
            LinkedHashSet<Long> q = PENDING.get(level.dimension());
            if (q == null || q.isEmpty()) return;
            var it = q.iterator();
            while (it.hasNext() && now.size() < PER_TICK) {
                now.add(it.next());
                it.remove();
            }
        }
        for (long c : now) {
            ChunkPos cp = new ChunkPos(c);
            if (level.getChunkSource().getChunkNow(cp.x, cp.z) == null) continue;
            try {
                carveChunk(level, cp, BackroomsLevels.is(level));   // the Backrooms redraws itself: draw afresh each time
            } catch (RuntimeException e) {
                RelicForge.LOGGER.error("Couldn't carve rune traps in chunk {}: {}", cp, e.toString());
            }
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        synchronized (PENDING) {
            PENDING.clear();
        }
    }

    // --- carving a chunk -------------------------------------------------------------------------------

    /**
     * Carves the traps the places in this chunk call for (fewer if some are already there). {@code reroll}
     * draws afresh instead of from the chunk's own seed. Returns how many traps were carved.
     */
    public static int carveChunk(ServerLevel level, ChunkPos cp, boolean reroll) {
        TrapData traps = RelicContent.traps();
        if (traps.sites().isEmpty() || traps.traps().isEmpty()) return 0;
        long seed = Seeds.combine(Seeds.combine(level.getSeed(), cp.toLong()), Seeds.ofString("relicforge:traps:" + level.dimension().location()));
        SeededRandom rng = new SeededRandom(reroll ? Seeds.combine(seed, level.getGameTime()) : seed);
        Map<TrapSite, List<BoundingBox>> regions = regions(level, cp, traps.sites());
        if (regions.isEmpty()) return 0;
        InscriptionData data = InscriptionData.get(level);
        List<Spot> taken = new ArrayList<>();
        int existing = 0;
        for (InscriptionData.Face f : data.inChunk(cp.toLong())) {
            if (!f.inscription().wild()) continue;
            if (!stillCarved(level, f.pos(), f.face())) forget(level, data, f.pos(), f.face());
            else {
                existing++;
                taken.add(new Spot(f.pos(), f.face()));
            }
        }
        int carved = 0;
        for (Map.Entry<TrapSite, List<BoundingBox>> e : regions.entrySet()) {
            TrapSite site = e.getKey();
            int want = site.count(rng) - existing;
            existing = Math.max(0, -want);
            if (want <= 0) continue;
            Spots spots = Spots.scan(level, e.getValue(), rng, COLUMNS);
            for (int i = 0; i < want; i++) {
                TrapBlueprint b = site.pick(traps.traps(), rng);
                if (b != null && carve(level, b, site.danger(), spots, taken, null, rng) != null) carved++;
            }
        }
        return carved;
    }

    /**
     * Carves up to {@code count} traps in these boxes at {@code danger} (a Blight Hold's rooms, rf193): the Hive's
     * own traps three times as likely as the world's. Returns how many were carved.
     */
    public static int carveIn(ServerLevel level, List<BoundingBox> boxes, int danger, int count, long seed) {
        TrapData traps = RelicContent.traps();
        if (traps.traps().isEmpty() || boxes.isEmpty()) return 0;
        SeededRandom rng = new SeededRandom(Seeds.combine(seed, Seeds.ofString("relicforge:hold_traps")));
        List<TrapBlueprint> ok = new ArrayList<>();
        for (TrapBlueprint b : traps.traps()) if (b.weight() > 0 && b.at(danger)) ok.add(b);
        if (ok.isEmpty()) return 0;
        Spots spots = Spots.scan(level, boxes, rng, COLUMNS);
        List<Spot> taken = new ArrayList<>();
        int carved = 0;
        for (int i = 0; i < count * 2 && carved < count; i++) {
            TrapBlueprint b = rng.pickWeighted(ok, t -> t.weight() * (t.hive() ? 3 : 1));
            if (b != null && carve(level, b, danger, spots, taken, null, rng) != null) carved++;
        }
        return carved;
    }

    /** Each site's boxes within this chunk. */
    static Map<TrapSite, List<BoundingBox>> regions(ServerLevel level, ChunkPos cp, List<TrapSite> sites) {
        Map<TrapSite, List<BoundingBox>> out = new java.util.LinkedHashMap<>();
        int minY = level.getMinBuildHeight(), maxY = level.getMaxBuildHeight() - 1;
        BoundingBox chunk = new BoundingBox(cp.getMinBlockX(), minY, cp.getMinBlockZ(), cp.getMaxBlockX(), maxY, cp.getMaxBlockZ());
        Registry<Structure> reg = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        LevelChunk lc = level.getChunk(cp.x, cp.z);
        for (TrapSite site : sites) {
            List<BoundingBox> boxes = new ArrayList<>();
            if (site.backrooms() && BackroomsLevels.is(level)) {
                var plan = BackroomsLevels.plan(level);
                int top = plan == null ? maxY : Math.min(maxY, plan.height() - 1);
                boxes.add(new BoundingBox(chunk.minX(), Math.max(minY, 0), chunk.minZ(), chunk.maxX(), top, chunk.maxZ()));
            }
            if (site.spawners()) {
                for (BlockEntity be : lc.getBlockEntities().values()) {
                    if (!(be instanceof SpawnerBlockEntity)) continue;
                    BlockPos p = be.getBlockPos();
                    clip(new BoundingBox(p.getX() - 4, p.getY() - 1, p.getZ() - 4, p.getX() + 4, p.getY() + 3, p.getZ() + 4), chunk, boxes);
                }
            }
            if (!site.structures().isEmpty()) {
                for (StructureStart start : level.structureManager().startsForStructure(cp, s -> names(site, reg, s))) {
                    for (StructurePiece piece : start.getPieces()) clip(piece.getBoundingBox(), chunk, boxes);
                }
            }
            if (!boxes.isEmpty()) out.put(site, boxes);
        }
        return out;
    }

    private static void clip(BoundingBox b, BoundingBox chunk, List<BoundingBox> into) {
        if (!b.intersects(chunk)) return;
        into.add(new BoundingBox(Math.max(b.minX(), chunk.minX()), Math.max(b.minY(), chunk.minY()), Math.max(b.minZ(), chunk.minZ()),
                Math.min(b.maxX(), chunk.maxX()), Math.min(b.maxY(), chunk.maxY()), Math.min(b.maxZ(), chunk.maxZ())));
    }

    /** The site names this structure, by id or by a #tag. */
    private static boolean names(TrapSite site, Registry<Structure> reg, Structure s) {
        ResourceLocation id = reg.getKey(s);
        for (String n : site.structures()) {
            if (n.startsWith("#")) {
                ResourceLocation tag = ResourceLocation.tryParse(n.substring(1));
                if (tag != null && reg.wrapAsHolder(s).is(TagKey.create(Registries.STRUCTURE, tag))) return true;
            } else if (id != null && id.toString().equals(n)) {
                return true;
            }
        }
        return false;
    }

    // --- one trap --------------------------------------------------------------------------------------

    /**
     * Plans and cuts one trap among {@code spots}: its main array and its links. {@code at} forces the
     * main array onto that face (a command). Nothing is cut unless the whole trap fits.
     */
    static List<Cut> carve(ServerLevel level, TrapBlueprint b, int danger, Spots spots, List<Spot> taken, Spot at, SeededRandom rng) {
        RuneBook book = RelicContent.runes();
        Spot main = at != null ? at : spots.pick(b.main().spot(), taken, rng);
        if (main == null) return null;
        List<Cut> cuts = new ArrayList<>();
        Cut first = plan(b, b.main(), danger, main, book, rng);
        if (first == null) return null;
        cuts.add(first);
        for (TrapBlueprint.Link link : b.links()) {
            int n = link.min() + rng.nextInt(link.max() - link.min() + 1), got = 0;
            List<Spot> near = spots.near(link.part().spot(), main, taken, cuts);
            for (int i = 0; i < n && !near.isEmpty(); i++) {
                Spot s = near.remove(rng.nextInt(near.size()));
                Cut c = plan(b, link.part(), danger, s, book, rng);
                if (c == null) continue;
                cuts.add(c);
                near.removeIf(o -> o.pos().equals(s.pos()));
                got++;
            }
            if (got < link.min()) return null;
        }
        InscriptionData data = InscriptionData.get(level);
        for (Cut c : cuts) {
            Inscription ins = new Inscription(Inscription.WILD, c.carving().awl());
            ins.strokes.addAll(c.carving().strokes());
            ins.focus = c.focus();
            ins.charge = c.carving().charge();
            ins.changed();
            data.put(c.spot().pos(), c.spot().face(), ins);
            taken.add(c.spot());
            InscriptionService.sync(level, c.spot().pos(), c.spot().face());
        }
        return cuts;
    }

    /** One array of the trap, with a relic rolled to suit it (or none, when it borrows nothing). */
    private static Cut plan(TrapBlueprint b, TrapBlueprint.Part part, int danger, Spot spot, RuneBook book, SeededRandom rng) {
        if (!TrapPlanner.wantsFocus(part, book)) {
            TrapPlanner.Carving c = TrapPlanner.plan(part, book, danger, null, rng);
            return c == null ? null : new Cut(spot, c, ItemStack.EMPTY);
        }
        Set<String> affinity = new TreeSet<>(b.affinity());
        for (int i = 0; i < FOCUS_TRIES; i++) {
            ItemStack stack = RelicNbt.toStack(RelicContent.generator().generate(rarity(danger, rng), rng.nextLong(), affinity));
            Focus focus = InscriptionService.focus(stack);
            TrapPlanner.Carving c = TrapPlanner.plan(part, book, danger, focus, rng);
            if (c != null) return new Cut(spot, c, stack);
        }
        return null;
    }

    /** The relic a place of this danger sets in its traps: common at 0, up to rare at 4 (never forged ones). */
    static Rarity rarity(int danger, SeededRandom rng) {
        int r = danger / 2 + (danger % 2 == 1 && rng.chance(0.5) ? 1 : 0);
        return Rarity.values()[Math.min(Rarity.RARE.ordinal(), r)];
    }

    // --- when the stone moves --------------------------------------------------------------------------

    /** A wild array's block is still there with its face open (Backrooms walls come and go). */
    public static boolean stillCarved(ServerLevel level, BlockPos pos, Direction face) {
        BlockState state = level.getBlockState(pos);
        if (state.isAir() || !state.isCollisionShapeFullBlock(level, pos)) return false;
        BlockPos front = pos.relative(face);
        BlockState f = at(level, front);
        if (f == null) return true;
        return f.is(com.jams.relicforge.registry.ModBlocks.RUNE_FIELD.get()) || !f.isCollisionShapeFullBlock(level, front);
    }

    /** Lets a wild array go without a trace (its stone went; its relic with it). */
    public static void forget(ServerLevel level, InscriptionData data, BlockPos pos, Direction face) {
        data.remove(pos, face);
        InscriptionService.sync(level, pos, face);
        ArrayRuntime.front(level, pos, face);
    }

    // --- finding somewhere to cut ----------------------------------------------------------------------

    /** Faces in a chunk's regions a trap could be cut into, by kind, and the containers worth guarding. */
    static final class Spots {
        final Map<TrapBlueprint.Spot, List<Spot>> byKind = new HashMap<>();
        final List<BlockPos> loot = new ArrayList<>();

        static Spots scan(ServerLevel level, List<BoundingBox> boxes, SeededRandom rng, int columns) {
            Spots s = new Spots();
            for (TrapBlueprint.Spot k : TrapBlueprint.Spot.values()) s.byKind.put(k, new ArrayList<>());
            Set<BlockPos> seen = new HashSet<>();
            for (BoundingBox box : boxes) {
                int w = box.getXSpan(), d = box.getZSpan(), n = Math.min(columns, w * d);
                for (int i = 0; i < n; i++) {
                    int x = box.minX() + rng.nextInt(w), z = box.minZ() + rng.nextInt(d);
                    for (int y = box.minY(); y <= box.maxY(); y++) {
                        BlockPos p = new BlockPos(x, y, z);
                        if (seen.add(p) && standing(level, p)) s.around(level, p, rng);
                    }
                }
            }
            for (BoundingBox box : boxes) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(box.minX() >> 4, box.minZ() >> 4);
                if (chunk == null) continue;
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (be instanceof Container && box.isInside(be.getBlockPos())) s.loot.add(be.getBlockPos());
                }
            }
            return s;
        }

        /** The faces around somewhere a player could stand: the floor under it, walls beside it, the ceiling over it. */
        private void around(ServerLevel level, BlockPos stand, SeededRandom rng) {
            BlockPos floor = stand.below();
            if (carvable(level, floor) && !level.canSeeSky(stand)) byKind.get(TrapBlueprint.Spot.FLOOR).add(new Spot(floor, Direction.UP));
            for (int up = 2; up <= 4; up++) {
                BlockPos c = stand.above(up);
                if (!open(level, c)) {
                    if (carvable(level, c)) byKind.get(TrapBlueprint.Spot.CEILING).add(new Spot(c, Direction.DOWN));
                    break;
                }
            }
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos wall = stand.relative(d).above(rng.nextInt(2));
                // A wall with room in front of it: someone could cross before it.
                if (carvable(level, wall) && open(level, stand.relative(d.getOpposite()))) {
                    byKind.get(TrapBlueprint.Spot.WALL).add(new Spot(wall, d.getOpposite()));
                }
            }
        }

        /** A spot of this kind no other trap is near; spots by a chest or barrel come up four times as often. */
        Spot pick(TrapBlueprint.Spot kind, List<Spot> taken, SeededRandom rng) {
            List<Spot> ok = new ArrayList<>();
            for (Spot s : byKind.get(kind)) if (free(s, taken, APART)) ok.add(s);
            return rng.pickWeighted(ok, s -> guards(s) ? 4 : 1);
        }

        /** Spots of this kind near {@code main} and facing it, for a trap's links. */
        List<Spot> near(TrapBlueprint.Spot kind, Spot main, List<Spot> taken, List<Cut> cuts) {
            List<Spot> out = new ArrayList<>();
            Vec3 m = main.at();
            for (Spot s : byKind.get(kind)) {
                double dist = s.at().distanceTo(m);
                if (dist < LINK_MIN || dist > LINK_MAX || !free(s, taken, 1.5)) continue;
                if (cuts.stream().anyMatch(c -> c.spot().pos().equals(s.pos()))) continue;
                Vec3 to = m.subtract(s.at()).normalize();
                if (to.dot(new Vec3(s.face().getStepX(), s.face().getStepY(), s.face().getStepZ())) < 0.2) continue;
                out.add(s);
            }
            return out;
        }

        private boolean guards(Spot s) {
            for (BlockPos p : loot) if (p.distSqr(s.pos()) <= 25) return true;
            return false;
        }

        private static boolean free(Spot s, List<Spot> taken, double apart) {
            Vec3 at = s.at();
            for (Spot t : taken) if (t.at().distanceToSqr(at) < apart * apart) return false;
            return true;
        }
    }

    /** The block there if its chunk is loaded, else null (looking must never load or generate a chunk). */
    static BlockState at(ServerLevel level, BlockPos p) {
        if (level.isOutsideBuildHeight(p)) return null;
        LevelChunk c = level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4);
        return c == null ? null : c.getBlockState(p);
    }

    /** Room to stand: two open blocks over a solid one. */
    static boolean standing(ServerLevel level, BlockPos p) {
        BlockState below = at(level, p.below());
        return open(level, p) && open(level, p.above()) && below != null && below.isCollisionShapeFullBlock(level, p.below());
    }

    static boolean open(ServerLevel level, BlockPos p) {
        BlockState s = at(level, p);
        return s != null && s.getCollisionShape(level, p).isEmpty() && s.getFluidState().isEmpty();
    }

    /** A plain whole block that holds a carving: no block entity, nothing that falls. */
    static boolean carvable(ServerLevel level, BlockPos p) {
        BlockState s = at(level, p);
        return s != null && !s.isAir() && s.isCollisionShapeFullBlock(level, p) && !s.hasBlockEntity() && !(s.getBlock() instanceof FallingBlock)
                && s.getDestroySpeed(level, p) >= 0;
    }

    // --- for commands ----------------------------------------------------------------------------------

    /**
     * Carves trap {@code b} on this face, its links on whatever suits around it (for testing). Returns
     * the runes of each array cut, main one first, or null if it couldn't be planned or its links found no room.
     */
    public static List<List<String>> carveAt(ServerLevel level, BlockPos pos, Direction face, TrapBlueprint b, int danger) {
        SeededRandom rng = new SeededRandom(Seeds.combine(level.getGameTime(), pos.asLong()));
        BlockPos stand = pos.relative(face);
        int r = 6;
        Spots spots = Spots.scan(level, List.of(new BoundingBox(stand.getX() - r, stand.getY() - 3, stand.getZ() - r,
                stand.getX() + r, stand.getY() + 3, stand.getZ() + r)), rng, 169);
        List<Spot> taken = new ArrayList<>();
        List<Cut> cuts = carve(level, b, danger, spots, taken, new Spot(pos.immutable(), face), rng);
        return cuts == null ? null : cuts.stream().map(c -> c.carving().runes()).toList();
    }
}
