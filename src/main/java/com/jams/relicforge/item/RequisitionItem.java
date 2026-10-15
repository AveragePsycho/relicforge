package com.jams.relicforge.item;

import com.jams.relicforge.core.backrooms.boss.BossSheet;
import com.jams.relicforge.entity.DepartmentHead;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.List;

/**
 * A Requisition (rf279, Backrooms bosses, question 80C): a form for a rematch with a level's Department Head. Used
 * inside its level, in a room big enough, it calls one up a little way off: a fresh one each time, fought where you
 * stand, and its lair-less body still pays out like a lair's.
 */
public class RequisitionItem extends Item {
    private final String level;

    public RequisitionItem(String level, Properties properties) {
        super(properties);
        this.level = level;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level world, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!(world instanceof ServerLevel sl)) return InteractionResultHolder.success(stack);
        com.jams.relicforge.backrooms.BackroomsLevels.Def here = com.jams.relicforge.backrooms.BackroomsLevels.of(sl);
        if (here == null || !here.id().equals(level)) {
            tell(player, "item.relicforge.requisition_" + level + ".wrong_level");
            return InteractionResultHolder.fail(stack);
        }
        BossSheet sheet = BossSheet.of(level);
        if (sheet == BossSheet.ABYSS) {
            // Abyss step 6: there's no floor down there; the Leviathan comes for you out of the fog, its Sump the nearest.
            if (com.jams.relicforge.entity.Leviathan.summon(sl, sheet, sl.getRandom().nextLong(), null, player) == null) {
                return InteractionResultHolder.fail(stack);
            }
            if (!player.getAbilities().instabuild) stack.shrink(1);
            tell(player, "item.relicforge.requisition.used");
            return InteractionResultHolder.consume(stack);
        }
        Vec3 at = spot(sl, player);
        if (at == null) {
            tell(player, "item.relicforge.requisition.no_room");
            return InteractionResultHolder.fail(stack);
        }
        if (DepartmentHead.summon(sl, at, sheet, sl.getRandom().nextLong(), null, null, player) == null) return InteractionResultHolder.fail(stack);
        if (!player.getAbilities().instabuild) stack.shrink(1);
        tell(player, "item.relicforge.requisition.used");
        return InteractionResultHolder.consume(stack);
    }

    /** Open floor 6 to 9 blocks off, behind you if it can be: two blocks of air over something solid. */
    @Nullable
    static Vec3 spot(ServerLevel sl, Player player) {
        Vec3 back = player.getLookAngle().multiply(-1, 0, -1);
        if (back.lengthSqr() < 1e-4) back = new Vec3(0, 0, 1);
        back = back.normalize();
        for (int turn = 0; turn < 8; turn++) {
            double a = Math.toRadians(turn * 45);
            Vec3 dir = new Vec3(back.x * Math.cos(a) - back.z * Math.sin(a), 0, back.x * Math.sin(a) + back.z * Math.cos(a));
            for (double d : new double[] {7, 9, 6}) {
                BlockPos p = BlockPos.containing(player.position().add(dir.scale(d)));
                if (open(sl, p)) return new Vec3(p.getX() + 0.5, p.getY(), p.getZ() + 0.5);
            }
        }
        return null;
    }

    private static boolean open(ServerLevel sl, BlockPos p) {
        if (!sl.getBlockState(p.below()).isSolidRender(sl, p.below())) return false;
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++)
                for (int dy = 0; dy < 4; dy++) if (!sl.getBlockState(p.offset(dx, dy, dz)).isAir()) return false;
        return true;
    }

    private static void tell(Player player, String key) {
        player.displayClientMessage(Component.translatable(key).withStyle(ChatFormatting.GOLD), true);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level world, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("item.relicforge.requisition_" + level + ".desc").withStyle(ChatFormatting.GRAY));
    }
}
