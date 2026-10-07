package com.jams.relicforge.effect;

import com.jams.relicforge.RelicForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.function.IntConsumer;

/**
 * Server-side delayed and repeating work: echoes, delayed detonations, lingering residue.
 * Runs on the server thread at the end of each server tick. Tasks are not saved; anything
 * pending when the server stops simply doesn't happen. Task bodies must check that the
 * entities they touch are still alive.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class RelicScheduler {
    private RelicScheduler() {}

    private static final class Task {
        int countdown;
        int remaining;
        final int interval;
        int run;
        final IntConsumer body;

        Task(int delay, int times, int interval, IntConsumer body) {
            this.countdown = Math.max(1, delay);
            this.remaining = times;
            this.interval = Math.max(1, interval);
            this.body = body;
        }
    }

    private static final List<Task> TASKS = new ArrayList<>();
    private static final List<Task> INCOMING = new ArrayList<>();

    /** Runs {@code body} once after {@code delayTicks}. */
    public static void later(int delayTicks, Runnable body) {
        repeat(delayTicks, 1, 1, i -> body.run());
    }

    /** Runs {@code body(0..times-1)} starting after {@code delayTicks}, every {@code intervalTicks}. */
    public static void repeat(int delayTicks, int times, int intervalTicks, IntConsumer body) {
        if (times > 0) INCOMING.add(new Task(delayTicks, times, intervalTicks, body));
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        TASKS.addAll(INCOMING);
        INCOMING.clear();
        Iterator<Task> it = TASKS.iterator();
        while (it.hasNext()) {
            Task t = it.next();
            if (--t.countdown > 0) continue;
            try {
                t.body.accept(t.run++);
            } catch (RuntimeException e) {
                RelicForge.LOGGER.error("Relic task failed", e);
                t.remaining = 0;
            }
            if (--t.remaining <= 0) it.remove();
            else t.countdown = t.interval;
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        TASKS.clear();
        INCOMING.clear();
        TerrainSpikes.clear();
        com.jams.relicforge.cast.Conjuring.clear();
        com.jams.relicforge.cast.Infusions.clear();
        com.jams.relicforge.cast.ConjuredForms.clear();
        RelicSounds.clear();
        com.jams.relicforge.cast.MotifRuntime.clear();
        com.jams.relicforge.form.FormService.clear();
        com.jams.relicforge.stealth.Vanish.clear();
        com.jams.relicforge.shape.ShapeService.clear();
        com.jams.relicforge.nav.Shaper.clear();
        com.jams.relicforge.form.BodyScales.clear();
        com.jams.relicforge.artifact.ArtifactService.clear();
        com.jams.relicforge.artifact.ArtifactRules.clear();
    }
}
