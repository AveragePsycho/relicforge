package com.jams.relicforge.blight;

import com.jams.relicforge.blight.annex.Breaches;
import com.jams.relicforge.blight.block.BlightBlocks;
import com.jams.relicforge.blight.block.BlightSealBlock;
import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.ThronePlan;
import com.jams.relicforge.core.blight.annex.AnnexPlan;
import com.jams.relicforge.core.blight.annex.AnnexRegions;
import com.jams.relicforge.core.blight.annex.UnderbellyPlan;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.dimension.DimensionTravel;
import com.jams.relicforge.dimension.ModDimensions;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * The Underbelly (part 5, project file blight/blight-annex-design.md section 2.4; step 6): the endless descent under
 * each Annex region, its way in a seal in every cleared Siphon Head's floor. It goes down in stretches
 * ({@link UnderbellyPlan}), each one a {@link Holds.Hold} in the pocket ({@code Hold.annex}, {@code Hold.stretch}): four
 * Works floors grown as a Hold's are, then a hall. A hall is a Sovereign's Throne, or every 10th floor a Throne standing
 * empty over a Crucible. Beat its Sovereign (or Hegemon) and the hall opens a way on down to the next stretch, grown
 * as you come, and a way out (an Exit seal, home with your haul). Up is the way you came. Each region keeps its own
 * Underbelly; the world remembers the deepest floor reached.
 */
public final class Underbelly {
    private Underbelly() {}

    /** The id an Underbelly stretch's creatures answer to (each stretch its own, so its Throne falls alone). */
    static long hive(int cell, int stretch) {
        return 0x7B00_0000_0000_0000L | ((long) stretch << 24) | cell;
    }

    /** Region {@code cell}'s stretch {@code stretch}, or null if it hasn't been reached yet. */
    @Nullable
    static Holds.Hold find(MinecraftServer server, int cell, int stretch) {
        for (Holds.Hold h : Holds.of(server).holds()) if (h.annex == cell && h.stretch == stretch) return h;
        return null;
    }

    /** Region {@code r}'s stretch {@code k}, planned now if it hasn't been (its first floor still to grow). */
    static Holds.Hold stretch(MinecraftServer server, Breaches.Region r, int k, BlockPos mouth) {
        Holds.Hold h = find(server, r.cell, k);
        if (h != null) return h;
        Holds hs = Holds.of(server);
        long seed = Seeds.combine(r.seed, 0x5B11_0000L + k);
        List<Aspect> eaten = eaten(server);
        h = hs.addStretch(hive(r.cell, k), mouth, seed, UnderbellyPlan.aspect(r.seed, k, eaten), r.cell, k);
        for (int i = 0; i < UnderbellyPlan.STRETCH - 1; i++) {
            Holds.Floor f = new Holds.Floor(i);
            f.strain = UnderbellyPlan.strain(r.strain(), UnderbellyPlan.floor(k, i));
            h.floors.add(f);
        }
        h.addThrone();
        Holds.Floor throne = h.throne();
        throne.strain = UnderbellyPlan.strain(r.strain(), UnderbellyPlan.floor(k, UnderbellyPlan.STRETCH - 1));
        if (UnderbellyPlan.crucible(k)) {
            // Its hall stands empty over a Crucible, its Hegemon of the aspects of the floors above (nearest first).
            List<Aspect> above = new ArrayList<>();
            for (int j = k; j >= Math.max(1, k - 1); j--) {
                Holds.Hold prev = j == k ? h : find(server, r.cell, j);
                Aspect a = prev != null ? prev.aspect : UnderbellyPlan.aspect(r.seed, j, eaten);
                for (int n = 0; n < UnderbellyPlan.STRETCH; n++) above.add(a);
            }
            int slot = h.cell * 8 + 7;
            BlockPos origin = new BlockPos(slot * Holds.CELL + Holds.CELL / 2, Holds.POCKET_Y, Holds.POCKET_Z + Holds.CELL);
            BlockPos entry = new BlockPos(slot * Holds.CELL + Holds.CELL / 2 + 2, Holds.POCKET_Y, Holds.POCKET_Z);
            Crucibles.Crucible c = Crucibles.underbelly(server, Seeds.combine(seed, 0xC2C1L), throne.strain + UnderbellyPlan.HEGEMON_BONUS,
                    above, origin, ModDimensions.POCKET, entry, h.hive);
            if (c != null) h.crucible = c.id;
        }
        hs.setDirty();
        return h;
    }

