package com.jams.relicforge.cast;

import com.jams.relicforge.bearer.RelicBearer;
import com.jams.relicforge.core.cast.ResourceKind;
import com.jams.relicforge.core.cast.ResourcePool;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.event.level.BlockEvent;

import javax.annotation.Nullable;

/**
 * What casting needs to know about whoever cast: players keep their Mana and Stamina in the
 * Spatial Core, relic-bearing mobs in their {@link RelicBearer}. Everything else in the runtime
 * treats the caster as any living creature.
 */
public final class Casters {
    private Casters() {}

    /** The pool a caster pays {@code kind} from, or null if it has none (an ordinary mob). */
    @Nullable
    public static ResourcePool pool(LivingEntity e, ResourceKind kind) {
        if (e instanceof Player p) return SpatialCore.get(p).map(core -> core.pool(kind)).orElse(null);
        return RelicBearer.get(e).filter(RelicBearer::bears).map(b -> b.pool(kind)).orElse(null);
    }

    /** Takes up to {@code amount} of a resource; returns what was actually taken. */
    public static double drain(LivingEntity e, ResourceKind kind, double amount) {
        ResourcePool pool = pool(e, kind);
        if (pool == null) return 0;
        double taken = pool.drain(amount);
        dirty(e);
        return taken;
    }

    /** Gives back a resource, clamped to the caster's maximum. */
    public static void restore(LivingEntity e, ResourceKind kind, double amount) {
        ResourcePool pool = pool(e, kind);
        if (pool == null || amount <= 0) return;
        pool.set(pool.current() + amount, max(e, kind));
        dirty(e);
    }

    public static double max(LivingEntity e, ResourceKind kind) {
        if (e instanceof Player p) return SpatialCore.max(p, kind);
        return RelicBearer.max(kind);
    }

    private static void dirty(LivingEntity e) {
        if (e instanceof Player p) SpatialCore.get(p).ifPresent(SpatialCore::markStateDirty);
    }

    /** Players' powers always shape terrain; a mob's only when the mobGriefing rule (and other mods) allow it. */
    public static boolean mayAlterTerrain(CastContext ctx) {
        return ctx.player() != null || net.minecraftforge.event.ForgeEventFactory.getMobGriefingEvent(ctx.level(), ctx.caster());
    }

    /**
     * rf295: whether a power may change the block at {@code pos} into {@code into} (null: just remove or move it).
     * A player's power asks what a hand would: {@code mayBuild}, the world's {@code mayInteract} (spawn protection),
     * then a Break event for anything solid there and a Place event for what goes in, so claim mods can refuse.
     * A mob's power asks the mobGriefing rule (and the mods that hook it), as {@link #mayAlterTerrain} does.
     */
    public static boolean mayEdit(CastContext ctx, BlockPos pos, @Nullable BlockState into) {
        return mayEdit(ctx.level(), ctx.caster(), pos, into);
    }

    /** {@link #mayEdit(CastContext, BlockPos, BlockState)} for code without a cast (a block, a machine); null actor is the world itself. */
    public static boolean mayEdit(ServerLevel level, @Nullable LivingEntity actor, BlockPos pos, @Nullable BlockState into) {
        if (!level.isLoaded(pos) || !level.isInWorldBounds(pos)) return false;
        if (level.getBlockState(pos).is(com.jams.relicforge.registry.ModBlocks.PREMISES_WALL.get())) return false; // rf333: the dome's wall holds
        if (!(actor instanceof Player p)) {
            boolean may = actor == null ? level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)
                    : ForgeEventFactory.getMobGriefingEvent(level, actor);
            // Vault dungeons step 2: under a Preservation Order's Hold, what a creature's power breaks regrows.
            if (may) com.jams.relicforge.rune.Conservators.asked(level, actor, pos);
            return may;
        }
        if (!p.mayBuild() || !level.mayInteract(p, pos)) return false;
        // The Conservator's Bar and Plumb let a power's own blocks be; its Hold still regrows what they replace.
        return com.jams.relicforge.rune.Conservators.asking(() -> {
            BlockState here = level.getBlockState(pos);
            if (!here.canBeReplaced() && MinecraftForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, pos, here, p))) return false;
            if (into != null && !into.isAir()) {
                return !MinecraftForge.EVENT_BUS.post(new BlockEvent.EntityPlaceEvent(
                        BlockSnapshot.create(level.dimension(), level, pos), level.getBlockState(pos.below()), p));
            }
            return true;
        });
    }

    /** Still around to keep a lingering effect going. */
    public static boolean gone(LivingEntity e) {
        return e.isRemoved() || !e.isAlive();
    }

    /** Where the casting hand is: in front of the eyes, a little low. */
    public static Vec3 hand(LivingEntity e) {
        return e.getEyePosition().add(0, -0.35, 0).add(e.getLookAngle().scale(0.4));
    }

    /**
     * Who a mob's powers leave alone. Players' powers are indiscriminate, as the book's are
     * (unless enemies_only), but a monster's area effects would start fights between monsters
     * and pull them off the player, so monsters spare other monsters that aren't fighting them,
     * and every mob spares its own team and whoever owns it.
     */
    public static boolean spares(LivingEntity caster, LivingEntity other) {
        if (caster instanceof Player) return false;
        if (caster.isAlliedTo(other)) return true;
        if (caster instanceof OwnableEntity owned && owned.getOwner() == other) return true;
        // A mob's summons (rf204) and the mob that summoned them leave each other alone.
        if (com.jams.relicforge.effect.Summons.serves(other, caster) || com.jams.relicforge.effect.Summons.serves(caster, other)) return true;
        if (caster instanceof Enemy && other instanceof Enemy) {
            boolean feuding = (other instanceof Mob m && m.getTarget() == caster)
                    || (caster instanceof Mob c && c.getTarget() == other);
            return !feuding;
        }
        return false;
    }
}
