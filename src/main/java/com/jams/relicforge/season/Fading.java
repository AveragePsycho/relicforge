package com.jams.relicforge.season;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.artifact.ArtifactNbt;
import com.jams.relicforge.item.EmblemNbt;
import com.jams.relicforge.item.RelicNbt;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.player.PlayerContainerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Season soft wipe, Q2 A and Q3 A: after a season turn, a relic, artifact or emblem made in an earlier season fades
 * the first time it's seen anywhere (a chest or a backpack opened, an item on the ground, in a frame or on a stand
 * loading, carried by a player). A faded piece keeps its item, look and name, greyed and marked Faded, but its whole
 * genome is put away under {@link #KEY}, so nothing in the mod can cast, wear, forge, alloy or feed it: a keepsake.
 * Trophy walls and armour stands keep their gear. Stackable things are never stamped, so they never fade.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Fading {
    private Fading() {}

    public static final String KEY = "RelicforgeFaded";
    /** Pieces stamped below this season fade (0: none do). */
    static volatile int below;
    /** Bits for which pieces fade: relics and emblems, artifacts (a turn that kept one kind leaves it be). */
    public static final int RELICS = 1, ARTIFACTS = 2;
    static volatile int kinds;
    /** The turn said `erase`: stale pieces vanish where they're seen instead of fading into keepsakes. */
    static volatile boolean erase;

    public static boolean faded(ItemStack stack) {
        CompoundTag t = stack.getTag();
        return t != null && t.contains(KEY, Tag.TAG_COMPOUND);
    }

    /** The genome root a piece carries (Relic, Artifact or Emblem), or null for anything else. */
    private static String root(ItemStack stack) {
        CompoundTag t = stack.getTag();
        if (t == null) return null;
        for (String r : new String[] {EmblemNbt.ROOT, RelicNbt.ROOT, ArtifactNbt.ROOT}) if (t.contains(r, Tag.TAG_COMPOUND)) return r;
        return null;
    }

    /** Whether {@code stack} is a piece from before the season that fades. */
    public static boolean stale(ItemStack stack) {
        if (below <= 0 || stack.isEmpty() || faded(stack)) return false;
        String root = root(stack);
        if (root == null) return false;
        int bit = root.equals(ArtifactNbt.ROOT) ? ARTIFACTS : RELICS;
        return (kinds & bit) != 0 && SeasonStamp.of(stack) < below;
    }

    /** Fades {@code stack} in place; false if it isn't a piece or is faded already. */
    public static boolean fade(ItemStack stack) {
        String root = root(stack);
        if (root == null || faded(stack)) return false;
        Component name = stack.getHoverName().copy();
        CompoundTag t = stack.getOrCreateTag();
        CompoundTag kept = new CompoundTag();
        kept.putString("Root", root);
        kept.put("Data", t.getCompound(root));
        t.put(KEY, kept);
        t.remove(root);
        t.remove(RelicNbt.PROGRESS);
        stack.setHoverName(Component.translatable("item.relicforge.faded", name).withStyle(ChatFormatting.GRAY));
        return true;
    }

    /** Fades {@code stack} if it is stale (or, after an `erase` turn, empties it in place); true when it did. */
    public static boolean check(ItemStack stack) {
        if (!stale(stack)) return false;
        if (!erase) return fade(stack);
        stack.setCount(0);
        return true;
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (below <= 0 || event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % 40 != 17) return;
        boolean any = false;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) any |= check(p.getInventory().getItem(i));
        for (int i = 0; i < p.getEnderChestInventory().getContainerSize(); i++) check(p.getEnderChestInventory().getItem(i));
        if (any) p.inventoryMenu.broadcastChanges();
    }

    /** A chest, barrel, shulker box or another mod's backpack opened: what's in it is seen. */
    @SubscribeEvent
    public static void onOpen(PlayerContainerEvent.Open event) {
        if (below <= 0 || !(event.getEntity() instanceof ServerPlayer)) return;
        AbstractContainerMenu menu = event.getContainer();
        boolean any = false;
        for (Slot s : menu.slots) {
            if (s.container instanceof net.minecraft.world.entity.player.Inventory) continue;
            ItemStack st = s.getItem();
            if (check(st)) {
                s.setChanged();
                any = true;
            }
        }
        if (any) menu.broadcastChanges();
    }

    /** Things in the world as they load: dropped items, frames, armour stands and anything else wearing gear. */
    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (below <= 0 || event.getLevel().isClientSide()) return;
        if (event.getEntity() instanceof ItemEntity ie) {
            ItemStack s = ie.getItem();
            if (check(s)) ie.setItem(s.copy());
        } else if (event.getEntity() instanceof ItemFrame frame) {
            ItemStack s = frame.getItem();
            if (check(s)) frame.setItem(s.copy(), false);
        } else if (event.getEntity() instanceof LivingEntity le && !(le instanceof Player)) {
            for (EquipmentSlot slot : EquipmentSlot.values()) {
                ItemStack s = le.getItemBySlot(slot);
                if (check(s)) le.setItemSlot(slot, s.copy());
            }
        }
    }
}
