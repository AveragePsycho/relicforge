package com.jams.relicforge.core.realm;

import java.util.Set;

/**
 * What a realm may take from the world. The Minecraft side describes each block (its id, hardness,
 * whether it has a block entity) and does what the verdict says; build permissions (spawn
 * protection, claims) are checked there too.
 */
public final class CaptureRules {
    private CaptureRules() {}

    public enum Verdict {
        /** Nothing to take (air): the pocket keeps air there. */
        EMPTY,
        /** Taken into the pocket (and, when moving, taken out of the world). */
        TAKE,
        /** Can't be taken: it stays in the world and the pocket has air there. */
        LEAVE
    }

    /** Never taken, whatever their hardness: portals, world borders of a kind, the mod's own realm blocks. */
    public static final Set<String> DENY = Set.of(
            "minecraft:bedrock", "minecraft:barrier", "minecraft:end_portal", "minecraft:end_portal_frame",
            "minecraft:end_gateway", "minecraft:nether_portal", "minecraft:reinforced_deepslate",
            "minecraft:command_block", "minecraft:chain_command_block", "minecraft:repeating_command_block",
            "minecraft:structure_block", "minecraft:structure_void", "minecraft:jigsaw", "minecraft:light",
            "relicforge:fold_threshold", "relicforge:fold_membrane");

    /** Air of every kind. */
    public static final Set<String> AIR = Set.of("minecraft:air", "minecraft:cave_air", "minecraft:void_air");

    /**
     * @param id          the block's registry id
     * @param hardness    its destroy speed (negative: unbreakable)
     * @param blockEntity whether it has a block entity (chests, furnaces, signs...): taken with its contents
     */
    public static Verdict judge(String id, float hardness, boolean blockEntity) {
        if (AIR.contains(id)) return Verdict.EMPTY;
        if (DENY.contains(id) || hardness < 0) return Verdict.LEAVE;
        return Verdict.TAKE;
    }

    /**
     * Whether a pocket block can go back to the world over {@code worldId} when it's folded back: only
     * over air or something replaceable (grass, snow, water), never over what someone built since.
     */
    public static boolean canReturnOver(String worldId, boolean replaceable) {
        return AIR.contains(worldId) || replaceable;
    }
}
