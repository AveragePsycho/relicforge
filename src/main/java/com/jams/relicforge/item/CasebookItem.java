package com.jams.relicforge.item;

import com.jams.relicforge.network.CasebookPacket;
import com.jams.relicforge.network.ModNetwork;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.network.PacketDistributor;

/**
 * Secrets step 3: the Casebook, a small notebook that fills itself with what its reader has seen (secret.Casebook keeps
 * the cards with the player, so a lost book loses nothing). Use it to leaf through the cards. No tooltip (Jams
 * 2026-11-03): its 3D model (tools/gen_item_models.py casebook) is the only description.
 */
public class CasebookItem extends Item {
    public CasebookItem(Properties p) {
        super(p);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack st = player.getItemInHand(hand);
        if (player instanceof ServerPlayer sp) {
            ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> sp), CasebookPacket.of(sp, null));
            level.playSound(null, player.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.7f, 1.2f);
        }
        return InteractionResultHolder.sidedSuccess(st, level.isClientSide);
    }
}
