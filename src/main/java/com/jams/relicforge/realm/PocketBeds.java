package com.jams.relicforge.realm;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.dimension.ModDimensions;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * No sleeping in a fold (polish package 4). The pocket doesn't let beds or anchors work, so vanilla blows them up,
 * and folding a bedroom copies its bed straight in. Using one there does nothing but say so (as the Annex's
 * {@link com.jams.relicforge.blight.annex.Settling} does, without taking the bed away: it's the player's room).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class PocketBeds {
    private PocketBeds() {}

    @SubscribeEvent
    public static void onUseBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!event.getLevel().dimension().equals(ModDimensions.POCKET)) return;
        BlockState s = event.getLevel().getBlockState(event.getPos());
        if (!(s.getBlock() instanceof BedBlock) && !(s.getBlock() instanceof RespawnAnchorBlock)) return;
        // Both sides: the client mustn't predict the swing or the anchor's charge either.
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (!event.getLevel().isClientSide()) {
            event.getEntity().displayClientMessage(Component.translatable("message.relicforge.fold.no_sleep")
                    .withStyle(ChatFormatting.GRAY), true);
        }
    }
}
