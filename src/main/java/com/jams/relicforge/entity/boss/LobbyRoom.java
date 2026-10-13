package com.jams.relicforge.entity.boss;

import com.jams.relicforge.backrooms.BackroomsCarpetBlock;
import com.jams.relicforge.backrooms.CeilingTileBlock;
import com.jams.relicforge.backrooms.CubiclePartitionBlock;
import com.jams.relicforge.backrooms.FluorescentPanelBlock;
import com.jams.relicforge.backrooms.OfficeDeskBlock;
import com.jams.relicforge.backrooms.OfficeFurnitureBlock;
import com.jams.relicforge.backrooms.WallpaperBlock;
import com.jams.relicforge.core.backrooms.boss.BossSheet;
import com.jams.relicforge.effect.LentBlocks;
import com.jams.relicforge.entity.DepartmentHead;
import com.jams.relicforge.realm.PlacedBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The Custodian's room moves in the Unfinished Room (rf279, design 3.1): Rearrange (its signature), Lights Out, Damp,
 * Hum and Noclip. Moved out of DepartmentHead in rf282 so each level keeps its own.
 */
public final class LobbyRoom implements RoomMoves {
    private static final DustParticleOptions HUM = new DustParticleOptions(new Vector3f(0.95f, 0.9f, 0.55f), 1.4f);
    /** Its tells' colours (polish 11): the panels' light, wallpaper, damp, the gap it steps through. */
    private static final int LIGHT = 0xF2E68C, PAPER = 0xE8C77A, WATER = 0x7FB8E0, VOID = 0xB070F0;
    /** Rearrange's walls, chosen as its tell starts (server side; a lost one is chosen again as it lands). */
    private static final Map<DepartmentHead, List<int[]>> LINES = new WeakHashMap<>();
    /** Rearrange: walls this tall stand this long; Lights Out and Damp last this long. */
    static final int WALL_HEIGHT = 4, WALL_TICKS = 160, DARK_TICKS = 120, DAMP_TICKS = 200, DAMP_RADIUS = 5;
    static final double HUM_RADIUS = 10;

    /** What a part is made of, in the room. */
    @Override
    public boolean madeOf(String part, BlockState s) {
        Block b = s.getBlock();
        return switch (BossSheet.id(part)) {
            case "troffer_carapace" -> b instanceof FluorescentPanelBlock || b instanceof CeilingTileBlock;
            case "cubicle_pauldron" -> b instanceof CubiclePartitionBlock;
            case "ceiling_cables" -> b instanceof CeilingTileBlock;
            case "carpet_mantle" -> b instanceof OfficeDeskBlock || b instanceof OfficeFurnitureBlock;
            case "crt_head" -> b instanceof OfficeFurnitureBlock;
            default -> b instanceof FluorescentPanelBlock;
        };
    }

