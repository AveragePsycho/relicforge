package com.jams.relicforge.gametest;

import com.jams.relicforge.RelicForge;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.EventBus;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * Jams 2026-12-16: crouching with an empty hand opens a door, as in vanilla. A mod hook that takes the click (the
 * Archivist boarding call did, by an overflow) fails this and is named in the message.
 */
@GameTestHolder(RelicForge.MODID)
@PrefixGameTestTemplate(false)
public final class InteractGameTests {
    private InteractGameTests() {}

    @GameTest(template = "workshop_empty")
    public static void crouchingOpensADoorWithAnEmptyHand(GameTestHelper t) {
        t.setBlock(4, 2, 4, Blocks.OAK_DOOR);
        BlockPos door = t.absolutePos(new BlockPos(4, 2, 4));
        ServerPlayer p = FakePlayerFactory.getMinecraft(t.getLevel());
        p.setPos(door.getX() + 0.5, door.getY(), door.getZ() - 1.5);
        p.setShiftKeyDown(true);
        p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        p.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(door), Direction.NORTH, door, false);
        try {
            String taker = taker(p, door, hit);
            if (taker != null) {
                t.fail("a crouched empty-hand use of a door was taken by " + taker);
                return;
            }
            InteractionResult r = p.gameMode.useItemOn(p, t.getLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND, hit);
            if (!t.getLevel().getBlockState(door).getValue(DoorBlock.OPEN)) {
                t.fail("crouched empty-hand use left the door shut (" + r + ")");
                return;
            }
        } finally {
            p.setShiftKeyDown(false);
        }
        t.succeed();
    }

    /** The first listener that cancels or denies the click, or null when none does. */
    private static String taker(ServerPlayer p, BlockPos pos, BlockHitResult hit) {
        int bus;
        try {
            var f = EventBus.class.getDeclaredField("busID");
            f.setAccessible(true);
            bus = f.getInt(MinecraftForge.EVENT_BUS);
        } catch (ReflectiveOperationException e) {
            var ev = new PlayerInteractEvent.RightClickBlock(p, InteractionHand.MAIN_HAND, pos, hit);
            MinecraftForge.EVENT_BUS.post(ev);
            return ev.isCanceled() || ev.getUseBlock() == Event.Result.DENY ? "a listener" : null;
        }
        var ev = new PlayerInteractEvent.RightClickBlock(p, InteractionHand.MAIN_HAND, pos, hit);
        for (var l : ev.getListenerList().getListeners(bus)) {
            l.invoke(ev);
            if (ev.isCanceled() || ev.getUseBlock() == Event.Result.DENY) return l.toString();
        }
        return null;
    }
}
