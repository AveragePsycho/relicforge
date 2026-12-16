package com.jams.relicforge.horde;

import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * A city noisemaker (N7): an empty bottle or a loose brick, thrown to make a noise where it lands, so the Bloom that
 * hears it goes to look there instead. The bottle shatters; the brick thuds and lies where it fell.
 */
public class NoisemakerItem extends Item {
    /** How far the noise carries and how loud (0..1), and whether it breaks. */
    final double radius;
    final float strength;
    final boolean breaks;

    public NoisemakerItem(Properties p, double radius, float strength, boolean breaks) {
        super(p);
        this.radius = radius;
        this.strength = strength;
        this.breaks = breaks;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SNOWBALL_THROW, SoundSource.PLAYERS,
                0.4f, 0.5f / (level.getRandom().nextFloat() * 0.4f + 0.8f));
        if (!level.isClientSide()) {
            ThrownNoisemaker t = new ThrownNoisemaker(level, player);
            t.setItem(stack.copyWithCount(1));
            t.shootFromRotation(player, player.getXRot(), player.getYRot(), 0f, 1.1f, 1f);
            level.addFreshEntity(t);
        }
        player.getCooldowns().addCooldown(this, 10);
        if (!player.getAbilities().instabuild) stack.shrink(1);
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }
}
