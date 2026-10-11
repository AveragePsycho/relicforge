package com.jams.relicforge.bearer;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Casters;
import com.jams.relicforge.cast.Conjured;
import com.jams.relicforge.cast.Conjuring;
import com.jams.relicforge.cast.EffectRunner;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.conjure.ConjuredSpec;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.item.ConjuredItem;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * Conjuring, the way a mob does it. A player gets an item to use as they like; a mob uses it at
 * once: wielded forms go into its hand for their lifetime (its own blows deliver the relic, see
 * {@link BearerEvents}), throwables and bows are loosed at the target, traps are set at its feet
 * and structures rise in front of it.
 */
public final class BearerArms {
    private BearerArms() {}

    @Nullable
    public static ConjuredSpec spec(RelicGenome g) {
        if (!g.hasForm() || ModItems.conjured(g.form()) == null) return null;
        return ConjuredSpec.of(g, RelicContent.pool());
    }

    /** A mob's conjured weapon that it is holding: its own, not one it picked up. */
    public static boolean holdsOwn(Mob mob) {
        ItemStack held = mob.getMainHandItem();
        return ConjuredItem.isConjured(held) && mob.getUUID().equals(ConjuredItem.owner(held));
    }

    /** Wielded forms that a mob swings; bows are shot instead. */
    public static boolean wields(ConjuredSpec spec) {
        return spec.kind() == ConjuredSpec.Kind.WIELDED && !spec.form().equals("bow");
    }

    public static void conjure(CastContext ctx) {
        if (!(ctx.caster() instanceof Mob mob)) return;
        RelicGenome g = ctx.genome();
        ConjuredSpec spec = spec(g);
        Item item = ModItems.conjured(g.form());
        if (spec == null || item == null) return;
        ServerLevel level = ctx.level();
        Vec3 hand = Casters.hand(mob);

        if (wields(spec)) {
            RelicBearer b = RelicBearer.get(mob).orElse(null);
            if (b == null) return;
            long now = level.getGameTime();
            if (!holdsOwn(mob) && b.stashed.isEmpty()) b.stashed = mob.getMainHandItem().copy();
            ItemStack stack = ConjuredItem.create(item, g, mob.getUUID(), now, spec.lifetimeTicks(), ctx.intensity(), spec.charges());
            mob.setItemSlot(EquipmentSlot.MAINHAND, stack);
            b.conjuredUntil = now + spec.lifetimeTicks();
            Visuals.conjure(level, g, hand, ctx.look());
            com.jams.relicforge.effect.RelicSounds.play(level, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.HOSTILE, 1f, 1.1f);
            return;
        }

        switch (spec.kind()) {
            case WIELDED, THROWABLE -> {
                boolean bow = spec.form().equals("bow");
                Visuals.conjure(level, g, hand, ctx.look());
                // As a player throws or looses it (the shot's count and share, extra targets, a split). The bow's or
                // throw's share is already in hitIntensity (rf257: it was counted twice).
                com.jams.relicforge.cast.ConjuredForms.throwShots(ctx, ctx.look(), ctx.intensity() * spec.hitIntensity(), 1.0);
                boolean lobbed = spec.form().equals("flask") || spec.form().equals("grenade");
                com.jams.relicforge.effect.RelicSounds.play(level, mob.getX(), mob.getY(), mob.getZ(),
                        bow ? SoundEvents.ARROW_SHOOT : lobbed ? SoundEvents.SPLASH_POTION_THROW : SoundEvents.TRIDENT_THROW,
                        SoundSource.HOSTILE, 1f, 1f);
            }
            case TRAP -> {
                Vec3 at = Targeting.blockEnd(ctx, ctx.eye(), ctx.look(), ctx.profile().range());
                Conjuring.trap(ctx, at);
            }
            case PLACEABLE -> {
                Vec3 at = Targeting.blockEnd(ctx, ctx.eye(), ctx.look(), Math.min(ctx.profile().range(), 8));
                Targeting.Hit hit = Conjuring.wall(ctx, at, ctx.look());
                EffectRunner.resolve(ctx, hit.targets(), hit.point(), hit.avoidCenter());
            }
        }
    }

    /** Dissolves a mob's conjured weapon when its time is up (or after a reload) and gives back what it held. */
    static void tick(Mob mob, RelicBearer b) {
        if (!(mob.level() instanceof ServerLevel level)) return;
        boolean own = holdsOwn(mob);
        if (own && (b.conjuredUntil == Long.MIN_VALUE || level.getGameTime() > b.conjuredUntil)) {
            ItemStack held = mob.getMainHandItem();
            boolean expired = b.conjuredUntil != Long.MIN_VALUE;
            mob.setItemSlot(EquipmentSlot.MAINHAND, b.stashed);
            Conjured.dissolve(level, held.copy(), mob, expired);
            b.stashed = ItemStack.EMPTY;
            b.conjuredUntil = Long.MIN_VALUE;
        } else if (!own && !b.stashed.isEmpty() && mob.getMainHandItem().isEmpty()) {
            mob.setItemSlot(EquipmentSlot.MAINHAND, b.stashed);
            b.stashed = ItemStack.EMPTY;
            b.conjuredUntil = Long.MIN_VALUE;
        }
    }

    /** On death, the mob drops what it really held, not the conjuring. */
    static void restore(Mob mob, RelicBearer b) {
        if (holdsOwn(mob) || (mob.getMainHandItem().isEmpty() && !b.stashed.isEmpty())) {
            mob.setItemSlot(EquipmentSlot.MAINHAND, b.stashed);
            b.stashed = ItemStack.EMPTY;
            b.conjuredUntil = Long.MIN_VALUE;
        }
    }
}
