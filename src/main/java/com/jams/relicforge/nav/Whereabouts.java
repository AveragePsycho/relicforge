package com.jams.relicforge.nav;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

/**
 * P14b (audit 04 finding 23): where a fixed place lies, said the way a traveller would ("far to the north-east", "in the
 * Nether") rather than as raw coordinates and a dimension path. Used by Bearings and paired Gatehouses.
 */
public final class Whereabouts {
    private Whereabouts() {}

    /** How far counts as near (blocks), and from how far it's "far". */
    static final int NEAR = 48, FAR = 1000;

    /** Where {@code pos} in {@code dim} lies from {@code from}: a compass way and a rough distance, or the dimension. */
    public static Component of(ServerPlayer from, ResourceKey<Level> dim, BlockPos pos) {
        if (!from.level().dimension().equals(dim)) return Component.translatable("message.relicforge.where.in", dimension(dim));
        BlockPos at = from.blockPosition();
        double d = Math.sqrt(at.distSqr(pos));
        if (d < NEAR) return Component.translatable("message.relicforge.where.here");
        Component way = Component.translatable("message.relicforge.compass.dir." + com.jams.relicforge.artifact.utility.DowsingCompass.way(at, pos));
        return Component.translatable(d >= FAR ? "message.relicforge.where.far" : "message.relicforge.where.some", way);
    }

    /** A dimension's name: the vanilla three by name, ours by their lang key, anything else by its path in words. */
    public static Component dimension(ResourceKey<Level> dim) {
        var id = dim.location();
        String key = "dimension." + id.getNamespace() + "." + id.getPath().replace('/', '.');
        return Component.translatableWithFallback(key, words(id.getPath()));
    }

    static String words(String path) {
        String s = path.substring(path.lastIndexOf('/') + 1).replace('_', ' ');
        return s.isEmpty() ? path : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
