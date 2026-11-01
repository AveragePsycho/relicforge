package com.jams.relicforge.backrooms;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.config.ServerConfig;
import com.jams.relicforge.core.backrooms.BackroomsLayout;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.dimension.DimensionTravel;
import com.jams.relicforge.dimension.ModDimensions;
import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.RegistryObject;
import net.minecraftforge.server.ServerLifecycleHooks;

import javax.annotation.Nullable;

/**
 * The Backrooms (Level 0): its dimension key, its layout, and the ways in.
 *
 * <ul>
 *   <li><b>Void</b>: each void hurt has a small chance to land you in here instead (suffocating in a
 *       wall no longer does, 2026-11-01).</li>
 *   <li><b>Dragged</b>: a Facsimile that would kill you sometimes drags you in instead, and one holding
 *       you in its grab can pull you through.</li>
 *   <li><b>Out</b>: one of the office doors that actually opens takes you back where you were (a safe
 *       spot near it); dying sends you to your respawn point as usual.</li>
 * </ul>
 * Travel and the return point go through the shared {@link DimensionTravel}.
 */
public final class Backrooms {
    private Backrooms() {}

    public static final ResourceKey<Level> LEVEL = ResourceKey.create(Registries.DIMENSION, RelicForge.id("backrooms"));

    public static final RegistryObject<Codec<? extends ChunkGenerator>> GENERATOR =
            ModDimensions.CHUNK_GENERATORS.register("backrooms", () -> BackroomsChunkGenerator.CODEC);

    /**
     * The noclip base chance (drowning deep at sea rolls a share of it into the Abyss), then per void hurt, per
     * Facsimile kill, per grab squeeze, from the server config (rf318; the defaults are 0.06, 0.1, 0.25 and 0.06).
     */
    public static double noclip() { return ServerConfig.noclipChance(); }

    public static double voidChance() { return ServerConfig.voidChance(); }

    public static double dragOnKill() { return ServerConfig.dragOnKillChance(); }

    public static double dragOnGrab() { return ServerConfig.dragOnGrabChance(); }

    /** Whether the accidental ways in (void, deep drowning, a Facsimile's drag, seepage doors) are on (server config, rf318). */
    public static boolean accidents() { return ServerConfig.backroomsEntry(); }

    public enum Cause { NOCLIP, VOID, DRAGGED, COMMAND, SEEPAGE, LOST, STITCH }

    /** Registers the generator and every level's keeper (class loading does it; this touches the classes). */
    public static void init() {
        BackroomsLevels.all();
    }

    /** Level 0's layout for the running server's world seed, or null with no server. */
    @Nullable
    public static BackroomsLayout layout() {
        return (BackroomsLayout) BackroomsLevels.plan(BackroomsLevels.LOBBY.id());
    }

    /** In any level of the Backrooms. */
    public static boolean inside(Level level) {
        return BackroomsLevels.is(level);
    }

    /** In Level 0, the Lobby. */
    public static boolean lobby(Level level) {
        return level.dimension().equals(LEVEL);
    }

    /**
     * Sends a player in. Returns false if they're already there, or the dimension is missing. Only an op's
     * command takes anyone in from another of the mod's dimensions (rf318): falling in from the Annex or the
     * pocket realm would skip their own rules on the way out (a haul, a death cache).
     */
    public static boolean drop(ServerPlayer player, Cause cause) {
        return drop(player, cause, BackroomsLevels.LOBBY);
    }

    /** {@link #drop(ServerPlayer, Cause)}, but into level {@code to} (rf335: the dome wall's doorways and leaks). */
    public static boolean drop(ServerPlayer player, Cause cause, BackroomsLevels.Def to) {
        return drop(player, cause, to, null);
    }

