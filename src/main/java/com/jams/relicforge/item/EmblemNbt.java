package com.jams.relicforge.item;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.emblem.EmblemRules;
import com.jams.relicforge.core.emblem.Seats;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * An emblem's contents in its item NBT (Emblems): its purpose, the grade it was bound at, its resonance per member and
 * its member relics as whole saved stacks, in binding order. Time-locked: nothing writes to a member once bound, so the
 * stacks read back exactly as they went in.
 */
public final class EmblemNbt {
    private EmblemNbt() {}

    public static final String ROOT = "Emblem";

    public record Contents(String purpose, EmblemRules.Grade grade, double perMember, List<ItemStack> members) {
        public Contents {
            members = List.copyOf(members);
        }

        public List<RelicGenome> genomes() {
            List<RelicGenome> out = new ArrayList<>();
            for (ItemStack s : members) RelicNbt.fromStack(s).ifPresent(out::add);
            return out;
        }

        public List<Long> seeds() {
            return genomes().stream().map(RelicGenome::seed).toList();
        }

        /** The resonance every member gets. */
        public double resonance() {
            return EmblemRules.resonance(perMember, members.size());
        }
    }

    public static boolean isEmblem(ItemStack stack) {
        return !stack.isEmpty() && stack.getTag() != null && stack.getTag().contains(ROOT, Tag.TAG_COMPOUND);
    }

    public static Optional<Contents> fromStack(ItemStack stack) {
        if (!isEmblem(stack)) return Optional.empty();
        CompoundTag t = stack.getTag().getCompound(ROOT);
        List<ItemStack> members = new ArrayList<>();
        ListTag list = t.getList("Members", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size() && members.size() < Seats.MEMBERS; i++) {
            ItemStack m = ItemStack.of(list.getCompound(i));
            if (RelicNbt.fromStack(m).isPresent()) members.add(m);
        }
        EmblemRules.Grade grade = EmblemRules.Grade.byName(t.getString("Grade"));
        double per = t.contains("PerMember", Tag.TAG_DOUBLE) ? t.getDouble("PerMember") : grade.perMember;
        return Optional.of(new Contents(t.getString("Purpose"), grade, per, members));
    }

    /** A new emblem holding copies of {@code members}, in gold. */
    public static ItemStack toStack(String purpose, EmblemRules.Grade grade, List<ItemStack> members) {
        return toStack(purpose, grade, members, DEFAULT_METAL);
    }

    /** The metal an emblem or blank is cast from when nothing says (step 1-2 test emblems). */
    public static final String DEFAULT_METAL = "minecraft:gold_ingot";

    /** The metal (an ingot's item id) an emblem or a blank was cast from: only its look. */
    public static String metal(ItemStack stack) {
        CompoundTag t = stack.getTag();
        if (t == null) return DEFAULT_METAL;
        if (t.contains(ROOT, Tag.TAG_COMPOUND) && t.getCompound(ROOT).contains("Metal")) return t.getCompound(ROOT).getString("Metal");
        return t.contains("Metal") ? t.getString("Metal") : DEFAULT_METAL;
    }

    /** The colour a metal gives an emblem's rim: iron, gold, copper and netherite by name, any other a warm brass. */
    public static int metalColour(String metal) {
        String m = metal == null ? "" : metal;
        if (m.contains("netherite")) return 0x4E4548;
        if (m.contains("copper")) return 0xD47A4C;
        if (m.contains("gold")) return 0xF0C64A;
        if (m.contains("iron")) return 0xD6D6D2;
        if (m.contains("silver") || m.contains("tin") || m.contains("aluminum") || m.contains("platinum")) return 0xC8D4DA;
        if (m.contains("lattice")) return 0x9AE0E8;
        return 0xC89A50;
    }

    /** A new emblem holding copies of {@code members}, cast from {@code metal}. */
    public static ItemStack toStack(String purpose, EmblemRules.Grade grade, List<ItemStack> members, String metal) {
        ItemStack stack = new ItemStack(ModItems.EMBLEM.get());
        CompoundTag t = new CompoundTag();
        t.putString("Purpose", purpose);
        t.putString("Metal", metal);
        t.putString("Grade", grade.name());
        t.putDouble("PerMember", grade.perMember);
        ListTag list = new ListTag();
        for (ItemStack m : members) list.add(m.copy().save(new CompoundTag()));
        t.put("Members", list);
        stack.getOrCreateTag().put(ROOT, t);
        return com.jams.relicforge.season.SeasonStamp.stamp(stack); // seasons: made this season
    }

    /** Why these relics can't be bound into a {@code purpose} emblem (a lang key suffix), or null. */
    public static String refusal(List<ItemStack> members, String purpose) {
        List<RelicGenome> gs = new ArrayList<>();
        for (ItemStack m : members) {
            Optional<RelicGenome> g = RelicNbt.fromStack(m);
            if (g.isEmpty()) return "not_relic";
            gs.add(g.get());
        }
        return EmblemRules.refusal(gs, purpose, RelicContent.purposes(), RelicContent.pool());
    }
}
