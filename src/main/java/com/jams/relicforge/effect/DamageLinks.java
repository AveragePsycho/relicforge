package com.jams.relicforge.effect;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.ElementStyle;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.compose.DamageRules;
import com.jams.relicforge.core.element.ElementBook;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.network.VfxPacket;
import com.jams.relicforge.registry.ModDamageTypes;
import com.jams.relicforge.support.Allies;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The damage rules and links of rf209 (core.compose.DamageRules): {@code resist} (less, none or more of the
 * named damage), {@code guard} (the caster takes a share of its allies' blows) and {@code link} (split: a
 * share of the caster's blows lands on what it linked; echo: a blow on one linked creature lands on the
 * others too). Nothing here is saved: a restart lets every rule lapse. Damage that ignores invulnerability
 * (the void, /kill) is never touched.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class DamageLinks {
    private DamageLinks() {}

    private record Resist(List<String> words, double share, long until, String key) {}

    private record Guard(UUID protector, double share, long until, RelicGenome look) {}

    private record Link(UUID caster, UUID linked, boolean echo, double share, long until, RelicGenome look) {}

    private static final Map<UUID, List<Resist>> RESISTS = new HashMap<>();
    private static final Map<UUID, List<Guard>> GUARDS = new HashMap<>();
    private static final List<Link> LINKS = new ArrayList<>();
    private static final Map<UUID, Long> SHRUGGED = new HashMap<>();
    /** True while this class is moving damage, so a moved blow isn't moved again. */
    private static boolean moving;

    // --- making rules -----------------------------------------------------------------------------

    /** {@code e} takes {@code share} less of the named damage for {@code ticks} (a recast of the same relic refreshes it). */
    public static void resist(LivingEntity e, List<String> words, double share, int ticks, long relicSeed) {
        String key = relicSeed + ":" + String.join(",", words);
        List<Resist> list = RESISTS.computeIfAbsent(e.getUUID(), k -> new ArrayList<>());
        list.removeIf(r -> r.key.equals(key));
        list.add(new Resist(List.copyOf(words), Math.max(-1, Math.min(1, share)), e.level().getGameTime() + Math.max(1, ticks), key));
    }

    /** {@code protector} takes {@code share} of what {@code ward} takes, for {@code ticks}. */
    public static void guard(LivingEntity protector, LivingEntity ward, double share, int ticks, RelicGenome look) {
        if (protector == ward) return;
        List<Guard> list = GUARDS.computeIfAbsent(ward.getUUID(), k -> new ArrayList<>());
        list.removeIf(g -> g.protector.equals(protector.getUUID()));
        list.add(new Guard(protector.getUUID(), share, protector.level().getGameTime() + Math.max(1, ticks), look));
    }

    /** Binds {@code linked} to {@code caster} for {@code ticks}: split or echo. */
    public static void link(LivingEntity caster, LivingEntity linked, boolean echo, double share, int ticks, RelicGenome look) {
        if (caster == linked) return;
        LINKS.removeIf(l -> l.caster.equals(caster.getUUID()) && l.linked.equals(linked.getUUID()) && l.echo == echo);
        LINKS.add(new Link(caster.getUUID(), linked.getUUID(), echo, share, caster.level().getGameTime() + Math.max(1, ticks), look));
    }

    // --- what holds (rf258: the stack display asks, so a status ends with what it shows) ---------------

    /** Whether {@code protector} still guards anyone. */
    public static boolean guarding(UUID protector) {
        for (List<Guard> l : GUARDS.values()) for (Guard g : l) if (g.protector.equals(protector)) return true;
        return false;
    }

    public static boolean guarded(UUID ward, UUID protector) {
        List<Guard> l = GUARDS.get(ward);
        return l != null && l.stream().anyMatch(g -> g.protector.equals(protector));
    }

    public static boolean linked(UUID linked, UUID caster, boolean echo) {
        for (Link l : LINKS) if (l.echo == echo && l.linked.equals(linked) && l.caster.equals(caster)) return true;
        return false;
    }

    /** Whether {@code caster} still splits its wounds onto anything. */
    public static boolean splitting(UUID caster) {
        for (Link l : LINKS) if (!l.echo && l.caster.equals(caster)) return true;
        return false;
    }

    // --- resist ---------------------------------------------------------------------------------

    /** What a blow of {@code source} on {@code victim} is multiplied by (1 with no rules). */
    private static double multiplier(LivingEntity victim, DamageSource source) {
        List<Resist> list = RESISTS.get(victim.getUUID());
        if (list == null || list.isEmpty() || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return 1;
        long now = victim.level().getGameTime();
        List<Double> shares = new ArrayList<>();
        for (Resist r : list) {
            if (r.until <= now) continue;
            for (String w : r.words) {
                if (matches(source, w)) {
                    shares.add(r.share);
                    break;
                }
            }
        }
        return shares.isEmpty() ? 1 : DamageRules.multiplier(shares);
    }

    /** Whether {@code source} is the damage {@code word} names. */
    static boolean matches(DamageSource source, String word) {
        if (word.startsWith("#")) {
            ResourceLocation tag = ResourceLocation.tryParse(word.substring(1));
            return tag != null && source.is(TagKey.create(Registries.DAMAGE_TYPE, tag));
        }
        if (word.contains(":")) {
            ResourceLocation id = ResourceLocation.tryParse(word);
            return id != null && source.typeHolder().unwrapKey().map(k -> k.location().equals(id)).orElse(false);
        }
        if (ElementBook.DAMAGE_TYPES.contains(word)) return source.is(ElementStyle.damage(word));
        return switch (word) {
            case "any" -> true;
            case "fire" -> source.is(DamageTypeTags.IS_FIRE) || source.is(ModDamageTypes.SCALDING);
            case "freezing" -> source.is(DamageTypeTags.IS_FREEZING) || source.is(ModDamageTypes.COLD);
            case "lightning" -> source.is(DamageTypeTags.IS_LIGHTNING) || source.is(ModDamageTypes.SHOCK);
            case "explosion" -> source.is(DamageTypeTags.IS_EXPLOSION);
            case "fall" -> source.is(DamageTypeTags.IS_FALL);
            case "projectile" -> source.is(DamageTypeTags.IS_PROJECTILE);
            case "magic" -> source.is(DamageTypes.MAGIC) || source.is(DamageTypes.INDIRECT_MAGIC);
            case "wither" -> source.is(DamageTypes.WITHER) || source.is(DamageTypes.WITHER_SKULL);
            case "drowning" -> source.is(DamageTypeTags.IS_DROWNING);
            case "melee" -> source.is(DamageTypes.PLAYER_ATTACK) || source.is(DamageTypes.MOB_ATTACK)
                    || source.is(DamageTypes.MOB_ATTACK_NO_AGGRO);
            case "relic" -> ModDamageTypes.ALL.stream().anyMatch(source::is);
            default -> false;
        };
    }

    /** Immunity stops the blow outright (no flinch, no knockback). */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onAttack(LivingAttackEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide() || multiplier(victim, event.getSource()) > 0) return;
        event.setCanceled(true);
        long now = victim.level().getGameTime();
        Long last = SHRUGGED.put(victim.getUUID(), now);
        if ((last == null || now - last > 10) && victim.level() instanceof ServerLevel level) {
            RelicSounds.play(level, victim.getX(), victim.getY() + 1, victim.getZ(), SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.PLAYERS, 0.6f, 1.6f);
            net.minecraft.world.entity.Entity by = event.getSource().getEntity();
            net.minecraft.world.phys.Vec3 mid = victim.getBoundingBox().getCenter();
            com.jams.relicforge.cast.Visuals.tinted(level, 0xC8E8FF, com.jams.relicforge.core.visual.PowerCue.SHRUG, mid, by != null ? by.getEyePosition() : mid, victim.getBbWidth(), 0);
        }
    }

    @SubscribeEvent
    public static void onHurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide()) return;
        double m = multiplier(victim, event.getSource());
        if (m != 1) event.setAmount((float) (event.getAmount() * m));
    }

    // --- guard and link -------------------------------------------------------------------------

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onDamage(LivingDamageEvent event) {
        LivingEntity victim = event.getEntity();
        if (moving || event.getAmount() <= 0 || !(victim.level() instanceof ServerLevel level)) return;
        if (event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        if (GUARDS.isEmpty() && LINKS.isEmpty()) return;
        long now = level.getGameTime();
        moving = true;
        try {
            float amount = guarded(level, victim, event.getAmount(), now);
            amount = split(level, victim, amount, now);
            event.setAmount(amount);
            echo(level, victim, event.getAmount(), now);
        } finally {
            moving = false;
        }
    }

    /** The strongest guard in reach takes its share (never enough to kill it); returns what's left for the ward. */
    private static float guarded(ServerLevel level, LivingEntity ward, float amount, long now) {
        List<Guard> list = GUARDS.get(ward.getUUID());
        if (list == null) return amount;
        Guard best = null;
        LivingEntity protector = null;
        for (Guard g : list) {
            if (g.until <= now || (best != null && g.share <= best.share)) continue;
            LivingEntity p = living(level, g.protector);
            if (p == null || p.distanceTo(ward) > DamageRules.GUARD_RANGE) continue;
            best = g;
            protector = p;
        }
        if (best == null) return amount;
        double[] carry = DamageRules.carry(amount, best.share, protector.getHealth(), false);
        if (carry[1] <= 0) return amount;
        float taken = taken(protector, protector.damageSources().magic(), (float) carry[1]);
        if (taken <= 0) return amount; // it couldn't take the blow (invulnerable, just struck): the ward does
        thread(level, best.look, ward, protector);
        return amount - taken;
    }

    /** A caster's split links each take their share of the blow; returns what's left for the caster. */
    private static float split(ServerLevel level, LivingEntity caster, float amount, long now) {
        List<Link> mine = new ArrayList<>();
        List<LivingEntity> bodies = new ArrayList<>();
        for (Link l : LINKS) {
            if (l.echo || l.until <= now || !l.caster.equals(caster.getUUID())) continue;
            LivingEntity linked = living(level, l.linked);
            if (linked == null || linked.distanceTo(caster) > DamageRules.LINK_RANGE || !Allies.pvp(caster, linked)) continue;
            mine.add(l);
            bodies.add(linked);
        }
        if (mine.isEmpty()) return amount;
        List<Double> shares = DamageRules.splitShares(mine.stream().map(Link::share).toList());
        double kept = amount;
        for (int i = 0; i < mine.size(); i++) {
            LivingEntity linked = bodies.get(i);
            boolean ally = Allies.of(caster, linked);
            double[] carry = DamageRules.carry(amount, shares.get(i), linked.getHealth(), !ally);
            if (carry[1] <= 0) continue;
            DamageSource src = ally ? linked.damageSources().magic() : linked.damageSources().indirectMagic(caster, caster);
            float taken = taken(linked, src, (float) carry[1]);
            if (taken <= 0) continue;
            kept -= taken;
            thread(level, mine.get(i).look, caster, linked);
        }
        return (float) Math.max(0, kept);
    }

    /**
     * Hurts {@code who} by {@code amount} and returns what it really lost (health and absorption, no more than
     * {@code amount}): nothing when it was invulnerable or still in the frames after a blow, less when a ward
     * softened it. A carrier only takes off the blow what it actually took.
     */
    private static float taken(LivingEntity who, DamageSource src, float amount) {
        float before = who.getHealth() + who.getAbsorptionAmount();
        if (!who.hurt(src, amount)) return 0;
        return Math.max(0, Math.min(amount, before - (who.getHealth() + who.getAbsorptionAmount())));
    }

    /** A blow on one echo-linked creature lands, by its share, on the caster's other echo-linked creatures. */
    private static void echo(ServerLevel level, LivingEntity victim, float amount, long now) {
        if (amount <= 0 || LINKS.isEmpty()) return;
        UUID id = victim.getUUID();
        boolean linked = false;
        for (Link l : LINKS) if (l.echo && l.until > now && l.linked.equals(id)) { linked = true; break; }
        if (!linked) return;
        // one copy, only for a blow that echoes: the hurts below can end links (a death drops them)
        List<Link> links = List.copyOf(LINKS);
        for (Link from : links) {
            if (!from.echo || from.until <= now || !from.linked.equals(id)) continue;
            LivingEntity caster = living(level, from.caster);
            for (Link to : links) {
                if (!to.echo || to.until <= now || !to.caster.equals(from.caster) || to.linked.equals(id)) continue;
                LivingEntity other = living(level, to.linked);
                if (other == null || other.distanceTo(victim) > DamageRules.LINK_RANGE) continue;
                if (other instanceof net.minecraft.world.entity.player.Player && (caster == null || !Allies.pvp(caster, other))) continue;
                DamageSource src = caster != null ? other.damageSources().indirectMagic(caster, caster) : other.damageSources().magic();
                other.hurt(src, (float) (amount * to.share));
                thread(level, to.look, victim, other);
            }
        }
    }

    @Nullable
    private static LivingEntity living(ServerLevel level, UUID id) {
        Entity e = level.getEntity(id);
        return e instanceof LivingEntity l && l.isAlive() ? l : null;
    }

    /** The thread a moved blow runs along, in the colours of the relic that tied it. */
    private static void thread(ServerLevel level, RelicGenome look, LivingEntity a, LivingEntity b) {
        Vec3 from = a.position().add(0, a.getBbHeight() * 0.6, 0), to = b.position().add(0, b.getBbHeight() * 0.6, 0);
        Visuals.send(level, VfxPacket.Kind.TETHER, look, from, to, 0, 1);
    }

    // --- upkeep ---------------------------------------------------------------------------------

    /** How often a guard's or link's tether is drawn again while it lasts (rf258), and in what reach of the eye. */
    private static final int THREAD_EVERY = 5;

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (event.getServer().getTickCount() % THREAD_EVERY == 0 && (!GUARDS.isEmpty() || !LINKS.isEmpty())) threads(event.getServer());
        if (event.getServer().getTickCount() % 20 != 0) return;
        long now = event.getServer().overworld().getGameTime();
        for (Iterator<List<Resist>> it = RESISTS.values().iterator(); it.hasNext(); ) {
            List<Resist> l = it.next();
            l.removeIf(r -> r.until <= now);
            if (l.isEmpty()) it.remove();
        }
        for (Iterator<List<Guard>> it = GUARDS.values().iterator(); it.hasNext(); ) {
            List<Guard> l = it.next();
            l.removeIf(g -> g.until <= now);
            if (l.isEmpty()) it.remove();
        }
        LINKS.removeIf(l -> l.until <= now);
        SHRUGGED.values().removeIf(t -> now - t > 40);
    }

    /**
     * rf258: guards and links stay drawn while they last, not only at the cast: a faint thread between the two ends,
     * re-sent every {@link #THREAD_EVERY} ticks while they're in reach of each other (the bright one with its sound
     * still marks each blow it moves).
     */
    private static void threads(net.minecraft.server.MinecraftServer server) {
        for (ServerLevel level : server.getAllLevels()) {
            if (level.players().isEmpty()) continue;
            long now = level.getGameTime();
            for (Map.Entry<UUID, List<Guard>> e : GUARDS.entrySet()) {
                LivingEntity ward = null;
                for (Guard g : e.getValue()) {
                    if (g.until <= now) continue;
                    if (ward == null && (ward = living(level, e.getKey())) == null) break;
                    LivingEntity p = living(level, g.protector);
                    if (p != null && p.distanceTo(ward) <= DamageRules.GUARD_RANGE) faint(level, g.look, p, ward);
                }
            }
            for (Link l : LINKS) {
                if (l.until <= now) continue;
                LivingEntity caster = living(level, l.caster), linked = caster == null ? null : living(level, l.linked);
                if (linked != null && linked.distanceTo(caster) <= DamageRules.LINK_RANGE) faint(level, l.look, caster, linked);
            }
        }
    }

    private static void faint(ServerLevel level, RelicGenome look, LivingEntity a, LivingEntity b) {
        Vec3 from = a.position().add(0, a.getBbHeight() * 0.6, 0), to = b.position().add(0, b.getBbHeight() * 0.6, 0);
        Visuals.send(level, VfxPacket.Kind.TETHER, look, from, to, 0, 0); // strength 0: the quiet, lasting thread
    }

    private static void forget(UUID id) {
        RESISTS.remove(id);
        GUARDS.remove(id);
        GUARDS.values().forEach(l -> l.removeIf(g -> g.protector.equals(id)));
        LINKS.removeIf(l -> l.caster.equals(id) || l.linked.equals(id));
        SHRUGGED.remove(id);
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (!event.getEntity().level().isClientSide()) forget(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        forget(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        RESISTS.clear();
        GUARDS.clear();
        LINKS.clear();
        SHRUGGED.clear();
    }
}
