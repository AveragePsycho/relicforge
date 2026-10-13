package com.jams.relicforge.item;

import net.minecraft.core.BlockPos;
import net.minecraft.core.BlockSource;
import net.minecraft.core.Direction;
import net.minecraft.core.dispenser.DefaultDispenseItemBehavior;
import net.minecraft.core.dispenser.DispenseItemBehavior;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeSpawnEggItem;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * A spawn egg for a mob that can't stand up on its own (polish package 18): Blight creatures need a strain and a
 * colour, a Hegemon its genome, a Doppelganger its owner. The egg hands the spot to a {@link Spawner} that builds the
 * mob the way the mod's own code does and adds it. Clicks on water, dispensers and "a baby from the egg" all go
 * through the same spawner, so nothing comes out half made; a spawner still takes the egg's type as vanilla does.
 */
public class SetupSpawnEggItem extends ForgeSpawnEggItem {
    /** Builds and adds the mob standing at {@code at}; {@code user} is null from a dispenser. Null if it couldn't. */
    @FunctionalInterface
    public interface Spawner {
        @Nullable
        Entity spawn(ServerLevel level, Vec3 at, @Nullable Player user);
    }

    private final Spawner spawner;

    public SetupSpawnEggItem(Supplier<? extends EntityType<? extends Mob>> type, int background, int highlight, Properties props, Spawner spawner) {
        super(type, background, highlight, props);
        this.spawner = spawner;
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        BlockPos pos = ctx.getClickedPos();
        BlockState state = level.getBlockState(pos);
        if (state.is(Blocks.SPAWNER)) return super.useOn(ctx);
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        BlockPos at = state.getCollisionShape(level, pos).isEmpty() ? pos : pos.relative(ctx.getClickedFace());
        return spawn(server, at, ctx.getPlayer(), ctx.getItemInHand()) ? InteractionResult.CONSUME : InteractionResult.FAIL;
    }

    /** Not into water or the air: only onto a block. */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        return InteractionResultHolder.pass(player.getItemInHand(hand));
    }

    @Override
    public Optional<Mob> spawnOffspringFromSpawnEgg(Player player, Mob mob, EntityType<? extends Mob> type, ServerLevel level, Vec3 at, ItemStack stack) {
        return Optional.empty();
    }

    @Override
    protected DispenseItemBehavior createDispenseBehavior() {
        return new DefaultDispenseItemBehavior() {
            @Override
            protected ItemStack execute(BlockSource source, ItemStack stack) {
                Direction facing = source.getBlockState().getValue(DispenserBlock.FACING);
                spawn(source.getLevel(), source.getPos().relative(facing), null, stack);
                return stack;
            }
        };
    }

    private boolean spawn(ServerLevel level, BlockPos at, @Nullable Player user, ItemStack stack) {
        Entity e = spawner.spawn(level, Vec3.atBottomCenterOf(at), user);
        if (e == null) return false;
        if (stack.hasCustomHoverName()) e.setCustomName(stack.getHoverName());
        if (user == null || !user.getAbilities().instabuild) stack.shrink(1);
        level.gameEvent(user, GameEvent.ENTITY_PLACE, at);
        return true;
    }
}
