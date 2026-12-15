package com.jams.relicforge.bloom.dress;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.bloom.BloomSpores;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Spore clouds left by bursting growth (G2 A): each hangs a few seconds, drawn as drifting motes, and once a second gives
 * whoever is inside a breath of Bloom through {@link BloomSpores#second}.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class SporeClouds {
    private SporeClouds() {}

    static final int MAX_PER_LEVEL = 64;
    private static final DustParticleOptions OVERGROWN = new DustParticleOptions(new Vector3f(0.78f, 0.80f, 0.52f), 1.4f);
    private static final DustParticleOptions ASHEN = new DustParticleOptions(new Vector3f(0.70f, 0.67f, 0.63f), 1.4f);

    static final class Cloud {
        final Vec3 centre;
        final double radius;
        final float strength;
        final boolean ashen;
        int seconds;
        int age;

        Cloud(Vec3 centre, double radius, float strength, int seconds, boolean ashen) {
            this.centre = centre;
            this.radius = radius;
            this.strength = strength;
            this.seconds = seconds;
            this.ashen = ashen;
        }
    }

    private static final Map<ServerLevel, List<Cloud>> CLOUDS = new WeakHashMap<>();

    /** A cloud of {@code radius} round {@code centre} for {@code seconds}, {@code strength} 1 a full one. */
    public static void add(ServerLevel level, Vec3 centre, double radius, float strength, int seconds, boolean ashen) {
        List<Cloud> l = CLOUDS.computeIfAbsent(level, k -> new ArrayList<>());
        if (l.size() >= MAX_PER_LEVEL) l.remove(0);
        Cloud c = new Cloud(centre, radius, strength, seconds, ashen);
        l.add(c);
        puff(level, c, 40);
    }

    static void puff(ServerLevel level, Cloud c, int count) {
        double r = c.radius * 0.45;
        level.sendParticles(c.ashen ? ASHEN : OVERGROWN, c.centre.x, c.centre.y, c.centre.z, count, r, r * 0.6, r, 0.01);
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.level instanceof ServerLevel level)) return;
        List<Cloud> l = CLOUDS.get(level);
        if (l == null || l.isEmpty()) return;
        for (Iterator<Cloud> it = l.iterator(); it.hasNext(); ) {
            Cloud c = it.next();
            c.age++;
            if (c.age % 5 == 0) puff(level, c, 6);
            if (c.age % 20 == 0) {
                BloomSpores.second(level, c.centre, c.radius, c.strength * Math.min(1f, c.seconds / 3f));
                if (--c.seconds <= 0) it.remove();
            }
        }
    }

    @SubscribeEvent
    public static void onUnload(LevelEvent.Unload e) {
        if (e.getLevel() instanceof ServerLevel l) CLOUDS.remove(l);
    }
}
