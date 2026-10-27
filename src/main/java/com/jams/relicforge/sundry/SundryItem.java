package com.jams.relicforge.sundry;

import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.sundry.Chassis;
import com.jams.relicforge.core.sundry.SundryGenome;
import com.jams.relicforge.core.sundry.SundryRules;
import com.jams.relicforge.item.RelicItem;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * A sundry (design v2.1, S1-S16 all A): one item per chassis, each carrying a relic genome it fires as a relic of its rank,
 * paid in uses. How it's used is its body's: a figurine is set down, a packet thrown, a charge loosed, a ration eaten, a
 * fuse armed, a stone crushed, a lens held, a bell rung. Wear (crumbling, going dull, charging back) is {@link SundryWear}.
 */
public class SundryItem extends Item {
    /** How long eating a ration takes (vanilla food is 32). */
    public static final int RATION_TICKS = 24;
    /** A packet's throw. */
    static final float THROW_SPEED = 1.1f;

    private final Chassis chassis;

    public SundryItem(Chassis chassis, Properties properties) {
        super(properties);
        this.chassis = chassis;
    }

    public Chassis chassis() {
        return chassis;
    }

    /** Every sundry {@code p} carries: the inventory (hands included) and the Spatial Core's Kit. */
    public static List<ItemStack> carried(Player p) {
        List<ItemStack> out = new ArrayList<>();
        for (ItemStack s : p.getInventory().items) if (s.getItem() instanceof SundryItem) out.add(s);
        for (ItemStack s : p.getInventory().offhand) if (s.getItem() instanceof SundryItem) out.add(s);
        com.jams.relicforge.spatial.SpatialCore.get(p).ifPresent(core -> {
            for (int i = 0; i < com.jams.relicforge.spatial.SpatialCore.KIT; i++) {
                ItemStack s = core.getKit(i);
                if (s.getItem() instanceof SundryItem) out.add(s);
            }
        });
        return out;
    }

    /** Whether the client should let a use start (no word either way: the server decides and thunks). */
    private static boolean looksReady(Player p, ItemStack stack) {
        return p.getAbilities().instabuild || SundryNbt.uses(stack) > 0 && p.level().getGameTime() >= SundryNbt.readyAt(stack);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (chassis == Chassis.FIGURINE) return InteractionResultHolder.pass(stack); // set down on a block: useOn
        if (level.isClientSide) {
            if ((chassis == Chassis.RATION || chassis == Chassis.LENS) && looksReady(player, stack)) {
                player.startUsingItem(hand);
                return InteractionResultHolder.consume(stack);
            }
            return InteractionResultHolder.success(stack);
        }
        ServerPlayer p = (ServerPlayer) player;
        SundryGenome g = SundryNbt.fromStack(stack).orElse(null);
        if (g == null || !SundryCaster.free(p)) return InteractionResultHolder.fail(stack);
        if (chassis == Chassis.FUSE) {
            if (!SundryNbt.armed(stack) && !SundryWear.ready(p, stack)) return InteractionResultHolder.fail(stack);
            arm(p, stack, !SundryNbt.armed(stack));
            return InteractionResultHolder.consume(stack);
        }
        if (PocketWorks.stuck(stack)) return InteractionResultHolder.pass(stack); // a sticker goes on a door: useOn
        if (!SundryWear.ready(p, stack)) return InteractionResultHolder.fail(stack);
        return use(p, hand, stack, g) ? InteractionResultHolder.consume(stack) : InteractionResultHolder.fail(stack);
    }

