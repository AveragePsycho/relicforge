package com.jams.relicforge.artifact;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.artifact.ArtifactGenome;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.artifact.ArtifactProfile;
import com.jams.relicforge.core.artifact.Quality;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Artifact genomes to and from NBT. Like a relic, the stack's NBT is the piece: what it does is
 * worked out from the genome and the live pool ({@link #profile}), so a datapack retune reaches
 * pieces already made. Vanilla's own attribute lines are hidden; the tooltip says it better.
 */
public final class ArtifactNbt {
    private ArtifactNbt() {}

    public static final String ROOT = "Artifact";
    /** Bump when the layout changes, and handle older versions in {@link #read}. */
    public static final int FORMAT = 1;
    /** ItemStack.TooltipPart.MODIFIERS: the artifact tooltip lists its own stats. */
    private static final int HIDE_MODIFIERS = 2;

    public static ItemStack toStack(ArtifactGenome g) {
        ItemStack stack = new ItemStack(ModItems.artifact(g.kind()));
        CompoundTag tag = stack.getOrCreateTag();
        tag.put(ROOT, write(g));
        tag.putInt("HideFlags", tag.getInt("HideFlags") | HIDE_MODIFIERS);
        return com.jams.relicforge.season.SeasonStamp.stamp(stack); // seasons: made this season
    }

    public static Optional<ArtifactGenome> fromStack(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(ROOT, Tag.TAG_COMPOUND)) return Optional.empty();
        return read(tag.getCompound(ROOT));
    }

    /** What the piece does with the live pool, or null for a blank or broken piece. Cached. */
    @Nullable
    public static ArtifactProfile profile(ItemStack stack) {
        if (stack.isEmpty() || !(stack.getItem() instanceof ArtifactItem)) return null;
        ArtifactProfile p = fromStack(stack).map(ArtifactNbt::profile).orElse(null);
        if (p == null) return null;
        // rf753: a cast piece's workmanship leans its stats.
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(WORKMANSHIP)) return p;
        String w = tag.getString(WORKMANSHIP);
        synchronized (LEANED) {
            LeanKey key = new LeanKey(p, w);
            ArtifactProfile hit = LEANED.get(key);
            if (hit != null) return hit;
            com.jams.relicforge.core.workshop.Workmanship wm = com.jams.relicforge.core.workshop.Workmanship.decode(w);
            if (wm == null) return p;
            // A fitting of a material with a property carries part of it (forging rework, fitting materials).
            var pool = com.jams.relicforge.RelicContent.artifacts();
            String own = p.trait() == null ? "" : p.trait().property().id();
            var applied = wm.apply(p.genome().kind(), p.numbers(), p.stats(), id -> fittingProperty(pool, id),
                    com.jams.relicforge.core.artifact.ArtifactProfile.rarityScale(p.genome().rarity()) * p.genome().quality().scale(),
                    p.genome().element(), own);
            ArtifactProfile out = p.withNumbers(applied.numbers(), applied.stats());
            LEANED.put(key, out);
            return out;
        }
    }

    /** The property of the material a fitting of item {@code id} is made of, or null. */
    @Nullable
    private static com.jams.relicforge.core.artifact.ArtifactProperty fittingProperty(com.jams.relicforge.core.artifact.ArtifactPool pool, String id) {
        if (id == null || id.isEmpty()) return null;
        net.minecraft.resources.ResourceLocation rl = net.minecraft.resources.ResourceLocation.tryParse(id);
        if (rl == null) return null;
        net.minecraft.world.item.Item item = net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(rl);
        if (item == null || item == net.minecraft.world.item.Items.AIR) return null;
        var m = com.jams.relicforge.workshop.HearthPlan.materialOf(pool, new ItemStack(item));
        return m == null ? null : m.property();
    }

    /** rf753: the stack tag a cast piece's workmanship is kept in (core.workshop.Workmanship). */
    public static final String WORKMANSHIP = "Workmanship";

    private record LeanKey(ArtifactProfile profile, String workmanship) {
        @Override
        public boolean equals(Object o) {
            return o instanceof LeanKey k && k.profile == profile && k.workmanship.equals(workmanship);
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(profile) * 31 + workmanship.hashCode();
        }
    }

    private static final java.util.Map<LeanKey, ArtifactProfile> LEANED = new java.util.LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(java.util.Map.Entry<LeanKey, ArtifactProfile> e) {
            return size() > 256;
        }
    };

    /** rf753: the workmanship a stack carries, or null. */
    public static com.jams.relicforge.core.workshop.Workmanship workmanship(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null || !tag.contains(WORKMANSHIP) ? null : com.jams.relicforge.core.workshop.Workmanship.decode(tag.getString(WORKMANSHIP));
    }

    private static final int CACHE_SIZE = 512;
    private static int cachedVersion = -1;
    private static final Map<ArtifactGenome, Optional<ArtifactProfile>> CACHE = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<ArtifactGenome, Optional<ArtifactProfile>> eldest) {
            return size() > CACHE_SIZE;
        }
    };

    @Nullable
    public static synchronized ArtifactProfile profile(ArtifactGenome g) {
        if (cachedVersion != RelicContent.artifactVersion()) {
            CACHE.clear();
            cachedVersion = RelicContent.artifactVersion();
        }
        return CACHE.computeIfAbsent(g, k -> Optional.ofNullable(ArtifactProfile.of(k, RelicContent.artifacts()))).orElse(null);
    }

    public static CompoundTag write(ArtifactGenome g) {
        CompoundTag t = new CompoundTag();
        t.putInt("Format", FORMAT);
        t.putLong("Seed", g.seed());
        t.putString("Rarity", g.rarity().id());
        t.putString("Quality", g.quality().id());
        t.putString("Kind", g.kind().id());
        t.putString("Base", g.base());
        t.putString("Material", g.material());
        if (!g.element().isEmpty()) t.putString("Element", g.element());
        t.putIntArray("BaseRolls", rolls(g.baseRolls()));
        t.putIntArray("MaterialRolls", rolls(g.materialRolls()));
        ListTag affixes = new ListTag();
        for (ArtifactGenome.Affix a : g.affixes()) {
            CompoundTag at = new CompoundTag();
            at.putString("Id", a.id());
            if (!a.element().isEmpty()) at.putString("Element", a.element());
            at.putIntArray("Rolls", rolls(a.rolls()));
            affixes.add(at);
        }
        t.put("Affixes", affixes);
        t.putString("Name", g.name());
        if (!g.sigils().isEmpty()) t.put("Sigils", com.jams.relicforge.sigil.SigilNbt.writeAll(g.sigils())); // rf270
        if (!g.alloy().isEmpty()) t.put("Alloy", writeAlloy(g.alloy())); // rf490
        return t;
    }

    /** An alloy (rf490): the named alloy's id and each minor material with its share, element, rolls and melt. */
    private static CompoundTag writeAlloy(ArtifactGenome.Alloy a) {
        CompoundTag t = new CompoundTag();
        if (!a.named().isEmpty()) t.putString("Named", a.named());
        ListTag parts = new ListTag();
        for (ArtifactGenome.Part p : a.parts()) {
            CompoundTag pt = new CompoundTag();
            pt.putString("Material", p.material());
            pt.putInt("Share", (int) Math.round(p.share() * 1000));
            if (!p.element().isEmpty()) pt.putString("Element", p.element());
            pt.putIntArray("Rolls", rolls(p.rolls()));
            pt.putInt("Melt", (int) Math.round(p.melt() * 1000));
            parts.add(pt);
        }
        t.put("Parts", parts);
        return t;
    }

    private static ArtifactGenome.Alloy readAlloy(CompoundTag t) {
        if (t.isEmpty()) return ArtifactGenome.Alloy.NONE;
        List<ArtifactGenome.Part> parts = new ArrayList<>();
        ListTag list = t.getList("Parts", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag pt = list.getCompound(i);
            parts.add(new ArtifactGenome.Part(pt.getString("Material"), pt.getInt("Share") / 1000.0, pt.getString("Element"),
                    rolls(pt.getIntArray("Rolls")), pt.getInt("Melt") / 1000.0));
        }
        return parts.isEmpty() ? ArtifactGenome.Alloy.NONE : new ArtifactGenome.Alloy(t.getString("Named"), parts);
    }

    public static Optional<ArtifactGenome> read(CompoundTag t) {
        try {
            ArtifactKind kind = ArtifactKind.byId(t.getString("Kind"));
            if (kind == null) return Optional.empty();
            List<ArtifactGenome.Affix> affixes = new ArrayList<>();
            ListTag list = t.getList("Affixes", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag at = list.getCompound(i);
                affixes.add(new ArtifactGenome.Affix(at.getString("Id"), at.getString("Element"), rolls(at.getIntArray("Rolls"))));
            }
            return Optional.of(new ArtifactGenome(t.getLong("Seed"), Rarity.byId(t.getString("Rarity")), Quality.byId(t.getString("Quality")),
                    kind, t.getString("Base"), t.getString("Material"), t.getString("Element"), rolls(t.getIntArray("BaseRolls")),
                    rolls(t.getIntArray("MaterialRolls")), affixes, t.getString("Name"),
                    com.jams.relicforge.sigil.SigilNbt.readAll(t.getList("Sigils", Tag.TAG_COMPOUND)), readAlloy(t.getCompound("Alloy"))));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    /** Rolls are kept to a thousandth, as whole numbers. */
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
