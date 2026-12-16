package com.jams.relicforge.artifact;

import com.jams.relicforge.core.artifact.ArtifactKind;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Assemblies steps 4-5: a Lockwork or Bellows frame. Forged like any piece, then finished at the Assembly Bench, where the parts seated
 * on it (core.assembly) make it the gun it is. What it fires and how it's held come from that build (workshop/Lockwork);
 * the frame itself only wears.
 */
public class ArtifactFrameItem extends Item implements ArtifactItem {
    private final ArtifactKind kind;

    public ArtifactFrameItem(ArtifactKind kind, Properties properties) {
        super(properties); // durability already caps the stack at 1; stacksTo after durability throws
        this.kind = kind;
    }

    @Override
    public ArtifactKind kind() {
        return kind;
    }

    @Override
    public int getMaxDamage(ItemStack stack) {
        return ArtifactItem.maxDamage(stack, 400);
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
        return slotChanged || oldStack.getItem() != newStack.getItem(); // a shot, a reload or heat isn't a new item
    }

    @Override
    public Component getName(ItemStack stack) {
        Component n = ArtifactItem.name(stack);
        // Q23 A: once it makes a whole gun, the bench names the build (a label only, never a class)
        com.jams.relicforge.core.assembly.Profile p = com.jams.relicforge.workshop.Frames.profile(stack);
        if (p != null && !p.reads.isEmpty()) {
            net.minecraft.network.chat.MutableComponent r = Component.translatable("assembly.relicforge.reads." + p.reads);
            return n != null ? r.withStyle(n.getStyle()) : r;
        }
        return n != null ? n : super.getName(stack);
    }

    /**
     * Jams 2026-12-16: crouching doesn't take doors, chests or stations away from a held gun. Vanilla skips a block's use
     * when a sneaking player holds an item; a frame has no sneak-use of its own (Shift + right mouse is crouched aiming),
     * so the block gets the click just as it would with an empty hand. GunClient still decides which blocks right mouse
     * works and which it aims at.
     */
    @Override
    public boolean doesSneakBypassUse(ItemStack stack, net.minecraft.world.level.LevelReader level, net.minecraft.core.BlockPos pos,
            net.minecraft.world.entity.player.Player player) {
        return true;
    }

    /** Assemblies step 5: right mouse on a tank or drain fills a Bellows piece's tank from it, before the block takes the click. */
    @Override
    public net.minecraft.world.InteractionResult onItemUseFirst(ItemStack stack, net.minecraft.world.item.context.UseOnContext ctx) {
        if (kind != ArtifactKind.BELLOWS || ctx.getPlayer() == null) return net.minecraft.world.InteractionResult.PASS;
        var be = ctx.getLevel().getBlockEntity(ctx.getClickedPos());
        if (be == null || !be.getCapability(net.minecraftforge.common.capabilities.ForgeCapabilities.FLUID_HANDLER, ctx.getClickedFace()).isPresent())
            return net.minecraft.world.InteractionResult.PASS;
        if (ctx.getPlayer() instanceof net.minecraft.server.level.ServerPlayer sp)
            return com.jams.relicforge.gun.GunService.drawFrom(sp, stack, ctx.getClickedPos(), ctx.getClickedFace())
                    ? net.minecraft.world.InteractionResult.SUCCESS : net.minecraft.world.InteractionResult.PASS;
        return net.minecraft.world.InteractionResult.SUCCESS; // the client sends it on; the server decides
    }

    /** Assemblies step 4c: held as its parts make it (client/gun/GunPoses), drawn from them (client/gun/GunModels). */
    @Override
    public void initializeClient(java.util.function.Consumer<net.minecraftforge.client.extensions.common.IClientItemExtensions> consumer) {
        consumer.accept(com.jams.relicforge.client.gun.GunPoses.extensions());
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        ArtifactTooltip.append(stack, tooltip, flag);
    }
}
