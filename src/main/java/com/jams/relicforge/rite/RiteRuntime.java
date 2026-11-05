package com.jams.relicforge.rite;

import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.DominionRite;
import com.jams.relicforge.core.rite.HourglassRite;
import com.jams.relicforge.core.rite.NecromancyRite;
import com.jams.relicforge.core.rite.PocketRealmRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.rite.TempestRite;
import com.jams.relicforge.core.rite.WaygateRite;
import com.jams.relicforge.realm.RealmService;
import com.jams.relicforge.summon.ThrallService;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Where signature rites (rf58) meet the game: a cast whose delivery performs the rite, and the kill,
 * marked-death, consume, hit and fatal moments that set the others off (hit and fatal since rf63).
 * Each kind's behaviour lives in its {@link RiteHandler}; adding a kind is one {@link #register} call
 * (datapack kinds need none). Any trigger but a cast honours the rite's {@code cooldown} param here,
 * so a handler never has to.
 */
public final class RiteRuntime {
    private RiteRuntime() {}

    private static final Map<String, RiteHandler> HANDLERS = new ConcurrentHashMap<>();
    /** Rites a creature bearing the relic can't perform on a cast (BearerService): places and time are a player's. */
    public static final Set<String> PLAYER_ONLY = Set.of(PocketRealmRite.ID, WaygateRite.ID, HourglassRite.ID,
            com.jams.relicforge.core.rite.DomainRite.ID, com.jams.relicforge.core.rite.MimicryRite.ID,
            com.jams.relicforge.core.rite.PuppetryRite.ID,
            com.jams.relicforge.core.rite.NullspaceRite.ID,
            com.jams.relicforge.core.rite.ManifestRite.ID,
            com.jams.relicforge.core.rite.PatronRite.ID, com.jams.relicforge.core.rite.GroveRite.ID, com.jams.relicforge.core.rite.ContagionRite.ID, com.jams.relicforge.core.rite.UmbralRite.ID,
            com.jams.relicforge.core.rite.ReleaseRite.ID, com.jams.relicforge.core.rite.ArcanaRite.ID,
            com.jams.relicforge.core.rite.LookingGlassRite.ID, com.jams.relicforge.core.rite.SonanceRite.ID,
            // cornerstones 24-30
            com.jams.relicforge.core.rite.AtlasRite.ID,
            com.jams.relicforge.core.rite.DreamwalkerRite.ID,
            com.jams.relicforge.core.rite.SealsRite.ID,
            com.jams.relicforge.core.rite.MagnetismRite.ID,
            com.jams.relicforge.core.rite.PrismRite.ID,
            com.jams.relicforge.core.rite.FlashMarksRite.ID,
            // Their handlers do nothing for a creature's cast (a covenant's trials, a suit to wear, luck on the stack), so a
            // bearer shouldn't pick them: the rest of the cornerstones that don't give a bearer its own version (Hemomancy's
            // plain lance, the Swarm's sortie, Transmutation's spikes).
            com.jams.relicforge.core.rite.CovenantRite.ID, com.jams.relicforge.core.rite.ExosuitRite.ID,
            com.jams.relicforge.core.rite.FortuneRite.ID,
            // cornerstones 32-40 (ideas file 4): each keeps its state on a player's relic stack.
            com.jams.relicforge.core.rite.PhoenixRite.ID, com.jams.relicforge.core.rite.BarrierRite.ID, com.jams.relicforge.core.rite.MindlinkRite.ID,
            com.jams.relicforge.core.rite.WarbandRite.ID, com.jams.relicforge.core.rite.RavenousRite.ID, com.jams.relicforge.core.rite.RitualistRite.ID,
            com.jams.relicforge.core.rite.StarchartRite.ID,
            // The fifth ten: a shelf of effigies, threads, clay figures and a cultivator's realm are a player's.
            com.jams.relicforge.core.rite.HexcraftRite.ID, com.jams.relicforge.core.rite.FateweaverRite.ID,
            com.jams.relicforge.core.rite.ClayArtRite.ID, com.jams.relicforge.core.rite.CultivationRite.ID,
            // The Withheld Index's: lines a player keeps up.
            com.jams.relicforge.core.rite.RiggingRite.ID, com.jams.relicforge.core.rite.ConfiscationRite.ID,
            com.jams.relicforge.core.rite.PipeworkRite.ID, com.jams.relicforge.core.rite.CradleRite.ID,
            com.jams.relicforge.core.rite.BallastRite.ID, com.jams.relicforge.core.rite.AblativeRite.ID, com.jams.relicforge.core.rite.RefileRite.ID);
    /** When each (creature, relic) may next fire its rite: game time. Not saved; a restart rests nothing. */
    private static final Map<UUID, Map<Long, Long>> READY_AT = new ConcurrentHashMap<>();

