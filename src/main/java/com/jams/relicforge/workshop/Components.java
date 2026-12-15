package com.jams.relicforge.workshop;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.block.Station;
import com.jams.relicforge.block.RelicForgeBlockEntity;
import com.jams.relicforge.core.artifact.ArtifactMaterial;
import com.jams.relicforge.core.assembly.Cut;
import com.jams.relicforge.core.assembly.EnchantSeat;
import com.jams.relicforge.core.assembly.Makes;
import com.jams.relicforge.core.assembly.Mount;
import com.jams.relicforge.core.assembly.Part;
import com.jams.relicforge.core.assembly.PartKind;
import com.jams.relicforge.core.assembly.Runes;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.workshop.FittingShape;
import com.jams.relicforge.core.workshop.FittingSlot;
import com.jams.relicforge.core.workshop.KilnStore;
import com.jams.relicforge.item.CastShotItem;
import com.jams.relicforge.item.ComponentItem;
import com.jams.relicforge.item.PartMoldItem;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Assemblies step 2: making components.
 * <ul>
 *   <li>Cast parts (chamber, barrel, lock, muzzle, tank, reservoir) and cast shot come from component molds pressed at
 *       the Pattern Bench ({@link #PREFIX} patterns, always known) and poured on a Casting Table, as an Ingot Mold is:
 *       no game, the mold's grade sets the grooves and a base quality.</li>
 *   <li>Turned, sewn and drawn parts come from the Lathe, the Stitching Frame, the Wire Bench and the Jeweller's Bench:
 *       using one with its blank asks what to make ({@link #choose}: a fitting in one of its shapes, or a component in a
 *       variant and mount), then plays the station's game.</li>
 * </ul>
 * Runes are cut into a component's grooves at the Inlay Bench (ComponentCut), and an enchanted book is lifted into an
 * Enchant Seat there.
 */
public final class Components {
    private Components() {}

    /** Pattern ids for component molds: "part:" + a part make's tail ("barrel:long:standard"), or "part:shot". */
    public static final String PREFIX = "part:";
    public static final String SHOT_PATTERN = PREFIX + PartMoldItem.SHOT;
    private static final double REACH_SQR = 8 * 8;

    /** Every component mold the Pattern Bench can press, cast kinds only. */
    public static List<String> patterns() {
        List<String> out = new ArrayList<>();
        for (PartKind k : PartKind.values()) {
            if (!PartMoldItem.cast(k)) continue;
            for (PartKind.Variant v : k.variants())
                for (Mount m : Makes.mounts(k, v.id())) out.add(PREFIX + k.id() + ":" + v.id() + ":" + m.id());
        }
        out.add(SHOT_PATTERN);
        return out;
    }

    /** The make a pattern presses, or null. */
    @Nullable
    public static String makeOf(String pattern) {
        if (SHOT_PATTERN.equals(pattern)) return PartMoldItem.SHOT;
        if (!pattern.startsWith(PREFIX)) return null;
        Makes m = Makes.decode(Makes.PART + ":" + pattern.substring(PREFIX.length()));
        return m == null || !PartMoldItem.cast(m.partKind()) ? null : m.encode();
    }

    /** Presses a component mold of {@code pattern} at the bench at {@code pos} (its level sets the mold's grade). */
    @Nullable
    public static ItemStack press(ServerPlayer player, BlockPos pos, String pattern) {
        String make = makeOf(pattern);
        if (make == null) return null;
        int grade = Math.max(0, Math.min(2, Stations.level(player.level(), pos) - 1));
        return PartMoldItem.create(make, grade);
    }

    /** Units of metal (ingots) a cast part takes. */
    public static int units(PartKind k, String variant) {
        return switch (k) {
            case CHAMBER, LOCK -> "rotary".equals(variant) ? 4 : 2;
            case BARREL -> switch (variant) {
                case "snub" -> 1;
                case "long", "wide" -> 3;
                case "bull" -> 4;
                case "cluster" -> 6;
                default -> 2;
            };
            case MUZZLE, RESERVOIR -> 1;
            case TANK -> "large".equals(variant) ? 4 : "small".equals(variant) ? 2 : 3;
            default -> 1;
        };
    }

    /** A cast part's quality by its mold's grade: a plain pour, no game. */
    public static double castQuality(int grade) {
        return 0.5 + 0.12 * Math.max(0, Math.min(2, grade));
    }

    /**
     * A Casting Table holding a component mold, used: casts one part (or sixteen shot) of the kiln's bottom metal. True
     * when the table held a component mold (handled here), whether or not it poured.
     */
    public static boolean castOut(ServerPlayer player, BlockPos table, ItemStack mold) {
        String make = PartMoldItem.make(mold);
        if (make == null) return false;
        ServerLevel level = player.serverLevel();
        BlockPos hearth = Drains.feeding(level, table);
        if (hearth == null || !(level.getBlockEntity(hearth) instanceof RelicForgeBlockEntity be)) {
            CastingService.refuse(player, Workshop.hearthNear(level, table) == null ? "no_kiln" : "no_drain");
            return true;
        }
        KilnStore k = be.kiln();
        String mat = k.bottom();
        ArtifactMaterial m = mat == null ? null : RelicContent.artifacts().material(mat).orElse(null);
        if (mat == null || m == null || KilnStore.essence(mat)) {
            Kilns.status(player, be, mat == null ? "empty" : "cannot_cast");
            return true;
        }
        ItemStack out;
        int units;
        if (PartMoldItem.SHOT.equals(make)) {
            units = Kilns.INGOT;
            out = CastShotItem.create(mat, CastShotItem.PER_INGOT);
        } else {
            Makes mk = Makes.decode(make);
            if (mk == null || !mk.isPart()) return true;
            units = units(mk.partKind(), mk.shape()) * Kilns.INGOT;
            int grade = PartMoldItem.grade(mold);
            Part p = Part.of(mk.partKind(), mk.shape(), mk.mount(), mat, castQuality(grade), Runes.grooves(grade, false))
                    .made(player.getGameProfile().getName());
            out = ComponentItem.create(p);
        }
        if (!k.take(java.util.Map.of(mat, units))) {
            Kilns.status(player, be, "too_little");
            return true;
        }
        be.setChanged();
        int rgb = CastFx.colour(java.util.Map.of(mat, units));
        CastFx.pour(level, hearth, List.of(table), rgb, k.units() / (float) Math.max(1, be.kilnCapacity));
        level.playSound(null, table, com.jams.relicforge.registry.ModSounds.forge("pour"), SoundSource.BLOCKS, 0.5f, 1.2f);
        CastRelease.hold(level, table, out, player, CastRelease.setTicks(level, hearth));
        return true;
    }

    // --- asking what a station makes ---------------------------------------------------------------

    /**
     * Asks the smith what the station is to make: first a fitting slot or a component kind, then a fitting's shape or a
     * component's variant, then its mount, skipping any step with one answer. {@code then} gets the make (on the server
     * thread, once answered).
     */
    public static void choose(ServerPlayer player, Station station, List<FittingSlot> fittings, Consumer<Makes> then) {
        String id = station.id();
        List<PartKind> parts = Makes.parts(id);
        if (parts.isEmpty() && fittings.size() == 1) {
            shapes(player, fittings.get(0), then);
            return;
        }
        List<Component> opts = new ArrayList<>();
        for (FittingSlot s : fittings) opts.add(Component.translatable("fitting.relicforge.slot." + s.id()));
        for (PartKind k : parts) opts.add(Component.translatable("assembly.relicforge.kind." + k.id()));
        com.jams.relicforge.evolve.Choices.ask(player, Component.translatable("screen.relicforge.make.what"), opts, i -> {
            if (i < fittings.size()) shapes(player, fittings.get(i), then);
            else variants(player, parts.get(i - fittings.size()), then);
        });
    }

    private static void shapes(ServerPlayer player, FittingSlot slot, Consumer<Makes> then) {
        List<FittingShape.Shape> shapes = FittingShape.of(slot);
        if (shapes.size() <= 1) {
            then.accept(Makes.fitting(slot, ""));
            return;
        }
        List<Component> opts = new ArrayList<>();
        for (FittingShape.Shape s : shapes) opts.add(Component.translatable("fitting.relicforge.shape." + slot.id() + "." + s.id()));
        com.jams.relicforge.evolve.Choices.ask(player, Component.translatable("screen.relicforge.make.shape",
                Component.translatable("fitting.relicforge.slot." + slot.id())), opts, i -> then.accept(Makes.fitting(slot, shapes.get(i).id())));
    }

    private static void variants(ServerPlayer player, PartKind k, Consumer<Makes> then) {
        List<PartKind.Variant> vs = new ArrayList<>();
        for (PartKind.Variant v : k.variants()) if (!Makes.mounts(k, v.id()).isEmpty()) vs.add(v);
        if (vs.size() == 1) {
            mounts(player, k, vs.get(0).id(), then);
            return;
        }
        List<Component> opts = new ArrayList<>();
        for (PartKind.Variant v : vs) opts.add(Component.translatable("assembly.relicforge.variant." + k.id() + "." + v.id()));
        com.jams.relicforge.evolve.Choices.ask(player, Component.translatable("screen.relicforge.make.variant",
                Component.translatable("assembly.relicforge.kind." + k.id())), opts, i -> mounts(player, k, vs.get(i).id(), then));
    }

    private static void mounts(ServerPlayer player, PartKind k, String variant, Consumer<Makes> then) {
        List<Mount> ms = Makes.mounts(k, variant);
        if (ms.size() == 1) {
            then.accept(Makes.part(k, variant, ms.get(0)));
            return;
        }
        List<Component> opts = new ArrayList<>();
        for (Mount m : ms) opts.add(Component.translatable("tooltip.relicforge.component.mount." + m.id()));
        com.jams.relicforge.evolve.Choices.ask(player, Component.translatable("screen.relicforge.make.mount"), opts,
                i -> then.accept(Makes.part(k, variant, ms.get(i))));
    }

    /** A turned, sewn or drawn component of {@code material} at {@code quality}; its station's level sets its grooves. */
    public static ItemStack made(Makes mk, String material, double quality, int stationLevel, String maker) {
        int grade = Math.max(0, Math.min(2, stationLevel - 1));
        Part p = Part.of(mk.partKind(), mk.shape(), mk.mount(), material, quality, Runes.grooves(grade, false)).made(maker);
        return ComponentItem.create(p);
    }

    // --- found parts (Q14 A) -------------------------------------------------------------------------

    /**
     * A scavenged component: any part a frame takes, rusted (iron, low quality, one groove), sometimes with a worn rune
     * already cut. Found in Vaults and the Backrooms' machine rooms, so a late joiner can hold a working, ugly gun on
     * their first night and replace it part by part.
     */
    public static ItemStack scavenged(long seed) {
        return scavenged(seed, null);
    }

    /** The same, only parts that fit {@code family} (null: any); thread D's city military chests find Lockwork parts. */
    public static ItemStack scavenged(long seed, @Nullable com.jams.relicforge.core.assembly.Family family) {
        SeededRandom r = new SeededRandom(seed).fork("scavenged");
        List<Makes> all = new ArrayList<>();
        for (PartKind k : PartKind.values()) {
            if (k == PartKind.HEAD || k == PartKind.SEAT) continue;
            for (PartKind.Variant v : k.variants()) {
                if (family != null && !v.families().contains(family)) continue;
                for (Mount m : Makes.mounts(k, v.id())) all.add(Makes.part(k, v.id(), m));
            }
        }
        Makes mk = all.get(r.nextInt(all.size()));
        Part p = new Part(mk.partKind(), mk.shape(), mk.mount(), "iron", 0.15 + 0.2 * r.nextDouble(), 1, List.of(), "", null, true);
        if (p.kind().grooved() && r.nextDouble() < 0.35) {
            List<String> runes = new ArrayList<>(Runes.COMPONENT);
            java.util.Collections.sort(runes);
            p = p.cut(new Cut(runes.get(r.nextInt(runes.size())), 0.4 + 0.4 * r.nextDouble()));
        }
        return ComponentItem.create(p);
    }

    /** Whether a chest table is one that holds scavenged parts more often: Vaults and the Backrooms. */
    public static double scavengeChance(String table) {
        if (table.contains("vault") || table.contains("backrooms")) return 0.25;
        return 0.04;
    }

    // --- the Inlay Bench: Enchant Seats ----------------------------------------------------------------

    /** An Enchant Seat blank, cut at the Inlay Bench from a gold ingot (its grade sets its grooves). */
    public static ItemStack seat(int stationLevel, String maker) {
        int grade = Math.max(0, Math.min(2, stationLevel - 1));
        return ComponentItem.create(Part.of(PartKind.SEAT, "enchant", Mount.STANDARD, "", 0.5 + 0.12 * grade, Runes.grooves(grade, false)).made(maker));
    }

    /**
     * Lifts one enchantment off an enchanted book into an empty Enchant Seat (Q10 A): the book's first enchantment, at
     * its level; the book is used up. Returns the filled seat, or null if either isn't right.
     */
    @Nullable
    public static Part lift(Part seat, ItemStack book) {
        if (seat == null || seat.kind() != PartKind.SEAT || !seat.material().isEmpty()) return null;
        if (!book.is(net.minecraft.world.item.Items.ENCHANTED_BOOK)) return null;
        var map = net.minecraft.world.item.enchantment.EnchantmentHelper.getEnchantments(book);
        for (var e : map.entrySet()) {
            var id = net.minecraftforge.registries.ForgeRegistries.ENCHANTMENTS.getKey(e.getKey());
            if (id == null) continue;
            return new Part(seat.kind(), seat.variant(), seat.mount(), EnchantSeat.material(id.toString(), e.getValue()),
                    seat.quality(), seat.grooves(), seat.runes(), seat.maker(), seat.seat(), seat.scavenged());
        }
        return null;
    }

    static boolean near(ServerPlayer player, BlockPos pos) {
        return player.distanceToSqr(Vec3.atCenterOf(pos)) <= REACH_SQR;
    }
}
