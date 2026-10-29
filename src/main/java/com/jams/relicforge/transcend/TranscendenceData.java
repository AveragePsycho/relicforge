package com.jams.relicforge.transcend;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.rank.EmpyreanArray;
import com.jams.relicforge.core.rank.EmpyreanArray.House;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Transcendent's saved state, kept on the overworld: every Witness Spire's house, banked Mana and Tithe (a Spire may
 * stand where nobody is, its chunk unloaded, and its Engine still has to know it), and the Transcended (each relic the
 * rite raised: the Ledger's page of them and the sky's stars).
 */
public final class TranscendenceData extends SavedData {
    private static final String NAME = RelicForge.MODID + "_transcendence";

    /** A Witness Spire as last seen working. */
    public static final class Spire {
        public final ResourceKey<Level> dim;
        public final BlockPos pos;
        /** The face its keystone is carved on (to find its inscription again). */
        public Direction face = Direction.NORTH;
        public House house;
        public double banked;
        /** Whether a Tithe of its house is in it, waiting for a rite. */
        public boolean tithed;
        public UUID owner;
        /** Game time it last worked (its chunk was loaded and it was formed). */
        public long seen;
        /** Game time until which it is dark (something crowds its foot), during a rite; not saved. */
        public transient long darkUntil;

        Spire(ResourceKey<Level> dim, BlockPos pos) {
            this.dim = dim;
            this.pos = pos.immutable();
        }

        public EmpyreanArray.Witness asSeen(BlockPos engine, long now) {
            double dx = pos.getX() - engine.getX(), dz = pos.getZ() - engine.getZ();
            return new EmpyreanArray.Witness(EmpyreanArray.quarter(dx, dz), Math.hypot(dx, dz), house, banked, tithed, darkUntil > now);
        }
    }

    /** One relic the rite raised. */
    public record Transcended(long seed, String relic, UUID bearer, String bearerName, List<String> chorus, long day,
                              float starYaw, float starPitch) {}

    private final Map<String, Spire> spires = new LinkedHashMap<>();
    private final List<Transcended> transcended = new ArrayList<>();
    /** Fallen Ladder pieces (their chunk middles) FallenLadderRetrofit has settled: found standing, built, or refused. */
    private final java.util.Set<Long> ruins = new java.util.HashSet<>();

