package com.jams.relicforge.journey;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.config.ServerConfig;
import com.jams.relicforge.core.journey.JourneyLines;
import com.jams.relicforge.core.journey.JourneyState;
import com.jams.relicforge.core.journey.JourneySteps;
import com.jams.relicforge.stats.StatService;
import net.minecraft.advancements.Advancement;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.AdvancementEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The journey log (finding 1 of the 2026-11-03 progression review): a server-side record of how each player moves
 * through the mod, for reading the testing server's funnel. One JSONL file per player in
 * {@code <world>/relicforge/journey/<uuid>.jsonl} (line kinds in {@link JourneyLines}); {@code /relicforge journey report}
 * reads them all ({@link JourneyCommand}).
 *
 * <p>It only listens: logins and logouts, dimension changes, respawns, deaths, advancements earned, and the few direct
 * {@link #touch} calls for what no advancement sees. Nothing per tick, nothing sent to players, no gameplay change.
 * Off with {@code journey.enabled = false} in the server config; files already written stay.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Journeys {
    private Journeys() {}

    /** An online player's open session. */
    private static final class Session {
        final Path file;
        final JourneyState state;
        final long joined;
        String dim;
        long dimSince;

        Session(Path file, JourneyState state, long joined, String dim) {
            this.file = file;
            this.state = state;
            this.joined = joined;
            this.dim = dim;
            this.dimSince = joined;
        }

        /** Seconds online in all, this session included. */
        long online(long now) {
            return state.online() + Math.max(0, now - joined) / 1000;
        }
    }

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    private static boolean warned;

    /** Where the files go. */
    public static Path dir(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve(RelicForge.MODID).resolve("journey");
    }

    /**
     * A first touch of a system no advancement watches (the guide opened, a writ cut, a Breach opened, an artifact
     * forged). Written once per player; does nothing with the log off or for a player with no session (fake players).
     */
    public static void touch(ServerPlayer p, String step) {
        if (!ServerConfig.journey()) return;
        Session s = SESSIONS.get(p.getUUID());
        if (s != null) step(s, step, false, System.currentTimeMillis());
    }

    private static void step(Session s, String step, boolean pre, long now) {
        if (JourneySteps.of(step) != null && s.state.touch(step)) write(s.file, JourneyLines.step(now, s.online(now), step, pre));
    }

    private static String dimOf(Player p) {
        return p.level().dimension().location().toString();
    }

    private static int level(ServerPlayer p) {
        try {
            return StatService.level(p);
        } catch (RuntimeException e) {
            return 0;
        }
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!ServerConfig.journey() || !(event.getEntity() instanceof ServerPlayer p) || p instanceof FakePlayer) return;
        long now = System.currentTimeMillis();
        Path file = dir(p.server).resolve(p.getUUID() + ".jsonl");
        Session s = new Session(file, JourneyState.replay(read(file)), now, dimOf(p));
        SESSIONS.put(p.getUUID(), s);
        write(file, JourneyLines.join(now, s.online(now), level(p), s.dim));
        // Anything they got to before the log was on (or while it was off) is filled in from their advancements.
        for (JourneySteps.Step step : JourneySteps.all()) {
            if (s.state.has(step.id())) continue;
            for (String adv : step.advancements()) {
                if (com.jams.relicforge.advancement.CodeAdvancements.has(p, adv)) {
                    step(s, step.id(), true, now);
                    break;
                }
            }
        }
        for (String step : JourneySteps.forDimension(s.dim)) step(s, step, false, now);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) close(p.getUUID(), level(p), System.currentTimeMillis());
    }

    private static void close(UUID id, int lvl, long now) {
        Session s = SESSIONS.remove(id);
        if (s == null) return;
        long on = s.online(now);
        write(s.file, JourneyLines.dim(now, on, s.dim, Math.max(0, now - s.dimSince) / 1000));
        write(s.file, JourneyLines.leave(now, on, lvl, s.dim, Math.max(0, now - s.joined) / 1000));
        s.state.online(on);
    }

    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) arrive(p, event.getTo().location().toString());
    }

    /** A respawn can land in another dimension without a dimension change (a bed in the overworld after a Backrooms death). */
    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) arrive(p, dimOf(p));
    }

    private static void arrive(ServerPlayer p, String dim) {
        Session s = SESSIONS.get(p.getUUID());
        if (s == null || dim.equals(s.dim)) return;
        long now = System.currentTimeMillis();
        write(s.file, JourneyLines.dim(now, s.online(now), s.dim, Math.max(0, now - s.dimSince) / 1000));
        s.dim = dim;
        s.dimSince = now;
        if (ServerConfig.journey()) for (String step : JourneySteps.forDimension(dim)) step(s, step, false, now);
    }

    /** Lowest priority, so a death something saved them from (dragged into the Backrooms, a totem) isn't counted. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || p instanceof FakePlayer) return;
        Session s = SESSIONS.get(p.getUUID());
        if (s == null) return;
        long now = System.currentTimeMillis();
        DamageSource src = event.getSource();
        Entity killer = src.getEntity();
        String by = killer == null ? "" : killer instanceof Player ? "player" : String.valueOf(ForgeRegistries.ENTITY_TYPES.getKey(killer.getType()));
        write(s.file, JourneyLines.death(now, s.online(now), src.getMsgId(), by, dimOf(p), level(p)));
    }

    @SubscribeEvent
    public static void onAdvancement(AdvancementEvent.AdvancementEarnEvent event) {
        if (!ServerConfig.journey() || !(event.getEntity() instanceof ServerPlayer p)) return;
        Advancement a = event.getAdvancement();
        ResourceLocation id = a.getId();
        if (!id.getNamespace().equals(RelicForge.MODID)) return;
        String step = JourneySteps.forAdvancement(id.getPath());
        Session s = SESSIONS.get(p.getUUID());
        if (step != null && s != null) step(s, step, false, System.currentTimeMillis());
    }

    /** Anyone still open when the server stops (a logout normally closes them first). */
    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event) {
        long now = System.currentTimeMillis();
        for (UUID id : new ArrayList<>(SESSIONS.keySet())) close(id, 0, now);
        SESSIONS.clear();
    }

    /** A player's lines, or none. */
    static List<String> read(Path file) {
        if (!Files.isRegularFile(file)) return List.of();
        try {
            return Files.readAllLines(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            RelicForge.LOGGER.warn("[Relicforge] journey: could not read {}: {}", file, e.toString());
            return List.of();
        }
    }

    private static void write(Path file, String line) {
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, line + "\n", StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            if (!warned) RelicForge.LOGGER.warn("[Relicforge] journey: could not write {}: {}", file, e.toString());
            warned = true;
        }
    }
}
