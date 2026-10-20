package com.jams.relicforge.form;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.Movement;
import com.jams.relicforge.core.form.VeilForm;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.network.FormFxPacket;
import com.jams.relicforge.network.FormPacket;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.registry.ModDamageTypes;
import com.jams.relicforge.stats.StatEffects;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeMod;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Intangible forms on the server (rf87). Forms are parries, never a state (Jams): a {@code veil} cast or a
 * {@code phase} payload slips the player into one for 2.5 to 3.5 seconds ({@link VeilForm#parryTicks}),
 * then no new parry for {@link VeilForm#PARRY_COOLDOWN}. A veil's parry strikes back once: the first
 * creature whose blow passes through takes the relic's payloads. Every tick the wanted form is worked out
 * and the player's state follows it, so a parry ends however it ends (time, a strike, death, logout).
 *
 * In a form: attacks pass through unless they carry its bane ({@link VeilForm#hurtBy}) or ignore
 * invulnerability; melee, shooting, throwing or casting another relic breaks it; mobs can't pick you
 * as a new target and drop an old one after {@link VeilForm#FORGET_TICKS}. Speed and gravity follow the
 * form, the gaseous form is a small box ({@link FormShapes}), and the lightning form zips when sprinting.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class FormService {
    private FormService() {}

    private static final UUID SPEED_ID = UUID.fromString("6f1d8a0e-5c1b-4d1e-9f6a-80a1f0c0f001");
    private static final UUID GRAVITY_ID = UUID.fromString("6f1d8a0e-5c1b-4d1e-9f6a-80a1f0c0f002");

    /** A form a player is in: which, from which relic, since when ({@code slot} is always -1 since forms became parries). */
    private record State(VeilForm form, long seed, int rarity, List<String> elements, int slot, long since) {
        boolean same(State o) {
            return o != null && o.form == form && o.seed == seed && o.slot == slot;
        }
    }

    /** A parry's form (a veil cast or a phase payload), held until {@code until}. */
    private record Phase(VeilForm form, RelicGenome genome, long until) {}

    private static final Map<UUID, State> ACTIVE = new HashMap<>();
    private static final Map<UUID, Phase> PHASES = new HashMap<>();
    private static final Map<UUID, Long> LAST_MISS = new HashMap<>();
    private static final Map<UUID, Long> LAST_ZIP = new HashMap<>();
    /** When each player's last parry ended (or was broken): the next waits {@link VeilForm#PARRY_COOLDOWN}. */
    private static final Map<UUID, Long> PARRY_ENDED = new HashMap<>();
    /** Players whose current parry has already struck back at an attacker. */
    private static final java.util.Set<UUID> RIPOSTED = new java.util.HashSet<>();

    @Nullable
    public static VeilForm formOf(Player p) {
        State s = ACTIVE.get(p.getUUID());
        return s == null ? null : s.form;
    }

    public static boolean inForm(LivingEntity e) {
        return e instanceof Player p && !p.level().isClientSide() && ACTIVE.containsKey(p.getUUID());
    }

    /**
     * A parry: {@code ticks} in the form the relic's element picks. Never renewed or stacked: one parry
     * at a time, and none until {@link VeilForm#PARRY_COOLDOWN} after the last ended, so forms can't be
     * chained into lasting immunity.
     */
    public static void phase(ServerPlayer player, RelicGenome genome, int ticks) {
        UUID id = player.getUUID();
        long now = player.level().getGameTime();
        if (PHASES.containsKey(id)) return;
        Long ended = PARRY_ENDED.get(id);
        if (ended != null && now - ended < VeilForm.PARRY_COOLDOWN) return;
        PHASES.put(id, new Phase(VeilForm.of(genome.elements()), genome, now + ticks));
        RIPOSTED.remove(id);
        update(player);
    }

    /** Breaks the player's form (they struck out or cast something): the parry ends at once. */
    public static void breakForm(ServerPlayer player, int keepSlot, boolean byCast) {
        State s = ACTIVE.get(player.getUUID());
        if (s == null) return;
        PHASES.remove(player.getUUID());
        update(player);
        player.displayClientMessage(Component.translatable(byCast ? "message.relicforge.veil.broken_cast" : "message.relicforge.veil.broken")
                .withStyle(ChatFormatting.GRAY), true);
    }

    // --- following the wanted form -------------------------------------------------------------

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) return;
        if (!ACTIVE.containsKey(player.getUUID()) && !PHASES.containsKey(player.getUUID())) return;
        update(player);
        State s = ACTIVE.get(player.getUUID());
        if (s == null) return;
        long now = player.level().getGameTime();
        if (s.form.gravity < 1) player.fallDistance = 0;
        if (s.form == VeilForm.LIGHTNING && player.isSprinting()) zip(player, now);
        if (now % 10 == 0) shake(player, s, now);
    }

    private static void update(ServerPlayer player) {
        UUID id = player.getUUID();
        long now = player.level().getGameTime();
        State want = null;
        if (player.isAlive()) {
            Phase ph = PHASES.get(id);
            if (ph != null && ph.until > now) {
                RelicGenome g = ph.genome;
                want = new State(ph.form, g.seed(), g.rarity().ordinal(), g.elements(), -1, now);
            } else PHASES.remove(id);
        } else PHASES.remove(id);
        State had = ACTIVE.get(id);
        if (had != null && want == null) PARRY_ENDED.put(id, now);
        if (want == null ? had == null : want.same(had)) return;
        if (want == null) ACTIVE.remove(id);
        else ACTIVE.put(id, had != null && had.form == want.form ? new State(want.form, want.seed, want.rarity, want.elements, want.slot, had.since) : want);
        apply(player, want == null ? null : want.form);
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player), packet(player, ACTIVE.get(id)));
        if (had == null || want == null || had.form != want.form) {
            VeilForm f = want != null ? want.form : had.form;
            sound(player, enterSound(f), want != null ? 1.0f : 0.7f);
        }
    }

    /** Speed, gravity and the body's box. */
    private static void apply(ServerPlayer player, @Nullable VeilForm form) {
        AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) {
            speed.removeModifier(SPEED_ID);
            if (form != null && form.speedBonus != 0) {
                speed.addTransientModifier(new AttributeModifier(SPEED_ID, "relicforge veil", form.speedBonus,
                        AttributeModifier.Operation.MULTIPLY_TOTAL));
            }
        }
        AttributeInstance gravity = player.getAttribute(ForgeMod.ENTITY_GRAVITY.get());
        if (gravity != null) {
            gravity.removeModifier(GRAVITY_ID);
            if (form != null && form.gravity < 1) {
                gravity.addTransientModifier(new AttributeModifier(GRAVITY_ID, "relicforge veil", form.gravity - 1,
                        AttributeModifier.Operation.MULTIPLY_TOTAL));
            }
        }
        player.refreshDimensions();
    }

    private static FormPacket packet(Player p, @Nullable State s) {
        if (s == null) return FormPacket.off(p.getId());
        return new FormPacket(p.getId(), VeilForm.ALL.indexOf(s.form), s.seed, s.rarity, s.elements);
    }

    // --- attacks pass through ----------------------------------------------------------------

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onAttacked(LivingAttackEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        State s = ACTIVE.get(player.getUUID());
        if (s == null) return;
        DamageSource source = event.getSource();
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        if (s.form.hurtBy(elementOf(source))) {
            if (event.getAmount() > 0) com.jams.relicforge.advancement.CodeAdvancements.award(player, "relics/bane");
            return;
        }
        event.setCanceled(true);
        if (source.getEntity() instanceof LivingEntity hitter && hitter != player) com.jams.relicforge.advancement.CodeAdvancements.award(player, "relics/parry");
        long now = player.level().getGameTime();
        Long last = LAST_MISS.get(player.getUUID());
        if (last != null && now - last < VeilForm.MISS_FX_GAP) return;
        LAST_MISS.put(player.getUUID(), now);
        // Where it went through: towards whatever struck, at chest height.
        Vec3 chest = player.position().add(0, player.getBbHeight() * 0.6, 0);
        Vec3 from = source.getSourcePosition();
        Vec3 at = from == null ? chest : chest.add(from.subtract(chest).normalize().scale(0.3));
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                new FormFxPacket(player.getId(), FormFxPacket.MISS, at.x, at.y, at.z, 0, 0, 0));
        sound(player, missSound(s.form), 1.0f + player.getRandom().nextFloat() * 0.3f);
        riposte(player, source);
    }

    /** A veil relic's parry strikes back once: the first creature whose blow passes through takes its payloads. */
    private static void riposte(ServerPlayer player, DamageSource source) {
        Phase ph = PHASES.get(player.getUUID());
        if (ph == null || !ph.genome.delivery().equals("veil") || RIPOSTED.contains(player.getUUID())) return;
        if (!(source.getEntity() instanceof LivingEntity attacker) || attacker == player || !attacker.isAlive()) return;
        RIPOSTED.add(player.getUUID());
        com.jams.relicforge.cast.EffectRunner.resolve(com.jams.relicforge.cast.CastContext.of(player, ph.genome, 1.0),
                List.of(attacker), attacker.position().add(0, attacker.getBbHeight() * 0.5, 0));
    }

    /** The element of a blow, as the forms' banes see it: force also covers relic kinetic damage. */
    private static String elementOf(DamageSource source) {
        if (source.is(ModDamageTypes.KINETIC)) return "force";
        return StatEffects.elementOf(source);
    }

    // --- striking out breaks the form -------------------------------------------------------------

    @SubscribeEvent
    public static void onMelee(AttackEntityEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) breakForm(p, -1, false);
    }

    @SubscribeEvent
    public static void onShot(EntityJoinLevelEvent event) {
        // Only what a player shoots or throws by hand: arrows loading with their chunk don't count, and relic
        // projectiles from other powers already broke the form when cast (or come from sentinels and echoes).
        if (event.getLevel().isClientSide() || event.loadedFromDisk() || !(event.getEntity() instanceof Projectile proj)
                || proj instanceof com.jams.relicforge.entity.RelicProjectile) return;
        if (proj.getOwner() instanceof ServerPlayer p && ACTIVE.containsKey(p.getUUID())) breakForm(p, -1, false);
    }

    // --- mobs lose the trail -----------------------------------------------------------------------

    @SubscribeEvent
    public static void onTarget(LivingChangeTargetEvent event) {
        LivingEntity target = event.getNewTarget();
        // A new target only: a mob already after you keeps you until shake() drops it.
        if (event.getEntity() instanceof Mob m && target instanceof ServerPlayer p && ACTIVE.containsKey(p.getUUID()) && m.getTarget() != p) {
            event.setCanceled(true);
        }
    }

    private static void shake(ServerPlayer player, State s, long now) {
        boolean longEnough = now - s.since >= VeilForm.FORGET_TICKS;
        for (Mob mob : player.serverLevel().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(32),
                m -> m.getTarget() == player)) {
            if (longEnough || mob.distanceTo(player) > s.form.noticeRange) {
                mob.setTarget(null);
                // Brain-driven mobs (piglins, wardens) chase through their memory instead.
                mob.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.ATTACK_TARGET);
            }
        }
    }

    // --- lightning zips ----------------------------------------------------------------------------

    private static void zip(ServerPlayer player, long now) {
        Long last = LAST_ZIP.get(player.getUUID());
        if (last != null && now - last < VeilForm.ZIP_EVERY) return;
        LAST_ZIP.put(player.getUUID(), now);
        Vec3 look = player.getLookAngle();
        Vec3 dir = new Vec3(look.x, Math.max(-0.3, Math.min(0.3, look.y)), look.z);
        if (dir.lengthSqr() < 1e-4) return;
        dir = dir.normalize();
        ServerLevel level = player.serverLevel();
        Vec3 from = player.position();
        Vec3 to = from;
        for (double d = 0.25; d <= VeilForm.ZIP_DISTANCE; d += 0.25) {
            Vec3 c = from.add(dir.scale(d));
            if (!level.noCollision(player, player.getBoundingBox().move(c.subtract(from)))) break;
            to = c;
        }
        if (to.distanceToSqr(from) < 1) return;
        Vec3 keep = player.getDeltaMovement();
        Movement.place(player, level, to, player.getYRot(), player.getXRot());
        player.setDeltaMovement(keep);
        player.hurtMarked = true;
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                new FormFxPacket(player.getId(), FormFxPacket.ZIP, from.x, from.y + 0.9, from.z, to.x, to.y + 0.9, to.z));
        level.playSound(null, to.x, to.y, to.z, SoundEvents.TRIDENT_RIPTIDE_1, SoundSource.PLAYERS, 0.5f, 1.8f);
    }

    // --- keeping watchers in step ------------------------------------------------------------------

    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getTarget() instanceof ServerPlayer target && event.getEntity() instanceof ServerPlayer watcher) {
            State s = ACTIVE.get(target.getUUID());
            if (s != null) ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> watcher), packet(target, s));
        }
    }

    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && ACTIVE.containsKey(p.getUUID())) {
            ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> p), packet(p, ACTIVE.get(p.getUUID())));
            p.refreshDimensions();
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        ACTIVE.remove(id);
        PHASES.remove(id);
        LAST_MISS.remove(id);
        LAST_ZIP.remove(id);
        PARRY_ENDED.remove(id);
        RIPOSTED.remove(id);
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) {
            PHASES.remove(p.getUUID());
            if (ACTIVE.remove(p.getUUID()) != null) {
                apply(p, null);
                ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> p), FormPacket.off(p.getId()));
            }
        }
    }

    // --- sounds --------------------------------------------------------------------------------------

    private static SoundEvent enterSound(VeilForm f) {
        return switch (f) {
            case SHADE -> SoundEvents.SOUL_ESCAPE;
            case GASEOUS -> SoundEvents.FIRE_EXTINGUISH;
            case LIGHTNING -> SoundEvents.CONDUIT_ATTACK_TARGET;
            case THOUGHT -> SoundEvents.AMETHYST_BLOCK_RESONATE;
        };
    }

    private static SoundEvent missSound(VeilForm f) {
        return switch (f) {
            case SHADE -> SoundEvents.WOOL_HIT;
            case GASEOUS -> SoundEvents.POWDER_SNOW_STEP;
            case LIGHTNING -> SoundEvents.FIRE_EXTINGUISH;
            case THOUGHT -> SoundEvents.STONE_HIT;
        };
    }

    private static void sound(Entity e, SoundEvent s, float pitch) {
        e.level().playSound(null, e.getX(), e.getY(), e.getZ(), s, SoundSource.PLAYERS, 0.6f, pitch);
    }

    public static void clear() {
        ACTIVE.clear();
        PHASES.clear();
        LAST_MISS.clear();
        LAST_ZIP.clear();
        PARRY_ENDED.clear();
        RIPOSTED.clear();
    }
}
