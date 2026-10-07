package com.jams.relicforge.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.projectile.Projectile;
import com.jams.relicforge.cast.ElementStyle;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.SoundType;
import javax.annotation.Nullable;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A conjured wall segment. Behaves like a spike: tinted by element, melts on a timer unless
 * permanent, can shatter into its relic's on-shatter blast when broken. Two kinds:
 *  - crystal (the wall delivery): translucent, so you can see what's behind it;
 *  - masonry (the rampart delivery): opaque, blocking sight as well as movement.
 * Unlike spikes, walls shrug off projectiles: they're there to stop them.
 */
public class RelicWallBlock extends RelicSpikeBlock {
    private final boolean opaque;

    public RelicWallBlock(Properties properties, boolean opaque) {
        super(properties);
        this.opaque = opaque;
    }

    public boolean opaque() {
        return opaque;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.block();
    }

    @Override
    public boolean skipRendering(BlockState state, BlockState neighbour, Direction side) {
        return (!opaque && neighbour.is(this)) || super.skipRendering(state, neighbour, side);
    }

    @Override
    public boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return !opaque;
    }

    @Override
    public void onProjectileHit(Level level, BlockState state, BlockHitResult hit, Projectile projectile) {
        // Walls stop projectiles rather than breaking on them.
    }

    /**
     * Each element's material sounds like what it is (rf80): ice and crystal ring like glass, fire's basalt
     * like basalt, necrotic bone brick like bone, blood like something soft.
     */
    @Override
    public SoundType getSoundType(BlockState state, LevelReader level, BlockPos pos, @Nullable Entity entity) {
        String element = ElementStyle.INDEXED.get(Math.min(ElementStyle.INDEXED.size() - 1, state.getValue(ELEMENT)));
        return switch (element) {
            case "ice" -> SoundType.GLASS;
            case "fire" -> opaque ? SoundType.BASALT : SoundType.GLASS;
            case "earth" -> opaque ? SoundType.STONE : SoundType.AMETHYST;
            case "necrotic" -> opaque ? SoundType.BONE_BLOCK : SoundType.GLASS;
            case "verdant" -> opaque ? SoundType.MANGROVE_ROOTS : SoundType.AZALEA_LEAVES;
            case "blood" -> opaque ? SoundType.MUD_BRICKS : SoundType.HONEY_BLOCK;
            case "corrosive" -> opaque ? SoundType.STONE : SoundType.SLIME_BLOCK;
            case "void" -> opaque ? SoundType.DEEPSLATE : SoundType.AMETHYST;
            case "spatial" -> opaque ? SoundType.DEEPSLATE_TILES : SoundType.AMETHYST;
            case "water" -> opaque ? SoundType.STONE : SoundType.GLASS;
            default -> opaque ? SoundType.DEEPSLATE_BRICKS : SoundType.AMETHYST;
        };
    }

    /** Light a conjured block gives off: crystal glows faintly, burning or charged material more. */
    public static int light(BlockState state, boolean opaque) {
        String element = ElementStyle.INDEXED.get(Math.min(ElementStyle.INDEXED.size() - 1, state.getValue(ELEMENT)));
        return switch (element) {
            case "fire", "lightning" -> opaque ? 7 : 9;
            case "psychic" -> opaque ? 4 : 6;
            case "void" -> opaque ? 2 : 3;
            default -> opaque ? 0 : 5;
        };
    }
}
