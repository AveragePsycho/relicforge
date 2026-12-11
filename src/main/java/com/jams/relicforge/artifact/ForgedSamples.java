package com.jams.relicforge.artifact;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.artifact.ArtifactGenerator;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.artifact.Quality;
import com.jams.relicforge.core.assembly.Assembly;
import com.jams.relicforge.core.assembly.Cut;
import com.jams.relicforge.core.assembly.EnchantSeat;
import com.jams.relicforge.core.assembly.Family;
import com.jams.relicforge.core.assembly.FrameSize;
import com.jams.relicforge.core.assembly.Mount;
import com.jams.relicforge.core.assembly.Part;
import com.jams.relicforge.core.assembly.PartKind;
import com.jams.relicforge.core.assembly.Seat;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.workshop.FittingSlot;
import com.jams.relicforge.core.workshop.Workmanship;
import com.jams.relicforge.workshop.Frames;
import com.jams.relicforge.workshop.RigStacks;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.function.Consumer;

/**
 * Test pieces for the creative Artifacts tab (Jams 2026-12-10): a plain iron forged piece of every kind the forge
 * makes, carrying workmanship so the Assembly Bench takes it, bare Lockwork and Bellows frames, and a few ready
 * builds (guns, a sprayer, each drive, rune tools) to try in the hand without building them first.
 */
public final class ForgedSamples {
    private ForgedSamples() {}

    private static final Workmanship TEST = new Workmanship(0.8, 0.8, null, 0, List.of());

    /** A forged piece: an iron Common of {@code kind} (or {@code base}), with workmanship. */
    static ItemStack forged(ArtifactKind kind, String base) {
        ArtifactGenerator.Request r = ArtifactGenerator.Request.of(Rarity.COMMON, ArtifactGenerator.Source.FORGE).kind(kind)
                .material("iron").quality(Quality.PLAIN);
        if (base != null) r = r.base(base);
        var g = RelicContent.artifactGenerator().generate(Seeds.ofString("forged_sample:" + kind.id() + ":" + base), r).orElse(null);
        if (g == null) return ItemStack.EMPTY;
        ItemStack s = ArtifactNbt.toStack(g);
        s.getOrCreateTag().putString(ArtifactNbt.WORKMANSHIP, TEST.encode());
        return s;
    }

    private static Part part(PartKind k, String variant, Mount m, String... runes) {
        Part p = Part.of(k, variant, m, "minecraft:iron_ingot", 0.8, 3).seated(Seat.SNUG);
        for (String r : runes) p = p.cut(new Cut(r, 1));
        return p;
    }

    /** {@code a} with every part that fits its slot (a part a frame won't take is left off, never forced). */
    private static Assembly with(Assembly a, String slot, Part p) {
        return a.fits(slot, p, 4) == Assembly.Fit.OK ? a.with(slot, p) : a;
    }

    private static ItemStack named(ItemStack s, String key) {
        if (!s.isEmpty()) s.setHoverName(Component.translatable(key).withStyle(st -> st.withItalic(false)));
        return s;
    }

    private static ItemStack gun(String name, FrameSize size, String lock, String barrel, String feed, String stock, String sight) {
        return gun(name, size, lock, barrel, feed, stock, sight, null, null);
    }

    private static ItemStack gun(String name, FrameSize size, String lock, String barrel, String feed, String stock, String sight,
                                 String muzzle, String under) {
        ItemStack s = forged(ArtifactKind.LOCKWORK, "lockwork_" + size.id());
        Assembly a = Frames.assembly(s);
        if (a == null) return ItemStack.EMPTY;
        Mount m = size.mount;
        a = with(a, "chamber", part(PartKind.CHAMBER, "plain", m));
        a = with(a, "lock", part(PartKind.LOCK, lock, m));
        a = with(a, "feed", part(PartKind.FEED, feed, m));
        a = with(a, "grip", part(PartKind.GRIP, "plain", m));
        a = with(a, "barrel", part(PartKind.BARREL, barrel, m));
        if (stock != null) a = with(a, "stock", part(PartKind.STOCK, stock, m));
        if (sight != null) a = with(a, "sight", part(PartKind.SIGHT, sight, Mount.STANDARD));
        if (muzzle != null) a = with(a, "muzzle", part(PartKind.MUZZLE, muzzle, m));
        if (under != null) a = with(a, "under", part(PartKind.UNDER, under, m));
        Frames.write(s, a);
        var p = Frames.profile(s);
        load(s, p == null ? 0 : com.jams.relicforge.core.assembly.GunRules.capacity(p), "iron");
        return named(s, "item.relicforge.sample." + name);
    }

    /** Comes loaded: a gun's feed full of iron shot, a sprayer's tank full of lava. */
    private static void load(ItemStack s, int rounds, String metal) {
        com.jams.relicforge.core.assembly.GunState st = new com.jams.relicforge.core.assembly.GunState();
        st.rounds = rounds;
        st.metal = metal;
        s.getOrCreateTag().putString(com.jams.relicforge.gun.GunService.STATE, st.encode());
    }

