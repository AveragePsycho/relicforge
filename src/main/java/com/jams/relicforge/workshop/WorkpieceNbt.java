package com.jams.relicforge.workshop;

import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.workshop.JobKind;
import com.jams.relicforge.core.workshop.Medium;
import com.jams.relicforge.core.workshop.Stage;
import com.jams.relicforge.core.workshop.WorkState;
import com.jams.relicforge.core.workshop.WorkshopTier;
import com.jams.relicforge.registry.ModItems;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * The workpiece's NBT: its {@link WorkState} field by field, plus what only the item layer needs:
 * the inputs it was made from (for the finish, or the shards if it shatters), the artifact
 * material, and when it was last heated (it cools over {@link #COOL_TICKS}).
 */
public final class WorkpieceNbt {
    private WorkpieceNbt() {}

    public static final String ROOT = "Work";
    /** From white-hot to cold: two minutes. */
    public static final int COOL_TICKS = 2400;
    /** Below this the anvil and the trough won't take it. */
    public static final double WORKABLE = 0.3;

    public static ItemStack create(WorkState w, String material, List<ItemStack> inputs, long gameTime) {
        ItemStack stack = new ItemStack(ModItems.WORKPIECE.get());
        write(stack, w);
        CompoundTag t = stack.getOrCreateTagElement(ROOT);
        t.putString("Material", material == null ? "" : material);
        ListTag in = new ListTag();
        for (ItemStack s : inputs) in.add(s.save(new CompoundTag()));
        t.put("Inputs", in);
        t.putLong("HeatedAt", gameTime);
        return stack;
    }

    public static boolean is(ItemStack stack) {
        return stack.getItem() == ModItems.WORKPIECE.get() && stack.getTagElement(ROOT) != null;
    }

    public static WorkState read(ItemStack stack) {
        WorkState w = new WorkState();
        CompoundTag t = stack.getTagElement(ROOT);
        if (t == null) return w;
        w.kind = JobKind.byId(t.getString("Kind"));
        try {
            w.rarity = Rarity.byId(t.getString("Rarity"));
        } catch (IllegalArgumentException e) {
            w.rarity = Rarity.COMMON;
        }
        // rf516: a work begun before the harder rules has no Rules tag and finishes under the old ones.
        w.rules = t.getInt("Rules");
        if (t.contains("Floor")) {
            try {
                w.floor = Rarity.byId(t.getString("Floor"));
            } catch (IllegalArgumentException e) {
                w.floor = null;
            }
        }
        w.seed = t.getLong("Seed");
        w.elements = strings(t.getList("Elements", Tag.TAG_STRING));
        w.tier = WorkshopTier.byId(t.getString("Tier"));
        CompoundTag scores = t.getCompound("Scores");
        for (Stage s : Stage.values()) if (scores.contains(s.id())) w.scores.put(s, scores.getDouble(s.id()));
        w.lean = t.getString("Lean");
        w.base = t.getString("Base");
        w.picks = strings(t.getList("Picks", Tag.TAG_STRING));
        ListTag str = t.getList("Strengths", Tag.TAG_DOUBLE);
        for (int i = 0; i < str.size(); i++) w.strengths.add(str.getDouble(i));
        ListTag weaves = t.getList("Weaves", Tag.TAG_DOUBLE);
        for (int i = 0; i < weaves.size(); i++) w.weaves.add(weaves.getDouble(i));
        for (int o : t.getIntArray("Overs")) w.overs.add(o);
        w.broken = t.getInt("Broken");
        w.medium = Medium.byId(t.getString("Medium"));
        w.hardness = t.getDouble("Hardness");
        w.brittleness = t.getDouble("Brittleness");
        w.synergies = t.getInt("Synergies");
        w.reheats = t.getInt("Reheats");
        w.loop = t.getBoolean("Loop");
        w.paid = t.getLong("Paid");
        w.skipped = t.getBoolean("Skipped");
        w.open = Stage.byId(t.getString("Open"));
        for (String id : strings(t.getList("Retried", Tag.TAG_STRING))) {
            Stage s = Stage.byId(id);
            if (s != null) w.retried.add(s);
        }
        ListTag clutch = t.getList("Clutch", Tag.TAG_COMPOUND); // rf490
        for (int i = 0; i < clutch.size(); i++) {
            CompoundTag c = clutch.getCompound(i);
            w.clutch.put(c.getString("Material"), c.getInt("Units"));
            if (c.contains("Melt")) w.melts.put(c.getString("Material"), c.getDouble("Melt"));
        }
        // rf750: a cast work's pour, cracks and soul.
        w.integrity = t.contains("Integrity") ? t.getDouble("Integrity") : 1;
        w.cracks = t.getInt("Cracks");
        ListTag fits = t.getList("Fittings", Tag.TAG_STRING); // rf753
        for (int i = 0; i < fits.size(); i++) {
            com.jams.relicforge.core.workshop.Fitting f = com.jams.relicforge.core.workshop.Fitting.decode(fits.getString(i));
            if (f != null) w.fit(f);
        }
        if (t.contains("Soul")) {
            try {
                w.soul = Rarity.byId(t.getString("Soul"));
            } catch (IllegalArgumentException e) {
                w.soul = null;
            }
        }
        w.echo = t.getString("Echo");
        w.echoElement = t.getString("EchoElement");
        ListTag er = t.getList("EchoRolls", Tag.TAG_DOUBLE);
        for (int i = 0; i < er.size(); i++) w.echoRolls.add(er.getDouble(i));
        // Relic forging rework: a relic cast's kiln cap, the rank it reached for, its keystone and kinship.
        w.cap = rank(t.getString("Cap"));
        w.reach = rank(t.getString("Reach"));
        w.keystone = t.getLong("Keystone");
        w.kindred = t.getBoolean("Kindred");
        w.recut = t.getString("Recut");
        return w;
    }

    @Nullable
    private static Rarity rank(String id) {
        if (id == null || id.isEmpty()) return null;
        try {
            return Rarity.byId(id);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public static void write(ItemStack stack, WorkState w) {
        CompoundTag t = stack.getOrCreateTagElement(ROOT);
        t.putString("Kind", w.kind.id());
        t.putString("Rarity", w.rarity.id());
        t.putLong("Seed", w.seed);
        t.putInt("Rules", w.rules);
        if (w.floor != null) t.putString("Floor", w.floor.id());
        else t.remove("Floor");
        t.put("Elements", strings(w.elements));
        t.putString("Tier", w.tier.id());
        CompoundTag scores = new CompoundTag();
        w.scores.forEach((s, v) -> scores.putDouble(s.id(), v));
        t.put("Scores", scores);
        t.putString("Lean", w.lean);
        t.putString("Base", w.base);
        t.put("Picks", strings(w.picks));
        ListTag str = new ListTag();
        for (double d : w.strengths) str.add(DoubleTag.valueOf(d));
        ListTag weaves = new ListTag();
        for (double d : w.weaves) weaves.add(DoubleTag.valueOf(d));
        t.put("Weaves", weaves);
        t.putIntArray("Overs", w.overs);
        t.putInt("Broken", w.broken);
        t.put("Strengths", str);
        t.putString("Medium", w.medium.id());
        t.putDouble("Hardness", w.hardness);
        t.putDouble("Brittleness", w.brittleness);
        t.putInt("Synergies", w.synergies);
        t.putInt("Reheats", w.reheats);
        if (w.loop) t.putBoolean("Loop", true);
        else t.remove("Loop");
        if (w.paid > 0) t.putLong("Paid", w.paid);
        t.putBoolean("Skipped", w.skipped);
        if (w.open != null) t.putString("Open", w.open.id());
        else t.remove("Open");
        List<String> retried = new ArrayList<>();
        for (Stage s : w.retried) retried.add(s.id());
        t.put("Retried", strings(retried));
        if (!w.clutch.isEmpty()) {
            ListTag clutch = new ListTag();
            w.clutch.forEach((m, n) -> {
                CompoundTag c = new CompoundTag();
                c.putString("Material", m);
                c.putInt("Units", n);
                if (w.melts.containsKey(m)) c.putDouble("Melt", w.melts.get(m));
                clutch.add(c);
            });
            t.put("Clutch", clutch);
        }
        if (w.rules >= WorkState.CAST_RULES) {
            t.putDouble("Integrity", w.integrity);
            t.putInt("Cracks", w.cracks);
            if (w.soul != null) t.putString("Soul", w.soul.id());
            else t.remove("Soul");
            t.putString("Echo", w.echo);
            t.putString("EchoElement", w.echoElement);
            ListTag er = new ListTag();
            for (double d : w.echoRolls) er.add(DoubleTag.valueOf(d));
            t.put("EchoRolls", er);
            ListTag fits = new ListTag();
            for (com.jams.relicforge.core.workshop.Fitting f : w.fittings) fits.add(net.minecraft.nbt.StringTag.valueOf(f.encode()));
            t.put("Fittings", fits);
        }
        if (w.rules >= WorkState.RELIC_CAST_RULES) {
            if (w.cap != null) t.putString("Cap", w.cap.id());
            if (w.reach != null) t.putString("Reach", w.reach.id());
            if (w.keystone != 0) t.putLong("Keystone", w.keystone);
            if (w.kindred) t.putBoolean("Kindred", true);
            if (!w.recut.isEmpty()) t.putString("Recut", w.recut);
        }
    }

    public static String material(ItemStack stack) {
        CompoundTag t = stack.getTagElement(ROOT);
        return t == null ? "" : t.getString("Material");
    }

    public static List<ItemStack> inputs(ItemStack stack) {
        List<ItemStack> out = new ArrayList<>();
        CompoundTag t = stack.getTagElement(ROOT);
        if (t == null) return out;
        ListTag in = t.getList("Inputs", Tag.TAG_COMPOUND);
        for (int i = 0; i < in.size(); i++) {
            ItemStack s = ItemStack.of(in.getCompound(i));
            if (!s.isEmpty()) out.add(s);
        }
        return out;
    }

    /** 1 just out of the furnace, falling to 0 over {@link #COOL_TICKS}. Never heated: 0. */
    public static double heat(ItemStack stack, long gameTime) {
        CompoundTag t = stack.getTagElement(ROOT);
        if (t == null || !t.contains("HeatedAt")) return 0;
        long since = Math.max(0, gameTime - t.getLong("HeatedAt"));
        return Math.max(0, 1 - since / (double) COOL_TICKS);
    }

    /** How many ticks it stays hot enough to work ({@link #WORKABLE}), or 0 if it already isn't. */
    public static int workableTicks(ItemStack stack, long gameTime) {
        double heat = heat(stack, gameTime);
        return heat < WORKABLE ? 0 : (int) Math.ceil((heat - WORKABLE) * COOL_TICKS);
    }

    /** Whether it has ever been heated (a fresh cast leaves its mold cold: heat rework, Jams 2026-12-17). */
    public static boolean everHeated(ItemStack stack) {
        CompoundTag t = stack.getTagElement(ROOT);
        return t != null && t.contains("HeatedAt");
    }

    /** Leaves it cold, with no cooling clock: how a cast comes out of its mold. */
    public static void cold(ItemStack stack) {
        CompoundTag t = stack.getTagElement(ROOT);
        if (t != null) t.remove("HeatedAt");
    }

    public static void heatNow(ItemStack stack, long gameTime) {
        stack.getOrCreateTagElement(ROOT).putLong("HeatedAt", gameTime);
    }

    /** A colour for the glowing billet: white-yellow when hot, through orange, to a dull red. */
    public static int heatColor(double heat) {
        int[][] stops = {{0x6A, 0x2A, 0x1E}, {0xA8, 0x28, 0x10}, {0xFF, 0xB0, 0x40}, {0xFF, 0xF4, 0xC8}};
        double x = Math.max(0, Math.min(1, heat)) * (stops.length - 1);
        int i = Math.min(stops.length - 2, (int) x);
        double f = x - i;
        int r = (int) Math.round(stops[i][0] + (stops[i + 1][0] - stops[i][0]) * f);
        int g = (int) Math.round(stops[i][1] + (stops[i + 1][1] - stops[i][1]) * f);
        int b = (int) Math.round(stops[i][2] + (stops[i + 1][2] - stops[i][2]) * f);
        return r << 16 | g << 8 | b;
    }

    private static List<String> strings(ListTag l) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < l.size(); i++) out.add(l.getString(i));
        return out;
    }

    private static ListTag strings(List<String> l) {
        ListTag out = new ListTag();
        for (String s : l) out.add(StringTag.valueOf(s));
        return out;
    }
}
