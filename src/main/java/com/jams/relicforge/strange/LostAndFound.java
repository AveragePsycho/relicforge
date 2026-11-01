package com.jams.relicforge.strange;

import com.jams.relicforge.RelicForge;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.entity.item.ItemExpireEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Strange side SB7 (X8 A): what this world has lost. A player's things that lie on the ground until they vanish (thrown
 * down or dropped dying, anywhere outside the Backrooms, whose own Lost Property keeps theirs) are written down here
 * as they go, if they were worth keeping (one of a kind, enchanted, named, a mob head); the oldest are forgotten past
 * {@link #CAP}. The Lost and Found is built of them, and when it falls every one goes home: into its owner's hands if
 * they're on, else the next time they join. Kept server-wide (the overworld's data).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class LostAndFound extends SavedData {
    static final String NAME = "relicforge_lost_and_found";
    /** At most this many lost things are kept. */
    public static final int CAP = 96;
    /** On a dying player's drops: whose they were (death drops carry no thrower). */
    static final String OWNER = "relicforge_lost_owner";

    public record Lost(UUID owner, ItemStack stack) {}

    private final List<Lost> lost = new ArrayList<>();
    /** Found and on their way home to someone who wasn't on. */
    private final Map<UUID, List<ItemStack>> returning = new HashMap<>();

    static LostAndFound of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(LostAndFound::load, LostAndFound::new, NAME);
    }

    /** Copies of what it's made of, newest first, at most {@code max}. */
    public static List<Lost> look(MinecraftServer server, int max) {
        List<Lost> all = of(server).lost, out = new ArrayList<>();
        for (int i = all.size() - 1; i >= 0 && out.size() < max; i--) out.add(new Lost(all.get(i).owner, all.get(i).stack.copy()));
        return out;
    }

    /** Season wipe: takes what is lost or on its way home for {@code player} that {@code goes}, and hands it back. */
    public static List<ItemStack> seasonTake(MinecraftServer server, UUID player, java.util.function.Predicate<ItemStack> goes) {
        LostAndFound d = of(server);
        List<ItemStack> out = new ArrayList<>();
        d.lost.removeIf(l -> l.owner.equals(player) && goes.test(l.stack) && out.add(l.stack));
        List<ItemStack> r = d.returning.get(player);
        if (r != null) {
            r.removeIf(st -> goes.test(st) && out.add(st));
            if (r.isEmpty()) d.returning.remove(player);
        }
        if (!out.isEmpty()) d.setDirty();
        return out;
    }

    /** Every lost thing goes home; how many. */
    public static int returnAll(MinecraftServer server) {
        LostAndFound d = of(server);
        int n = d.lost.size();
        for (Lost l : d.lost) {
            ServerPlayer p = server.getPlayerList().getPlayer(l.owner);
            if (p != null) give(p, l.stack);
            else d.returning.computeIfAbsent(l.owner, k -> new ArrayList<>()).add(l.stack);
        }
        d.lost.clear();
        d.setDirty();
        return n;
    }

    private static void give(ServerPlayer p, ItemStack s) {
        if (!p.getInventory().add(s)) p.drop(s, false);
    }

    /** Whether a thing is worth writing down as lost. */
    static boolean keeps(ItemStack s) {
        if (s.isEmpty()) return false;
        return s.getMaxStackSize() == 1 || s.isEnchanted() || s.hasCustomHoverName()
                || s.getItem() instanceof net.minecraft.world.item.BlockItem b && b.getBlock() instanceof net.minecraft.world.level.block.AbstractSkullBlock;
    }

    @Nullable
    private static UUID owner(ItemEntity e) {
        if (e.getPersistentData().hasUUID(OWNER)) return e.getPersistentData().getUUID(OWNER);
        CompoundTag t = new CompoundTag();
        e.saveWithoutId(t);
        return t.hasUUID("Thrower") ? t.getUUID("Thrower") : null;
    }

    /** A dying player's drops (outside the Backrooms: its own Lost Property takes those) carry whose they were. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDrops(LivingDropsEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer p)) return;
        for (ItemEntity e : event.getDrops()) e.getPersistentData().putUUID(OWNER, p.getUUID());
    }

    @SubscribeEvent
    public static void onExpire(ItemExpireEvent event) {
        ItemEntity e = event.getEntity();
        if (e.level().isClientSide() || event.isCanceled() || e.getServer() == null || !keeps(e.getItem())) return;
        UUID who = owner(e);
        if (who == null) return;
        LostAndFound d = of(e.getServer());
        d.lost.add(new Lost(who, e.getItem().copy()));
        while (d.lost.size() > CAP) d.lost.remove(0);
        d.setDirty();
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        LostAndFound d = of(p.server);
        List<ItemStack> l = d.returning.remove(p.getUUID());
        if (l == null) return;
        d.setDirty();
        for (ItemStack s : l) give(p, s);
        p.level().playSound(null, p.getX(), p.getY(), p.getZ(), net.minecraft.sounds.SoundEvents.BUNDLE_DROP_CONTENTS,
                net.minecraft.sounds.SoundSource.PLAYERS, 1.0f, 0.8f);
    }

    // --- saving -----------------------------------------------------------------------------------

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag l = new ListTag();
        for (Lost x : lost) {
            CompoundTag t = x.stack.save(new CompoundTag());
            t.putUUID("Owner", x.owner);
            l.add(t);
        }
        tag.put("Lost", l);
        CompoundTag r = new CompoundTag();
        for (Map.Entry<UUID, List<ItemStack>> e : returning.entrySet()) {
            ListTag items = new ListTag();
            for (ItemStack s : e.getValue()) items.add(s.save(new CompoundTag()));
            r.put(e.getKey().toString(), items);
        }
        tag.put("Returning", r);
        return tag;
    }

    static LostAndFound load(CompoundTag tag) {
        LostAndFound d = new LostAndFound();
        for (Tag t : tag.getList("Lost", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            ItemStack s = ItemStack.of(c);
            if (!s.isEmpty() && c.hasUUID("Owner")) d.lost.add(new Lost(c.getUUID("Owner"), s));
        }
        CompoundTag r = tag.getCompound("Returning");
        for (String k : r.getAllKeys()) {
            UUID id;
            try {
                id = UUID.fromString(k);
            } catch (IllegalArgumentException bad) {
                continue;
            }
            List<ItemStack> l = new ArrayList<>();
            for (Tag t : r.getList(k, Tag.TAG_COMPOUND)) {
                ItemStack s = ItemStack.of((CompoundTag) t);
                if (!s.isEmpty()) l.add(s);
            }
            if (!l.isEmpty()) d.returning.put(id, l);
        }
        return d;
    }
}
