package com.jams.relicforge.leaf.ascend;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.core.leaf.Path;
import com.jams.relicforge.core.leaf.ascend.AscendBook;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayDeque;
import java.util.Map;

/**
 * The Few Relics Ascendancy (New Leaf depth pass, step 5c). Roots: Steady Three, Sharp Focus, Few Hands. Devoted
 * grows the relic cast most (its casts kept as a tally in the run's book), Triad weaves the three together, Collector
 * makes room for Commons. Trials: an elite killed with one relic seated, three hundred casts of one relic, a hundred
 * and fifty relic kills, and level forty reached in one run. Tells: violet motes off the relic's caster.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class AscendFew {
    private AscendFew() {}

    static final int VIOLET = 0x7A5FD0;
    /** Favourite: the most-cast relic hits harder. Humble Kit: Commons hit harder. Common Touch: their extra levels. */
    static final double FAVOURITE = 1.1, HUMBLE_KIT = 1.15;
    static final int COMMON_TOUCH = 3;
    /** Devotion: a cast level per this many casts of the most-cast relic, up to this many. */
    static final int DEVOTION_EVERY = 100, DEVOTION_MAX = 10;
    /** Litany: casting the most-cast relic heals this share. */
    static final double LITANY = 0.01;
    /** Interlace and Tight Weave: what a cast takes off the other relics' cooldowns. */
    static final double INTERLACE = 0.1, TIGHT_WEAVE = 0.25;
    /** Braided: three different relics this close together make the next relic hit this much harder. */
    static final int BRAID_TICKS = 120;
    static final double BRAIDED = 1.25;
    /** Trials: casts of one relic, relic kills, the level to reach. */
    static final int LEVEL = 40, CREDIT = 10;

    private static final class Live {
        final ArrayDeque<long[]> casts = new ArrayDeque<>();
        boolean braided;
    }

    private static final AscendKit.States<Live> LIVE = new AscendKit.States<>(Live::new);

    private static boolean has(ServerPlayer p, String id) {
        return AscendKit.has(p, Path.FEW_RELICS, id);
    }

    private static AscendBook book(ServerPlayer p) {
        return SpatialCore.get(p).map(core -> core.stats().leaf().ascend()).orElse(null);
    }

    private static String key(long seed) {
        return "cast:" + seed;
    }

    /** The seed of the relic cast most this run (0 for none), from the book's tallies. */
    static long most(AscendBook b) {
        long best = 0;
        int n = 0;
        for (Map.Entry<String, Integer> e : b.counters().entrySet()) {
            if (!e.getKey().startsWith("cast:") || e.getValue() <= n) continue;
            n = e.getValue();
            try {
                best = Long.parseLong(e.getKey().substring(5));
            } catch (NumberFormatException ignored) { }
        }
        return best;
    }

    static int levels(ServerPlayer p, RelicGenome g) {
        int out = 0;
        if (g.rarity() == Rarity.COMMON && has(p, "common_touch")) out += COMMON_TOUCH;
        if (has(p, "devotion")) {
            AscendBook b = book(p);
            if (b != null && most(b) == g.seed()) out += Math.min(DEVOTION_MAX, b.counter(key(g.seed())) / DEVOTION_EVERY);
        }
        return out;
    }

    static void cast(ServerPlayer p, CastContext ctx) {
        AscendBook b = book(p);
        if (b == null) return;
        long seed = ctx.genome().seed();
        long wasMost = most(b);
        int n = b.count(key(seed), 1);
        if (most(b) == seed) {
            AscendService.advance(p, "few_casts", 1);
            if (has(p, "litany") && wasMost == seed) p.heal((float) (p.getMaxHealth() * LITANY));
        }
        if (n % DEVOTION_EVERY == 0 && most(b) == seed && has(p, "devotion") && n / DEVOTION_EVERY <= DEVOTION_MAX)
            AscendKit.motes(p, VIOLET, 16, 1.2f);
        // Interlace / Tight Weave: the others' cooldowns come down.
        double weave = has(p, "tight_weave") ? TIGHT_WEAVE : has(p, "interlace") ? INTERLACE : 0;
        if (weave > 0) SpatialCore.get(p).ifPresent(core -> {
            boolean any = false;
            for (int i = 0; i < SpatialCore.SEATS; i++) {
                RelicGenome g = core.genome(i);
                if (g == null || g.seed() == seed || core.cooldown(i) <= 0) continue;
                core.setCooldown(i, (int) Math.floor(core.cooldown(i) * (1 - weave)));
                any = true;
            }
            if (any) core.markStateDirty();
        });
        // Braided: three different relics in a few seconds.
        Live l = LIVE.of(p);
        long now = p.level().getGameTime();
        l.casts.addLast(new long[] {now, seed});
        while (!l.casts.isEmpty() && now - l.casts.peekFirst()[0] > BRAID_TICKS) l.casts.pollFirst();
        if (has(p, "braided") && l.casts.stream().mapToLong(c -> c[1]).distinct().count() >= 3) {
            l.braided = true;
            l.casts.clear();
            AscendKit.motes(p, VIOLET, 8, 0.9f);
        }
    }

    static double relicHit(ServerPlayer p, CastContext ctx, LivingEntity target) {
        if (target == p) return 1;
        double f = 1;
        if (has(p, "favourite")) {
            AscendBook b = book(p);
            if (b != null && most(b) == ctx.genome().seed()) f *= FAVOURITE;
        }
        if (ctx.genome().rarity() == Rarity.COMMON && has(p, "humble_kit")) f *= HUMBLE_KIT;
        Live l = LIVE.peek(p);
        if (l != null && l.braided) {
            l.braided = false;
            f *= BRAIDED;
        }
        return f;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void died(LivingDeathEvent event) {
        if (event.isCanceled() || event.getEntity() instanceof ServerPlayer) return;
        LivingEntity dead = event.getEntity();
        ServerPlayer k = AscendKit.who(dead, AscendKit.credit(dead, CREDIT));
        if (k == null || !AscendKit.walks(k, Path.FEW_RELICS)) return;
        AscendService.advance(k, "few_kills", 1);
        if (AscendKit.elite(dead) && SpatialCore.get(k).map(AscendFew::seated).orElse(0) == 1) AscendService.advance(k, "few_one", 1);
    }

    /** How many seats hold a relic. */
    private static int seated(SpatialCore core) {
        int n = 0;
        for (int i = 0; i < SpatialCore.SEATS; i++) if (core.genome(i) != null) n++;
        return n;
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % 100 != 0) return;
        if (!AscendKit.walks(p, Path.FEW_RELICS)) return;
        SpatialCore.get(p).ifPresent(core -> {
            if (core.stats().level() >= LEVEL) AscendService.advance(p, "few_level", 1);
        });
    }
}
