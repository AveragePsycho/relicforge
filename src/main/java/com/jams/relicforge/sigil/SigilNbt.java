package com.jams.relicforge.sigil;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.artifact.SigilGenome;
import com.jams.relicforge.core.artifact.SigilProfile;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Sigil stones to and from NBT (rf270): a loose stone keeps its genome under {@link #ROOT}; a set one sits in its
 * artifact's genome ({@code Artifact.Sigils}, artifact.ArtifactNbt) in the same layout.
 */
public final class SigilNbt {
    private SigilNbt() {}

    public static final String ROOT = "Sigil";

    public static ItemStack toStack(SigilGenome g) {
        ItemStack stack = new ItemStack(ModItems.SIGIL_STONE.get());
        stack.getOrCreateTag().put(ROOT, write(g));
        return stack;
    }

    public static Optional<SigilGenome> fromStack(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (stack.isEmpty() || tag == null || !tag.contains(ROOT, Tag.TAG_COMPOUND)) return Optional.empty();
        return read(tag.getCompound(ROOT));
    }

    /** What a loose stone does with the live pool (its own element, no host), or null. */
    @Nullable
    public static synchronized SigilProfile profile(ItemStack stack) {
        // Asked every frame for each stone drawn (name, glint, tint): kept by genome, cleared when the pool reloads.
        SigilGenome g = fromStack(stack).orElse(null);
        if (g == null) return null;
        if (cachedVersion != RelicContent.artifactVersion()) {
            CACHE.clear();
            cachedVersion = RelicContent.artifactVersion();
        }
        return CACHE.computeIfAbsent(g, k -> java.util.Optional.ofNullable(SigilProfile.of(k, RelicContent.artifacts(), ""))).orElse(null);
    }

    private static int cachedVersion = -1;
    private static final java.util.Map<SigilGenome, java.util.Optional<SigilProfile>> CACHE =
            new java.util.LinkedHashMap<>(64, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<SigilGenome, java.util.Optional<SigilProfile>> e) {
                    return size() > 256;
                }
            };

    public static CompoundTag write(SigilGenome g) {
        CompoundTag t = new CompoundTag();
        t.putLong("Seed", g.seed());
        t.putString("Id", g.id());
        t.putString("Rarity", g.rarity().id());
        if (!g.element().isEmpty()) t.putString("Element", g.element());
        t.putIntArray("Rolls", rolls(g.rolls()));
        if (!g.twists().isEmpty()) {
            ListTag list = new ListTag();
            for (SigilGenome.Twist tw : g.twists()) {
                CompoundTag tt = new CompoundTag();
                tt.putString("Id", tw.id());
                tt.putIntArray("Rolls", rolls(tw.rolls()));
                list.add(tt);
            }
            t.put("Twists", list);
        }
        return t;
    }

    public static Optional<SigilGenome> read(CompoundTag t) {
        try {
            if (t.getString("Id").isEmpty()) return Optional.empty();
            List<SigilGenome.Twist> twists = new ArrayList<>();
            ListTag list = t.getList("Twists", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag tt = list.getCompound(i);
                twists.add(new SigilGenome.Twist(tt.getString("Id"), rolls(tt.getIntArray("Rolls"))));
            }
            return Optional.of(new SigilGenome(t.getLong("Seed"), t.getString("Id"), Rarity.byId(t.getString("Rarity")), t.getString("Element"),
                    rolls(t.getIntArray("Rolls")), twists));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    public static ListTag writeAll(List<SigilGenome> sigils) {
        ListTag list = new ListTag();
        for (SigilGenome g : sigils) list.add(write(g));
        return list;
    }

    public static List<SigilGenome> readAll(ListTag list) {
        List<SigilGenome> out = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) read(list.getCompound(i)).ifPresent(out::add);
        return out;
    }

    private static int[] rolls(List<Double> rolls) {
        int[] out = new int[rolls.size()];
        for (int i = 0; i < out.length; i++) out[i] = (int) Math.round(rolls.get(i) * 1000);
        return out;
    }

    private static List<Double> rolls(int[] rolls) {
        List<Double> out = new ArrayList<>(rolls.length);
        for (int r : rolls) out.add(r / 1000.0);
        return out;
    }
}
