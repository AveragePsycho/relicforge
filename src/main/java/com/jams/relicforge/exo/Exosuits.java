package com.jams.relicforge.exo;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.PayloadApplier;
import com.jams.relicforge.cast.PressBindings;
import com.jams.relicforge.cast.Resources;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.cast.CastBindings.Action;
import com.jams.relicforge.core.cast.CastBindings.Input;
import com.jams.relicforge.core.exo.ExoFrame;
import com.jams.relicforge.core.exo.ExoModule;
import com.jams.relicforge.core.exo.ExoPanel;
import com.jams.relicforge.core.exo.ExoRules;
import com.jams.relicforge.core.exo.ExoSlot;
import com.jams.relicforge.core.exo.ExoSpec;
import com.jams.relicforge.core.exo.ModuleStack;
import com.jams.relicforge.core.juice.JuiceRules;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.resource.ResourceRules;
import com.jams.relicforge.core.resource.ResourceSpec;
import com.jams.relicforge.core.rite.ExosuitRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.entity.RelicProjectile;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.juice.Juice;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.VfxPacket;
import com.jams.relicforge.rite.RiteHandler;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.summon.ThrallService;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The Exosuit in play (core.rite.ExosuitRite, numbers in core.exo.ExoRules). Casting the relic folds the suit out of it:
 * the modules fitted on its panel page go on, and stay on until you sneak-cast it away, die, change worlds or take the
 * relic out of your core. While it's on, the relic's cast fires its weapons instead of casting (the set piece's long
 * cooldown only applies to putting it on); thrusters fly, servos run, the shield turns blows, the drone patches you up,
 * and it all warms the shared heat resource. Topping out the heat locks the suit offline while it vents (plates still
 * hold). Mythic suits have a mode: sneak still for a second to plant the siege guns or pull the phantom's cloak.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Exosuits {
    private Exosuits() {}

    /** On the relic stack: its frame (the module rack and what's fitted), as JSON (core.exo.ExoFrame). */
    public static final String FRAME = "RelicExoFrame";
    public static final String FIRE = "exo_fire", STOW = "exo_stow";

    private static final UUID ARMOUR = UUID.fromString("6b1f9a7e-3c2d-4e51-9a0b-e0c5a1d2f301");
    private static final UUID TOUGHNESS = UUID.fromString("6b1f9a7e-3c2d-4e51-9a0b-e0c5a1d2f302");
    private static final UUID SPEED = UUID.fromString("6b1f9a7e-3c2d-4e51-9a0b-e0c5a1d2f303");
    private static final UUID KNOCKBACK = UUID.fromString("6b1f9a7e-3c2d-4e51-9a0b-e0c5a1d2f304");
    private static final float VANILLA_FLY_SPEED = 0.05f;

    /** One player's suit while it's on. */
    static final class Suit {
        final long seed;
        RelicGenome genome;
        ExoSpec spec;
        Map<ExoSlot, ModuleStack> worn;
        ExoRules.Loadout loadout;
        long nextVolley;
        int still, droneTimer;
        boolean planted, cloaked, offline, flightGranted;
        double heatDebt;
        /** What clients were last told, so a change is sent once. */
        int sentFlags = -1;

        Suit(RelicGenome genome, Rite rite, ExoFrame frame) {
            this.seed = genome.seed();
            refit(genome, rite, frame);
        }

        void refit(RelicGenome genome, Rite rite, ExoFrame frame) {
            this.genome = genome;
            this.spec = ExoSpec.of(rite);
            this.worn = frame.worn(spec.suit());
            this.loadout = ExoRules.of(spec, worn);
            this.sentFlags = -1;
        }

        int flags() {
            return (planted ? 1 : 0) | (cloaked ? 2 : 0) | (offline ? 4 : 0);
        }
    }

    private static final Map<UUID, Suit> SUITS = new HashMap<>();

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (ctx.echo() || ctx.depth() > 0 || !(ctx.caster() instanceof ServerPlayer p)) return Targeting.Hit.none();
            deploy(p, ctx.genome(), rite);
            return Targeting.Hit.none();
        }

        @Override
        public Page panel(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, Map<String, String> view) {
            return ExoPanel.page(frame(stack), ExoSpec.of(rite), carriesModule(player), view);
        }

        @Override
        public void apply(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, PanelAction action, Map<String, String> view) {
            ExoFrame before = frame(stack);
            ExoSpec spec = ExoSpec.of(rite);
            ExoFrame after;
            if (action.widget().equals(ExoPanel.LOAD)) {
                after = loadFromInventory(player, before, spec);
            } else {
                ExoPanel.Result r = ExoPanel.apply(before, spec, action, view);
                after = r.frame();
                if (r.ejected() != null) give(player, ExoModuleItem.create(r.ejected()));
            }
            if (after.equals(before)) return;
            setFrame(stack, after);
            Suit s = SUITS.get(player.getUUID());
            if (s != null && s.seed == genome.seed()) {
                s.refit(genome, rite, after);
                applyAttributes(player, s);
            }
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_IRON, SoundSource.PLAYERS, 0.6f, 1.3f);
        }
    };

    // --- the frame on the relic ------------------------------------------------------------------

    public static ExoFrame frame(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null || !tag.contains(FRAME) ? ExoFrame.EMPTY : ExoFrame.fromJson(tag.getString(FRAME));
    }

    public static void setFrame(ItemStack stack, ExoFrame f) {
        if (f.isEmpty()) stack.removeTagKey(FRAME);
        else stack.getOrCreateTag().putString(FRAME, f.toJson());
    }

    private static boolean carriesModule(Player p) {
        for (ItemStack s : p.getInventory().items) if (ExoModuleItem.module(s) != null) return true;
        return false;
    }

    /** Every module in the pack goes on the rack while there's room, and fills any open empty slot it fits. */
    private static ExoFrame loadFromInventory(ServerPlayer p, ExoFrame frame, ExoSpec spec) {
        ExoFrame out = frame;
        for (ItemStack s : p.getInventory().items) {
            ModuleStack m = ExoModuleItem.module(s);
            while (m != null && !s.isEmpty()) {
                ExoFrame next = out.load(m, spec.rack());
                if (next == null) return out.autoFit(spec.suit());
                out = next;
                s.shrink(1);
            }
        }
        p.getInventory().setChanged();
        return out.autoFit(spec.suit());
    }

    private static void give(ServerPlayer p, ItemStack s) {
        if (!p.getInventory().add(s)) p.drop(s, false);
    }

    // --- on and off ------------------------------------------------------------------------------

    /** Whether {@code e} wears a deployed suit (the "suited" rule state). */
    public static boolean suited(LivingEntity e) {
        return e instanceof Player && SUITS.containsKey(e.getUUID());
    }

    static void deploy(ServerPlayer p, RelicGenome genome, Rite rite) {
        ItemStack stack = ThrallService.relicStack(p, genome.seed());
        if (stack.isEmpty()) return;
        Suit old = SUITS.get(p.getUUID());
        if (old != null) stow(p, false);
        Suit s = new Suit(genome, rite, frame(stack));
        SUITS.put(p.getUUID(), s);
        applyAttributes(p, s);
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/root");
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/exosuit");
        ServerLevel level = p.serverLevel();
        Vec3 c = chest(p);
        Visuals.send(level, VfxPacket.Kind.CONJURE, genome, c, c, 1.2f, 1);
        level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PISTON_EXTEND, SoundSource.PLAYERS, 0.9f, 0.7f);
        level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ARMOR_EQUIP_NETHERITE, SoundSource.PLAYERS, 1.0f, 0.8f);
        level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.IRON_GOLEM_REPAIR, SoundSource.PLAYERS, 0.7f, 1.2f);
        Juice.banner(p, Component.translatable("message.relicforge.exosuit.deployed", genome.name()),
                s.worn.isEmpty() ? Component.translatable("message.relicforge.exosuit.bare") : null, com.jams.relicforge.effect.Statuses.colour(genome), "set_on");
        sync(p, s);
    }

    /** Folds the suit away (quietly when it's only being swapped or the player is gone). */
    public static void stow(ServerPlayer p, boolean loud) {
        Suit s = SUITS.remove(p.getUUID());
        if (s == null) return;
        clearAttributes(p);
        if (s.flightGranted) dropFlight(p);
        if (s.cloaked) p.removeEffect(MobEffects.INVISIBILITY);
        if (loud) {
            p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PISTON_CONTRACT, SoundSource.PLAYERS, 0.9f, 0.8f);
            p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ARMOR_EQUIP_IRON, SoundSource.PLAYERS, 0.8f, 0.6f);
            Juice.sound(p, "set_off", 1f, 0.8f);
        }
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> p), ExoPacket.off(p.getId()));
    }

    /**
     * A press of the cast key on the suit's own relic while the suit is on: fire, or (sneak-cast, or a plain press with
     * nothing to fire) fold it away. False for any other press.
     */
    public static boolean press(ServerPlayer p, SpatialCore core, int slot) {
        Suit s = SUITS.get(p.getUUID());
        RelicGenome g = core.genome(slot);
        if (s == null || g == null || g.seed() != s.seed) return false;
        List<Action> actions = new ArrayList<>();
        if (!s.loadout.weapons().isEmpty()) actions.add(Action.of(FIRE, 2, Input.CAST));
        actions.add(Action.of(STOW, 1, Input.SNEAK_CAST, Input.CAST));
        String chosen = CastBindings.assign(actions).idFor(PressBindings.input(p));
        if (STOW.equals(chosen)) stow(p, true);
        else if (FIRE.equals(chosen)) fire(p, s, slot);
        return true;
    }

    // --- heat ------------------------------------------------------------------------------------

    @Nullable
    private static ResourceSpec heatSpec() {
        return Resources.spec(ExoRules.HEAT);
    }

    private static boolean locked(SpatialCore core, ResourceSpec spec, long seed) {
        return core.resources().locked(ResourceRules.key(ExoRules.HEAT, spec, seed)) > 0;
    }

    /** Warms the suit (through the resource's own gain, so overheating shows and locks the usual way). */
    private static void heat(ServerPlayer p, Suit s, double amount) {
        if (amount <= 0) return;
        Resources.gain(CastContext.of(p, s.genome, 1), com.jams.relicforge.core.compose.EffectSpec.of("gain",
                "resource", ExoRules.HEAT, "amount", amount, "target", "self"));
    }

    private static void vent(SpatialCore core, ResourceSpec spec, long seed, double amount) {
        String key = ResourceRules.key(ExoRules.HEAT, spec, seed);
        double held = core.resources().get(key, spec);
        double v = Math.min(held, amount);
        if (v > 1e-6 && core.resources().spend(key, spec, v)) core.markResourcesDirty();
    }

    // --- firing ----------------------------------------------------------------------------------

    private static void fire(ServerPlayer p, Suit s, int slot) {
        ServerLevel level = p.serverLevel();
        long now = level.getGameTime();
        if (s.offline) {
            p.displayClientMessage(Component.translatable("message.relicforge.exosuit.offline").withStyle(ChatFormatting.RED), true);
            Juice.refused(p, slot, JuiceRules.Refusal.OTHER);
            return;
        }
        // Silenced or in a null zone the suit's weapons are powers like any cast (stowing it stays free).
        if (com.jams.relicforge.cast.CastingService.stilled(p, slot)) return;
        if (now < s.nextVolley) {
            Juice.refused(p, slot, JuiceRules.Refusal.COOLDOWN);
            return;
        }
        s.nextVolley = now + ExoRules.VOLLEY_TICKS;
        boolean ambush = s.cloaked;
        if (s.cloaked) uncloak(p, s);
        CastContext ctx = CastContext.of(p, s.genome, 1);
        Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
        double heat = 0;
        for (ExoRules.Weapon w : s.loadout.weapons()) {
            double share = ExoRules.share(w, s.spec.mode(), ambush);
            heat += ExoRules.heat(w, s.spec.mode());
            if (w.kind() == ExoModule.BEAM) beam(p, ctx, share, eye, look);
            else if (w.kind() == ExoModule.LAUNCHER) volley(p, ctx, share, w.slot(), eye, look);
        }
        heat(p, s, heat);
        Juice.cast(p, s.genome.rarity(), ambush ? 2 : 1);
    }

    private static void beam(ServerPlayer p, CastContext ctx, double share, Vec3 eye, Vec3 look) {
        Vec3 from = chest(p).add(look.scale(0.5));
        Vec3 to = Targeting.blockEnd(ctx, eye, look, ExoRules.BEAM_RANGE);
        // rf476: drawn as heavy as its share of the relic's damage (core.visual.BeamLook); rf518: and hits as wide.
        double power = ctx.profile().damage() * share;
        for (LivingEntity v : Targeting.alongRay(ctx, from, to, com.jams.relicforge.core.visual.BeamLook.rayReach(power, true)))
            PayloadApplier.applyTo(ctx.withIntensity(share), v);
        Visuals.send(p.serverLevel(), VfxPacket.Kind.BEAM, ctx.genome(), from, to, (float) power, 1);
        RelicSounds.play(p.level(), from.x, from.y, from.z, SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 1.2f, 1.8f);
        RelicSounds.play(p.level(), from.x, from.y, from.z, SoundEvents.GUARDIAN_ATTACK, SoundSource.PLAYERS, 0.6f, 2.0f);
    }

    /** A launcher's missiles: at what you look at first, then the nearest foes around it, else straight ahead. */
    private static void volley(ServerPlayer p, CastContext ctx, double share, ExoSlot slot, Vec3 eye, Vec3 look) {
        Vec3 aim = Targeting.blockEnd(ctx, eye, look, 40);
        List<LivingEntity> looked = Targeting.alongRay(ctx, eye, aim);
        List<LivingEntity> targets = new ArrayList<>(looked.isEmpty() ? List.of() : List.of(looked.get(0)));
        List<LivingEntity> near = new ArrayList<>(Targeting.around(ctx, aim, 7));
        near.removeIf(e -> !(e instanceof Enemy) && !(e instanceof Mob m && m.getTarget() == p) || targets.contains(e));
        near.sort(Comparator.comparingDouble(e -> e.distanceToSqr(aim)));
        targets.addAll(near);
        Vec3 side = new Vec3(-look.z, 0, look.x).normalize().scale(slot == ExoSlot.SHOULDER_L ? -0.45 : 0.45);
        Vec3 muzzle = p.position().add(0, p.getBbHeight() * 0.92, 0).add(side).subtract(look.multiply(1, 0, 1).scale(0.15));
        for (int i = 0; i < ExoRules.MISSILES; i++) {
            Vec3 dir;
            if (!targets.isEmpty()) {
                LivingEntity t = targets.get(i % targets.size());
                dir = t.getBoundingBox().getCenter().subtract(muzzle).normalize();
            } else {
                dir = aim.subtract(muzzle).normalize();
            }
            // A little spread, and a lift out of the pod, so a spread reads as three.
            dir = dir.add((i - 1) * 0.05, 0.06, (i - 1) * -0.05).normalize();
            RelicProjectile.launchArms(ctx, muzzle, dir, share, "");
        }
        Visuals.send(p.serverLevel(), VfxPacket.Kind.BURST, ctx.genome(), muzzle, muzzle, 0.6f, 1);
        RelicSounds.play(p.level(), muzzle.x, muzzle.y, muzzle.z, SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.PLAYERS, 1.2f, 0.8f);
    }

    // --- ticking ---------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)) return;
        Suit s = SUITS.get(p.getUUID());
        if (s == null) return;
        SpatialCore core = SpatialCore.get(p).orElse(null);
        ItemStack stack = ThrallService.relicStack(p, s.seed);
        RelicGenome g = stack.isEmpty() ? null : RelicNbt.fromStack(stack).orElse(null);
        if (core == null || g == null || !p.isAlive() || p.isSpectator()) {
            stow(p, true);
            return;
        }
        ResourceSpec spec = heatSpec();
        boolean offline = spec != null && locked(core, spec, s.seed);
        if (offline != s.offline) {
            s.offline = offline;
            if (offline) {
                if (s.cloaked) uncloak(p, s);
                if (s.flightGranted) {
                    dropFlight(p);
                    // The thrusters sputter out: you drift down rather than drop.
                    if (!p.onGround()) p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 100, 0, false, false, true));
                }
                p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 1f, 0.6f);
            }
        }
        long now = p.level().getGameTime();
        ExoRules.Loadout l = s.loadout;
        if (spec != null && now % 20 == 0 && !offline) vent(core, spec, s.seed, l.vent());

        // Thrusters.
        if (l.flight() && !offline && !s.planted && !p.isCreative()) {
            if (!s.flightGranted) {
                s.flightGranted = true;
                p.getAbilities().mayfly = true;
                p.getAbilities().setFlyingSpeed((float) l.flightSpeed());
                p.onUpdateAbilities();
            }
            if (p.getAbilities().flying) {
                p.resetFallDistance();
                s.heatDebt += l.flightHeat() / 20.0;
                if (now % 4 == 0) thrust(p, s);
            }
        } else if (s.flightGranted) {
            dropFlight(p);
            s.flightGranted = false;
        }
        if (p.getAbilities().flying && p.onGround() && s.flightGranted) {
            p.getAbilities().flying = false;
            p.onUpdateAbilities();
        }

        // Servos keep their spring.
        if (l.jump() > 0 && now % 20 == 0) p.addEffect(new MobEffectInstance(MobEffects.JUMP, 40, l.jump() - 1, true, false, false));

        // The drone patches you up when you're hurt.
        if (l.droneHeal() > 0 && !offline && p.getHealth() < p.getMaxHealth() && ++s.droneTimer >= ExoRules.DRONE_TICKS) {
            s.droneTimer = 0;
            p.heal((float) l.droneHeal());
            s.heatDebt += ExoRules.DRONE_HEAT;
            p.serverLevel().sendParticles(net.minecraft.core.particles.ParticleTypes.HAPPY_VILLAGER, p.getX(), p.getY() + 1.2, p.getZ(), 4, 0.3, 0.4, 0.3, 0);
        }

        modes(p, s, offline);
        if (s.cloaked) s.heatDebt += ExoRules.PHANTOM_HEAT / 20.0;

        if (s.heatDebt >= 1) {
            double whole = Math.floor(s.heatDebt);
            s.heatDebt -= whole;
            heat(p, s, whole);
        }
        if (s.flags() != s.sentFlags) sync(p, s);
    }

    /** Siege plants and phantom cloaks once the wearer has crouched still for a second. */
    private static void modes(ServerPlayer p, Suit s, boolean offline) {
        String mode = s.spec.mode();
        if (mode.isEmpty()) return;
        boolean crouched = p.isCrouching() && p.onGround();
        double moved = p.getDeltaMovement().horizontalDistanceSqr();
        s.still = crouched && moved < 0.003 ? s.still + 1 : (crouched ? s.still : 0);
        boolean ready = crouched && s.still >= ExoRules.MODE_TICKS && !offline;
        if (ExoSpec.SIEGE.equals(mode)) {
            if (ready && !s.planted) {
                s.planted = true;
                applyAttributes(p, s);
                com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/exosuit_mythic");
                p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.8f, 0.5f);
                p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PISTON_EXTEND, SoundSource.PLAYERS, 1f, 0.5f);
            } else if (s.planted && (!p.isCrouching() || offline)) {
                s.planted = false;
                applyAttributes(p, s);
                p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PISTON_CONTRACT, SoundSource.PLAYERS, 1f, 0.7f);
            }
        } else if (ExoSpec.PHANTOM.equals(mode)) {
            if (ready && !s.cloaked) {
                s.cloaked = true;
                com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/exosuit_mythic");
                p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 0.8f, 1.2f);
            } else if (s.cloaked && !p.isCrouching()) {
                uncloak(p, s);
            }
            if (s.cloaked) {
                p.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 30, 0, true, false, false));
                if (p.tickCount % 10 == 0) {
                    for (Mob m : p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(32), m -> m.getTarget() == p)) m.setTarget(null);
                }
            }
        }
    }

    private static void uncloak(ServerPlayer p, Suit s) {
        s.cloaked = false;
        p.removeEffect(MobEffects.INVISIBILITY);
        p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ILLUSIONER_PREPARE_MIRROR, SoundSource.PLAYERS, 0.8f, 1.4f);
    }

    private static void thrust(ServerPlayer p, Suit s) {
        Vec3 back = p.position().add(0, p.getBbHeight() * 0.55, 0).subtract(Vec3.directionFromRotation(0, p.getYRot()).scale(0.35));
        p.serverLevel().sendParticles(net.minecraft.core.particles.ParticleTypes.FLAME, back.x, back.y, back.z, 3, 0.08, 0.05, 0.08, 0.01);
        p.serverLevel().sendParticles(net.minecraft.core.particles.ParticleTypes.SMOKE, back.x, back.y - 0.2, back.z, 2, 0.08, 0.05, 0.08, 0.01);
        if (p.tickCount % 16 == 0) p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.BLAZE_BURN, SoundSource.PLAYERS, 0.35f, 0.6f);
    }

    private static void dropFlight(ServerPlayer p) {
        if (p.isCreative() || p.isSpectator()) return;
        p.getAbilities().mayfly = false;
        p.getAbilities().flying = false;
        p.getAbilities().setFlyingSpeed(VANILLA_FLY_SPEED);
        p.onUpdateAbilities();
    }

    // --- attributes ------------------------------------------------------------------------------

    static void applyAttributes(ServerPlayer p, Suit s) {
        ExoRules.Loadout l = s.loadout;
        double armour = l.armour() * (s.planted ? ExoRules.SIEGE_ARMOUR : 1);
        set(p, Attributes.ARMOR, ARMOUR, "exosuit armour", armour, AttributeModifier.Operation.ADDITION);
        set(p, Attributes.ARMOR_TOUGHNESS, TOUGHNESS, "exosuit toughness", l.toughness(), AttributeModifier.Operation.ADDITION);
        set(p, Attributes.MOVEMENT_SPEED, SPEED, "exosuit speed", s.planted ? -1 : l.speed(), AttributeModifier.Operation.MULTIPLY_TOTAL);
        set(p, Attributes.KNOCKBACK_RESISTANCE, KNOCKBACK, "exosuit footing", s.planted ? 1 : 0.25, AttributeModifier.Operation.ADDITION);
    }

    private static void clearAttributes(ServerPlayer p) {
        set(p, Attributes.ARMOR, ARMOUR, "", 0, AttributeModifier.Operation.ADDITION);
        set(p, Attributes.ARMOR_TOUGHNESS, TOUGHNESS, "", 0, AttributeModifier.Operation.ADDITION);
        set(p, Attributes.MOVEMENT_SPEED, SPEED, "", 0, AttributeModifier.Operation.MULTIPLY_TOTAL);
        set(p, Attributes.KNOCKBACK_RESISTANCE, KNOCKBACK, "", 0, AttributeModifier.Operation.ADDITION);
    }

    private static void set(Player p, Attribute attribute, UUID id, String name, double amount, AttributeModifier.Operation op) {
        AttributeInstance a = p.getAttribute(attribute);
        if (a == null) return;
        a.removeModifier(id);
        if (amount != 0) a.addTransientModifier(new AttributeModifier(id, name, amount, op));
    }

    // --- blows -----------------------------------------------------------------------------------

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onHurt(LivingHurtEvent event) {
        if (event.isCanceled() || event.getEntity().level().isClientSide()) return;
        // A suited punch with a blade fitted cuts deeper.
        if (event.getSource().getDirectEntity() instanceof ServerPlayer attacker && event.getSource().getEntity() == attacker) {
            Suit s = SUITS.get(attacker.getUUID());
            if (s != null && s.loadout.blade() > 0 && !s.offline && !event.getSource().isIndirect()) {
                event.setAmount(event.getAmount() + (float) s.loadout.blade());
                s.heatDebt += ExoRules.BLADE_HEAT;
                if (s.cloaked) uncloak(attacker, s);
            }
        }
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        Suit s = SUITS.get(p.getUUID());
        if (s == null || s.offline || s.loadout.shield() <= 0) return;
        Vec3 from = event.getSource().getSourcePosition();
        if (from == null) return;
        Vec3 to = from.subtract(p.position()).multiply(1, 0, 1);
        if (to.lengthSqr() < 1e-6) return;
        Vec3 facing = Vec3.directionFromRotation(0, p.getYRot());
        double off = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, to.normalize().dot(facing)))));
        if (!ExoRules.inFront(off)) return;
        float turned = (float) (event.getAmount() * s.loadout.shield());
        event.setAmount(event.getAmount() - turned);
        s.heatDebt += ExoRules.shieldHeat(turned);
        p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 0.8f, 1.3f);
    }

    @SubscribeEvent
    public static void onFall(LivingFallEvent event) {
        Suit s = SUITS.get(event.getEntity().getUUID());
        if (s != null && s.loadout.safeFall() && event.getEntity() instanceof Player) {
            event.setDamageMultiplier(0);
            if (event.getDistance() > 4) event.getEntity().level().playSound(null, event.getEntity().blockPosition(), SoundEvents.NETHERITE_BLOCK_FALL,
                    SoundSource.PLAYERS, 1f, 0.6f);
        }
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) stow(p, false);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) stow(p, false);
    }

    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) stow(p, true);
    }

    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (!(event.getTarget() instanceof ServerPlayer worn) || !(event.getEntity() instanceof ServerPlayer watcher)) return;
        Suit s = SUITS.get(worn.getUUID());
        if (s != null) ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> watcher), packet(worn, s));
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        SUITS.clear();
    }

    // --- sync ------------------------------------------------------------------------------------

    private static ExoPacket packet(ServerPlayer p, Suit s) {
        int[] modules = new int[ExoSlot.values().length];
        java.util.Arrays.fill(modules, -1);
        for (Map.Entry<ExoSlot, ModuleStack> e : s.worn.entrySet()) modules[e.getKey().ordinal()] = e.getValue().kind().ordinal();
        return new ExoPacket(p.getId(), true, modules, com.jams.relicforge.effect.Statuses.colour(s.genome), s.flags(), s.spec.light());
    }

    private static void sync(ServerPlayer p, Suit s) {
        s.sentFlags = s.flags();
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> p), packet(p, s));
    }

    private static Vec3 chest(Player p) {
        return p.position().add(0, p.getBbHeight() * 0.62, 0);
    }
}
