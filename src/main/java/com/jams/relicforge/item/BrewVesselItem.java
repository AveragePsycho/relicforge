package com.jams.relicforge.item;

import com.jams.relicforge.alchemy.BrewText;
import com.jams.relicforge.block.LabStation;
import com.jams.relicforge.core.alchemy.AlchemyStage;
import com.jams.relicforge.core.alchemy.Base;
import com.jams.relicforge.core.alchemy.BrewState;
import com.jams.relicforge.core.alchemy.Form;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.workshop.WorkshopTier;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * The brew in progress (rf113): a lidded crucible the Athanor hands out, carried from station to station like the
 * forge's workpiece. It holds a {@link BrewState} under {@code RelicforgeBrewState}; the Sealing Bench turns it into
 * flasks.
 */
public class BrewVesselItem extends Item {
    public static final String KEY = "RelicforgeBrewState";

    public BrewVesselItem(Properties properties) {
        super(properties);
    }

    public static boolean is(ItemStack stack) {
        return stack.getItem() instanceof BrewVesselItem && stack.getTagElement(KEY) != null;
    }

    public static ItemStack create(BrewState s) {
        ItemStack out = new ItemStack(ModItems.BREW_VESSEL.get());
        write(out, s);
        return out;
    }

    public static void write(ItemStack stack, BrewState s) {
        CompoundTag t = new CompoundTag();
        t.putLong("Seed", s.seed);
        t.putString("Rarity", s.rarity.id());
        t.putString("Tier", s.tier.id());
        t.putString("Base", s.base.id());
        t.put("Elements", strings(s.elements));
        CompoundTag w = new CompoundTag();
        s.weights.forEach(w::putDouble);
        t.put("Weights", w);
        t.put("Reagents", strings(s.reagents));
        t.put("Fineness", doubles(s.fineness));
        t.put("Blooms", doubles(s.blooms));
        t.putDouble("Toxicity", s.rawToxicity);
        t.putDouble("Volatility", s.volatility);
        t.putInt("Flasks", s.flasks);
        CompoundTag scores = new CompoundTag();
        s.scores.forEach((k, v) -> scores.putDouble(k.id(), v));
        t.put("Scores", scores);
        t.putBoolean("Scorched", s.scorched);
        t.putString("Form", s.form.id());
        t.putString("SealWhen", s.sealWhen);
        t.putString("SealHow", s.sealHow);
        t.putBoolean("Skipped", s.skipped);
        if (s.open != null) t.putString("Open", s.open.id());
        net.minecraft.nbt.ListTag retried = new net.minecraft.nbt.ListTag();
        for (AlchemyStage st : s.retried) retried.add(net.minecraft.nbt.StringTag.valueOf(st.id()));
        t.put("Retried", retried);
        stack.getOrCreateTag().put(KEY, t);
    }

    public static BrewState read(ItemStack stack) {
        CompoundTag t = stack.getTagElement(KEY);
        BrewState s = new BrewState();
        if (t == null) return s;
        s.seed = t.getLong("Seed");
        try {
            s.rarity = Rarity.byId(t.getString("Rarity"));
        } catch (IllegalArgumentException ignored) {
            // an unknown rank stays Common
        }
        s.tier = WorkshopTier.byId(t.getString("Tier"));
        Base base = Base.byId(t.getString("Base"));
        if (base != null) s.base = base;
        for (Tag e : t.getList("Elements", Tag.TAG_STRING)) s.elements.add(e.getAsString());
        CompoundTag w = t.getCompound("Weights");
        for (String k : w.getAllKeys()) s.weights.put(k, w.getDouble(k));
        for (Tag e : t.getList("Reagents", Tag.TAG_STRING)) s.reagents.add(e.getAsString());
        for (Tag e : t.getList("Fineness", Tag.TAG_DOUBLE)) s.fineness.add(((net.minecraft.nbt.DoubleTag) e).getAsDouble());
        for (Tag e : t.getList("Blooms", Tag.TAG_DOUBLE)) s.blooms.add(((net.minecraft.nbt.DoubleTag) e).getAsDouble());
        s.rawToxicity = t.getDouble("Toxicity");
        s.volatility = t.getDouble("Volatility");
        s.flasks = Math.max(1, t.getInt("Flasks"));
        CompoundTag scores = t.getCompound("Scores");
        for (AlchemyStage st : AlchemyStage.values()) if (scores.contains(st.id())) s.scores.put(st, scores.getDouble(st.id()));
        s.scorched = t.getBoolean("Scorched");
        s.form = Form.byId(t.getString("Form"));
        s.sealWhen = t.getString("SealWhen");
        s.sealHow = t.getString("SealHow");
        s.skipped = t.getBoolean("Skipped");
        s.open = AlchemyStage.byId(t.getString("Open"));
        for (Tag e : t.getList("Retried", Tag.TAG_STRING)) {
            AlchemyStage st = AlchemyStage.byId(e.getAsString());
            if (st != null) s.retried.add(st);
        }
        return s;
    }

    private static final java.util.Map<Integer, Integer> COLOURS = new java.util.LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(java.util.Map.Entry<Integer, Integer> eldest) {
            return size() > 32;
        }
    };

    /** The brew's colour so far (as {@link com.jams.relicforge.alchemy.BrewColours}), for the item's liquid. */
    public static int colour(ItemStack stack) {
        CompoundTag t = stack.getTagElement(KEY);
        if (t == null) return 0x9FC4E8;
        return COLOURS.computeIfAbsent(t.hashCode(), h -> com.jams.relicforge.alchemy.BrewColours.of(
                com.jams.relicforge.core.alchemy.Brewing.finish(read(stack))));
    }

    private static ListTag strings(List<String> l) {
        ListTag out = new ListTag();
        for (String s : l) out.add(StringTag.valueOf(s));
        return out;
    }

    private static ListTag doubles(List<Double> l) {
        ListTag out = new ListTag();
        for (double d : l) out.add(net.minecraft.nbt.DoubleTag.valueOf(d));
        return out;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        if (!is(stack)) return;
        BrewState s = read(stack);
        tooltip.add(Component.translatable("rarity.relicforge." + s.rarity.id()).withStyle(RelicItem.color(s.rarity))
                .append(Component.literal(" · ").withStyle(ChatFormatting.DARK_GRAY))
                .append(Component.translatable("tooltip.relicforge.brew.base." + s.base.id()).withStyle(ChatFormatting.GRAY)));
        AlchemyStage next = s.next();
        if (next != null) {
            tooltip.add(Component.translatable("item.relicforge.brew_vessel.next", Component.translatable(LabStation.blockKey(next)))
                    .withStyle(ChatFormatting.GOLD));
        }
        for (AlchemyStage st : AlchemyStage.values()) {
            if (!s.done(st)) continue;
            tooltip.add(Component.translatable("item.relicforge.brew_vessel.score", Component.translatable("alchemy.relicforge.measure." + st.id()),
                    BrewText.pct(s.score(st))).withStyle(ChatFormatting.DARK_AQUA));
        }
        if (s.scorched) tooltip.add(Component.translatable("item.relicforge.brew_vessel.scorched").withStyle(ChatFormatting.RED));
        tooltip.add(Component.translatable("item.relicforge.brew_vessel.flasks", s.flasks).withStyle(ChatFormatting.GRAY));
    }
}