    /** The aspects of the places the Blight has eaten: its Hives' in every world. */
    private static List<Aspect> eaten(MinecraftServer server) {
        List<Aspect> out = new ArrayList<>();
        for (ServerLevel level : server.getAllLevels()) for (Hives.Hive h : Hives.of(level).all()) out.add(h.aspect);
        return out;
    }

    /** What an Underbelly floor holds besides what lives down there: what its region's Index prints. */
    static List<String> kinds(MinecraftServer server, Holds.Hold h) {
        Breaches.Region r = Breaches.of(server).region(h.annex);
        return r == null ? List.of() : r.kinds;
    }

    // --- the way in, on and out -----------------------------------------------------------------------------------

    /** A cleared Siphon Head's way down: an open seal in its floor, in its gate. */
    public static void openMouth(ServerLevel annex, BlockPos at) {
        if (!annex.isLoaded(at)) return;
        BlockState s = annex.getBlockState(at);
        if (s.is(ModBlocks.BLIGHT_SEAL.get()) && s.getValue(BlightSealBlock.OPEN)) return;
        annex.setBlock(at, seal(Aspect.ANNEX, BlightSealBlock.Kind.DOWN), 3);
        for (int y = 1; y <= 2; y++) if (!annex.getBlockState(at.above(y)).isAir()) annex.setBlock(at.above(y), Blocks.AIR.defaultBlockState(), 3);
        Holds.frame(annex, at, Aspect.ANNEX.ordinal());
        annex.playSound(null, at, SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.BLOCKS, 2f, 0.5f);
    }

