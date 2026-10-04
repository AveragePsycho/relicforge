package com.jams.relicforge.rite;

import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.NecromancyRite;
import com.jams.relicforge.core.rite.PocketRealmRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.realm.RealmService;
import com.jams.relicforge.summon.ThrallService;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Where signature rites (rf58) meet the game: a cast whose delivery performs the rite, and the kill,
 * marked-death and consume moments that set the others off. Each kind's behaviour lives in its
 * {@link RiteHandler}; adding a kind is one {@link #register} call (datapack kinds need none).
 */
public final class RiteRuntime {
    private RiteRuntime() {}

    private static final Map<String, RiteHandler> HANDLERS = new ConcurrentHashMap<>();

    static {
        register(PocketRealmRite.ID, new RiteHandler() {
            @Override
            public Targeting.Hit cast(CastContext ctx, Rite rite) {
                // Only a player folds space (a bearer's fold relic just shimmers).
                if (ctx.caster() instanceof ServerPlayer p && !ctx.echo() && ctx.depth() == 0) RealmService.cast(p, ctx.genome(), rite);
                return Targeting.Hit.none();
            }
        });
        register(NecromancyRite.ID, ThrallService.HANDLER);
    }

    public static void register(String kind, RiteHandler handler) {
        HANDLERS.put(kind, handler);
    }

    public static RiteHandler handler(String kind) {
        return HANDLERS.getOrDefault(kind, ComposedRiteHandler.INSTANCE);
    }

    /** A rite delivery was cast (Targeting.Shape.RITE). */
    public static Targeting.Hit cast(CastContext ctx) {
        Rite rite = ctx.genome().signature().rite();
        if (rite.none() || !rite.trigger().equals(Rite.CAST)) return Targeting.Hit.none();
        return handler(rite.kind()).cast(ctx, rite);
    }

    /** The relic's hit killed {@code victim} (PayloadApplier). */
    public static void onKill(CastContext ctx, LivingEntity victim) {
        if (ctx.depth() > 0) return;
        Rite rite = ctx.genome().signature().rite();
        // A necromancer's ossuary takes what any of its kills leave, whatever sets its rite off.
        if (rite.kind().equals(NecromancyRite.ID)) ThrallService.keepRemains(ctx, rite, victim);
        if (!rite.none() && rite.trigger().equals(Rite.KILL)) handler(rite.kind()).trigger(ctx, rite, Rite.KILL, victim);
    }

    /** {@code dead} died carrying full stacks of {@code genome}'s signature, laid by {@code owner}. */
    public static void onMarkedDeath(LivingEntity owner, RelicGenome genome, LivingEntity dead) {
        Rite rite = genome.signature().rite();
        if (rite.none() || !rite.trigger().equals(Rite.MARKED)) return;
        CastContext ctx = CastContext.of(owner, genome, 1.0);
        if (rite.kind().equals(NecromancyRite.ID)) ThrallService.keepRemains(ctx, rite, dead);
        handler(rite.kind()).trigger(ctx, rite, Rite.MARKED, dead);
    }

    /** The signature's consume rule spent full stacks on {@code target}. */
    public static void onConsume(CastContext ctx, LivingEntity target) {
        Rite rite = ctx.genome().signature().rite();
        if (rite.none() || !rite.trigger().equals(Rite.CONSUME) || ctx.depth() > 0) return;
        handler(rite.kind()).trigger(ctx, rite, Rite.CONSUME, target);
    }
}
