package com.jams.relicforge.support;

import com.jams.relicforge.cast.Casters;
import com.jams.relicforge.core.support.SupportRules;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.rite.DominionService;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Who a caster's support powers count as allies.
 *
 * <p>For a player: other players, unless scoreboard teams set you apart (both on teams that aren't
 * allied), plus their tamed pets, their thralls and whatever serves them through dominion. With no
 * teams, every player is a friend to heal; that's how most worlds are played. For a mob: whoever its
 * powers spare ({@link Casters#spares}).
 *
 * <p>Crews (party.Crews): a Crew-mate, and whatever a Crew-mate owns, is always an ally and never fair game, PvP or
 * not (G4A). Strangers stay allies for support powers as before (G3A); whether they may be harmed is the server's PvP
 * rule (Backrooms PvP decides it in ServerPlayer#canHarmPlayer, which {@link #pvp} asks).
 */
public final class Allies {
    private Allies() {}

    public static boolean of(LivingEntity caster, LivingEntity other) {
        if (other == caster) return true;
        if (!other.isAlive() || other.isSpectator()) return false;
        // What you ride, and who rides with you, is on your side (a horse under you takes your heals).
        if (mount(caster, other)) return true;
        if (com.jams.relicforge.party.Crews.same(caster, other)) return true;
        if (!(caster instanceof Player)) return Casters.spares(caster, other);
        if (other instanceof Player) {
            if (caster.getTeam() == null || other.getTeam() == null) return true;
            return caster.isAlliedTo(other);
        }
        if (other instanceof TamableAnimal pet && pet.isOwnedBy(caster)) return true;
        if (other instanceof Facsimile f && caster.getUUID().equals(f.thrallOwner())) return true;
        if (DominionService.serves(other, caster)) return true;
        if (com.jams.relicforge.effect.Summons.serves(other, caster)) return true;
        if (com.jams.relicforge.manifest.ManifestService.serves(other, caster)) return true;
        if (com.jams.relicforge.warband.WarbandService.serves(other, caster)) return true; // a Warband soldier
        return caster.isAlliedTo(other);
    }

    /**
     * Whether {@code other} is the caster's mount (anything up its stack of vehicles), something riding the caster, or
     * a fellow rider on the same mount: never caught in the caster's own powers, as vanilla arrows spare them too.
     * Not a captor: a hostile creature holding the caster (an Engulfer's or a Leviathan's swallow) stays fair game,
     * unless the caster steers it (their Behemoth, a possessed body). A hostile creature riding along is fair game too.
     */
    public static boolean mount(LivingEntity caster, net.minecraft.world.entity.Entity other) {
        if (other == caster || caster.getRootVehicle() != other.getRootVehicle()) return false;
        if (!(other instanceof net.minecraft.world.entity.monster.Enemy)) return true;
        return other.hasIndirectPassenger(caster) && steers(caster, other);
    }

    private static boolean steers(LivingEntity caster, net.minecraft.world.entity.Entity mount) {
        if (mount instanceof com.jams.relicforge.entity.MutantFacsimile beast && beast.isMount())
            return caster.getUUID().equals(beast.mountOf());
        return caster instanceof net.minecraft.server.level.ServerPlayer p && com.jams.relicforge.rank.Possession.possessing(p);
    }

    /**
     * rf245: whether a player caster's power may work against a player target at all: PvP is allowed where they are
     * (pvp.PvpZones: the Backrooms, or elsewhere as the server config says), the target isn't in their arrival grace, and
     * scoreboard teams don't forbid friendly fire ({@link Player#canHarmPlayer}, which the server player checks
     * PvP in). Anything that isn't player against player passes; damage gets this from vanilla, but powers that
     * take, move or wound without an attacker (steal, pain links) have to ask.
     */
    public static boolean pvp(LivingEntity caster, LivingEntity target) {
        // A Manifest spirit is part of its owner: what may not touch them may not touch it.
        if (target instanceof com.jams.relicforge.entity.ManifestSpirit s && s.owner() != null) target = s.owner();
        if (com.jams.relicforge.party.Crews.same(caster, target)) return false;
        // A player's pet, thrall, summon or spirit works for them: it may not do to a player what they may not.
        if (!(caster instanceof Player) && target instanceof Player) {
            Player behind = com.jams.relicforge.pvp.PvpZones.playerBehind(caster);
            if (behind != null) caster = behind;
        }
        if (!(target instanceof Player victim) || !(caster instanceof Player by) || victim == by) return true;
        // Backrooms PvP: the server's switch is on whenever the Backrooms allow it, so where (and a victim's arrival grace)
        // is asked here too (pvp.PvpZones).
        return by.canHarmPlayer(victim) && com.jams.relicforge.pvp.PvpZones.allowed(by, victim) && !com.jams.relicforge.pvp.PvpZones.graced(victim);
    }

    /** rf245: {@link #pvp} and not one of the caster's allies: for powers that rob or betray, never a friend. */
    public static boolean foe(LivingEntity caster, LivingEntity target) {
        return target != caster && pvp(caster, target) && !of(caster, target);
    }

    /**
     * rf261: the nearest creature within {@code radius} of the caster that is fighting them, or null: a monster, anything
     * hunting the caster, or (for a creature caster) a player. A foe in {@link #foe}'s sense, so never an ally, a pet or
     * a player PvP spares; peaceful animals going about their business don't count.
     */
    @Nullable
    public static LivingEntity nearestFoe(LivingEntity caster, double radius) {
        LivingEntity best = null;
        double bestD = radius * radius;
        for (LivingEntity e : caster.level().getEntitiesOfClass(LivingEntity.class, caster.getBoundingBox().inflate(radius),
                e -> e != caster && e.isAlive() && !e.isSpectator() && !com.jams.relicforge.cast.Targeting.disguised(e))) {
            double d = e.distanceToSqr(caster);
            if (d > bestD || !hostile(caster, e) || !foe(caster, e)) continue;
            best = e;
            bestD = d;
        }
        return best;
    }

    private static boolean hostile(LivingEntity caster, LivingEntity e) {
        if (e instanceof net.minecraft.world.entity.Mob m && m.getTarget() == caster) return true;
        if (caster instanceof Player) return e instanceof net.minecraft.world.entity.monster.Enemy || e instanceof Player;
        return e instanceof Player p && !p.isCreative();
    }

    /**
     * Whether a power that moves the caster somewhere may take {@code e} along (a fold, a flash, a dream): the caster's
     * own pets and servants, their Crew, and players on their scoreboard team. Not a stranger, who is an ally for support
     * powers but never moved without asking.
     */
    public static boolean takesAlong(LivingEntity caster, LivingEntity e) {
        if (e == caster || !e.isAlive() || e.isSpectator() || e.isPassenger() || e.isVehicle()) return false;
        if (com.jams.relicforge.party.Crews.same(caster, e)) return true;
        if (e instanceof Player) return caster.getTeam() != null && caster.isAlliedTo(e);
        if (e instanceof TamableAnimal pet && pet.isOwnedBy(caster)) return true;
        return DominionService.serves(e, caster) || com.jams.relicforge.effect.Summons.serves(e, caster);
    }

    /** The caster's allies within {@code radius} of {@code center} (the caster too, if it's in range). */
    public static List<LivingEntity> near(LivingEntity caster, Vec3 center, double radius) {
        List<LivingEntity> out = new ArrayList<>();
        double r2 = radius * radius;
        for (LivingEntity e : caster.level().getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(radius),
                e -> of(caster, e))) {
            if (e.position().distanceToSqr(center) <= r2) out.add(e);
        }
        return out;
    }

    /**
     * The ally a player is looking at, within {@link SupportRules#FOCUS_RANGE} and in plain sight, or null.
     * The look ray is widened a little around each hitbox so a moving friend is easy to pick.
     */
    @Nullable
    public static LivingEntity lookedAt(LivingEntity caster) {
        if (!(caster instanceof Player)) return null;
        Vec3 eye = caster.getEyePosition();
        Vec3 end = eye.add(caster.getLookAngle().scale(SupportRules.FOCUS_RANGE));
        BlockHitResult wall = caster.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
        double reach = wall.getType() == HitResult.Type.MISS ? SupportRules.FOCUS_RANGE : wall.getLocation().distanceTo(eye);
        Vec3 stop = eye.add(caster.getLookAngle().scale(reach));
        LivingEntity best = null, bestMate = null;
        double bestDist = Double.MAX_VALUE, bestMateDist = Double.MAX_VALUE;
        for (LivingEntity e : caster.level().getEntitiesOfClass(LivingEntity.class,
                new AABB(eye, stop).inflate(SupportRules.FOCUS_SLACK + 0.5), e -> e != caster && of(caster, e))) {
            // Only the ray counts: standing inside a friend's widened box mustn't pick them wherever you look.
            Optional<Vec3> hit = e.getBoundingBox().inflate(SupportRules.FOCUS_SLACK).clip(eye, stop);
            if (hit.isEmpty()) continue;
            double d = hit.get().distanceToSqr(eye);
            if (d < bestDist) {
                bestDist = d;
                best = e;
            }
            // Crews (5b.1): a Crew-mate on the line comes first, before a stranger or a pet in front of them.
            if (e instanceof Player && com.jams.relicforge.party.Crews.same(caster, e) && d < bestMateDist) {
                bestMateDist = d;
                bestMate = e;
            }
        }
        return bestMate != null ? bestMate : best;
    }
}