    private static BlockState seal(Aspect aspect, BlightSealBlock.Kind kind) {
        return ModBlocks.BLIGHT_SEAL.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect.ordinal())
                .setValue(BlightSealBlock.KIND, kind).setValue(BlightSealBlock.OPEN, true);
    }

    /** A player crouches on a Siphon Head's seal: down to the Underbelly's first floor (grown first if need be). */
    public static boolean descend(ServerPlayer p, BlockPos seal) {
        if (!p.level().dimension().equals(Breaches.ANNEX)) return false;
        Breaches.Region r = Breaches.of(p.server).at(seal);
        if (r == null) return false;
        int[] c = AnnexRegions.centre(r.cell);
        boolean mouth = false;
        for (AnnexPlan.Site s : r.plan().sites())
            mouth |= s.kind() == AnnexPlan.SiteKind.SIPHON_HEAD && com.jams.relicforge.blight.annex.AnnexSites.mouth(c, s).equals(seal);
        if (!mouth) return false;
        Holds.Hold h = stretch(p.server, r, 1, seal);
        return arrive(p, h, seal);
    }

    /** Onto stretch {@code h}'s first floor through {@code seal}: grown first if it hasn't been. */
    private static boolean arrive(ServerPlayer p, Holds.Hold h, BlockPos seal) {
        Holds.Floor first = h.floors.get(0);
        ServerLevel pocket = p.server.getLevel(ModDimensions.POCKET);
        if (pocket == null) return false;
        if (!first.built || Holds.gone(pocket, h, first)) {
            if (!first.built) Holds.build(pocket, h, first, first.strain);
            p.displayClientMessage(Component.translatable("blight.relicforge.seal_growing"), true);
            return false;
        }
        Holds.go(p, p.serverLevel(), seal, first, Vec3.atBottomCenterOf(first.origin.offset(2, 0, 0)), true);
        reached(p, h, first);
        sting(p, h.stretch);
        return true;
    }

    /**
     * Down into a stretch, heard by the one arriving only: the hush of the depths closing over, a heartbeat, and the
     * Works groaning below, lower each stretch down.
     */
    static void sting(ServerPlayer p, int stretch) {
        float deep = (float) Math.max(0.5, 0.75 - 0.05 * (stretch - 1));
        p.playNotifySound(net.minecraft.sounds.SoundEvents.AMBIENT_CAVE.value(), net.minecraft.sounds.SoundSource.AMBIENT, 1.2f, deep);
        p.playNotifySound(net.minecraft.sounds.SoundEvents.WARDEN_HEARTBEAT, net.minecraft.sounds.SoundSource.AMBIENT, 1.8f, deep);
        p.playNotifySound(net.minecraft.sounds.SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), net.minecraft.sounds.SoundSource.AMBIENT, 1.0f, 0.5f);
    }

    /** Down past a stretch's fallen hall: onto the next stretch's first floor. */
    static boolean onward(ServerPlayer p, Holds.Hold h) {
        Breaches.Region r = Breaches.of(p.server).region(h.annex);
        Holds.Floor t = h.throne();
        if (r == null || t == null || t.down == null) return false;
        return arrive(p, stretch(p.server, r, h.stretch + 1, h.heart), t.down);
    }

    /** Up out of a stretch's first floor: to the hall above it, or out by the Siphon Head you came down. */
    static boolean back(ServerPlayer p, Holds.Hold h) {
        Holds.Floor first = h.floors.get(0);
        if (h.stretch > 1) {
            Holds.Hold above = find(p.server, h.annex, h.stretch - 1);
            Holds.Floor t = above == null ? null : above.throne();
            if (t != null && t.built && t.down != null) {
                Holds.go(p, p.serverLevel(), first.up, t, Vec3.atBottomCenterOf(t.down.offset(-1, 1, 0)), false);
                return true;
            }
        }
        if (Breaches.of(p.server).region(h.annex) == null) {
            DimensionTravel.returnHome(p); // its region has gone
            return true;
        }
        Vec3 at = Vec3.atBottomCenterOf(h.heart.offset(1, 1, 0));
        DimensionTravel.send(p, Breaches.ANNEX, at, p.getYRot());
        Breaches.sting(p, Breaches.of(p.server).region(h.annex).strain());
        p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.BLINDNESS, 20, 0, false, false));
        return true;
    }

    /** Someone arrives on floor {@code to} of stretch {@code h}: which floor it is, and the world's record. */
    static void reached(ServerPlayer p, Holds.Hold h, Holds.Floor to) {
        int n = UnderbellyPlan.floor(h.stretch, to.throne ? UnderbellyPlan.STRETCH - 1 : to.index);
        String key = !to.throne ? "annex.relicforge.underbelly_floor"
                : h.crucible >= 0 ? "annex.relicforge.underbelly_crucible" : "annex.relicforge.underbelly_throne";
        p.displayClientMessage(Component.translatable(key, n, Holds.strainOf(h, to)), true);
        Breaches.of(p.server).reached(p.server, h.annex, n);
    }

    /** A stretch's Sovereign fell: its hall opens a way on down, and a way out. */
    static void dethroned(MinecraftServer server, Holds.Hold h) {
        Holds.Floor t = h.throne();
        if (t == null || t.origin == null) return;
        t.knotCut = true;
        ServerLevel level = server.getLevel(t.dim);
        if (level != null) open(level, h, t, true);
        Holds.of(server).setDirty();
    }

    /** A stretch's Crucible's Hegemon is dead: the hall over it gets its way out, and its seal down now leads on. */
    public static void crucibleWon(MinecraftServer server, int crucible) {
        for (Holds.Hold h : Holds.of(server).holds()) {
            if (h.annex < 0 || h.crucible != crucible) continue;
            Holds.Floor t = h.throne();
            if (t == null) return;
            t.knotCut = true;
            ServerLevel level = t.dim == null ? null : server.getLevel(t.dim);
            if (level != null) open(level, h, t, false);
            Holds.of(server).setDirty();
            return;
        }
    }

    /** A beaten hall's seals: ({@code down}) a way on down where its Sovereign stood, and an Exit beside it. */
    private static void open(ServerLevel level, Holds.Hold h, Holds.Floor t, boolean down) {
        ThronePlan.Plan plan = ThronePlan.plan(t.strain);
        BlockPos mid = t.origin.offset(plan.cx(), -1, plan.cz());
        if (down) {
            level.setBlock(mid, seal(h.aspect, BlightSealBlock.Kind.DOWN), 3);
            for (int y = 1; y <= 3; y++) if (!level.getBlockState(mid.above(y)).isAir()) level.setBlock(mid.above(y), Blocks.CAVE_AIR.defaultBlockState(), 2);
            Holds.frame(level, mid, h.aspect.ordinal());
            t.down = mid;
        }
        // Sealed (step 5): no exit opens below either, only the way on and back.
        Breaches.Region r = Breaches.of(level.getServer()).region(h.annex);
        if (r == null || !r.has(com.jams.relicforge.core.blight.annex.KeyRisk.SEALED)) {
            BlockPos exit = mid.offset(-6, 0, 0);
            level.setBlock(exit, seal(h.aspect, BlightSealBlock.Kind.EXIT), 3);
            for (int y = 1; y <= 3; y++) if (!level.getBlockState(exit.above(y)).isAir()) level.setBlock(exit.above(y), Blocks.CAVE_AIR.defaultBlockState(), 2);
            Holds.frame(level, exit, h.aspect.ordinal());
        }
        level.playSound(null, mid, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 3f, 0.6f);
        // P4: the seals and the beacon tell it; those near get a title-only banner, not a chat line explaining the seals.
        Component msg = Component.translatable("annex.relicforge.underbelly_hall_falls");
        for (ServerPlayer p : level.players()) if (p.blockPosition().closerThan(t.origin, 160)) com.jams.relicforge.juice.Juice.banner(p, msg, null, 0x6FE0D8, "banner");
    }

    // --- who is down there ----------------------------------------------------------------------------------------

    /** The region whose Underbelly {@code e} is in (a floor, or a stretch's Crucible), or -1. */
    public static int cellAt(MinecraftServer server, Entity e) {
        if (!e.level().dimension().equals(ModDimensions.POCKET)) return -1;
        for (Holds.Hold h : Holds.of(server).holds()) {
            if (h.annex < 0) continue;
            for (Holds.Floor f : h.floors) {
                if (f.origin == null) continue;
                if (Math.abs(e.getX() - f.origin.getX()) <= Holds.CELL / 2.0 && Math.abs(e.getZ() - f.origin.getZ()) <= Holds.CELL / 2.0) return h.annex;
            }
            if (h.crucible >= 0 && Crucibles.holds(server, h.crucible, e)) return h.annex;
        }
        return -1;
    }

    /** Whether anyone is down in region {@code cell}'s Underbelly (it keeps the region open). */
    public static boolean anyone(MinecraftServer server, int cell) {
        ServerLevel pocket = server.getLevel(ModDimensions.POCKET);
        if (pocket == null) return false;
        for (ServerPlayer p : pocket.players()) if (cellAt(server, p) == cell) return true;
        return false;
    }

    /** The deepest stretch region {@code cell} has, for the debug command. */
    public static String describe(MinecraftServer server, int cell) {
        StringBuilder sb = new StringBuilder();
        for (Holds.Hold h : Holds.of(server).holds()) {
            if (h.annex != cell) continue;
            sb.append("\n  stretch ").append(h.stretch).append(" (floors ").append(UnderbellyPlan.floor(h.stretch, 0)).append("-")
                    .append(UnderbellyPlan.floor(h.stretch, UnderbellyPlan.STRETCH - 1)).append(", ").append(h.aspect.id()).append("): ")
                    .append(Holds.describe(h).replace("\n", "\n    "));
        }
        return sb.length() == 0 ? "No Underbelly yet." : sb.toString();
    }

    /** Debug: takes {@code p} to floor {@code n} of the Underbelly of the region they're in (growing it if need be). */
    public static boolean visit(ServerPlayer p, Breaches.Region r, int n) {
        int k = UnderbellyPlan.stretch(n), i = n - UnderbellyPlan.floor(k, 0);
        BlockPos mouth = BlockPos.containing(r.landing());
        int[] c = AnnexRegions.centre(r.cell);
        for (AnnexPlan.Site s : r.plan().sites())
            if (s.kind() == AnnexPlan.SiteKind.SIPHON_HEAD) mouth = com.jams.relicforge.blight.annex.AnnexSites.mouth(c, s);
        Holds.Hold h = stretch(p.server, r, k, mouth);
        return Holds.visit(p, h, i);
    }

    /** Its region has closed: its Underbelly goes too (anyone still down is sent home, its Crucibles abandoned). */
    public static void close(MinecraftServer server, int cell) {
        Holds hs = Holds.of(server);
        for (Holds.Hold h : List.copyOf(hs.holds())) {
            if (h.annex != cell) continue;
            for (ServerPlayer p : Holds.below(server, h)) DimensionTravel.returnHome(p);
            if (h.crucible >= 0) {
                Crucibles.Crucible c = Crucibles.of(server).byId(h.crucible);
                ServerLevel pocket = c == null || c.dim == null ? null : server.getLevel(c.dim);
                if (pocket != null) for (ServerPlayer p : Crucibles.inside(pocket, c)) DimensionTravel.returnHome(p);
            }
            if (h.crucible >= 0) Crucibles.abandon(server, h.crucible, Level.OVERWORLD, server.overworld().getSharedSpawnPos());
            hs.remove(h);
        }
    }
}
