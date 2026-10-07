package com.jams.relicforge.alchemy;

import com.jams.relicforge.core.alchemy.Base;
import com.jams.relicforge.core.alchemy.Brew;
import com.jams.relicforge.core.alchemy.BrewEffect;
import com.jams.relicforge.core.alchemy.Form;
import com.jams.relicforge.core.artifact.Quality;
import com.jams.relicforge.core.relic.Rarity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * A brew on an item (rf108): a flask's contents under {@code Brew}, and when it was brewed (game time), which is
 * how old it is for {@link Brew#freshness}. Weapons carry an oil the same way under {@code RelicforgeOil}.
 */
public final class BrewNbt {
    private BrewNbt() {}

    public static final String KEY = "Brew", BREWED = "Brewed", OIL = "RelicforgeOil", BLOWS = "Blows";

    public static CompoundTag write(Brew b) {
        CompoundTag t = new CompoundTag();
        t.putLong("Seed", b.seed());
        t.putString("Name", b.name());
        t.putString("Rarity", b.rarity().id());
        t.putString("Quality", b.quality().id());
        t.putString("Form", b.form().id());
        t.putString("Base", b.base().id());
        ListTag els = new ListTag();
        for (String e : b.elements()) els.add(StringTag.valueOf(e));
        t.put("Elements", els);
        ListTag effects = new ListTag();
        for (BrewEffect e : b.effects()) {
            CompoundTag et = new CompoundTag();
            et.putString("Aspect", e.aspect());
            et.putDouble("Value", e.value());
            et.putInt("Ticks", e.ticks());
            effects.add(et);
        }
        t.put("Effects", effects);
        t.putDouble("Toxicity", b.toxicity());
        t.putInt("Keep", b.keepDays());
        if (b.sealed()) {
            t.putString("SealWhen", b.sealWhen());
            t.putString("SealHow", b.sealHow());
        }
        return t;
    }

    public static Optional<Brew> read(CompoundTag t) {
        if (t == null || !t.contains("Effects")) return Optional.empty();
        try {
            List<String> els = new ArrayList<>();
            for (Tag e : t.getList("Elements", Tag.TAG_STRING)) els.add(e.getAsString());
            List<BrewEffect> effects = new ArrayList<>();
            for (Tag e : t.getList("Effects", Tag.TAG_COMPOUND)) {
                CompoundTag et = (CompoundTag) e;
                if (com.jams.relicforge.core.alchemy.Aspects.known(et.getString("Aspect"))) {
                    effects.add(new BrewEffect(et.getString("Aspect"), et.getDouble("Value"), et.getInt("Ticks")));
                }
            }
            Base base = Base.byId(t.getString("Base"));
            return Optional.of(new Brew(t.getLong("Seed"), t.getString("Name"), Rarity.byId(t.getString("Rarity")),
                    Quality.valueOf(t.getString("Quality").toUpperCase(java.util.Locale.ROOT)), Form.byId(t.getString("Form")),
                    base == null ? Base.WATER : base, els, effects, t.getDouble("Toxicity"), t.getInt("Keep"),
                    t.getString("SealWhen"), t.getString("SealHow")));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    public static Optional<Brew> fromStack(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null || !tag.contains(KEY) ? Optional.empty() : read(tag.getCompound(KEY));
    }

    /** Puts a brew on a flask, stamped with the time it was brewed. */
    public static void put(ItemStack stack, Brew b, long gameTime) {
        stack.getOrCreateTag().put(KEY, write(b));
        stack.getOrCreateTag().putLong(BREWED, gameTime);
    }

    /** Game days since the flask was brewed (0 if unstamped, as for creative flasks). */
    public static double daysOld(ItemStack stack, long gameTime) {
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(BREWED)) return 0;
        return Math.max(0, (gameTime - tag.getLong(BREWED)) / 24000.0);
    }

    // --- oils on weapons ------------------------------------------------------------------------

    public static Optional<Brew> oil(ItemStack weapon) {
        CompoundTag tag = weapon.getTag();
        return tag == null || !tag.contains(OIL) ? Optional.empty() : read(tag.getCompound(OIL));
    }

    public static int oilBlows(ItemStack weapon) {
        CompoundTag tag = weapon.getTag();
        return tag == null || !tag.contains(OIL) ? 0 : tag.getCompound(OIL).getInt(BLOWS);
    }

    public static void coat(ItemStack weapon, Brew b, int blows) {
        CompoundTag t = write(b);
        t.putInt(BLOWS, blows);
        weapon.getOrCreateTag().put(OIL, t);
    }

    /** One blow spent; the coat wears off at none. */
    public static void spendBlow(ItemStack weapon) {
        CompoundTag tag = weapon.getTag();
        if (tag == null || !tag.contains(OIL)) return;
        int left = tag.getCompound(OIL).getInt(BLOWS) - 1;
        if (left <= 0) tag.remove(OIL);
        else tag.getCompound(OIL).putInt(BLOWS, left);
    }
}
