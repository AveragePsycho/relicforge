package com.jams.relicforge.artifact;

import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.artifact.ArtifactProfile;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Tier;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.TierSortingRegistry;

/** Digging for artifact tools (and the battleaxe): speed and harvest tier from the material. */
final class ArtifactTools {
    private ArtifactTools() {}

    static TagKey<Block> mineable(ArtifactKind kind) {
        return switch (kind) {
            case PICKAXE, AWL -> BlockTags.MINEABLE_WITH_PICKAXE;
            case SHOVEL -> BlockTags.MINEABLE_WITH_SHOVEL;
            case HOE -> BlockTags.MINEABLE_WITH_HOE;
            default -> BlockTags.MINEABLE_WITH_AXE;
        };
    }

    static Tier tier(int t) {
        return switch (Math.max(0, Math.min(4, t))) {
            case 0 -> Tiers.WOOD;
            case 1 -> Tiers.STONE;
            case 2 -> Tiers.IRON;
            case 3 -> Tiers.DIAMOND;
            default -> Tiers.NETHERITE;
        };
    }

    static float speed(ArtifactKind kind, ItemStack stack, BlockState state) {
        if (!state.is(mineable(kind))) return 1f;
        ArtifactProfile p = ArtifactNbt.profile(stack);
        if (p == null) return 1f;
        double s = p.number("mining_speed");
        if (s <= 0) s = 4; // the battleaxe chops, slowly
        if (kind == ArtifactKind.AWL) s *= 0.35; // an awl chips stone, it doesn't quarry it
        return (float) s;
    }

    static boolean correct(ArtifactKind kind, ItemStack stack, BlockState state) {
        if (!state.is(mineable(kind))) return false;
        ArtifactProfile p = ArtifactNbt.profile(stack);
        int t = p == null ? 0 : (p.number("tier") > 0 ? (int) p.number("tier") : p.material().tier());
        return TierSortingRegistry.isCorrectTierForDrops(tier(t), state);
    }
}
