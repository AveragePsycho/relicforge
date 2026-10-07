package com.jams.relicforge.effect;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.stats.Attribute;
import com.jams.relicforge.core.stats.ControlResist;
import com.jams.relicforge.core.stats.ControlResist.Control;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.entity.MutantFacsimile;
import com.jams.relicforge.registry.ModEffects;
import com.jams.relicforge.stats.StatValues;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.entity.living.MobEffectEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * The resistance hook for crowd control (rf81): high Resolve shrugs off fear, Might roots, Intellect
 * confusion, Vitality stuns, for players and Facsimiles alike. The rules are core
 * {@link ControlResist}; this side reads the attribute points and applies them.
 *
 * <p><b>For new control effects</b> (Chained, Quicksand and the like):
 * <ol>
 *   <li>{@link #register(Supplier, Control)} the effect once (at class load is fine): from then on every
 *       fresh application, from any source, rolls the shrug-off and respects the grace window;</li>
 *   <li>pass its duration through {@code StatEffects.statusTicks(target, effect, ticks)} before
 *       {@code addEffect}, which cuts it by the resisting attribute (and general status resistance);</li>
 *   <li>for control that isn't a mob effect (a block holding a creature, a scripted pull), ask
 *       {@link #tryResist(LivingEntity, Control, int)} first and skip the control when it returns true,
 *       and use {@link #ticks(LivingEntity, Control, int)} for its length.</li>
 * </ol>
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class ControlResistance {
    private ControlResistance() {}

    private static final Map<Supplier<MobEffect>, Control> REGISTERED = new LinkedHashMap<>();
    private static final String GRACE = "relicforge_resist_grace_";

    static {
        register(ModEffects.FEARED::get, Control.FEAR);
        register(ModEffects.ROOTED::get, Control.ROOT);
        register(ModEffects.CONFUSED::get, Control.CONFUSION);
        register(ModEffects.PUPPETED::get, Control.CONFUSION); // a mind taken over: Intellect sees through it
        register(ModEffects.STUNNED::get, Control.STUN);
        register(() -> MobEffects.CONFUSION, Control.CONFUSION); // vanilla nausea
    }

    /** Makes an effect count as a kind of control. Call once per effect. */
    public static synchronized void register(Supplier<MobEffect> effect, Control control) {
        REGISTERED.put(effect, control);
    }

    /** The control an effect counts as, if any. */
    @Nullable
    public static Control controlOf(MobEffect effect) {
        for (Map.Entry<Supplier<MobEffect>, Control> e : REGISTERED.entrySet()) {
            if (e.getKey().get() == effect) return e.getValue();
        }
        return null;
    }

    /** A creature's points in the attribute that resists this control (players: level points and gear). */
    public static double points(LivingEntity e, Control control) {
        return points(e, control.attribute);
    }

    public static double points(LivingEntity e, Attribute attribute) {
        if (e instanceof Player p) return StatValues.attributes(p).getOrDefault(attribute, 0.0);
        if (e instanceof Facsimile f) {
            var s = f.stats();
            if (s == null) return 0;
            int rarest = -1;
            var bearer = com.jams.relicforge.bearer.RelicBearer.get(f).orElse(null);
            if (bearer != null) {
                for (int i = 0; i < bearer.count(); i++) {
                    RelicGenome g = bearer.genome(i);
                    if (g != null) rarest = Math.max(rarest, g.rarity().ordinal());
                }
            }
            return ControlResist.facsimile(f.getMaxHealth(), s.attack(), s.armor(), s.knockbackResistance(), s.height(), rarest,
                    f instanceof MutantFacsimile).getOrDefault(attribute, 0.0);
        }
        return 0;
    }

    /** A control's length on this creature after its resisting attribute. */
    public static int ticks(LivingEntity target, Control control, int ticks) {
        return ControlResist.ticks(points(target, control), ticks);
    }

    /**
     * Rolls a fresh control against the target's stat. True means it was shrugged off: the cue has
     * played and the target is spared this control for a while (so a repeating source can't reroll it).
     */
    public static boolean tryResist(LivingEntity target, Control control, int wouldLast) {
        if (target.level().isClientSide()) return false;
        long now = target.level().getGameTime();
        String key = GRACE + control.id();
        if (target.getPersistentData().getLong(key) > now) return true;
        if (!ControlResist.shrugs(points(target, control), target.getRandom().nextDouble())) return false;
        target.getPersistentData().putLong(key, now + ControlResist.graceTicks(wouldLast));
        cue(target, control);
        return true;
    }

    /** Every fresh application of a registered control rolls against the target's stat. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onApplicable(MobEffectEvent.Applicable event) {
        LivingEntity target = event.getEntity();
        if (target.level().isClientSide() || event.getResult() == Event.Result.DENY) return;
        MobEffectInstance inst = event.getEffectInstance();
        Control control = controlOf(inst.getEffect());
        if (control == null) return;
        if (target instanceof Player p && (p.isCreative() || p.isSpectator())) return;
        // Already held: a refresh, not a fresh attempt (the first roll decided it).
        if (target.hasEffect(inst.getEffect())) return;
        if (tryResist(target, control, inst.getDuration())) event.setResult(Event.Result.DENY);
    }

    // --- the cue -------------------------------------------------------------------------------

    /** Something you can see and hear: the creature visibly breaks the control. */
    private static void cue(LivingEntity e, Control control) {
        if (!(e.level() instanceof ServerLevel level)) return;
        double x = e.getX(), y = e.getY(), z = e.getZ(), h = e.getBbHeight(), w = e.getBbWidth();
        switch (control) {
            case ROOT -> {
                // Tears free: clods of whatever it stands on burst up round its feet.
                BlockPos below = e.blockPosition().below();
                BlockState ground = level.getBlockState(below);
                if (ground.isAir()) ground = net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState();
                level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), x, y + 0.1, z, 24, w * 0.5, 0.05, w * 0.5, 0.25);
                RelicSounds.play(level, x, y, z, SoundEvents.ROOTED_DIRT_BREAK, SoundSource.PLAYERS, 1f, 0.8f);
                RelicSounds.play(level, x, y, z, SoundEvents.ARMOR_EQUIP_CHAIN, SoundSource.PLAYERS, 0.7f, 0.6f);
            }
            case FEAR -> {
                // Steels itself: a breath let out, the dread blowing off as ash.
                level.sendParticles(ParticleTypes.WHITE_ASH, x, y + h * 0.6, z, 30, w * 0.6, h * 0.3, w * 0.6, 0.02);
                level.sendParticles(ParticleTypes.CLOUD, x, y + h * 0.85, z, 4, 0.1, 0.05, 0.1, 0.02);
                RelicSounds.play(level, x, y, z, SoundEvents.ARMOR_EQUIP_IRON, SoundSource.PLAYERS, 0.9f, 0.6f);
            }
            case CONFUSION -> {
                // Sees through it: the glyphs crowding its head scatter.
                level.sendParticles(ParticleTypes.ENCHANT, x, y + h * 0.9, z, 30, w * 0.4, 0.2, w * 0.4, 0.6);
                RelicSounds.play(level, x, y, z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.9f, 1.4f);
            }
            case STUN -> {
                // Shakes it off: sparks off the skull, a dull clang.
                level.sendParticles(ParticleTypes.CRIT, x, y + h * 0.9, z, 14, w * 0.3, 0.15, w * 0.3, 0.25);
                RelicSounds.play(level, x, y, z, SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 0.8f, 0.7f);
            }
        }
        if (e instanceof ServerPlayer p) {
            p.displayClientMessage(Component.translatable("message.relicforge.resisted." + control.id(),
                    Component.translatable("attribute.name.relicforge." + control.attribute.id())).withStyle(ChatFormatting.GRAY), true);
        }
    }
}
