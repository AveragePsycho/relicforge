package com.jams.relicforge.sigil;

import com.google.common.collect.ImmutableMultimap;
import com.jams.relicforge.artifact.ArtifactItem;
import com.jams.relicforge.artifact.ArtifactNbt;
import com.jams.relicforge.core.artifact.ArtifactProfile;
import com.jams.relicforge.core.artifact.SigilProfile;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.ForgeMod;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * Sigil powers the rule language can't say (rf270, {@link com.jams.relicforge.core.artifact.SigilDef#POWERS}).
 *
 * <p><b>grow</b> (the Colossus): Invoke Sigil with the weapon in hand toggles it grown. Grown, it is drawn at
 * bigger (the {@code relicforge:grown} model property: 1.7 times in third person, 1.35 in first), hits for {@code damage} more, reaches
 * {@code reach} blocks further, swings {@code speed} slower, and every blow that lands cuts everything within
 * {@code sweep} blocks of what it hit for {@code share} of the blow. The state rides on the stack, so it stays grown
 * when put away; a piece whose grow stone is gone forgets it.
 */
public final class SigilPowers {
    private SigilPowers() {}

    /** On the stack (outside the genome, so the profile cache isn't split by it): the weapon is grown. */
    public static final String GROWN = "RelicforgeGrown";

    static final UUID GROW_DAMAGE = UUID.fromString("b1f4b0a2-2c6f-4c2e-9f3e-5a1c0de76701");
    static final UUID GROW_SPEED = UUID.fromString("b1f4b0a2-2c6f-4c2e-9f3e-5a1c0de76702");
    static final UUID GROW_REACH = UUID.fromString("b1f4b0a2-2c6f-4c2e-9f3e-5a1c0de76703");

    /** The grow stone set in a piece, or null. */
    @Nullable
    public static SigilProfile growStone(@Nullable ArtifactProfile p) {
        if (p == null) return null;
        for (SigilProfile sp : p.sigils()) if (sp.def().power().equals("grow")) return sp;
        return null;
    }

    /** Whether a stack is a grown weapon (it has the flag, and still has the stone). */
    public static boolean grown(ItemStack stack) {
        if (stack.isEmpty() || !(stack.getItem() instanceof ArtifactItem) || stack.getTag() == null || !stack.getTag().getBoolean(GROWN)) {
            return false;
        }
        return growStone(ArtifactNbt.profile(stack)) != null;
    }

    /** The least time between two grow toggles. */
    static final int TOGGLE_TICKS = 10;
    /** The colour a sigil weapon's moments are drawn in (core.visual.PowerCue SIGIL_*). */
    private static final int STEEL = 0xB8D0F0;
    private static final java.util.Map<UUID, Long> LAST_TOGGLE = new java.util.HashMap<>();

    /** Invoke with a grow weapon in hand: flip it. True if the held piece has the power. */
    public static boolean toggleGrow(ServerPlayer player) {
        ItemStack held = player.getMainHandItem();
        if (!(held.getItem() instanceof ArtifactItem)) return false;
        if (growStone(ArtifactNbt.profile(held)) == null) return false;
        long t = player.level().getGameTime();
        Long last = LAST_TOGGLE.get(player.getUUID());
        if (last != null && t - last >= 0 && t - last < TOGGLE_TICKS) return true; // a held key or a macro: once a half second
        LAST_TOGGLE.put(player.getUUID(), t);
        boolean now = !held.getOrCreateTag().getBoolean(GROWN);
        held.getOrCreateTag().putBoolean(GROWN, now);
        ServerLevel level = player.serverLevel();
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                now ? SoundEvents.ANVIL_LAND : SoundEvents.ARMOR_EQUIP_NETHERITE, SoundSource.PLAYERS, now ? 0.6f : 0.9f, now ? 0.55f : 0.8f);
        var at = player.getEyePosition().add(player.getLookAngle().scale(0.8));
        com.jams.relicforge.cast.Visuals.tinted(level, STEEL, com.jams.relicforge.core.visual.PowerCue.SIGIL_GROW, at.add(0, -0.3, 0), at, 0, now ? 1 : 0);
        return true;
    }

    /** A grown weapon's extra numbers, as the item's own modifiers in the main hand (artifact.ArtifactItem). */
    public static void modifiers(ItemStack stack, ArtifactProfile p, ImmutableMultimap.Builder<Attribute, AttributeModifier> b) {
        if (!grown(stack)) return;
        SigilProfile sp = growStone(p);
        if (sp == null) return;
        double damage = p.number("damage") * sp.def().param("damage", 0.5);
        double speed = p.number("speed") * sp.def().param("speed", -0.2);
        double reach = sp.def().param("reach", 1.5);
        if (damage != 0) b.put(Attributes.ATTACK_DAMAGE, new AttributeModifier(GROW_DAMAGE, "Sigil: grown", damage, AttributeModifier.Operation.ADDITION));
        if (speed != 0) b.put(Attributes.ATTACK_SPEED, new AttributeModifier(GROW_SPEED, "Sigil: grown", speed, AttributeModifier.Operation.ADDITION));
        if (reach != 0) b.put(ForgeMod.ENTITY_REACH.get(), new AttributeModifier(GROW_REACH, "Sigil: grown", reach, AttributeModifier.Operation.ADDITION));
    }

    private static boolean sweeping;

    /** Whether the hurt being dealt is a grown weapon's sweep (stats.StatEvents doesn't crit or fire blow rules on it). */
    public static boolean sweeping() {
        return sweeping;
    }

    /** A melee blow landed (stats.StatEvents): a grown weapon cuts everything around what it hit. */
    public static void melee(ServerPlayer attacker, LivingEntity victim, float amount) {
        if (sweeping || amount <= 0) return;
        ItemStack held = attacker.getMainHandItem();
        if (!grown(held)) return;
        SigilProfile sp = growStone(ArtifactNbt.profile(held));
        if (sp == null) return;
        double radius = sp.def().param("sweep", 3.0);
        float share = (float) (amount * sp.def().param("share", 0.45));
        ServerLevel level = attacker.serverLevel();
        sweeping = true;
        try {
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, victim.getBoundingBox().inflate(radius, 1, radius))) {
                if (e == attacker || e == victim || !e.isAlive() || e.isAlliedTo(attacker)) continue;
                if (!com.jams.relicforge.support.Allies.pvp(attacker, e)) continue;
                if (e instanceof net.minecraft.world.entity.TamableAnimal t && t.isOwnedBy(attacker)) continue;
                if (e.distanceToSqr(victim) > radius * radius) continue;
                e.hurt(attacker.damageSources().playerAttack(attacker), share);
            }
        } finally {
            sweeping = false;
        }
        var c = victim.position();
        com.jams.relicforge.cast.Visuals.tinted(level, STEEL, com.jams.relicforge.core.visual.PowerCue.SIGIL_SWEEP, c.add(0, victim.getBbHeight() * 0.5, 0), attacker.getBoundingBox().getCenter(), (float) radius, 0);
        level.playSound(null, c.x, c.y, c.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0f, 0.6f);
    }
}