    /**
     * A use from the hand or the Kit (S4 A): a packet thrown, a charge loosed, a stone crushed, a bell rung; a ration or a lens
     * held in the hand starts its use, from the Kit it goes at once (a ration eaten in a gulp, a lens held for one use).
     */
    boolean use(ServerPlayer p, @Nullable InteractionHand hand, ItemStack stack, SundryGenome g) {
        ServerLevel level = p.serverLevel();
        switch (chassis) {
            case RATION, LENS -> {
                if (hand != null) {
                    p.startUsingItem(hand);
                    return true;
                }
                if (chassis == Chassis.RATION) eat(p, stack, g);
                else SundryLens.loose(p, stack, g);
                return true;
            }
            case PACKET -> {
                ThrownSundry thrown = new ThrownSundry(level, p, stack.copyWithCount(1));
                thrown.shootFromRotation(p, p.getXRot(), p.getYRot(), 0, THROW_SPEED, 0.6f);
                level.addFreshEntity(thrown);
                level.playSound(null, p.blockPosition(), SoundEvents.SNOWBALL_THROW, SoundSource.PLAYERS, 0.7f, 0.6f);
            }
            case CHARGE -> {
                level.playSound(null, p.blockPosition(), SoundEvents.WITCH_THROW, SoundSource.PLAYERS, 0.8f, 0.9f);
                SundryCaster.fire(p, g.relic());
            }
            case STONE -> {
                level.sendParticles(ParticleTypes.CRIT, p.getX(), p.getEyeY() - 0.4, p.getZ(), 10, 0.2, 0.1, 0.2, 0.05);
                level.playSound(null, p.blockPosition(), SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.PLAYERS, 0.8f, 1.3f);
                SundryCaster.fire(p, g.relic());
            }
            case BELL -> {
                level.playSound(null, p.blockPosition(), SoundEvents.BELL_BLOCK, SoundSource.PLAYERS, 1.0f, 1.4f);
                SundryCaster.fire(p, g.relic());
            }
            case FIGURINE -> {
                // From the Kit, a figurine is set down at your feet, facing where you look.
                setDown(p, stack, g, Vec3.atBottomCenterOf(p.blockPosition()));
                return true;
            }
            case FUSE -> {
                arm(p, stack, !SundryNbt.armed(stack));
                return true;
            }
        }
        SundryWear.spend(p, stack, g);
        return true;
    }

    private static void arm(ServerPlayer p, ItemStack stack, boolean on) {
        SundryNbt.setArmed(stack, on);
        p.level().playSound(null, p.blockPosition(), on ? SoundEvents.FLINTANDSTEEL_USE : SoundEvents.FIRE_EXTINGUISH,
                SoundSource.PLAYERS, 0.7f, on ? 1.2f : 1.6f);
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        if (ctx.getPlayer() != null && PocketWorks.stuck(ctx.getItemInHand())) return PocketWorks.stick(ctx);
        if (chassis != Chassis.FIGURINE || ctx.getPlayer() == null) return InteractionResult.PASS;
        if (ctx.getLevel().isClientSide) return InteractionResult.SUCCESS;
        ServerPlayer p = (ServerPlayer) ctx.getPlayer();
        ItemStack stack = ctx.getItemInHand();
        SundryGenome g = SundryNbt.fromStack(stack).orElse(null);
        if (g == null || !SundryCaster.free(p) || !SundryWear.ready(p, stack)) return InteractionResult.FAIL;
        BlockPos at = ctx.getClickedPos().relative(ctx.getClickedFace());
        setDown(p, stack, g, Vec3.atBottomCenterOf(at));
        return InteractionResult.CONSUME;
    }

    /** A figurine set down: it grows (a puff, the grind of stone) and its relic goes off from where it stands. */
    private static void setDown(ServerPlayer p, ItemStack stack, SundryGenome g, Vec3 feet) {
        ServerLevel level = p.serverLevel();
        level.sendParticles(ParticleTypes.CLOUD, feet.x, feet.y + 0.3, feet.z, 12, 0.3, 0.2, 0.3, 0.02);
        level.sendParticles(new net.minecraft.core.particles.ItemParticleOption(ParticleTypes.ITEM, stack.copyWithCount(1)),
                feet.x, feet.y + 0.4, feet.z, 10, 0.2, 0.2, 0.2, 0.06);
        level.playSound(null, BlockPos.containing(feet), SoundEvents.STONE_PLACE, SoundSource.PLAYERS, 1f, 0.6f);
        level.playSound(null, BlockPos.containing(feet), SoundEvents.ARMOR_EQUIP_IRON, SoundSource.PLAYERS, 0.8f, 0.5f);
        SundryCaster.fireFrom(p, g.relic(), feet, p.getLookAngle());
        SundryWear.spend(p, stack, g);
    }

