package com.jams.relicforge.blight.annex;

import com.jams.relicforge.core.blight.annex.AnnexPlan;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.List;

/**
 * A Breach Key (part 5, section 3): made from a Hegemon Kernel, it opens a Breach Gate onto a fresh region of the Annex
 * at its tier. Used up when it opens a gate. Its tier is in its tag ("Tier", 1 when missing); its seed ("Seed") picks
 * the region, a fresh one each time when it has none.
 */
public class BreachKeyItem extends Item {
    public static final String TIER = "Tier", SEED = "Seed";

    public BreachKeyItem(Properties properties) {
        super(properties);
    }

    public static int tier(ItemStack stack) {
        CompoundTag t = stack.getTag();
        return t != null && t.contains(TIER) ? Math.max(1, Math.min(Breaches.MAX_TIER, t.getInt(TIER))) : 1;
    }

    public static ItemStack of(Item item, int tier) {
        ItemStack s = new ItemStack(item);
        s.getOrCreateTag().putInt(TIER, Math.max(1, tier));
        return s;
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        BlockPos pos = ctx.getClickedPos();
        BlockState s = level.getBlockState(pos);
        if (!s.is(ModBlocks.BREACH_GATE.get())) return InteractionResult.PASS;
        if (s.getValue(BreachGateBlock.OPEN)) return InteractionResult.FAIL;
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        if (level.dimension().equals(Breaches.ANNEX)) return InteractionResult.FAIL;
        ItemStack stack = ctx.getItemInHand();
        CompoundTag t = stack.getTag();
        long seed = t != null && t.contains(SEED) ? t.getLong(SEED) : server.getRandom().nextLong();
        if (!Breaches.of(server.getServer()).openGate(server, pos, seed, tier(stack))) return InteractionResult.FAIL;
        if (ctx.getPlayer() != null) {
            ctx.getPlayer().displayClientMessage(Component.translatable("annex.relicforge.gate_opened", tier(stack), AnnexPlan.strain(tier(stack))), true);
            if (!ctx.getPlayer().getAbilities().instabuild) stack.shrink(1);
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return tier(stack) > 1;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
        int tier = tier(stack);
        tip.add(Component.translatable("item.relicforge.breach_key.tier", tier, AnnexPlan.strain(tier)).withStyle(ChatFormatting.AQUA));
        tip.add(Component.translatable("item.relicforge.breach_key.desc").withStyle(ChatFormatting.GRAY));
    }
}