    public static TranscendenceData of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TranscendenceData::load, TranscendenceData::new, NAME);
    }

    /**
     * A season turn (season soft wipe, Q7 B): the Transcended go to the Hall of Records, and the sky and each bearer's
     * count start over. The Witness Spires stand: they are built.
     */
    public List<Transcended> seasonClear() {
        List<Transcended> was = List.copyOf(transcended);
        transcended.clear();
        setDirty();
        return was;
    }

    private static String key(ResourceKey<Level> dim, BlockPos pos) {
        return dim.location() + "|" + pos.asLong();
    }

    /** The Spire at {@code pos}, made if new. */
    public Spire spire(ResourceKey<Level> dim, BlockPos pos) {
        Spire s = spires.computeIfAbsent(key(dim, pos), k -> new Spire(dim, pos));
        setDirty();
        return s;
    }

    public Spire spireAt(ResourceKey<Level> dim, BlockPos pos) {
        return spires.get(key(dim, pos));
    }

    /** It was broken or uncarved: forgotten, its bank and Tithe with it. */
    public void forget(ResourceKey<Level> dim, BlockPos pos) {
        if (spires.remove(key(dim, pos)) != null) setDirty();
    }

    /** Every Spire in {@code dim} within reach of {@code engine}. */
    public List<Spire> near(ResourceKey<Level> dim, BlockPos engine) {
        List<Spire> out = new ArrayList<>();
        for (Spire s : spires.values()) {
            if (!s.dim.equals(dim) || s.house == null) continue;
            if (Math.hypot(s.pos.getX() - engine.getX(), s.pos.getZ() - engine.getZ()) <= EmpyreanArray.SPIRE_REACH) out.add(s);
        }
        return out;
    }

    public List<Transcended> transcended() {
        return List.copyOf(transcended);
    }

    /** The Ledger's page of them, newest first. */
    public List<com.jams.relicforge.core.blight.ledger.LedgerView.Transcended> ledgerRows() {
        List<com.jams.relicforge.core.blight.ledger.LedgerView.Transcended> out = new ArrayList<>();
        for (int i = transcended.size() - 1; i >= 0; i--) {
            Transcended t = transcended.get(i);
            out.add(new com.jams.relicforge.core.blight.ledger.LedgerView.Transcended(t.relic(), t.bearerName(), List.copyOf(t.chorus()), t.day()));
        }
        return out;
    }

    public void add(Transcended t) {
        transcended.add(t);
        setDirty();
    }

    public boolean ruinSettled(int x, int z) {
        return ruins.contains(BlockPos.asLong(x, 0, z));
    }

    public void settleRuin(int x, int z) {
        if (ruins.add(BlockPos.asLong(x, 0, z))) setDirty();
    }

    // --- saving ----------------------------------------------------------------------------------------------------

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (Spire s : spires.values()) {
            CompoundTag e = new CompoundTag();
            e.putString("Dim", s.dim.location().toString());
            e.putLong("Pos", s.pos.asLong());
            e.putString("Face", s.face.getSerializedName());
            if (s.house != null) e.putString("House", s.house.id());
            e.putDouble("Banked", s.banked);
            e.putBoolean("Tithed", s.tithed);
            if (s.owner != null) e.putUUID("Owner", s.owner);
            e.putLong("Seen", s.seen);
            list.add(e);
        }
        tag.put("Spires", list);
        ListTag done = new ListTag();
        for (Transcended t : transcended) {
            CompoundTag e = new CompoundTag();
            e.putLong("Seed", t.seed());
            e.putString("Relic", t.relic());
            e.putUUID("Bearer", t.bearer());
            e.putString("BearerName", t.bearerName());
            ListTag chorus = new ListTag();
            for (String n : t.chorus()) chorus.add(StringTag.valueOf(n));
            e.put("Chorus", chorus);
            e.putLong("Day", t.day());
            e.putFloat("StarYaw", t.starYaw());
            e.putFloat("StarPitch", t.starPitch());
            done.add(e);
        }
        tag.put("Transcended", done);
        tag.putLongArray("Ruins", ruins.stream().mapToLong(Long::longValue).toArray());
        return tag;
    }

    public static TranscendenceData load(CompoundTag tag) {
        TranscendenceData d = new TranscendenceData();
        for (Tag t : tag.getList("Spires", Tag.TAG_COMPOUND)) {
            CompoundTag e = (CompoundTag) t;
            ResourceLocation dim = ResourceLocation.tryParse(e.getString("Dim"));
            if (dim == null) continue;
            ResourceKey<Level> key = ResourceKey.create(Registries.DIMENSION, dim);
            Spire s = new Spire(key, BlockPos.of(e.getLong("Pos")));
            Direction face = Direction.byName(e.getString("Face"));
            if (face != null) s.face = face;
            s.house = House.byId(e.getString("House"));
            s.banked = e.getDouble("Banked");
            s.tithed = e.getBoolean("Tithed");
            if (e.hasUUID("Owner")) s.owner = e.getUUID("Owner");
            s.seen = e.getLong("Seen");
            d.spires.put(key(key, s.pos), s);
        }
        for (Tag t : tag.getList("Transcended", Tag.TAG_COMPOUND)) {
            CompoundTag e = (CompoundTag) t;
            List<String> chorus = new ArrayList<>();
            for (Tag n : e.getList("Chorus", Tag.TAG_STRING)) chorus.add(n.getAsString());
            d.transcended.add(new Transcended(e.getLong("Seed"), e.getString("Relic"), e.getUUID("Bearer"), e.getString("BearerName"),
                    chorus, e.getLong("Day"), e.getFloat("StarYaw"), e.getFloat("StarPitch")));
        }
        for (long r : tag.getLongArray("Ruins")) d.ruins.add(r);
        return d;
    }
}
