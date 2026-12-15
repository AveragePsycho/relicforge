package com.jams.relicforge.secret;

import net.minecraft.world.phys.Vec3;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.core.secret.ResearchPlan;

import com.jams.relicforge.core.secret.InvestigationClock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A cell's release valve on the Containment gallery (secrets step 4). Letting a specimen out is a long, deliberate act
 * and a group moment (design, "Main seals need hands"): the wheel takes {@link #TURNS} turns, a turn every second or so,
 * and it only gives while the quorum stands within {@link #NEAR} blocks and the breadth rule is met (S28 A). Otherwise it
 * creaks a little way and springs back. One outbreak at a time: with another specimen out it won't move at all. No line
 * ever says why.
 */
public class ContainmentValveBlock extends BaseEntityBlock {

    // Plan 07 (block feel): turns with a structure or schematic (block.Turn).
    @Override
    @SuppressWarnings("deprecation")
    public net.minecraft.world.level.block.state.BlockState rotate(net.minecraft.world.level.block.state.BlockState state, net.minecraft.world.level.block.Rotation rotation) {
        return com.jams.relicforge.block.Turn.rotate(state, rotation);
    }

    @Override
    @SuppressWarnings("deprecation")
    public net.minecraft.world.level.block.state.BlockState mirror(net.minecraft.world.level.block.state.BlockState state, net.minecraft.world.level.block.Mirror mirror) {
        return com.jams.relicforge.block.Turn.mirror(state, mirror);
    }
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final int TURNS = 12, NEAR = 12;
    /** Ticks a turn may wait for the next before the wheel springs back. */
    static final int LET_GO = 60;
    private static final VoxelShape SHAPE = Block.box(2, 0, 2, 14, 14, 14);

    public ContainmentValveBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.WEST));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!(level instanceof ServerLevel server) || !(player instanceof ServerPlayer sp)
                || !(level.getBlockEntity(pos) instanceof ContainmentValveBlockEntity v)) return InteractionResult.SUCCESS;
        // Secrets step 7: the Hive culture's cell is a seal; till its Facts are keyed in here, the wheel is a panel.
        if (Seals.site(level, pos) == com.jams.relicforge.core.secret.SealRules.Site.VALVE && Containment.outCell(server.getServer()) < 0
                && Seals.shut(server.getServer(), com.jams.relicforge.core.secret.SealRules.Site.VALVE)) {
            Seals.panel(sp, pos, com.jams.relicforge.core.secret.SealRules.Site.VALVE);
            return InteractionResult.CONSUME;
        }
        long now = level.getGameTime();
        if (now - v.lastTurn < 10) return InteractionResult.CONSUME;
        if (now - v.lastTurn > LET_GO) v.turns = 0;
        v.lastTurn = now;
        int out = Containment.outCell(server.getServer());
        if (v.cell >= 0 && out < 0 && com.jams.relicforge.city.CityOutbreak.holdsFloor(server.getServer())) {
            // Zombie outbreak brief C: the cities' outbreak holds the floor. The wheel is grown fast: a damp give, a
            // breath of the culture's mist from the hub, the cell's ring dark. No line.
            level.playSound(null, pos, SoundEvents.SLIME_BLOCK_STEP, SoundSource.BLOCKS, 0.8f, 0.5f);
            level.playSound(null, pos, com.jams.relicforge.secret.BuildingSounds.SETTLE, SoundSource.BLOCKS, 0.3f, 0.4f);
            SceneFx.play(server, SceneVerb.PUFF, SceneLook.SPECIMEN, new Vec3(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5), 0.35f, 4);
            v.turns = 0;
            HouseRunes.ring(server, v.cell, 0);
            return InteractionResult.CONSUME;
        }
        if (v.cell < 0 || out >= 0) {
            // Seized: nothing moves while anything is out (or, its own cell, it's already open).
            level.playSound(null, pos, com.jams.relicforge.secret.BuildingSounds.SETTLE, SoundSource.BLOCKS, 0.3f, 0.5f);
            return InteractionResult.CONSUME;
        }
        InvestigationClock clock = WorldSecrets.clock(server.getServer());
        long day = WorldSecrets.today();
        int quorum = InvestigationClock.quorum(clock.roster(day));
        int near = 0;
        for (ServerPlayer o : server.players()) if (!o.isSpectator() && o.distanceToSqr(pos.getCenter()) < NEAR * NEAR) near++;
        if (near < quorum || !clock.breadth(day) || sp.isSpectator()) {
            // A creak, a little give, and back it comes.
            level.playSound(null, pos, SoundEvents.WOODEN_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.7f, 0.5f);
            v.turns = 0;
            if (v.cell >= 0) HouseRunes.ring(server, v.cell, 0);
            return InteractionResult.CONSUME;
        }
        v.turns++;
        Security.rouse(server, pos, sp);   // plan 3: the building won't stand for it
        // Jams 2026-11-02: the cell's ring of runes lights round, gold, with every turn.
        HouseRunes.ring(server, v.cell, Math.min(1f, v.turns / (float) TURNS));
        level.playSound(null, pos, com.jams.relicforge.secret.BuildingSounds.GRIND, SoundSource.BLOCKS, 0.6f, 0.4f + v.turns * 0.05f);
        SceneFx.play(server, SceneVerb.PUFF, SceneLook.BOILER_STEAM, new Vec3(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5), 0.45f, Math.max(1, Math.min(15, (2 + v.turns) / 3))); // was SMOKE
        if (v.turns >= TURNS) {
            v.turns = 0;
            java.util.Set<String> hands = new java.util.LinkedHashSet<>();
            java.util.List<ServerPlayer> there = new java.util.ArrayList<>();
            for (ServerPlayer o : server.players()) if (!o.isSpectator() && o.distanceToSqr(pos.getCenter()) < NEAR * NEAR) {
                hands.add(o.getGameProfile().getName());
                there.add(o);
            }
            boolean freed = Containment.release(server.getServer(), v.cell, String.join(", ", hands));
            // Step 9: the hands on the wheel, replayed at this hour.
            if (freed) for (ServerPlayer o : there) com.jams.relicforge.advancement.CodeAdvancements.award(o, "incidents/release");
            if (freed) Echoes.record(server.getServer(), "RELEASE", -1, server, pos, there,
                    java.util.List.of(new com.jams.relicforge.core.secret.Echo.Act(com.jams.relicforge.core.secret.Echo.Kind.VALVE, 0, new int[0])));
            if (!freed) level.playSound(null, pos, com.jams.relicforge.secret.BuildingSounds.SETTLE, SoundSource.BLOCKS, 0.3f, 0.5f);
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ContainmentValveBlockEntity(pos, state);
    }
}
