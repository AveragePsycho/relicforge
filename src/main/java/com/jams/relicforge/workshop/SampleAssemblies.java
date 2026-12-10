package com.jams.relicforge.workshop;

import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.assembly.Assembly;
import com.jams.relicforge.core.assembly.AssemblyCompiler;
import com.jams.relicforge.core.assembly.Cut;
import com.jams.relicforge.core.assembly.EnchantSeat;
import com.jams.relicforge.core.assembly.Family;
import com.jams.relicforge.core.assembly.FrameSize;
import com.jams.relicforge.core.assembly.GunState;
import com.jams.relicforge.core.assembly.Mount;
import com.jams.relicforge.core.assembly.Part;
import com.jams.relicforge.core.assembly.PartKind;
import com.jams.relicforge.core.assembly.Rigs;
import com.jams.relicforge.core.assembly.Seat;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.gun.GunService;
import com.jams.relicforge.item.ComponentItem;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/**
 * Ready-made Assemblies, one of each family, iron and seated snug: what the in-game tests fire (gametest.AssemblyGameTests)
 * and what the testbench hands out, so a piece can be tried without building it first.
 */
public final class SampleAssemblies {
    private SampleAssemblies() {}

    public static final String IRON = "minecraft:iron_ingot";

    /** An iron part of {@code k}, seated snug. */
    public static Part part(PartKind k, String variant, Mount m) {
        return Part.of(k, variant, m, IRON, 0.9, 3).seated(Seat.SNUG);
    }

    /** A plain semi-auto rifle. */
    public static Assembly rifle() {
        Mount m = Mount.STANDARD;
        return Assembly.frame(Family.LOCKWORK, FrameSize.STANDARD, Rarity.RARE, IRON, 0.9)
                .with("chamber", part(PartKind.CHAMBER, "plain", m)).with("lock", part(PartKind.LOCK, "semi", m))
                .with("feed", part(PartKind.FEED, "box", m)).with("grip", part(PartKind.GRIP, "plain", m))
                .with("barrel", part(PartKind.BARREL, "standard", m)).with("stock", part(PartKind.STOCK, "full", m));
    }

    /** A hand-pumped sprayer with a cone nozzle. */
    public static Assembly sprayer() {
        Mount m = Mount.STANDARD;
        return Assembly.frame(Family.BELLOWS, FrameSize.STANDARD, Rarity.RARE, IRON, 0.9)
                .with("tank", part(PartKind.TANK, "standard", m)).with("pump", part(PartKind.PUMP, "hand", m))
                .with("nozzle", part(PartKind.NOZZLE, "cone", m)).with("grip", part(PartKind.GRIP, "plain", m));
    }

    /** A chain drive, for a forged blade. */
    public static Assembly chainDrive() {
        return Rigs.bare(Family.DRIVE, Rarity.RARE, IRON, 0.9).with("drive", part(PartKind.DRIVE, "chain", Mount.STANDARD));
    }

    /** An Efficiency V seat cut with Widen, for a pick. */
    public static Assembly widenedSeat() {
        Part seat = new Part(PartKind.SEAT, "enchant", Mount.STANDARD, EnchantSeat.material("minecraft:efficiency", 5), 0.9, 3,
                List.of(), "", Seat.SNUG, false).cut(new Cut("widen", 1));
        return Rigs.bare(Family.TOOL, Rarity.RARE, IRON, 0.9).with("seat", seat);
    }

    /** A frame item of {@code kind} holding {@code a}, its magazine or tank full of {@code metal}. */
    public static ItemStack frame(ArtifactKind kind, Assembly a, String metal, int rounds) {
        ItemStack stack = new ItemStack(ModItems.artifact(kind));
        Frames.write(stack, a);
        if (rounds > 0) {
            GunState s = new GunState();
            s.rounds = rounds;
            s.metal = metal;
            stack.getOrCreateTag().putString(GunService.STATE, s.encode());
        }
        return stack;
    }

    /** {@code head} with the rig {@code a} seated on it. */
    public static ItemStack rigged(ItemStack head, Assembly a) {
        head.getOrCreateTag().putString(RigStacks.TAG, a.encode());
        head.getOrCreateTag().putString(RigStacks.RIG, AssemblyCompiler.compile(a).encode());
        return head;
    }

    /** One finished piece of each family: a loaded rifle, a sprayer full of lava, a chain-drive sword, a widened pick. */
    public static List<ItemStack> finished() {
        List<ItemStack> out = new ArrayList<>();
        out.add(frame(ArtifactKind.LOCKWORK, rifle(), "iron", 10));
        out.add(frame(ArtifactKind.BELLOWS, sprayer(), "lava", 1000));
        out.add(rigged(new ItemStack(Items.IRON_SWORD), chainDrive()));
        out.add(rigged(new ItemStack(Items.DIAMOND_PICKAXE), widenedSeat()));
        return out;
    }

    /** Empty frames of every size, to build up at the Assembly Bench. */
    public static List<ItemStack> emptyFrames() {
        List<ItemStack> out = new ArrayList<>();
        for (FrameSize size : FrameSize.values())
            out.add(frame(ArtifactKind.LOCKWORK, Assembly.frame(Family.LOCKWORK, size, Rarity.RARE, IRON, 0.9), "", 0));
        out.add(frame(ArtifactKind.BELLOWS, Assembly.frame(Family.BELLOWS, FrameSize.STANDARD, Rarity.RARE, IRON, 0.9), "", 0));
        return out;
    }

    /** One loose iron component of every kind, shape and size it is made in, to seat at the bench. */
    public static List<ItemStack> components() {
        List<ItemStack> out = new ArrayList<>();
        for (PartKind k : PartKind.values()) {
            if (k == PartKind.HEAD) continue;
            for (PartKind.Variant v : k.variants()) {
                String material = k == PartKind.SEAT ? EnchantSeat.material("minecraft:efficiency", 3) : IRON;
                for (Mount m : com.jams.relicforge.core.assembly.Makes.mounts(k, v.id()))
                    out.add(ComponentItem.create(Part.of(k, v.id(), m, material, 0.9, 3)));
            }
        }
        return out;
    }
}
