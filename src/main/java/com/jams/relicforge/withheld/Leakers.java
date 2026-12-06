package com.jams.relicforge.withheld;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.withheld.Suite;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.secret.WorldSecrets;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;
import java.util.Map;

/**
 * Leakers (Withheld Index Q4 A): near a Vault whose suite isn't filed yet, an ordinary monster now and then uses one of
 * its powers on a player, unexplained. A zombie that hoists you up on a rope is the clue that something's near. Within
 * {@link #REACH} blocks of the Vault, about once a minute and a half per player, only a monster close enough to see them.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Leakers {
    private Leakers() {}

    static final int REACH = 300, EVERY = 100, ODDS = 18;

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % EVERY != 41 || WorldSecrets.off(server)) return;
        for (Map.Entry<Suite, Withheld.Spot> e : Withheld.of(server).vaults.entrySet()) {
            Suite s = e.getKey();
            if (Withheld.filed(server, s)) continue;
            ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, e.getValue().dim()));
            if (level == null) continue;
            Vec3 at = Vec3.atCenterOf(e.getValue().pos());
            for (ServerPlayer p : level.players()) {
                if (p.isSpectator() || p.isCreative() || p.distanceToSqr(at) > (double) REACH * REACH) continue;
                if (level.random.nextInt(ODDS) != 0) continue;
                List<Mob> near = level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(12),
                        m -> m instanceof Enemy && m.isAlive() && !m.isInLava() && m.hasLineOfSight(p)
                                && !m.getPersistentData().contains(Vaults.GUARDIAN));
                if (near.isEmpty()) continue;
                leak(level, s, near.get(level.random.nextInt(near.size())), p);
            }
        }
    }

    /** {@code m} uses one of {@code s}'s powers on {@code p}. */
    public static void leak(ServerLevel level, Suite s, Mob m, ServerPlayer p) {
        Vec3 from = m.getEyePosition(), to = p.getBoundingBox().getCenter();
        switch (s) {
            case RIGGING -> {
                com.jams.relicforge.withheld.rigging.RiggingFx.rope(level, to.add(0, 14, 0), to);
                p.setDeltaMovement(p.getDeltaMovement().x, 1.0, p.getDeltaMovement().z);
                p.hurtMarked = true;
                RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.HOSTILE, 1.2f, 0.5f);
            }
            case CONFISCATION -> {
                // It takes your best boon off you and wears it.
                MobEffectInstance best = null;
                for (MobEffectInstance i : p.getActiveEffects())
                    if (i.getEffect().isBeneficial() && (best == null || i.getDuration() > best.getDuration())) best = i;
                if (best == null) return;
                p.removeEffect(best.getEffect());
                m.addEffect(new MobEffectInstance(best));
                SceneFx.play(level, SceneVerb.RISE, SceneLook.HOUSE_INK, to, 0.45f, 7); // was ENCHANT
                RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.HOSTILE, 1f, 0.5f);
            }
            case PIPEWORK -> {
                com.jams.relicforge.withheld.pipework.PipeworkFx.lockOut(p, 80);
                SceneFx.play(level, SceneVerb.PUFF, SceneLook.HOUSE_INK, to, 0.6f, 7); // was CLOUD
                RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.HOSTILE, 1f, 0.6f);
            }
            case CRADLE -> {
                com.jams.relicforge.withheld.cradle.CradleFx.strand(level, from, to, 0.3);
                com.jams.relicforge.withheld.cradle.CradleFx.tie(p, m.position(), 5, 100, false);
                RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), SoundEvents.CROSSBOW_LOADING_END, SoundSource.HOSTILE, 1f, 0.6f);
            }
            case BALLAST -> com.jams.relicforge.withheld.ballast.BallastFx.heavy(p, 80);
            case ABLATIVE -> {
                com.jams.relicforge.withheld.ablative.AblativeFx.shrapnel(level, from, to);
                com.jams.relicforge.withheld.ablative.AblativeFx.strip(p, 120);
            }
            case REFILING -> {
                Vec3 a = m.position(), b = p.position();
                com.jams.relicforge.withheld.refiling.RefilingFx.paper(level, a, b);
                m.teleportTo(b.x, b.y, b.z);
                p.teleportTo(a.x, a.y, a.z);
            }
            case EXTRUDE -> {
                BlockPos c = p.blockPosition();
                for (Direction d : new Direction[]{Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST}) {
                    BlockPos wall = c.relative(d, 2);
                    if (!com.jams.relicforge.withheld.extrude.ExtrudeFx.isSolid(level, wall)) continue;
                    if (com.jams.relicforge.withheld.extrude.ExtrudeFx.jut(level, wall, c.relative(d))) {
                        p.push(-d.getStepX() * 0.6, 0.1, -d.getStepZ() * 0.6);
                        p.hurtMarked = true;
                        p.hurt(level.damageSources().mobAttack(m), 3);
                        RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), SoundEvents.PISTON_EXTEND, SoundSource.HOSTILE, 1f, 0.6f);
                        return;
                    }
                }
            }
        }
    }
}
