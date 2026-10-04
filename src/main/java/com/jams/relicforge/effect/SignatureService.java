package com.jams.relicforge.effect;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.bearer.RelicBearer;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.ElementStyle;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.signature.Signature;
import com.jams.relicforge.core.signature.SignatureParts;
import com.jams.relicforge.network.VfxPacket;
import com.jams.relicforge.registry.ModEffects;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.variant.VariantHealth;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Relic signatures in play (core.signature, rf50): afflictions laid by relic hits, blessings earned by
 * the bearer, what their stacks do while held, and their consume rules. Server side only. The damage
 * and healing hooks are in {@link SignatureEvents}.
 */
public final class SignatureService {
    private SignatureService() {}

    private static final UUID SLOW_ID = UUID.fromString("5b1c6f0e-49a1-4b7e-9d0c-2f6e1a7c4d01");
    private static final UUID SHRED_ID = UUID.fromString("5b1c6f0e-49a1-4b7e-9d0c-2f6e1a7c4d02");

    /** All signatures together never slow, shred or quicken past these. */
    public static final double MAX_SLOW = 0.75, MAX_SHRED = 0.9, MAX_QUICKEN = 0.6;
    /** All together never cut damage taken or dealt past these, nor raise it past MAX_RAISE. */
    public static final double MAX_WARD = 0.6, MAX_WEAKEN = 0.75, MAX_RAISE = 1.0;

    // --- afflictions ---------------------------------------------------------------------------

    /** A relic hit {@code target} (PayloadApplier, after the hit; the target is alive). */
    public static void onRelicHit(CastContext ctx, LivingEntity target) {
        Signature sig = ctx.genome().signature();
        if (!sig.stacked() || !sig.affliction() || ctx.depth() > 0 || !target.isAlive()) return; // a lone rite has no stacks (rf62)
        Afflictions.get(target).ifPresent(a -> {
            Afflictions.SignatureStacks s = mark(ctx, a);
            boolean wasFull = s.state.full(sig);
            if (sig.consume().equals("reap") && wasFull) {
                int spent = s.state.consume(sig);
                if (spent > 0) {
                    AfflictionService.damage(ctx, target, sig.consumePower() * s.refDamage);
                    Visuals.rupture(ctx, target.getBoundingBox().getCenter(), 1.2);
                    sound(target, SoundEvents.TRIDENT_HIT, 0.6f);
                    tell(ctx.caster(), "reap", sig);
                    com.jams.relicforge.rite.RiteRuntime.onConsume(ctx, target);
                }
                return;
            }
            int amount = sig.gainPerTrigger();
            if (sig.trigger().equals("wounded") && target.getHealth() < target.getMaxHealth() * 0.5f) amount++;
            if (sig.trigger().equals("opening") && s.state.stacks() == 0) amount++;
            int before = s.state.gain(sig, amount, ctx.level().getGameTime());
            if (before < 0) return;
            if (sig.twist().equals(SignatureParts.SPREAD)) spreadMark(ctx, target, amount);
            if (s.state.full(sig) && sig.consumeNeedsFull()) payOff(ctx, target, s);
        });
    }

    private static Afflictions.SignatureStacks mark(CastContext ctx, Afflictions a) {
        Afflictions.SignatureStacks s = a.marks.computeIfAbsent(ctx.genome().seed(), k -> new Afflictions.SignatureStacks());
        s.sig = ctx.genome().signature();
        s.genome = ctx.genome();
        s.owner = ctx.caster().getUUID();
        s.refDamage = ctx.profile().damage();
        s.style = ctx.primary();
        return s;
    }

