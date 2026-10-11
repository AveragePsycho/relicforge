package com.jams.relicforge.cast;

import com.jams.relicforge.core.relic.RelicGenome;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;

/**
 * What a relic looks like, kept apart from the relic (rf252): enough for {@link Visuals} to draw a moment in its
 * colours long after the cast, by things that outlive it (a summon fading, a decoy breaking, undying spent after a
 * relog).
 */
public record RelicLook(long seed, int rarity, String delivery, List<String> elements) {
    public RelicLook {
        delivery = delivery == null ? "" : delivery;
        elements = List.copyOf(elements);
    }

    public static RelicLook of(RelicGenome g) {
        return new RelicLook(g.seed(), g.rarity().ordinal(), g.delivery(), g.elements());
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putLong("Seed", seed);
        t.putInt("Rarity", rarity);
        t.putString("Delivery", delivery);
        ListTag list = new ListTag();
        for (String e : elements) list.add(StringTag.valueOf(e));
        t.put("Elements", list);
        return t;
    }

    public static RelicLook load(CompoundTag t) {
        List<String> elements = new ArrayList<>();
        ListTag list = t.getList("Elements", Tag.TAG_STRING);
        for (int i = 0; i < list.size(); i++) elements.add(list.getString(i));
        return new RelicLook(t.getLong("Seed"), t.getInt("Rarity"), t.getString("Delivery"), elements);
    }
}
