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
 * {@link AscendAlch}, {@link AscendAfter}).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class AscendHooks {
    private AscendHooks() {}

    /** A player's relic hit on {@code target}: what the hit is multiplied by. */
    public static double relicHit(ServerPlayer p, CastContext ctx, LivingEntity target) {
        Path path = NewLeaf.path(p);
        double f = path == null ? 1 : switch (path) {
            case BLOODCASTER -> AscendBlood.relicHit(p, ctx, target);
            case BARE_SOUL -> AscendBare.relicHit(p, ctx, target);
            case DUELIST -> AscendDuel.relicHit(p, ctx, target);
            case TIDEBOUND -> AscendTide.relicHit(p, ctx, target);
            case AFTERIMAGE -> AscendAfter.relicHit(p, ctx, target);
            default -> 1;
        };
        return f;
    }

    /** A player's relic went off (a real cast, not an echo). */
    public static void cast(ServerPlayer p, CastContext ctx) {
        if (NewLeaf.walks(p, Path.DUELIST)) AscendDuel.cast(p, ctx);
        else if (NewLeaf.walks(p, Path.AFTERIMAGE)) AscendAfter.cast(p, ctx);
    }

    /** A dose drunk. */
    public static void drank(ServerPlayer p, com.jams.relicforge.core.alchemy.Brew brew) {
        AscendBlood.drank(p);
        AscendAlch.drank(p, brew);
    }

    /** A player's relic crit on {@code target}. */
    public static void crit(ServerPlayer p, CastContext ctx, LivingEntity target) {
        if (NewLeaf.walks(p, Path.BLOODCASTER)) AscendBlood.crit(p, ctx, target);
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
            double all = 1, arts = 1;
            if (path == Path.AFTERIMAGE) all = AscendAfter.costBy(p);
            else if (path == Path.BARE_SOUL) arts = AscendBare.artCostBy(p);
            core.ascendCost(all, arts);
        });
    }

    @SubscribeEvent
    public static void left(PlayerEvent.PlayerLoggedOutEvent event) {
        for (AscendKit.States<?> s : AscendKit.ALL) s.drop(event.getEntity().getUUID());
    }
}
