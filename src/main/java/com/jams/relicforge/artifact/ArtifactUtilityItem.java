package com.jams.relicforge.artifact;

import com.jams.relicforge.artifact.utility.DowsingCompass;
import com.jams.relicforge.artifact.utility.Rebreather;
import com.jams.relicforge.artifact.utility.SodiumLantern;
import com.jams.relicforge.artifact.utility.StaffKey;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.artifact.ArtifactProfile;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Utility artifacts (rf322): the Staff Key, the Sodium Lantern and the Dowsing Compass (and, Abyss step 3, the
 * Rebreather). Held and used; each use spends a
 * charge (its durability bar), and charges come back one at a time while it's carried, at its recharge. It never breaks:
 * with no charge left it just waits. The anvil restores charges with its material, as it repairs any artifact.
 */
public class ArtifactUtilityItem extends Item implements ArtifactItem {
    private final ArtifactKind kind;

    public ArtifactUtilityItem(ArtifactKind kind, Properties properties) {
        super(properties);
        this.kind = kind;
    }

    @Override
    public ArtifactKind kind() {
        return kind;
    }

    /**
     * The key turns in a door before the door gets its own click: a locked office door consumes every click (it rattles,
     * "locked") and a wooden door swings, so {@link #useOn} alone only ever heard a sneaking player.
     */
    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext ctx) {
        if (kind != ArtifactKind.KEY || ctx.getPlayer() == null
                || !StaffKey.turnsIn(ctx.getLevel(), ctx.getLevel().getBlockState(ctx.getClickedPos()))) return InteractionResult.PASS;
        return useOn(ctx);
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        if (kind != ArtifactKind.KEY || ctx.getPlayer() == null) return InteractionResult.PASS;
        if (!(ctx.getPlayer() instanceof ServerPlayer p) || !(ctx.getLevel() instanceof ServerLevel level)) return InteractionResult.SUCCESS;
        ItemStack stack = ctx.getItemInHand();
        ArtifactProfile prof = ArtifactNbt.profile(stack);
        if (prof == null || !ready(p, stack)) return InteractionResult.FAIL;
        InteractionResult r = StaffKey.use(p, level, ctx.getClickedPos(), (int) Math.max(1, Math.round(prof.number("duration"))),
                StaffKey.floor(stack));
        // New Leaf, Lost: a walker's Staff Keys never run out.
        if (r == InteractionResult.SUCCESS && !com.jams.relicforge.leaf.NewLeaf.walks(p, com.jams.relicforge.core.leaf.Path.LOST)) spend(p, stack);
        return r == InteractionResult.SUCCESS ? InteractionResult.CONSUME : r;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (kind == ArtifactKind.KEY) return InteractionResultHolder.pass(stack);
        if (!(player instanceof ServerPlayer p) || !(level instanceof ServerLevel sl)) return InteractionResultHolder.success(stack);
        ArtifactProfile prof = ArtifactNbt.profile(stack);
        if (prof == null) return InteractionResultHolder.fail(stack);
        if (kind == ArtifactKind.COMPASS && p.isShiftKeyDown()) {
            DowsingCompass.cycle(p, stack);
            return InteractionResultHolder.consume(stack);
        }
        if (!ready(p, stack)) return InteractionResultHolder.fail(stack);
        boolean used = switch (kind) {
            case LANTERN -> {
                SodiumLantern.use(p, sl, prof.number("range"), prof.number("duration"));
                yield true;
            }
            case COMPASS -> DowsingCompass.use(p, sl, stack, prof.number("range"));
            case REBREATHER -> Rebreather.use(p, sl, prof.number("air")); // out of water or full: no charge spent
            default -> false;
        };
        if (used) spend(p, stack);
        p.getCooldowns().addCooldown(this, 20);
        return InteractionResultHolder.consume(stack);
    }

    /** Has a charge to spend (says so if not). */
    private static boolean ready(ServerPlayer p, ItemStack stack) {
        if (p.getAbilities().instabuild || stack.getDamageValue() < stack.getMaxDamage()) return true;
        p.displayClientMessage(Component.translatable("message.relicforge.utility.spent"), true);
        com.jams.relicforge.juice.Juice.sound(p, "refuse", 1f, 0.7f); // rf442
        return false;
    }

    private static void spend(ServerPlayer p, ItemStack stack) {
        if (!p.getAbilities().instabuild) stack.setDamageValue(Math.min(stack.getMaxDamage(), stack.getDamageValue() + 1));
    }

    /** A charge comes back every recharge seconds while it's carried. */
    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (level.isClientSide || stack.getDamageValue() <= 0) return;
        ArtifactProfile prof = ArtifactNbt.profile(stack);
        if (prof == null) return;
        long every = Math.max(20, Math.round(prof.number("recharge") * 20));
        if (level.getGameTime() % every == 0) {
            stack.setDamageValue(stack.getDamageValue() - 1);
            // rf442: a charge back is a soft chime to whoever carries it.
            if (entity instanceof ServerPlayer p) com.jams.relicforge.juice.Juice.sound(p, "ready", 1.25f, 0.35f);
        }
    }

    @Override
    public int getMaxDamage(ItemStack stack) {
        return ArtifactItem.maxDamage(stack, 1);
    }

    @Override
    public boolean isValidRepairItem(ItemStack stack, ItemStack repair) {
        return ArtifactItem.repairsWith(stack, repair);
    }

    @Override
    public boolean isEnchantable(ItemStack stack) {
        return false;
    }

    @Override
    public boolean isBookEnchantable(ItemStack stack, ItemStack book) {
        return false;
    }

    @Override
    public boolean shouldCauseReequipAnimation(ItemStack oldStack, ItemStack newStack, boolean slotChanged) {
        return slotChanged || oldStack.getItem() != newStack.getItem(); // a charge coming back, or the needle's target, isn't a new item
    }

    @Override
    public Component getName(ItemStack stack) {
        Component n = ArtifactItem.name(stack);
        return n != null ? n : super.getName(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        ArtifactTooltip.append(stack, tooltip, flag);
    }
}
