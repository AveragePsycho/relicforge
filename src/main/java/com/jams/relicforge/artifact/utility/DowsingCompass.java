package com.jams.relicforge.artifact.utility;

import com.jams.relicforge.blight.Hives;
import com.jams.relicforge.blight.Holds;
import com.jams.relicforge.realm.Seeps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.Locale;

/**
 * The Dowsing Compass (rf322, a utility artifact): it finds the nearest Blight Hive, Hold or Backrooms seep within its
 * reach, points its needle there (the item's {@code angle}, like a lodestone compass) and says how far and which way.
 * Sneak-use picks what it looks for. A search that finds nothing costs no charge.
 */
public final class DowsingCompass {
    private DowsingCompass() {}

    public enum Mode {
        HIVE, HOLD, SEEP;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    private static final String MODE = "DowseMode", TARGET = "DowseTarget", DIM = "DowseDim";
    private static final DustParticleOptions TRAIL = new DustParticleOptions(new Vector3f(0.95f, 0.25f, 0.2f), 1.0f);

    public static Mode mode(ItemStack stack) {
        CompoundTag t = stack.getTag();
        int i = t == null ? 0 : t.getInt(MODE);
        return Mode.values()[Math.floorMod(i, Mode.values().length)];
    }

    /** Sneak-use: the next thing to look for. */
    public static void cycle(ServerPlayer player, ItemStack stack) {
        Mode next = Mode.values()[(mode(stack).ordinal() + 1) % Mode.values().length];
        stack.getOrCreateTag().putInt(MODE, next.ordinal());
        clear(stack);
        player.displayClientMessage(Component.translatable("message.relicforge.compass.mode",
                Component.translatable("message.relicforge.compass.mode." + next.id())), true);
        player.level().playSound(null, player.blockPosition(), SoundEvents.LODESTONE_COMPASS_LOCK, SoundSource.PLAYERS, 0.6f, 1.4f);
    }

    /** Searches: true (spend a charge) if it found something. */
    public static boolean use(ServerPlayer player, ServerLevel level, ItemStack stack, double range) {
        Mode mode = mode(stack);
        BlockPos at = player.blockPosition();
        BlockPos found = find(level, at, mode, range);
        Component what = Component.translatable("message.relicforge.compass.mode." + mode.id());
        if (found == null) {
            clear(stack);
            player.displayClientMessage(Component.translatable("message.relicforge.compass.nothing", what, (int) range), true);
            level.playSound(null, at, SoundEvents.LODESTONE_COMPASS_LOCK, SoundSource.PLAYERS, 0.5f, 0.6f);
            return false;
        }
        CompoundTag t = stack.getOrCreateTag();
        t.putLong(TARGET, found.asLong());
        t.putString(DIM, level.dimension().location().toString());
        int dist = (int) Math.round(Math.sqrt(found.distSqr(at)));
        player.displayClientMessage(Component.translatable("message.relicforge.compass.found", what, dist,
                Component.translatable("message.relicforge.compass.dir." + direction(at, found))), true);
        level.playSound(null, at, SoundEvents.LODESTONE_COMPASS_LOCK, SoundSource.PLAYERS, 1f, 1f);
        // A short trail of red motes the way it points, for the holder.
        Vec3 from = player.getEyePosition().add(0, -0.4, 0);
        Vec3 dir = Vec3.atCenterOf(found).subtract(from).normalize();
        for (int i = 1; i <= 12; i++) {
            Vec3 p = from.add(dir.scale(i * 0.6));
            level.sendParticles(player, TRAIL, true, p.x, p.y, p.z, 1, 0, 0, 0, 0);
        }
        return true;
    }

    @Nullable
    static BlockPos find(ServerLevel level, BlockPos at, Mode mode, double range) {
        double r2 = range * range;
        return switch (mode) {
            case HIVE -> {
                Hives.Hive h = Hives.of(level).nearest(at);
                yield h != null && h.heart.distSqr(at) <= r2 ? h.heart : null;
            }
            case HOLD -> {
                // A Hold is dug under its Hive: the compass finds the Hive that has one.
                BlockPos best = null;
                Holds holds = Holds.of(level.getServer());
                for (Hives.Hive h : Hives.of(level).all()) {
                    if (holds.of(h.id) == null || h.heart.distSqr(at) > r2) continue;
                    if (best == null || h.heart.distSqr(at) < best.distSqr(at)) best = h.heart;
                }
                yield best;
            }
            case SEEP -> Seeps.nearest(level, at, range);
        };
    }

    /** The eight-point direction from one place to another: "north", "north_east"... */
    /** {@link #direction} for others (P14b: Whereabouts). */
    public static String way(BlockPos from, BlockPos to) {
        return direction(from, to);
    }

    static String direction(BlockPos from, BlockPos to) {
        double dx = to.getX() - from.getX(), dz = to.getZ() - from.getZ();
        if (dx * dx + dz * dz < 4) return to.getY() < from.getY() ? "below" : "above";
        double deg = Math.toDegrees(Math.atan2(dx, -dz)); // 0 north, 90 east
        String[] eight = {"north", "north_east", "east", "south_east", "south", "south_west", "west", "north_west"};
        return eight[Math.floorMod((int) Math.round(deg / 45), 8)];
    }

    private static void clear(ItemStack stack) {
        CompoundTag t = stack.getTag();
        if (t != null) {
            t.remove(TARGET);
            t.remove(DIM);
        }
    }

    /** Where the needle points (client and server): the last find, in its dimension, or null (it spins). */
    @Nullable
    public static GlobalPos target(ItemStack stack) {
        CompoundTag t = stack.getTag();
        if (t == null || !t.contains(TARGET) || !t.contains(DIM)) return null;
        ResourceLocation dim = ResourceLocation.tryParse(t.getString(DIM));
        if (dim == null) return null;
        return GlobalPos.of(ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, dim), BlockPos.of(t.getLong(TARGET)));
    }
}