    private static ItemStack sprayer() {
        ItemStack s = forged(ArtifactKind.BELLOWS, null);
        Assembly a = Frames.assembly(s);
        if (a == null) return ItemStack.EMPTY;
        Mount m = a.mount();
        a = with(a, "tank", part(PartKind.TANK, "standard", m));
        a = with(a, "pump", part(PartKind.PUMP, "hand", m));
        a = with(a, "nozzle", part(PartKind.NOZZLE, "cone", m));
        a = with(a, "grip", part(PartKind.GRIP, "plain", m));
        Frames.write(s, a);
        var p = Frames.profile(s);
        load(s, p == null ? 0 : (int) p.get("tank"), "lava");
        return named(s, "item.relicforge.sample.sprayer");
    }

    private static ItemStack driven(ArtifactKind kind, String drive) {
        ItemStack s = forged(kind, null);
        Assembly a = RigStacks.assembly(s);
        if (a == null) return ItemStack.EMPTY;
        a = with(a, "drive", part(PartKind.DRIVE, drive, a.mount()));
        a = with(a, "reservoir", part(PartKind.RESERVOIR, "coil", a.mount()));
        RigStacks.write(s, a);
        RigStacks.charge(s, 999);
        return named(s, "item.relicforge.sample.drive." + drive);
    }

    private static ItemStack tool(ArtifactKind kind, String enchantment, int level, String name, String... runes) {
        ItemStack s = forged(kind, null);
        Assembly a = RigStacks.assembly(s);
        if (a == null) return ItemStack.EMPTY;
        Part seat = new Part(PartKind.SEAT, "enchant", Mount.STANDARD, EnchantSeat.material(enchantment, level), 0.8, 3,
                List.of(), "", Seat.SNUG, false);
        for (String r : runes) seat = seat.cut(new Cut(r, 1));
        a = with(a, "seat", seat);
        a = with(a, "reservoir", part(PartKind.RESERVOIR, "coil", a.mount()));
        RigStacks.write(s, a);
        RigStacks.charge(s, 999);
        return named(s, "item.relicforge.sample." + name);
    }

    public static void accept(Consumer<ItemStack> out) {
        // a plain forged piece of every kind the forge finishes, then the bare frames
        for (ArtifactKind kind : ArtifactKind.values()) {
            if (FittingSlot.of(kind).isEmpty() || kind == ArtifactKind.LOCKWORK) continue;
            put(out, forged(kind, null));
        }
        for (FrameSize size : FrameSize.values()) put(out, forged(ArtifactKind.LOCKWORK, "lockwork_" + size.id()));
        put(out, forged(ArtifactKind.BELLOWS, null));
        // ready builds
        put(out, gun("sidearm", FrameSize.COMPACT, "semi", "short", "box", null, null));
        put(out, gun("rifle", FrameSize.STANDARD, "semi", "standard", "box", "full", "irons"));
        put(out, gun("carbine", FrameSize.STANDARD, "auto", "short", "box", "full", null));
        put(out, gun("shotgun", FrameSize.STANDARD, "pump", "wide", "tube", "full", null));
        put(out, gun("marksman", FrameSize.STANDARD, "bolt", "long", "box", "full", "scope4"));
        put(out, gun("heavy", FrameSize.HEAVY, "rotary", "standard", "belt", "spade", null));
        // red dots and fuller builds (Jams 2026-12-10): every optic, muzzle device and under-mount on something
        put(out, gun("dot_sidearm", FrameSize.COMPACT, "semi", "short", "grip", null, "reflex", "hush", null));
        put(out, gun("dot_carbine", FrameSize.STANDARD, "auto", "short", "stick", "folding", "reflex", "brake", "foregrip"));
        put(out, gun("dot_rifle", FrameSize.STANDARD, "burst", "standard", "box", "full", "reflex", "hider", "handguard"));
        put(out, gun("prism_rifle", FrameSize.STANDARD, "semi", "standard", "box", "full", "scope2", "hider", "handguard"));
        put(out, gun("assault_drum", FrameSize.STANDARD, "auto", "standard", "drum", "full", "reflex", "hider", "foregrip"));
        put(out, gun("dot_shotgun", FrameSize.STANDARD, "pump", "wide", "tube", "full", "reflex", "choke", "handguard"));
        put(out, gun("bead_marksman", FrameSize.STANDARD, "semi", "long", "box", "brace", "bead", "hider", "bipod"));
        put(out, gun("long_scope", FrameSize.STANDARD, "bolt", "bull", "clip", "full", "scope8", "hush", "bipod"));
        put(out, gun("dot_heavy", FrameSize.HEAVY, "auto", "standard", "belt", "spade", "reflex", "brake", "bipod"));
        put(out, sprayer());
        for (String d : List.of("chain", "piston", "flywheel", "arc_coil")) put(out, driven(ArtifactKind.GREATSWORD, d));
        put(out, tool(ArtifactKind.PICKAXE, "minecraft:efficiency", 5, "wide_pick", "widen"));
        put(out, tool(ArtifactKind.PICKAXE, "minecraft:fortune", 3, "lucky_pick", "bolt", "kindle"));
        put(out, tool(ArtifactKind.HATCHET, "minecraft:efficiency", 4, "vein_hatchet", "repeat"));
    }

    private static void put(Consumer<ItemStack> out, ItemStack s) {
        if (!s.isEmpty()) out.accept(s);
    }
}
