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
    private static final UUID POISE_ID = UUID.fromString("5b1c6f0e-49a1-4b7e-9d0c-2f6e1a7c4d03");
    private static final UUID ANCHOR_ID = UUID.fromString("5b1c6f0e-49a1-4b7e-9d0c-2f6e1a7c4d04");

    /** All signatures together never slow, shred or quicken past these. */
    public static final double MAX_SLOW = 0.75, MAX_SHRED = 0.9, MAX_QUICKEN = 0.6;
    /** All together never cut damage taken or dealt past these, nor raise it past MAX_RAISE. */
    public static final double MAX_WARD = 0.6, MAX_WEAKEN = 0.75, MAX_RAISE = 1.0;
    /** rf71: all together never make blows miss, crit, poise or drag past these. */
    public static final double MAX_FALTER = 0.5, MAX_KEEN = 0.6, MAX_POISE = 0.8, MAX_ANCHOR = 0.9, MAX_THIRST = 0.3;

    /** The relic's signature in play: {@link Signature#NONE} while it sleeps (a Common below level 5, rf119). */
    public static Signature live(RelicGenome g) {
        Signature s = com.jams.relicforge.core.rank.RankRules.signature(g); // rf124: an awakened relic's is stronger
        return s.asleep(g.rarity(), g.level()) ? Signature.NONE : s;
    }

    // --- afflictions ---------------------------------------------------------------------------

    /** A relic hit {@code target} (PayloadApplier, after the hit; the target is alive). */
    public static void onRelicHit(CastContext ctx, LivingEntity target) {
        TenetService.onRelicHit(ctx, target); // rf119: brands and legacies
        Signature sig = live(ctx.genome());
        if (!sig.stacked() || !sig.affliction() || ctx.depth() > 0 || !target.isAlive()) return; // a lone rite has no stacks (rf63)
        if (sig.trigger().equals("blow")) return; // laid by melee blows instead (rf71)
        lay(ctx, sig, target);
    }

    /** The blow trigger (rf71): a melee blow lays the afflictions of the attacker's equipped relics that use it. */
    public static void onBlow(LivingEntity attacker, LivingEntity victim) {
        if (attacker.level().isClientSide() || !victim.isAlive()) return;
        TenetService.onBlow(attacker, victim); // rf119: brands laid by blows, a striker's legacy
        for (RelicGenome g : equipped(attacker)) {
            Signature sig = live(g);
            if (sig.stacked() && sig.affliction() && sig.trigger().equals("blow")) lay(CastContext.of(attacker, g, 1.0), sig, victim);
        }
    }

    private static void lay(CastContext ctx, Signature sig, LivingEntity target) {
        Afflictions.get(target).ifPresent(a -> {
            Afflictions.SignatureStacks s = mark(ctx, a);
            boolean wasFull = s.state.full(sig);
            if (sig.consume().equals("reap") && wasFull) {
                int spent = s.state.consume(sig);
                if (spent > 0) {
                    toll(target, s);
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
            if (before < 5 && s.state.stacks() >= 5 && ctx.caster() instanceof net.minecraft.server.level.ServerPlayer sp) com.jams.relicforge.advancement.CodeAdvancements.award(sp, "relics/stack_5");
            if (sig.has("sting")) {
                AfflictionService.damage(ctx, target, sig.value("sting", s.state.stacks()) * s.refDamage);
                Visuals.burst(ctx, target.getBoundingBox().getCenter(), 6);
            }
            if (sig.twist().equals(SignatureParts.SPREAD)) spreadMark(ctx, target, amount);
            if (s.state.full(sig) && sig.consumeNeedsFull()) payOff(ctx, target, s);
        });
    }

    private static Afflictions.SignatureStacks mark(CastContext ctx, Afflictions a) {
        Afflictions.SignatureStacks s = a.marks.computeIfAbsent(ctx.genome().seed(), k -> new Afflictions.SignatureStacks());
        s.sig = com.jams.relicforge.core.rank.RankRules.signature(ctx.genome());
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
                int ticks = com.jams.relicforge.stats.StatEffects.statusTicks(target, ModEffects.ROOTED.get(), (int) Math.round(sig.consumePower() * 20));
                // rf81: a creature that tears free of the root (Might) isn't slowed either.
                if (target.addEffect(new MobEffectInstance(ModEffects.ROOTED.get(), ticks, 0, false, true)) || target.hasEffect(ModEffects.ROOTED.get())) {
                    target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ticks, 6, false, false));
                }
                Visuals.prison(ctx.level(), ctx.genome(), target);
                sound(target, SoundEvents.CHAIN_PLACE, 0.6f);
            }
            case "cull" -> {
                s.state.consume(sig);
                double missing = Math.max(0, VariantHealth.max(target) - VariantHealth.current(target));
                if (missing > 0) AfflictionService.damage(ctx, target, sig.consumePower() * missing);
                Visuals.rupture(ctx, at, 1.0);
                sound(target, SoundEvents.PLAYER_ATTACK_SWEEP, 0.6f);
            }
            case "implode" -> {
                s.state.consume(sig);
                implode(ctx, target, sig.consumePower() * s.refDamage);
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
        toll(target, s);
        com.jams.relicforge.rite.RiteRuntime.onConsume(ctx, target);
        tell(ctx.caster(), sig.consume(), sig);
    }

    /** Implode (rf71): enemies around the target are dragged in, then a burst goes off where they land. */
    private static void implode(CastContext ctx, LivingEntity target, double damage) {
        Vec3 at = target.getBoundingBox().getCenter();
        for (LivingEntity e : ctx.level().getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(SignatureParts.IMPLODE_RADIUS),
                e -> e != target && enemy(ctx, e))) {
            Vec3 pull = at.subtract(e.position());
            double d = pull.length();
            if (d < 0.5) continue;
            e.setDeltaMovement(pull.scale(Math.min(1.4, d * 0.3) / d).add(0, 0.25, 0));
            e.hurtMarked = true;
        }
        Visuals.send(ctx.level(), VfxPacket.Kind.SWIRL, ctx.genome(), at, at, (float) SignatureParts.IMPLODE_RADIUS * 0.5f, 1);
        sound(target, SoundEvents.ENDERMAN_TELEPORT, 0.5f);
        com.jams.relicforge.effect.RelicScheduler.later(6, () -> {
            Vec3 now = target.isRemoved() ? at : target.getBoundingBox().getCenter();
            sound(target, SoundEvents.GENERIC_EXPLODE, 1.5f);
            AfflictionService.burst(ctx, now, SignatureParts.BURST_RADIUS, damage, null);
        });
    }

    /**
     * Doom (rf71): what it stored while marked is dealt to it again, now that the stacks have ended
     * (faded or been spent).
     */
    static void toll(LivingEntity target, Afflictions.SignatureStacks s) {
        double stored = s.doomStored;
        s.doomStored = 0;
        if (stored <= 0.01 || !target.isAlive() || !(target.level() instanceof ServerLevel level)) return;
        LivingEntity owner = entity(level, s.owner);
        target.invulnerableTime = 0;
        VariantHealth.hurt(target, com.jams.relicforge.registry.ModDamageTypes.source(level, s.style.damage(), owner), stored);
        Vec3 at = target.getBoundingBox().getCenter();
        Visuals.send(level, VfxPacket.Kind.BURST, s.genome, at, at, target.getBbWidth() * 0.6f, 16);
        RelicSounds.play(level, at.x, at.y, at.z, SoundEvents.BELL_BLOCK, SoundSource.PLAYERS, 1f, 0.5f);
        if (owner != null) tell(owner, "doom", s.sig);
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
                for (int i = 0; i < SpatialCore.SEATS; i++) {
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
            Signature sig = live(g);
            if (!sig.stacked() || !sig.blessing() || !sig.trigger().equals(trigger)) continue;
            Afflictions.get(bearer).ifPresent(a -> {
                Afflictions.SignatureStacks s = blessing(bearer, a, g);
                int before = s.state.gain(sig, sig.gainPerTrigger(), bearer.level().getGameTime());
                if (before < 0) return;
                if (before < 5 && s.state.stacks() >= 5 && bearer instanceof net.minecraft.server.level.ServerPlayer sp) com.jams.relicforge.advancement.CodeAdvancements.award(sp, "relics/stack_5");
                if (sig.twist().equals(SignatureParts.SPREAD)) spreadBlessing(bearer, g, sig.gainPerTrigger());
                if (before < sig.maxStacks() && s.state.full(sig)) onFull(bearer, s);
            });
        }
    }

    private static Afflictions.SignatureStacks blessing(LivingEntity bearer, Afflictions a, RelicGenome g) {
        Afflictions.SignatureStacks s = a.blessings.computeIfAbsent(g.seed(), k -> new Afflictions.SignatureStacks());
        if (s.genome != g) {
            s.sig = com.jams.relicforge.core.rank.RankRules.signature(g);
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
        if (sig.consumesAtOnce()) {
            s.state.consume(sig);
            CastContext ctx = CastContext.of(bearer, s.genome, 1.0);
            Vec3 at = bearer.getBoundingBox().getCenter();
            switch (sig.consume()) {
                case "nova" -> {
                    Visuals.rupture(ctx, at, SignatureParts.BURST_RADIUS);
                    sound(bearer, SoundEvents.GENERIC_EXPLODE, 1.3f);
                    AfflictionService.burst(ctx, at, SignatureParts.BURST_RADIUS, sig.consumePower() * s.refDamage, bearer);
                }
                case "rally" -> {
                    // rf71: you and those who fight beside you are mended at once.
                    bearer.heal((float) (sig.consumePower() * bearer.getMaxHealth()));
                    Visuals.heal(ctx, bearer);
                    for (LivingEntity e : allies(bearer)) {
                        e.heal((float) (sig.consumePower() * e.getMaxHealth()));
                        Visuals.heal(ctx, e);
                    }
                    sound(bearer, SoundEvents.BEACON_POWER_SELECT, 1.4f);
                }
                case "overdrive" -> {
                    int ticks = (int) Math.round(sig.consumePower() * 20);
                    bearer.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, ticks, 1, false, true));
                    bearer.addEffect(new MobEffectInstance(MobEffects.DIG_SPEED, ticks, 1, false, true));
                    bearer.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, ticks, 0, false, true));
                    Visuals.rupture(ctx, at, 1.5);
                    sound(bearer, SoundEvents.BEACON_ACTIVATE, 1.6f);
                }
                default -> {}
            }
            tell(bearer, sig.consume(), sig);
        } else if (sig.consumeNeedsFull()) {
            sound(bearer, SoundEvents.AMETHYST_BLOCK_RESONATE, 1.4f);
            if (bearer instanceof ServerPlayer p) {
                p.displayClientMessage(Component.translatable("message.relicforge.signature.ready", sig.name())
                        .withStyle(ChatFormatting.LIGHT_PURPLE), true);
            }
        }
        if (bearer.level() instanceof ServerLevel level) Visuals.send(level, VfxPacket.Kind.SWIRL, s.genome, bearer.position(), bearer.position(), 0.9f, 1);
    }

    /** Allied players and the bearer's pets nearby. */
    private static List<LivingEntity> allies(LivingEntity bearer) {
        AABB near = bearer.getBoundingBox().inflate(SignatureParts.ALLY_RADIUS);
        return bearer.level().getEntitiesOfClass(LivingEntity.class, near, e -> e != bearer && e.isAlive()
                && ((e instanceof Player && bearer.isAlliedTo(e)) || (e instanceof TamableAnimal t && t.isOwnedBy(bearer))));
    }

    /** The spread twist on a blessing: allied players and the bearer's pets nearby gain it too. */
    private static void spreadBlessing(LivingEntity bearer, RelicGenome g, int amount) {
        for (LivingEntity e : allies(bearer)) {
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

        // Bleed (rf71): how far it moved this last second.
        double moved = 0;
        if (second) {
            Vec3 pos = entity.position();
            if (a.lastPos != null) moved = Math.min(10, pos.distanceTo(a.lastPos));
            a.lastPos = pos;
        }

        List<Afflictions.SignatureStacks> ended = new ArrayList<>();
        Iterator<Map.Entry<Long, Afflictions.SignatureStacks>> it = a.marks.entrySet().iterator();
        while (it.hasNext()) {
            Afflictions.SignatureStacks s = it.next().getValue();
            changed |= s.state.tick(s.sig);
            if (s.state.expired()) {
                it.remove();
                changed = true;
                if (s.doomStored > 0) ended.add(s);
                continue;
            }
            int n = s.state.stacks();
            if (second && moved > 0.3 && s.sig.has("bleed") && entity.isAlive()) {
                LivingEntity owner = entity(level, s.owner);
                entity.invulnerableTime = 0;
                double bled = s.sig.value("bleed", n) * s.refDamage * moved;
                com.jams.relicforge.juice.Juice.quietly(() -> VariantHealth.hurt(entity, com.jams.relicforge.registry.ModDamageTypes.source(level, s.style.damage(), owner),
                        bled)); // rf442: ticks don't confirm
                Vec3 mid = entity.getBoundingBox().getCenter();
                level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(net.minecraft.core.particles.ParticleTypes.BLOCK,
                        net.minecraft.world.level.block.Blocks.REDSTONE_BLOCK.defaultBlockState()), mid.x, mid.y, mid.z, 6, 0.2, 0.3, 0.2, 0);
            }
            if (second && s.sig.has("rot") && entity.isAlive()) {
                LivingEntity owner = entity(level, s.owner);
                entity.invulnerableTime = 0;
                com.jams.relicforge.juice.Juice.quietly(() -> VariantHealth.hurt(entity, com.jams.relicforge.registry.ModDamageTypes.source(level, s.style.damage(), owner),
                        s.sig.value("rot", n) * s.refDamage)); // rf442: ticks don't confirm
            }
            if (visual) Visuals.marks(level, s.genome, entity, n);
        }
        for (Afflictions.SignatureStacks s : ended) toll(entity, s); // after the loop: the toll's damage may touch the marks
        Iterator<Map.Entry<Long, Afflictions.SignatureStacks>> bit = a.blessings.entrySet().iterator();
        while (bit.hasNext()) {
            Afflictions.SignatureStacks s = bit.next().getValue();
            changed |= s.state.tick(s.sig);
            if (s.state.expired()) {
                bit.remove();
                changed = true;
                continue;
            }
            int n = s.state.stacks();
            if (second && s.sig.has("mend") && entity.isAlive() && entity.getHealth() < entity.getMaxHealth()) {
                entity.heal((float) (s.sig.value("mend", n) * entity.getMaxHealth()));
            }
            // Shell (rf71): rebuilt every few seconds, never taking away absorption from elsewhere.
            if (s.sig.has("shell") && entity.tickCount % SignatureParts.SHELL_TICKS == 0 && entity.isAlive()) {
                float shell = (float) (s.sig.value("shell", n) * entity.getMaxHealth());
                if (entity.getAbsorptionAmount() < shell) {
                    entity.setAbsorptionAmount(shell);
                    sound(entity, SoundEvents.ARMOR_EQUIP_DIAMOND, 1.3f);
                }
            }
            // Radiance (rf71): enemies close by burn.
            if (second && s.sig.has("radiance") && entity.isAlive()) radiate(entity, s, s.sig.value("radiance", n) * s.refDamage);
            if (second && !entity.isInvisible()) {
                Visuals.send(level, VfxPacket.Kind.SWIRL, s.genome, entity.position(), entity.position().add(0, entity.getBbHeight(), 0), entity.getBbWidth() / 2, 0.4f);
            }
        }
        if (changed || second) updateAttributes(entity, a);
        // Anchor on fliers (rf71): gravity doesn't touch them, so they're pulled down directly.
        if (a.anchor > 0 && entity.isNoGravity() && !entity.onGround() && !(entity instanceof Player)) {
            entity.setDeltaMovement(entity.getDeltaMovement().add(0, -0.06 * a.anchor, 0));
        }
    }

    /** Sum of one facet over a creature's signatures. */
    public static double total(Map<Long, Afflictions.SignatureStacks> map, String facet) {
        double t = 0;
        for (Afflictions.SignatureStacks s : map.values()) if (s.sig.has(facet)) t += s.sig.value(facet, s.state.stacks());
        return t;
    }

    private static void radiate(LivingEntity bearer, Afflictions.SignatureStacks s, double damage) {
        if (damage <= 0) return;
        CastContext ctx = CastContext.of(bearer, s.genome, 1.0);
        double r = SignatureParts.RADIANCE_RADIUS;
        boolean any = false;
        for (LivingEntity e : bearer.level().getEntitiesOfClass(LivingEntity.class, bearer.getBoundingBox().inflate(r),
                e -> e != bearer && e.isAlive() && e.distanceToSqr(bearer) <= r * r && enemy(ctx, e) && hostileTo(e, bearer))) {
            AfflictionService.damage(ctx, e, damage);
            any = true;
        }
        if (any) Visuals.ring(ctx, bearer.position().add(0, 0.1, 0), r);
    }

    /**
     * Radiance only burns what is hostile: for a player, monsters and anything fighting them; for a
     * creature bearing the relic, only what it's fighting.
     */
    private static boolean hostileTo(LivingEntity e, LivingEntity bearer) {
        if (e instanceof net.minecraft.world.entity.Mob m && m.getTarget() == bearer) return true;
        if (bearer instanceof net.minecraft.world.entity.Mob m) return m.getTarget() == e;
        return e instanceof net.minecraft.world.entity.monster.Enemy;
    }

    static void updateAttributes(LivingEntity e, Afflictions a) {
        double poise = Math.min(MAX_POISE, total(a.blessings, "poise"));
        // rf119: a hobbling brand slows like the slow facet, a leaden vow's price too; a kept vow of swiftness quickens.
        double slow = Math.min(MAX_SLOW, total(a.marks, "slow") + TenetService.brandTotal(a, "hobbled") + a.tenetLeaden) * (1 - poise);
        double quicken = Math.min(MAX_QUICKEN, total(a.blessings, "quicken") + a.tenetSwift);
        // Slow and quicken share one modifier, so they meet in the middle.
        modifier(e, Attributes.MOVEMENT_SPEED, SLOW_ID, "relicforge signature speed", quicken - slow);
        modifier(e, Attributes.ARMOR, SHRED_ID, "relicforge signature shred", -Math.min(MAX_SHRED, total(a.marks, "shred")));
        // rf71: poise resists knockback; anchor drags it down (more gravity: it falls faster and jumps lower).
        modifier(e, Attributes.KNOCKBACK_RESISTANCE, POISE_ID, "relicforge signature poise", poise, AttributeModifier.Operation.ADDITION);
        double anchor = Math.min(MAX_ANCHOR, total(a.marks, "anchor")) * (1 - poise);
        modifier(e, net.minecraftforge.common.ForgeMod.ENTITY_GRAVITY.get(), ANCHOR_ID, "relicforge signature anchor", anchor * 1.2);
        a.anchor = anchor;
    }

    private static void modifier(LivingEntity e, Attribute attribute, UUID id, String name, double amount) {
        modifier(e, attribute, id, name, amount, AttributeModifier.Operation.MULTIPLY_TOTAL);
    }

    private static void modifier(LivingEntity e, Attribute attribute, UUID id, String name, double amount, AttributeModifier.Operation op) {
        AttributeInstance inst = e.getAttribute(attribute);
        if (inst == null) return;
        AttributeModifier current = inst.getModifier(id);
        if (current != null && Math.abs(current.getAmount() - amount) < 1e-4) return;
        if (current != null) inst.removeModifier(id);
        if (Math.abs(amount) > 1e-4) {
            inst.addTransientModifier(new AttributeModifier(id, name, amount, op));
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
        RelicSounds.play(at.level(), at.getX(), at.getY(), at.getZ(), sound, SoundSource.PLAYERS, 0.9f, pitch);
    }

    private static void tell(LivingEntity who, String what, Signature sig) {
        if (who instanceof ServerPlayer p) {
            p.displayClientMessage(Component.translatable("message.relicforge.signature." + what, sig.name())
                    .withStyle(sig.blessing() ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.AQUA), true);
        }
    }
}
