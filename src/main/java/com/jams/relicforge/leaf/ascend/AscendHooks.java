package com.jams.relicforge.leaf.ascend;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.core.leaf.Path;
import com.jams.relicforge.leaf.NewLeaf;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Where the game asks the Ascendancies (New Leaf depth pass, step 5): one door per kind of moment, handed to the
 * rules of the Path the player walks ({@link AscendBlood}, {@link AscendBare}, {@link AscendDuel}, {@link AscendTide},
 * {@link AscendAlch}, {@link AscendAfter}, and the rest one class a Path).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class AscendHooks {
    private AscendHooks() {}

    /** A player's relic hit on {@code target}: what the hit is multiplied by. */
    public static double relicHit(ServerPlayer p, CastContext ctx, LivingEntity target) {
        Path path = NewLeaf.path(p);
        if (path != null && target != p) AscendKit.hit(p, target, com.jams.relicforge.cast.martial.Martial.is(ctx.genome()));
        double f = path == null ? 1 : switch (path) {
            case BLOODCASTER -> AscendBlood.relicHit(p, ctx, target);
            case BARE_SOUL -> AscendBare.relicHit(p, ctx, target);
            case DUELIST -> AscendDuel.relicHit(p, ctx, target);
            case TIDEBOUND -> AscendTide.relicHit(p, ctx, target);
            case AFTERIMAGE -> AscendAfter.relicHit(p, ctx, target);
            case FEW_RELICS -> AscendFew.relicHit(p, ctx, target);
            case IRON_HANDS -> AscendIron.relicHit(p, ctx, target);
            case BLIGHTBORN -> AscendBlight.relicHit(p, ctx, target);
            case GLASSWORK -> AscendGlass.relicHit(p, ctx, target);
            case SKYBORN -> AscendSky.relicHit(p, ctx, target);
            case CONTRACTOR -> AscendContract.relicHit(p, ctx, target);
            case UNBOUND -> AscendUnbound.relicHit(p, ctx, target) * borrowed(p, ctx, target);
            default -> 1;
        };
        return f;
    }

    /** Unbound wearing kept Crowns: the relic-hit rules of the Paths they came from run too. */
    private static double borrowed(ServerPlayer p, CastContext ctx, LivingEntity target) {
        double f = 1;
        if (AscendKit.reaches(p, Path.IRON_HANDS)) f *= AscendIron.relicHit(p, ctx, target);
        if (AscendKit.reaches(p, Path.TIDEBOUND)) f *= AscendTide.relicHit(p, ctx, target);
        return f;
    }

    /** A research deed of note ({@code finding}: a Finding or better; {@code earned}/{@code grown}: a title with it). */
    public static void found(ServerPlayer p, boolean finding, boolean earned, boolean grown) {
        if (finding) AscendLost.found(p);
        AscendHollow.found(p, finding, earned, grown);
    }

    /** What a finished Ledger contract pays {@code p} (Contractor: double). */
    public static com.jams.relicforge.core.blight.ledger.Pay pay(ServerPlayer p, com.jams.relicforge.core.blight.ledger.Pay pay) {
        return AscendContract.pay(p, pay);
    }

    /** A Ledger contract finished by {@code p}, paid {@code pay}. */
    public static void contract(ServerPlayer p, com.jams.relicforge.core.blight.ledger.Contract c, com.jams.relicforge.core.blight.ledger.Pay pay) {
        AscendContract.done(p, c, pay);
        AscendOath.contract(p);
    }

    /** A Hold's Sovereign fell with {@code below} on its floors. */
    public static void dethroned(java.util.List<ServerPlayer> below) {
        AscendContract.dethroned(below);
        AscendBond.dethroned(below);
    }

    /** How much faster {@code by} raises {@code downed} (Bonded's Last Breath). */
    public static int reviveSpeed(ServerPlayer by, ServerPlayer downed) {
        return AscendBond.reviveSpeed(by, downed);
    }

    /** {@code p} raised from downed by {@code by}. */
    public static void revived(ServerPlayer p, ServerPlayer by) {
        AscendBond.revived(p, by);
    }

    // ---- worn arrays (Scrivener) -------------------------------------------------------------------------------------

    /** What a worn array's firing costs its wearer, of its charge. */
    public static double arrayCost(LivingEntity wearer) {
        return AscendScriv.costBy(wearer);
    }

    /** Whether a dry worn array can draw {@code cost} (in charge) from its wearer's Mana; and the draw. */
    public static boolean arrayCanDraw(LivingEntity wearer, double cost) {
        return AscendScriv.canDraw(wearer, cost);
    }

    public static void arrayDraw(LivingEntity wearer, double cost) {
        AscendScriv.draw(wearer, cost);
    }

    /** What a worn array's firing hits with, and whether it fires again. */
    public static double arrayPower(LivingEntity wearer) {
        return AscendScriv.power(wearer);
    }

    public static boolean arrayCopies(LivingEntity wearer) {
        return AscendScriv.copies(wearer);
    }

    /** A worn array fired at {@code targets}. */
    public static void arrayFired(LivingEntity wearer, java.util.List<LivingEntity> targets) {
        AscendScriv.fired(wearer, targets);
    }

    /** A player's relic went off (a real cast, not an echo). */
    public static void cast(ServerPlayer p, CastContext ctx) {
        Path path = NewLeaf.path(p);
        if (path == Path.DUELIST) AscendDuel.cast(p, ctx);
        else if (path == Path.AFTERIMAGE) AscendAfter.cast(p, ctx);
        else if (path == Path.FEW_RELICS) AscendFew.cast(p, ctx);
        else if (path == Path.IRON_HANDS) AscendIron.cast(p, ctx);
    }

    /** A dose drunk. */
    public static void drank(ServerPlayer p, com.jams.relicforge.core.alchemy.Brew brew) {
        AscendBlood.drank(p);
        AscendAlch.drank(p, brew);
        AscendOath.drank(p);
    }

    /** A player's relic crit on {@code target}. */
    public static void crit(ServerPlayer p, CastContext ctx, LivingEntity target) {
        Path path = NewLeaf.path(p);
        if (path == Path.BLOODCASTER) AscendBlood.crit(p, ctx, target);
        else if (path == Path.IRON_HANDS) AscendIron.crit(p, ctx, target);
        else if (path == Path.BONDED) AscendBond.crit(p, ctx, target);
        else if (path == Path.SCRIVENER) AscendScriv.crit(p, ctx, target);
    }

    /** Cast levels the Ascendancy adds to {@code g} (Few Relics' Devotion and Common Touch). */
    public static int levels(ServerPlayer p, com.jams.relicforge.core.relic.RelicGenome g) {
        return g != null && NewLeaf.walks(p, Path.FEW_RELICS) ? AscendFew.levels(p, g) : 0;
    }

    /** Whether rain falls on {@code p}, or they carry it with them (Raincaller). */
    public static boolean rainy(ServerPlayer p) {
        if (AscendKit.has(p, Path.TIDEBOUND, "raincaller")) return true;
        BlockPos head = BlockPos.containing(p.getX(), p.getEyeY(), p.getZ());
        return p.level().isRainingAt(p.blockPosition()) || p.level().isRainingAt(head);
    }

    /** Deep under water: eyes under, and water three blocks above them too. */
    public static boolean deep(ServerPlayer p) {
        if (!p.isEyeInFluid(FluidTags.WATER)) return false;
        return p.level().getFluidState(BlockPos.containing(p.getX(), p.getEyeY() + 3, p.getZ())).is(FluidTags.WATER);
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.START || !(event.player instanceof ServerPlayer p) || p.tickCount % 10 != 0) return;
        SpatialCore.get(p).ifPresent(core -> {
            Path path = core.stats().leaf().path();
            double all = 1, arts = 1, ranged = 1;
            if (path == Path.AFTERIMAGE) all = AscendAfter.costBy(p);
            else if (path == Path.BARE_SOUL) arts = AscendBare.artCostBy(p);
            else if (path == Path.IRON_HANDS) ranged = AscendIron.rangedBy(p);
            core.ascendCost(all, arts, ranged);
        });
    }

    @SubscribeEvent
    public static void left(PlayerEvent.PlayerLoggedOutEvent event) {
        for (AscendKit.States<?> s : AscendKit.ALL) s.drop(event.getEntity().getUUID());
        AscendService.forbidden(event.getEntity(), "");
    }
}
