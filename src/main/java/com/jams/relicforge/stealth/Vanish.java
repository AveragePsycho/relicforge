package com.jams.relicforge.stealth;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastingService;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.VanishPacket;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Invisibility (rf100): a {@code vanish} relic switched on hides you completely, armour, held items and
 * all, for as long as it stays on and its Mana holds out (Jams: "until you strike"). Striking, shooting
 * or casting any other relic reveals you and switches it off. Creatures can't pick you out from more
 * than {@link #NOTICE} blocks away, and drop you if they're already further. Watchers draw only a shimmer
 * of bent air when you move and your footprints in soft ground ({@code client.form.ClientVanish}).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Vanish {
    private Vanish() {}

    /** Creatures closer than this still notice you (they can hear you breathe). */
    public static final double NOTICE = 2.5;

    private static final Set<UUID> HIDDEN = new HashSet<>();

    public static boolean hidden(LivingEntity e) {
        return e instanceof ServerPlayer && HIDDEN.contains(e.getUUID());
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) return;
        boolean want = player.isAlive() && !player.isSpectator()
                && SpatialCore.get(player).map(core -> slot(core) >= 0).orElse(false);
        boolean was = HIDDEN.contains(player.getUUID());
        if (want != was) {
            if (want) HIDDEN.add(player.getUUID());
            else HIDDEN.remove(player.getUUID());
            ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player), new VanishPacket(player.getId(), want));
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    want ? SoundEvents.ILLUSIONER_MIRROR_MOVE : SoundEvents.ILLUSIONER_PREPARE_BLINDNESS, SoundSource.PLAYERS, 0.7f,
                    want ? 1.2f : 1.5f);
            if (!want) player.removeEffect(MobEffects.INVISIBILITY);
        }
        if (!want) return;
        if (player.tickCount % 20 == 0 || !was) {
            player.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 40, 0, false, false, false));
            shake(player);
        }
    }

    /** Creatures further than {@link #NOTICE} that are after you lose you. */
    private static void shake(ServerPlayer player) {
        for (Mob m : player.serverLevel().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(32), m -> m.getTarget() == player)) {
            if (m.distanceTo(player) > NOTICE) {
                m.setTarget(null);
                m.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.ATTACK_TARGET);
            }
        }
    }

    private static int slot(SpatialCore core) {
        for (int i = 0; i < SpatialCore.SEATS; i++) {
            RelicGenome g = core.genome(i);
            if (g != null && core.isToggled(i) && g.delivery().equals("vanish")) return i;
        }
        return -1;
    }

    /** Reveals the player (they struck, shot or cast something else); casting the vanish relic itself is its own off switch. */
    public static void reveal(ServerPlayer player, int keepSlot) {
        if (!HIDDEN.contains(player.getUUID())) return;
        SpatialCore.get(player).ifPresent(core -> {
            int slot = slot(core);
            if (slot < 0 || slot == keepSlot) return;
            CastingService.switchOff(player, core, slot);
            player.displayClientMessage(Component.translatable("message.relicforge.vanish.revealed").withStyle(ChatFormatting.GRAY), true);
        });
    }

    @SubscribeEvent
    public static void onMelee(AttackEntityEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && HIDDEN.contains(p.getUUID()) && event.getTarget() instanceof net.minecraft.world.entity.LivingEntity)
            com.jams.relicforge.advancement.CodeAdvancements.award(p, "relics/vanish");
        if (event.getEntity() instanceof ServerPlayer p) reveal(p, -1);
    }

    @SubscribeEvent
    public static void onShot(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || event.loadedFromDisk() || !(event.getEntity() instanceof Projectile proj)
                || proj instanceof com.jams.relicforge.entity.RelicProjectile) return;
        if (proj.getOwner() instanceof ServerPlayer p) reveal(p, -1);
    }

    @SubscribeEvent
    public static void onTarget(LivingChangeTargetEvent event) {
        if (event.getNewTarget() instanceof ServerPlayer p && HIDDEN.contains(p.getUUID())
                && event.getEntity().distanceTo(p) > NOTICE) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getTarget() instanceof ServerPlayer p && HIDDEN.contains(p.getUUID()) && event.getEntity() instanceof ServerPlayer watcher) {
            ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> watcher), new VanishPacket(p.getId(), true));
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        HIDDEN.remove(event.getEntity().getUUID());
    }

    public static void clear() {
        HIDDEN.clear();
    }
}
