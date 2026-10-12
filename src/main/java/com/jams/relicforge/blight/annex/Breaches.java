package com.jams.relicforge.blight.annex;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.blight.Hives;
import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.annex.AnnexPlan;
import com.jams.relicforge.core.blight.annex.AnnexRegions;
import com.jams.relicforge.core.blight.works.SealFrame;
import com.jams.relicforge.dimension.DimensionTravel;
import com.jams.relicforge.dimension.ModDimensions;
import com.jams.relicforge.registry.ModBlocks;
import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.RegistryObject;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The Annex's Breaches (part 5, project file blight/blight-annex-design.md sections 2.1 and 3; step 1): which regions
 * are open, on which cells, from which keys; the Breach Gates open in the world; who went in where. A region opens when
 * a key is used on a gate, stays while anyone is in it, and closes once it has stood empty for {@link #CLOSE_AFTER}
 * ticks. A closed region's cell is never drawn again, and its files are deleted the next time the server starts.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Breaches extends SavedData {
    private static final String NAME = RelicForge.MODID + "_annex";

    public static final ResourceKey<Level> ANNEX = ResourceKey.create(Registries.DIMENSION, RelicForge.id("annex"));

    public static final RegistryObject<Codec<? extends ChunkGenerator>> GENERATOR =
            ModDimensions.CHUNK_GENERATORS.register("annex", () -> AnnexChunkGenerator.CODEC);

    /** How long an open gate stays open (ticks), and how long a region may stand empty before it closes. */
    public static final int GATE_OPEN = 1200, CLOSE_AFTER = 600;
    /** A region nobody ever entered closes after this long. */
    public static final int UNENTERED = 2400;

    /** The open regions' plans by cell, for the chunk generator (any thread). */
    private static final Map<Integer, Plan> PLANS = new ConcurrentHashMap<>();

    /** What the generator needs of a region: its plan, and the kinds of creature its Index shows (answer 63A). */
    public record Plan(AnnexPlan plan, List<String> kinds) {}

    /** Registers the generator and the dimension's keeper (class loading does it). */
    public static void init() {
        DimensionTravel.register(ANNEX, Breaches::rescue);
    }

    /** The plan of the open region on a cell, or null. */
    @Nullable
    public static Plan plan(int cell) {
        return PLANS.get(cell);
    }

    /** The Hive id the creatures of a region's cell belong to: the whole world is one mind, but each region its own front. */
    public static long hive(int cell) {
        return 0x7A00_0000_0000_0000L | cell;
    }

    // --- state ----------------------------------------------------------------------------------------------------

    public static final class Region {
        public final int cell;
        public final long seed;
        public final int tier;
        public final List<String> kinds;
        public final long opened;
        public final Set<UUID> party = new HashSet<>();
        boolean entered;
        int empty;

        Region(int cell, long seed, int tier, List<String> kinds, long opened) {
            this.cell = cell;
            this.seed = seed;
            this.tier = tier;
            this.kinds = List.copyOf(kinds);
            this.opened = opened;
        }

        public AnnexPlan plan() {
            Plan p = PLANS.get(cell);
            return p != null ? p.plan() : AnnexPlan.of(seed, tier, cell);
        }

        /** Where a party member stands on landing, in the world. */
        public Vec3 landing() {
            int[] c = AnnexRegions.centre(cell), l = AnnexPlan.landing();
            return new Vec3(c[0] + l[0] + 0.5, l[1], c[1] + l[2] + 0.5);
        }

        public BlockPos exit() {
            int[] c = AnnexRegions.centre(cell), e = AnnexPlan.exit();
            return new BlockPos(c[0] + e[0], e[1], c[1] + e[2]);
        }

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putInt("Cell", cell);
            t.putLong("Seed", seed);
            t.putInt("Tier", tier);
            ListTag k = new ListTag();
            for (String s : kinds) k.add(StringTag.valueOf(s));
            t.put("Kinds", k);
            t.putLong("Opened", opened);
            ListTag p = new ListTag();
            for (UUID u : party) p.add(StringTag.valueOf(u.toString()));
            t.put("Party", p);
            t.putBoolean("Entered", entered);
            t.putInt("Empty", empty);
            return t;
        }

        static Region load(CompoundTag t) {
            List<String> kinds = new ArrayList<>();
            for (Tag s : t.getList("Kinds", Tag.TAG_STRING)) kinds.add(s.getAsString());
            Region r = new Region(t.getInt("Cell"), t.getLong("Seed"), t.getInt("Tier"), kinds, t.getLong("Opened"));
            for (Tag s : t.getList("Party", Tag.TAG_STRING)) {
                try {
                    r.party.add(UUID.fromString(s.getAsString()));
                } catch (IllegalArgumentException ignored) {
                }
            }
            r.entered = t.getBoolean("Entered");
            r.empty = t.getInt("Empty");
            return r;
        }
    }

    /** A Breach Gate standing open: where, until when, onto which region. */
    public static final class Gate {
        public final ResourceKey<Level> dim;
        public final BlockPos pos;
        public final int cell;
        public final long until;
        /** The frame blocks it grew (only into air), so it takes down only those. */
        final List<Long> grown = new ArrayList<>();

        Gate(ResourceKey<Level> dim, BlockPos pos, int cell, long until) {
            this.dim = dim;
            this.pos = pos;
            this.cell = cell;
            this.until = until;
        }

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putString("Dim", dim.location().toString());
            t.putLong("Pos", pos.asLong());
            t.putInt("Cell", cell);
            t.putLong("Until", until);
            t.putLongArray("Grown", grown.stream().mapToLong(Long::longValue).toArray());
            return t;
        }

        static Gate load(CompoundTag t) {
            ResourceLocation dim = ResourceLocation.tryParse(t.getString("Dim"));
            Gate g = new Gate(ResourceKey.create(Registries.DIMENSION, dim == null ? Level.OVERWORLD.location() : dim),
                    BlockPos.of(t.getLong("Pos")), t.getInt("Cell"), t.getLong("Until"));
            for (long p : t.getLongArray("Grown")) g.grown.add(p);
            return g;
        }
    }

    private final List<Region> regions = new ArrayList<>();
    private final List<Gate> gates = new ArrayList<>();
    /** Closed regions' cells whose files are still to be deleted. */
    private final List<Integer> closed = new ArrayList<>();
    private int nextCell;

    public static Breaches of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(Breaches::load, Breaches::new, NAME);
    }

    private static Breaches load(CompoundTag t) {
        Breaches b = new Breaches();
        b.nextCell = t.getInt("NextCell");
        for (Tag r : t.getList("Regions", Tag.TAG_COMPOUND)) b.regions.add(Region.load((CompoundTag) r));
        for (Tag g : t.getList("Gates", Tag.TAG_COMPOUND)) b.gates.add(Gate.load((CompoundTag) g));
        for (int c : t.getIntArray("Closed")) b.closed.add(c);
        return b;
    }

    @Override
    public CompoundTag save(CompoundTag t) {
        t.putInt("NextCell", nextCell);
        ListTag r = new ListTag();
        for (Region x : regions) r.add(x.save());
        t.put("Regions", r);
        ListTag g = new ListTag();
        for (Gate x : gates) g.add(x.save());
        t.put("Gates", g);
        t.putIntArray("Closed", closed.stream().mapToInt(Integer::intValue).toArray());
        return t;
    }

    public List<Region> regions() {
        return List.copyOf(regions);
    }

    @Nullable
    public Region region(int cell) {
        for (Region r : regions) if (r.cell == cell) return r;
        return null;
    }

    /** The open region a position in the Annex lies in, or null. */
    @Nullable
    public Region at(BlockPos pos) {
        int cell = AnnexRegions.cell(pos.getX(), pos.getZ());
        Region r = cell < 0 ? null : region(cell);
        return r != null && AnnexRegions.inside(cell, pos.getX(), pos.getZ()) ? r : null;
    }

    @Nullable
    public Gate gate(ResourceKey<Level> dim, BlockPos pos) {
        for (Gate g : gates) if (g.dim.equals(dim) && g.pos.equals(pos)) return g;
        return null;
    }

    // --- opening, going in, coming out ----------------------------------------------------------------------------

    /** Opens a fresh region of the Annex for a key of {@code tier} and {@code seed}. */
    public Region open(MinecraftServer server, long seed, int tier) {
        Region r = new Region(nextCell++, seed, Math.max(1, tier), indexKinds(server), server.overworld().getGameTime());
        regions.add(r);
        PLANS.put(r.cell, new Plan(AnnexPlan.of(r.seed, r.tier, r.cell), r.kinds));
        setDirty();
        return r;
    }

    /**
     * The kinds of creature the Annex's Index shows and prints (answer 63A): what the Hives of this world have eaten,
     * else the commonest prey.
     */
    static List<String> indexKinds(MinecraftServer server) {
        LinkedHashSet<String> kinds = new LinkedHashSet<>();
        for (ResourceKey<Level> dim : List.of(Level.OVERWORLD, Level.NETHER, Level.END)) {
            ServerLevel level = server.getLevel(dim);
            if (level == null) continue;
            for (Hives.Hive h : Hives.of(level).all()) kinds.addAll(h.eaten());
        }
        if (kinds.isEmpty()) kinds.addAll(List.of("minecraft:zombie", "minecraft:skeleton", "minecraft:spider", "minecraft:cow", "minecraft:wolf"));
        return new ArrayList<>(kinds);
    }

    /**
     * A key is used on a gate: a fresh region opens behind it, and the gate stands open for {@link #GATE_OPEN} ticks,
     * its frame grown round it. False if it's already open.
     */
    public boolean openGate(ServerLevel level, BlockPos pos, long seed, int tier) {
        if (gate(level.dimension(), pos) != null) return false;
        Region r = open(level.getServer(), seed, tier);
        Gate g = new Gate(level.dimension(), pos, r.cell, level.getGameTime() + GATE_OPEN);
        gates.add(g);
        BlockState s = level.getBlockState(pos);
        if (s.is(ModBlocks.BREACH_GATE.get())) level.setBlock(pos, s.setValue(BreachGateBlock.OPEN, true), 3);
        grow(level, g);
        level.playSound(null, pos, SoundEvents.END_PORTAL_SPAWN, SoundSource.BLOCKS, 1.2f, 0.6f);
        setDirty();
        return true;
    }

    /** A player crouches on an open gate: through it, into its region. */
    public static void enter(ServerPlayer p, BlockPos gatePos) {
        Breaches b = of(p.server);
        Gate g = b.gate(p.level().dimension(), gatePos);
        if (g == null || p.level().getGameTime() >= g.until) return;
        Region r = b.region(g.cell);
        if (r == null) return;
        enter(p, r);
    }

    /** Sends a player into a region, onto its Beachhead. */
    public static boolean enter(ServerPlayer p, Region r) {
        ServerLevel annex = p.server.getLevel(ANNEX);
        if (annex == null) return false;
        Breaches b = of(p.server);
        flash(p.serverLevel(), p.position());
        Vec3 at = r.landing();
        if (!DimensionTravel.send(p, ANNEX, at, (float) Math.toDegrees(r.plan().heart()) - 90)) return false;
        r.party.add(p.getUUID());
        r.entered = true;
        r.empty = 0;
        b.setDirty();
        flash(annex, at);
        p.displayClientMessage(Component.translatable("annex.relicforge.arrived", r.tier, AnnexPlan.strain(r.tier)), true);
        return true;
    }

    /** A player crouches on a way out: home, to where they came in from. */
    public static void leave(ServerPlayer p, BlockPos exit) {
        if (!p.level().dimension().equals(ANNEX)) return;
        flash(p.serverLevel(), p.position());
        DimensionTravel.returnHome(p);
        flash(p.serverLevel(), p.position());
        p.displayClientMessage(Component.translatable("annex.relicforge.extracted"), true);
    }

    /** Logging in (or falling) in the Annex: back onto the Beachhead of the region you were in, if it is still open. */
    @Nullable
    private static Vec3 rescue(ServerPlayer p) {
        Region r = of(p.server).at(p.blockPosition());
        return r == null ? null : r.landing();
    }

    private static void flash(ServerLevel level, Vec3 at) {
        int c = Aspect.ANNEX.colour;
        DustParticleOptions dust = new DustParticleOptions(new Vector3f(((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f), 1.8f);
        level.sendParticles(dust, at.x, at.y + 1, at.z, 50, 0.5, 1, 0.5, 0);
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, at.x, at.y + 1, at.z, 60, 0.4, 0.9, 0.4, 0.15);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.2f, 0.7f);
    }

    /** The seal's gate round an open Breach Gate: grown into open air when it opens, each block noted. */
    static void grow(ServerLevel level, Gate g) {
        int aspect = Aspect.ANNEX.ordinal();
        for (SealFrame.Cell c : SealFrame.cells()) {
            if (c.floor()) continue; // the player's floor stays theirs
            BlockPos q = g.pos.offset(c.dx(), c.dy(), c.dz());
            if (!level.getBlockState(q).isAir()) continue;
            level.setBlock(q, com.jams.relicforge.blight.HiveWorks.block(c.part(), aspect), 3);
            g.grown.add(q.asLong());
        }
    }

    /** The gate shuts: what it grew comes down (only those blocks, and only while they're still the Blight's). */
    static void shrink(ServerLevel level, Gate g) {
        for (long l : g.grown) {
            BlockPos q = BlockPos.of(l);
            if (level.isLoaded(q) && net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level.getBlockState(q).getBlock()).getPath().startsWith("blight_"))
                level.removeBlock(q, false);
        }
        g.grown.clear();
    }

    // --- ticking --------------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % 20 != 0) return;
        Breaches b = of(server);
        long now = server.overworld().getGameTime();
        boolean dirty = false;
        for (Gate g : List.copyOf(b.gates)) {
            ServerLevel level = server.getLevel(g.dim);
            if (level != null && level.isLoaded(g.pos)) {
                BlockState s = level.getBlockState(g.pos);
                if (!s.is(ModBlocks.BREACH_GATE.get())) {
                    b.gates.remove(g); // broken while open
                    shrink(level, g);
                    dirty = true;
                    continue;
                }
                glow(level, g.pos, now);
            }
            if (now < g.until) continue;
            // Shut: put out once its chunk is loaded (an open gate nobody is near waits for someone to come back to it).
            if (level != null && !level.isLoaded(g.pos)) continue;
            b.gates.remove(g);
            dirty = true;
            if (level != null) {
                BlockState s = level.getBlockState(g.pos);
                if (s.is(ModBlocks.BREACH_GATE.get())) level.setBlock(g.pos, s.setValue(BreachGateBlock.OPEN, false), 3);
                shrink(level, g);
                level.playSound(null, g.pos, SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 1.2f, 0.6f);
            }
        }
        ServerLevel annex = server.getLevel(ANNEX);
        for (Region r : List.copyOf(b.regions)) {
            boolean anyone = false;
            if (annex != null) {
                for (ServerPlayer p : annex.players()) {
                    if (AnnexRegions.cell(p.getBlockX(), p.getBlockZ()) == r.cell) {
                        anyone = true;
                        break;
                    }
                }
            }
            if (anyone) {
                if (r.empty != 0) dirty = true;
                r.empty = 0;
                continue;
            }
            r.empty += 20;
            boolean gateOpen = b.gates.stream().anyMatch(g -> g.cell == r.cell && now < g.until);
            if (gateOpen) continue;
            if ((r.entered && r.empty >= CLOSE_AFTER) || (!r.entered && now - r.opened >= UNENTERED)) {
                b.close(r);
                dirty = true;
            }
        }
        if (dirty) b.setDirty();
        if (annex != null) AnnexLife.tick(annex, b);
    }

    /** Closes a region: it is gone, and its cell's files go at the next start. */
    void close(Region r) {
        regions.remove(r);
        PLANS.remove(r.cell);
        closed.add(r.cell);
        setDirty();
    }

    /** Debug: closes every region now (players inside are sent home first). */
    public int closeAll(MinecraftServer server) {
        ServerLevel annex = server.getLevel(ANNEX);
        if (annex != null) for (ServerPlayer p : List.copyOf(annex.players())) DimensionTravel.returnHome(p);
        int n = regions.size();
        for (Region r : List.copyOf(regions)) close(r);
        return n;
    }

    /** The light in an open gate: a spiral of the Annex's blue rising out of it. */
    private static void glow(ServerLevel level, BlockPos pos, long t) {
        if (level.getNearestPlayer(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 40, false) == null) return;
        int c = Aspect.ANNEX.colour;
        DustParticleOptions dust = new DustParticleOptions(new Vector3f(((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f), 1.3f);
        for (int i = 0; i < 20; i += 4) {
            long tt = t + i;
            for (int arm = 0; arm < 3; arm++) {
                double a = tt * 0.3 + arm * Math.PI * 2 / 3, h = (tt * 0.04 + arm / 3.0) % 1.0, r = 0.25 + 0.75 * h;
                level.sendParticles(dust, pos.getX() + 0.5 + Math.cos(a) * r, pos.getY() + 1 + h * (SealFrame.CROWN - 1.2),
                        pos.getZ() + 0.5 + Math.sin(a) * r, 1, 0, 0, 0, 0);
            }
        }
        level.sendParticles(ParticleTypes.END_ROD, pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5, 2, 0.1, 0.1, 0.1, 0.05);
    }

    // --- the server's life ----------------------------------------------------------------------------------------

    /** The server is up: the open regions' plans go to the generator, and closed regions' files are deleted. */
    @SubscribeEvent
    public static void onStarted(ServerStartedEvent event) {
        MinecraftServer server = event.getServer();
        Breaches b = of(server);
        PLANS.clear();
        for (Region r : b.regions) PLANS.put(r.cell, new Plan(AnnexPlan.of(r.seed, r.tier, r.cell), r.kinds));
        if (b.closed.isEmpty()) return;
        Path dim = server.getWorldPath(LevelResource.ROOT).resolve("dimensions").resolve(RelicForge.MODID).resolve("annex");
        for (int cell : b.closed) {
            int[] f = AnnexRegions.files(cell);
            for (String folder : List.of("region", "entities", "poi")) {
                for (int x = f[0]; x <= f[2]; x++) {
                    for (int z = f[1]; z <= f[3]; z++) {
                        try {
                            Files.deleteIfExists(dim.resolve(folder).resolve("r." + x + "." + z + ".mca"));
                        } catch (IOException e) {
                            RelicForge.LOGGER.warn("Couldn't delete a closed Annex region's file r.{}.{}.mca: {}", x, z, e.toString());
                        }
                    }
                }
            }
        }
        b.closed.clear();
        b.setDirty();
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event) {
        PLANS.clear();
    }
}
