package com.jams.relicforge.backrooms;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.entity.MimicFacsimile;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashSet;
import java.util.Set;

/**
 * Backrooms audit C (BR5 A): each floor's Facsimiles hunt their own way, learned by being caught, never told.
 * <ul>
 * <li>Lobby: some come as mimics, sat as a door, a stretch of wall, a pillar or a chair (BackroomsEvents.one).</li>
 * <li>Library: they come for whoever is loud (LibraryNoise's meter).</li>
 * <li>Hotel: they wait in a guest room till someone passes, then open its door and come out.</li>
 * <li>Pool Rooms: they lie on the bottom of still water and lunge at whoever wades too close.</li>
 * <li>Mall: they move only unseen, like the mannequins (the "unseen" quirk, BackroomsEvents.one).</li>
 * <li>Parkade: they stand still in any light and stalk through the dark between the lamps.</li>
 * <li>Boiler Rooms: they hang among the wrapped forms, still, till someone comes near.</li>
 * <li>School: nothing moves between bells; when the bell rings, everything does.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class FloorHunts {
    private FloorHunts() {}

    /** Tags on a Facsimile made to wait (Hotel, Boiler Rooms) or lurk under water (Pool Rooms) until someone is near. */
    public static final String WAIT = "relicforge_floor_wait", LURK = "relicforge_floor_lurk";

    static final int EVERY = 10;
    /** The School's bell: every 45 s, and everything moves for the 8 s it rings. */
    static final int BELL_EVERY = 900, BELL_RINGS = 160;
    /** How near someone must come to a waiting one (Hotel, Boiler Rooms) or a lurking one (Pool Rooms). */
    static final double WAKE = 6, LUNGE = 5;
    /** The Library: a meter this loud draws them. */
    static final double LOUD = 0.5;
    /** The Parkade: block light at or over this holds them still. */
    static final int LIT = 9;

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level) || !Backrooms.inside(level)) return;
        if (level.players().isEmpty()) return;
        long now = level.getGameTime();
        BackroomsLevels.Def def = BackroomsLevels.of(level);
        if (def == null) return;
        String id = def.id();
        if ("school".equals(id) && now % BELL_EVERY == BELL_EVERY - BELL_RINGS) bell(level);
        if (now % EVERY != 0) return;
        boolean ringing = now % BELL_EVERY >= BELL_EVERY - BELL_RINGS;
        Set<Facsimile> seen = new HashSet<>();
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator()) continue;
            for (Facsimile f : level.getEntitiesOfClass(Facsimile.class, new AABB(p.blockPosition()).inflate(64))) {
                if (!seen.add(f) || !f.isAlive() || f.isThrall() || f.isMinion() || f.isMutant() || f instanceof MimicFacsimile) continue;
                tick(level, id, f, ringing);
            }
        }
    }

    private static void tick(ServerLevel level, String id, Facsimile f, boolean ringing) {
        var tags = f.getTags();
        if (tags.contains(WAIT) || tags.contains(LURK)) {
            boolean lurk = tags.contains(LURK);
            ServerPlayer near = nearest(level, f, lurk ? LUNGE : WAKE);
            if (near == null && f.getLastHurtByMob() == null) {
                f.pin(EVERY + 2);
                return;
            }
            f.removeTag(WAIT);
            f.removeTag(LURK);
            if (near != null) f.setTarget(near);
            if ("hotel".equals(id)) openDoorBy(level, f);
            if (lurk && near != null) {
                Vec3 to = near.position().subtract(f.position());
                Vec3 flat = new Vec3(to.x, 0, to.z);
                if (flat.lengthSqr() > 1e-4) f.setDeltaMovement(flat.normalize().scale(0.9).add(0, 0.45, 0));
                f.hasImpulse = true;
                level.playSound(null, f.getX(), f.getY(), f.getZ(), SoundEvents.PLAYER_SPLASH_HIGH_SPEED, SoundSource.HOSTILE, 1.2f, 0.7f);
            }
            return;
        }
        switch (id) {
            case "school" -> {
                if (!ringing) f.pin(EVERY + 2);
            }
            case "parkade" -> {
                BlockPos at = BlockPos.containing(f.getX(), f.getEyeY(), f.getZ());
                if (level.getBrightness(LightLayer.BLOCK, at) >= LIT) f.pin(EVERY + 2);
            }
            case "library" -> {
                if (f.getTarget() != null) return;
                ServerPlayer loud = null;
                double most = LOUD;
                for (ServerPlayer p : level.players()) {
                    if (p.isSpectator() || p.isCreative() || p.distanceToSqr(f) > 64 * 64) continue;
                    double m = LibraryNoise.meter(p);
                    if (m >= most) {
                        most = m;
                        loud = p;
                    }
                }
                if (loud != null) f.setTarget(loud);
            }
            default -> {}
        }
    }

    private static ServerPlayer nearest(ServerLevel level, Facsimile f, double within) {
        ServerPlayer best = null;
        double d = within * within;
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || p.isCreative()) continue;
            double q = p.distanceToSqr(f);
            if (q <= d) {
                d = q;
                best = p;
            }
        }
        return best;
    }

    /** The nearest shut guest door within 4 blocks swings open. */
    private static void openDoorBy(ServerLevel level, Facsimile f) {
        BlockPos c = f.blockPosition();
        BlockPos best = null;
        double d = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-4, -1, -4), c.offset(4, 1, 4))) {
            BlockState s = level.getBlockState(p);
            if (!(s.getBlock() instanceof GuestDoorBlock) || s.getValue(DoorBlock.OPEN)) continue;
            double q = p.distSqr(c);
            if (q < d) {
                d = q;
                best = p.immutable();
            }
        }
        if (best == null) return;
        BlockState s = level.getBlockState(best);
        ((DoorBlock) s.getBlock()).setOpen(f, level, s, best, true);
    }

    /** The School's bell rings for everyone on the floor, from somewhere down the corridor. */
    private static void bell(ServerLevel level) {
        for (ServerPlayer p : level.players()) {
            double a = level.getRandom().nextDouble() * Math.PI * 2;
            double x = p.getX() + Math.cos(a) * 12, z = p.getZ() + Math.sin(a) * 12;
            p.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(
                    net.minecraft.core.Holder.direct(SoundEvents.BELL_BLOCK), SoundSource.AMBIENT, x, p.getY() + 2, z, 2.0f, 1.4f,
                    level.getRandom().nextLong()));
        }
    }
}
