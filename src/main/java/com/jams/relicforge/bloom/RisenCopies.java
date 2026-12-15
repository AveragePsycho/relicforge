package com.jams.relicforge.bloom;

import com.jams.relicforge.core.infected.BloomKind;
import com.jams.relicforge.entity.RisenCopy;
import com.jams.relicforge.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * Raising a player's risen copy (outbreak thread A builds the copy; the infection thread decides when: it calls
 * {@link #rise} from a player's death while infected in a city, and installs {@link #KILLED_BY_OWNER}).
 */
@net.minecraftforge.fml.common.Mod.EventBusSubscriber(modid = com.jams.relicforge.RelicForge.MODID)
public final class RisenCopies {
    private RisenCopies() {}

    /** Called when a copy's own player kills it (the infection thread clears their Bloom and pays research). */
    public static volatile BiConsumer<ServerPlayer, RisenCopy> KILLED_BY_OWNER = (p, c) -> {};

    /** Raises {@code dead}'s copy at {@code at}: the strain of that spot at Rooted, in their armour look. Null if it can't. */
    @Nullable
    public static RisenCopy rise(ServerPlayer dead, BlockPos at) {
        ServerLevel level = dead.serverLevel();
        RisenCopy copy = ModEntities.RISEN_COPY.get().create(level);
        if (copy == null) return null;
        BloomKind kind = BloomSites.kindAt(level, at, level.getRandom().nextLong());
        copy.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, dead.getYRot(), 0);
        copy.copyOf(dead, kind, slim(dead));
        Ledger ledger = Ledger.of(level.getServer());
        copy.setEpoch(ledger.epoch);
        // One copy a player: a second death replaces the first (gone now if it's loaded, else as soon as it loads).
        // (Written down before it joins: joining checks it's the latest.)
        UUID before = ledger.copies.put(dead.getUUID(), copy.getUUID());
        ledger.setDirty();
        if (!level.addFreshEntity(copy)) {
            if (before != null) ledger.copies.put(dead.getUUID(), before);
            else ledger.copies.remove(dead.getUUID());
            return null;
        }
        if (before != null) {
            for (ServerLevel l : level.getServer().getAllLevels()) {
                Entity old = l.getEntity(before);
                if (old != null) old.discard();
            }
        }
        return copy;
    }

    /** Season turn: every copy goes (loaded ones now, the rest as they load). */
    public static void seasonReset(net.minecraft.server.MinecraftServer server) {
        Ledger ledger = Ledger.of(server);
        ledger.epoch++;
        ledger.copies.clear();
        ledger.setDirty();
        for (ServerLevel l : server.getAllLevels())
            for (Entity e : l.getAllEntities()) if (e instanceof RisenCopy) e.discard();
    }

    /** A copy that isn't its player's latest, or is from an older season, doesn't come back when it loads. */
    @net.minecraftforge.eventbus.api.SubscribeEvent
    public static void onJoin(net.minecraftforge.event.entity.EntityJoinLevelEvent event) {
        if (!(event.getEntity() instanceof RisenCopy c) || !(event.getLevel() instanceof ServerLevel level)) return;
        Ledger ledger = Ledger.of(level.getServer());
        UUID owner = c.owner().orElse(null);
        if (c.epoch() != ledger.epoch || owner == null || !c.getUUID().equals(ledger.copies.get(owner))) event.setCanceled(true);
    }

    /** Each player's latest copy and the season count, kept with the overworld. */
    static final class Ledger extends SavedData {
        static final String NAME = com.jams.relicforge.RelicForge.MODID + "_risen_copies";
        final java.util.Map<UUID, UUID> copies = new java.util.HashMap<>();
        int epoch;

        static Ledger of(net.minecraft.server.MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(Ledger::load, Ledger::new, NAME);
        }

        @Override
        public net.minecraft.nbt.CompoundTag save(net.minecraft.nbt.CompoundTag tag) {
            tag.putInt("Epoch", epoch);
            net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
            copies.forEach((o, c) -> {
                net.minecraft.nbt.CompoundTag t = new net.minecraft.nbt.CompoundTag();
                t.putUUID("Owner", o);
                t.putUUID("Copy", c);
                list.add(t);
            });
            tag.put("Copies", list);
            return tag;
        }

        static Ledger load(net.minecraft.nbt.CompoundTag tag) {
            Ledger d = new Ledger();
            d.epoch = tag.getInt("Epoch");
            for (net.minecraft.nbt.Tag t : tag.getList("Copies", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
                net.minecraft.nbt.CompoundTag c = (net.minecraft.nbt.CompoundTag) t;
                d.copies.put(c.getUUID("Owner"), c.getUUID("Copy"));
            }
            return d;
        }
    }

    /** Whose copy an entity is, if it is one. */
    public static Optional<UUID> ownerOf(Entity e) {
        return e instanceof RisenCopy c ? c.owner() : Optional.empty();
    }

    /** Whether a player's skin has slim arms: the server can only read it from their skin's metadata, when it's there. */
    private static boolean slim(ServerPlayer p) {
        for (com.mojang.authlib.properties.Property prop : p.getGameProfile().getProperties().get("textures")) {
            try {
                String json = new String(java.util.Base64.getDecoder().decode(prop.getValue()), java.nio.charset.StandardCharsets.UTF_8);
                return json.contains("\"slim\"");
            } catch (IllegalArgumentException ignored) {
                return false;
            }
        }
        return false;
    }
}
