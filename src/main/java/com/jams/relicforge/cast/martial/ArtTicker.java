package com.jams.relicforge.cast.martial;

import com.jams.relicforge.RelicForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Martial work that runs tick by tick until it's done: a flying wave, a thrown weapon, a creature kicked across the
 * room, a leap coming down. Each job says each tick whether it still has work. Not saved: a server stop drops them.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class ArtTicker {
    private ArtTicker() {}

    /** One tick of work; {@code age} counts from 0. Returns false once finished. */
    @FunctionalInterface
    public interface Job {
        boolean tick(int age);
    }

    private static final class Running {
        final Job job;
        int age;

        Running(Job job) {
            this.job = job;
        }
    }

    private static final List<Running> JOBS = new ArrayList<>();
    private static final List<Running> INCOMING = new ArrayList<>();

    /** Starts {@code job}; its first tick runs at the end of this server tick. */
    public static void start(Job job) {
        INCOMING.add(new Running(job));
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        JOBS.addAll(INCOMING);
        INCOMING.clear();
        Iterator<Running> it = JOBS.iterator();
        while (it.hasNext()) {
            Running r = it.next();
            boolean more;
            try {
                more = r.job.tick(r.age++);
            } catch (RuntimeException e) {
                RelicForge.LOGGER.error("Martial art job failed", e);
                more = false;
            }
            if (!more) it.remove();
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        Martial.clear();
    }

    static void clear() {
        JOBS.clear();
        INCOMING.clear();
    }
}
