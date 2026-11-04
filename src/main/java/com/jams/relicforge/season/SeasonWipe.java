package com.jams.relicforge.season;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.archivist.ArchivistState;
import com.jams.relicforge.backrooms.LostBelongings;
import com.jams.relicforge.blight.Ledger;
import com.jams.relicforge.blight.spine.Spine;
import com.jams.relicforge.core.season.ItemClass;
import com.jams.relicforge.core.season.PlayerKeys;
import com.jams.relicforge.core.season.Ranks;
import com.jams.relicforge.core.season.WipeSection;
import com.jams.relicforge.core.season.WipeSpec;
import com.jams.relicforge.evolve.OfferingsData;
import com.jams.relicforge.grove.GroveSavedData;
import com.jams.relicforge.party.Owed;
import com.jams.relicforge.plague.StrainBook;
import com.jams.relicforge.pocket.Pocket;
import com.jams.relicforge.pvp.PvpData;
import com.jams.relicforge.research.ResearchData;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.stats.StatService;
import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Takes one online player's Relicforge progress back to the start, section by section (core.season.WipeSpec), or
 * just counts what it would take ({@link #plan}). Before anything is touched, every part is written into a snapshot
 * file under {@code <world>/relicforge/seasons/<season>/}, which {@link #undo} puts back until the next season turn.
 * Blocks, vanilla items and vanilla XP are never looked at; offline players wait for their next login (SeasonService).
 */
public final class SeasonWipe {
    private SeasonWipe() {}

    /** What a wipe took, or would take: for the admin's preview and the log. */
    public static final class Tally {
        public final String player;
        public int levelFrom = -1, pages, keys, advancements, effects;
        public boolean research, ledger;
        /** "relic fabled" -> how many. */
        public final Map<String, Long> items = new TreeMap<>();

        Tally(String player) {
            this.player = player;
        }

        void item(SeasonItems.Kind k, long n) {
            String key = k.cls().id() + (k.tier() == Ranks.NONE ? "" : " " + Ranks.name(k.tier()));
            items.merge(key, n, Long::sum);
        }

        public boolean empty() {
            return levelFrom <= 1 && pages == 0 && keys == 0 && advancements == 0 && effects == 0 && !research && !ledger && items.isEmpty();
        }

        public String line() {
            List<String> parts = new ArrayList<>();
            if (levelFrom > 1) parts.add("level " + levelFrom + " -> 1");
            if (pages > 0) parts.add(pages + " New Leaf page" + (pages == 1 ? "" : "s"));
            items.forEach((k, n) -> parts.add(n + " " + k));
            if (research) parts.add("research");
            if (ledger) parts.add("Ledger book");
            if (keys > 0) parts.add(keys + " rite/knowledge record" + (keys == 1 ? "" : "s"));
            if (advancements > 0) parts.add(advancements + " advancements");
            if (effects > 0) parts.add(effects + " effect" + (effects == 1 ? "" : "s"));
            return player + ": " + (parts.isEmpty() ? "nothing to take" : String.join(", ", parts));
        }
    }

    /** Counts what {@code spec} would take from {@code p}, touching nothing. */
    public static Tally plan(ServerPlayer p, WipeSpec spec) {
        return run(p, spec, null);
    }

    /** Takes it, after writing the snapshot; {@code by} is who ran it, for the snapshot and the log. */
    public static Tally apply(ServerPlayer p, WipeSpec spec, String by) {
        CompoundTag snap = new CompoundTag();
        snap.putString("Spec", spec.encode());
        snap.putString("By", by);
        snap.putLong("At", System.currentTimeMillis());
        Tally t = run(p, spec, snap);
        save(p, snap);
        CorpsePurge.wiped(p.server, p.getUUID(), spec);   // audit 2026-11-04 finding 5: their Corpse bodies too
        SeasonData d = SeasonData.of(p.server);
        d.wipes.merge(p.getUUID(), 1, Integer::sum);
        d.setDirty();
        SeasonLog.write(p.server, "wiped " + t.line() + " [" + (spec.encode().isEmpty() ? "everything" : spec.encode()) + "] by " + by);
        SeasonSync.send(p);
        return t;
    }

    private static Tally run(ServerPlayer p, WipeSpec spec, CompoundTag snap) {
        boolean dry = snap == null;
        MinecraftServer server = p.server;
        UUID id = p.getUUID();
        Tally t = new Tally(p.getGameProfile().getName());
        ListTag taken = new ListTag();
        Set<Long> seeds = new LinkedHashSet<>();

        // The Spatial Core: Assimilation, New Leaf, discoveries, and the relics, trinkets and Kit in it.
        SpatialCore core = SpatialCore.get(p).orElse(null);
        if (core != null) {
            CompoundTag was = core.save(), now = was.copy();
            CompoundTag st = now.getCompound("Stats");
            if (spec.has(WipeSection.LEVEL)) {
                t.levelFrom = core.stats().level();
                st.putLong("Xp", 0);
                st.putIntArray("Spent", new int[core.stats().spentArray().length]);
                st.putInt("Peak", 1);
                st.put("Bosses", new ListTag());
            }
            if (spec.has(WipeSection.LEAF)) {
                t.pages = core.stats().leaf().leaves();
                st.remove("Leaf");
            }
            if (spec.has(WipeSection.KNOWLEDGE)) st.put("Discovered", new ListTag());
            now.put("Stats", st);
            for (String list : new String[] {"Slots", "Trinkets", "Kit"}) {
                ListTag l = now.getList(list, Tag.TAG_COMPOUND);
                l.removeIf(x -> goes(spec, ItemStack.of((CompoundTag) x), "core", t, null, seeds));
            }
            if (!dry) {
                snap.put("Core", was);
                core.load(now);
                StatService.sync(p, core);
            }
        }

        // The Sub-space Pocket: its piles, and its size with the materials.
        Pocket pocket = Pocket.get(p).orElse(null);
        if (pocket != null) {
            CompoundTag was = pocket.save(), now = was.copy();
            ListTag piles = now.getList("Piles", Tag.TAG_COMPOUND);
            piles.removeIf(x -> {
                CompoundTag e = (CompoundTag) x;
                ItemStack s = ItemStack.of(e.getCompound("Item"));
                SeasonItems.Kind k = SeasonItems.classify(s);
                if (k == null || !spec.takes(k.cls(), k.tier())) return false;
                t.item(k, e.getLong("Count"));
                seeds.addAll(SeasonItems.seeds(s));
                return true;
            });
            if (spec.has(WipeSection.MATERIALS)) now.putInt("Tier", 0);
            if (!dry) {
                snap.put("Pocket", was);
                pocket.load(now);
            }
        }

        // What they carry: inventory (armour and offhand too), the stack on the cursor, the ender chest.
        takeFrom(spec, p.getInventory(), "inventory", t, dry ? null : taken, seeds);
        takeFrom(spec, p.getEnderChestInventory(), "ender", t, dry ? null : taken, seeds);
        ItemStack carried = p.containerMenu.getCarried();
        if (goes(spec, carried, "cursor", t, dry ? null : taken, seeds)) {
            if (!dry) p.containerMenu.setCarried(ItemStack.EMPTY);
        } else inside(spec, carried, t, dry ? null : taken, seeds, DEPTH);
        // Backpacks worn in Curios slots.
        net.minecraftforge.items.IItemHandler worn = com.jams.relicforge.compat.CuriosCompat.worn(p);
        if (worn != null) bagSlots(spec, worn, t, dry ? null : taken, seeds, DEPTH);
        if (!dry) {
            p.getInventory().setChanged();
            p.containerMenu.broadcastChanges();
            // Waiting for them elsewhere: Owed, Lost Property, boss altars.
            java.util.function.Predicate<ItemStack> wanted = s -> {
                SeasonItems.Kind k = SeasonItems.classify(s);
                return k != null && spec.takes(k.cls(), k.tier());
            };
            List<ItemStack> away = new ArrayList<>(Owed.seasonTake(server, id, wanted));
            away.addAll(LostBelongings.seasonTake(server, id, wanted));
            away.addAll(com.jams.relicforge.strange.LostAndFound.seasonTake(server, id, wanted));
            away.addAll(OfferingsData.of(server).seasonTake(id, wanted));
            for (ItemStack s : away) goes(spec, s, "owed", t, taken, seeds);
        }

        // Effects on them: Paths, Ascendancies, Echoes and relics give long or endless ones (Bloodcaster's regeneration)
        // that nothing takes off once what gave them is gone, so a wipe of any of those clears every effect.
        ListTag effects = new ListTag();
        if (spec.has(WipeSection.LEVEL) || spec.has(WipeSection.LEAF) || spec.has(WipeSection.RELICS)) {
            t.effects = p.getActiveEffects().size();
            if (!dry) {
                for (net.minecraft.world.effect.MobEffectInstance e : p.getActiveEffects()) effects.add(e.save(new CompoundTag()));
                p.removeAllEffects();
            }
        }

        // Their own data keys (rites, knowledge, Backrooms habits, Ledger errands...).
        CompoundTag root = p.getPersistentData();
        CompoundTag persisted = root.getCompound(Player.PERSISTED_NBT_TAG);
        CompoundTag keysRoot = new CompoundTag(), keysKept = new CompoundTag();
        t.keys += keys(spec, root, keysRoot, dry, true);
        t.keys += keys(spec, persisted, keysKept, dry, false);

        // Their part of the world's records.
        CompoundTag parts = new CompoundTag();
        if (spec.has(WipeSection.RESEARCH)) {
            t.research = ResearchData.of(server).peek(id) != null;
            if (!dry) parts.put("Research", ResearchData.of(server).seasonTake(id));
        }
        if (spec.has(WipeSection.LEDGER)) {
            t.ledger = true;
            if (!dry) {
                parts.put("Ledger", Ledger.of(server).seasonTake(id));
                parts.put("Spine", Spine.of(server).seasonTake(id));
            }
        }
        if (spec.has(WipeSection.BACKROOMS) && !dry) parts.put("Pvp", PvpData.of(server).seasonTake(id));
        if (spec.has(WipeSection.KNOWLEDGE) && !dry) parts.putInt("Journal", ArchivistState.of(server).seasonTake(id));
        if (spec.has(WipeSection.RELICS) && !dry && !seeds.isEmpty()) {
            parts.put("Strains", StrainBook.get(server).seasonTake(id, seeds));
            GroveSavedData grove = GroveSavedData.get(server);
            for (long seed : seeds) grove.forget(id, seed); // its plants go as they next load
        }

        // Relicforge's advancements, criterion by criterion.
        CompoundTag adv = new CompoundTag();
        if (spec.has(WipeSection.ADVANCEMENTS)) {
            for (Advancement a : server.getAdvancements().getAllAdvancements()) {
                if (!a.getId().getNamespace().equals(RelicForge.MODID)) continue;
                AdvancementProgress pr = p.getAdvancements().getOrStartProgress(a);
                List<String> done = new ArrayList<>();
                for (String c : pr.getCompletedCriteria()) done.add(c);
                if (done.isEmpty()) continue;
                t.advancements++;
                if (dry) continue;
                ListTag l = new ListTag();
                for (String c : done) {
                    l.add(StringTag.valueOf(c));
                    p.getAdvancements().revoke(a, c);
                }
                adv.put(a.getId().toString(), l);
            }
        }

        if (!dry) {
            snap.put("Items", taken);
            CompoundTag keys = new CompoundTag();
            keys.put("Root", keysRoot);
            keys.put("Persisted", keysKept);
            snap.put("Keys", keys);
            snap.put("Parts", parts);
            snap.put("Advancements", adv);
            snap.put("Effects", effects);
            p.refreshTabListName();
        }
        return t;
    }

    private static void takeFrom(WipeSpec spec, Container c, String place, Tally t, ListTag taken, Set<Long> seeds) {
        for (int i = 0; i < c.getContainerSize(); i++) {
            ItemStack s = c.getItem(i);
            if (goes(spec, s, place, t, taken, seeds)) {
                if (taken != null) c.setItem(i, ItemStack.EMPTY);
            } else inside(spec, s, t, taken, seeds, DEPTH);
        }
        if (taken != null) c.setChanged();
    }

    // --- what's packed inside a carried stack (Jams 2026-10-31) -----------------------------------------------------------
    // A shulker box's or bundle's items are in the stack's tag; a backpack's (Sophisticated Backpacks) are kept by the
    // bag's id outside the item and reached through its item handler, as blight/annex/Haul does. Bags in bags too.

    /** How deep boxes and bags inside one another are looked into. */
    static final int DEPTH = 4;

    /** The slots of whatever storage a stack carries (a backpack's), or null. */
    static net.minecraftforge.items.IItemHandler bag(ItemStack s) {
        if (s.isEmpty()) return null;
        try {
            return s.getCapability(net.minecraftforge.common.capabilities.ForgeCapabilities.ITEM_HANDLER).resolve().orElse(null);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Takes what goes out of {@code s}'s contents, in place (counted only when {@code taken} is null). */
    private static void inside(WipeSpec spec, ItemStack s, Tally t, ListTag taken, Set<Long> seeds, int depth) {
        if (s.isEmpty() || depth <= 0) return;
        net.minecraftforge.items.IItemHandler h = bag(s);
        if (h != null) bagSlots(spec, h, t, taken, seeds, depth);
        CompoundTag tag = s.getTag();
        if (tag == null) return;
        boolean changed = tagItems(spec, tag, t, taken, seeds, depth);
        CompoundTag bet = tag.getCompound("BlockEntityTag");
        if (tag.contains("BlockEntityTag", Tag.TAG_COMPOUND)) changed |= tagItems(spec, bet, t, taken, seeds, depth);
        if (changed) s.setTag(tag);
    }

    /** A box's or bundle's "Items" list in {@code holder}: what goes is taken out of it, the rest looked inside. */
    private static boolean tagItems(WipeSpec spec, CompoundTag holder, Tally t, ListTag taken, Set<Long> seeds, int depth) {
        if (!holder.contains("Items", Tag.TAG_LIST)) return false;
        ListTag items = holder.getList("Items", Tag.TAG_COMPOUND);
        boolean changed = false;
        for (int i = items.size() - 1; i >= 0; i--) {
            CompoundTag e = items.getCompound(i);
            ItemStack x = ItemStack.of(e);
            if (goes(spec, x, "bag", t, taken, seeds)) {
                if (taken != null) {
                    items.remove(i);
                    changed = true;
                }
                continue;
            }
            CompoundTag before = x.getTag() == null ? null : x.getTag().copy();
            inside(spec, x, t, taken, seeds, depth - 1);
            if (taken != null && !java.util.Objects.equals(before, x.getTag())) {
                CompoundTag saved = x.save(new CompoundTag());
                if (e.contains("Slot")) saved.putByte("Slot", e.getByte("Slot"));
                items.set(i, saved);
                changed = true;
            }
        }
        return changed;
    }

    private static void bagSlots(WipeSpec spec, net.minecraftforge.items.IItemHandler h, Tally t, ListTag taken, Set<Long> seeds, int depth) {
        try {
            for (int i = 0; i < h.getSlots(); i++) {
                ItemStack x = h.getStackInSlot(i);
                if (x.isEmpty()) continue;
                if (goes(spec, x, "bag", t, taken, seeds)) {
                    if (taken == null) continue;
                    if (h instanceof net.minecraftforge.items.IItemHandlerModifiable m) m.setStackInSlot(i, ItemStack.EMPTY);
                    else h.extractItem(i, x.getCount(), false);
                    continue;
                }
                ItemStack y = x.copy();
                CompoundTag before = y.getTag() == null ? null : y.getTag().copy();
                inside(spec, y, t, taken, seeds, depth - 1);
                if (taken != null && !java.util.Objects.equals(before, y.getTag()) && h instanceof net.minecraftforge.items.IItemHandlerModifiable m)
                    m.setStackInSlot(i, y);
            }
        } catch (RuntimeException e) {
            RelicForge.LOGGER.warn("[Relicforge] season: couldn't go through a bag's slots", e);
        }
    }

    /** Whether {@code s} goes; counted, and kept in {@code taken} (when there is one) with where it was. */
    private static boolean goes(WipeSpec spec, ItemStack s, String place, Tally t, ListTag taken, Set<Long> seeds) {
        SeasonItems.Kind k = SeasonItems.classify(s);
        if (k == null || !spec.takes(k.cls(), k.tier())) return false;
        t.item(k, s.getCount());
        seeds.addAll(SeasonItems.seeds(s));
        if (taken != null) {
            CompoundTag e = new CompoundTag();
            e.putString("Place", place);
            e.put("Item", s.copy().save(new CompoundTag()));
            taken.add(e);
        }
        return true;
    }

    private static int keys(WipeSpec spec, CompoundTag from, CompoundTag into, boolean dry, boolean root) {
        int n = 0;
        for (String k : new ArrayList<>(from.getAllKeys())) {
            if (root && k.equals(Player.PERSISTED_NBT_TAG)) continue;
            WipeSection s = PlayerKeys.section(k);
            if (s == null || !spec.has(s)) continue;
            n++;
            if (dry) continue;
            into.put(k, from.get(k).copy());
            from.remove(k);
        }
        return n;
    }

    // --- snapshots and undo ------------------------------------------------------------------------------------------

    static File dir(MinecraftServer server, int season) {
        return server.getWorldPath(LevelResource.ROOT).resolve("relicforge").resolve("seasons").resolve(Integer.toString(season)).toFile();
    }

    private static void save(ServerPlayer p, CompoundTag snap) {
        File dir = dir(p.server, SeasonData.of(p.server).season());
        if (!dir.isDirectory() && !dir.mkdirs()) RelicForge.LOGGER.warn("[Relicforge] season: couldn't make {}", dir);
        int n = 1;
        while (new File(dir, p.getUUID() + "-" + n + ".nbt").exists()) n++;
        try {
            NbtIo.writeCompressed(snap, new File(dir, p.getUUID() + "-" + n + ".nbt"));
        } catch (IOException e) {
            RelicForge.LOGGER.error("[Relicforge] season: couldn't write the snapshot for {}", p.getGameProfile().getName(), e);
        }
    }

    /** The newest snapshot of {@code id} this season, or null. */
    static File latest(MinecraftServer server, UUID id) {
        File dir = dir(server, SeasonData.of(server).season());
        int n = 1;
        File last = null;
        for (File f = new File(dir, id + "-" + n + ".nbt"); f.exists(); f = new File(dir, id + "-" + (++n) + ".nbt")) last = f;
        return last;
    }

    /** Puts back what the newest wipe of {@code p} this season took. False with nothing to put back. */
    public static boolean undo(ServerPlayer p, String by) {
        MinecraftServer server = p.server;
        File f = latest(server, p.getUUID());
        if (f == null) return false;
        CompoundTag snap;
        try {
            snap = NbtIo.readCompressed(f);
        } catch (IOException e) {
            RelicForge.LOGGER.error("[Relicforge] season: couldn't read {}", f, e);
            return false;
        }
        UUID id = p.getUUID();
        SpatialCore.get(p).ifPresent(core -> {
            if (!snap.contains("Core")) return;
            core.load(snap.getCompound("Core"));
            StatService.sync(p, core);
        });
        Pocket.get(p).ifPresent(pocket -> {
            if (snap.contains("Pocket")) pocket.load(snap.getCompound("Pocket"));
        });
        for (Tag x : snap.getList("Items", Tag.TAG_COMPOUND)) {
            CompoundTag e = (CompoundTag) x;
            if (e.getString("Place").equals("core")) continue; // back with the Core
            Owed.give(server, id, ItemStack.of(e.getCompound("Item")));
        }
        CompoundTag keys = snap.getCompound("Keys");
        CompoundTag root = p.getPersistentData();
        CompoundTag kr = keys.getCompound("Root");
        for (String k : kr.getAllKeys()) root.put(k, kr.get(k).copy());
        CompoundTag kp = keys.getCompound("Persisted");
        if (!kp.isEmpty()) {
            CompoundTag persisted = root.getCompound(Player.PERSISTED_NBT_TAG);
            for (String k : kp.getAllKeys()) persisted.put(k, kp.get(k).copy());
            root.put(Player.PERSISTED_NBT_TAG, persisted);
        }
        CompoundTag parts = snap.getCompound("Parts");
        if (parts.contains("Research")) ResearchData.of(server).seasonGive(id, parts.getCompound("Research"));
        if (parts.contains("Ledger")) Ledger.of(server).seasonGive(id, parts.getCompound("Ledger"));
        if (parts.contains("Spine")) Spine.of(server).seasonGive(id, parts.getCompound("Spine"));
        if (parts.contains("Pvp")) PvpData.of(server).seasonGive(id, parts.getCompound("Pvp"));
        if (parts.contains("Journal")) ArchivistState.of(server).seasonGive(id, parts.getInt("Journal"));
        if (parts.contains("Strains")) StrainBook.get(server).seasonGive(parts.getCompound("Strains"));
        CompoundTag adv = snap.getCompound("Advancements");
        for (String k : adv.getAllKeys()) {
            Advancement a = server.getAdvancements().getAdvancement(new net.minecraft.resources.ResourceLocation(k));
            if (a == null) continue;
            for (Tag c : adv.getList(k, Tag.TAG_STRING)) p.getAdvancements().award(a, c.getAsString());
        }
        for (Tag x : snap.getList("Effects", Tag.TAG_COMPOUND)) {
            net.minecraft.world.effect.MobEffectInstance e = net.minecraft.world.effect.MobEffectInstance.load((CompoundTag) x);
            if (e != null) p.addEffect(e);
        }
        CorpsePurge.undone(server, id);
        int purged = ClaimPurge.undo(server, id);
        if (purged > 0) SeasonLog.write(server, "gave back " + purged + " claim-purged stack(s) to " + p.getGameProfile().getName());
        p.refreshTabListName();
        if (!f.renameTo(new File(f.getParentFile(), f.getName() + ".undone"))) f.delete();
        SeasonData d = SeasonData.of(server);
        d.wipes.computeIfPresent(id, (k, v) -> v > 1 ? v - 1 : null);
        d.setDirty();
        SeasonLog.write(server, "undid the last wipe of " + p.getGameProfile().getName() + " (by " + by + ")");
        SeasonSync.send(p);
        return true;
    }
}
