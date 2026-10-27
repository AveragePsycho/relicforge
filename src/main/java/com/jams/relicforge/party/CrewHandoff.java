package com.jams.relicforge.party;

import com.jams.relicforge.artifact.ArtifactItem;
import com.jams.relicforge.item.RelicItem;
import com.jams.relicforge.juice.Juice;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Handing a relic over (Crews, design 5b.5), with nothing put on the ground (in the Backrooms, mimics and regrowth eat
 * what's dropped): sneak and use a Crew-mate with a relic or artifact in hand to hold it out to them; they take it by
 * sneaking and using you back with an empty hand within {@link #OFFER_TICKS}. It moves only if you still hold it.
 */
final class CrewHandoff {
    private CrewHandoff() {}

    static final int OFFER_TICKS = 15 * 20;

    private record Held(UUID from, ItemStack stack, long until) {}

    /** What is held out to whom. */
    private static final Map<UUID, Held> HELD_OUT = new HashMap<>();

    /** {@code by} sneak-uses {@code to}: holds out what's in hand, or takes what {@code to} holds out. True if handled. */
    static boolean interact(ServerPlayer by, ServerPlayer to) {
        if (!Crews.same(by, to)) return false;
        long now = by.level().getGameTime();
        ItemStack hand = by.getMainHandItem();
        if (hand.isEmpty()) return take(by, to, now);
        if (!(hand.getItem() instanceof RelicItem) && !(hand.getItem() instanceof ArtifactItem)) return false;
        HELD_OUT.put(to.getUUID(), new Held(by.getUUID(), hand.copy(), now + OFFER_TICKS));
        Juice.banner(to, Component.translatable("crew.relicforge.handoff.offer", by.getGameProfile().getName()), hand.getHoverName(),
                0xE0B040, "banner");
        Juice.sound(by, "ready", 1.3f, 0.6f);
        return true;
    }

    private static boolean take(ServerPlayer taker, ServerPlayer giver, long now) {
        Held h = HELD_OUT.get(taker.getUUID());
        if (h == null || !h.from.equals(giver.getUUID())) return false;
        HELD_OUT.remove(taker.getUUID());
        ItemStack hand = giver.getMainHandItem();
        if (now > h.until || !ItemStack.matches(hand, h.stack)) {
            Juice.refused(taker, Component.translatable("crew.relicforge.handoff.gone"));
            return true;
        }
        ItemStack moved = hand.copy();
        giver.getInventory().setItem(giver.getInventory().selected, ItemStack.EMPTY);
        if (!taker.getInventory().add(moved)) taker.drop(moved, false);
        com.jams.relicforge.advancement.CodeAdvancements.award(giver, "workshop/hand_off");
        giver.level().playSound(null, taker.getX(), taker.getY(), taker.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.6f, 1.2f);
        return true;
    }
}
