package com.jams.relicforge.summon;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.cast.DeliveryRules;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.NecromancyRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.summon.Grafting;
import com.jams.relicforge.core.summon.Ossuary;
import com.jams.relicforge.core.summon.Remains;
import com.jams.relicforge.core.summon.ThrallBodies;
import com.jams.relicforge.core.summon.ThrallRoster;
import com.jams.relicforge.core.summon.ThrallSpec;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.rite.RiteHandler;
import com.jams.relicforge.registry.ModEntities;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.FlyingMob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.FlyingAnimal;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.Tags;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Necromancy, the Minecraft half of {@link NecromancyRite} (rf58): the dead rise as Facsimiles of
 * themselves, bound to whoever raised them.
 *
 * <ul>
 *   <li>A kill by a necromancer relic leaves remains in its <b>ossuary</b> (on the relic stack, so
 *       it travels with it), up to the rite's capacity, oldest out first.</li>
 *   <li>Its rite raises a thrall on a kill (by chance), on a marked death, or on a raise_dead cast
 *       (from fresh corpses where you aim, then from the ossuary's recipe).</li>
 *   <li>A grave mark (the grave_mark and raise_thrall primitives) makes the marked one rise when it
 *       dies, whatever kills it.</li>
 *   <li>Each owner's relic keeps up to its thrall count standing; one more and the oldest crumbles.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class ThrallService {
    private ThrallService() {}

    /** On the relic stack: the ossuary as JSON (core.summon.Ossuary). */
    public static final String OSSUARY = "RelicOssuary";
    /** In a creature's persistent data: who it rises for if it dies before the mark runs out. */
    private static final String GRAVE = "RelicforgeGrave";
    /** On a dead creature that already rose, so two rites can't raise it twice. */
    private static final String RISEN = "RelicforgeRisen";
    /** How long a corpse stays fresh enough for a raise_dead cast, in ticks. */
    public static final int FRESH_TICKS = 200;
    private static final int MAX_CORPSES = 64;

    /** owner|relic -> that relic's thralls, oldest first. Rebuilt from the thralls themselves after a restart. */
    private static final Map<String, ThrallRoster> ROSTERS = new HashMap<>();

    private record Corpse(Remains remains, ResourceKey<Level> dimension, Vec3 at, long time) {}

    private static final ArrayDeque<Corpse> CORPSES = new ArrayDeque<>();

    /** The necromancy rite's handler: raise_dead casts, kills and marked deaths. */
    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            return castRaise(ctx, rite);
        }

        @Override
        public void trigger(CastContext ctx, Rite rite, String trigger, LivingEntity subject) {
            if (!raisable(subject) || subject.getPersistentData().getBoolean(RISEN)) return;
            ThrallSpec spec = ThrallSpec.of(rite);
            // A kill rises by chance; a marked death (the stacks were the price) always does.
            if (trigger.equals(Rite.KILL) && ctx.level().getRandom().nextDouble() >= spec.chance()) return;
            consumeCorpse(subject);
            subject.getPersistentData().putBoolean(RISEN, true);
            raise(ctx.caster(), ctx.genome(), rite, remainsOf(subject), null, ctx.level(), subject.position());
        }

        /** The ossuary page (rf83; before, its own screen): only once there are remains to shape. */
        @Override
        public com.jams.relicforge.core.ui.panel.Page panel(net.minecraft.server.level.ServerPlayer player, ItemStack stack,
                RelicGenome genome, Rite rite, java.util.Map<String, String> view) {
            Ossuary o = ossuary(stack);
            if (o.isEmpty()) return null;
            ThrallSpec spec = ThrallSpec.of(rite);
            String body = null;
            java.util.List<String> refused = java.util.List.of();
            try {
                var pool = com.jams.relicforge.RelicContent.bodies();
                Grafting.Result r = Grafting.build(pool, ThrallBodies.all(pool, o), o.recipe(), spec.grafts());
                body = r.body().toJson();
                refused = r.refused();
            } catch (RuntimeException e) {
                // A remains whose parts this server lacks: no preview, the raise still checks the recipe.
            }
            return com.jams.relicforge.core.summon.OssuaryPanel.page(o, spec, body, refused, view);
        }

        @Override
        public void apply(net.minecraft.server.level.ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite,
                com.jams.relicforge.core.ui.panel.PanelAction action, java.util.Map<String, String> view) {
            Ossuary o = ossuary(stack);
            if (o.isEmpty()) return;
            Ossuary next = com.jams.relicforge.core.summon.OssuaryPanel.apply(o, ThrallSpec.of(rite), action, view);
            if (!next.equals(o)) setOssuary(stack, next);
        }
    };

    // --- remains ---------------------------------------------------------------------------------------

    /** Whether something can rise: not a player, a boss, a thrall already, or a thing that isn't alive. */
    public static boolean raisable(LivingEntity e) {
        return !(e instanceof Player) && !(e instanceof ArmorStand) && !e.getType().is(Tags.EntityTypes.BOSSES)
                && !(e instanceof Facsimile f && (f.isThrall() || f.isMinion()));
    }

    /** What a creature leaves for a necromancer. */
    public static Remains remainsOf(LivingEntity e) {
        var key = ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
        AttributeInstance attack = e.getAttribute(Attributes.ATTACK_DAMAGE);
        String habitat = Remains.LAND;
        String body = "";
        if (e instanceof Facsimile f) {
            BodyGenome g = f.genome();
            if (g != null) body = g.toJson();
            if (f.traits().fish() || f.traits().aquatic()) habitat = Remains.SEA;
            else if (f.traits().winged()) habitat = Remains.AIR;
        } else if (e instanceof WaterAnimal) {
            habitat = Remains.SEA;
        } else if (e instanceof FlyingMob || e instanceof FlyingAnimal || e.isNoGravity()) {
            habitat = Remains.AIR;
        }
        return new Remains(key == null ? "" : key.toString(), e.getType().getDescriptionId(), e.getMaxHealth(),
                attack == null ? 2 : attack.getValue(), e.getBbWidth(), e.getBbHeight(), habitat, body,
                e.getUUID().getLeastSignificantBits());
    }

    /** Files a kill's remains in the relic's ossuary, when the rite keeps one. */
    public static void keepRemains(CastContext ctx, Rite rite, LivingEntity dead) {
        if (ctx.caster() instanceof Player p) keepRemains(p, ctx.genome(), rite, dead);
    }

    /**
     * Files {@code dead}'s remains in {@code relic}'s ossuary, when its rite keeps one. The same death
     * is never filed twice (a relic kill and a marked death can both report it).
     */
    public static void keepRemains(Player p, RelicGenome relic, Rite rite, LivingEntity dead) {
        ThrallSpec spec = ThrallSpec.of(rite);
        if (spec.ossuary() <= 0 || !raisable(dead)) return;
        ItemStack stack = relicStack(p, relic.seed());
        if (stack.isEmpty()) return;
        Ossuary o = ossuary(stack);
        Remains r = remainsOf(dead);
        if (o.remains().stream().anyMatch(k -> k.seed() == r.seed() && k.source().equals(r.source()))) return;
        setOssuary(stack, o.with(r, spec.ossuary()));
        SpatialCore.get(p).ifPresent(SpatialCore::markAllDirty);
    }

    /**
     * rf64: whatever a player kills, by any means, goes into the ossuary of every necromancy relic they
     * have equipped (before, only the relic's own kills did, so a raise_dead relic's ossuary stayed empty).
     */
    private static void fileKill(LivingEntity dead, net.minecraft.world.damagesource.DamageSource source) {
        if (!(source.getEntity() instanceof Player killer) || killer == dead) return;
        for (RelicGenome g : com.jams.relicforge.effect.SignatureService.equipped(killer)) {
            Rite rite = g.signature().rite();
            if (rite.kind().equals(NecromancyRite.ID)) keepRemains(killer, g, rite, dead);
        }
    }

    public static Ossuary ossuary(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null || !tag.contains(OSSUARY) ? Ossuary.EMPTY : Ossuary.fromJson(tag.getString(OSSUARY));
    }

    public static void setOssuary(ItemStack stack, Ossuary o) {
        if (o.isEmpty() && o.recipe().none()) stack.removeTagKey(OSSUARY);
        else stack.getOrCreateTag().putString(OSSUARY, o.toJson());
    }

    /** The stack of the relic with this seed: in the core, else in either hand. */
    public static ItemStack relicStack(Player p, long seed) {
        SpatialCore core = SpatialCore.get(p).orElse(null);
        if (core != null) {
            for (int i = 0; i < SpatialCore.SEATS; i++) {
                RelicGenome g = core.genome(i);
                if (g != null && g.seed() == seed) return core.seatStack(i);
            }
        }
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack s = p.getItemInHand(hand);
            if (RelicNbt.fromStack(s).map(g -> g.seed() == seed).orElse(false)) return s;
        }
        return ItemStack.EMPTY;
    }

    /**
     * {@link #relicStack}, but empty for a relic bound in an emblem (time-locked: Fortune's luck doesn't move while it
     * sits there). Collections that should last in an emblem (an ossuary, a shadow hold, a covenant) write to
     * relicStack and call SpatialCore.markAllDirty, which puts the member back into the emblem.
     */
    public static ItemStack keptStack(Player p, long seed) {
        SpatialCore core = SpatialCore.get(p).orElse(null);
        if (core != null) {
            for (int seat = 0; seat < SpatialCore.SEATS; seat++) {
                RelicGenome g = core.genome(seat);
                if (g != null && g.seed() == seed && core.timeLocked(seat)) return ItemStack.EMPTY;
            }
        }
        return relicStack(p, seed);
    }

    // --- raising ---------------------------------------------------------------------------------------

    /**
     * Raises a thrall imitating {@code remains} at {@code at}, bound to {@code owner}.
     *
     * @param body the body to wear (a recipe's graft), or null to grow one from the remains
     */
    @Nullable
    public static Facsimile raise(LivingEntity owner, RelicGenome relic, Rite rite, Remains remains, @Nullable BodyGenome body,
                                  ServerLevel level, Vec3 at) {
        if (!RelicContent.bodies().complete()) return null;
        ThrallSpec spec = ThrallSpec.of(rite);
        BodyGenome wear = body != null ? body : ThrallBodies.of(RelicContent.bodies(), remains);
        EntityType<Facsimile> type = switch (remains.habitat()) {
            case Remains.SEA -> ModEntities.SUNKEN_FACSIMILE.get();
            case Remains.AIR -> ModEntities.WINGED_FACSIMILE.get();
            default -> ModEntities.FACSIMILE.get();
        };
        Facsimile thrall = type.create(level);
        if (thrall == null) return null;
        thrall.moveTo(at.x, at.y, at.z, owner.getYRot(), 0);
        thrall.becomeThrall(owner, relic, spec, remains, wear,
                spec.health(remains, relic.level(), relic.potency()), spec.attack(remains, relic.level(), relic.potency()));
        level.addFreshEntity(thrall);
        long now = level.getGameTime();
        for (String gone : roster(owner.getUUID(), relic.seed()).admit(thrall.getStringUUID(), now, spec.thralls())) {
            Entity old = level.getEntity(UUID.fromString(gone));
            if (old instanceof Facsimile f) crumble(f);
        }
        if (owner instanceof ServerPlayer sp && NecromancyRite.ID.equals(relic.signature().rite().kind())) {
            com.jams.relicforge.advancement.CodeAdvancements.award(sp, "cornerstones/root");
            com.jams.relicforge.advancement.CodeAdvancements.award(sp, "cornerstones/necromancy");
            if (thralls(sp).stream().filter(f -> f.thrallGenome() != null
                    && NecromancyRite.ID.equals(f.thrallGenome().signature().rite().kind())).count() >= 10) {
                com.jams.relicforge.advancement.CodeAdvancements.award(sp, "cornerstones/necromancy_mythic");
            }
        }
        Visuals.cue(level, relic, com.jams.relicforge.core.visual.PowerCue.THRALL_RISE, at, at, thrall.getBbHeight(), 0);
        com.jams.relicforge.effect.RelicSounds.play(level, at.x, at.y, at.z, SoundEvents.ZOMBIE_VILLAGER_CONVERTED, SoundSource.HOSTILE, 0.9f, 0.6f);
        return thrall;
    }

    /**
     * A raise_dead cast: the ground erupts where you aim (its payloads hit what's there), then the
     * fresh dead there rise, and the ossuary's recipe fills the rest, up to the rite's count.
     */
    private static Targeting.Hit castRaise(CastContext ctx, Rite rite) {
        ServerLevel level = ctx.level();
        Vec3 point = Targeting.blockEnd(ctx, ctx.eye(), ctx.look(), ctx.profile().range());
        double radius = DeliveryRules.RAISE_RADIUS;
        Visuals.eruption(ctx, point, radius);
        List<LivingEntity> hit = Targeting.inArea(ctx, point, radius);
        if (ctx.echo() || ctx.depth() > 0) return new Targeting.Hit(hit, point, 1.0, false);
        ThrallSpec spec = ThrallSpec.of(rite);
        // After the payloads land (next tick), so what the eruption kills is fresh too.
        com.jams.relicforge.effect.RelicScheduler.later(1, () -> {
            int raised = 0;
            long now = level.getGameTime();
            for (Iterator<Corpse> it = CORPSES.descendingIterator(); it.hasNext() && raised < spec.thralls(); ) {
                Corpse c = it.next();
                if (!c.dimension().equals(level.dimension()) || now - c.time() > FRESH_TICKS || c.at().distanceTo(point) > radius + 2) continue;
                it.remove();
                if (raise(ctx.caster(), ctx.genome(), rite, c.remains(), null, level, c.at()) != null) raised++;
            }
            Ossuary o = ctx.caster() instanceof Player p ? ossuary(relicStack(p, ctx.genome().seed())) : Ossuary.EMPTY;
            // The ossuary's recipe fills the rest: up to the rite's count standing (rf64; before, it only
            // answered when there were no fresh dead at all).
            int standing = roster(ctx.caster().getUUID(), ctx.genome().seed()).entries().size();
            int room = Math.max(raised == 0 ? 1 : 0, spec.thralls() - standing);
            if (!o.isEmpty() && room > 0) {
                Grafting.Result body = ThrallBodies.raise(RelicContent.bodies(), o, spec.grafts());
                Remains base = o.remains().get(o.recipe().baseIn(o.remains().size()));
                for (int i = 0; i < room; i++) {
                    Vec3 at = point.add((i % 3 - 1) * 1.2, 0, (i / 3) * 1.2);
                    if (raise(ctx.caster(), ctx.genome(), rite, base, body.body(), level, at) != null) raised++;
                }
            } else if (raised == 0) {
                // Nothing at all: the ground gives up something of its own.
                raise(ctx.caster(), ctx.genome(), rite, GRAVE_DIRT, null, level, point);
                if (ctx.caster() instanceof net.minecraft.server.level.ServerPlayer sp && spec.ossuary() > 0) {
                    sp.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.relicforge.ossuary.empty")
                            .withStyle(net.minecraft.ChatFormatting.GRAY), true);
                }
            }
        });
        return new Targeting.Hit(hit, point, 1.0, false);
    }

    /** raise_thrall: the hit just killed {@code dead}; it rises (by the relic's rite, or plain numbers without one). */
    public static void raiseFrom(CastContext ctx, LivingEntity dead) {
        if (!raisable(dead) || dead.getPersistentData().getBoolean(RISEN)) return;
        Rite rite = ctx.genome().signature().rite();
        if (!rite.kind().equals(NecromancyRite.ID)) rite = DEFAULT_RITE;
        dead.getPersistentData().putBoolean(RISEN, true);
        consumeCorpse(dead);
        raise(ctx.caster(), ctx.genome(), rite, remainsOf(dead), null, ctx.level(), dead.position());
    }

    /** What rises when there's nothing to raise: a person-sized something that was buried here. */
    private static final Remains GRAVE_DIRT = new Remains("relicforge:grave", "entity.relicforge.grave", 20, 3, 0.6, 1.9,
            Remains.LAND, "", 0x6E3A1C0FL);

    /** Grave-marks a creature: if it dies within {@code ticks}, it rises for {@code owner}'s relic. */
    public static void graveMark(LivingEntity target, LivingEntity owner, RelicGenome relic, int ticks) {
        if (!raisable(target)) return;
        CompoundTag t = new CompoundTag();
        t.putUUID("Owner", owner.getUUID());
        t.put("Relic", RelicNbt.write(relic));
        t.putLong("Until", target.level().getGameTime() + Math.max(1, ticks));
        target.getPersistentData().put(GRAVE, t);
        if (target.level() instanceof ServerLevel sl) {
            Visuals.cue(sl, relic, com.jams.relicforge.core.visual.PowerCue.GRAVE_MARK, target.getEyePosition(), target.getEyePosition(), target.getBbWidth(), 0);
        }
    }

    // --- thralls ---------------------------------------------------------------------------------------

    public static ThrallRoster roster(UUID owner, long relic) {
        return ROSTERS.computeIfAbsent(owner + "|" + relic, k -> new ThrallRoster());
    }

    /** A thrall from before a restart checks back in (Facsimile, on its first tick). */
    public static void rejoin(Facsimile thrall) {
        if (thrall.thrallOwner() == null) return;
        com.jams.relicforge.covenant.CovenantService.onRejoin(thrall);   // rf447: a stale spirit copy fades
        if (!thrall.isAlive()) return;
        ThrallRoster r = roster(thrall.thrallOwner(), thrall.thrallRelic());
        if (r.entries().stream().noneMatch(e -> e.id().equals(thrall.getStringUUID()))) {
            r.admit(thrall.getStringUUID(), thrall.thrallRaisedAt(), Integer.MAX_VALUE);
        }
    }

    public static void forget(Facsimile thrall) {
        if (thrall.thrallOwner() != null) roster(thrall.thrallOwner(), thrall.thrallRelic()).remove(thrall.getStringUUID());
    }

    /** Every standing thrall of an owner (any relic), in the owner's level. */
    public static List<Facsimile> thralls(LivingEntity owner) {
        List<Facsimile> out = new ArrayList<>();
        if (!(owner.level() instanceof ServerLevel level)) return out;
        String prefix = owner.getUUID() + "|";
        for (Map.Entry<String, ThrallRoster> e : ROSTERS.entrySet()) {
            if (!e.getKey().startsWith(prefix)) continue;
            for (ThrallRoster.Entry t : e.getValue().entries()) {
                // Puppets share the roster but answer only their strings (puppet.PuppetService), never thrall commands.
                if (level.getEntity(UUID.fromString(t.id())) instanceof Facsimile f && f.isAlive() && !f.isPuppet()) out.add(f);
            }
        }
        return out;
    }

    /** command_thralls: every thrall of the caster turns on {@code target}. */
    public static void command(LivingEntity owner, LivingEntity target) {
        if (target == owner || !target.isAlive()) return;
        for (Facsimile f : thralls(owner)) {
            if (!f.isAlliedTo(target)) f.setTarget(target);
        }
    }

    /** sacrifice_thrall: the owner's oldest thrall crumbles (never a covenant spirit, rf447). @return whether there was one */
    public static boolean sacrifice(LivingEntity owner) {
        Facsimile oldest = null;
        long oldestAt = Long.MAX_VALUE;
        for (Facsimile f : thralls(owner)) {
            if (com.jams.relicforge.covenant.CovenantService.isSpirit(f)) continue;
            if (f.thrallRaisedAt() < oldestAt) {
                oldestAt = f.thrallRaisedAt();
                oldest = f;
            }
        }
        if (oldest == null) return false;
        crumble(oldest, true);
        return true;
    }

    /** A thrall's time is up (or it was pushed out): it falls to dust, no drops, no death. */
    public static void crumble(Facsimile thrall) {
        crumble(thrall, false);
    }

    private static void crumble(Facsimile thrall, boolean sacrificed) {
        com.jams.relicforge.covenant.CovenantService.onDrift(thrall);   // rf447: a spirit drifts back into its relic
        forget(thrall);
        if (thrall.level() instanceof ServerLevel sl) {
            RelicGenome g = thrall.thrallGenome();
            com.jams.relicforge.cast.RelicLook look = g != null ? com.jams.relicforge.cast.RelicLook.of(g)
                    : new com.jams.relicforge.cast.RelicLook(thrall.thrallRelic(), 0, "", List.of());
            Visuals.cue(sl, look, com.jams.relicforge.core.visual.PowerCue.THRALL_CRUMBLE, thrall.position(), thrall.position(), thrall.getBbHeight(), sacrificed ? 1 : 0);
            com.jams.relicforge.effect.RelicSounds.play(sl, thrall.getX(), thrall.getY(), thrall.getZ(), SoundEvents.SKELETON_DEATH, SoundSource.HOSTILE, 0.7f, 0.5f);
        }
        thrall.discard();
    }

    /** A thrall was killed: the tithe perk pays its owner. */
    public static void onThrallDeath(Facsimile thrall, @Nullable LivingEntity owner) {
        forget(thrall);
        com.jams.relicforge.covenant.CovenantService.onDeath(thrall, owner);   // rf447: a covenant spirit is gone for good
        if (owner != null && owner.isAlive() && thrall.thrallPerk().equals("tithe")) {
            owner.heal((float) (owner.getMaxHealth() * thrall.thrallPerkPower()));
            if (owner.level() instanceof ServerLevel sl && thrall.thrallGenome() != null) {
                Visuals.send(sl, com.jams.relicforge.network.VfxPacket.Kind.TETHER, thrall.thrallGenome(),
                        thrall.getBoundingBox().getCenter(), owner.getBoundingBox().getCenter(), 0.3f, 1);
            }
        }
    }

    /** A thrall's blow landed: the kin perk lays its relic's stacks. */
    public static void onThrallHit(Facsimile thrall, LivingEntity owner, LivingEntity target) {
        if (thrall.isPuppet()) com.jams.relicforge.puppet.PuppetService.onHit(thrall, owner, target);
        if (com.jams.relicforge.covenant.CovenantService.isSpirit(thrall)) com.jams.relicforge.covenant.CovenantService.onSpiritHit(thrall, target);
        if (!thrall.thrallPerk().equals("kin") || thrall.thrallGenome() == null) return;
        CastContext ctx = CastContext.of(owner, thrall.thrallGenome(), 1.0);
        int stacks = (int) Math.max(1, Math.round(thrall.thrallPerkPower()));
        com.jams.relicforge.effect.AfflictionService.addStacks(ctx, target, stacks);
        for (int i = 0; i < stacks; i++) com.jams.relicforge.effect.SignatureService.onRelicHit(ctx, target);
    }

    // --- events ----------------------------------------------------------------------------------------

    /** Deaths: grave marks rise, and every raisable death leaves a corpse fresh for a while. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onDeath(LivingDeathEvent event) {
        LivingEntity dead = event.getEntity();
        if (event.isCanceled() || !(dead.level() instanceof ServerLevel level) || !raisable(dead)) return;
        CompoundTag mark = dead.getPersistentData().getCompound(GRAVE);
        if (mark.hasUUID("Owner") && level.getGameTime() <= mark.getLong("Until")) {
            fileKill(dead, event.getSource());
            dead.getPersistentData().remove(GRAVE);
            dead.getPersistentData().putBoolean(RISEN, true);
            Entity owner = level.getEntity(mark.getUUID("Owner"));
            RelicGenome relic = RelicNbt.read(mark.getCompound("Relic")).orElse(null);
            if (owner instanceof LivingEntity o && o.isAlive() && relic != null) {
                Rite rite = relic.signature().rite();
                if (!rite.kind().equals(NecromancyRite.ID)) rite = DEFAULT_RITE;
                raise(o, relic, rite, remainsOf(dead), null, level, dead.position());
                return;
            }
        }
        fileKill(dead, event.getSource());
        CORPSES.addLast(new Corpse(remainsOf(dead), level.dimension(), dead.position(), level.getGameTime()));
        while (CORPSES.size() > MAX_CORPSES) CORPSES.pollFirst();
    }

    /** A grave mark from a relic with no necromancy of its own raises with these numbers. */
    private static final Rite DEFAULT_RITE = Rite.of(NecromancyRite.ID, Rite.KILL, "thralls", 1, "power", 0.4, "seconds", 30);

    private static void consumeCorpse(LivingEntity dead) {
        CORPSES.removeIf(c -> c.at().distanceToSqr(dead.position()) < 0.01);
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        ROSTERS.clear();
        CORPSES.clear();
    }
}