    static {
        register(com.jams.relicforge.core.rite.PossessionRite.ID, com.jams.relicforge.rank.Possession.HANDLER); // rf127
        register(com.jams.relicforge.core.rite.SiegeEngineRite.ID, com.jams.relicforge.rank.SiegeEngine.HANDLER);
        register(com.jams.relicforge.core.rite.SlipStreamRite.ID, com.jams.relicforge.rank.SlipStream.HANDLER);
        register(com.jams.relicforge.core.rite.ExosuitRite.ID, com.jams.relicforge.exo.Exosuits.HANDLER); // a cornerstone
        register(com.jams.relicforge.core.rite.ReleaseRite.ID, com.jams.relicforge.release.ReleaseService.HANDLER); // Release cornerstone
        register(PocketRealmRite.ID, new RiteHandler() {
            @Override
            public Targeting.Hit cast(CastContext ctx, Rite rite) {
                // Only a player folds space (a bearer's fold relic just shimmers).
                if (ctx.caster() instanceof ServerPlayer p && !ctx.echo() && ctx.depth() == 0) RealmService.cast(p, ctx.genome(), rite);
                return Targeting.Hit.none();
            }

            @Override
            public java.util.List<com.jams.relicforge.core.cast.CastBindings.Action> actions(ServerPlayer player,
                    com.jams.relicforge.core.relic.RelicGenome genome, Rite rite) {
                return RealmService.actions(player, genome, rite);
            }

            @Override
            public com.jams.relicforge.core.ui.panel.Page panel(ServerPlayer player, net.minecraft.world.item.ItemStack stack,
                    com.jams.relicforge.core.relic.RelicGenome genome, Rite rite, java.util.Map<String, String> view) {
                return RealmService.panel(player, genome, rite, view);
            }

            @Override
            public void apply(ServerPlayer player, net.minecraft.world.item.ItemStack stack, com.jams.relicforge.core.relic.RelicGenome genome,
                    Rite rite, com.jams.relicforge.core.ui.panel.PanelAction action, java.util.Map<String, String> view) {
                RealmService.apply(player, genome, rite, action, view);
            }
        });
        register(NecromancyRite.ID, ThrallService.HANDLER);
        register(HourglassRite.ID, HourglassService.HANDLER);
        register(WaygateRite.ID, WaygateService.HANDLER);
        register(TempestRite.ID, TempestService.HANDLER);
        register(DominionRite.ID, DominionService.HANDLER);
        register(com.jams.relicforge.core.rite.DomainRite.ID, DomainService.HANDLER);
        register(com.jams.relicforge.core.rite.StasisRite.ID, com.jams.relicforge.rank.SetPieces.STASIS); // rf124
        register(com.jams.relicforge.core.rite.InversionRite.ID, com.jams.relicforge.rank.SetPieces.INVERSION);
        register(com.jams.relicforge.core.rite.FaultLineRite.ID, com.jams.relicforge.rank.FaultLine.HANDLER); // rf125
        register(com.jams.relicforge.core.rite.TidalWallRite.ID, com.jams.relicforge.rank.TidalWall.HANDLER);
        register(com.jams.relicforge.core.rite.DoppelgangerRite.ID, com.jams.relicforge.rank.Doppelgangers.HANDLER); // rf126
        register(com.jams.relicforge.core.rite.FamiliarRite.ID, com.jams.relicforge.rank.Familiar.HANDLER);
        register(com.jams.relicforge.core.rite.MimicryRite.ID, MimicryService.HANDLER); // rf443: a cornerstone
        register(com.jams.relicforge.core.rite.PuppetryRite.ID, com.jams.relicforge.puppet.PuppetService.HANDLER);
        register(com.jams.relicforge.core.rite.NullspaceRite.ID, com.jams.relicforge.nullspace.NullspaceService.HANDLER); // rf445
        register(com.jams.relicforge.core.rite.ManifestRite.ID, com.jams.relicforge.manifest.ManifestService.HANDLER);
        register(com.jams.relicforge.core.rite.CovenantRite.ID, com.jams.relicforge.covenant.CovenantService.HANDLER); // rf447
        register(com.jams.relicforge.core.rite.PatronRite.ID, com.jams.relicforge.patron.PatronService.HANDLER); // cornerstone 16
        register(com.jams.relicforge.core.rite.GroveRite.ID, com.jams.relicforge.grove.GroveService.HANDLER); // cornerstone: the Grove
        register(com.jams.relicforge.core.rite.ContagionRite.ID, com.jams.relicforge.plague.ContagionService.HANDLER); // cornerstone 20
        register(com.jams.relicforge.core.rite.UmbralRite.ID, com.jams.relicforge.umbral.UmbralService.HANDLER); // cornerstone: Umbral
        register(com.jams.relicforge.core.rite.FortuneRite.ID, FortuneService.HANDLER); // rf453
        register(com.jams.relicforge.core.rite.HemomancyRite.ID, com.jams.relicforge.hemo.Hemomancy.HANDLER); // rf454
        register(com.jams.relicforge.core.rite.ArcanaRite.ID, com.jams.relicforge.arcana.ArcanaService.HANDLER); // rf456
        register(com.jams.relicforge.core.rite.LookingGlassRite.ID, com.jams.relicforge.glass.GlassService.HANDLER); // cornerstone: the mirror world
        register(com.jams.relicforge.core.rite.SwarmRite.ID, com.jams.relicforge.swarm.SwarmService.HANDLER); // the Swarm cornerstone
        register(com.jams.relicforge.core.rite.TransmutationRite.ID, com.jams.relicforge.transmute.TransmuteService.HANDLER);
        register(com.jams.relicforge.core.rite.SonanceRite.ID, com.jams.relicforge.sonance.SonanceService.HANDLER); // Sonance cornerstone
        register(com.jams.relicforge.core.rite.AtlasRite.ID, com.jams.relicforge.atlas.AtlasService.HANDLER); // cornerstone 24
        register(com.jams.relicforge.core.rite.DreamwalkerRite.ID, com.jams.relicforge.dream.DreamService.HANDLER); // cornerstone 25
        register(com.jams.relicforge.core.rite.SealsRite.ID, com.jams.relicforge.seal.SealService.HANDLER); // cornerstone 26
        register(com.jams.relicforge.core.rite.MagnetismRite.ID, com.jams.relicforge.magnet.MagnetService.HANDLER); // cornerstone 27
        register(com.jams.relicforge.core.rite.PrismRite.ID, com.jams.relicforge.prism.PrismService.HANDLER); // cornerstone 28
        register(com.jams.relicforge.core.rite.FlashMarksRite.ID, com.jams.relicforge.flash.FlashService.HANDLER); // cornerstone 30
        register(com.jams.relicforge.core.rite.PhoenixRite.ID, com.jams.relicforge.phoenix.PhoenixService.HANDLER); // cornerstone 36
        register(com.jams.relicforge.core.rite.BarrierRite.ID, com.jams.relicforge.barrier.BarrierService.HANDLER); // cornerstone 40
        register(com.jams.relicforge.core.rite.MindlinkRite.ID, com.jams.relicforge.mind.MindlinkService.HANDLER); // cornerstone 38
        register(com.jams.relicforge.core.rite.WarbandRite.ID, com.jams.relicforge.warband.WarbandService.HANDLER); // cornerstone 33
        register(com.jams.relicforge.core.rite.RavenousRite.ID, com.jams.relicforge.ravenous.RavenousService.HANDLER); // cornerstone 34
        register(com.jams.relicforge.core.rite.RitualistRite.ID, com.jams.relicforge.ritual.RitualService.HANDLER); // cornerstone 32
        register(com.jams.relicforge.core.rite.StarchartRite.ID, com.jams.relicforge.star.StarchartService.HANDLER); // cornerstone 37
        register(com.jams.relicforge.core.rite.HexcraftRite.ID, com.jams.relicforge.hex.HexService.HANDLER); // cornerstone 42
        register(com.jams.relicforge.core.rite.FateweaverRite.ID, com.jams.relicforge.fate.FateService.HANDLER); // cornerstone 43
        register(com.jams.relicforge.core.rite.ClayArtRite.ID, com.jams.relicforge.clay.ClayService.HANDLER); // cornerstone 45
        register(com.jams.relicforge.core.rite.CultivationRite.ID, com.jams.relicforge.cultivate.CultivationService.HANDLER); // cornerstone 49
        register(com.jams.relicforge.core.rite.RiggingRite.ID, com.jams.relicforge.withheld.rigging.RiggingService.HANDLER); // Withheld Index S1
        register(com.jams.relicforge.core.rite.ConfiscationRite.ID, com.jams.relicforge.withheld.confiscation.ConfiscationService.HANDLER); // S2
        register(com.jams.relicforge.core.rite.PipeworkRite.ID, com.jams.relicforge.withheld.pipework.PipeworkService.HANDLER); // S3
        register(com.jams.relicforge.core.rite.CradleRite.ID, com.jams.relicforge.withheld.cradle.CradleService.HANDLER); // S4
        register(com.jams.relicforge.core.rite.BallastRite.ID, com.jams.relicforge.withheld.ballast.BallastService.HANDLER); // S5
        register(com.jams.relicforge.core.rite.AblativeRite.ID, com.jams.relicforge.withheld.ablative.AblativeService.HANDLER); // S6
        register(com.jams.relicforge.core.rite.RefileRite.ID, com.jams.relicforge.withheld.refiling.RefilingService.HANDLER); // S7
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

    /** Why a press of the relic's cast rite would do nothing ({@link RiteHandler#refusal}), before it's paid for; null if it would. */
    @javax.annotation.Nullable
    public static net.minecraft.network.chat.Component refusal(ServerPlayer player, RelicGenome genome, @javax.annotation.Nullable String action) {
        Rite rite = genome.signature().rite();
        if (rite.none() || !rite.trigger().equals(Rite.CAST)) return null;
        return handler(rite.kind()).refusal(player, genome, rite, action);
    }

    /** The relic's hit killed {@code victim} (PayloadApplier). */
    public static void onKill(CastContext ctx, LivingEntity victim) {
        if (ctx.depth() > 0) return;
        Rite rite = ctx.genome().signature().rite();
        // A necromancer's ossuary takes what any of its kills leave, whatever sets its rite off.
        if (rite.kind().equals(NecromancyRite.ID)) ThrallService.keepRemains(ctx, rite, victim);
        if (!rite.none() && rite.trigger().equals(Rite.KILL)) fire(ctx, rite, Rite.KILL, victim);
    }

    /** {@code dead} died carrying full stacks of {@code genome}'s signature, laid by {@code owner}. */
    public static void onMarkedDeath(LivingEntity owner, RelicGenome genome, LivingEntity dead) {
        Rite rite = genome.signature().rite();
        if (rite.none() || !rite.trigger().equals(Rite.MARKED)) return;
        CastContext ctx = CastContext.of(owner, genome, 1.0);
        if (rite.kind().equals(NecromancyRite.ID)) ThrallService.keepRemains(ctx, rite, dead);
        fire(ctx, rite, Rite.MARKED, dead);
    }

    /** The signature's consume rule spent full stacks on {@code target}. */
    public static void onConsume(CastContext ctx, LivingEntity target) {
        Rite rite = ctx.genome().signature().rite();
        if (rite.none() || !rite.trigger().equals(Rite.CONSUME) || ctx.depth() > 0) return;
        fire(ctx, rite, Rite.CONSUME, target);
    }

    /** The relic hit {@code target}, which is still alive (PayloadApplier, rf63): a hit rite fires by chance. */
    public static void onHit(CastContext ctx, LivingEntity target) {
        Rite rite = ctx.genome().signature().rite();
        if (rite.none() || !rite.trigger().equals(Rite.HIT) || ctx.depth() > 0 || !target.isAlive()) return;
        if (!ready(ctx.caster(), ctx.genome(), rite)) return;
        double chance = handler(rite.kind()).hitChance(rite, target);
        boolean rolled = ctx.level().getRandom().nextDouble() < chance;
        if (!FortuneService.proc(ctx.caster(), rolled, chance > 0)) return; // rf453: luck bends it
        fire(ctx, rite, Rite.HIT, target);
    }

    /**
     * A blow is about to kill {@code bearer} (RiteEvents, rf63): the first equipped relic whose rite
     * fires on it, and is rested, takes the death.
     *
     * @return whether a rite did (the death is then cancelled)
     */
    /** Whether {@code bearer} wears a relic whose rite would answer a fatal blow now (rested), without setting it off. */
    public static boolean fatalReady(LivingEntity bearer) {
        for (RelicGenome g : com.jams.relicforge.effect.SignatureService.equipped(bearer)) {
            Rite rite = g.signature().rite();
            if (!rite.none() && rite.trigger().equals(Rite.FATAL) && ready(bearer, g, rite)) return true;
        }
        return false;
    }

    public static boolean onFatal(LivingEntity bearer) {
        for (RelicGenome g : com.jams.relicforge.effect.SignatureService.equipped(bearer)) {
            Rite rite = g.signature().rite();
            if (rite.none() || !rite.trigger().equals(Rite.FATAL) || !ready(bearer, g, rite)) continue;
            CastContext ctx = CastContext.of(bearer, g, 1.0);
            rest(bearer, g, rite);
            if (handler(rite.kind()).fatal(ctx, rite)) return true;
        }
        return false;
    }

    /** Sets the rite off on {@code subject} if it's rested, and rests it. */
    private static void fire(CastContext ctx, Rite rite, String trigger, LivingEntity subject) {
        if (!ready(ctx.caster(), ctx.genome(), rite)) return;
        rest(ctx.caster(), ctx.genome(), rite);
        handler(rite.kind()).trigger(ctx, rite, trigger, subject);
    }

    /** Whether {@code owner}'s relic may fire its rite now (its cooldown has run out). */
    public static boolean ready(LivingEntity owner, RelicGenome genome, Rite rite) {
        if (rite.cooldownSeconds() <= 0) return true;
        Long at = READY_AT.getOrDefault(owner.getUUID(), Map.of()).get(genome.seed());
        return at == null || owner.level().getGameTime() >= at;
    }

    private static void rest(LivingEntity owner, RelicGenome genome, Rite rite) {
        double seconds = rite.cooldownSeconds();
        if (seconds <= 0) return;
        READY_AT.computeIfAbsent(owner.getUUID(), k -> new ConcurrentHashMap<>())
                .put(genome.seed(), owner.level().getGameTime() + Math.round(seconds * 20));
    }

    /** Forgets a creature's rests (it left the world). */
    static void forget(UUID who) {
        READY_AT.remove(who);
    }
}