    @Override
    public void startTell(DepartmentHead h, ServerLevel sl, String move) {
        int ticks = tellTicks(move);
        switch (move) {
            case BossSheet.Moves.REARRANGE -> {
                // The walls are chosen now and drawn where they'll come up: time to get to a gap.
                List<int[]> lines = plan(h, h.getTarget());
                LINES.put(h, lines);
                int[] a = h.arena();
                int slot = 10;
                if (a != null) {
                    double height = Math.min(a[4] - 1, a[1] + WALL_HEIGHT) - a[1];
                    for (int[] l : lines) {
                        boolean alongX = l[0] == 1;
                        // Two runs: either side of the gap.
                        for (int[] run : new int[][] {{l[2], l[4] - 1}, {l[4] + 2, l[3]}}) {
                            if (run[1] < run[0]) continue;
                            Vec3 from = alongX ? new Vec3(run[0], a[1] + 1, l[1] + 0.5) : new Vec3(l[1] + 0.5, a[1] + 1, run[0]);
                            Vec3 to = alongX ? new Vec3(run[1] + 1, a[1] + 1, l[1] + 0.5) : new Vec3(l[1] + 0.5, a[1] + 1, run[1] + 1);
                            Tells.wall(h, slot++, from, to, height, PAPER, ticks);
                        }
                    }
                }
                Tells.cue(h, "lobby.rearrange");
            }
            case BossSheet.Moves.LIGHTS_OUT -> {
                Tells.aura(h, Tells.MAIN, h.getBbWidth() * 1.4, LIGHT, ticks);
                Tells.cue(h, "lobby.lights_out");
            }
            case BossSheet.Moves.DAMP -> {
                Tells.ringOn(h, Tells.MAIN, h, Double.NaN, DAMP_RADIUS + h.stage(), WATER, ticks);
                Tells.cue(h, "lobby.damp");
            }
            case BossSheet.Moves.HUM -> {
                Tells.ringOn(h, Tells.MAIN, h, Double.NaN, HUM_RADIUS * h.rangeScale() * 0.75, LIGHT, ticks);
                Tells.aura(h, Tells.SECOND, h.getBbWidth(), LIGHT, ticks);
                Tells.cue(h, "lobby.hum");
            }
            case BossSheet.Moves.NOCLIP -> {
                Tells.aura(h, Tells.MAIN, h.getBbWidth() * 1.2, VOID, ticks);
                LivingEntity t = h.getTarget();
                if (t != null) Tells.mark(h, t, Tells.CHALK, VOID, ticks);
                Tells.cue(h, "lobby.noclip");
            }
            default -> {}
        }
    }

