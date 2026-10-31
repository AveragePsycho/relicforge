package com.jams.relicforge.blight.annex;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.blight.Hives;
import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.annex.AnnexPlan;
import com.jams.relicforge.core.blight.annex.AnnexRegions;
import com.jams.relicforge.core.blight.annex.AnnexRules;
import com.jams.relicforge.core.blight.annex.Attention;
import com.jams.relicforge.core.blight.annex.AnnexRecords;
import com.jams.relicforge.core.blight.annex.KeyRisk;
import com.jams.relicforge.core.blight.ledger.LedgerView;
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
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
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
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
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
 * ticks. A closed region's cell is never drawn again, and its files are deleted once its chunks have gone
 * ({@link #DELETE_AFTER}), or at the next start if they couldn't be then.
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
    /** A party member who logs out inside keeps their region open this long (ticks), so a crash or a dropped link loses nothing. */
    public static final int AWAY_GRACE = 12000;
    /** Above this, a player is over the Ward's top. */
    static final int WARD_TOP = 250;
    /** After going through a gate or a way out, a player can't go through another for this long (ticks). */
    static final int TRAVEL_COOLDOWN = 60;
    /** When each player last went through a gate or a way out (server ticks; not saved). */
    private static final Map<UUID, Integer> LAST_TRAVEL = new ConcurrentHashMap<>();

    /** A closed region's files are deleted this long after it closes (ticks), once none of its chunks is loaded. */
    static final int DELETE_AFTER = 1200;
    /** Closed regions' cells waiting for their files to go, and when each closed (overworld game time; not saved). */
    private static final Map<Integer, Long> CLOSING = new ConcurrentHashMap<>();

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
        /** The risks its key carried ({@link KeyRisk} bits, step 5). */
        public final int risks;
        public final List<String> kinds;
        public final long opened;
        public final Set<UUID> party = new HashSet<>();
        /** Party members who logged out inside, and when (game time). */
        final Map<UUID, Long> away = new HashMap<>();
        boolean entered;
        int empty;
        /** Blocks players placed here, oldest first, and when (step 2: the Annex takes them back). */
        final LinkedHashMap<Long, Long> placed = new LinkedHashMap<>();
        /** Of those, the ones placed from the player's own things (not haul): mined again, they stay theirs. */
        final Set<Long> placedOwn = new HashSet<>();
        /** Death caches waiting here: the region stays open for them. */
        final List<Cache> caches = new ArrayList<>();
        /** The lit Ward Lantern, if any, and when it burns out. */
        @Nullable BlockPos lantern;
        long lanternUntil;
        /** Its plan's chunk cache has been let go while it waits empty (not saved). */
        boolean rested;
        /** How much the Annex has noticed the party here (step 3). */
        Attention attention = new Attention();
        /** When the current Purge set off (-1: none yet), and how many have crossed before it. */
        long purgeStart = -1;
        int purgeN;
        /** When the Collapse began (-1: not yet); whether it has run its course. */
        long collapseStart = -1;
        boolean collapsed;
        /** Each site's state, by its place in the plan's list (step 4b); whether its Crown has been blinded. */
        final Map<Integer, AnnexSites.State> sites = new HashMap<>();
        boolean blind;
        /** The Hunters printed for this region (step 3). */
        final Set<UUID> hunters = new HashSet<>();
        /** Party members who have died here (step 5: One Life bars them; a clear without a death drops a second key). */
        final Set<UUID> fallen = new HashSet<>();
        /** Second Mind (step 5): its Construct, once made (it isn't made again). */
        @Nullable UUID mind;
        boolean mindMade;
        /** Its main site's keys have dropped. */
        boolean keyed;
        /** The deepest Underbelly floor its party has reached (step 6). */
        int deepest;
        /** Kernel Shards its Constructs have dropped (step 7: capped, so Hunters can't be farmed for them). */
        int shards;
        /** When the party first landed (game time; Second Mind wakes a minute after). */
        long landed = -1;

        public boolean has(KeyRisk k) {
            return KeyRisk.has(risks, k);
        }

        public Set<KeyRisk> riskSet() {
            return KeyRisk.of(risks);
        }

        /** Its strain before Attention's share: its tier's, and its key's risks' (step 5). */
        public int strain() {
            return AnnexPlan.strain(tier) + KeyRisk.strain(riskSet());
        }

        /** Whether a position lies in this region's lit Lantern's bubble. */
        boolean inBubble(BlockPos pos, long now) {
            if (lantern == null || AnnexRules.spent(lanternUntil, now)) return false;
            return AnnexRules.inBubble(pos.getX() - lantern.getX(), pos.getY() - lantern.getY(), pos.getZ() - lantern.getZ());
        }

        boolean inBubble(Vec3 at, long now) {
            if (lantern == null || AnnexRules.spent(lanternUntil, now)) return false;
            return AnnexRules.inBubble(at.x - lantern.getX() - 0.5, at.y - lantern.getY() - 0.5, at.z - lantern.getZ() - 0.5);
        }

        Region(int cell, long seed, int tier, int risks, List<String> kinds, long opened) {
            this.cell = cell;
            this.seed = seed;
            this.tier = tier;
            this.risks = risks;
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
            t.putInt("Risks", risks);
            ListTag k = new ListTag();
            for (String s : kinds) k.add(StringTag.valueOf(s));
            t.put("Kinds", k);
            t.putLong("Opened", opened);
            ListTag p = new ListTag();
            for (UUID u : party) p.add(StringTag.valueOf(u.toString()));
            t.put("Party", p);
            t.putBoolean("Entered", entered);
            t.putInt("Empty", empty);
            CompoundTag a = new CompoundTag();
            away.forEach((u, when) -> a.putLong(u.toString(), when));
            t.put("Away", a);
            long[] pl = new long[placed.size() * 2];
            int i = 0;
            for (Map.Entry<Long, Long> e : placed.entrySet()) {
                pl[i++] = e.getKey();
                pl[i++] = e.getValue();
            }
            t.putLongArray("Placed", pl);
            t.putLongArray("PlacedOwn", placedOwn.stream().mapToLong(Long::longValue).toArray());
            ListTag cs = new ListTag();
            for (Cache c : caches) cs.add(c.save());
            t.put("Caches", cs);
            if (lantern != null) t.putLong("Lantern", lantern.asLong());
            t.putLong("LanternUntil", lanternUntil);
            t.putDouble("Attention", attention.value());
            t.putLong("CutUntil", attention.cutUntil());
            t.putDouble("Step", attention.step());
            t.putLong("PurgeStart", purgeStart);
            t.putInt("PurgeN", purgeN);
            t.putLong("CollapseStart", collapseStart);
            t.putBoolean("Collapsed", collapsed);
            ListTag hs = new ListTag();
            for (UUID u : hunters) hs.add(StringTag.valueOf(u.toString()));
            t.put("Hunters", hs);
            CompoundTag ss = new CompoundTag();
            for (Map.Entry<Integer, AnnexSites.State> e : sites.entrySet()) ss.put(String.valueOf(e.getKey()), e.getValue().save());
            t.put("Sites", ss);
            t.putBoolean("Blind", blind);
            ListTag fs = new ListTag();
            for (UUID u : fallen) fs.add(StringTag.valueOf(u.toString()));
            t.put("Fallen", fs);
            if (mind != null) t.putUUID("Mind", mind);
            t.putBoolean("MindMade", mindMade);
            t.putBoolean("Keyed", keyed);
            t.putInt("Deepest", deepest);
            t.putInt("Shards", shards);
            t.putLong("Landed", landed);
            return t;
        }

        static Region load(CompoundTag t) {
            List<String> kinds = new ArrayList<>();
            for (Tag s : t.getList("Kinds", Tag.TAG_STRING)) kinds.add(s.getAsString());
            Region r = new Region(t.getInt("Cell"), t.getLong("Seed"), t.getInt("Tier"), t.getInt("Risks"), kinds, t.getLong("Opened"));
            for (Tag s : t.getList("Party", Tag.TAG_STRING)) {
                try {
                    r.party.add(UUID.fromString(s.getAsString()));
                } catch (IllegalArgumentException ignored) {
                }
            }
            r.entered = t.getBoolean("Entered");
            r.empty = t.getInt("Empty");
            long[] pl = t.getLongArray("Placed");
            for (int i = 0; i + 1 < pl.length; i += 2) r.placed.put(pl[i], pl[i + 1]);
            for (long l : t.getLongArray("PlacedOwn")) r.placedOwn.add(l);
            for (Tag c : t.getList("Caches", Tag.TAG_COMPOUND)) r.caches.add(Cache.load((CompoundTag) c));
            if (t.contains("Lantern")) r.lantern = BlockPos.of(t.getLong("Lantern"));
            r.lanternUntil = t.getLong("LanternUntil");
            r.attention = new Attention(t.getDouble("Attention"), t.getLong("CutUntil"), t.getDouble("Step"));
            r.purgeStart = t.contains("PurgeStart") ? t.getLong("PurgeStart") : -1;
            r.purgeN = t.getInt("PurgeN");
            r.collapseStart = t.contains("CollapseStart") ? t.getLong("CollapseStart") : -1;
            r.collapsed = t.getBoolean("Collapsed");
            for (Tag s : t.getList("Hunters", Tag.TAG_STRING)) {
                try {
                    r.hunters.add(UUID.fromString(s.getAsString()));
                } catch (IllegalArgumentException ignored) {
                }
            }
            CompoundTag ss = t.getCompound("Sites");
            for (String k : ss.getAllKeys()) {
                try {
                    r.sites.put(Integer.parseInt(k), AnnexSites.State.load(ss.getCompound(k)));
                } catch (NumberFormatException ignored) {
                }
            }
            r.blind = t.getBoolean("Blind");
            for (Tag s : t.getList("Fallen", Tag.TAG_STRING)) {
                try {
                    r.fallen.add(UUID.fromString(s.getAsString()));
                } catch (IllegalArgumentException ignored) {
                }
            }
            if (t.hasUUID("Mind")) r.mind = t.getUUID("Mind");
            r.mindMade = t.getBoolean("MindMade");
            r.keyed = t.getBoolean("Keyed");
            r.deepest = t.getInt("Deepest");
            r.shards = t.getInt("Shards");
            r.landed = t.contains("Landed") ? t.getLong("Landed") : r.opened;
            CompoundTag a = t.getCompound("Away");
            for (String k : a.getAllKeys()) {
                try {
                    r.away.put(UUID.fromString(k), a.getLong(k));
                } catch (IllegalArgumentException ignored) {
                }
            }
            return r;
        }
    }

    /** A dead player's cache in a region: where, whose, until when the region waits for it. */
    record Cache(BlockPos pos, UUID owner, long until) {
        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putLong("Pos", pos.asLong());
            t.putUUID("Owner", owner);
            t.putLong("Until", until);
            return t;
        }

        static Cache load(CompoundTag t) {
            return new Cache(BlockPos.of(t.getLong("Pos")), t.hasUUID("Owner") ? t.getUUID("Owner") : new UUID(0, 0), t.getLong("Until"));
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
    /** Shut gates with frame blocks still standing in unloaded chunks, taken down once loaded. */
    private final List<Gate> shutting = new ArrayList<>();
    /** Closed regions' cells whose files are still to be deleted. */
    private final List<Integer> closed = new ArrayList<>();
    private int nextCell;

    /** Secrets step 10: whether a Breach has ever been opened in this world (it then counts the Breach word cut). */
    public boolean everOpened() {
        return nextCell > 0 || !regions.isEmpty();
    }
    /** The Ledger's Annex page (step 5): the hardest Breaches cleared in this world, and who cleared them. */
    private List<LedgerView.AnnexRecord> records = new ArrayList<>();
    /** The Ledger's Annex page (step 6): the deepest Underbelly floor reached in this world, and by whom (tier: the floor). */
    @Nullable private LedgerView.AnnexRecord deepest;

    public static Breaches of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(Breaches::load, Breaches::new, NAME);
    }

    private static Breaches load(CompoundTag t) {
        Breaches b = new Breaches();
        b.nextCell = t.getInt("NextCell");
        for (Tag r : t.getList("Regions", Tag.TAG_COMPOUND)) b.regions.add(Region.load((CompoundTag) r));
        for (Tag g : t.getList("Gates", Tag.TAG_COMPOUND)) b.gates.add(Gate.load((CompoundTag) g));
        for (Tag g : t.getList("Shutting", Tag.TAG_COMPOUND)) b.shutting.add(Gate.load((CompoundTag) g));
        for (int c : t.getIntArray("Closed")) b.closed.add(c);
        if (t.contains("Deepest")) {
            CompoundTag d = t.getCompound("Deepest");
            b.deepest = new LedgerView.AnnexRecord(d.getInt("Tier"), 0, d.getString("Party"), d.getLong("Day"));
        }
        for (Tag x : t.getList("Records", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x;
            b.records.add(new LedgerView.AnnexRecord(c.getInt("Tier"), c.getInt("Risks"), c.getString("Party"), c.getLong("Day")));
        }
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
        ListTag sh = new ListTag();
        for (Gate x : shutting) sh.add(x.save());
        t.put("Shutting", sh);
        t.putIntArray("Closed", closed.stream().mapToInt(Integer::intValue).toArray());
        ListTag rs = new ListTag();
        for (LedgerView.AnnexRecord x : records) {
            CompoundTag c = new CompoundTag();
            c.putInt("Tier", x.tier());
            c.putInt("Risks", x.risks());
            c.putString("Party", x.party());
            c.putLong("Day", x.day());
            rs.add(c);
        }
        t.put("Records", rs);
        if (deepest != null) {
            CompoundTag d = new CompoundTag();
            d.putInt("Tier", deepest.tier());
            d.putString("Party", deepest.party());
            d.putLong("Day", deepest.day());
            t.put("Deepest", d);
        }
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

    /** The deepest Underbelly floor reached in this world (its floor as the record's tier), or null. */
    @Nullable
    public LedgerView.AnnexRecord deepest() {
        return deepest;
    }

    /**
     * Someone reached Underbelly floor {@code n} under region {@code cell} (step 6): the region's party's deepest, and
     * the world's record (in the party's names) if it's deeper than any yet, told to them every 5th floor.
     */
    public void reached(MinecraftServer server, int cell, int n) {
        Region r = region(cell);
        if (r == null || n <= r.deepest) return;
        r.deepest = n;
        setDirty();
        if (deepest != null && n <= deepest.tier()) return;
        List<String> names = new ArrayList<>();
        for (UUID u : r.party) {
            ServerPlayer q = server.getPlayerList().getPlayer(u);
            if (q != null) names.add(q.getGameProfile().getName());
            else server.getProfileCache().get(u).ifPresent(g -> names.add(g.getName()));
        }
        deepest = new LedgerView.AnnexRecord(n, 0, String.join(", ", names), server.overworld().getDayTime() / 24000L);
        if (n % 5 == 0) {
            Component msg = Component.translatable("annex.relicforge.underbelly_record", n).withStyle(net.minecraft.ChatFormatting.GOLD);
            for (UUID u : r.party) {
                ServerPlayer q = server.getPlayerList().getPlayer(u);
                if (q != null) q.sendSystemMessage(msg);
            }
        }
    }

    /** The Annex page's records, hardest first. */
    public List<LedgerView.AnnexRecord> records() {
        return List.copyOf(records);
    }

    public Region open(MinecraftServer server, long seed, int tier) {
        return open(server, seed, tier, 0);
    }

    /** Opens a fresh region of the Annex for a key of {@code tier} and {@code seed}, carrying {@code risks}. */
    public Region open(MinecraftServer server, long seed, int tier, int risks) {
        // A cell with files on disk was used before this data last saved (a crash): never draw over it.
        while (used(server, nextCell)) {
            closed.add(nextCell);
            nextCell++;
        }
        Region r = new Region(nextCell++, seed, Math.max(1, Math.min(MAX_TIER, tier)), risks, indexKinds(server), server.overworld().getGameTime());
        // Hunted: it knows you're coming (it starts just short of Noticed, crossed the first second you're there).
        if (r.has(KeyRisk.HUNTED)) r.attention.set(Attention.Stage.NOTICED.at - 0.01);
        regions.add(r);
        PLANS.put(r.cell, new Plan(AnnexPlan.of(r.seed, r.tier, r.cell), r.kinds));
        setDirty();
        return r;
    }

    /** The highest tier a key can open (strain stays in range). */
    public static final int MAX_TIER = 10000;

    private static Path folder(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("dimensions").resolve(RelicForge.MODID).resolve("annex");
    }

    /** Whether any of a cell's region files exist. */
    private static boolean used(MinecraftServer server, int cell) {
        Path dim = folder(server);
        int[] f = AnnexRegions.files(cell);
        for (String folder : List.of("region", "entities", "poi"))
            for (int x = f[0]; x <= f[2]; x++)
                for (int z = f[1]; z <= f[3]; z++)
                    if (Files.exists(dim.resolve(folder).resolve("r." + x + "." + z + ".mca"))) return true;
        return false;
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
    public boolean openGate(ServerLevel level, BlockPos pos, long seed, int tier, int risks) {
        if (gate(level.dimension(), pos) != null) return false;
        if (shut(level, pos)) return false;
        gateOnto(level, pos, open(level.getServer(), seed, tier, risks));
        return true;
    }

    /** The gate at {@code pos} opens onto region {@code r}. */
    private void gateOnto(ServerLevel level, BlockPos pos, Region r) {
        Gate g = new Gate(level.dimension(), pos, r.cell, level.getGameTime() + GATE_OPEN);
        gates.add(g);
        BlockState s = level.getBlockState(pos);
        if (s.is(ModBlocks.BREACH_GATE.get())) level.setBlock(pos, s.setValue(BreachGateBlock.OPEN, true), 3);
        grow(level, g);
        level.playSound(null, pos, SoundEvents.END_PORTAL_SPAWN, SoundSource.BLOCKS, 1.2f, 0.6f);
        setDirty();
    }

    /**
     * A player whose own cache still waits in a region uses a shut gate empty-handed: it opens onto that region, no key
     * needed (section 5.3), and their party can come through with them. False if they have none.
     */
    public boolean reopenFor(ServerLevel level, BlockPos pos, ServerPlayer p) {
        if (gate(level.dimension(), pos) != null) return false;
        if (shut(level, pos)) return true;
        long now = level.getGameTime();
        for (Region r : regions) {
            if (r.caches.stream().noneMatch(c -> c.owner().equals(p.getUUID()) && !AnnexRules.spent(c.until(), now))) continue;
            if (barred(r, p)) continue; // One Life: theirs to lose (the party may still bring it out)
            gateOnto(level, pos, r);
            // Going back for your things: the Annex has calmed (short of its Purge), and a fallen region stands again.
            r.attention.set(Math.min(r.attention.value(), 70));
            r.purgeStart = -1;
            r.collapseStart = -1;
            Cataclysm.forget(r);
            r.collapsed = false;
            ServerLevel annex = level.getServer().getLevel(ANNEX);
            if (annex != null) Pressure.dismiss(annex, r);
            p.displayClientMessage(Component.translatable("annex.relicforge.gate_recover"), true);
            return true;
        }
        return false;
    }

    /**
     * Whether the server has the Annex switched off (server config): Breaches stay shut, and whoever stands at the gate
     * is told so. Anyone already inside can still leave.
     */
    private static boolean shut(ServerLevel level, BlockPos pos) {
        if (com.jams.relicforge.config.ServerConfig.annex()) return false;
        for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, new net.minecraft.world.phys.AABB(pos).inflate(6)))
            p.displayClientMessage(Component.translatable("annex.relicforge.disabled"), true);
        return true;
    }

    /** A cache was opened: the region no longer waits for it. */
    void fetched(ServerLevel level, BlockPos pos) {
        Region r = at(pos);
        if (r != null && r.caches.removeIf(c -> c.pos().equals(pos))) setDirty();
    }

    /**
     * Debug: sets the Attention of the region a player is in, just short of {@code value}, so the stage it reaches is
     * crossed (with all it brings) on the next second.
     */
    public static boolean attention(ServerPlayer p, int value) {
        Region r = of(p.server).at(p.blockPosition());
        if (r == null) return false;
        r.attention.set(Math.max(0, value - 0.01));
        if (value < 75) r.purgeStart = -1;
        if (value < 100) {
            r.collapseStart = -1;
            Cataclysm.forget(r);
        }
        of(p.server).setDirty();
        return true;
    }

    /** A Ward Lantern was set down in the Annex: it's lit, unless the region has one lit already. */
    void light(ServerLevel level, BlockPos pos, @Nullable ServerPlayer by, ItemStack stack) {
        Region r = at(pos);
        long now = level.getGameTime();
        boolean lit = r != null && r.lantern != null && !AnnexRules.spent(r.lanternUntil, now)
                && level.getBlockState(r.lantern).getBlock() instanceof WardLanternBlock;
        boolean resting = r != null && !lit && !AnnexRules.canLight(r.lanternUntil, now);
        if (r == null || lit || resting) {
            level.removeBlock(pos, false);
            if (by != null) {
                if (!by.getAbilities().instabuild) by.getInventory().placeItemBackInInventory(new ItemStack(stack.getItem()));
                by.displayClientMessage(Component.translatable(resting ? "annex.relicforge.lantern_rest" : "annex.relicforge.lantern_one"), true);
            }
            return;
        }
        r.lantern = pos.immutable();
        r.lanternUntil = now + AnnexRules.LANTERN_TICKS;
        setDirty();
        level.playSound(null, pos, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 1.2f, 1.4f);
        if (by != null) by.displayClientMessage(Component.translatable("annex.relicforge.lantern_lit"), true);
    }

    /** A player crouches on an open gate: through it, into its region. */
    public static void enter(ServerPlayer p, BlockPos gatePos) {
        Breaches b = of(p.server);
        Gate g = b.gate(p.level().dimension(), gatePos);
        if (g == null || p.level().getGameTime() >= g.until) {
            // rf602: a gate that leads nowhere says so in the log (no chat: the shut pit is the tell)
            RelicForge.LOGGER.warn("[Relicforge] Breach Gate at {}: {}", gatePos.toShortString(), g == null ? "no Breach on record for it" : "its Breach has closed");
            return;
        }
        if (travelledLately(p)) return;
        if (!com.jams.relicforge.config.ServerConfig.annex()) {
            p.displayClientMessage(Component.translatable("annex.relicforge.disabled"), true);
            return;
        }
        Region r = b.region(g.cell);
        if (r == null) {
            RelicForge.LOGGER.warn("[Relicforge] Breach Gate at {}: its region (cell {}) is gone", gatePos.toShortString(), g.cell);
            return;
        }
        // Crews: a Breach belongs to the Crew that went in; a stranger can't follow them through.
        if (!r.party.isEmpty() && !r.party.contains(p.getUUID()) && !crewOf(r, p)) {
            com.jams.relicforge.juice.Juice.refused(p, Component.translatable("annex.relicforge.not_your_breach"));
            return;
        }
        ResourceKey<Level> from = p.level().dimension();
        float yaw = p.getYRot();
        // Home is on top of the gate, not in its pit (an open pit would send you straight back in).
        if (enter(p, r)) DimensionTravel.setReturn(p, from, Vec3.atBottomCenterOf(gatePos.above()), yaw);
    }

    /** Whether {@code p} is a Crew-mate of anyone in the region's party. */
    private static boolean crewOf(Region r, ServerPlayer p) {
        com.jams.relicforge.party.Crews crews = com.jams.relicforge.party.Crews.of(p.server);
        for (UUID u : r.party) if (crews.same(u, p.getUUID())) return true;
        return false;
    }

    private static boolean travelledLately(ServerPlayer p) {
        Integer last = LAST_TRAVEL.get(p.getUUID());
        return last != null && p.server.getTickCount() - last < TRAVEL_COOLDOWN;
    }

    /** Sends a player into a region, onto its Beachhead. */
    public static boolean enter(ServerPlayer p, Region r) {
        ServerLevel annex = p.server.getLevel(ANNEX);
        if (annex == null) return false;
        if (barred(r, p)) {
            p.displayClientMessage(Component.translatable("annex.relicforge.one_life_barred"), true);
            return false;
        }
        Breaches b = of(p.server);
        flash(p.serverLevel(), p.position());
        Vec3 at = r.landing();
        if (!DimensionTravel.send(p, ANNEX, at, (float) Math.toDegrees(r.plan().heart()) - 90)) return false;
        LAST_TRAVEL.put(p.getUUID(), p.server.getTickCount());
        r.party.add(p.getUUID());
        if (!r.entered) r.landed = annex.getGameTime();
        r.entered = true;
        r.empty = 0;
        b.setDirty();
        flash(annex, at);
        sting(p, r.strain());
        Pressure.arrived(p);
        p.displayClientMessage(Component.translatable("annex.relicforge.arrived", r.tier, r.strain()), true);
        // P4: the key's risks and the way to its main site (step 4b) are on the Haul plaque now, which the packet below
        // fills and which stays up for anyone who comes in late; no chat at arrival.
        com.jams.relicforge.network.ModNetwork.CHANNEL.send(net.minecraftforge.network.PacketDistributor.PLAYER.with(() -> p), Pressure.packet(r));
        return true;
    }

    /** A player crouches on a way out: home, to where they came in from. */
    public static void leave(ServerPlayer p, BlockPos exit) {
        // From the Annex, or (step 6) from a beaten hall of its Underbelly.
        boolean below = com.jams.relicforge.blight.Underbelly.cellAt(p.server, p) >= 0;
        if ((!p.level().dimension().equals(ANNEX) && !below) || travelledLately(p)) return;
        LAST_TRAVEL.put(p.getUUID(), p.server.getTickCount());
        flash(p.serverLevel(), p.position());
        int haul = Haul.extract(p);
        DimensionTravel.returnHome(p);
        flash(p.serverLevel(), p.position());
        if (haul > 0) com.jams.relicforge.advancement.CodeAdvancements.award(p, "ledger/extraction");
        p.displayClientMessage(haul > 0 ? Component.translatable("annex.relicforge.extracted_haul", haul)
                : Component.translatable("annex.relicforge.extracted"), true);
    }

    /** Logging in (or falling) in the Annex: back onto the Beachhead of the region you were in, if it is still open. */
    @Nullable
    private static Vec3 rescue(ServerPlayer p) {
        Region r = of(p.server).mine(p);
        return r == null ? null : r.landing();
    }

    /** The open region a player in the Annex belongs to: the one they stand in, else the one they went into. */
    @Nullable
    Region mine(ServerPlayer p) {
        Region r = at(p.blockPosition());
        if (r != null) return r;
        for (Region x : regions) if (x.party.contains(p.getUUID())) return x;
        return null;
    }

    /**
     * Landing in the Annex, heard by the one landing only: a low heartbeat under the bloom of the Blight taking note,
     * deeper the harder the region.
     */
    public static void sting(ServerPlayer p, int strain) {
        float deep = (float) Math.max(0.5, 0.8 - (strain - 125) / 1000.0);
        p.playNotifySound(SoundEvents.WARDEN_HEARTBEAT, SoundSource.AMBIENT, 1.6f, deep);
        p.playNotifySound(SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.AMBIENT, 1.4f, deep);
        p.playNotifySound(SoundEvents.BEACON_AMBIENT, SoundSource.AMBIENT, 1.2f, 0.5f);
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
        int aspect = Aspect.ANNEX.ordinal();
        Map<Long, BlockState> grownAs = new HashMap<>();
        for (SealFrame.Cell c : SealFrame.cells())
            if (!c.floor()) grownAs.put(g.pos.offset(c.dx(), c.dy(), c.dz()).asLong(), com.jams.relicforge.blight.HiveWorks.block(c.part(), aspect));
        g.grown.removeIf(l -> {
            BlockPos q = BlockPos.of(l);
            if (!level.isLoaded(q)) return false; // taken down when its chunk is next loaded
            BlockState was = grownAs.get(l);
            if (was != null && level.getBlockState(q).is(was.getBlock())) level.removeBlock(q, false);
            return true;
        });
    }

    // --- ticking --------------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        AnnexDefences.tick(server);
        if (server.getTickCount() % 20 != 0) return;
        Breaches b = of(server);
        long now = server.overworld().getGameTime();
        boolean dirty = false;
        for (Gate g : List.copyOf(b.shutting)) {
            ServerLevel level = server.getLevel(g.dim);
            if (level == null) {
                b.shutting.remove(g);
                dirty = true;
                continue;
            }
            int before = g.grown.size();
            shrink(level, g);
            if (g.grown.size() != before) dirty = true;
            if (g.grown.isEmpty()) b.shutting.remove(g);
        }
        for (Gate g : List.copyOf(b.gates)) {
            ServerLevel level = server.getLevel(g.dim);
            if (level != null && level.isLoaded(g.pos)) {
                BlockState s = level.getBlockState(g.pos);
                if (!s.is(ModBlocks.BREACH_GATE.get())) {
                    b.gates.remove(g); // broken while open
                    shrink(level, g);
                    if (!g.grown.isEmpty()) b.shutting.add(g);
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
                if (!g.grown.isEmpty()) b.shutting.add(g);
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
            // Anyone down in its Underbelly (step 6) keeps it open too.
            if (!anyone) anyone = com.jams.relicforge.blight.Underbelly.anyone(server, r.cell);
            // So does anyone fighting in the Crucible under its Spire (step 7: its prize and keys wait on them).
            if (!anyone) {
                ServerLevel pocket = server.getLevel(ModDimensions.POCKET);
                if (pocket != null) for (ServerPlayer p : pocket.players()) {
                    if (AnnexSites.crucibleRegion(server, p) == r) {
                        anyone = true;
                        break;
                    }
                }
            }
            if (!anyone && !r.away.isEmpty()) {
                // Someone logged out inside: the region waits for them a while.
                if (r.away.values().removeIf(when -> now - when >= AWAY_GRACE)) dirty = true;
                anyone = !r.away.isEmpty();
            }
            if (r.lantern != null && annex != null && annex.isLoaded(r.lantern) && !(annex.getBlockState(r.lantern).getBlock() instanceof WardLanternBlock)) {
                r.lantern = null; // broken: its bubble goes with it
                dirty = true;
            }
            if (r.lantern != null && AnnexRules.spent(r.lanternUntil, now) && annex != null && annex.isLoaded(r.lantern)) {
                // The Lantern burns out, and is gone.
                if (annex.getBlockState(r.lantern).getBlock() instanceof WardLanternBlock) Settling.crumble(annex, r.lantern);
                r.lantern = null;
                dirty = true;
            }
            if (annex != null) {
                List<ServerPlayer> here = Pressure.in(annex, r);
                if (!here.isEmpty()) {
                    Pressure.second(annex, b, r, here, now);
                    AnnexDefences.second(annex, r, here, now);
                    AnnexSites.second(annex, r, here, now);
                    dirty = true;
                } else {
                    AnnexDefences.idle(annex, r.cell);
                }
            }
            if (anyone) {
                if (r.empty != 0) dirty = true;
                r.empty = 0;
                r.rested = false;
                if (annex != null && Settling.take(annex, r)) dirty = true;
                continue;
            }
            r.empty += 20;
            boolean gateOpen = b.gates.stream().anyMatch(g -> g.cell == r.cell && now < g.until);
            if (gateOpen) continue;
            if (r.caches.removeIf(c -> AnnexRules.spent(c.until(), now))) dirty = true;
            if (!r.caches.isEmpty()) {
                // A cache waits here: the region stays, frozen (nobody near, nothing loads, nothing ticks). Its plan's
                // chunk cache is let go once it has stood empty a while; it's drawn again if anyone comes back.
                if (!r.rested && r.empty >= CLOSE_AFTER) {
                    PLANS.put(r.cell, new Plan(AnnexPlan.of(r.seed, r.tier, r.cell), r.kinds));
                    r.rested = true;
                }
                continue;
            }
            if ((r.entered && r.empty >= CLOSE_AFTER) || (!r.entered && now - r.opened >= UNENTERED)) {
                b.close(r);
                dirty = true;
            }
        }
        if (annex != null) {
            // Nobody leaves their region but by a way out: over the Ward (an elytra over its top) is back to the Beachhead.
            for (ServerPlayer p : List.copyOf(annex.players())) {
                if (p.isCreative() || p.isSpectator()) continue;
                if (b.at(p.blockPosition()) != null && p.getY() < WARD_TOP) continue;
                Region r = b.mine(p);
                if (r == null) {
                    DimensionTravel.returnHome(p);
                    continue;
                }
                Vec3 at = r.landing();
                p.stopFallFlying();
                p.teleportTo(annex, at.x, at.y, at.z, p.getYRot(), p.getXRot());
                p.fallDistance = 0;
                p.displayClientMessage(Component.translatable("annex.relicforge.ward"), true);
            }
        }
        if (annex != null) Settling.unforce(annex);
        if (sweepClosed(server, b, now)) dirty = true;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) Haul.sweep(p);
        if (dirty) b.setDirty();
        if (annex != null) AnnexLife.tick(annex, b);
    }

    /**
     * Dying in the Annex (section 5.3): the haul is the Annex's; your own things go into a cache where you fell, the
     * region waits three days for it, and the Ledger posts a Recover for it.
     */
    /**
     * The region a player is in: the one they stand in in the Annex, or (in the pocket) the one whose Spire's Crucible or
     * Underbelly (step 6) they're down in; null anywhere else.
     */
    @Nullable
    public Region where(ServerPlayer p) {
        if (p.level().dimension().equals(ANNEX)) return at(p.blockPosition());
        if (!p.level().dimension().equals(ModDimensions.POCKET)) return null;
        Region r = AnnexSites.crucibleRegion(p.server, p);
        if (r != null) return r;
        int cell = com.jams.relicforge.blight.Underbelly.cellAt(p.server, p);
        return cell < 0 ? null : region(cell);
    }

    /** One Life (step 5): someone who has died in a region can't go back into it. */
    static boolean barred(Region r, ServerPlayer p) {
        return r.has(KeyRisk.ONE_LIFE) && r.fallen.contains(p.getUUID());
    }

    /** A death in a region is remembered (One Life; and a clear with one drops only the one key). */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(net.minecraftforge.event.entity.living.LivingDeathEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer p)) return;
        Breaches b = of(p.server);
        Region r = b.where(p);
        if (r == null || !r.fallen.add(p.getUUID())) return;
        b.setDirty();
        if (r.has(KeyRisk.ONE_LIFE)) p.sendSystemMessage(Component.translatable("annex.relicforge.one_life_lost").withStyle(net.minecraft.ChatFormatting.RED));
    }

    /** No Healing (step 5): nothing mends you in the region. */
    @SubscribeEvent
    public static void onHeal(net.minecraftforge.event.entity.living.LivingHealEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || p.isCreative() || p.level().dimension().equals(Level.OVERWORLD)) return;
        Region r = of(p.server).where(p);
        if (r != null && r.has(KeyRisk.NO_HEALING)) event.setCanceled(true);
    }

    /**
     * A region's main site is cleared (step 5): a key for the next tier drops at its exit, rolled with risks, and a
     * second at this tier if no one has died here; the Ledger's Annex page takes note. Once a region.
     */
    void mainCleared(ServerLevel annex, Region r, BlockPos at) {
        if (r.keyed) return;
        r.keyed = true;
        long seed = com.jams.relicforge.core.random.Seeds.combine(r.seed, r.cell);
        List<ItemStack> keys = new ArrayList<>();
        int next = Math.min(MAX_TIER, r.tier + 1);
        keys.add(BreachKeyItem.of(com.jams.relicforge.registry.ModItems.BREACH_KEY.get(), next, KeyRisk.roll(seed, next)));
        boolean clean = r.party.stream().noneMatch(r.fallen::contains);
        if (clean) keys.add(BreachKeyItem.of(com.jams.relicforge.registry.ModItems.BREACH_KEY.get(), r.tier, KeyRisk.roll(seed ^ 0x5EC0_4DL, r.tier)));
        for (ItemStack k : keys) {
            Haul.mark(k, r.cell); // haul like anything else taken here: lost if you die before you're out
            ItemEntity e = new ItemEntity(annex, at.getX() + 0.5, at.getY() + 1.5, at.getZ() + 0.5, k, 0, 0.25, 0);
            e.setUnlimitedLifetime();
            e.setGlowingTag(true);
            annex.addFreshEntity(e);
        }
        annex.playSound(null, at, SoundEvents.END_PORTAL_FRAME_FILL, SoundSource.BLOCKS, 2f, 0.6f);
        for (UUID u : r.party) {
            ServerPlayer p = annex.getServer().getPlayerList().getPlayer(u);
            // P4: a banner for the party, not chat; the glowing keys at the exit say where.
            if (p != null) com.jams.relicforge.juice.Juice.banner(p, Component.translatable("annex.relicforge.main_cleared"),
                    Component.translatable(clean ? "annex.relicforge.keys_dropped_clean" : "annex.relicforge.keys_dropped", next), 0xFFC860, "banner");
        }
        // The record: the party's names (as the server knows them), its tier and risks.
        List<String> names = new ArrayList<>();
        for (UUID u : r.party) {
            ServerPlayer q = annex.getServer().getPlayerList().getPlayer(u);
            if (q != null) names.add(q.getGameProfile().getName());
            else annex.getServer().getProfileCache().get(u).ifPresent(g -> names.add(g.getName()));
        }
        // A world record (step 7): the highest tier anyone has cleared here. A banner each, naming it.
        int best = 0;
        for (LedgerView.AnnexRecord x : records) best = Math.max(best, x.tier());
        long day = annex.getDayTime() / 24000L;
        if (r.tier > best) for (UUID u : r.party) {
            ItemStack banner = AnnexPay.banner(r.tier, String.join(", ", names), day);
            Haul.mark(banner, r.cell);
            ItemEntity e = new ItemEntity(annex, at.getX() + 0.5, at.getY() + 1.5, at.getZ() + 0.5, banner, 0, 0.3, 0);
            e.setUnlimitedLifetime();
            e.setGlowingTag(true);
            annex.addFreshEntity(e);
        }
        records = AnnexRecords.keep(records, new LedgerView.AnnexRecord(r.tier, r.risks, String.join(", ", names), day));
        setDirty();
        // rf398: a Breach cleared is research for everyone in its party.
        for (UUID u : r.party) {
            ServerPlayer q = annex.getServer().getPlayerList().getPlayer(u);
            if (q != null) com.jams.relicforge.research.Milestones.breach(q, r.tier, Integer.bitCount(r.risks), r.party.size());
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDrops(LivingDropsEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer p)) return;
        Breaches b = of(p.server);
        // In the Annex, or down in one of its regions' Crucibles or Underbellies (step 6): the cache waits up top.
        Region r = p.level().dimension().equals(ANNEX) ? b.mine(p) : b.where(p);
        if (r == null) return;
        ServerLevel annex = p.server.getLevel(ANNEX);
        if (annex == null) return;
        List<ItemStack> own = new ArrayList<>();
        int lost = 0;
        for (ItemEntity e : event.getDrops()) {
            ItemStack s = e.getItem();
            if (Haul.is(s)) lost += s.getCount();
            else own.add(s);
        }
        // Haul in a backpack (or a bag in it) that goes to the cache: the Annex keeps that too.
        lost += Haul.keepInside(event.getDrops());
        if (lost > 0) p.sendSystemMessage(Component.translatable("annex.relicforge.haul_lost", lost));
        event.getDrops().removeIf(e -> Haul.is(e.getItem()));
        if (own.isEmpty()) return;
        BlockPos at = cacheSpot(annex, r, p.level().dimension().equals(ANNEX) ? p.blockPosition() : BlockPos.containing(r.landing()));
        if (at == null || !annex.setBlock(at, ModBlocks.ANNEX_CACHE.get().defaultBlockState(), 3)
                || !(annex.getBlockEntity(at) instanceof AnnexCacheBlockEntity cache)) {
            // Nowhere to put a cache: the things stay on the ground where you fell, and don't despawn.
            for (ItemEntity e : event.getDrops()) e.setUnlimitedLifetime();
            return;
        }
        cache.fill(own, p.getGameProfile().getName(), p.getUUID());
        event.getDrops().clear();
        event.setCanceled(true);
        r.placed.remove(at.asLong());
        r.placedOwn.remove(at.asLong());
        long until = annex.getGameTime() + AnnexRules.CACHE_TICKS;
        r.caches.add(new Cache(at, p.getUUID(), until));
        b.setDirty();
        com.jams.relicforge.blight.LedgerQuests.post(p, annex, at, r.strain(), AnnexRules.CACHE_TICKS);
        p.sendSystemMessage(Component.translatable("annex.relicforge.cache_left", at.getX(), at.getY(), at.getZ()));
    }

    /** Where a cache goes: where you fell if there's room, else beside the Beachhead's landing; null if nowhere. */
    @Nullable
    private static BlockPos cacheSpot(ServerLevel annex, Region r, BlockPos fell) {
        if (at(r, fell) && fell.getY() > annex.getMinBuildHeight() + 1 && fell.getY() < WARD_TOP) {
            for (int up = 0; up < 12; up++) {
                BlockPos q = fell.above(up);
                if (annex.getBlockState(q).canBeReplaced() && annex.getBlockState(q).getFluidState().isEmpty()) return q;
            }
        }
        Vec3 l = r.landing();
        BlockPos land = BlockPos.containing(l.x, l.y, l.z);
        for (int ring = 2; ring <= 8; ring += 2) {
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {-1, -1}, {1, -1}, {-1, 1}}) {
                for (int up = 0; up < 8; up++) {
                    BlockPos q = land.offset(d[0] * ring, up, d[1] * ring);
                    if (annex.getBlockState(q).isAir()) return q;
                }
            }
        }
        return null;
    }

    private static boolean at(Region r, BlockPos pos) {
        return AnnexRegions.cell(pos.getX(), pos.getZ()) == r.cell && AnnexRegions.inside(r.cell, pos.getX(), pos.getZ());
    }

    /** Closes a region: it is gone, and its cell's files go once its chunks have ({@link #DELETE_AFTER}). */
    void close(Region r) {
        ServerLevel annex = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer() == null ? null
                : net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer().getLevel(ANNEX);
        if (annex != null) Pressure.dismiss(annex, r);
        AnnexDefences.forget(r.cell);
        Cataclysm.forget(r);
        if (net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer() != null)
            com.jams.relicforge.blight.Underbelly.close(net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer(), r.cell);
        if (net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer() != null)
            AnnexSites.closing(net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer(), r);
        regions.remove(r);
        PLANS.remove(r.cell);
        closed.add(r.cell);
        if (net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer() != null)
            CLOSING.put(r.cell, net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer().overworld().getGameTime());
        setDirty();
    }

    /**
     * Closed regions' files go once it's safe: {@link #DELETE_AFTER} after closing, with none of the cell's chunks loaded
     * and the chunk writer flushed. One that can't be deleted now (a file still held open) waits for the next start.
     */
    private static boolean sweepClosed(MinecraftServer server, Breaches b, long now) {
        if (CLOSING.isEmpty()) return false;
        ServerLevel annex = server.getLevel(ANNEX);
        boolean dirty = false;
        for (Map.Entry<Integer, Long> e : List.copyOf(CLOSING.entrySet())) {
            int cell = e.getKey();
            if (now - e.getValue() < DELETE_AFTER) continue;
            if (annex != null && loaded(annex, cell)) continue;
            CLOSING.remove(cell);
            if (annex != null) annex.getChunkSource().chunkMap.flushWorker();
            if (deleteFiles(server, cell) && b.closed.remove((Integer) cell)) dirty = true;
        }
        return dirty;
    }

    /** Whether any chunk of a cell's region is loaded. */
    private static boolean loaded(ServerLevel annex, int cell) {
        int[] c = AnnexRegions.centre(cell);
        int r = AnnexRegions.RADIUS + 1;
        for (int cx = (c[0] - r) >> 4; cx <= (c[0] + r) >> 4; cx++)
            for (int cz = (c[1] - r) >> 4; cz <= (c[1] + r) >> 4; cz++)
                if (annex.getChunkSource().hasChunk(cx, cz)) return true;
        return false;
    }

    /** Deletes a cell's region, entity and poi files; false if any couldn't be. */
    private static boolean deleteFiles(MinecraftServer server, int cell) {
        Path dim = folder(server);
        boolean ok = true;
        int[] f = AnnexRegions.files(cell);
        for (String folder : List.of("region", "entities", "poi")) {
            for (int x = f[0]; x <= f[2]; x++) {
                for (int z = f[1]; z <= f[3]; z++) {
                    try {
                        Files.deleteIfExists(dim.resolve(folder).resolve("r." + x + "." + z + ".mca"));
                    } catch (IOException e) {
                        RelicForge.LOGGER.warn("Couldn't delete a closed Annex region's file r.{}.{}.mca: {}", x, z, e.toString());
                        ok = false;
                    }
                }
            }
        }
        return ok;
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

    /**
     * The overworld loads (before any level's spawn or force-loaded chunks are made): the open regions' plans go to the
     * generator, so no Annex chunk is ever finished without its plan.
     */
    @SubscribeEvent
    public static void onLevelLoad(LevelEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level && level.dimension() == Level.OVERWORLD) {
            PLANS.clear();
            plans(level.getServer());
        }
    }

    /** Hands the generator the plan of every open region that hasn't one yet (each is built once). */
    private static void plans(MinecraftServer server) {
        for (Region r : of(server).regions) PLANS.computeIfAbsent(r.cell, c -> new Plan(AnnexPlan.of(r.seed, r.tier, r.cell), r.kinds));
    }

    /** Logging out inside: the region waits for you ({@link #AWAY_GRACE}). */
    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        Breaches b = of(p.server);
        Region r = p.level().dimension().equals(ANNEX) ? b.mine(p) : b.where(p); // or down below it (step 6)
        if (r == null) return;
        r.away.put(p.getUUID(), p.server.overworld().getGameTime());
        b.setDirty();
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        Breaches b = of(p.server);
        for (Region r : b.regions) if (r.away.remove(p.getUUID()) != null) b.setDirty();
    }

    /** The server is up: closed regions' files left from before are deleted (and any plan still missing is built). */
    @SubscribeEvent
    public static void onStarted(ServerStartedEvent event) {
        MinecraftServer server = event.getServer();
        Breaches b = of(server);
        plans(server);
        if (b.closed.isEmpty()) return;
        List<Integer> failed = new ArrayList<>();
        for (int cell : b.closed) if (!deleteFiles(server, cell)) failed.add(cell); // tried again at the next start
        b.closed.clear();
        b.closed.addAll(failed);
        b.setDirty();
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event) {
        PLANS.clear();
        CLOSING.clear();
        AnnexBorders.clearAll();
        AnnexDefences.clearAll();
        Pressure.clearAll();
    }
}
