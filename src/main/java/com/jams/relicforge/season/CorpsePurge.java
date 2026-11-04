package com.jams.relicforge.season;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.season.WipeSpec;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Audit 2026-11-04 finding 5: a season wipe reaches the Corpse mod's bodies. Since rf709, Lost Property steps aside for
 * Corpse, so a Backrooms death's things lie in a corpse entity, which nothing else in a wipe touches. A wipe notes the
 * player and when it ran; every corpse of theirs born before that (in the world now, or loading later) gives up what the
 * wipe takes, kept for {@code season undo} as the claim purge keeps its takings. Corpses born after the wipe hold what
 * was earned since and are left alone.
 * <p>
 * Corpse's own classes aren't compiled against: a corpse is any entity of the {@code corpse} namespace, its owner the
 * player id found in its saved data, and its items any saved item stack in it, edited in place and loaded back.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class CorpsePurge extends SavedData {
    private static final String NAME = "relicforge_corpse_purge";
    /** On a corpse: when it first came into the world (real time, ms); none means it is older than this purge. */
    private static final String BORN = "RelicforgeCorpseBorn";
    /** The Corpse mod's namespace. */
    private static final String CORPSE = "corpse";

    /** A wipe still owed to old corpses: when it ran and its words. */
    record Owed(long at, String spec) {}

    final Map<UUID, Owed> owed = new HashMap<>();

    static CorpsePurge of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(CorpsePurge::load, CorpsePurge::new, NAME);
    }

    /** A wipe of {@code id} ran now: their corpses born before it give up what it takes. Purges the loaded ones at once. */
    static void wiped(MinecraftServer server, UUID id, WipeSpec spec) {
        CorpsePurge d = of(server);
        d.owed.put(id, new Owed(System.currentTimeMillis(), spec.encode()));
        d.setDirty();
        for (ServerLevel level : server.getAllLevels())
            for (Entity e : level.getAllEntities()) if (corpse(e)) purge(server, e);
    }

    /** {@code season undo}: nothing more is taken from their corpses. */
    static void undone(MinecraftServer server, UUID id) {
        CorpsePurge d = of(server);
        if (d.owed.remove(id) != null) d.setDirty();
    }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        Entity e = event.getEntity();
        if (event.getLevel().isClientSide() || !corpse(e) || e.getServer() == null) return;
        CompoundTag pd = e.getPersistentData();
        if (!event.loadedFromDisk() && !pd.contains(BORN)) pd.putLong(BORN, System.currentTimeMillis());
        purge(e.getServer(), e);
    }

    static boolean corpse(Entity e) {
        var key = ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
        return key != null && key.getNamespace().equals(CORPSE);
    }

    /** Takes what an owed wipe takes out of one corpse born before it. */
    static void purge(MinecraftServer server, Entity e) {
        CorpsePurge d = of(server);
        if (d.owed.isEmpty()) return;
        long born = e.getPersistentData().getLong(BORN);
        CompoundTag tag = e.saveWithoutId(new CompoundTag());
        Set<UUID> ids = new HashSet<>();
        ids(tag, ids, 0);
        for (UUID id : ids) {
            Owed o = d.owed.get(id);
            if (o == null || born >= o.at()) continue;
            ListTag taken = new ListTag();
            if (!items(tag, WipeSpec.parse(o.spec()), taken, 0)) continue;
            e.load(tag);
            ClaimPurge.keep(server, id, taken);
            SeasonLog.write(server, "corpse purge took " + taken.size() + " stack(s) from a corpse of " + id);
            return;
        }
    }

    /** Every player id in saved data: int-array UUIDs, Most/Least pairs, UUID strings. */
    private static void ids(Tag t, Set<UUID> out, int depth) {
        if (depth > 8) return;
        if (t instanceof IntArrayTag a && a.size() == 4) out.add(UUIDUtil.uuidFromIntArray(a.getAsIntArray()));
        else if (t instanceof StringTag s && s.getAsString().length() == 36) {
            try {
                out.add(UUID.fromString(s.getAsString()));
            } catch (IllegalArgumentException ignored) { }
        } else if (t instanceof CompoundTag c) {
            for (String k : c.getAllKeys()) {
                if (k.endsWith("Most") && c.contains(k.substring(0, k.length() - 4) + "Least"))
                    out.add(new UUID(c.getLong(k), c.getLong(k.substring(0, k.length() - 4) + "Least")));
                ids(c.get(k), out, depth + 1);
            }
        } else if (t instanceof ListTag l) for (Tag x : l) ids(x, out, depth + 1);
    }

    /** Walks saved data for item stacks; each the wipe takes is replaced (faded keepsake or empty). True if any was. */
    private static boolean items(Tag t, WipeSpec spec, ListTag taken, int depth) {
        if (depth > 10) return false;
        boolean any = false;
        if (t instanceof CompoundTag c) {
            for (String k : c.getAllKeys()) {
                Tag v = c.get(k);
                if (v instanceof CompoundTag s && stack(s)) {
                    CompoundTag now = replaced(s, spec, taken);
                    if (now != null) {
                        c.put(k, now);
                        any = true;
                    }
                } else any |= items(v, spec, taken, depth + 1);
            }
        } else if (t instanceof ListTag l) {
            for (int i = 0; i < l.size(); i++) {
                Tag v = l.get(i);
                if (v instanceof CompoundTag s && stack(s)) {
                    CompoundTag now = replaced(s, spec, taken);
                    if (now != null) {
                        l.set(i, now);
                        any = true;
                    }
                } else any |= items(v, spec, taken, depth + 1);
            }
        }
        return any;
    }

    private static boolean stack(CompoundTag s) {
        return s.contains("id", Tag.TAG_STRING) && s.contains("Count");
    }

    /** What a saved stack becomes, or null when the wipe leaves it. Keeps its slot number. */
    private static CompoundTag replaced(CompoundTag s, WipeSpec spec, ListTag taken) {
        ItemStack now = ClaimPurge.take(ItemStack.of(s), spec, taken);
        if (now == null) return null;
        CompoundTag out = now.save(new CompoundTag());
        if (s.contains("Slot")) out.put("Slot", s.get("Slot").copy());
        return out;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag l = new ListTag();
        owed.forEach((id, o) -> {
            CompoundTag c = new CompoundTag();
            c.putUUID("Id", id);
            c.putLong("At", o.at());
            c.putString("Spec", o.spec());
            l.add(c);
        });
        tag.put("Owed", l);
        return tag;
    }

    static CorpsePurge load(CompoundTag tag) {
        CorpsePurge d = new CorpsePurge();
        for (Tag t : tag.getList("Owed", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            d.owed.put(c.getUUID("Id"), new Owed(c.getLong("At"), c.getString("Spec")));
        }
        return d;
    }
}
