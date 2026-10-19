package com.jams.relicforge.exo;

import com.jams.relicforge.core.artifact.Quality;
import com.jams.relicforge.core.exo.ExoModule;
import com.jams.relicforge.core.exo.ExoRules;
import com.jams.relicforge.core.exo.ExoSlot;
import com.jams.relicforge.core.exo.ModuleStack;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.item.RelicItem;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.TextColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;

/**
 * An Exosuit module (core.exo.ExoModule), forged at the workshop from an Exo Schematic and metal. Load it onto an
 * Exosuit relic from its panel page; ejecting it gives back this same item. One item for every kind: its model follows
 * the kind (the {@code relicforge:module} property), its name and tooltip say what it does at its grade.
 */
public class ExoModuleItem extends Item {
    public static final String TAG = "ExoModule";

    public ExoModuleItem(Properties properties) {
        super(properties);
    }

    public static ItemStack create(ModuleStack m) {
        ItemStack s = new ItemStack(ExoRegistry.MODULE.get());
        CompoundTag t = new CompoundTag();
        t.putString("Kind", m.kind().id());
        t.putString("Rarity", m.rarity().id());
        t.putString("Quality", m.quality().id());
        s.getOrCreateTag().put(TAG, t);
        return s;
    }

    /** The module a stack is, or null (not a module, or one this version doesn't know). */
    @Nullable
    public static ModuleStack module(ItemStack s) {
        if (s.isEmpty() || !(s.getItem() instanceof ExoModuleItem)) return null;
        CompoundTag t = s.getTagElement(TAG);
        if (t == null) return null;
        ExoModule k = ExoModule.byId(t.getString("Kind"));
        if (k == null) return null;
        Rarity r = Rarity.COMMON;
        for (Rarity x : Rarity.values()) if (x.id().equals(t.getString("Rarity"))) r = x;
        return new ModuleStack(k, r, Quality.byId(t.getString("Quality")));
    }

    /** The model a stack shows: its kind's index + 1 (0 for a blank). */
    public static float modelIndex(ItemStack s) {
        ModuleStack m = module(s);
        return m == null ? 0 : m.kind().ordinal() + 1;
    }

    @Override
    public Component getName(ItemStack stack) {
        ModuleStack m = module(stack);
        if (m == null) return super.getName(stack);
        return Component.translatable("item.relicforge.exo_module.named", Component.translatable(m.kind().langKey()))
                .withStyle(st -> st.withColor(RelicItem.color(m.rarity())));
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
        ModuleStack m = module(stack);
        if (m == null) {
            tip.add(Component.translatable("item.relicforge.exo_module.blank").withStyle(ChatFormatting.GRAY));
            return;
        }
        tip.add(Component.translatable("item.relicforge.exo_module.grade", Component.translatable("artifact.relicforge.quality." + m.quality().id()),
                Component.translatable("rarity.relicforge." + m.rarity().id()), String.format(Locale.ROOT, "%.2f", m.grade()))
                .withStyle(ChatFormatting.GRAY));
        double g = m.grade();
        MutableComponent what = switch (m.kind()) {
            case PLATING -> Component.translatable("exo.relicforge.does.plating", fmt(ExoRules.PLATE_ARMOUR * g), fmt(ExoRules.PLATE_TOUGHNESS * g));
            case SERVOS -> Component.translatable("exo.relicforge.does.servos", Math.round(ExoRules.SERVO_SPEED * g * 100));
            case SHIELD -> Component.translatable("exo.relicforge.does.shield", Math.round(Math.min(ExoRules.SHIELD_MAX, ExoRules.SHIELD_SHARE * g) * 100));
            case HEAT_SINK -> Component.translatable("exo.relicforge.does.heat_sink", fmt(ExoRules.SINK_VENT * g));
            case BLADE -> Component.translatable("exo.relicforge.does.blade", fmt(ExoRules.BLADE_DAMAGE * g));
            case DRONE -> Component.translatable("exo.relicforge.does.drone", fmt(ExoRules.DRONE_HEAL * g), fmt(ExoRules.DRONE_TICKS / 20.0));
            case THRUSTERS -> Component.translatable("exo.relicforge.does.thrusters", fmt(ExoRules.FLIGHT_HEAT / Math.max(0.5, g)));
            case BEAM -> Component.translatable("exo.relicforge.does.beam", Math.round(ExoRules.BEAM_SHARE * g * 100), fmt(ExoRules.BEAM_HEAT));
            case LAUNCHER -> Component.translatable("exo.relicforge.does.launcher", ExoRules.MISSILES,
                    Math.round(ExoRules.MISSILE_SHARE * g * 100), fmt(ExoRules.LAUNCHER_HEAT));
        };
        tip.add(what.withStyle(st -> st.withColor(TextColor.fromRgb(m.kind().colour))));
        StringBuilder slots = new StringBuilder();
        for (ExoSlot s : m.kind().slots()) {
            if (!slots.isEmpty()) slots.append(", ");
            slots.append(Component.translatable("panel.relicforge.exosuit.slot." + s.id()).getString());
        }
        tip.add(Component.translatable("item.relicforge.exo_module.slots", slots.toString()).withStyle(ChatFormatting.DARK_GRAY));
        if (m.kind().suit != Rarity.COMMON) {
            tip.add(Component.translatable("item.relicforge.exo_module.needs", Component.translatable("rarity.relicforge." + m.kind().suit.id()))
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    private static String fmt(double v) {
        return v == Math.rint(v) ? Long.toString((long) v) : String.format(Locale.ROOT, "%.1f", v);
    }
}
