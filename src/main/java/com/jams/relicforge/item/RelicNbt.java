package com.jams.relicforge.item;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.relic.Leveling;
import com.jams.relicforge.core.relic.Mutation;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.signature.Signature;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Converts genomes to and from NBT. The item's NBT is the single source of truth for a relic:
 * it syncs to clients with the stack and survives death, chests, and other mods moving items.
 */
public final class RelicNbt {
    private RelicNbt() {}

    public static final String ROOT = "Relic";
    /** Bump when the layout changes, and handle older versions in {@link #read}. */
    public static final int FORMAT = 1;

    public static ItemStack toStack(RelicGenome genome) {
        ItemStack stack = new ItemStack(ModItems.RELIC.get());
        stack.getOrCreateTag().put(ROOT, write(genome));
        return com.jams.relicforge.season.SeasonStamp.stamp(stack); // seasons: made this season
    }

    public static Optional<RelicGenome> fromStack(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(ROOT, Tag.TAG_COMPOUND)) return Optional.empty();
        return read(tag.getCompound(ROOT));
    }

    /** Sacrifices absorbed towards the next level. Kept beside the genome: it is progress, not identity. */
    public static final String PROGRESS = "RelicSacrifices";

    public static Leveling.Progress progress(ItemStack stack, RelicGenome genome) {
        CompoundTag tag = stack.getTag();
        int sacrificed = tag == null ? 0 : Math.max(0, tag.getInt(PROGRESS));
        Leveling.Progress p = new Leveling.Progress(genome.level(), 0);
        return p.maxed() ? p : new Leveling.Progress(genome.level(), Math.min(sacrificed, p.needed() - 1));
    }

    /** Writes a new level and progress onto an existing relic stack, keeping everything else. */
    public static void setProgress(ItemStack stack, RelicGenome genome, Leveling.Progress progress) {
        RelicGenome levelled = genome.level() == progress.level() ? genome : genome.withLevel(progress.level());
        stack.getOrCreateTag().put(ROOT, write(levelled));
        if (progress.sacrificed() > 0) stack.getOrCreateTag().putInt(PROGRESS, progress.sacrificed());
        else stack.removeTagKey(PROGRESS);
    }

    /** Test-suite relics carry their demo id, which picks the "Test:" note in the tooltip. */
    public static final String DEMO = "RelicDemo";

    public static ItemStack demoStack(RelicGenome genome, String demoId) {
        ItemStack stack = toStack(genome);
        stack.getOrCreateTag().putString(DEMO, demoId);
        return stack;
    }

    @javax.annotation.Nullable
    public static String demoId(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag != null && tag.contains(DEMO) ? tag.getString(DEMO) : null;
    }

    public static CompoundTag write(RelicGenome g) {
        CompoundTag t = new CompoundTag();
        t.putInt("Format", FORMAT);
        t.putLong("Seed", g.seed());
        t.putString("Rarity", g.rarity().id());
        t.putInt("Level", g.level());
        t.putDouble("Potency", g.potency());
        t.putString("Delivery", g.delivery());
        if (g.hasForm()) t.putString("Form", g.form());
        t.put("Payloads", strings(g.payloads()));
        t.put("Motifs", strings(g.motifs()));
        t.put("Modifiers", strings(g.modifiers()));
        t.put("Elements", strings(g.elements()));
        ListTag dormant = new ListTag();
        for (Mutation m : g.dormant()) {
            CompoundTag mt = new CompoundTag();
            mt.putInt("Level", m.unlockLevel());
            mt.putString("Kind", m.kind().id());
            if (m.axis() != null) mt.putString("Axis", m.axis().id());
            if (m.entryId() != null) mt.putString("Entry", m.entryId());
            dormant.add(mt);
        }
        t.put("Dormant", dormant);
        t.putLongArray("Lineage", g.lineage().stream().mapToLong(Long::longValue).toArray());
        t.putString("Name", g.name());
        // Roles (absent on relics from before the role axis, which are active).
        if (!g.roles().equals(com.jams.relicforge.core.role.Roles.DEFAULT)) t.put("Roles", strings(g.roles()));
        if (!g.trigger().isEmpty()) t.putString("Trigger", g.trigger());
        if (!g.boon().isEmpty()) t.putString("Boon", g.boon());
        // The signature (rf50) is saved whole, so a later generator never changes a relic's.
        t.put("Signature", writeSignature(g.signature()));
        // rf124: a Mythic's calamity and a Fabled or Mythic relic's price. Absent on older relics (see read).
        CompoundTag rank = new CompoundTag();
        if (g.rank().hasCalamity()) rank.put("Rite", writeRite(g.rank().calamity()));
        if (g.rank().hasBargain()) rank.putString("Bargain", g.rank().bargain());
        if (g.rank().hasGraft()) rank.putString("Graft", g.rank().graft());
        if (g.rank().transcendent()) rank.putBoolean("Transcendent", true);
        if (g.rank().evolved()) rank.putString("Evolution", g.rank().evolution());
        t.put("Rank", rank);
        return t;
    }

    public static CompoundTag writeSignature(Signature s) {
        CompoundTag t = new CompoundTag();
        t.putInt("Version", s.version());
        t.putString("Name", s.name());
        t.putString("Side", s.side().id());
        t.putString("Element", s.element());
        t.putString("Trigger", s.trigger());
        ListTag facets = new ListTag();
        for (Signature.Facet f : s.facets()) {
            CompoundTag ft = new CompoundTag();
            ft.putString("Kind", f.kind());
            ft.putDouble("AtFull", f.atFull());
            facets.add(ft);
        }
        t.put("Facets", facets);
        if (s.hasConsume()) {
            t.putString("Consume", s.consume());
            t.putDouble("ConsumePower", s.consumePower());
        }
        t.putString("Scaling", s.scaling());
        t.putString("Decay", s.decay());
        t.putInt("MaxStacks", s.maxStacks());
        t.putInt("Duration", s.durationTicks());
        if (!s.twist().isEmpty()) t.putString("Twist", s.twist());
        if (s.hasRite()) t.put("Rite", writeRite(s.rite()));
        if (s.hasTenet()) t.put("Tenet", writeTenet(s.tenet()));
        return t;
    }

    /** A tenet (rf119) is a kind and its numbers and strings, saved as they are. */
    public static CompoundTag writeTenet(com.jams.relicforge.core.signature.Tenet tenet) {
        CompoundTag t = new CompoundTag();
        t.putString("Kind", tenet.kind());
        CompoundTag params = new CompoundTag();
        for (var e : tenet.params().entrySet()) {
            if (e.getValue() instanceof Double d) params.putDouble(e.getKey(), d);
            else if (e.getValue() instanceof String str) params.putString(e.getKey(), str);
        }
        t.put("Params", params);
        return t;
    }

    public static com.jams.relicforge.core.signature.Tenet readTenet(CompoundTag sig) {
        if (!sig.contains("Tenet", Tag.TAG_COMPOUND)) return com.jams.relicforge.core.signature.Tenet.NONE;
        CompoundTag t = sig.getCompound("Tenet");
        CompoundTag p = t.getCompound("Params");
        java.util.Map<String, Object> params = new java.util.LinkedHashMap<>();
        for (String key : p.getAllKeys()) {
            if (p.contains(key, Tag.TAG_STRING)) params.put(key, p.getString(key));
            else if (p.contains(key, Tag.TAG_ANY_NUMERIC)) params.put(key, p.getDouble(key));
        }
        return new com.jams.relicforge.core.signature.Tenet(t.getString("Kind"), params);
    }

    /** A rite (rf58) is a kind, a trigger and its numbers and strings, saved as they are. */
    public static CompoundTag writeRite(Rite r) {
        CompoundTag t = new CompoundTag();
        t.putString("Kind", r.kind());
        t.putString("Trigger", r.trigger());
        CompoundTag params = new CompoundTag();
        for (var e : r.params().entrySet()) {
            if (e.getValue() instanceof Double d) params.putDouble(e.getKey(), d);
            else if (e.getValue() instanceof String str) params.putString(e.getKey(), str);
        }
        t.put("Params", params);
        return t;
    }

    public static Rite readRite(CompoundTag sig) {
        if (!sig.contains("Rite", Tag.TAG_COMPOUND)) return Rite.NONE;
        CompoundTag t = sig.getCompound("Rite");
        CompoundTag p = t.getCompound("Params");
        java.util.Map<String, Object> params = new java.util.LinkedHashMap<>();
        for (String key : p.getAllKeys()) {
            if (p.contains(key, Tag.TAG_STRING)) params.put(key, p.getString(key));
            else if (p.contains(key, Tag.TAG_ANY_NUMERIC)) params.put(key, p.getDouble(key));
        }
        return new Rite(t.getString("Kind"), t.getString("Trigger"), params);
    }

    /** A saved signature, or null (relics from before rf50, or one that can't be read) to compose it from the seed. */
    @javax.annotation.Nullable
    public static Signature readSignature(CompoundTag relic) {
        if (!relic.contains("Signature", Tag.TAG_COMPOUND)) return null;
        CompoundTag t = relic.getCompound("Signature");
        try {
            List<Signature.Facet> facets = new ArrayList<>();
            ListTag fl = t.getList("Facets", Tag.TAG_COMPOUND);
            for (int i = 0; i < fl.size(); i++) {
                CompoundTag ft = fl.getCompound(i);
                facets.add(new Signature.Facet(ft.getString("Kind"), ft.getDouble("AtFull")));
            }
            return new Signature(t.getInt("Version"), t.getString("Name"), Signature.Side.byId(t.getString("Side")),
                    t.getString("Element"), t.getString("Trigger"), facets, t.getString("Consume"), t.getDouble("ConsumePower"),
                    t.getString("Scaling"), t.getString("Decay"), t.getInt("MaxStacks"), t.getInt("Duration"), t.getString("Twist"), readRite(t), readTenet(t));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** Saved rank traits, or null for a relic from before rf124 (a Mythic then composes its calamity from the seed). */
    @javax.annotation.Nullable
    public static com.jams.relicforge.core.rank.RankTraits readRank(CompoundTag relic) {
        if (!relic.contains("Rank", Tag.TAG_COMPOUND)) return null;
        CompoundTag r = relic.getCompound("Rank");
        return new com.jams.relicforge.core.rank.RankTraits(readRite(r), r.getString("Bargain"), r.getString("Graft"),
                r.getBoolean("Transcendent"), r.getString("Evolution"));
    }

    public static Optional<RelicGenome> read(CompoundTag t) {
        try {
            List<Mutation> dormant = new ArrayList<>();
            ListTag dl = t.getList("Dormant", Tag.TAG_COMPOUND);
            for (int i = 0; i < dl.size(); i++) {
                CompoundTag mt = dl.getCompound(i);
                Mutation.Kind kind = Mutation.Kind.valueOf(mt.getString("Kind").toUpperCase(Locale.ROOT));
                AxisType axis = mt.contains("Axis") ? AxisType.valueOf(mt.getString("Axis").toUpperCase(Locale.ROOT)) : null;
                String entry = mt.contains("Entry") ? mt.getString("Entry") : null;
                dormant.add(new Mutation(mt.getInt("Level"), kind, axis, entry));
            }
            List<Long> lineage = new ArrayList<>();
            for (long l : t.getLongArray("Lineage")) lineage.add(l);
            return Optional.of(new RelicGenome(
                    t.getLong("Seed"),
                    Rarity.byId(t.getString("Rarity")),
                    Math.max(1, t.getInt("Level")),
                    t.contains("Potency") ? t.getDouble("Potency") : 1.0,
                    t.getString("Delivery"),
                    t.getString("Form"), // absent before conjuration: no form
                    readStrings(t, "Payloads"),
                    readStrings(t, "Motifs"),
                    readStrings(t, "Modifiers"),
                    readStrings(t, "Elements"),
                    dormant,
                    lineage,
                    t.getString("Name"),
                    t.contains("Roles") ? readStrings(t, "Roles") : com.jams.relicforge.core.role.Roles.DEFAULT,
                    t.getString("Trigger"),
                    t.getString("Boon"),
                    readSignature(t),
                    readRank(t)));
        } catch (IllegalArgumentException | NullPointerException e) {
            RelicForge.LOGGER.warn("Unreadable relic NBT {}: {}", t, e.toString());
            return Optional.empty();
        }
    }

    private static ListTag strings(List<String> values) {
        ListTag list = new ListTag();
        for (String v : values) list.add(StringTag.valueOf(v));
        return list;
    }

    private static List<String> readStrings(CompoundTag t, String key) {
        ListTag list = t.getList(key, Tag.TAG_STRING);
        List<String> out = new ArrayList<>(list.size());
        for (int i = 0; i < list.size(); i++) out.add(list.getString(i));
        return out;
    }
}
