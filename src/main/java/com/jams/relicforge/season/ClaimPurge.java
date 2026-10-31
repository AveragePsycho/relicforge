package com.jams.relicforge.season;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.compat.ClaimsCompat;
import com.jams.relicforge.core.season.WipeSpec;
import com.jams.relicforge.party.Owed;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.ContainerEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.IItemHandlerModifiable;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The claim purge (season soft wipe, `claims` on a wipe; Jams 2026-10-30, "loaded now, rest as they load"): every
 * chunk a wiped player claimed (Open Parties and Claims, compat.ClaimsCompat) is gone through once, the loaded ones
 * at once and the rest whenever they next load, a few a tick so nothing stalls. Chests and every other container,
 * shulker boxes inside them, frames, stands, chest carts and items on the ground lose the Relicforge items the wipe
 * takes: relics, artifacts and emblems fade into keepsakes where they lie, shards and materials go. Everything taken
 * is kept in {@code <uuid>-claims.nbt} beside the wipe snapshots, and season undo gives it back through Owed. Party
 * members' things stored in those claims are purged too. Blocks are never touched, unless the wipe said `stations`:
 * then the Relicforge crafting stations in the claims go too (StationSweep.clear), and undo gives them back as items.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class ClaimPurge {
    private ClaimPurge() {}

    /** A player's purge still going: the wipe's words, who ran it, and the chunks not yet gone through, by dimension. */
    public record Purge(String name, String spec, String by, Map<String, Set<Long>> chunks) {
        int left() {
            int n = 0;
            for (Set<Long> s : chunks.values()) n += s.size();
            return n;
        }
    }

    /** Chunks gone through per level per pass, and how often a level passes (ticks). */
    private static final int BUDGET = 4, EVERY = 10;

    /** The chunks {@code id} has claimed, or null without Open Parties and Claims. */
    static Map<String, Set<Long>> claims(MinecraftServer server, UUID id) {
        return ClaimsCompat.claimed(server, id);
    }

    /** Starts purging {@code id}'s claims; the number of claimed chunks, or -1 when claims can't be read. */
    static int start(MinecraftServer server, UUID id, String name, WipeSpec spec, String by) {
        Map<String, Set<Long>> chunks = claims(server, id);
        if (chunks == null) return -1;
        Purge p = new Purge(name, spec.encode(), by, new java.util.LinkedHashMap<>());
        chunks.forEach((dim, set) -> p.chunks().put(dim, new java.util.HashSet<>(set)));
        int n = p.left();
        SeasonData d = SeasonData.of(server);
        if (n > 0) d.purges.put(id, p);
        else d.purges.remove(id);
        d.setDirty();
        SeasonLog.write(server, "claim purge started for " + name + ": " + n + " chunks (by " + by + ")");
        return n;
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level) || level.getGameTime() % EVERY != 3) return;
        SeasonData d = SeasonData.of(level.getServer());
        if (d.purges.isEmpty()) return;
        String dim = level.dimension().location().toString();
        int budget = BUDGET;
        for (Iterator<Map.Entry<UUID, Purge>> pi = d.purges.entrySet().iterator(); pi.hasNext() && budget > 0; ) {
            Map.Entry<UUID, Purge> e = pi.next();
            Purge p = e.getValue();
            Set<Long> here = p.chunks().get(dim);
            if (here == null || here.isEmpty()) continue;
            WipeSpec spec = WipeSpec.parse(p.spec());
            ListTag taken = new ListTag();
            for (Iterator<Long> ci = here.iterator(); ci.hasNext() && budget > 0; ) {
                long c = ci.next();
                ChunkPos cp = new ChunkPos(c);
                LevelChunk chunk = level.getChunkSource().getChunkNow(cp.x, cp.z);
                if (chunk == null || !level.areEntitiesLoaded(c)) continue;
                budget--;
                purge(level, chunk, spec, taken);
                if (spec.stations() == WipeSpec.CLAIM_STATIONS) for (ItemStack st : StationSweep.clear(level, chunk)) {
                    CompoundTag e2 = new CompoundTag();
                    e2.putString("Place", "station");
                    e2.put("Item", st.save(new CompoundTag()));
                    taken.add(e2);
                }
                ci.remove();
                d.setDirty();
            }
            if (here.isEmpty()) p.chunks().remove(dim);
            if (!taken.isEmpty()) {
                keep(level.getServer(), e.getKey(), taken);
                SeasonLog.write(level.getServer(), "claim purge for " + p.name() + " took " + taken.size() + " stack(s) in " + dim);
            }
            if (p.chunks().isEmpty()) {
                pi.remove();
                d.setDirty();
                SeasonLog.write(level.getServer(), "claim purge for " + p.name() + " finished");
            }
        }
    }

    /** Goes through one loaded chunk: its block entities, then the entities standing in it. */
    static void purge(ServerLevel level, LevelChunk chunk, WipeSpec spec, ListTag taken) {
        for (BlockEntity be : List.copyOf(chunk.getBlockEntities().values())) {
            if (be instanceof Container c) {
                container(c, spec, taken);
                continue;
            }
            be.getCapability(ForgeCapabilities.ITEM_HANDLER).ifPresent(h -> handler(h, spec, taken));
        }
        ChunkPos cp = chunk.getPos();
        AABB box = new AABB(cp.getMinBlockX(), level.getMinBuildHeight(), cp.getMinBlockZ(),
                cp.getMaxBlockX() + 1, level.getMaxBuildHeight(), cp.getMaxBlockZ() + 1);
        for (Entity en : level.getEntities((Entity) null, box, x -> !(x instanceof Player))) {
            if (en instanceof ItemEntity ie) {
                ItemStack now = take(ie.getItem(), spec, taken);
                if (now != null) {
                    if (now.isEmpty()) ie.discard();
                    else ie.setItem(now);
                }
            } else if (en instanceof ItemFrame f) {
                ItemStack now = take(f.getItem(), spec, taken);
                if (now != null) f.setItem(now, false);
            } else if (en instanceof ContainerEntity c) {
                container(c, spec, taken);
            } else if (en instanceof LivingEntity le) {
                for (EquipmentSlot slot : EquipmentSlot.values()) {
                    ItemStack now = take(le.getItemBySlot(slot), spec, taken);
                    if (now != null) le.setItemSlot(slot, now);
                }
            }
        }
    }

    private static void container(Container c, WipeSpec spec, ListTag taken) {
        boolean any = false;
        for (int i = 0; i < c.getContainerSize(); i++) {
            ItemStack now = take(c.getItem(i), spec, taken);
            if (now == null) continue;
            c.setItem(i, now);
            any = true;
        }
        if (any) c.setChanged();
    }

    /** Another mod's storage that isn't a vanilla Container; only one that lets a slot be set is touched. */
    private static void handler(IItemHandler h, WipeSpec spec, ListTag taken) {
        handler(h, spec, taken, SeasonWipe.DEPTH);
    }

    private static void handler(IItemHandler h, WipeSpec spec, ListTag taken, int depth) {
        if (!(h instanceof IItemHandlerModifiable m)) return;
        for (int i = 0; i < m.getSlots(); i++) {
            ItemStack now = take(m.getStackInSlot(i).copy(), spec, taken, depth);
            if (now != null) m.setStackInSlot(i, now);
        }
    }

    /**
     * What {@code s} becomes, or null to leave it as it is: a faded copy of a relic, artifact or emblem the wipe takes,
     * nothing for a shard or material it takes, or the same box with its contents gone through (a shulker box, or
     * anything else carrying BlockEntityTag Items). A backpack's own slots (kept outside the item, reached through its
     * item handler) are gone through in place, bags in bags {@link SeasonWipe#DEPTH} deep. What's taken is kept in
     * {@code taken}.
     */
    static ItemStack take(ItemStack s, WipeSpec spec, ListTag taken) {
        return take(s, spec, taken, SeasonWipe.DEPTH);
    }

    private static ItemStack take(ItemStack s, WipeSpec spec, ListTag taken, int depth) {
        if (s.isEmpty()) return null;
        SeasonItems.Kind k = SeasonItems.classify(s);
        if (k != null && spec.takes(k.cls(), k.tier())) {
            CompoundTag e = new CompoundTag();
            e.putString("Place", "claim");
            e.put("Item", s.copy().save(new CompoundTag()));
            taken.add(e);
            if (spec.erase()) return ItemStack.EMPTY;
            ItemStack faded = s.copy();
            return Fading.fade(faded) ? faded : ItemStack.EMPTY;
        }
        if (depth > 0) {
            IItemHandler bag = SeasonWipe.bag(s);
            if (bag != null) handler(bag, spec, taken, depth - 1);
        }
        ItemStack box = s.copy();
        CompoundTag bet = box.getTagElement("BlockEntityTag");
        if (bet == null || !bet.contains("Items", Tag.TAG_LIST)) return null;
        ListTag items = bet.getList("Items", Tag.TAG_COMPOUND);
        boolean any = false;
        for (int i = items.size() - 1; i >= 0; i--) {
            CompoundTag slot = items.getCompound(i);
            ItemStack now = take(ItemStack.of(slot), spec, taken, depth - 1);
            if (now == null) continue;
            any = true;
            if (now.isEmpty()) items.remove(i);
            else {
                CompoundTag saved = now.save(new CompoundTag());
                if (slot.contains("Slot")) saved.putByte("Slot", slot.getByte("Slot"));
                items.set(i, saved);
            }
        }
        return any ? box : null;
    }

    // --- what was taken, and undo ------------------------------------------------------------------------------------

    private static File file(MinecraftServer server, UUID id) {
        return new File(SeasonWipe.dir(server, SeasonData.of(server).season()), id + "-claims.nbt");
    }

    private static void keep(MinecraftServer server, UUID id, ListTag more) {
        File f = file(server, id);
        File dir = f.getParentFile();
        if (!dir.isDirectory() && !dir.mkdirs()) RelicForge.LOGGER.warn("[Relicforge] season: couldn't make {}", dir);
        try {
            CompoundTag t = f.exists() ? NbtIo.readCompressed(f) : new CompoundTag();
            ListTag all = t.getList("Items", Tag.TAG_COMPOUND);
            all.addAll(more);
            t.put("Items", all);
            NbtIo.writeCompressed(t, f);
        } catch (IOException e) {
            RelicForge.LOGGER.error("[Relicforge] season: couldn't keep claim purge items for {}", id, e);
        }
    }

    /**
     * Stops {@code id}'s purge and gives back, through Owed, everything it took this season (the keepsakes it left
     * stay where they are). Returns how many stacks came back.
     */
    static int undo(MinecraftServer server, UUID id) {
        SeasonData d = SeasonData.of(server);
        if (d.purges.remove(id) != null) d.setDirty();
        File f = file(server, id);
        if (!f.exists()) return 0;
        List<ItemStack> back = new ArrayList<>();
        try {
            for (Tag x : NbtIo.readCompressed(f).getList("Items", Tag.TAG_COMPOUND)) back.add(ItemStack.of(((CompoundTag) x).getCompound("Item")));
        } catch (IOException e) {
            RelicForge.LOGGER.error("[Relicforge] season: couldn't read {}", f, e);
            return 0;
        }
        for (ItemStack s : back) Owed.give(server, id, s);
        if (!f.renameTo(new File(f.getParentFile(), f.getName() + "." + System.currentTimeMillis() + ".undone"))) f.delete();
        return back.size();
    }
}
