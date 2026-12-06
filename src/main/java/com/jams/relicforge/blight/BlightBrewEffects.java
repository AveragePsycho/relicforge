package com.jams.relicforge.blight;

import net.minecraft.world.phys.Vec3;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.alchemy.BlightBrews;
import com.jams.relicforge.core.blight.Strain;
import com.jams.relicforge.registry.AlchemyEffects;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * What Blight brews do in play ({@link BlightBrews}): Blightward takes some of the Blight's damage off, stops its resin
 * slowing and burning you, halves its threads' pull and shortens how far it notices you; Hive Taint (a corrupt brew's
 * cost) does the opposite. Blightward splashed on a creature still turning cures it, and sears a blighted one.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class BlightBrewEffects {
    private BlightBrewEffects() {}

    /** The Blightward a creature has (the brew's rank), or -1. */
    public static int ward(LivingEntity e) {
        MobEffectInstance i = e == null ? null : e.getEffect(AlchemyEffects.BLIGHTWARD.get());
        return i == null ? -1 : i.getAmplifier();
    }

    public static boolean tainted(LivingEntity e) {
        return e != null && e.hasEffect(AlchemyEffects.HIVE_TAINT.get());
    }

    /** How far the Blight notices {@code e}, times this. */
    public static double sense(LivingEntity e) {
        // A Mark (the Annex, step 7c) draws it from farther too.
        return BlightBrews.sense(tainted(e), ward(e) >= 0) * (Marks.marked(e) ? com.jams.relicforge.core.rank.Grafts.MARK_SENSE : 1);
    }

    /** How hard the Blight's threads pull {@code e}, times this. */
    public static double pull(LivingEntity e) {
        return ward(e) >= 0 ? BlightBrews.WARD_PULL : 1;
    }

    @SubscribeEvent
    public static void onHurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide || !(event.getSource().getEntity() instanceof Mob by)) return;
        Blight.State s = Blight.get(by);
        if (s == null || s.stage() < Strain.BLIGHTED) return;
        int ward = ward(victim);
        boolean taint = tainted(victim);
        if (ward < 0 && !taint) return;
        event.setAmount((float) (event.getAmount() * BlightBrews.hurt(taint, ward)));
    }

    /** Blightward splashed on {@code target}: a creature still turning is cured; a blighted one is seared. */
    public static void splashed(LivingEntity target, int tier, double strength, LivingEntity source) {
        if (!(target instanceof Mob mob) || !(mob.level() instanceof ServerLevel level)) return;
        Blight.State s = Blight.get(mob);
        if (s == null) return;
        if (s.stage() == Strain.INFECTED) {
            Blight.clear(mob);
            SceneFx.play(level, SceneVerb.RISE, SceneLook.CHITIN, new Vec3(mob.getX(), mob.getY() + mob.getBbHeight() * 0.6, mob.getZ()), 0.6f, 4); // was HAPPY_VILLAGER
            level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.ZOMBIE_VILLAGER_CURE, SoundSource.NEUTRAL, 0.6f, 1.4f);
            return;
        }
        double sear = BlightBrews.sear(tier) * strength * (BlightForms.lord(mob) ? 0.5 : 1);
        mob.hurt(mob.damageSources().indirectMagic(source, source), (float) sear);
        SceneFx.play(level, SceneVerb.PUFF, SceneLook.CHITIN, new Vec3(mob.getX(), mob.getY() + mob.getBbHeight() * 0.6, mob.getZ()), 0.6f, 10); // was WHITE_ASH
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.HOSTILE, 1f, 0.6f);
    }
}
