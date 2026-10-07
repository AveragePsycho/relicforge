package com.jams.relicforge.rank;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.role.RoleLoadout;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.network.VfxPacket;
import com.jams.relicforge.registry.ModEffects;
import com.jams.relicforge.role.Loadouts;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ToolActions;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Foresight, a Fabled boon (rf125, idea F6). The client shows incoming blows a beat early (a ghost of where
 * the attacker will be, a glint when it's about to swing: {@code client.vfx.ForesightFx}). Here: a shield
 * raised within the boon's window before a blow lands (counted from the moment it comes up, before vanilla's
 * own five-tick delay) turns it into a perfect parry: the blow does nothing, a melee attacker is stunned and
 * thrown back, and an arrow or other projectile is sent back the way it came, now yours.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Foresight {
    private Foresight() {}

    public static final String ID = "foresight";
    /** How long a perfect parry stuns, in ticks. */
    static final int STUN = 40;

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onAttack(LivingAttackEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        DamageSource source = event.getSource();
        if (source.is(DamageTypeTags.BYPASSES_SHIELD) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        RoleLoadout l = Loadouts.of(p);
        if (!l.has(ID) || !p.isUsingItem() || !p.getUseItem().canPerformAction(ToolActions.SHIELD_BLOCK)) return;
        int window = 5 + (int) Math.round(l.magnitude(ID));
        if (p.getTicksUsingItem() > window) return;
        Vec3 from = source.getSourcePosition();
        if (from == null) return;
        Vec3 look = p.getViewVector(1f);
        Vec3 to = from.subtract(p.position()).normalize();
        if (new Vec3(to.x, 0, to.z).dot(new Vec3(look.x, 0, look.z)) < 0.2) return; // only what you face
        event.setCanceled(true);
        Entity direct = source.getDirectEntity();
        if (direct instanceof Projectile proj) {
            proj.setDeltaMovement(proj.getDeltaMovement().scale(-1.2));
            proj.setOwner(p);
            proj.hurtMarked = true;
        } else if (source.getEntity() instanceof LivingEntity attacker) {
            attacker.addEffect(new MobEffectInstance(ModEffects.STUNNED.get(), STUN, 0, false, true));
            attacker.knockback(0.9, p.getX() - attacker.getX(), p.getZ() - attacker.getZ());
            attacker.hurtMarked = true;
        }
        Vec3 at = p.getEyePosition().add(to.scale(0.8)).add(0, -0.4, 0);
        com.jams.relicforge.core.relic.RelicGenome g = Loadouts.genome(p, l.boon(ID).slot());
        if (g != null) Visuals.send(p.serverLevel(), VfxPacket.Kind.PERFECT_PARRY, g, at, to, 1, 0);
        RelicSounds.play(p.level(), at.x, at.y, at.z, SoundEvents.ANVIL_PLACE, SoundSource.PLAYERS, 0.8f, 1.8f);
        RelicSounds.play(p.level(), at.x, at.y, at.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.2f, 1.6f);
    }
}
