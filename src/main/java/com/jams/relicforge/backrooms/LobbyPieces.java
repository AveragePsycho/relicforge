package com.jams.relicforge.backrooms;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.backrooms.BackroomsLayout;
import com.jams.relicforge.core.backrooms.Epochs;
import com.jams.relicforge.core.backrooms.Piece;
import com.jams.relicforge.core.backrooms.pieces.CopyRoom;
import com.jams.relicforge.core.backrooms.pieces.Shaft;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Backrooms audit F: what the Lobby's new set pieces do beyond their blocks.
 * <ul>
 * <li>Copy Room: the first time someone walks into one (each time it shuffles back), now and then a copier starts up
 * after a while and something wearing their face climbs out of it. No line: the copiers are the tell.</li>
 * <li>Shaft: the air in the well is thick, so whoever drops in sinks slowly and can steer onto a ledge or a landing
 * (hidden slow falling, renewed while they're over the well).</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class LobbyPieces {
    private LobbyPieces() {}

    static final int EVERY = 10;
    /** The share of first visits to a Copy Room that get copied, and the wait (ticks) before the copier starts. */
    static final double COPIED = 0.45;
    static final int WAIT_MIN = 60, WAIT_MAX = 200;

    /** Copy Rooms (by floor, corner and epoch) each player has walked into: when their copy is due (0 once done or spared). */
    private static final Map<Long, Map<UUID, Long>> VISITS = new HashMap<>();

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level) || !Backrooms.lobby(level)) return;
        long now = level.getGameTime();
        if (now % EVERY != 0 || level.players().isEmpty()) return;
        BackroomsLayout layout = Backrooms.layout();
        if (layout == null) return;
        Epochs epochs = BackroomsLevels.epochs(BackroomsLevels.LOBBY.id());
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator()) continue;
            int floor = BackroomsLayout.floorOf(p.getBlockY());
            if (floor < 0 || floor >= BackroomsLayout.FLOORS) continue;
            BackroomsLayout.Placed pl = layout.sampler(floor, epochs).pieceAt(p.getBlockX(), p.getBlockZ());
            if (pl == null) continue;
            Piece.Ctx c = pl.ctx();
            int u = p.getBlockX() - c.ix0, v = p.getBlockZ() - c.iz0;
            if (pl.piece() instanceof Shaft) {
                if (Shaft.well(c, u, v) && !p.onGround() && !p.getAbilities().flying)
                    p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, EVERY + 20, 0, false, false, false));
            } else if (pl.piece() instanceof CopyRoom) {
                copyRoom(level, layout, epochs, pl, p, now);
            }
        }
        if (now % 6000 == 0 && VISITS.size() > 512) VISITS.clear();
    }

    private static void copyRoom(ServerLevel level, BackroomsLayout layout, Epochs epochs, BackroomsLayout.Placed pl, ServerPlayer p, long now) {
        Piece.Ctx c = pl.ctx();
        int rx = layout.regionOf(c.ix0), rz = layout.regionOf(c.iz0);
        long key = (((long) pl.floor() * 31 + c.ix0) * 1_000_003L + c.iz0) * 1_000_033L + epochs.epoch(rx, rz);
        Map<UUID, Long> seen = VISITS.computeIfAbsent(key, k -> new HashMap<>());
        Long due = seen.get(p.getUUID());
        if (due == null) {
            boolean copy = level.getDifficulty() != Difficulty.PEACEFUL && !p.isCreative() && level.getRandom().nextDouble() < COPIED;
            seen.put(p.getUUID(), copy ? now + WAIT_MIN + level.getRandom().nextInt(WAIT_MAX - WAIT_MIN) : 0L);
            return;
        }
        if (due == 0 || now < due) return;
        if (print(level, c, p)) seen.put(p.getUUID(), 0L);
        else seen.put(p.getUUID(), now + 40);   // no copier out of sight just now: try again in a moment
    }

    /** A copier away from {@code p} starts up and something wearing their face climbs out in front of it. */
    private static boolean print(ServerLevel level, Piece.Ctx c, ServerPlayer p) {
        List<BlockPos> fronts = new ArrayList<>();
        int y = c.base(0) + 1;
        for (int v = 0; v < c.depth; v++) {
            for (int u = 0; u < c.width; u++) {
                if (!CopyRoom.copier(c, u, v)) continue;
                int dv = CopyRoom.facesNorth(c, v) ? -1 : 1;
                BlockPos front = new BlockPos(c.ix0 + u, y, c.iz0 + v + dv);
                if (front.distSqr(p.blockPosition()) >= 25) fronts.add(front);
            }
        }
        if (fronts.isEmpty()) return false;
        java.util.Collections.shuffle(fronts, new java.util.Random(level.getRandom().nextLong()));
        for (int i = 0; i < Math.min(8, fronts.size()); i++) {
            BlockPos at = fronts.get(i);
            Vec3 mid = Vec3.atCenterOf(at.above());
            boolean seen = level.clip(new ClipContext(p.getEyePosition(), mid, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, p))
                    .getType() == HitResult.Type.MISS && p.getViewVector(1).dot(mid.subtract(p.getEyePosition()).normalize()) > 0.5;
            if (seen && i < 6) continue;   // rather not in plain view
            Facsimile f = ModEntities.FACSIMILE.get().create(level);
            if (f == null) return false;
            f.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360, 0);
            OvertimeClock.prepare(f, p, OvertimeClock.shift(p));
            f.finalizeSpawn(level, level.getCurrentDifficultyAt(at), MobSpawnType.EVENT, null, null);
            f.wearFace(p);
            if (!level.noCollision(f)) {
                f.discard();
                continue;
            }
            level.addFreshEntityWithPassengers(f);
            f.setTarget(p);
            // The copier runs: a hum, the carriage, a page out, then the thing that came with it.
            level.playSound(null, at, SoundEvents.BEACON_AMBIENT, SoundSource.BLOCKS, 0.8f, 1.9f);
            level.playSound(null, at, SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 0.6f, 0.6f);
            level.playSound(null, at, SoundEvents.BOOK_PAGE_TURN, SoundSource.BLOCKS, 1.0f, 0.8f);
            SceneFx.play(level, SceneVerb.PUFF, SceneLook.PAPER, new Vec3(at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5), 0.6f, 10); // was WHITE_ASH
            return true;
        }
        return false;
    }
}
