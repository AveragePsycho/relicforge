package com.jams.relicforge.item;

import com.jams.relicforge.block.Station;
import com.jams.relicforge.core.workshop.Stage;
import com.jams.relicforge.core.workshop.WorkState;
import com.jams.relicforge.registry.ModItems;
import com.jams.relicforge.workshop.WorkpieceNbt;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;

/**
 * The forging in progress. It says what it will become, every stage's score so far, which station
 * is next and how hot it is. It cools over two minutes (reheat it at the Bellows Furnace), and
 * while it's hot it burns a player who carries it without tongs in hand.
 */
public class WorkpieceItem extends Item {
    public WorkpieceItem(Properties properties) {
        super(properties);
    }

    /** The client's clock for the item bar (set by the client; -1 hides the bar on a server). */
    public static java.util.function.LongSupplier clock = () -> -1;

    /** The item bar shows the heat left, in the work's glow colour. */
    @Override
    public boolean isBarVisible(ItemStack stack) {
        long now = clock.getAsLong();
        return now >= 0 && WorkpieceNbt.heat(stack, now) > 0;
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        long now = clock.getAsLong();
        return now < 0 ? 0 : (int) Math.round(13 * WorkpieceNbt.heat(stack, now));
    }

    @Override
    public int getBarColor(ItemStack stack) {
        long now = clock.getAsLong();
        return WorkpieceNbt.heatColor(now < 0 ? 0 : WorkpieceNbt.heat(stack, now));
    }

    public static boolean holdingTongs(Player p) {
        return p.getMainHandItem().is(ModItems.FORGE_TONGS.get()) || p.getOffhandItem().is(ModItems.FORGE_TONGS.get());
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (level.isClientSide() || !(entity instanceof ServerPlayer p) || p.isCreative() || p.isSpectator()) return;
        if (level.getGameTime() % 20 != 0 || WorkpieceNbt.heat(stack, level.getGameTime()) < WorkpieceNbt.WORKABLE) return;
        if (holdingTongs(p) || p.fireImmune()) return;
        p.hurt(level.damageSources().hotFloor(), 1.0f);
        p.displayClientMessage(Component.translatable("message.relicforge.workshop.burn").withStyle(ChatFormatting.RED), true);
    }

    /** Workshop guidance T3: the Traveller card, every station of the route in order, the done ones punched. */
    @Override
    public java.util.Optional<net.minecraft.world.inventory.tooltip.TooltipComponent> getTooltipImage(ItemStack stack) {
        if (!WorkpieceNbt.is(stack)) return java.util.Optional.empty();
        WorkState w = WorkpieceNbt.read(stack);
        java.util.List<String> stations = new java.util.ArrayList<>();
        java.util.List<Boolean> done = new java.util.ArrayList<>();
        Stage next = w.next();
        int at = -1;
        for (Stage s : w.route()) {
            if (s == next && at < 0) at = stations.size();
            stations.add(Station.next(w, s).id());
            done.add(w.done(s));
        }
        return stations.isEmpty() ? java.util.Optional.empty() : java.util.Optional.of(new TravellerTooltip(stations, done, at));
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return false;
    }

    @Override
    public Component getName(ItemStack stack) {
        if (!WorkpieceNbt.is(stack)) return super.getName(stack);
        WorkState w = WorkpieceNbt.read(stack);
        return Component.translatable("item.relicforge.workpiece.of", Component.translatable("rarity.relicforge." + w.rarity.id()),
                Component.translatable("workshop.relicforge.job." + w.kind.id())).withStyle(RelicItem.color(w.rarity));
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        if (!WorkpieceNbt.is(stack)) {
            tooltip.add(Component.translatable("tooltip.relicforge.workpiece.blank").withStyle(ChatFormatting.DARK_GRAY));
            return;
        }
        WorkState w = WorkpieceNbt.read(stack);
        tooltip.add(Component.translatable("tooltip.relicforge.workpiece.tier", Component.translatable("workshop.relicforge.tier." + w.tier.id()))
                .withStyle(ChatFormatting.GRAY));
        if (!w.lean.isEmpty()) {
            Component lean = w.base.isEmpty() ? Component.translatable(w.kind.patternKey(w.lean))
                    : Component.translatable("tooltip.relicforge.workpiece.drawn", Component.translatable(w.kind.patternKey(w.lean)), BlueprintItem.baseName(w.base));
            tooltip.add(Component.translatable("tooltip.relicforge.workpiece.pattern", lean).withStyle(ChatFormatting.GRAY));
        }
        // P13 (audit 03 finding 7): a promoted Fabled/Mythic work shows the quality it must reach to keep that rank.
        if (w.rules >= 1 && w.floor() != w.rarity && w.rarity.atLeast(com.jams.relicforge.core.relic.Rarity.FABLED)) {
            String bar = w.rarity == com.jams.relicforge.core.relic.Rarity.MYTHIC ? "masterwork" : "fine";
            tooltip.add(Component.translatable("tooltip.relicforge.workpiece.holds",
                    Component.translatable("rarity.relicforge." + w.rarity.name().toLowerCase(Locale.ROOT)),
                    Component.translatable("artifact.relicforge.quality." + bar)).withStyle(ChatFormatting.GOLD));
        }
        for (Stage s : Stage.values()) {
            if (!w.done(s)) continue;
            int pct = (int) Math.round(w.score(s) * 100);
            ChatFormatting c = pct >= 82 ? ChatFormatting.GREEN : pct >= 42 ? ChatFormatting.YELLOW : ChatFormatting.RED;
            MutableComponent line = Component.translatable("tooltip.relicforge.workpiece.score",
                    Component.translatable("workshop.relicforge.measure." + s.id()), pct + "%");
            if (s == Stage.QUENCH) line.append(Component.literal(String.format(Locale.ROOT, " (%s)", w.medium.id())));
            tooltip.add(line.withStyle(c));
        }
        // Workshop guidance T3: the route is drawn on the Traveller card below (getTooltipImage), not named in words.
        if (level != null) {
            double heat = WorkpieceNbt.heat(stack, level.getGameTime());
            int pct = (int) Math.round(heat * 100);
            if (heat >= WorkpieceNbt.WORKABLE) {
                int s = (WorkpieceNbt.workableTicks(stack, level.getGameTime()) + 19) / 20;
                tooltip.add(Component.translatable("tooltip.relicforge.workpiece.hot", pct + "%", String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60))
                        .withStyle(ChatFormatting.RED));
            } else if (w.done(Stage.HEAT) || WorkpieceNbt.everHeated(stack)) {
                tooltip.add(Component.translatable("tooltip.relicforge.workpiece.cold").withStyle(ChatFormatting.BLUE));
            }
        }
        if (w.reheats > 0) tooltip.add(Component.translatable("tooltip.relicforge.workpiece.reheats", w.reheats).withStyle(ChatFormatting.DARK_GRAY));
    }
}
