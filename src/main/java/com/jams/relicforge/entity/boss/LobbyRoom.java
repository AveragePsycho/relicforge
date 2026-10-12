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
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * The Custodian's room moves in the Unfinished Room (rf279, design 3.1): Rearrange (its signature), Lights Out, Damp,
 * Hum and Noclip. Moved out of DepartmentHead in rf281 so each level keeps its own.
 */
public final class LobbyRoom implements RoomMoves {
    private static final DustParticleOptions HUM = new DustParticleOptions(new Vector3f(0.95f, 0.9f, 0.55f), 1.4f);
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
        switch (move) {
            case BossSheet.Moves.REARRANGE -> sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.BEACON_AMBIENT, SoundSource.HOSTILE, 2.0f, 1.06f);
            case BossSheet.Moves.LIGHTS_OUT -> sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.REDSTONE_TORCH_BURNOUT, SoundSource.HOSTILE, 1.5f, 0.7f);
            case BossSheet.Moves.DAMP -> sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.POINTED_DRIPSTONE_DRIP_WATER, SoundSource.HOSTILE, 2.0f, 0.6f);
            case BossSheet.Moves.HUM -> sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 2.0f, 0.5f);
            case BossSheet.Moves.NOCLIP -> sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.ENDERMAN_AMBIENT, SoundSource.HOSTILE, 1.5f, 0.4f);
            default -> {}
        }
    }

    /** The tell, every tick until it lands. */
    @Override
    public void tell(DepartmentHead h, ServerLevel sl, String move) {
        switch (move) {
            case BossSheet.Moves.REARRANGE -> {
                if (h.arena() != null && h.tickCount % 4 == 0) {
                    BlockState paper = com.jams.relicforge.registry.ModBlocks.BACKROOMS_WALLPAPER.get().defaultBlockState();
                    for (int i = 0; i < 6; i++) {
                        double x = h.arena()[0] + h.getRandom().nextDouble() * (h.arena()[3] - h.arena()[0] + 1);
                        double z = h.arena()[2] + h.getRandom().nextDouble() * (h.arena()[5] - h.arena()[2] + 1);
                        sl.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, paper), x, h.arena()[1] + 1.05, z, 3, 0.3, 0, 0.3, 0);
                    }
                }
            }
            case BossSheet.Moves.LIGHTS_OUT -> {
                if (h.tickCount % 5 == 0) sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, h.getX(), h.getY(0.9), h.getZ(), 6, h.getBbWidth() * 0.4, 0.2, h.getBbWidth() * 0.4, 0.05);
            }
            case BossSheet.Moves.DAMP -> {
                if (h.tickCount % 3 == 0) sl.sendParticles(ParticleTypes.DRIPPING_WATER, h.getX(), h.getY(0.7), h.getZ(), 4, h.getBbWidth() * 0.5, 0.4, h.getBbWidth() * 0.5, 0);
            }
            case BossSheet.Moves.HUM -> {
                if (h.tickCount % 2 == 0) sl.sendParticles(HUM, h.getX(), h.getY(0.6), h.getZ(), 4, h.getBbWidth() * 0.6, h.getBbHeight() * 0.3, h.getBbWidth() * 0.6, 0);
            }
            case BossSheet.Moves.NOCLIP -> {
                if (h.tickCount % 2 == 0) sl.sendParticles(ParticleTypes.PORTAL, h.getX(), h.getY(0.5), h.getZ(), 8, h.getBbWidth() * 0.4, h.getBbHeight() * 0.4, h.getBbWidth() * 0.4, 0.2);
            }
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
     * Walls slide up out of the floor along a few lines across the room, cutting it into corridors for a while,
     * each with a gap somewhere; never through anyone standing in the way.
     */
    private static void rearrange(DepartmentHead h, ServerLevel sl, LivingEntity target) {
        int[] a = h.arena();
        if (a == null) return;
        LentBlocks lent = LentBlocks.get(sl);
        PlacedBlocks placed = PlacedBlocks.get(sl);
        long due = sl.getGameTime() + WALL_TICKS;
        WallpaperBlock paper = com.jams.relicforge.registry.ModBlocks.BACKROOMS_WALLPAPER.get();
        int lines = 2 + h.stage();
        int y0 = a[1] + 1, y1 = Math.min(a[4] - 1, a[1] + WALL_HEIGHT);
        // One line always falls between it and its target, so the room splits where it matters.
        for (int i = 0; i < lines; i++) {
            boolean alongX = h.getRandom().nextBoolean();
            int lo = alongX ? a[2] + 2 : a[0] + 2, hi = alongX ? a[5] - 2 : a[3] - 2;
            if (hi <= lo) continue;
            int at;
            if (i == 0) {
                double mid = alongX ? (h.getZ() + target.getZ()) / 2 : (h.getX() + target.getX()) / 2;
                at = Math.max(lo, Math.min(hi, (int) Math.floor(mid)));
            } else {
                at = lo + h.getRandom().nextInt(hi - lo + 1);
            }
            int from = alongX ? a[0] : a[2], to = alongX ? a[3] : a[5];
            int gap = from + 2 + h.getRandom().nextInt(Math.max(1, to - from - 4));
            BlockState wall = paper.defaultBlockState().setValue(WallpaperBlock.AXIS, alongX ? Direction.Axis.X : Direction.Axis.Z);
            for (int u = from; u <= to; u++) {
                if (u == gap || u == gap + 1) continue;
                int x = alongX ? u : at, z = alongX ? at : u;
                AABB column = new AABB(x, y0, z, x + 1, y1 + 1, z + 1);
                if (!sl.getEntitiesOfClass(LivingEntity.class, column).isEmpty()) continue;
                for (int y = y0; y <= y1; y++) {
                    BlockPos p = new BlockPos(x, y, z);
                    if (!sl.getBlockState(p).isAir() || placed.placed(p)) break;
                    lent.lendQuietly(sl, p, wall, due + h.getRandom().nextInt(10));
                }
                sl.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, wall), x + 0.5, y0 + 0.1, z + 0.5, 4, 0.3, 0, 0.3, 0);
            }
        }
        sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.PISTON_EXTEND, SoundSource.HOSTILE, 2.0f, 0.5f);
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
        sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.BEACON_DEACTIVATE, SoundSource.HOSTILE, 2.5f, 0.5f);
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
                    if (h.getRandom().nextInt(3) == 0) sl.sendParticles(ParticleTypes.SPLASH, p.getX() + 0.5, p.getY() + 1.05, p.getZ() + 0.5, 2, 0.3, 0, 0.3, 0);
                    break;
                }
            }
        sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.BUCKET_EMPTY, SoundSource.HOSTILE, 2.0f, 0.5f);
    }

    /** A pulse of the hum: sick and weak, out to ten blocks. */
    private static void hum(DepartmentHead h, ServerLevel sl) {
        double r = HUM_RADIUS * h.rangeScale() * 0.75;
        for (Player p : sl.getEntitiesOfClass(Player.class, h.getBoundingBox().inflate(r))) {
            if (p.isCreative() || p.isSpectator() || p.distanceTo(h) > r) continue;
            p.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 120, 0), h);
            p.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 120, 0), h);
        }
        for (int i = 0; i < 24; i++) {
            double ang = i * Math.PI * 2 / 24;
            sl.sendParticles(HUM, h.getX() + Math.cos(ang) * r * 0.6, h.getY(0.4), h.getZ() + Math.sin(ang) * r * 0.6, 2, 0.2, 0.2, 0.2, 0);
        }
        sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 2.5f, 0.5f);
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
            sl.playSound(null, at.x, at.y, at.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 1.5f, 0.5f);
            return;
        }
    }

}