    /** A ration eaten: its boon lent for a while, or its buff cast on you; a little food besides. */
    static void eat(ServerPlayer p, ItemStack stack, SundryGenome g) {
        if (!SundryCaster.free(p)) return;
        if (g.relic().isPassive() && !g.relic().isActive()) Rations.lend(p, g.relic());
        else SundryCaster.fire(p, g.relic());
        p.getFoodData().eat(2, 0.3f);
        p.level().playSound(null, p.blockPosition(), SoundEvents.GENERIC_EAT, SoundSource.PLAYERS, 0.8f, 0.9f + p.getRandom().nextFloat() * 0.2f);
        SundryWear.spend(p, stack, g);
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return switch (chassis) {
            case RATION -> UseAnim.EAT;
            case LENS -> UseAnim.SPYGLASS;
            default -> UseAnim.NONE;
        };
    }

    @Override
    public int getUseDuration(ItemStack stack) {
        return switch (chassis) {
            case RATION -> RATION_TICKS;
            case LENS -> 72000;
            default -> 0;
        };
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
        if (chassis == Chassis.RATION && entity instanceof ServerPlayer p) SundryNbt.fromStack(stack).ifPresent(g -> eat(p, stack, g));
        return stack;
    }

    @Override
    public void onUseTick(Level level, LivingEntity entity, ItemStack stack, int remaining) {
        if (chassis != Chassis.LENS || !(entity instanceof ServerPlayer p)) return;
        SundryGenome g = SundryNbt.fromStack(stack).orElse(null);
        if (g == null) {
            p.stopUsingItem();
            return;
        }
        int held = getUseDuration(stack) - remaining;
        if (!SundryLens.held(p, stack, g, held)) p.stopUsingItem();
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (level.isClientSide || level.getGameTime() % 20 != Math.floorMod(slot, 20)) return;
        if (SundryNbt.uses(stack) >= SundryNbt.maxUses(stack) && SundryNbt.chargeFrom(stack) <= 0) return;
        SundryNbt.fromStack(stack).ifPresent(g -> {
            if (SundryRules.reusable(g.rarity())) SundryWear.tick(stack, level, g);
        });
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return SundryNbt.armed(stack);
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return false; // uses are pips on the icon (client.sundry.SundryDecorator)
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
        return slotChanged || oldStack.getItem() != newStack.getItem(); // a use spent or back isn't a new item
    }

    @Override
    public Component getName(ItemStack stack) {
        SundryGenome g = SundryNbt.fromStack(stack).orElse(null);
        if (g == null) return super.getName(stack);
        if (g.isSetPiece()) return Component.translatable("sundry.relicforge." + g.setPiece().replace(':', '.')).withStyle(RelicItem.style(g.relic()));
        return Component.translatable("item.relicforge.sundry_" + chassis.id() + ".named", g.relic().name()).withStyle(RelicItem.style(g.relic()));
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        SundryGenome g = SundryNbt.fromStack(stack).orElse(null);
        if (g == null) {
            tooltip.add(Component.translatable("tooltip.relicforge.sundry.blank").withStyle(ChatFormatting.DARK_GRAY));
            return;
        }
        Rarity r = g.rarity();
        tooltip.add(Component.translatable("tooltip.relicforge.sundry.rank", Component.translatable(RelicItem.rankKey(g.relic())),
                Component.translatable("item.relicforge.sundry_" + chassis.id())).withStyle(RelicItem.style(g.relic())));
        int uses = SundryNbt.uses(stack);
        tooltip.add(Component.translatable("tooltip.relicforge.sundry.uses", uses, SundryNbt.maxUses(stack)).withStyle(ChatFormatting.GRAY));
        if (uses <= 0 && SundryRules.wear(r) == SundryRules.Wear.DULL) {
            tooltip.add(Component.translatable("tooltip.relicforge.sundry.dull").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
        }
        if (SundryNbt.armed(stack)) tooltip.add(Component.translatable("tooltip.relicforge.sundry.armed").withStyle(ChatFormatting.GOLD));
        if (g.wound()) tooltip.add(Component.translatable("tooltip.relicforge.sundry.wound").withStyle(ChatFormatting.GOLD));
        boolean known = g.made() || com.jams.relicforge.client.sundry.ClientSundries.knows(SundryKnowledge.kind(g.relic()));
        if (!known) {
            tooltip.add(Component.translatable("tooltip.relicforge.sundry.unknown").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
            return;
        }
        RelicItem.parts(g.relic(), tooltip);
        RelicItem.explain(g.relic(), tooltip);
    }
}
