package com.jams.relicforge.effect;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.signature.Signature;
import com.jams.relicforge.core.signature.Tenet;
import com.jams.relicforge.core.signature.TenetBook;
import com.jams.relicforge.core.signature.Tenets;
import com.jams.relicforge.registry.ModEffects;
import com.jams.relicforge.variant.VariantHealth;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Imprints in the world (rf120, the imprint {@link Tenet}): what a relic leaves where a kill, a hit, a
 * blow taken or its bearer's steps put it. A burning patch, a snare, a mine, a spring, a sanctum or a
 * mire, lasting a few seconds, a handful at once per relic. Kept per level in memory, not saved: they
 * are short-lived. Numbers in {@link Tenets}.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class ImprintService {
    private ImprintService() {}

    /** One imprint on the ground. */
    static final class Imprint {
        Signature sig;
        RelicGenome genome;
        UUID owner;
        Vec3 at;
        double refDamage, radius;
        int ticksLeft, total;
        boolean spent;
    }

    private static final Map<ServerLevel, List<Imprint>> LIVE = new WeakHashMap<>();

    /** Leaves {@code genome}'s imprint at {@code at} for {@code owner}, retiring its oldest past the most at once. */
    static void place(LivingEntity owner, RelicGenome genome, Vec3 at) {
        if (!(owner.level() instanceof ServerLevel level)) return;
        Signature sig = SignatureService.live(genome);
        if (!sig.is(Tenet.IMPRINT)) return;
        Tenet t = sig.tenet();
        List<Imprint> list = LIVE.computeIfAbsent(level, k -> new ArrayList<>());
        List<Imprint> mine = new ArrayList<>();
        for (Imprint i : list) if (i.genome.seed() == genome.seed() && owner.getUUID().equals(i.owner)) mine.add(i);
        int most = Math.max(1, (int) t.num("most"));
        for (int k = 0; k <= mine.size() - most; k++) {
            mine.get(k).spent = true; // a tick walking a snapshot must skip it too
            list.remove(mine.get(k));
        }
        Imprint i = new Imprint();
        i.sig = sig;
        i.genome = genome;
        i.owner = owner.getUUID();
        i.at = at;
        i.refDamage = CastContext.of(owner, genome, 1.0).profile().damage();
        i.radius = t.num("radius");
        i.total = i.ticksLeft = (int) Math.round(t.num("seconds") * 20);
        list.add(i);
        visual(level, i);
        RelicSounds.play(level, at.x, at.y, at.z, SoundEvents.AMETHYST_BLOCK_PLACE, SoundSource.PLAYERS, 0.6f, 0.8f);
    }

    @SubscribeEvent
    public static void tick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;
        List<Imprint> list = LIVE.get(level);
        if (list == null || list.isEmpty()) return;
        long time = level.getGameTime();
        // Walk a snapshot: work() and end() can kill, and a kill (or a hit, or a blow struck back) places a
        // new imprint into this same list mid-walk (the rf120 ConcurrentModificationException).
        List<Imprint> ended = new ArrayList<>();
        for (Imprint i : List.copyOf(list)) {
            if (i.spent) {
                list.remove(i);
                continue;
            }
            if (--i.ticksLeft <= 0) {
                list.remove(i);
                ended.add(i);
                continue;
            }
            if (time % 5 == 0) work(level, i, time % 20 == 0);
            if (time % 10 == 0 && !i.spent) visual(level, i);
        }
        list.removeIf(i -> i.spent);
        for (Imprint i : ended) end(level, i);
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) LIVE.remove(level);
    }

    /** Its reach now: swell grows it over its life. */
    private static double reach(Imprint i) {
        if (!i.sig.tenet().str("rider").equals("swell")) return i.radius;
        double life = 1 - (double) i.ticksLeft / Math.max(1, i.total);
        return i.radius * (1 + (Tenets.SWELL - 1) * life);
    }

    /** Every 5 ticks: snares and mines watch for a step, lure draws; once a second the lasting marks act. */
    private static void work(ServerLevel level, Imprint i, boolean second) {
        LivingEntity owner = SignatureService.entity(level, i.owner);
        if (owner == null) return; // its maker is gone: it waits out its time doing nothing
        Tenet t = i.sig.tenet();
        CastContext ctx = CastContext.of(owner, i.genome, 1.0);
        double r = reach(i);
        AABB box = new AABB(i.at, i.at).inflate(Math.max(r, Tenets.LURE_RADIUS), 2, Math.max(r, Tenets.LURE_RADIUS));
        List<LivingEntity> enemies = level.getEntitiesOfClass(LivingEntity.class, box, e -> e.isAlive() && SignatureService.enemy(ctx, e));
        boolean lure = t.str("rider").equals("lure");
        for (String sfx : List.of("", "2")) {
            String mark = t.str("mark" + sfx);
            double v = t.num("value" + sfx);
            switch (mark) {
                case "snare", "mine" -> {
                    LivingEntity tripped = null;
                    for (LivingEntity e : enemies) if (flat(e.position(), i.at) <= Tenets.TRIP_RADIUS + e.getBbWidth() / 2) tripped = e;
                    if (tripped == null) break;
                    i.spent = true;
                    Visuals.trap(level, i.genome, i.at, Tenets.TRIP_RADIUS, true);
                    if (mark.equals("snare")) {
                        int ticks = com.jams.relicforge.stats.StatEffects.statusTicks(tripped, ModEffects.ROOTED.get(), (int) Math.round(v * 20));
                        if (tripped.addEffect(new MobEffectInstance(ModEffects.ROOTED.get(), ticks, 0, false, true))
                                || tripped.hasEffect(ModEffects.ROOTED.get())) {
                            tripped.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ticks, 6, false, false));
                        }
                        RelicSounds.play(level, i.at.x, i.at.y, i.at.z, SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 0.9f, 0.7f);
                    } else {
                        AfflictionService.burst(ctx, i.at.add(0, 0.5, 0), Math.max(2, r), v * i.refDamage, owner);
                        Visuals.rupture(ctx, i.at.add(0, 0.3, 0), Math.max(2, r));
                        RelicSounds.play(level, i.at.x, i.at.y, i.at.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.8f, 1.4f);
                    }
                }
                case "cinders" -> {
                    if (!second) break;
                    for (LivingEntity e : enemies) if (inside(e, i, r)) AfflictionService.damage(ctx, e, v * i.refDamage);
                }
                case "mire" -> {
                    int amp = Math.max(0, (int) Math.round(v / 0.15) - 1);
                    for (LivingEntity e : enemies) {
                        if (inside(e, i, r)) e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 15, amp, false, false));
                    }
                }
                case "wellspring" -> {
                    if (!second) break;
                    for (LivingEntity e : friends(level, owner, i, r)) {
                        if (e.getHealth() < e.getMaxHealth()) VariantHealth.heal(e, v * VariantHealth.max(e) * com.jams.relicforge.stats.StatEffects.healing(e));
                    }
                }
                default -> {} // sanctum: the bearer's own share, read each second by TenetService
            }
        }
        if (lure && !i.spent) {
            double pull = 0.08 * Math.max(0.2, t.num("riderValue"));
            for (LivingEntity e : enemies) {
                Vec3 d = i.at.subtract(e.position());
                double len = Math.hypot(d.x, d.z);
                if (len < 0.6 || len > Tenets.LURE_RADIUS) continue;
                e.setDeltaMovement(e.getDeltaMovement().add(d.x / len * pull, 0, d.z / len * pull));
                e.hurtMarked = true;
            }
        }
    }

    /** It ran out of time unspent: a burst rider goes off. */
    private static void end(ServerLevel level, Imprint i) {
        Tenet t = i.sig.tenet();
        if (!t.str("rider").equals("burst")) return;
        LivingEntity owner = SignatureService.entity(level, i.owner);
        if (owner == null) return;
        CastContext ctx = CastContext.of(owner, i.genome, 1.0);
        double r = Math.max(2, reach(i));
        AfflictionService.burst(ctx, i.at.add(0, 0.5, 0), r, t.num("riderValue") * i.refDamage, owner);
        Visuals.rupture(ctx, i.at.add(0, 0.3, 0), r);
        RelicSounds.play(level, i.at.x, i.at.y, i.at.z, SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.8f, 0.9f);
    }

    private static void visual(ServerLevel level, Imprint i) {
        String mark = i.sig.tenet().str("mark");
        if (Tenets.SPENT_MARKS.contains(mark)) Visuals.trap(level, i.genome, i.at, Tenets.TRIP_RADIUS, false);
        else Visuals.zone(level, i.genome, i.at, reach(i), false);
    }

    private static boolean inside(LivingEntity e, Imprint i, double r) {
        return flat(e.position(), i.at) <= r + e.getBbWidth() / 2 && Math.abs(e.getY() - i.at.y) < 2;
    }

    private static double flat(Vec3 a, Vec3 b) {
        return Math.hypot(a.x - b.x, a.z - b.z);
    }

    /** The owner, allied players and the owner's pets standing in it. */
    private static List<LivingEntity> friends(ServerLevel level, LivingEntity owner, Imprint i, double r) {
        return level.getEntitiesOfClass(LivingEntity.class, new AABB(i.at, i.at).inflate(r + 1, 2, r + 1), e -> e.isAlive()
                && (e == owner || (e instanceof Player && owner.isAlliedTo(e)) || (e instanceof TamableAnimal ta && ta.isOwnedBy(owner)))
                && inside(e, i, r));
    }

    // --- for TenetService ---------------------------------------------------------------------------

    /** Sanctum's share for {@code e} standing in one of its own (the strongest, they don't add up). */
    static double sanctum(LivingEntity e) {
        double v = 0;
        for (Imprint i : own(e)) {
            if (!inside(e, i, reach(i))) continue;
            Tenet t = i.sig.tenet();
            if (t.str("mark").equals("sanctum")) v = Math.max(v, t.num("value"));
            if (t.str("mark2").equals("sanctum")) v = Math.max(v, t.num("value2"));
        }
        return v;
    }

    /** Resonant (Mythic): standing within reach (plus a block) of one of your own resonant imprints. */
    static double resonance(LivingEntity e) {
        for (Imprint i : own(e)) {
            if (i.sig.tenet().twist().equals(Tenets.RESONANT) && flat(e.position(), i.at) <= reach(i) + 1) return Tenets.RESONANT_BONUS;
        }
        return 0;
    }

    private static List<Imprint> own(LivingEntity e) {
        if (!(e.level() instanceof ServerLevel level)) return List.of();
        List<Imprint> list = LIVE.get(level);
        if (list == null || list.isEmpty()) return List.of();
        List<Imprint> out = new ArrayList<>();
        for (Imprint i : list) if (e.getUUID().equals(i.owner) && !i.spent) out.add(i);
        return out;
    }

    /** The equipped imprint relics whose source is {@code source}. */
    static List<RelicGenome> sourced(LivingEntity e, String source) {
        List<RelicGenome> out = new ArrayList<>();
        for (RelicGenome g : SignatureService.equipped(e)) {
            Tenet t = TenetBook.awake(g);
            if (t.is(Tenet.IMPRINT) && t.str("source").equals(source)) out.add(g);
        }
        return out;
    }
}
