package com.jams.relicforge.item;

import com.jams.relicforge.blight.Hives;
import com.jams.relicforge.blight.block.BlightBlocks;
import com.jams.relicforge.blight.spine.Spine;
import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.BlightPace;
import com.jams.relicforge.core.blight.spine.SpineRules;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * A Heart Seed (tone-down T3A): what's left of a broken Heart. Planted in open ground (clear of homes, spawn and other
 * Hives), a Hive roots there after a night, at the strain of the planter and the Crew with them, a little gentler. How a
 * group that wants more of the Blight calls it.
 */
public class HeartSeedItem extends Item {
    public HeartSeedItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        if (level instanceof ServerLevel server && ctx.getPlayer() instanceof ServerPlayer p
                && com.jams.relicforge.blight.Holds.feedThrone(server, ctx.getClickedPos(), p)) {
            // pressed into a Throne: it feeds on it and ascends (audit P12: a player's choice)
            if (!p.getAbilities().instabuild) ctx.getItemInHand().shrink(1);
            return InteractionResult.CONSUME;
        }
        if (ctx.getClickedFace() != Direction.UP) return InteractionResult.PASS;
        BlockPos at = ctx.getClickedPos().above();
        if (!(level instanceof ServerLevel server) || !(ctx.getPlayer() instanceof ServerPlayer p)) return InteractionResult.SUCCESS;
        if (!Hives.maySow(server, at)) {
            // The ground won't take it: it thunks, no words.
            server.playSound(null, at, SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 0.6f, 0.5f);
            return InteractionResult.FAIL;
        }
        List<ServerPlayer> crew = Spine.present(p, p.position());
        int[] levels = new int[crew.size()];
        for (int i = 0; i < levels.length; i++) levels[i] = Spine.level(crew.get(i));
        Aspect aspect = Aspect.of(server.dimension().location().toString(), at.getY(), false);
        server.setBlock(at, ModBlocks.BLIGHT_HEART_SEED.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect.ordinal()), 3);
        Hives.sow(server, at, SpineRules.crewStrain(levels) - BlightPace.SEED_SOFTER);
        for (ServerPlayer c : crew) com.jams.relicforge.advancement.CodeAdvancements.award(c, "ledger/heart_seed");
        server.playSound(null, at, SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.BLOCKS, 1f, 0.6f);
        if (!p.getAbilities().instabuild) ctx.getItemInHand().shrink(1);
        return InteractionResult.CONSUME;
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.translatable("item.relicforge.heart_seed.desc").withStyle(net.minecraft.ChatFormatting.GRAY));
    }
}
