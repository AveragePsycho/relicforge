package com.jams.relicforge.city.goods;

import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;

/** The First Aid Tin (thread D): used, it opens into two Bandage Rolls, Antiseptic, Painkillers, and half the time a Suture Kit. */
public class FirstAidTinItem extends Item {
    public FirstAidTinItem(Properties p) {
        super(p);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack tin = player.getItemInHand(hand);
        if (level.isClientSide()) return InteractionResultHolder.success(tin);
        for (ItemStack s : contents(level.getRandom().nextBoolean())) {
            if (!player.getInventory().add(s)) player.drop(s, false);
        }
        level.playSound(null, player.blockPosition(), SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.PLAYERS, 0.6f, 1.6f);
        if (!player.getAbilities().instabuild) tin.shrink(1);
        return InteractionResultHolder.consume(tin);
    }

    static List<ItemStack> contents(boolean suture) {
        List<ItemStack> out = new ArrayList<>();
        out.add(new ItemStack(CityGoods.item("bandage_roll"), 2));
        out.add(new ItemStack(CityGoods.item("antiseptic")));
        out.add(new ItemStack(CityGoods.item("painkillers")));
        if (suture) out.add(new ItemStack(CityGoods.item("suture_kit")));
        return out;
    }
}
