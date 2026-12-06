package com.jams.relicforge.blight;

import net.minecraft.world.phys.Vec3;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.core.blight.works.HivePlan;
import com.jams.relicforge.core.blight.works.Part;
import com.jams.relicforge.core.blight.works.Takeover;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.StructureTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.LecternBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;

/**
 * A Hive taking over places in its territory (the Works design section 3, answer 30A; step 7, rf221): villages,
 * mineshafts and lone trees, in two passes you can watch. First transmutation: block by block, bottom up, each swapped
 * for the Works' block of the same shape ({@link Takeover#into}); a village's villagers are taken. Then, once it has
 * settled, reorganisation: a village's houses rebuilt as Foundry bays (its biggest as an Index annex) and its roads laid
 * with conduits; a mineshaft ribbed and seamed as a Siphon's tunnels; a lone tree trimmed to the Hive's spokes as a
 * Mast's footing with a rotor round its trunk. Remembers where the beds, workstations, doors, bells and chimneys were
 * (for the echoes). Runs on the builder's step while someone is near.
 */
public final class Takeovers {
    private Takeovers() {}

    /** How long a village it has found stands before it is taken (a day: the night its defenders get). */
    static final int WARNING = 24000;

    /** What a box of a place is. */
    static final int HOUSE = 0, STREET = 1, TUNNEL = 2, TREE = 3;

    /** A place a Hive is taking over. */
    public static final class Place {
        final Takeover.Kind kind;
        final long id;
        /** Its boxes: {x0, y0, z0, x1, y1, z1, what}. */
        final List<int[]> boxes = new ArrayList<>();
        Takeover.Phase phase = Takeover.Phase.FOUND;
        long since;
        int box, cursor;
        /** Where its beds, workstations, doors, bell and chimneys were (packed positions), and how many lived there. */
        final List<Long> homes = new ArrayList<>(), works = new ArrayList<>(), doors = new ArrayList<>(), bells = new ArrayList<>(),
                chimneys = new ArrayList<>();
        int villagers;
        /** Held through the night by its defenders (rf231): the Hive leaves it be. */
        boolean spared;
        /**
         * Its blocks as they were before it was taken, by packed position: they go back when its Hive dies (trees since
         * rf501, villages and mineshafts since rf544).
         */
        final java.util.LinkedHashMap<Long, CompoundTag> was = new java.util.LinkedHashMap<>();

        /** Remembers what was at {@code pos} before the Hive first changed it. */
        void remember(BlockPos pos, BlockState s) {
            was.putIfAbsent(pos.asLong(), net.minecraft.nbt.NbtUtils.writeBlockState(s));
        }

        Place(Takeover.Kind kind, long id) {
            this.kind = kind;
            this.id = id;
        }

        public Takeover.Kind kind() {
            return kind;
        }

        public Takeover.Phase phase() {
            return phase;
        }

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putString("Kind", kind.name());
            t.putLong("Id", id);
            ListTag bs = new ListTag();
            for (int[] b : boxes) bs.add(new net.minecraft.nbt.IntArrayTag(b));
            t.put("Boxes", bs);
            t.putString("Phase", phase.name());
            t.putLong("Since", since);
            t.putInt("Box", box);
            t.putInt("Cursor", cursor);
            t.putLongArray("Homes", homes.stream().mapToLong(Long::longValue).toArray());
            t.putLongArray("Works", works.stream().mapToLong(Long::longValue).toArray());
            t.putLongArray("Doors", doors.stream().mapToLong(Long::longValue).toArray());
            t.putLongArray("Bells", bells.stream().mapToLong(Long::longValue).toArray());
            t.putLongArray("Chimneys", chimneys.stream().mapToLong(Long::longValue).toArray());
            t.putInt("Villagers", villagers);
            t.putBoolean("Spared", spared);
            // A village's worth of blocks: a palette of states, and per block its place and its state's index (rf544).
            java.util.Map<CompoundTag, Integer> palette = new java.util.LinkedHashMap<>();
            long[] at = new long[was.size()];
            int[] of = new int[was.size()];
            int i = 0;
            for (var e : was.entrySet()) {
                at[i] = e.getKey();
                of[i++] = palette.computeIfAbsent(e.getValue(), k -> palette.size());
            }
            ListTag ps = new ListTag();
            ps.addAll(palette.keySet());
            t.put("WasPalette", ps);
            t.putLongArray("WasAt", at);
            t.putIntArray("WasOf", of);
            return t;
        }

        static Place load(CompoundTag t) {
            Takeover.Kind kind;
            try {
                kind = Takeover.Kind.valueOf(t.getString("Kind"));
            } catch (IllegalArgumentException e) {
                return null;
            }
            Place p = new Place(kind, t.getLong("Id"));
            for (Tag b : t.getList("Boxes", Tag.TAG_INT_ARRAY)) p.boxes.add(((net.minecraft.nbt.IntArrayTag) b).getAsIntArray());
            try {
                p.phase = Takeover.Phase.valueOf(t.getString("Phase"));
            } catch (IllegalArgumentException e) {
                p.phase = Takeover.Phase.FOUND;
            }
            p.since = t.getLong("Since");
            p.box = t.getInt("Box");
            p.cursor = t.getInt("Cursor");
            for (long l : t.getLongArray("Homes")) p.homes.add(l);
            for (long l : t.getLongArray("Works")) p.works.add(l);
            for (long l : t.getLongArray("Doors")) p.doors.add(l);
            for (long l : t.getLongArray("Bells")) p.bells.add(l);
            for (long l : t.getLongArray("Chimneys")) p.chimneys.add(l);
            p.villagers = t.getInt("Villagers");
            p.spared = t.getBoolean("Spared");
            for (Tag e : t.getList("Was", Tag.TAG_COMPOUND)) p.was.put(((CompoundTag) e).getLong("Pos"), ((CompoundTag) e).getCompound("State"));
            ListTag ps = t.getList("WasPalette", Tag.TAG_COMPOUND);
            long[] at = t.getLongArray("WasAt");
            int[] of = t.getIntArray("WasOf");
            for (int i = 0; i < Math.min(at.length, of.length); i++) if (of[i] < ps.size()) p.was.put(at[i], ps.getCompound(of[i]));
            return p;
        }