    /** The tell, every tick until it lands: a little dust and spark round it (the warning itself is the shapes). */
    @Override
    public void tell(DepartmentHead h, ServerLevel sl, String move) {
        if (h.tickCount % 6 != 0) return;
        switch (move) {
            case BossSheet.Moves.LIGHTS_OUT -> sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, h.getX(), h.getY(0.9), h.getZ(), 6, h.getBbWidth() * 0.4, 0.2, h.getBbWidth() * 0.4, 0.05);
            case BossSheet.Moves.DAMP -> sl.sendParticles(ParticleTypes.DRIPPING_WATER, h.getX(), h.getY(0.7), h.getZ(), 6, h.getBbWidth() * 0.5, 0.4, h.getBbWidth() * 0.5, 0);
            case BossSheet.Moves.HUM -> sl.sendParticles(HUM, h.getX(), h.getY(0.6), h.getZ(), 6, h.getBbWidth() * 0.6, h.getBbHeight() * 0.3, h.getBbWidth() * 0.6, 0);
            case BossSheet.Moves.NOCLIP -> sl.sendParticles(ParticleTypes.PORTAL, h.getX(), h.getY(0.5), h.getZ(), 12, h.getBbWidth() * 0.4, h.getBbHeight() * 0.4, h.getBbWidth() * 0.4, 0.2);
            default -> {}
        }
    }

    @Override
    public void land(DepartmentHead h, ServerLevel sl, String move, LivingEntity target) {
        switch (move) {
            case BossSheet.Moves.REARRANGE -> rearrange(h, sl, target);
            case BossSheet.Moves.LIGHTS_OUT -> lightsOut(h, sl);
            case BossSheet.Moves.DAMP -> damp(h, sl);
            case BossSheet.Moves.HUM -> hum(h, sl);
            case BossSheet.Moves.NOCLIP -> noclip(h, sl, target);
            default -> {}
        }
    }

    /**
     * Where Rearrange's walls will come up (chosen as its tell starts, so the tell can show them): 2 lines (one more
     * each stage) across the room, each {alongX 1/0, at, from, to, gap}; one always falls between it and its target, so
     * the room splits where it matters.
     */
    private static List<int[]> plan(DepartmentHead h, LivingEntity target) {
        int[] a = h.arena();
        List<int[]> out = new ArrayList<>();
        if (a == null) return out;
        int lines = 2 + h.stage();
        for (int i = 0; i < lines; i++) {
            boolean alongX = h.getRandom().nextBoolean();
            int lo = alongX ? a[2] + 2 : a[0] + 2, hi = alongX ? a[5] - 2 : a[3] - 2;
            if (hi <= lo) continue;
            int at;
            if (i == 0 && target != null) {
                double mid = alongX ? (h.getZ() + target.getZ()) / 2 : (h.getX() + target.getX()) / 2;
                at = Math.max(lo, Math.min(hi, (int) Math.floor(mid)));
            } else {
                at = lo + h.getRandom().nextInt(hi - lo + 1);
            }
            int from = alongX ? a[0] : a[2], to = alongX ? a[3] : a[5];
            int gap = from + 2 + h.getRandom().nextInt(Math.max(1, to - from - 4));
            out.add(new int[] {alongX ? 1 : 0, at, from, to, gap});
        }
        return out;
    }

    /**
     * Walls slide up out of the floor along the lines its tell showed, cutting the room into corridors for a while,
     * each with a gap; never through anyone standing in the way.
     */
    private static void rearrange(DepartmentHead h, ServerLevel sl, LivingEntity target) {
        int[] a = h.arena();
        List<int[]> lines = LINES.remove(h);
        if (a == null) return;
        if (lines == null) lines = plan(h, target);
        LentBlocks lent = LentBlocks.get(sl);
        PlacedBlocks placed = PlacedBlocks.get(sl);
        long due = sl.getGameTime() + WALL_TICKS;
        WallpaperBlock paper = com.jams.relicforge.registry.ModBlocks.BACKROOMS_WALLPAPER.get();
        int y0 = a[1] + 1, y1 = Math.min(a[4] - 1, a[1] + WALL_HEIGHT);
        for (int[] l : lines) {
            boolean alongX = l[0] == 1;
            int at = l[1], gap = l[4];
            BlockState wall = paper.defaultBlockState().setValue(WallpaperBlock.AXIS, alongX ? Direction.Axis.X : Direction.Axis.Z);
            for (int u = l[2]; u <= l[3]; u++) {
                if (u == gap || u == gap + 1) continue;
                int x = alongX ? u : at, z = alongX ? at : u;
                AABB column = new AABB(x, y0, z, x + 1, y1 + 1, z + 1);
                if (!sl.getEntitiesOfClass(LivingEntity.class, column).isEmpty()) continue;
                for (int y = y0; y <= y1; y++) {
                    BlockPos p = new BlockPos(x, y, z);
                    if (!sl.getBlockState(p).isAir() || placed.placed(p)) break;
                    lent.lendQuietly(sl, p, wall, due + h.getRandom().nextInt(10));
                }
                if (u % 2 == 0) sl.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, wall), x + 0.5, y0 + 0.1, z + 0.5, 6, 0.6, 0, 0.6, 0);
            }
        }
        Tells.cue(h, "lobby.rearrange_land");
    }

    /** Every light in the room goes out for a while. */
    private static void lightsOut(DepartmentHead h, ServerLevel sl) {
        int[] a = h.arena();
        if (a == null) return;
        LentBlocks lent = LentBlocks.get(sl);
        long due = sl.getGameTime() + DARK_TICKS;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int y = a[1]; y <= a[4]; y++)
            for (int x = a[0] - 1; x <= a[3] + 1; x++)
                for (int z = a[2] - 1; z <= a[5] + 1; z++) {
                    p.set(x, y, z);
                    BlockState s = sl.getBlockState(p);
                    if (!(s.getBlock() instanceof FluorescentPanelBlock) || !s.getValue(FluorescentPanelBlock.LIT) || lent.lent(p)) continue;
                    lent.lendQuietly(sl, p.immutable(), s.setValue(FluorescentPanelBlock.LIT, false).setValue(FluorescentPanelBlock.FLICKERS, false), due);
                }
        Tells.cue(h, "lobby.lights_out_land");
    }

    /** The carpet soaks through round it: it slows anything walking it, and its own steps go quiet. */
    private static void damp(DepartmentHead h, ServerLevel sl) {
        LentBlocks lent = LentBlocks.get(sl);
        long due = sl.getGameTime() + DAMP_TICKS;
        int r = DAMP_RADIUS + h.stage();
        BlockPos c = h.blockPosition();
        for (int dx = -r; dx <= r; dx++)
            for (int dz = -r; dz <= r; dz++) {
                if (dx * dx + dz * dz > r * r) continue;
                for (int dy = -2; dy <= 0; dy++) {
                    BlockPos p = c.offset(dx, dy, dz);
                    BlockState s = sl.getBlockState(p);
                    if (!(s.getBlock() instanceof BackroomsCarpetBlock) || s.getValue(BackroomsCarpetBlock.DAMP) == 2 || lent.lent(p)) continue;
                    lent.lendQuietly(sl, p, s.setValue(BackroomsCarpetBlock.DAMP, 2), due + h.getRandom().nextInt(20));
                    if (h.getRandom().nextInt(6) == 0) sl.sendParticles(ParticleTypes.SPLASH, p.getX() + 0.5, p.getY() + 1.05, p.getZ() + 0.5, 4, 0.3, 0, 0.3, 0);
                    break;
                }
            }
        Tells.impact(h, h.position(), r, WATER, 0);
        Tells.cue(h, "lobby.damp_land");
    }

    /** A pulse of the hum: sick and weak, out to ten blocks. */
    private static void hum(DepartmentHead h, ServerLevel sl) {
        double r = HUM_RADIUS * h.rangeScale() * 0.75;
        for (Player p : sl.getEntitiesOfClass(Player.class, h.getBoundingBox().inflate(r))) {
            if (p.isCreative() || p.isSpectator() || p.distanceTo(h) > r) continue;
            p.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 120, 0), h);
            p.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 120, 0), h);
        }
        sl.sendParticles(HUM, h.getX(), h.getY(0.4), h.getZ(), 40, r * 0.4, 0.3, r * 0.4, 0);
        Tells.impact(h, h.position(), r, LIGHT, 0.3);
        Tells.cue(h, "lobby.hum_land");
    }

    /** It steps through a wall and comes out behind its target, out of the way of its eyes. */
    private static void noclip(DepartmentHead h, ServerLevel sl, LivingEntity target) {
        Vec3 look = target.getLookAngle().multiply(1, 0, 1);
        if (look.lengthSqr() < 1e-4) look = new Vec3(0, 0, 1);
        look = look.normalize();
        Vec3 from = h.position();
        for (double back : new double[] {2.5, 3.5, 1.8, 4.5}) {
            Vec3 at = target.position().subtract(look.scale(back + h.getBbWidth() * 0.5));
            AABB box = h.getBoundingBox().move(at.subtract(from));
            if (!sl.noCollision(h, box)) continue;
            sl.sendParticles(ParticleTypes.PORTAL, from.x, from.y + h.getBbHeight() * 0.5, from.z, 40, h.getBbWidth() * 0.4, h.getBbHeight() * 0.4, h.getBbWidth() * 0.4, 0.4);
            h.teleportTo(at.x, at.y, at.z);
            h.setYRot((float) Math.toDegrees(Math.atan2(-look.x, look.z)));
            h.yBodyRot = h.getYRot();
            sl.sendParticles(ParticleTypes.PORTAL, at.x, at.y + h.getBbHeight() * 0.5, at.z, 40, h.getBbWidth() * 0.4, h.getBbHeight() * 0.4, h.getBbWidth() * 0.4, 0.4);
            Tells.impact(h, at, 2.5, VOID, 0.2);
            Tells.cue(sl, at, "lobby.noclip_land");
            return;
        }
    }

}
