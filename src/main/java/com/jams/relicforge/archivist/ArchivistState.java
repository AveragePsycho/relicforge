package com.jams.relicforge.archivist;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.archivist.Gate;
import com.jams.relicforge.core.archivist.Journal;
import com.jams.relicforge.core.archivist.Stage;
import com.jams.relicforge.network.ArchivistPacket;
import com.jams.relicforge.network.ModNetwork;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The world's finale state (blight/archivist-finale-design.md), kept on the overworld: the stage ({@link Stage}), the
 * gate's facts, the Kernel that went up, which journal entries each player has read, and the Archivist's arms. Every
 * part of the finale reads it; only this class changes the stage, and each change posts an
 * {@link ArchivistStageEvent} and syncs every client ({@link ArchivistPacket}).
 * <p>
 * The other parts keep their own saved data (the opening's damage journal, the dark beyond the wall, ...); ask the
 * prelude thread to add anything here that more than one part needs.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class ArchivistState extends SavedData {
    private static final String NAME = RelicForge.MODID + "_archivist";
    /** The Archivist's arms. Two are blighted when the fight opens, four by the return (design 6.1). */
    public static final int ARMS = 6;
    public static final int BLIGHTED_AT_OPENING = 2, BLIGHTED_AT_RETURN = 4;
    /** The Blight's anchors beyond the wall ("Threads: 9"). */
    public static final int ANCHORS = 9;
    /** How often (ticks) the gate and the journal's clock are looked at. */
    private static final int CHECK = 100;

    private Stage stage = Stage.DORMANT;
    private long stageSince;
    private final Set<String> heads = new LinkedHashSet<>();
    private boolean dragon, annexHegemon;
    private String kernelBy = "";
    /** Game time the Kernel went up (the prelude's clock), or -1. */
    private long preludeAt = -1;
    /** Journal entries read, a bit each (bit n-1 for entry n), by player. */
    private final Map<UUID, Integer> read = new HashMap<>();
    /** Whether anyone has read the last entry (which starts the finale). */
    private boolean lastRead;
    private int armsBlighted, armsFreed;
    /** The Blight's anchors in the dark beyond the wall (design Act 2), a bit each, cut. */
    private int anchorsCut;
    /** Where the sky is struck open (block x, z), chosen as the fight opens; and how many blows the dome has taken since. */
    private int tearX, tearZ, strikes;
    /** Each player's share of the Font (0 to 1), which Ascension spends (W3). */
    private final Map<UUID, Float> shares = new HashMap<>();
    /** Players paid the fight's rewards (Act 3's end): once each per world, whatever the Godbox rewinds. */
    private final Set<UUID> rewarded = new LinkedHashSet<>();
    /** The corruption last sent to clients, to resync when another entry surfaces. */
    private int sentCorruption = -1;

    public static ArchivistState of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(ArchivistState::load, ArchivistState::new, NAME);
    }

    /** Season wipe: forgets which journal entries {@code player} has read; returns them (0 for none). */
    public int seasonTake(UUID player) {
        Integer had = read.remove(player);
        if (had != null) setDirty();
        return had == null ? 0 : had;
    }

    /** Season undo: the journal entries {@link #seasonTake} forgot. */
    public void seasonGive(UUID player, int bits) {
        if (bits == 0) return;
        read.merge(player, bits, (a, b) -> a | b);
        setDirty();
    }

    // ---- reading --------------------------------------------------------------------------------------------------

    public Stage stage() {
        return stage;
    }

    /** Game time the current stage began. */
    public long stageSince() {
        return stageSince;
    }

    public Gate gate() {
        return new Gate(Set.copyOf(heads), dragon, annexHegemon);
    }

    /** Who sent the Kernel up ("" before anyone has). */
    public String kernelBy() {
        return kernelBy;
    }

    /** How many journal entries have surfaced (all of them once the fight is on, none after the cure). */
    public int surfaced(MinecraftServer server) {
        if (stage == Stage.PRELUDE) return preludeAt < 0 ? 0 : Journal.surfaced(server.overworld().getGameTime() - preludeAt);
        return stage.atLeast(Stage.OPENING) && stage != Stage.CURED ? Journal.ENTRIES : 0;
    }

    /** What the prelude's glitches scale with: entries surfaced, 0 to {@link Journal#ENTRIES}. */
    public int corruption(MinecraftServer server) {
        return surfaced(server);
    }

    public boolean hasRead(UUID player, int entry) {
        return entry >= 1 && entry <= Journal.ENTRIES && (read.getOrDefault(player, 0) & (1 << (entry - 1))) != 0;
    }

    public int readMask(UUID player) {
        return read.getOrDefault(player, 0);
    }

    public int tearX() {
        return tearX;
    }

    public int tearZ() {
        return tearZ;
    }

    /** Blows on the dome since it burst; each widens the wound. */
    public int strikes() {
        return strikes;
    }

    public int armsBlighted() {
        return armsBlighted;
    }

    public int armsFreed() {
        return armsFreed;
    }

    public boolean anchorCut(int i) {
        return i >= 0 && i < ANCHORS && (anchorsCut & (1 << i)) != 0;
    }

    public int anchorsCutMask() {
        return anchorsCut;
    }

    public int anchorsCutCount() {
        return Integer.bitCount(anchorsCut);
    }

    /** {@code player}'s share of the Font, 0 to 1. */
    public float share(UUID player) {
        return shares.getOrDefault(player, 0f);
    }

    /** Whether {@code player} has had the fight's rewards in this world. */
    public boolean rewarded(UUID player) {
        return rewarded.contains(player);
    }

    // ---- changing ---------------------------------------------------------------------------------------------------

    /** Moves the world to {@code to}: posts {@link ArchivistStageEvent} and syncs every client. */
    public static void stage(MinecraftServer server, Stage to) {
        ArchivistState s = of(server);
        Stage from = s.stage;
        if (from == to) return;
        s.stage = to;
        s.stageSince = server.overworld().getGameTime();
        if (to == Stage.PRELUDE && s.preludeAt < 0) s.preludeAt = s.stageSince;
        if (to.ordinal() < Stage.PRELUDE.ordinal()) {
            s.preludeAt = -1;
            s.lastRead = false;
        }
        if (to == Stage.OPENING && s.armsBlighted < BLIGHTED_AT_OPENING) s.armsBlighted = BLIGHTED_AT_OPENING;
        if (to == Stage.OPENING && from.ordinal() < Stage.OPENING.ordinal()) {
            net.minecraft.core.BlockPos c = tearCentre(server);
            s.tearX = c.getX();
            s.tearZ = c.getZ();
            s.strikes = 0;
        }
        if (to == Stage.RETURN && s.armsBlighted < BLIGHTED_AT_RETURN) s.armsBlighted = BLIGHTED_AT_RETURN;
        if (!to.fighting() && to != Stage.AFTERMATH) {
            s.armsBlighted = 0;
            s.armsFreed = 0;
            s.anchorsCut = 0;
            s.shares.clear();
        }
        s.setDirty();
        MinecraftForge.EVENT_BUS.post(new ArchivistStageEvent(server, from, to));
        syncAll(server);
    }

    /** A Department Head was let go on {@code level} (a BossSheet level id). */
    public static void headLetGo(MinecraftServer server, String level) {
        ArchivistState s = of(server);
        if (s.heads.add(level)) s.setDirty();
    }

    /** A Hegemon was unmade in the Annex. */
    public static void annexHegemonUnmade(MinecraftServer server) {
        ArchivistState s = of(server);
        if (!s.annexHegemon) {
            s.annexHegemon = true;
            s.setDirty();
        }
    }

    /** A Hegemon Kernel was sent upstairs at the Ledger: the prelude begins. Only while {@link Stage#GATED}. */
    public static boolean sendKernel(MinecraftServer server, String by) {
        ArchivistState s = of(server);
        if (s.stage != Stage.GATED || !com.jams.relicforge.config.ServerConfig.archivistEnabled()) return false;
        s.kernelBy = by;
        stage(server, Stage.PRELUDE);
        return true;
    }

    /** {@code player} read entry {@code entry}, if it has surfaced (false if not); the last one, read by anyone, starts the finale. */
    public static boolean markRead(MinecraftServer server, UUID player, int entry) {
        ArchivistState s = of(server);
        if (entry < 1 || entry > Journal.ENTRIES || entry > s.surfaced(server)) return false;
        s.read.merge(player, 1 << (entry - 1), (a, b) -> a | b);
        if (entry == Journal.ENTRIES) s.lastRead = true;
        s.setDirty();
        return true;
    }

    /** One of its blighted arms is freed (an anchor cut and its seams broken). */
    public static void freeArm(MinecraftServer server) {
        ArchivistState s = of(server);
        if (s.armsFreed >= s.armsBlighted) return;
        s.armsFreed++;
        s.setDirty();
        syncAll(server);
    }

    /** Another blow on the dome from outside (the opening's): the wound widens. Synced to clients. */
    public static void strike(MinecraftServer server) {
        ArchivistState s = of(server);
        s.strikes++;
        s.setDirty();
        syncAll(server);
    }

    /**
     * Where the sky is struck (design Act 1): over the most-populated area of the overworld, the player with the most others
     * within 256 blocks, else the world's spawn.
     */
    private static net.minecraft.core.BlockPos tearCentre(MinecraftServer server) {
        ServerLevel ow = server.overworld();
        java.util.List<ServerPlayer> ps = ow.players();
        ServerPlayer best = null;
        int most = -1;
        for (ServerPlayer p : ps) {
            int n = 0;
            for (ServerPlayer o : ps) if (o.distanceToSqr(p) < 256 * 256) n++;
            if (n > most) {
                most = n;
                best = p;
            }
        }
        return best != null ? best.blockPosition() : ow.getSharedSpawnPos();
    }

    /** Anchor {@code i} (0 to {@link #ANCHORS} - 1) is cut; synced to clients. */
    public static void cutAnchor(MinecraftServer server, int i) {
        ArchivistState s = of(server);
        if (i < 0 || i >= ANCHORS || s.anchorCut(i)) return;
        s.anchorsCut |= 1 << i;
        s.setDirty();
        syncAll(server);
    }

    /** Test: anchor {@code i} tied back whole (the dark between's /relicforge archivist beyond mend). */
    public static void mendAnchor(MinecraftServer server, int i) {
        ArchivistState s = of(server);
        if (!s.anchorCut(i)) return;
        s.anchorsCut &= ~(1 << i);
        s.setDirty();
        syncAll(server);
    }

    /** Adds {@code amount} (may be negative, to spend) to {@code player}'s share, kept within 0 to 1; returns the new share. */
    public static float addShare(MinecraftServer server, UUID player, float amount) {
        ArchivistState s = of(server);
        float v = Math.max(0f, Math.min(1f, s.share(player) + amount));
        s.shares.put(player, v);
        s.setDirty();
        return v;
    }

    /** Notes that {@code player} has had the fight's rewards; false if they already had (once per world, F12 A). */
    public static boolean markRewarded(MinecraftServer server, UUID player) {
        ArchivistState s = of(server);
        if (!s.rewarded.add(player)) return false;
        s.setDirty();
        return true;
    }

    /** Test: forget the journal (and the gate's facts too when {@code all}). */
    public static void reset(MinecraftServer server, boolean all) {
        ArchivistState s = of(server);
        s.read.clear();
        s.lastRead = false;
        if (all) {
            s.heads.clear();
            s.dragon = false;
            s.annexHegemon = false;
            s.kernelBy = "";
            s.rewarded.clear();
        }
        s.setDirty();
        stage(server, Stage.DORMANT);
    }

    /** Test: count the gate as met. */
    public static void meetGate(MinecraftServer server) {
        ArchivistState s = of(server);
        s.heads.addAll(Gate.HEADS);
        s.dragon = true;
        s.annexHegemon = true;
        s.setDirty();
    }

    /** Test: wind the prelude's clock so {@code n} entries have surfaced. */
    public static void surfaceTo(MinecraftServer server, int n) {
        ArchivistState s = of(server);
        if (s.stage != Stage.PRELUDE) return;
        long now = server.overworld().getGameTime();
        s.preludeAt = now - Journal.surfacesAt(Math.max(1, Math.min(Journal.ENTRIES, n)));
        s.setDirty();
        syncAll(server);
    }

    // ---- the clock --------------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % CHECK != 0) return;
        ArchivistState s = of(server);
        if (!s.dragon) {
            ServerLevel end = server.getLevel(Level.END);
            if (end != null && end.getDragonFight() != null && end.getDragonFight().hasPreviouslyKilledDragon()) {
                s.dragon = true;
                s.setDirty();
            }
        }
        switch (s.stage) {
            case DORMANT -> {
                if (s.gate().met()) stage(server, Stage.GATED);
            }
            case PRELUDE -> {
                long since = server.overworld().getGameTime() - s.preludeAt;
                boolean lastUp = s.surfaced(server) >= Journal.ENTRIES;
                // Audit 2026-10-25 (Q7 A): a server can hold the finale (archivist.enabled / autoStart) until it's ready.
                boolean may = com.jams.relicforge.config.ServerConfig.archivistEnabled() && com.jams.relicforge.config.ServerConfig.archivistAutoStart();
                if (may && lastUp && (s.lastRead || since >= Journal.surfacesAt(Journal.ENTRIES) + Journal.LAST_GRACE))
                    stage(server, Stage.OPENING);
                else if (s.corruption(server) != s.sentCorruption) syncAll(server);
            }
            default -> {}
        }
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) sync(p);
    }

    public static ArchivistPacket packet(MinecraftServer server) {
        ArchivistState s = of(server);
        return new ArchivistPacket(s.stage, s.corruption(server), s.stageSince, s.armsBlighted, s.armsFreed, s.anchorsCut, s.tearX, s.tearZ, s.strikes);
    }

    public static void sync(ServerPlayer p) {
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), packet(p.getServer()));
    }

    public static void syncAll(MinecraftServer server) {
        ArchivistState s = of(server);
        s.sentCorruption = s.corruption(server);
        ModNetwork.CHANNEL.send(PacketDistributor.ALL.noArg(), packet(server));
    }

    // ---- saving -----------------------------------------------------------------------------------------------------

    @Override
    public CompoundTag save(CompoundTag t) {
        t.putString("Stage", stage.id());
        t.putLong("Since", stageSince);
        ListTag hs = new ListTag();
        for (String h : heads) hs.add(StringTag.valueOf(h));
        t.put("Heads", hs);
        t.putBoolean("Dragon", dragon);
        t.putBoolean("AnnexHegemon", annexHegemon);
        t.putString("KernelBy", kernelBy);
        t.putLong("PreludeAt", preludeAt);
        CompoundTag r = new CompoundTag();
        read.forEach((k, v) -> r.putInt(k.toString(), v));
        t.put("Read", r);
        t.putBoolean("LastRead", lastRead);
        t.putInt("ArmsBlighted", armsBlighted);
        t.putInt("ArmsFreed", armsFreed);
        t.putInt("AnchorsCut", anchorsCut);
        t.putInt("TearX", tearX);
        t.putInt("TearZ", tearZ);
        t.putInt("Strikes", strikes);
        CompoundTag sh = new CompoundTag();
        shares.forEach((k, v) -> sh.putFloat(k.toString(), v));
        t.put("Shares", sh);
        ListTag rw = new ListTag();
        for (UUID u : rewarded) rw.add(StringTag.valueOf(u.toString()));
        t.put("Rewarded", rw);
        return t;
    }

    private static ArchivistState load(CompoundTag t) {
        ArchivistState s = new ArchivistState();
        Stage st = Stage.byId(t.getString("Stage"));
        s.stage = st == null ? Stage.DORMANT : st;
        s.stageSince = t.getLong("Since");
        for (Tag x : t.getList("Heads", Tag.TAG_STRING)) s.heads.add(x.getAsString());
        s.dragon = t.getBoolean("Dragon");
        s.annexHegemon = t.getBoolean("AnnexHegemon");
        s.kernelBy = t.getString("KernelBy");
        s.preludeAt = t.contains("PreludeAt") ? t.getLong("PreludeAt") : -1;
        CompoundTag r = t.getCompound("Read");
        for (String k : r.getAllKeys()) {
            try {
                s.read.put(UUID.fromString(k), r.getInt(k));
            } catch (IllegalArgumentException ignored) {
            }
        }
        s.lastRead = t.getBoolean("LastRead");
        s.armsBlighted = t.getInt("ArmsBlighted");
        s.armsFreed = t.getInt("ArmsFreed");
        s.anchorsCut = t.getInt("AnchorsCut");
        s.tearX = t.getInt("TearX");
        s.tearZ = t.getInt("TearZ");
        s.strikes = t.getInt("Strikes");
        CompoundTag sh = t.getCompound("Shares");
        for (String k : sh.getAllKeys()) {
            try {
                s.shares.put(UUID.fromString(k), sh.getFloat(k));
            } catch (IllegalArgumentException ignored) {
            }
        }
        for (Tag x : t.getList("Rewarded", Tag.TAG_STRING)) {
            try {
                s.rewarded.add(UUID.fromString(x.getAsString()));
            } catch (IllegalArgumentException ignored) {
            }
        }
        return s;
    }
}