    /** Full stacks on a hit: shatter, seize or siphon. */
    private static void payOff(CastContext ctx, LivingEntity target, Afflictions.SignatureStacks s) {
        Signature sig = s.sig;
        Vec3 at = target.getBoundingBox().getCenter();
        switch (sig.consume()) {
            case "shatter" -> {
                s.state.consume(sig);
                Visuals.shatter(ctx, at, SignatureParts.BURST_RADIUS * 0.6);
                sound(target, SoundEvents.GLASS_BREAK, 0.7f);
                AfflictionService.burst(ctx, at, SignatureParts.BURST_RADIUS, sig.consumePower() * s.refDamage, null);
            }
            case "seize" -> {
                s.state.consume(sig);
                int ticks = com.jams.relicforge.stats.StatEffects.statusTicks(target, (int) Math.round(sig.consumePower() * 20));
                target.addEffect(new MobEffectInstance(ModEffects.ROOTED.get(), ticks, 0, false, true));
                target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ticks, 6, false, false));
                Visuals.prison(ctx.level(), ctx.genome(), target);
                sound(target, SoundEvents.CHAIN_PLACE, 0.6f);
            }
            case "siphon" -> {
                s.state.consume(sig);
                VariantHealth.heal(ctx.caster(), sig.consumePower() * s.refDamage
                        * com.jams.relicforge.stats.StatEffects.healing(ctx.caster()));
                Visuals.send(ctx.level(), VfxPacket.Kind.TETHER, ctx.genome(), at, ctx.caster().getBoundingBox().getCenter(), 0.3f, 1);
                Visuals.heal(ctx, ctx.caster());
                sound(target, SoundEvents.HONEY_DRINK, 0.7f);
            }
            default -> {
                return;
            }
        }
        com.jams.relicforge.rite.RiteRuntime.onConsume(ctx, target);
        tell(ctx.caster(), sig.consume(), sig);
    }

    /** The spread twist: a gain also lands on the nearest other enemy. */
    private static void spreadMark(CastContext ctx, LivingEntity from, int amount) {
        LivingEntity next = nearest(ctx, from, SignatureParts.SPREAD_RADIUS);
        if (next == null) return;
        Afflictions.get(next).ifPresent(a -> mark(ctx, a).state.add(ctx.genome().signature(), amount));
        Visuals.send(ctx.level(), VfxPacket.Kind.TETHER, ctx.genome(), from.getBoundingBox().getCenter(),
                next.getBoundingBox().getCenter(), 0.2f, 1);
    }

    /** Contagion: a creature dies and passes its stacks on. */
    public static void onDeath(LivingEntity dead, Afflictions a) {
        if (!(dead.level() instanceof ServerLevel level)) return;
        // Marked deaths (rf58): dying with full stacks sets off the signature's rite.
        for (Afflictions.SignatureStacks s : List.copyOf(a.marks.values())) {
            if (s.sig == null || s.genome == null || !s.sig.hasRite() || !s.state.full(s.sig)) continue;
            LivingEntity owner = entity(level, s.owner);
            if (owner != null) com.jams.relicforge.rite.RiteRuntime.onMarkedDeath(owner, s.genome, dead);
        }
        for (Afflictions.SignatureStacks s : List.copyOf(a.marks.values())) {
            if (!s.sig.consume().equals("contagion") || s.state.stacks() <= 0) continue;
            LivingEntity owner = entity(level, s.owner);
            if (owner == null) continue;
            int pass = (int) Math.max(1, Math.round(s.state.stacks() * s.sig.consumePower()));
            CastContext ctx = CastContext.of(owner, s.genome, 1.0);
            List<LivingEntity> near = level.getEntitiesOfClass(LivingEntity.class, dead.getBoundingBox().inflate(SignatureParts.SPREAD_RADIUS),
                    e -> e != dead && enemy(ctx, e));
            near.sort(Comparator.comparingDouble(e -> e.distanceToSqr(dead)));
            int n = 0;
            for (LivingEntity e : near) {
                if (n++ >= SignatureParts.CONTAGION_TARGETS) break;
                Afflictions.get(e).ifPresent(b -> mark(ctx, b).state.add(s.sig, pass));
                Visuals.send(level, VfxPacket.Kind.TETHER, s.genome, dead.getBoundingBox().getCenter(), e.getBoundingBox().getCenter(), 0.25f, 1);
            }
            if (n > 0) tell(owner, "contagion", s.sig);
        }
    }

    // --- blessings ------------------------------------------------------------------------------

    /** The relics a creature has equipped: a player's core (muted slots left out) or a bearer's relics. */
    public static List<RelicGenome> equipped(LivingEntity e) {
        List<RelicGenome> out = new ArrayList<>();
        if (e instanceof Player p) {
            SpatialCore.get(p).ifPresent(core -> {
                for (int i = 0; i < SpatialCore.SLOTS; i++) {
                    RelicGenome g = core.genome(i);
                    if (g != null && !core.isMuted(i)) out.add(g);
                }
            });
        } else {
            RelicBearer.get(e).filter(RelicBearer::bears).ifPresent(b -> {
                for (int i = 0; i < b.count(); i++) {
                    RelicGenome g = b.genome(i);
                    if (g != null) out.add(g);
                }
            });
        }
        return out;
    }

    /** Something happened to the bearer that its equipped blessings may count. */
    public static void gainBlessing(LivingEntity bearer, String trigger) {
        if (bearer.level().isClientSide() || !bearer.isAlive()) return;
        if (!(bearer instanceof Player) && SignatureParts.PLAYER_ONLY_TRIGGERS.contains(trigger)) return;
        for (RelicGenome g : equipped(bearer)) {
            Signature sig = g.signature();
            if (!sig.stacked() || !sig.blessing() || !sig.trigger().equals(trigger)) continue;
            Afflictions.get(bearer).ifPresent(a -> {
                Afflictions.SignatureStacks s = blessing(bearer, a, g);
                int before = s.state.gain(sig, sig.gainPerTrigger(), bearer.level().getGameTime());
                if (before < 0) return;
                if (sig.twist().equals(SignatureParts.SPREAD)) spreadBlessing(bearer, g, sig.gainPerTrigger());
                if (before < sig.maxStacks() && s.state.full(sig)) onFull(bearer, s);
            });
        }
    }

    private static Afflictions.SignatureStacks blessing(LivingEntity bearer, Afflictions a, RelicGenome g) {
        Afflictions.SignatureStacks s = a.blessings.computeIfAbsent(g.seed(), k -> new Afflictions.SignatureStacks());
        if (s.genome != g) {
            s.sig = g.signature();
            s.genome = g;
            s.owner = bearer.getUUID();
            s.refDamage = CastProfile.of(g, RelicContent.pool(), CastContext.book(bearer)).damage();
            s.style = ElementStyle.of(g.elements().isEmpty() ? "" : g.elements().get(0));
        }
        return s;
    }

    /** A blessing filled up: a nova bursts at once; the others say they're ready. */
    private static void onFull(LivingEntity bearer, Afflictions.SignatureStacks s) {
        Signature sig = s.sig;
        if (sig.consume().equals("nova")) {
            s.state.consume(sig);
            CastContext ctx = CastContext.of(bearer, s.genome, 1.0);
            Vec3 at = bearer.getBoundingBox().getCenter();
            Visuals.rupture(ctx, at, SignatureParts.BURST_RADIUS);
            sound(bearer, SoundEvents.GENERIC_EXPLODE, 1.3f);
            AfflictionService.burst(ctx, at, SignatureParts.BURST_RADIUS, sig.consumePower() * s.refDamage, bearer);
            tell(bearer, "nova", sig);
        } else if (sig.consumeNeedsFull()) {
            sound(bearer, SoundEvents.AMETHYST_BLOCK_RESONATE, 1.4f);
            if (bearer instanceof ServerPlayer p) {
                p.displayClientMessage(Component.translatable("message.relicforge.signature.ready", sig.name())
                        .withStyle(ChatFormatting.LIGHT_PURPLE), true);
            }
        }
        if (bearer.level() instanceof ServerLevel level) Visuals.send(level, VfxPacket.Kind.SWIRL, s.genome, bearer.position(), bearer.position(), 0.9f, 1);
    }

    /** The spread twist on a blessing: allied players and the bearer's pets nearby gain it too. */
    private static void spreadBlessing(LivingEntity bearer, RelicGenome g, int amount) {
        AABB near = bearer.getBoundingBox().inflate(SignatureParts.ALLY_RADIUS);
        for (LivingEntity e : bearer.level().getEntitiesOfClass(LivingEntity.class, near, e -> e != bearer && e.isAlive()
                && ((e instanceof Player && bearer.isAlliedTo(e)) || (e instanceof TamableAnimal t && t.isOwnedBy(bearer))))) {
            Afflictions.get(e).ifPresent(a -> {
                Afflictions.SignatureStacks s = blessing(bearer, a, g);
                s.state.add(g.signature(), amount);
            });
        }
    }

    /** Spends a blessing's stacks for its consume rule (guard, unleash, rescue); names it to the bearer. */
    static void spend(LivingEntity bearer, Afflictions.SignatureStacks s) {
        s.state.consume(s.sig);
        if (bearer.level() instanceof ServerLevel level) {
            Visuals.send(level, VfxPacket.Kind.BURST, s.genome, bearer.getBoundingBox().getCenter(), bearer.getBoundingBox().getCenter(), 0.6f, 14);
        }
        sound(bearer, switch (s.sig.consume()) {
            case "guard" -> SoundEvents.SHIELD_BLOCK;
            case "unleash" -> SoundEvents.PLAYER_ATTACK_CRIT;
            default -> SoundEvents.TOTEM_USE;
        }, 1.2f);
        tell(bearer, s.sig.consume(), s.sig);
    }

    /**
     * Unleash, for a relic hit about to land: the bearer's full unleash blessings are spent for their bonus.
     * @return the damage multiplier (1 with none)
     */
    public static double unleash(LivingEntity bearer) {
        Afflictions a = Afflictions.get(bearer).orElse(null);
        if (a == null || a.blessings.isEmpty()) return 1;
        double mult = 1;
        for (Afflictions.SignatureStacks s : List.copyOf(a.blessings.values())) {
            if (s.sig.consume().equals("unleash") && s.state.full(s.sig)) {
                mult *= 1 + s.sig.consumePower();
                spend(bearer, s);
            }
        }
        return mult;
    }

    // --- ticking ----------------------------------------------------------------------------------

    /** Decay, rot and mend each second, and the movement and armour changes. Runs from AfflictionService.tick. */
    public static void tick(LivingEntity entity, Afflictions a) {
        if (a.marks.isEmpty() && a.blessings.isEmpty()) return;
        ServerLevel level = (ServerLevel) entity.level();
        boolean second = entity.tickCount % 20 == 0;
        boolean visual = entity.tickCount % 10 == 5;
        boolean changed = false;

        Iterator<Map.Entry<Long, Afflictions.SignatureStacks>> it = a.marks.entrySet().iterator();
        while (it.hasNext()) {
            Afflictions.SignatureStacks s = it.next().getValue();
            changed |= s.state.tick(s.sig);
            if (s.state.expired()) {
                it.remove();
                changed = true;
                continue;
            }
            int n = s.state.stacks();
            if (second && s.sig.has("rot") && entity.isAlive()) {
                LivingEntity owner = entity(level, s.owner);
                entity.invulnerableTime = 0;
                VariantHealth.hurt(entity, com.jams.relicforge.registry.ModDamageTypes.source(level, s.style.damage(), owner),
                        s.sig.value("rot", n) * s.refDamage);
            }
            if (visual) Visuals.marks(level, s.genome, entity, n);
        }
        Iterator<Map.Entry<Long, Afflictions.SignatureStacks>> bit = a.blessings.entrySet().iterator();
        while (bit.hasNext()) {
            Afflictions.SignatureStacks s = bit.next().getValue();
            changed |= s.state.tick(s.sig);
            if (s.state.expired()) {
                bit.remove();
                changed = true;
                continue;
            }
            if (second && s.sig.has("mend") && entity.isAlive() && entity.getHealth() < entity.getMaxHealth()) {
                entity.heal((float) (s.sig.value("mend", s.state.stacks()) * entity.getMaxHealth()));
            }
            if (second && !entity.isInvisible()) {
                Visuals.send(level, VfxPacket.Kind.SWIRL, s.genome, entity.position(), entity.position(), 0.5f, 0.4f);
            }
        }
        if (changed || second) updateAttributes(entity, a);
    }

    /** Sum of one facet over a creature's signatures. */
    public static double total(Map<Long, Afflictions.SignatureStacks> map, String facet) {
        double t = 0;
        for (Afflictions.SignatureStacks s : map.values()) if (s.sig.has(facet)) t += s.sig.value(facet, s.state.stacks());
        return t;
    }

    private static void updateAttributes(LivingEntity e, Afflictions a) {
        double slow = Math.min(MAX_SLOW, total(a.marks, "slow"));
        double quicken = Math.min(MAX_QUICKEN, total(a.blessings, "quicken"));
        // Slow and quicken share one modifier, so they meet in the middle.
        modifier(e, Attributes.MOVEMENT_SPEED, SLOW_ID, "relicforge signature speed", quicken - slow);
        modifier(e, Attributes.ARMOR, SHRED_ID, "relicforge signature shred", -Math.min(MAX_SHRED, total(a.marks, "shred")));
    }

    private static void modifier(LivingEntity e, Attribute attribute, UUID id, String name, double amount) {
        AttributeInstance inst = e.getAttribute(attribute);
        if (inst == null) return;
        AttributeModifier current = inst.getModifier(id);
        if (current != null && Math.abs(current.getAmount() - amount) < 1e-4) return;
        if (current != null) inst.removeModifier(id);
        if (Math.abs(amount) > 1e-4) {
            inst.addTransientModifier(new AttributeModifier(id, name, amount, AttributeModifier.Operation.MULTIPLY_TOTAL));
        }
    }

    // --- helpers ------------------------------------------------------------------------------------

    /** Would a relic of this caster's harm {@code e}: a valid target that isn't an ally or the caster's pet. */
    static boolean enemy(CastContext ctx, LivingEntity e) {
        LivingEntity caster = ctx.caster();
        return Targeting.isValidTarget(ctx, e) && !caster.isAlliedTo(e) && !(e instanceof TamableAnimal t && t.isOwnedBy(caster));
    }

    @Nullable
    private static LivingEntity nearest(CastContext ctx, LivingEntity from, double radius) {
        return ctx.level().getEntitiesOfClass(LivingEntity.class, from.getBoundingBox().inflate(radius), e -> e != from && enemy(ctx, e))
                .stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(from))).orElse(null);
    }

    @Nullable
    static LivingEntity entity(ServerLevel level, @Nullable UUID id) {
        return id != null && level.getEntity(id) instanceof LivingEntity l ? l : null;
    }

    private static void sound(LivingEntity at, SoundEvent sound, float pitch) {
        at.level().playSound(null, at.getX(), at.getY(), at.getZ(), sound, SoundSource.PLAYERS, 0.9f, pitch);
    }

    private static void tell(LivingEntity who, String what, Signature sig) {
        if (who instanceof ServerPlayer p) {
            p.displayClientMessage(Component.translatable("message.relicforge.signature." + what, sig.name())
                    .withStyle(sig.blessing() ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.AQUA), true);
        }
    }
}
