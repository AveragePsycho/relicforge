package com.jams.relicforge.client.vfx;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.ClientCoreState;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.role.RoleLoadout;
import com.jams.relicforge.core.visual.ColorMath;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import static com.jams.relicforge.client.vfx.Fx.RANDOM;
import static com.jams.relicforge.client.vfx.Fx.jitter;

/**
 * Foresight on the client (rf125, rank.Foresight), only for the one who has it. Hostile creatures near you
 * leave a faint ghost where they're about to be, a glint flares on one that's about to swing at you, and an
 * arrow or other shot coming your way draws its path ahead of it. A perfect parry is a hard white ring where
 * the blow was met, sparks thrown back the way it came, and a ring of the relic's colours.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ForesightFx {
    private ForesightFx() {}

    /** How far ahead the ghosts show, in ticks, and how far round you foresight looks. */
    static final int AHEAD = 8;
    static final double RANGE = 14;

    private static Fx look;
    private static long lookSeed;

    static void parry(Fx f, Vec3 at, Vec3 from) {
        WorldFx.flash(at, 1.4f, 0xFFFFFF, 4);
        WorldFx.shockwave(at, 1.3f, f.highlight(), 8);
        for (int i = 0; i < f.count(18); i++) {
            Vec3 v = from.scale(0.25 + RANDOM.nextDouble() * 0.25).add(jitter(0.15), jitter(0.15), jitter(0.15));
            f.streak(0.6f, 0.35f, 6 + RANDOM.nextInt(5)).setColorData(Fx.color(0xFFFFFF, f.highlight())).setMotion(v.x, v.y, v.z)
                    .spawn(f.level, at.x, at.y, at.z);
        }
        var p = Minecraft.getInstance().player;
        if (p != null && p.position().distanceToSqr(at) < 9) {
            ScreenFx.flash(ColorMath.mix(f.highlight(), 0xFFFFFF, 0.6f), 0.25f, 4);
            ScreenFx.shake(0.25f, 5);
        }
        f.sound(() -> SoundEvents.ANVIL_PLACE, at, 0.4f, 2.0f);
    }

    /** The Fx for the local player's foresight relic, or null if they don't have one. */
    private static Fx fx(ClientLevel level) {
        RoleLoadout l = ClientCoreState.loadout();
        RoleLoadout.Boon b = l == null ? null : l.boon("foresight");
        if (b == null) return null;
        RelicGenome g = ClientCoreState.genome(b.slot());
        if (g == null) return null;
        if (look == null || lookSeed != g.seed() || look.level != level) {
            look = new Fx(level, g.seed(), g.elements(), g.delivery(), g.rarity().ordinal());
            lookSeed = g.seed();
        }
        return look;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        LocalPlayer me = mc.player;
        if (level == null || me == null || mc.isPaused() || level.getGameTime() % 2 != 0) return;
        Fx f = fx(level);
        if (f == null) return;
        AABB box = me.getBoundingBox().inflate(RANGE);
        Vec3 eye = me.getEyePosition();
        int ghost = ColorMath.mix(f.highlight(), 0xC8D8FF, 0.5f);
        for (Mob m : level.getEntitiesOfClass(Mob.class, box, m -> m instanceof Enemy && m.isAlive())) {
            Vec3 v = m.getDeltaMovement().multiply(1, 0, 1);
            Vec3 at = m.position();
            if (v.lengthSqr() > 1e-4) {
                Vec3 ahead = at.add(v.scale(AHEAD));
                for (int i = 0; i < 2; i++) {
                    f.glow(0.6f, 3).setColorData(Fx.color(ghost, ghost))
                            .spawn(level, ahead.x + jitter(m.getBbWidth() * 0.5), ahead.y + RANDOM.nextDouble() * m.getBbHeight(), ahead.z + jitter(m.getBbWidth() * 0.5));
                }
            }
            // About to swing: close, facing you, and its arm just starting up.
            if (m.distanceToSqr(me) < 9 && (m.swinging || m.getAttackAnim(0) > 0)) {
                Vec3 g = m.getEyePosition().add(m.getViewVector(1f).scale(0.4));
                WorldFx.flash(g, 0.6f, 0xFFFFFF, 3);
            }
        }
        for (Projectile pr : level.getEntitiesOfClass(Projectile.class, box.inflate(6), pr -> pr.getOwner() != me && !pr.onGround())) {
            Vec3 v = pr.getDeltaMovement();
            if (v.lengthSqr() < 0.04) continue;
            Vec3 to = eye.subtract(pr.position());
            if (to.normalize().dot(v.normalize()) < 0.93) continue;
            Vec3 p = pr.position();
            for (int i = 1; i <= 4; i++) {
                Vec3 q = p.add(v.scale(i * 1.5));
                f.glow(0.3f, 3).setColorData(Fx.color(0xFFFFFF, ghost)).spawn(level, q.x, q.y, q.z);
            }
        }
    }
}
