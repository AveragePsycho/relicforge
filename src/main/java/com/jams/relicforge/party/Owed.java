package com.jams.relicforge.party;

import com.jams.relicforge.RelicForge;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.items.ItemHandlerHelper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What a player earned while they weren't there to take it (audit 2026-10-25, P1): a Sovereign's Regalia for a striker
 * who fell and respawned elsewhere, or who logged out before it broke. Given into their inventory now if they're online,
 * else when they next log in. Kept on the overworld's data.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Owed extends SavedData {
    private static final String NAME = RelicForge.MODID + "_owed";

    private final Map<UUID, List<ItemStack>> owed = new HashMap<>();

    /** Gives {@code stack} to {@code player}: now if they're online anywhere, else on their next login. */
    public static void give(MinecraftServer server, UUID player, ItemStack stack) {
        if (stack.isEmpty()) return;
        ServerPlayer p = server.getPlayerList().getPlayer(player);
        if (p != null) {
            ItemHandlerHelper.giveItemToPlayer(p, stack);
            return;
        }
        Owed o = of(server);
        o.owed.computeIfAbsent(player, k -> new ArrayList<>()).add(stack.copy());
        o.setDirty();
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        Owed o = of(p.server);
        List<ItemStack> mine = o.owed.remove(p.getUUID());
        if (mine == null) return;
        o.setDirty();
        for (ItemStack s : mine) ItemHandlerHelper.giveItemToPlayer(p, s);
    }

    static Owed of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(Owed::load, Owed::new, NAME);
    }

    /** Season wipe: takes what's owed to {@code player} that {@code goes}, and hands it back. */
    public static List<ItemStack> seasonTake(MinecraftServer server, UUID player, java.util.function.Predicate<ItemStack> goes) {
        Owed o = of(server);
        List<ItemStack> mine = o.owed.get(player), out = new ArrayList<>();
        if (mine == null) return out;
        mine.removeIf(s -> goes.test(s) && out.add(s));
        if (mine.isEmpty()) o.owed.remove(player);
        if (!out.isEmpty()) o.setDirty();
        return out;
    }

    private static Owed load(CompoundTag t) {
        Owed o = new Owed();
        for (Tag x : t.getList("Owed", Tag.TAG_COMPOUND)) {
            CompoundTag e = (CompoundTag) x;
            if (!e.hasUUID("Player")) continue;
            List<ItemStack> items = new ArrayList<>();
            for (Tag i : e.getList("Items", Tag.TAG_COMPOUND)) {
                ItemStack s = ItemStack.of((CompoundTag) i);
                if (!s.isEmpty()) items.add(s);
            }
            if (!items.isEmpty()) o.owed.put(e.getUUID("Player"), items);
        }
        return o;
    }

    @Override
    public CompoundTag save(CompoundTag t) {
        ListTag list = new ListTag();
        for (Map.Entry<UUID, List<ItemStack>> e : owed.entrySet()) {
            CompoundTag c = new CompoundTag();
            c.putUUID("Player", e.getKey());
            ListTag items = new ListTag();
            for (ItemStack s : e.getValue()) items.add(s.save(new CompoundTag()));
            c.put("Items", items);
            list.add(c);
        }
        t.put("Owed", list);
        return t;
    }
}
