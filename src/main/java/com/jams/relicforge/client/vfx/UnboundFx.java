package com.jams.relicforge.client.vfx;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.visual.ColorMath;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;

import static com.jams.relicforge.client.vfx.Fx.RANDOM;
import static com.jams.relicforge.client.vfx.Fx.jitter;

/**
 * Unbound on the client (rf125, rank.Unbound). While it lasts the player burns gold: streaks of light rise off
 * them in the relic's colours shot through with gold, a slow ring turns at their feet and the air over them
 * shimmers. When it ends the gold gutters out into embers that drift down, and the burnout starts.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class UnboundFx {
    private UnboundFx() {}

    static final int GOLD = 0xFFD45A, DEEP = 0xD08A1C;

    record Burn(Fx f, long until) {}

    private static final Map<Integer, Burn> BURNING = new HashMap<>();

    static void state(Fx f, Vec3 at, Vec3 info, int ticksLeft) {
        int id = (int) Math.round(info.x);
        long now = f.level.getGameTime();
        if (ticksLeft <= 0) {
            if (BURNING.remove(id) != null) gutter(f, at);
            return;
        }
        Burn was = BURNING.put(id, new Burn(f, now + ticksLeft + 6));
        if (was == null) ignite(f, at, id);
    }

    private static void ignite(Fx f, Vec3 at, int id) {
        Vec3 mid = at.add(0, 1, 0);
        WorldFx.flash(mid, 2.4f, GOLD, 8);
        WorldFx.shockwave(at.add(0, 0.1, 0), 4.5f, GOLD, 14);
        AirDistortion.wave(mid, 4f, 0.6f, false);
        AirDistortion.lens(() -> {
            ClientLevel level = Minecraft.getInstance().level;
            Burn b = BURNING.get(id);
            if (level == null || b == null || level.getGameTime() > b.until()) return null;
            Entity e = level.getEntity(id);
            return e == null ? null : e.position().add(0, e.getBbHeight() + 0.4, 0);
        }, 1.1f, 0.35f);
        ScreenFx.impact(mid, GOLD, 0.5f, 24);
        for (int i = 0; i < f.count(30); i++) {
            Vec3 v = Fx.randomDir().scale(0.25 + RANDOM.nextDouble() * 0.25);
            f.glow(0.8f, 16 + RANDOM.nextInt(10)).setColorData(Fx.color(0xFFF2C0, GOLD)).setMotion(v.x, v.y, v.z)
                    .spawn(f.level, mid.x, mid.y, mid.z);
        }
        f.sound(() -> SoundEvents.TOTEM_USE, mid, 0.7f, 1.4f);
        f.sound(() -> SoundEvents.BEACON_ACTIVATE, mid, 1.0f, 1.6f);
    }

    private static void gutter(Fx f, Vec3 at) {
        for (int i = 0; i < f.count(26); i++) {
            Vec3 p = at.add(jitter(0.7), 0.3 + RANDOM.nextDouble() * 1.6, jitter(0.7));
            f.glow(0.35f, 30 + RANDOM.nextInt(30)).setColorData(Fx.color(DEEP, 0x3A2010)).setMotion(jitter(0.02), -0.015, jitter(0.02))
                    .spawn(f.level, p.x, p.y, p.z);
            if (i % 3 == 0) f.smoke(0x4A3A30, 0.4f, 0.4f, 30).setMotion(jitter(0.01), 0.03, jitter(0.01)).spawn(f.level, p.x, p.y, p.z);
        }
        f.sound(() -> SoundEvents.FIRE_EXTINGUISH, at, 0.8f, 0.6f);
        f.sound(() -> SoundEvents.BEACON_DEACTIVATE, at, 0.8f, 0.8f);
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || BURNING.isEmpty()) return;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            BURNING.clear();
            return;
        }
        long now = level.getGameTime();
        BURNING.entrySet().removeIf(en -> now > en.getValue().until());
        for (Map.Entry<Integer, Burn> en : BURNING.entrySet()) {
            Entity e = level.getEntity(en.getKey());
            if (e == null) continue;
            Fx f = en.getValue().f();
            Vec3 at = e.position();
            float h = e.getBbHeight();
            int mixed = ColorMath.mix(f.highlight(), GOLD, 0.6f);
            for (int i = 0; i < f.count(4); i++) {
                double a = RANDOM.nextDouble() * Math.PI * 2, r = 0.35 + RANDOM.nextDouble() * 0.3;
                Vec3 p = at.add(Math.cos(a) * r, RANDOM.nextDouble() * h, Math.sin(a) * r);
                f.streak(0.7f, 0.4f, 10 + RANDOM.nextInt(6)).setColorData(Fx.color(0xFFF6D0, i % 2 == 0 ? GOLD : mixed))
                        .setMotion(0, 0.12 + RANDOM.nextDouble() * 0.1, 0).spawn(level, p.x, p.y, p.z);
            }
            // The slow ring at the feet: four motes going round.
            double turn = now * 0.15;
            for (int k = 0; k < 4; k++) {
                double a = turn + k * Math.PI / 2;
                f.glow(0.4f, 6).setColorData(Fx.color(GOLD, DEEP)).spawn(level, at.x + Math.cos(a) * 0.9, at.y + 0.08, at.z + Math.sin(a) * 0.9);
            }
            if (now % 10 == 0) WorldFx.groundGlow(at, 1.2f, GOLD, 12);
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) BURNING.clear();
    }
}
