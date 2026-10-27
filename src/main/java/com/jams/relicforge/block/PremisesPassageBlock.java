package com.jams.relicforge.block;

import com.jams.relicforge.backrooms.Backrooms;
import com.jams.relicforge.backrooms.BackroomsLevels;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * An open doorway in the dome's wall (rf334): the doorways off the stair pillars' landings, and (rf335) the ones at
 * the foot of a leak and at the bottom of a pillar's stair. Nothing is behind them but dark, a little lit from
 * wherever they lead; step in and you are in that level of the Backrooms. With accidental entry switched off in the
 * server config, they lead nowhere. Unbreakable; no item.
 */
public class PremisesPassageBlock extends Block {
    /** Which level it leads to: the Backrooms levels' own ids. */
    public enum Leads implements StringRepresentable {
        LOBBY, PARKADE, BOILER_ROOMS, POOL_ROOMS, MALL, HOTEL, SCHOOL, LIBRARY;

        public String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }

        @Override
        public String getSerializedName() {
            return id();
        }

        public static Leads of(String id) {
            return valueOf(id.toUpperCase(java.util.Locale.ROOT));
        }
    }

    public static final EnumProperty<Leads> LEADS = EnumProperty.create("leads", Leads.class);

    public PremisesPassageBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(LEADS, Leads.LOBBY));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LEADS);
    }

    public BlockState to(Leads leads) {
        return defaultBlockState().setValue(LEADS, leads);
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return Shapes.empty();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        if (level.isClientSide || !(entity instanceof ServerPlayer player) || player.isSpectator()) return;
        if (!Backrooms.accidents() || player.isOnPortalCooldown()) return;
        BackroomsLevels.Def to = BackroomsLevels.byId(state.getValue(LEADS).id());
        if (to == null) to = BackroomsLevels.LOBBY;
        BackroomsLevels.Def into = to;
        // once the move is done, never mid-move (DimensionTravel.soon)
        com.jams.relicforge.dimension.DimensionTravel.soon(player, () -> {
            if (player.level() != level || player.isOnPortalCooldown()) return;
            if (player.isPassenger()) player.stopRiding();
            if (!Backrooms.drop(player, Backrooms.Cause.NOCLIP, into)) player.setPortalCooldown();
        });
    }
}