    /**
     * {@link #drop(ServerPlayer, Cause, BackroomsLevels.Def)} with the arrival picked by {@code salt} (null: the player's
     * own). Through a Stitch (Nether/End expansion 4.2) everyone through one tear shares its salt, so they land
     * together, and lands in a random cold region of the level (its own scatter, not near whoever is already there).
     */
    public static boolean drop(ServerPlayer player, Cause cause, BackroomsLevels.Def to, @Nullable Long arrivalSalt) {
        if (inside(player.level()) || player.isSpectator()) return false;
        if (cause != Cause.COMMAND && DimensionTravel.ours(player.level().dimension())) return false;
        if (cause == Cause.SEEPAGE && !accidents()) return false;
        if (to == BackroomsLevels.ABYSS && cause != Cause.COMMAND && !ServerConfig.abyss()) return false;
        var l = BackroomsLevels.plan(to.id());
        if (l == null || player.server.getLevel(to.key()) == null) return false;
        ServerLevel from = player.serverLevel();
        Vec3 back = safeSpot(from, player.blockPosition(), cause);
        float yaw = player.getYRot();
        long salt = arrivalSalt != null ? arrivalSalt : Seeds.combine(player.getUUID().getMostSignificantBits(), from.getGameTime());
        int[] a = l.arrival(salt, BackroomsLevels.epochs(to.id()),
                cause == Cause.STITCH ? null : BackroomsLevels.near(player.server, to, l, player, salt));
        // Polish audit P8: falling in by accident gives a longer PvP grace than walking in.
        com.jams.relicforge.pvp.PvpZones.byAccident(player, cause != Cause.COMMAND);
        if (cause == Cause.DRAGGED) com.jams.relicforge.interstice.Traffic.dragged(player);
        boolean sent = DimensionTravel.send(player, to.key(), new Vec3(a[0] + 0.5, a[1], a[2] + 0.5), (float) Math.floorMod(salt, 360));
        com.jams.relicforge.pvp.PvpZones.byAccident(player, false);
        if (!sent) return false;
        if (!inside(player.level())) return false; // another mod cancelled the trip
        // Where an exit puts you back: beside where you went through, not inside the wall (or the void).
        // (From one of our own dimensions, the way home that was already saved stands.)
        if (!DimensionTravel.ours(from.dimension())) {
            if (back != null) DimensionTravel.setReturn(player, from.dimension(), back, yaw);
            else DimensionTravel.clearReturn(player);
        }
        player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 60, 0, false, false));
        player.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 80, 0, false, false));
        // Only the one who fell through hears it (rf318: its own sting, not a cave noise).
        player.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(com.jams.relicforge.registry.ModSounds.BACKROOMS_ARRIVAL.getHolder().orElseThrow(),
                SoundSource.AMBIENT, player.getX(), player.getY(), player.getZ(), 1.0f, 1.0f, player.getRandom().nextLong()));
        return true;
    }

    /** A Facsimile's grab: now and then, it pulls its victim through the wall with it. */
    public static boolean tryDrag(ServerPlayer player, net.minecraft.world.entity.Mob by) {
        if (by instanceof com.jams.relicforge.entity.Facsimile f && f.isThrall()) return false;
        if (!accidents() || player.getRandom().nextDouble() >= dragOnGrab()) return false;
        return drop(player, Cause.DRAGGED, homeOf(by));
    }

    /**
     * Where a Facsimile drags you: home. The Lobby, or for a Sunken one, the Abyss it comes from (Abyss step 3, Q98A),
     * unless the Abyss is shut (server config abyss.enabled).
     */
    public static BackroomsLevels.Def homeOf(@Nullable net.minecraft.world.entity.Entity by) {
        return by instanceof com.jams.relicforge.entity.Facsimile f && f.variant().equals("aquatic") && ServerConfig.abyss()
                ? BackroomsLevels.ABYSS : BackroomsLevels.LOBBY;
    }

    /** Drowning in deep ocean, below this far under the sea's surface, can noclip you into the Abyss (at this share of noclip()). */
    public static final int DROWN_DEPTH = 12;
    public static final double DROWN_SHARE = 0.25;

    /** Whether drowning here could take you into the Abyss: deep ocean, deep down. */
    public static boolean drownsIntoAbyss(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        return level.dimension().equals(net.minecraft.world.level.Level.OVERWORLD) && player.getY() < level.getSeaLevel() - DROWN_DEPTH
                && level.getBiome(player.blockPosition()).is(net.minecraft.tags.BiomeTags.IS_DEEP_OCEAN);
    }

    /**
     * The nearest spot near {@code pos} with two blocks of air over something solid, searching up
     * then outward; the surface above it if none; null for the void (home is the respawn point then).
     */
    @Nullable
    static Vec3 safeSpot(ServerLevel level, BlockPos pos, Cause cause) {
        if (cause == Cause.VOID || pos.getY() < level.getMinBuildHeight()) return null;
        for (int r = 0; r <= 4; r++) {
            for (int dy = 0; dy <= 8; dy++) {
                for (int dx = -r; dx <= r; dx++) {
                    for (int dz = -r; dz <= r; dz++) {
                        if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                        BlockPos p = pos.offset(dx, dy, dz);
                        if (level.getBlockState(p).getCollisionShape(level, p).isEmpty()
                                && level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()
                                && level.getBlockState(p.below()).isFaceSturdy(level, p.below(), net.minecraft.core.Direction.UP)) {
                            return new Vec3(p.getX() + 0.5, p.getY(), p.getZ() + 0.5);
                        }
                    }
                }
            }
        }
        BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos);
        return new Vec3(top.getX() + 0.5, top.getY(), top.getZ() + 0.5);
    }
}
