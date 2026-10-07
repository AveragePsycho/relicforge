package com.jams.relicforge.rank;

import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.PayloadApplier;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.network.VfxPacket;
import com.jams.relicforge.rite.RiteHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * The Fault line in play (rf125, core.rite.FaultLineRite): the crack runs out from your feet along your aim,
 * a column a tick, taking the ground out to the rite's depth (Earthworks: claims and protections hold). After
 * its seconds it grinds shut from the far end back: whatever is still in it takes the crush and is shoved
 * up onto the surface, and the ground goes back exactly as it was. A relic with permanent_terrain leaves it open.
 */
public final class FaultLine {
    private FaultLine() {}

    /** The first column, this far ahead of the caster's feet. */
    static final double LEAD = 1.5;

    record Column(Vec3 top, List<Earthworks.Taken> taken) {}

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (!ctx.echo() && ctx.depth() == 0) open(ctx.withIntensity(1.0), rite);
            return Targeting.Hit.none();
        }
    };

    static void open(CastContext ctx, Rite rite) {
        ServerLevel level = ctx.level();
        LivingEntity caster = ctx.caster();
        Vec3 look = caster.getLookAngle();
        Vec3 dir = new Vec3(look.x, 0, look.z);
        dir = dir.lengthSqr() < 1e-4 ? Vec3.directionFromRotation(0, caster.getYRot()) : dir.normalize();
        Vec3 side = new Vec3(-dir.z, 0, dir.x);
        int length = rite.integer("length", 12), width = rite.integer("width", 2), depth = rite.integer("depth", 4);
        int ticks = (int) Math.round(rite.num("seconds", 4) * 20);
        boolean keep = Earthworks.keeps(ctx);
        List<Column> columns = new ArrayList<>();
        Vec3 feet = caster.position();
        if (!(caster instanceof ServerPlayer) || ctx.player() == null || !ctx.player().mayBuild()) {
            if (caster instanceof ServerPlayer p) p.displayClientMessage(Component.translatable("message.relicforge.fault_line.cannot")
                    .withStyle(ChatFormatting.GRAY), true);
            return;
        }
        RelicSounds.play(level, feet.x, feet.y, feet.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 1.2f, 0.4f);
        for (int k = 0; k < length; k++) {
            int step = k;
            Vec3 dirF = dir;
            RelicScheduler.later(1 + k, () -> {
                Vec3 mid = feet.add(dirF.scale(LEAD + step));
                List<BlockPos> cells = new ArrayList<>();
                Vec3 top = null;
                for (int w = 0; w < width; w++) {
                    Vec3 at = mid.add(side.scale(w - (width - 1) / 2.0));
                    BlockPos surface = surface(level, BlockPos.containing(at.x, feet.y, at.z));
                    if (surface == null) continue;
                    if (top == null) top = Vec3.atCenterOf(surface).add(0, 0.5, 0);
                    for (int d = 0; d < depth; d++) cells.add(surface.below(d));
                }
                if (top == null) return;
                Visuals.send(level, VfxPacket.Kind.FAULT, ctx.genome(), top, dirF, width, depth);
                List<Earthworks.Taken> taken = Earthworks.take(ctx, cells);
                columns.add(new Column(top, taken));
                if (step % 3 == 0) RelicSounds.play(level, top.x, top.y, top.z, SoundEvents.GRAVEL_BREAK, SoundSource.PLAYERS, 1.4f, 0.5f);
                // Whatever stood on it drops.
                for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(top, top).inflate(width * 0.6, 1.5, width * 0.6),
                        e -> e != caster)) {
                    e.setDeltaMovement(e.getDeltaMovement().multiply(0.3, 1, 0.3).add(0, -0.4, 0));
                    e.hurtMarked = true;
                }
            });
        }
        if (keep) return;
        RelicScheduler.later(1 + length + ticks, () -> shut(ctx, rite, columns, width, depth));
    }

    /** It grinds shut from the far end back. */
    private static void shut(CastContext ctx, Rite rite, List<Column> columns, int width, int depth) {
        ServerLevel level = ctx.level();
        double crush = rite.num("crush", 1.5);
        for (int i = columns.size() - 1, n = 0; i >= 0; i--, n++) {
            Column col = columns.get(i);
            RelicScheduler.later(n, () -> {
                AABB box = new AABB(col.top(), col.top()).inflate(width * 0.6, 0, width * 0.6).expandTowards(0, -depth - 0.5, 0);
                for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box)) {
                    if (e != ctx.caster() && Targeting.isValidTarget(ctx, e)) PayloadApplier.applyTo(ctx.withIntensity(crush), e);
                    if (e.isAlive()) {
                        e.teleportTo(e.getX(), col.top().y + 0.1, e.getZ());
                        e.setDeltaMovement(0, 0.5, 0);
                        e.hurtMarked = true;
                    }
                }
                Earthworks.restore(level, col.taken());
                Visuals.send(level, VfxPacket.Kind.FAULT, ctx.genome(), col.top(), Vec3.ZERO, width, -depth);
            });
        }
        if (!columns.isEmpty()) {
            Vec3 mid = columns.get(columns.size() / 2).top();
            RelicSounds.play(level, mid.x, mid.y, mid.z, SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 1.5f, 0.4f);
            RelicSounds.play(level, mid.x, mid.y, mid.z, SoundEvents.GRINDSTONE_USE, SoundSource.PLAYERS, 1.5f, 0.5f);
        }
    }

    /** The top solid block of the column near {@code from}'s height (three up or down), or null. */
    static BlockPos surface(ServerLevel level, BlockPos from) {
        for (int dy = 3; dy >= -3; dy--) {
            BlockPos p = from.above(dy - 1);
            if (!level.getBlockState(p).isAir() && level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()) return p;
        }
        return null;
    }
}
