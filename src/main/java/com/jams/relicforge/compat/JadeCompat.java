package com.jams.relicforge.compat;

import com.jams.relicforge.core.facsimile.Disguise;
import com.jams.relicforge.entity.MimicFacsimile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import snownee.jade.api.Accessor;
import snownee.jade.api.EntityAccessor;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;

/**
 * Jade (the pack's "what am I looking at" tooltip) no longer gives mimics away (rf379). Looked at while it sits in its
 * disguise, a mimic shows as the block you are looking at in that disguise (Iron Ore, a Spruce Door, a Barrel), with no
 * name or health; an air pocket shows nothing, as water would. Out of its disguise but still under its camouflage, it
 * shows nothing, as the wall it has taken on would show the wall behind it. Once it unfolds, or while its camouflage is
 * thinned by moving, it shows as itself.
 *
 * <p>rf557: also the quiet mob-level line ({@link JadeMobLevel}). Workshop review: and what a kiln holds ({@link JadeKiln}).
 *
 * <p>Jade finds this through its {@link WailaPlugin} annotation and loads it only when Jade is installed; the Jade
 * types are compile-only stand-ins (src/jadeapi/README.md).
 */
@WailaPlugin
public final class JadeCompat implements IWailaPlugin {
    /** How thick its camouflage must be (0 to 1) before Jade sees only the wall; a still mimic's is 0.95, a moving one's 0.4. */
    private static final float CAMO_HIDES = 0.6f;

    private IWailaClientRegistration client;

    @Override
    public void register(snownee.jade.api.IWailaCommonRegistration registration) {
        try {
            registration.registerEntityDataProvider(JadeMobLevel.INSTANCE, net.minecraft.world.entity.Mob.class);
        } catch (RuntimeException | LinkageError ex) {
            com.jams.relicforge.RelicForge.LOGGER.warn("Jade: no mob level line ({})", ex.toString()); // a Jade we don't match
        }
        try {
            registration.registerBlockDataProvider(JadeKiln.INSTANCE, com.jams.relicforge.block.RelicForgeBlockEntity.class);
            registration.registerBlockDataProvider(JadeKiln.INSTANCE, com.jams.relicforge.block.forge.KilnTankBlockEntity.class);
        } catch (RuntimeException | LinkageError ex) {
            com.jams.relicforge.RelicForge.LOGGER.warn("Jade: no kiln readout ({})", ex.toString());
        }
    }

    @Override
    public void registerClient(IWailaClientRegistration registration) {
        client = registration;
        // Late, so other plugins' swaps (another mod's picked targets) have run before this one decides.
        registration.addRayTraceCallback(1000, this::onRayTrace);
        try {
            registration.registerEntityComponent(JadeMobLevel.INSTANCE, net.minecraft.world.entity.Mob.class);
        } catch (RuntimeException | LinkageError ex) {
            com.jams.relicforge.RelicForge.LOGGER.warn("Jade: no mob level line ({})", ex.toString());
        }
        try {
            registration.registerBlockComponent(JadeKiln.INSTANCE, com.jams.relicforge.block.RelicForgeBlock.class);
            registration.registerBlockComponent(JadeKiln.INSTANCE, com.jams.relicforge.block.forge.KilnTankBlock.class);
        } catch (RuntimeException | LinkageError ex) {
            com.jams.relicforge.RelicForge.LOGGER.warn("Jade: no kiln readout ({})", ex.toString());
        }
        try {
            registration.registerBlockComponent(JadeRack.INSTANCE, com.jams.relicforge.block.forge.PartsRackBlock.class); // Assemblies step 7
        } catch (RuntimeException | LinkageError ex) {
            com.jams.relicforge.RelicForge.LOGGER.warn("Jade: no parts rack readout ({})", ex.toString());
        }
    }

    private Accessor<?> onRayTrace(HitResult hit, Accessor<?> accessor, Accessor<?> original) {
        if (!(accessor instanceof EntityAccessor e) || !(e.getEntity() instanceof MimicFacsimile m)) return accessor;
        try {
            if (m.disguised()) return asDisguise(m, e);
            if (!m.shownDisguise() && !m.camoBlock().isEmpty() && m.camo(1) >= CAMO_HIDES) return null;
        } catch (RuntimeException | LinkageError ex) {
            return null; // a Jade we don't match: show nothing rather than the mimic
        }
        return accessor;
    }

    /** The block of its disguise under the crosshair, as Jade would show that block; null for an air pocket. */
    private Accessor<?> asDisguise(MimicFacsimile m, EntityAccessor e) {
        Disguise d = m.disguise();
        if (d == null) return null;
        Vec3 at = e.getHitResult().getLocation();
        Vec3 look = e.getPlayer() != null ? e.getPlayer().getViewVector(1) : Vec3.ZERO;
        // A hair into the hitbox, so a hit on a cell's face counts for that cell rather than the one in front.
        Vec3 inside = at.add(look.scale(0.01));
        BlockPos base = BlockPos.containing(m.getX(), m.getY() + 0.01, m.getZ());
        Disguise.Shown best = null;
        double bestDist = Double.MAX_VALUE;
        for (Disguise.Shown b : d.blocks()) {
            double dist = base.offset(b.x(), b.y(), b.z()).getCenter().distanceToSqr(inside);
            if (dist < bestDist) {
                bestDist = dist;
                best = b;
            }
        }
        if (best == null || best.state().equals(Disguise.POCKET)) return null;
        BlockState state = MimicFacsimile.state(best.state()).orElse(null);
        if (state == null) return null;
        BlockPos pos = base.offset(best.x(), best.y(), best.z());
        Direction face = look.lengthSqr() > 0 ? Direction.getNearest(-look.x, -look.y, -look.z) : Direction.UP;
        return client.blockAccessor()
                .level(e.getLevel())
                .player(e.getPlayer())
                // No server data: the server would answer for the real block at that spot (usually air).
                .serverConnected(false)
                .showDetails(e.showDetails())
                .hit(new BlockHitResult(at, face, pos, false))
                .blockState(state)
                .build();
    }
}
