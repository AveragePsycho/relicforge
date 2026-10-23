package com.jams.relicforge.item;

import com.jams.relicforge.entity.MutantFacsimile;
import com.jams.relicforge.registry.ModEntities;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * A Mutant Facsimile effigy: Facsimile remains bound round a Rare shard. Set on the ground in the
 * dark (light 7 or less) with room above it, and something rises out of the floor to meet you.
 */
public class MutantEffigyItem extends Item {
    public static final int MAX_LIGHT = 7;

    public MutantEffigyItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        Player player = ctx.getPlayer();
        BlockPos at = ctx.getClickedPos().relative(ctx.getClickedFace());
        if (!(level instanceof ServerLevel sl)) return InteractionResult.SUCCESS;
        if (sl.getMaxLocalRawBrightness(at) > MAX_LIGHT) {
            tell(player, "item.relicforge.mutant_effigy.too_bright");
            return InteractionResult.FAIL;
        }
        MutantFacsimile m = ModEntities.MUTANT_FACSIMILE.get().create(sl);
        if (m == null) return InteractionResult.FAIL;
        float yaw = player == null ? 0 : player.getYRot() + 180;
        m.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw, 0);
        m.finalizeSpawn(sl, sl.getCurrentDifficultyAt(at), MobSpawnType.TRIGGERED, null, null);
        if (!sl.noCollision(m)) {
            tell(player, "item.relicforge.mutant_effigy.no_room");
            return InteractionResult.FAIL;
        }
        com.jams.relicforge.bearer.MobLevels.presetBoss(sl, m);
        sl.addFreshEntity(m);
        if (player != null) m.setTarget(player);
        if (player == null || !player.getAbilities().instabuild) ctx.getItemInHand().shrink(1);
        tell(player, "item.relicforge.mutant_effigy.used");
        if (player instanceof net.minecraft.server.level.ServerPlayer sp) com.jams.relicforge.advancement.CodeAdvancements.award(sp, "field/effigy");
        return InteractionResult.CONSUME;
    }

    private static void tell(@Nullable Player player, String key) {
        if (player != null) player.displayClientMessage(Component.translatable(key).withStyle(ChatFormatting.DARK_RED), true);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("item.relicforge.mutant_effigy.desc").withStyle(ChatFormatting.GRAY));
    }
}
