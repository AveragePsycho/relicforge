package com.jams.relicforge.blight.annex;

import com.jams.relicforge.blight.Blight;
import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.annex.AnnexRules;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.List;

/**
 * A Recall Flare (part 5, section 5.2; step 2): in the Annex, hold it up for ten seconds and you're out with your haul,
 * from anywhere. While it burns, every creature near you comes for you. Let go and it's wasted nothing: the flare is
 * only spent when it fires.
 */
public class RecallFlareItem extends Item {
    public RecallFlareItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.dimension().equals(Breaches.ANNEX)) {
            if (!level.isClientSide) player.displayClientMessage(Component.translatable("annex.relicforge.flare_outside"), true);
            return InteractionResultHolder.fail(stack);
        }
        player.startUsingItem(hand);
        if (!level.isClientSide) level.playSound(null, player.blockPosition(), SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 1f, 0.6f);
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public void onUseTick(Level level, LivingEntity user, ItemStack stack, int left) {
        if (!(level instanceof ServerLevel sl) || !(user instanceof ServerPlayer p)) return;
        int c = Aspect.ANNEX.colour;
        DustParticleOptions dust = new DustParticleOptions(new Vector3f(((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f), 2f);
        double h = (AnnexRules.RECALL_TICKS - left) * 0.4;
        sl.sendParticles(dust, p.getX(), p.getY() + 2 + h, p.getZ(), 4, 0.15, 0.4, 0.15, 0);
        if (left % 20 != 0) return;
        sl.sendParticles(ParticleTypes.FIREWORK, p.getX(), p.getY() + 2 + h, p.getZ(), 10, 0.3, 0.3, 0.3, 0.05);
        sl.playSound(null, p.blockPosition(), SoundEvents.BEACON_AMBIENT, SoundSource.PLAYERS, 2f, 0.5f + 0.1f * (AnnexRules.RECALL_TICKS - left) / 20f);
        // The call: everything near comes for you.
        double r = AnnexRules.RECALL_CALL;
        for (Mob m : sl.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(r, 64, r), m -> Blight.get(m) != null)) {
            m.setTarget(p);
            m.getNavigation().moveTo(p, 1.25);
        }
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity user) {
        if (level instanceof ServerLevel && user instanceof ServerPlayer p && level.dimension().equals(Breaches.ANNEX)) {
            if (!p.getAbilities().instabuild) stack.shrink(1);
            Breaches.leave(p, p.blockPosition());
        }
        return stack;
    }

    @Override
    public int getUseDuration(ItemStack stack) {
        return AnnexRules.RECALL_TICKS;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.BOW;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.translatable("item.relicforge.recall_flare.desc").withStyle(ChatFormatting.GRAY));
    }
}
