package com.jams.relicforge.blight.annex;

import net.minecraft.world.phys.Vec3;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.blight.Blight;
import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.annex.AnnexRules;
import net.minecraft.ChatFormatting;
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
        double h = (AnnexRules.RECALL_TICKS - left) * 0.4;
        SceneFx.tint(sl, c, SceneVerb.RISE, SceneLook.MILL_SPARK, new Vec3(p.getX(), p.getY() + 2 + h, p.getZ()), 0.225f, 1); // was dust
        if (left % 20 != 0) return;
        SceneFx.play(sl, SceneVerb.SPARKS, SceneLook.MILL_SPARK, new Vec3(p.getX(), p.getY() + 2 + h, p.getZ()), 0.45f, 3); // was FIREWORK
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
