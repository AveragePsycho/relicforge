package com.jams.relicforge.effect;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.registry.ModDamageTypes;
import com.jams.relicforge.variant.VariantHealth;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ICapabilityProvider;
import net.minecraftforge.common.capabilities.RegisterCapabilitiesEvent;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.event.AttachCapabilitiesEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.living.LivingKnockBackEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;

@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class AfflictionEvents {
    private AfflictionEvents() {}

    private static final ResourceLocation ID = RelicForge.id("afflictions");

    @Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class ModBus {
        private ModBus() {}

        @SubscribeEvent
        public static void registerCapabilities(RegisterCapabilitiesEvent event) {
            event.register(Afflictions.class);
        }
    }

    /** Not serialisable on purpose: afflictions don't survive a reload. */
    private static final class Provider implements ICapabilityProvider {
        private final LazyOptional<Afflictions> optional = LazyOptional.of(Afflictions::new);

        @Override
        public <T> LazyOptional<T> getCapability(Capability<T> cap, @Nullable Direction side) {
            return Afflictions.CAPABILITY.orEmpty(cap, optional);
        }
    }

    @SubscribeEvent
    public static void attach(AttachCapabilitiesEvent<Entity> event) {
        if (event.getObject() instanceof LivingEntity) {
            Provider provider = new Provider();
            event.addCapability(ID, provider);
            event.addListener(provider.optional::invalidate);
        }
    }

    @SubscribeEvent
    public static void tick(LivingEvent.LivingTickEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide()) return;
        Afflictions.get(entity).ifPresent(a -> {
            if (!a.isEmpty()) AfflictionService.tick(entity, a);
            StackSync.tick(entity, a);
        });
    }

    /** A player starts seeing a creature: its stacks show at once (rf71). */
    @SubscribeEvent
    public static void startTracking(net.minecraftforge.event.entity.player.PlayerEvent.StartTracking event) {
        if (event.getTarget() instanceof LivingEntity living && event.getEntity() instanceof net.minecraft.server.level.ServerPlayer player) {
            StackSync.sendTo(player, living);
        }
    }

    /** Sunder raises all incoming damage; fire thaws a Prison. Runs after the variant conversion. */
    @SubscribeEvent
    public static void hurt(LivingHurtEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide()) return;
        Afflictions.get(entity).ifPresent(a -> {
            if (a.sunderTicks > 0) event.setAmount((float) (event.getAmount() * a.sunderMultiplier));
            if (a.prisonTicks > 0 && (event.getSource().is(DamageTypeTags.IS_FIRE)
                    || event.getSource().is(ModDamageTypes.SCALDING))) {
                AfflictionService.onFireDamage(entity, a, event.getAmount() * VariantHealth.density(entity));
            }
        });
    }

    /** Prisoners can't be knocked around. */
    @SubscribeEvent
    public static void knockback(LivingKnockBackEvent event) {
        if (AfflictionService.imprisoned(event.getEntity())) event.setCanceled(true);
    }
}
