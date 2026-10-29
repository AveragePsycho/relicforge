package com.jams.relicforge.backrooms;

import com.jams.relicforge.RelicForge;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What a player carried when they died in the Backrooms (polish audit 2026-10-25 P8, Q11 A): handed in to Lost Property
 * instead of left on a floor nobody can find again. On their next trip in, a Lost Property of their own turns up out of
 * sight nearby (backrooms.LostProperty, a drawer shutting somewhere is the only tell), and any Lost Property they open
 * hands it back. Kept server-wide (the overworld's data), across deaths, restarts and trips.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class LostBelongings extends SavedData {
    static final String NAME = "relicforge_lost_belongings";

    private final Map<UUID, List<ItemStack>> held = new HashMap<>();

    static LostBelongings of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(LostBelongings::load, LostBelongings::new, NAME);
    }

    /** Season wipe: takes what Lost Property holds for {@code player} that {@code goes}, and hands it back. */
    public static List<ItemStack> seasonTake(MinecraftServer server, UUID player, java.util.function.Predicate<ItemStack> goes) {
        LostBelongings d = of(server);
        List<ItemStack> mine = d.held.get(player), out = new ArrayList<>();
        if (mine == null) return out;
        mine.removeIf(s -> goes.test(s) && out.add(s));
        if (mine.isEmpty()) d.held.remove(player);
        if (!out.isEmpty()) d.setDirty();
        return out;
    }

    /** Whether {@code id} has things waiting. */
    public static boolean waiting(MinecraftServer server, UUID id) {
        List<ItemStack> l = of(server).held.get(id);
        return l != null && !l.isEmpty();
    }

    /** Everything a player who died in here dropped goes to Lost Property (after any mod that kept it, a gravestone's say). */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDrops(LivingDropsEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer p) || !Backrooms.inside(p.level())) return;
        if (event.getDrops().isEmpty()) return;
        LostBelongings d = of(p.server);
        List<ItemStack> into = d.held.computeIfAbsent(p.getUUID(), k -> new ArrayList<>());
        for (ItemEntity e : event.getDrops()) if (!e.getItem().isEmpty()) into.add(e.getItem().copy());
        event.getDrops().clear();
        event.setCanceled(true);
        d.setDirty();
    }

    /** Hands {@code p} back what was waiting for them, if anything: into their inventory, the rest at their feet. */
    public static boolean handBack(ServerPlayer p) {
        LostBelongings d = of(p.server);
        List<ItemStack> l = d.held.remove(p.getUUID());
        if (l == null || l.isEmpty()) return false;
        d.setDirty();
        for (ItemStack s : l) if (!p.getInventory().add(s)) p.drop(s, false);
        p.displayClientMessage(Component.translatable("lost_property.relicforge.yours", p.getGameProfile().getName())
                .withStyle(st -> st.withItalic(true).withColor(0xC8B98A)), true);
        return true;
    }

    // --- saving -----------------------------------------------------------------------------------

    @Override
    public CompoundTag save(CompoundTag tag) {
        CompoundTag all = new CompoundTag();
        for (Map.Entry<UUID, List<ItemStack>> e : held.entrySet()) {
            ListTag items = new ListTag();
            for (ItemStack s : e.getValue()) items.add(s.save(new CompoundTag()));
            all.put(e.getKey().toString(), items);
        }
        tag.put("Held", all);
        return tag;
    }

    static LostBelongings load(CompoundTag tag) {
        LostBelongings d = new LostBelongings();
        CompoundTag all = tag.getCompound("Held");
        for (String k : all.getAllKeys()) {
            UUID id;
            try {
                id = UUID.fromString(k);
            } catch (IllegalArgumentException bad) {
                continue;
            }
            List<ItemStack> l = new ArrayList<>();
            ListTag items = all.getList(k, Tag.TAG_COMPOUND);
            for (int i = 0; i < items.size(); i++) {
                ItemStack s = ItemStack.of(items.getCompound(i));
                if (!s.isEmpty()) l.add(s);
            }
            if (!l.isEmpty()) d.held.put(id, l);
        }
        return d;
    }
}