        /** Whether a position is inside any of its boxes. */
        boolean holds(BlockPos p) {
            for (int[] b : boxes)
                if (p.getX() >= b[0] && p.getX() <= b[3] && p.getY() >= b[1] && p.getY() <= b[4] && p.getZ() >= b[2] && p.getZ() <= b[5]) return true;
            return false;
        }
    }

    // --- every builder step -------------------------------------------------------------------------------------

    static void step(ServerLevel level, Hives.Hive h, long now) {
        if (h.works.isEmpty() || !level.getGameRules().getBoolean(Hives.TAKEOVERS)) return;
        if (Math.floorMod(now + h.id, Takeover.LOOK_EVERY) < 10 && h.places.size() < Takeover.MOST) look(level, h, now);
        for (Place p : h.places) {
            if (p.phase == Takeover.Phase.DONE || p.spared) continue;
            // A village it has found gets a day's warning: its Incursion comes at nightfall (Hold the line, rf231).
            if (p.phase == Takeover.Phase.FOUND && p.kind == Takeover.Kind.VILLAGE && now - p.since < WARNING) continue;
            // Tone-down T10: calm, a village is only taken by a Hive that was wounded and left standing.
            if (p.phase == Takeover.Phase.FOUND && p.kind == Takeover.Kind.VILLAGE && !villages(level, h)) continue;
            if (p.phase == Takeover.Phase.FOUND) next(level, h, p, now);
            else if (p.phase == Takeover.Phase.TRANSMUTING) transmute(level, h, p, now);
            else if (p.phase == Takeover.Phase.TRANSMUTED && now - p.since >= Takeover.SETTLE) next(level, h, p, now);
            else if (p.phase == Takeover.Phase.REORGANISING) reorganise(level, h, p, now);
            break; // one place at a time
        }
    }

    private static void next(ServerLevel level, Hives.Hive h, Place p, long now) {
        p.phase = Takeover.after(p.phase);
        p.since = now;
        p.box = p.cursor = 0;
        Hives.of(level).setDirty();
        if (p.phase == Takeover.Phase.TRANSMUTING && p.kind == Takeover.Kind.VILLAGE) takeVillagers(level, h, p);
    }

    /** {@code h} was wounded for the first time: a village it had found gets its full warning from now (audit P12). */
    static void stirred(Hives.Hive h, long now) {
        for (Place p : h.places) if (p.phase == Takeover.Phase.FOUND && p.kind == Takeover.Kind.VILLAGE) p.since = Math.max(p.since, now);
    }

    /** Whether {@code h} takes villages at this pace (calm: only once it has been wounded). */
    static boolean villages(ServerLevel level, Hives.Hive h) {
        return com.jams.relicforge.core.blight.BlightPace.takesVillages(Hives.pace(level), h.stirred);
    }

    // --- finding places -----------------------------------------------------------------------------------------

    /** Looks through its territory for villages, mineshafts and lone trees it hasn't taken yet. */
    static int look(ServerLevel level, Hives.Hive h, long now) {
        int found = 0, r = h.radius();
        var registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        for (int cx = (h.heart.getX() - r) >> 4; cx <= (h.heart.getX() + r) >> 4; cx++) {
            for (int cz = (h.heart.getZ() - r) >> 4; cz <= (h.heart.getZ() + r) >> 4; cz++) {
                if (level.getChunkSource().getChunkNow(cx, cz) == null) continue;
                ChunkPos cp = new ChunkPos(cx, cz);
                if (villages(level, h)) for (StructureStart s : level.structureManager().startsForStructure(cp, st -> is(registry, st, StructureTags.VILLAGE))) {
                    if (structure(level, h, s, Takeover.Kind.VILLAGE)) found++;
                }
                for (StructureStart s : level.structureManager().startsForStructure(cp, st -> is(registry, st, StructureTags.MINESHAFT))) {
                    if (structure(level, h, s, Takeover.Kind.MINESHAFT)) found++;
                }
            }
        }
        found += trees(level, h);
        if (found > 0) Hives.of(level).setDirty();
        return found;
    }

    private static boolean is(net.minecraft.core.Registry<Structure> registry, Structure s, TagKey<Structure> tag) {
        return registry.getResourceKey(s).flatMap(registry::getHolder).map(hd -> hd.is(tag)).orElse(false);
    }

    private static boolean structure(ServerLevel level, Hives.Hive h, StructureStart s, Takeover.Kind kind) {
        if (!s.isValid()) return false;
        long id = s.getChunkPos().toLong() * 31 + kind.ordinal();
        for (Place p : h.places) if (p.id == id) return false;
        if (h.places.size() >= Takeover.MOST) return false;
        Place place = new Place(kind, id);
        place.since = level.getGameTime();
        for (StructurePiece piece : s.getPieces()) {
            BoundingBox b = piece.getBoundingBox();
            if (!h.holds(b.getCenter().getX() + 0.5, b.getCenter().getY(), b.getCenter().getZ() + 0.5)) continue;
            int what = kind == Takeover.Kind.MINESHAFT ? TUNNEL
                    : piece instanceof PoolElementStructurePiece pe && pe.getElement().toString().contains("street") ? STREET : HOUSE;
            place.boxes.add(new int[]{b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ(), what});
        }
        if (place.boxes.isEmpty()) return false;
        // Bottom up, so it climbs the place as it goes.
        place.boxes.sort((a, b) -> Integer.compare(a[1], b[1]));
        h.places.add(place);
        return true;
    }

    /** Lone trees on the surface of its territory: a trunk with no other trunk near it. */
    private static int trees(ServerLevel level, Hives.Hive h) {
        int r = h.radius(), found = 0;
        var rnd = level.getRandom();
        for (int i = 0; i < 48 && h.places.size() < Takeover.MOST; i++) {
            int x = h.heart.getX() + rnd.nextInt(2 * r + 1) - r, z = h.heart.getZ() + rnd.nextInt(2 * r + 1) - r;
            if (!level.hasChunkAt(new BlockPos(x, 0, z))) continue;
            int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1;
            BlockPos p = new BlockPos(x, top, z);
            if (!h.holds(x + 0.5, top, z + 0.5)) continue;
            // Down through its crown to a trunk.
            BlockPos trunk = null;
            for (int dy = 0; dy < 10; dy++) {
                BlockState s = level.getBlockState(p.below(dy));
                if (s.is(BlockTags.LOGS)) {
                    trunk = p.below(dy);
                    break;
                }
                if (!s.is(BlockTags.LEAVES)) break;
            }
            if (trunk == null) trunk = nearLog(level, p.below(2), 2);
            if (trunk == null) continue;
            BlockPos base = trunk;
            while (level.getBlockState(base.below()).is(BlockTags.LOGS) && trunk.getY() - base.getY() < 24) base = base.below();
            if (!lone(level, base)) continue;
            long id = base.asLong() * 31 + Takeover.Kind.TREE.ordinal();
            boolean known = false;
            for (Place q : h.places) if (q.id == id) known = true;
            if (known) continue;
            int crown = top;
            Place place = new Place(Takeover.Kind.TREE, id);
            int c = Takeover.CANOPY;
            place.boxes.add(new int[]{base.getX() - c, base.getY(), base.getZ() - c, base.getX() + c, crown + 1, base.getZ() + c, TREE});
            h.places.add(place);
            found++;
        }
        return found;
    }

    private static BlockPos nearLog(ServerLevel level, BlockPos p, int r) {
        for (BlockPos q : BlockPos.betweenClosed(p.offset(-r, -r, -r), p.offset(r, r, r))) if (level.getBlockState(q).is(BlockTags.LOGS)) return q.immutable();
        return null;
    }

    /** No other trunk within {@link Takeover#LONE} of this one, and it stands on the ground. */
    private static boolean lone(ServerLevel level, BlockPos base) {
        BlockState below = level.getBlockState(base.below());
        if (!below.is(BlockTags.DIRT)) return false;
        int r = Takeover.LONE;
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                if (Math.abs(dx) <= 1 && Math.abs(dz) <= 1) continue; // its own trunk (2 by 2 too)
                for (int dy = 0; dy <= 3; dy++) if (level.getBlockState(base.offset(dx, dy, dz)).is(BlockTags.LOGS)) return false;
            }
        }
        return true;
    }

    // --- what it leaves alone (rf304) ----------------------------------------------------------------------------

    /** Whether players have built anything in a box's columns, or settled a chunk it reaches ({@link com.jams.relicforge.realm.PlacedBlocks}). */
    static boolean built(ServerLevel level, int[] b) {
        var placed = com.jams.relicforge.realm.PlacedBlocks.get(level);
        return placed.settledIn(b[0], b[2], b[3], b[5]) || placed.anyIn(b[0], b[2], b[3], b[5]);
    }

    /** A villager someone cares for: traded with, named, or on a lead. The Hive leaves them be. */
    static boolean kept(Villager v) {
        return v.getVillagerXp() > 0 || v.hasCustomName() || v.isLeashed();
    }

    /** The stand-in the Hive asks the world's protections as (claims, spawn protection): one per level. */
    private static net.minecraftforge.common.util.FakePlayer hand(ServerLevel level) {
        return net.minecraftforge.common.util.FakePlayerFactory.get(level, HAND);
    }

    private static final com.mojang.authlib.GameProfile HAND = new com.mojang.authlib.GameProfile(
            java.util.UUID.nameUUIDFromBytes("relicforge:blight_takeover".getBytes(java.nio.charset.StandardCharsets.UTF_8)), "[Blight]");

    /** Whether the world's protections let the Hive change the block here: a claim mod refusing the break refuses it. */
    static boolean allowed(ServerLevel level, BlockPos pos, BlockState s) {
        // A block lent to a power gives itself back when asked, so it's never asked.
        if (com.jams.relicforge.effect.LentBlocks.get(level).lent(pos)) return false;
        var fake = hand(level);
        fake.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        return !net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(new net.minecraftforge.event.level.BlockEvent.BreakEvent(level, pos, s, fake));
    }

    // --- transmutation ------------------------------------------------------------------------------------------

    /** The villagers of a village it takes: carried off and taken apart, all but their routines (the echoes). */
    private static void takeVillagers(ServerLevel level, Hives.Hive h, Place p) {
        for (int[] b : p.boxes) {
            AABB box = new AABB(b[0], b[1] - 2, b[2], b[3] + 1, b[4] + 3, b[5] + 1);
            for (Villager v : level.getEntitiesOfClass(Villager.class, box, v -> !kept(v))) {
                if (p.villagers == 0) HiveWorks.render(level, h, "minecraft:villager", new CompoundTag());
                p.villagers++;
                h.food += 2;
                h.ate("minecraft:villager");
                SceneFx.tint(level, h.aspect.colour, SceneVerb.BURST, SceneLook.CHITIN, new Vec3(v.getX(), v.getY() + 1, v.getZ()), 0.45f, 10); // was HiveWorks.dust(h)
                v.discard();
            }
        }
    }

    private static void transmute(ServerLevel level, Hives.Hive h, Place p, long now) {
        int looked = 0, changed = 0;
        while (p.box < p.boxes.size() && looked < Takeover.LOOK_CELLS && changed < Takeover.CHANGES) {
            int[] b = p.boxes.get(p.box);
            int w = b[3] - b[0] + 1, d = b[5] - b[2] + 1, n = w * d * (b[4] - b[1] + 1);
            if (p.cursor >= n) {
                p.box++;
                p.cursor = 0;
                continue;
            }
            // rf304: a box someone has built in (a house they moved into, a mineshaft they mined out) is left as it is.
            if (p.cursor == 0 && built(level, b)) {
                p.box++;
                continue;
            }
            int i = p.cursor++;
            looked++;
            // Layer by layer from the bottom.
            BlockPos pos = new BlockPos(b[0] + i % w, b[1] + i / (w * d), b[2] + (i / w) % d);
            if (!level.isLoaded(pos)) continue;
            if (transmuteAt(level, h, p, pos)) changed++;
        }
        if (changed > 0) level.playSound(null, BlockPos.containing(centre(p)), SoundEvents.SCULK_BLOCK_SPREAD, SoundSource.BLOCKS, 0.7f, 0.6f);
        if (p.box >= p.boxes.size()) next(level, h, p, now);
        Hives.of(level).setDirty();
    }

    private static boolean transmuteAt(ServerLevel level, Hives.Hive h, Place p, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        if (s.isAir() || HiveWorks.works(s)) return false;
        if (com.jams.relicforge.realm.PlacedBlocks.get(level).spared(pos)) return false;
        Takeover.Source src = classify(level, pos, s);
        // What the echoes will need.
        if (s.getBlock() instanceof DoorBlock && s.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER) p.doors.add(pos.asLong());
        if (s.getBlock() instanceof CampfireBlock || s.getBlock() instanceof AbstractFurnaceBlock) p.chimneys.add(pos.asLong());
        if (src == Takeover.Source.BED && s.getValue(BedBlock.PART) == net.minecraft.world.level.block.state.properties.BedPart.HEAD) p.homes.add(pos.asLong());
        if (src == Takeover.Source.WORKSTATION) p.works.add(pos.asLong());
        if (src == Takeover.Source.BELL) p.bells.add(pos.asLong());
        if (src == Takeover.Source.WORKSTATION && level.getBlockEntity(pos) instanceof LecternBlockEntity lec && lec.hasBook())
            Echoes.readBook(level, h, lec.getBook());
        BlockState to = into(Takeover.into(src), s, h.aspect.ordinal());
        if (to == null || !allowed(level, pos, s)) return false;
        p.remember(pos, s);
        level.setBlock(pos, to, 2 | 16);
        if (level.getRandom().nextInt(3) == 0)
            SceneFx.tint(level, h.aspect.colour, SceneVerb.BURST, SceneLook.CHITIN, new Vec3(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5), 0.45f, 1); // was HiveWorks.dust(h)
        return true;
    }

    /** What a block of a taken place is (see {@link Takeover.Source}). */
    static Takeover.Source classify(ServerLevel level, BlockPos pos, BlockState s) {
        Block b = s.getBlock();
        if (level.getBlockEntity(pos) instanceof Container c && !c.isEmpty()) return Takeover.Source.OTHER;
        if (b instanceof BedBlock) return Takeover.Source.BED;
        if (b instanceof BellBlock) return Takeover.Source.BELL;
        if (s.is(BlockTags.LOGS)) return Takeover.Source.LOG;
        if (s.is(BlockTags.PLANKS)) return Takeover.Source.PLANKS;
        if (b instanceof StairBlock) return Takeover.Source.STAIRS;
        if (b instanceof SlabBlock) return Takeover.Source.SLAB;
        if (b instanceof WallBlock) return Takeover.Source.WALL;
        if (b instanceof FenceBlock || b instanceof FenceGateBlock) return Takeover.Source.FENCE;
        if (b instanceof IronBarsBlock) return Takeover.Source.PANE;
        if (s.is(BlockTags.IMPERMEABLE)) return Takeover.Source.GLASS;
        if (b instanceof LanternBlock || b instanceof TorchBlock) return Takeover.Source.LIGHT;
        if (s.is(BlockTags.WOOL)) return Takeover.Source.WOOL;
        if (s.is(BlockTags.WOOL_CARPETS)) return Takeover.Source.CARPET;
        if (b instanceof HayBlock) return Takeover.Source.HAY;
        if (b instanceof LeavesBlock) return Takeover.Source.LEAVES;
        if (b instanceof BaseRailBlock) return Takeover.Source.RAIL;
        if (b instanceof WebBlock) return Takeover.Source.COBWEB;
        if (PoiTypes.forState(s).isPresent()) return Takeover.Source.WORKSTATION;
        if (s.is(Blocks.COBBLESTONE) || s.is(Blocks.MOSSY_COBBLESTONE) || s.is(Blocks.STONE_BRICKS) || s.is(Blocks.MOSSY_STONE_BRICKS)
                || s.is(Blocks.SMOOTH_STONE) || s.is(Blocks.CUT_SANDSTONE) || s.is(Blocks.SMOOTH_SANDSTONE) || s.is(Blocks.CHISELED_SANDSTONE)
                || s.is(Blocks.PACKED_MUD) || s.is(Blocks.MUD_BRICKS) || s.is(Blocks.BRICKS) || s.is(Blocks.WHITE_TERRACOTTA)
                || s.is(Blocks.STRIPPED_OAK_WOOD) || s.is(Blocks.DIRT_PATH))
            return s.is(Blocks.DIRT_PATH) ? Takeover.Source.OTHER : Takeover.Source.STONE;
        return Takeover.Source.OTHER;
    }

    /** The Works' block for {@code into}, shaped like {@code from}; null to leave it. */
    static BlockState into(Takeover.Into into, BlockState from, int aspect) {
        return switch (into) {
            case KEEP -> null;
            case AIR -> Blocks.AIR.defaultBlockState();
            case PLATING -> HiveWorks.block(Part.PLATE, aspect);
            case PILLAR -> HiveWorks.block(Part.PILLAR, aspect).trySetValue(BlockStateProperties.AXIS,
                    from.hasProperty(BlockStateProperties.AXIS) ? from.getValue(BlockStateProperties.AXIS) : Direction.Axis.Y);
            case CHITIN -> HiveWorks.block(Part.CHITIN, aspect);
            case STAIRS -> ModBlocks.BLIGHT_CHITIN_STAIRS.get().withPropertiesOf(from);
            case SLAB -> ModBlocks.BLIGHT_CHITIN_SLAB.get().withPropertiesOf(from);
            case WALL -> ModBlocks.BLIGHT_CHITIN_WALL.get().withPropertiesOf(from);
            case STRUT -> HiveWorks.block(Part.STRUT, aspect);
            case MEMBRANE -> HiveWorks.block(Part.MEMBRANE, aspect);
            case GRILLE -> HiveWorks.block(Part.GRILLE, aspect);
            case COMB -> HiveWorks.block(Part.COMB, aspect);
            case LENS -> HiveWorks.block(from.hasProperty(BlockStateProperties.HANGING) && from.getValue(BlockStateProperties.HANGING)
                    ? Part.LENS_DOWN : Part.LENS, aspect);
            case TRUSS -> HiveWorks.block(Part.TRUSS, aspect);
        };
    }

    // --- reorganisation -----------------------------------------------------------------------------------------

    private static void reorganise(ServerLevel level, Hives.Hive h, Place p, long now) {
        // One box a step: work out its cells, then lay them a few at a time (cursor through them).
        if (p.box >= p.boxes.size()) {
            next(level, h, p, now);
            return;
        }
        int[] b = p.boxes.get(p.box);
        if (p.cursor == 0 && built(level, b)) {
            p.box++;
            Hives.of(level).setDirty();
            return;
        }
        List<Takeover.Cell> cells = cells(level, h, p, b);
        int changed = 0;
        while (p.cursor < cells.size() && changed < Takeover.CHANGES * 2) {
            Takeover.Cell c = cells.get(p.cursor++);
            if (lay(level, h, p, c)) changed++;
        }
        if (changed > 0) level.playSound(null, new BlockPos(b[0], b[1], b[2]), SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.BLOCKS, 0.6f, 0.8f);
        if (p.cursor >= cells.size()) {
            if (b[6] == HOUSE) clearRoof(level, p, b, cells);
            p.box++;
            p.cursor = 0;
            CELLS.remove(cellsKey(p, b));
        }
        Hives.of(level).setDirty();
    }

    /** A box's reorganised cells, worked out once per box (not saved: worked out again after a reload). */
    private static final java.util.Map<String, List<Takeover.Cell>> CELLS = new java.util.HashMap<>();

    private static String cellsKey(Place p, int[] b) {
        return p.id + ":" + b[0] + ":" + b[1] + ":" + b[2];
    }

    private static List<Takeover.Cell> cells(ServerLevel level, Hives.Hive h, Place p, int[] b) {
        if (CELLS.size() > 64) CELLS.clear();
        return CELLS.computeIfAbsent(cellsKey(p, b), k -> switch (b[6]) {
            case HOUSE -> house(level, p, b);
            case STREET -> street(level, b);
            case TUNNEL -> Takeover.tunnel(b[0], b[1], b[2], b[3], b[4], b[5]);
            default -> tree(level, h, b);
        });
    }

    /** A house's walls as they were transmuted: its floor, its wall footprint and its top; rebuilt as a bay or annex. */
    private static List<Takeover.Cell> house(ServerLevel level, Place p, int[] b) {
        int floor = Integer.MIN_VALUE;
        for (int y = b[1]; y <= b[4] && floor == Integer.MIN_VALUE; y++) if (layer(level, b, y, b[0], b[2], b[3], b[5]) >= 4) floor = y;
        if (floor == Integer.MIN_VALUE) return List.of();
        int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (int x = b[0]; x <= b[3]; x++)
            for (int z = b[2]; z <= b[5]; z++)
                if (wallBlock(level.getBlockState(new BlockPos(x, floor + 1, z)))) {
                    x0 = Math.min(x0, x);
                    z0 = Math.min(z0, z);
                    x1 = Math.max(x1, x);
                    z1 = Math.max(z1, z);
                }
        if (x1 - x0 < 2 || z1 - z0 < 2) return List.of(); // a lamp post, a well: transmuted only
        int top = floor + 1, perimeter = 2 * (x1 - x0 + z1 - z0);
        for (int y = floor + 1; y <= b[4]; y++) {
            int n = 0;
            for (int x = x0; x <= x1; x++)
                for (int z = z0; z <= z1; z++)
                    if ((x == x0 || x == x1 || z == z0 || z == z1) && wallBlock(level.getBlockState(new BlockPos(x, y, z)))) n++;
            if (n * 4 >= perimeter) top = y;
        }
        // The village's biggest house is its Index annex.
        boolean annex = biggest(p, b);
        return Takeover.house(x0, z0, x1, z1, floor, top, annex);
    }

    private static boolean biggest(Place p, int[] b) {
        int best = -1;
        int[] who = null;
        for (int[] o : p.boxes) {
            if (o[6] != HOUSE) continue;
            int a = (o[3] - o[0] + 1) * (o[5] - o[2] + 1);
            if (a > best) {
                best = a;
                who = o;
            }
        }
        return who == b;
    }

    private static int layer(ServerLevel level, int[] b, int y, int x0, int z0, int x1, int z1) {
        int n = 0;
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) if (wallBlock(level.getBlockState(new BlockPos(x, y, z)))) n++;
        return n;
    }

    /** A full block of the Works' set that a transmuted wall is made of. */
    private static boolean wallBlock(BlockState s) {
        return s.is(ModBlocks.BLIGHT_PLATING.get()) || s.is(ModBlocks.BLIGHT_CHITIN.get()) || s.is(ModBlocks.BLIGHT_PILLAR.get())
                || s.is(ModBlocks.BLIGHT_MEMBRANE.get());
    }

    /** What's left of the old roof above the new one, and its overhang: cleared. */
    private static void clearRoof(ServerLevel level, Place p, int[] b, List<Takeover.Cell> cells) {
        int roof = Integer.MIN_VALUE, x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (Takeover.Cell c : cells) {
            if (c.part() == Part.ROTOR) roof = c.y();
            x0 = Math.min(x0, c.x());
            z0 = Math.min(z0, c.z());
            x1 = Math.max(x1, c.x());
            z1 = Math.max(z1, c.z());
        }
        if (roof == Integer.MIN_VALUE) return;
        for (BlockPos q : BlockPos.betweenClosed(b[0] - 1, roof - 3, b[2] - 1, b[3] + 1, b[4] + 2, b[5] + 1)) {
            boolean inside = q.getX() >= x0 && q.getX() <= x1 && q.getZ() >= z0 && q.getZ() <= z1;
            if (inside && q.getY() <= roof) continue;
            BlockState s = level.getBlockState(q);
            if (s.is(ModBlocks.BLIGHT_CHITIN_STAIRS.get()) || s.is(ModBlocks.BLIGHT_CHITIN_SLAB.get())
                    || ((!inside && q.getY() > roof - 3 || inside && q.getY() > roof)
                        && (s.is(ModBlocks.BLIGHT_PLATING.get()) || s.is(ModBlocks.BLIGHT_PILLAR.get())))) {
                p.remember(q, s);
                level.setBlock(q, Blocks.AIR.defaultBlockState(), 2 | 16);
            }
        }
    }

    /** A street's middle line: a conduit laid flush where the road is. */
    private static List<Takeover.Cell> street(ServerLevel level, int[] b) {
        List<Takeover.Cell> out = new ArrayList<>();
        for (int[] c : Takeover.road(b[0], b[2], b[3], b[5])) {
            int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, c[0], c[1]) - 1;
            BlockState s = level.getBlockState(new BlockPos(c[0], y, c[1]));
            if (s.is(Blocks.DIRT_PATH) || s.is(Blocks.GRAVEL) || s.is(BlockTags.DIRT) || s.is(Blocks.SANDSTONE) || s.is(Blocks.SAND))
                out.add(new Takeover.Cell(c[0], y, c[1], Part.PIPE, Takeover.Over.ANY));
        }
        return out;
    }

    /** A lone tree as a Mast's footing: its crown kept only on the Hive's spokes, a rotor round its trunk, a lens on top. */
    private static List<Takeover.Cell> tree(ServerLevel level, Hives.Hive h, int[] b) {
        List<Takeover.Cell> out = new ArrayList<>();
        HivePlan.Plan plan = HiveWorks.plan(h);
        int tx = (b[0] + b[3]) / 2, tz = (b[2] + b[5]) / 2;
        int topLog = b[1];
        for (int y = b[1]; y <= b[4]; y++) if (level.getBlockState(new BlockPos(tx, y, tz)).is(ModBlocks.BLIGHT_PILLAR.get())) topLog = y;
        for (BlockPos q : BlockPos.betweenClosed(b[0], b[1], b[2], b[3], b[4], b[5])) {
            if (!level.getBlockState(q).is(ModBlocks.BLIGHT_TRUSS.get())) continue;
            if (!Takeover.onSpoke(q.getX() - tx, q.getZ() - tz, plan.order(), plan.turn(), 0.8))
                out.add(new Takeover.Cell(q.getX(), q.getY(), q.getZ(), Part.AIR, Takeover.Over.ANY));
        }
        int mid = b[1] + Math.max(1, (topLog - b[1]) / 2);
        out.add(new Takeover.Cell(tx, mid, tz, Part.ROTOR, Takeover.Over.ANY));
        out.add(new Takeover.Cell(tx, topLog + 1, tz, Part.LENS, Takeover.Over.ANY));
        return out;
    }

    /** Lays one reorganised cell, if it may go there. */
    private static boolean lay(ServerLevel level, Hives.Hive h, Place p, Takeover.Cell c) {
        BlockPos pos = new BlockPos(c.x(), c.y(), c.z());
        if (!level.isLoaded(pos)) return false;
        BlockState s = level.getBlockState(pos);
        if (s.getBlock() instanceof DoorBlock || s.is(ModBlocks.BLIGHT_HEART.get()) || HiveWorks.guarded(level, pos, s) && !HiveWorks.works(s)) return false;
        switch (c.over()) {
            case SOLID -> {
                if (s.isAir() || s.is(ModBlocks.BLIGHT_MEMBRANE.get()) || !s.isCollisionShapeFullBlock(level, pos) && !(s.getBlock() instanceof StairBlock)) return false;
            }
            case EMPTY -> {
                if (!s.isAir()) return false;
            }
            case ANY -> {}
        }
        BlockState to = c.part() == Part.AIR ? Blocks.AIR.defaultBlockState() : HiveWorks.block(c.part(), h.aspect.ordinal());
        if (s == to) return false;
        if (com.jams.relicforge.realm.PlacedBlocks.get(level).spared(pos) || !allowed(level, pos, s)) return false;
        p.remember(pos, s);
        level.setBlock(pos, to, 3);
        if (level.getRandom().nextInt(2) == 0) SceneFx.tint(level, h.aspect.colour, SceneVerb.BURST, SceneLook.CHITIN, new Vec3(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5), 0.45f, 1); // was HiveWorks.dust(h)
        return true;
    }

    // --- when its Hive dies (rf501, rf544) -----------------------------------------------------------------------

    /**
     * The Hive is dead: every place it took goes back as it was (trees since rf501; villages and mineshafts too since
     * rf544, and their remembered blocks are restored). What it changed before it kept a record (a place taken before
     * then) is turned back into the nearest plain block ({@link #standIn}) or cleared. Nothing in {@code others} (a
     * living Hive's Works) is touched. Its villagers aren't given back.
     */
    static void collapse(ServerLevel level, Hives hs, Hives.Hive h, it.unimi.dsi.fastutil.longs.LongSet others) {
        for (Place p : h.places) {
            if (p.phase == Takeover.Phase.FOUND) continue;
            for (var e : p.was.entrySet()) if (!others.contains((long) e.getKey())) hs.restore(e.getKey(), e.getValue());
            for (int[] b : p.boxes) {
                // A box's top and the space round it: a lens set on a tree's crown, a roof's overhang.
                for (BlockPos q : BlockPos.betweenClosed(b[0] - 1, b[1], b[2] - 1, b[3] + 1, b[4] + 2, b[5] + 1)) {
                    long k = q.asLong();
                    if (p.was.containsKey(k) || others.contains(k)) continue;
                    if (level.isLoaded(q) && !taken(level.getBlockState(q))) continue;
                    hs.revert(q);
                }
            }
        }
    }

    /** Whether a block is one a takeover or a Hive leaves: its Works' blocks, the chitin stairs, slabs and walls, veins, resin. */
    static boolean taken(BlockState s) {
        return HiveWorks.works(s) || Hives.leftover(s) || s.is(ModBlocks.BLIGHT_CHITIN_STAIRS.get()) || s.is(ModBlocks.BLIGHT_CHITIN_SLAB.get())
                || s.is(ModBlocks.BLIGHT_CHITIN_WALL.get());
    }

    /**
     * The plain block a taken one goes back to when nothing remembers what it was (rf544): the reverse of
     * {@link Takeover#into}, in the wood and stone of the land round it (spruce in the cold and the taiga, acacia on the
     * savanna, sandstone in the desert, oak and cobblestone elsewhere). What has no plain twin (rotors, grilles, glyphs,
     * trusses, veins, resin, defences) is cleared.
     */
    static BlockState standIn(ServerLevel level, BlockPos pos, BlockState s) {
        var biome = level.getBiome(pos);
        boolean desert = biome.is(net.minecraft.world.level.biome.Biomes.DESERT);
        boolean cold = biome.is(net.minecraftforge.common.Tags.Biomes.IS_SNOWY)
                || biome.is(net.minecraft.tags.BiomeTags.IS_TAIGA);
        boolean savanna = biome.is(net.minecraft.tags.BiomeTags.IS_SAVANNA);
        Block log = cold ? Blocks.SPRUCE_LOG : savanna ? Blocks.ACACIA_LOG : Blocks.OAK_LOG;
        Block planks = cold ? Blocks.SPRUCE_PLANKS : savanna ? Blocks.ACACIA_PLANKS : Blocks.OAK_PLANKS;
        Block fence = cold ? Blocks.SPRUCE_FENCE : savanna ? Blocks.ACACIA_FENCE : Blocks.OAK_FENCE;
        BlockState out;
        if (s.is(ModBlocks.BLIGHT_PILLAR.get())) out = log.defaultBlockState().trySetValue(BlockStateProperties.AXIS,
                s.hasProperty(BlockStateProperties.AXIS) ? s.getValue(BlockStateProperties.AXIS) : Direction.Axis.Y);
        else if (s.is(ModBlocks.BLIGHT_PLATING.get())) out = planks.defaultBlockState();
        else if (s.is(ModBlocks.BLIGHT_CHITIN.get())) out = (desert ? Blocks.SMOOTH_SANDSTONE : Blocks.COBBLESTONE).defaultBlockState();
        else if (s.is(ModBlocks.BLIGHT_CHITIN_STAIRS.get())) out = (desert ? Blocks.SANDSTONE_STAIRS : Blocks.COBBLESTONE_STAIRS).withPropertiesOf(s);
        else if (s.is(ModBlocks.BLIGHT_CHITIN_SLAB.get())) out = (desert ? Blocks.SANDSTONE_SLAB : Blocks.COBBLESTONE_SLAB).withPropertiesOf(s);
        else if (s.is(ModBlocks.BLIGHT_CHITIN_WALL.get())) out = (desert ? Blocks.SANDSTONE_WALL : Blocks.COBBLESTONE_WALL).defaultBlockState();
        else if (s.is(ModBlocks.BLIGHT_STRUT.get())) out = fence.defaultBlockState();
        else if (s.is(ModBlocks.BLIGHT_MEMBRANE.get())) out = Blocks.GLASS_PANE.defaultBlockState();
        else if (s.is(ModBlocks.BLIGHT_COMB.get())) out = Blocks.HAY_BLOCK.defaultBlockState();
        else if (s.is(ModBlocks.BLIGHT_LENS.get())) out = Blocks.LANTERN.defaultBlockState()
                .setValue(LanternBlock.HANGING, !level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP));
        else if (s.is(ModBlocks.BLIGHT_PIPE.get())) out = Blocks.DIRT_PATH.defaultBlockState();
        else out = Blocks.AIR.defaultBlockState();
        return out.isAir() ? out : Block.updateFromNeighbourShapes(out, level, pos);
    }

    /**
     * /relicforge blight cleanup (rf544): what Hives that died before they cleaned up after themselves left round
     * {@code at}, within {@code r} blocks: their Works' blocks, veins, resin and taken places, turned back into plain
     * blocks ({@link #standIn}) or cleared. Leaves alone every block a player set, anything near a living Hive (its
     * Works, its takeovers, its Convergence), Hold floors, Hearts and Seals. Loaded chunks only. Returns the blocks changed.
     */
    public static int cleanup(ServerLevel level, BlockPos at, int r) {
        if (level.dimension().equals(com.jams.relicforge.dimension.ModDimensions.POCKET)
                || level.dimension().equals(com.jams.relicforge.blight.annex.Breaches.ANNEX)) return 0;
        var placed = com.jams.relicforge.realm.PlacedBlocks.get(level);
        List<Hives.Hive> alive = new ArrayList<>(Hives.of(level).all());
        int changed = 0;
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        for (int cx = (at.getX() - r) >> 4; cx <= (at.getX() + r) >> 4; cx++) {
            for (int cz = (at.getZ() - r) >> 4; cz <= (at.getZ() + r) >> 4; cz++) {
                var chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                var sections = chunk.getSections();
                for (int si = 0; si < sections.length; si++) {
                    var section = sections[si];
                    if (section.hasOnlyAir() || !section.getStates().maybeHas(Takeovers::taken)) continue;
                    int y0 = level.getSectionYFromSectionIndex(si) << 4;
                    for (int i = 0; i < 4096; i++) {
                        int lx = i & 15, lz = (i >> 4) & 15, ly = i >> 8;
                        BlockState b = section.getBlockState(lx, ly, lz);
                        if (!taken(b) || b.is(ModBlocks.BLIGHT_HEART.get()) || b.is(ModBlocks.BLIGHT_SEAL.get())) continue;
                        q.set((cx << 4) + lx, y0 + ly, (cz << 4) + lz);
                        if (Math.abs(q.getX() - at.getX()) > r || Math.abs(q.getZ() - at.getZ()) > r || placed.placed(q)) continue;
                        boolean near = false;
                        for (Hives.Hive h : alive) {
                            double dx = h.heart.getX() - q.getX(), dz = h.heart.getZ() - q.getZ(), keep = h.radius() + HivePlan.MAST_REACH + 32;
                            if (dx * dx + dz * dz <= keep * keep) near = true;
                        }
                        if (near || Holds.within(level, q)) continue;
                        BlockState to = standIn(level, q, b);
                        if (to == b) continue;
                        level.setBlock(q, to, 2 | 16);
                        changed++;
                    }
                }
            }
        }
        return changed;
    }

    // --- echoes (the Works design section 6) --------------------------------------------------------------------

    /** The most echoes one village keeps walking. */
    static final int ECHOES = 8;

    /**
     * A taken village keeps its routines in lattice (every tick while someone is near): its echoes walk home to work and
     * back, its bell (now a lens) rings at noon, its doors open and close on the hour, its chimneys smoke in the Hive's
     * light.
     */
    static void echoes(ServerLevel level, Hives.Hive h, long now) {
        long day = level.getDayTime() % 24000;
        for (Place p : h.places) {
            if (p.kind != Takeover.Kind.VILLAGE || p.phase.ordinal() < Takeover.Phase.TRANSMUTED.ordinal()) continue;
            net.minecraft.world.phys.Vec3 c = centre(p);
            if (level.getNearestPlayer(c.x, c.y, c.z, 80, false) == null) continue;
            if (Math.floorMod(now + p.id, 100) == 0) walkers(level, h, p);
            if (day == 6000) for (long b : p.bells) {
                BlockPos at = BlockPos.of(b);
                for (int i = 0; i < 3; i++) level.playSound(null, at, SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 2f, 0.5f + 0.25f * i);
            }
            if (day % 1000 == 0 || day % 1000 == 40) {
                boolean open = day % 1000 == 0;
                for (long d : p.doors) {
                    BlockPos at = BlockPos.of(d);
                    BlockState s = level.getBlockState(at);
                    if (s.getBlock() instanceof DoorBlock door && level.isLoaded(at)) door.setOpen(null, level, s, at, open);
                }
            }
            if (now % 8 == 0) for (long ch : p.chimneys) {
                BlockPos at = BlockPos.of(ch);
                SceneFx.tint(level, h.aspect.colour, SceneVerb.BURST, SceneLook.CHITIN, new Vec3(at.getX() + 0.5, at.getY() + 1.5 + level.getRandom().nextDouble() * 3, at.getZ() + 0.5), 0.225f, 1); // was HiveWorks.dust(h)
            }
        }
    }

    /** Keeps a village's echoes walking: one for each who lived there (or each bed), up to {@link #ECHOES}. */
    private static void walkers(ServerLevel level, Hives.Hive h, Place p) {
        int want = Math.min(ECHOES, Math.max(p.villagers, p.homes.size()));
        if (want == 0 || p.homes.isEmpty()) return;
        net.minecraft.world.phys.Vec3 c = centre(p);
        List<com.jams.relicforge.entity.BlightEcho> have = level.getEntitiesOfClass(com.jams.relicforge.entity.BlightEcho.class,
                new AABB(BlockPos.containing(c)).inflate(64), e -> e.place == p.id);
        for (int i = have.size(); i < want; i++) {
            com.jams.relicforge.entity.BlightEcho e = com.jams.relicforge.registry.ModEntities.BLIGHT_ECHO.get().create(level);
            if (e == null) return;
            BlockPos home = BlockPos.of(p.homes.get(i % p.homes.size()));
            BlockPos work = p.works.isEmpty() ? home : BlockPos.of(p.works.get(i % p.works.size()));
            BlockPos bell = p.bells.isEmpty() ? BlockPos.ZERO : BlockPos.of(p.bells.get(0));
            e.setup(h.id, p.id, home, work, bell, h.aspect.colour);
            BlockPos at = home;
            e.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360, 0);
            level.addFreshEntity(e);
        }
    }

    static net.minecraft.world.phys.Vec3 centre(Place p) {
        int[] b = p.boxes.get(Math.min(p.box, p.boxes.size() - 1));
        return new net.minecraft.world.phys.Vec3((b[0] + b[3]) / 2.0, (b[1] + b[4]) / 2.0, (b[2] + b[5]) / 2.0);
    }

    /** How many places of a kind it has finished taking over. */
    static int done(Hives.Hive h, Takeover.Kind kind) {
        int n = 0;
        for (Place p : h.places) if (p.kind == kind && p.phase == Takeover.Phase.DONE) n++;
        return n;
    }

    /** For /relicforge blight hives and /relicforge blight takeover. */
    static String report(Hives.Hive h) {
        if (h.places.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (Place p : h.places) sb.append(' ').append(p.kind.name().toLowerCase(java.util.Locale.ROOT)).append('(')
                .append(p.phase.name().toLowerCase(java.util.Locale.ROOT)).append(')');
        return sb.toString();
    }

    /** /relicforge blight takeover: looks now, then hurries the current place on (skips the settling wait). */
    public static String debug(ServerLevel level, Hives.Hive h) {
        long now = level.getGameTime();
        int found = look(level, h, now);
        for (Place p : h.places) {
            if (p.phase == Takeover.Phase.TRANSMUTED) p.since = now - Takeover.SETTLE;
            if (p.phase != Takeover.Phase.DONE) break;
        }
        Hives.of(level).setDirty();
        return "Found " + found + "; places:" + (h.places.isEmpty() ? " none" : report(h));
    }
}
