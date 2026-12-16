package com.jams.relicforge.city.goods;

import com.jams.relicforge.alchemy.AlchemyService;
import com.jams.relicforge.city.BloomCare;
import com.jams.relicforge.city.CitySpawns;
import com.jams.relicforge.effect.Wounds;
import com.jams.relicforge.registry.ModEffects;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * City medicine (thread D): dressings, pills and the serum. Held use applies it to yourself. Bottles and packets hold
 * several uses ({@link Uses}); the bar shows what is left. Nothing in the tooltip says what any of it does: a bleed
 * stops, the hurt eases, the cough goes quiet.
 */
public class GoodsMedicineItem extends Item {
    public enum Kind {
        RAG(20, 1), BANDAGE(50, 1), FIELD_DRESSING(50, 1), ANTISEPTIC(30, 4), PAINKILLERS(20, 8), ANTIFUNGAL(20, 6),
        CHARCOAL(20, 6), SUTURE(100, 3), SERUM(30, 1);

        final int ticks, uses;

        Kind(int ticks, int uses) {
            this.ticks = ticks;
            this.uses = uses;
        }

        boolean pills() {
            return this == PAINKILLERS || this == ANTIFUNGAL || this == CHARCOAL;
        }
    }

    /** Painkillers: three taken within this many ticks bring Nausea. */
    public static final int PILL_WINDOW = 6000;
    private static final String PILLS = "relicforge_pills", SUTURE_AT = "relicforge_suture_at";

    private final Kind kind;

    public GoodsMedicineItem(Properties p, Kind kind) {
        super(p);
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }

    @Override
    public int getUseDuration(ItemStack stack) {
        return kind.ticks;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return kind.pills() ? UseAnim.EAT : UseAnim.NONE;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (kind == Kind.SUTURE) player.getPersistentData().put(SUTURE_AT, Vec3Tag.write(player.position()));
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(player.getItemInHand(hand));
    }

    @Override
    public void onUseTick(Level level, LivingEntity who, ItemStack stack, int left) {
        // A suture needs you standing still: walking off pulls the needle out.
        if (kind == Kind.SUTURE && !level.isClientSide() && who instanceof Player p) {
            Vec3 at = Vec3Tag.read(p.getPersistentData().getCompound(SUTURE_AT));
            if (at != null && at.distanceToSqr(p.position()) > 0.25) p.stopUsingItem();
        }
        if (!level.isClientSide() && left % 16 == 0) level.playSound(null, who.blockPosition(), sound(), SoundSource.PLAYERS, 0.4f, 1.2f);
    }

    private SoundEvent sound() {
        return switch (kind) {
            case PAINKILLERS, ANTIFUNGAL, CHARCOAL -> SoundEvents.GENERIC_EAT;
            case ANTISEPTIC -> SoundEvents.BOTTLE_EMPTY;
            case SERUM -> SoundEvents.ARMOR_EQUIP_LEATHER;
            default -> SoundEvents.WOOL_HIT;
        };
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity who) {
        if (level.isClientSide() || !(who instanceof ServerPlayer p)) return stack;
        apply(p, level);
        level.playSound(null, p.blockPosition(), kind == Kind.SERUM ? SoundEvents.BEE_STING : SoundEvents.WOOL_PLACE, SoundSource.PLAYERS, 0.5f, 1.0f);
        if (p.getAbilities().instabuild) return stack;
        if (kind.uses > 1) return Uses.spend(stack, kind.uses);
        stack.shrink(1);
        return stack;
    }

    private void apply(ServerPlayer p, Level level) {
        switch (kind) {
            case RAG -> {
                Wounds.treat(p, Wounds.Kind.LACERATE);
                p.heal(2);
                // A dirty strip in a city can carry the Bloom in.
                if (CitySpawns.inCity(level, p.blockPosition()) && level.getRandom().nextFloat() < 0.2f) BloomCare.expose(p);
            }
            case BANDAGE -> {
                Wounds.treat(p, Wounds.Kind.LACERATE);
                p.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 200, 1));
            }
            case FIELD_DRESSING -> {
                Wounds.treat(p, Wounds.Kind.LACERATE);
                Wounds.treat(p, Wounds.Kind.GRIEVOUS);
                p.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 160, 2));
            }
            case ANTISEPTIC -> BloomCare.clean(p);
            case PAINKILLERS -> {
                p.addEffect(new MobEffectInstance(ModEffects.DULLED.get(), 1200, 0));
                p.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
                p.removeEffect(MobEffects.WEAKNESS);
                p.removeEffect(MobEffects.DIG_SLOWDOWN);
                if (pills(p, level.getGameTime()) >= 3) p.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 200, 0));
            }
            case ANTIFUNGAL -> BloomCare.hold(p, 12000);
            case CHARCOAL -> {
                p.removeEffect(MobEffects.POISON);
                p.removeEffect(MobEffects.HUNGER);
                AlchemyService.purge(p, 1 / 3.0);
                BloomCare.quietCough(p, 6000);   // the Bloom cough stays quiet 5 min (rules doc)
                BloomCare.quietCough(p, 6000);   // the Bloom's cough stays down for five minutes
            }
            case SUTURE -> {
                Wounds.treat(p, Wounds.Kind.LACERATE);
                Wounds.treat(p, Wounds.Kind.GRIEVOUS);
                p.heal(20);
            }
            case SERUM -> {
                BloomCare.cure(p);
                p.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 2400, 0));
            }
        }
    }

    /** Records a painkiller taken now and answers how many were taken within {@link #PILL_WINDOW}. */
    static int pills(Player p, long now) {
        CompoundTag data = p.getPersistentData();
        ListTag kept = new ListTag();
        for (var t : data.getList(PILLS, net.minecraft.nbt.Tag.TAG_LONG)) {
            long at = ((LongTag) t).getAsLong();
            if (now - at < PILL_WINDOW && at <= now) kept.add(LongTag.valueOf(at));
        }
        kept.add(LongTag.valueOf(now));
        data.put(PILLS, kept);
        return kept.size();
    }

    // --- uses left, on the bar -------------------------------------------------------------------------------

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return kind.uses > 1 && Uses.left(stack, kind.uses) < kind.uses;
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        return Uses.width(stack, kind.uses);
    }

    @Override
    public int getBarColor(ItemStack stack) {
        return 0xC8D0C0;
    }

    /** Antiseptic gives a use to the bandages it makes and stays in the grid. */
    @Override
    public boolean hasCraftingRemainingItem(ItemStack stack) {
        return kind == Kind.ANTISEPTIC;
    }

    @Override
    public ItemStack getCraftingRemainingItem(ItemStack stack) {
        if (kind != Kind.ANTISEPTIC) return ItemStack.EMPTY;
        return Uses.spend(stack.copyWithCount(1), kind.uses);
    }

    /** A position kept in a tag. */
    static final class Vec3Tag {
        static CompoundTag write(Vec3 v) {
            CompoundTag t = new CompoundTag();
            t.putDouble("x", v.x);
            t.putDouble("y", v.y);
            t.putDouble("z", v.z);
            return t;
        }

        static Vec3 read(CompoundTag t) {
            return t.contains("x") ? new Vec3(t.getDouble("x"), t.getDouble("y"), t.getDouble("z")) : null;
        }
    }
}
