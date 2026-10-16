package com.jams.relicforge.effect;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.SkyRules;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.storage.ServerLevelData;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;

/**
 * The sky primitives of rf218 (rules in core.compose.SkyRules): {@code weather} sets the Overworld's weather for a
 * while, then gives back what was there (with what was left of its timer); {@code time} sweeps the sun to a time of
 * day or on by some hours over three seconds, and when it has {@code seconds} holds it there and then sweeps back
 * to where the day would have been. One weather call and one time call at once: a newer one takes over, and still
 * gives back the sky from before the first. If anything else changes the sky meanwhile (a command, a night slept
 * through) the relic lets go and leaves it be. Players only; off with the game rule relicforgeSkyPowers (off from the
 * start on dedicated servers, rf245), and after a call no relic may call that part of the sky again for a while
 * (SkyRules cooldowns; operators may). In memory
 * only: a server that stops mid-call gives the sky back as it shuts down (rf249).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class SkyWorks {
    private SkyWorks() {}

    public static final GameRules.Key<GameRules.BooleanValue> RULE = GameRules.register("relicforgeSkyPowers",
            GameRules.Category.UPDATES, GameRules.BooleanValue.create(true));

    /** Loads the class, so the game rule is registered before worlds load. */
    public static void init() {}

    /**
     * rf245: a dedicated server starts its worlds with the sky powers off (one player shouldn't own everyone's day);
     * an operator turns them on with /gamerule relicforgeSkyPowers true. Done once per world, so the choice sticks.
     */
    @SubscribeEvent
    public static void started(net.minecraftforge.event.server.ServerStartedEvent event) {
        MinecraftServer server = event.getServer();
        if (!server.isDedicatedServer()) return;
        Seeded seeded = server.overworld().getDataStorage().computeIfAbsent(t -> new Seeded(true), () -> new Seeded(false), Seeded.NAME);
        if (seeded.done) return;
        server.getGameRules().getRule(RULE).set(false, server);
        seeded.done = true;
        seeded.setDirty();
        RelicForge.LOGGER.info("Relic sky powers are off on this dedicated server; /gamerule relicforgeSkyPowers true turns them on");
    }

    /** Whether a dedicated server has already had its sky rule set off once. */
    private static final class Seeded extends net.minecraft.world.level.saveddata.SavedData {
        static final String NAME = "relicforge_sky_rule";
        boolean done;

        Seeded(boolean done) {
            this.done = done;
        }

        @Override
        public net.minecraft.nbt.CompoundTag save(net.minecraft.nbt.CompoundTag tag) {
            tag.putBoolean("done", true);
            return tag;
        }
    }

    /** The Overworld's weather before the first call, and what the latest call set. */
    private record Weather(boolean raining, boolean thundering, int clearTime, int rainTime, int thunderTime, long since,
                           boolean setRain, boolean setThunder, long until) {}

    /** A time call: where the day would be ({@code natural} + elapsed), where the sun is going, and when it lets go. */
    private static final class Time {
        long natural;      // the day time when the first call came, so natural + (now - since) is where it would be
        long since;
        long from, to;     // the sweep under way
        int tick;
        long holdUntil;    // game time the hold ends, or -1 for a lasting shift
        boolean returning;
        long last;         // the day time we set last tick
    }

    @Nullable private static Weather weather;
    @Nullable private static Time time;
    /** The game tick of the last weather and time call: a power that hits five creatures calls the sky once. */
    private static long weatherCalled = Long.MIN_VALUE, timeCalled = Long.MIN_VALUE;

    // --- casting -----------------------------------------------------------------------------------

    /** Whether {@code ctx}'s caster may change the sky here; tells a player why not. */
    private static boolean allowed(CastContext ctx, boolean weatherCall) {
        ServerPlayer p = ctx.player();
        if (p == null || ctx.caster() != p) return false; // a bearer's relic never touches the world's sky
        ServerLevel level = ctx.level();
        String why = null;
        if (!level.getGameRules().getBoolean(RULE)) why = "off";
        else if (weatherCall && level != level.getServer().overworld()) why = "weather";
        else if (!weatherCall && level.dimensionType().hasFixedTime()) why = "time";
        else if (!p.hasPermissions(2) && cooling(level, weatherCall)) why = "cooldown";
        if (why == null) return true;
        // rf259: one line per press at most, however many creatures it hits or how fast it's pressed.
        long now = level.getGameTime();
        Long told = TOLD.get(p.getUUID());
        if (told == null || now - told >= TELL_GAP_TICKS || now < told) {
            TOLD.put(p.getUUID(), now);
            p.displayClientMessage(Component.translatable("message.relicforge.sky." + why), true);
        }
        return false;
    }

    /** When each player was last told why the sky wouldn't answer (rf259), so the action bar isn't spammed. */
    private static final java.util.Map<java.util.UUID, Long> TOLD = new java.util.HashMap<>();
    private static final int TELL_GAP_TICKS = 60;

    /** Whether a relic called this part of the sky too recently (rf245, SkyRules cooldowns). */
    private static boolean cooling(ServerLevel level, boolean weatherCall) {
        long last = weatherCall ? weatherCalled : timeCalled;
        double seconds = weatherCall ? SkyRules.WEATHER_COOLDOWN_SECONDS : SkyRules.TIME_COOLDOWN_SECONDS;
        return last != Long.MIN_VALUE && level.getGameTime() - last < seconds * 20;
    }

    public static void weather(CastContext ctx, EffectSpec e, int ticks) {
        if (ctx.level().getGameTime() == weatherCalled || !allowed(ctx, true)) return;
        ServerLevel level = ctx.level();
        weatherCalled = level.getGameTime();
        ServerLevelData data = (ServerLevelData) level.getLevelData();
        String to = e.str("to", "clear");
        boolean rain = !to.equals("clear"), thunder = to.equals("thunder");
        long now = level.getGameTime();
        int length = Math.max(20, Math.min(ticks, (int) (SkyRules.MAX_WEATHER_SECONDS * 20)));
        boolean fresh = weather == null;
        Weather w = fresh
                ? new Weather(data.isRaining(), data.isThundering(), data.getClearWeatherTime(), data.getRainTime(), data.getThunderTime(),
                        now, rain, thunder, now + length)
                : new Weather(weather.raining, weather.thundering, weather.clearTime, weather.rainTime, weather.thunderTime, weather.since,
                        rain, thunder, Math.max(weather.until, now + length));
        boolean change = fresh ? rain != data.isRaining() || thunder != data.isThundering() : rain != weather.setRain || thunder != weather.setThunder;
        weather = w;
        int left = (int) (w.until - now) + 20; // a little past ours, so vanilla's own timer never turns it first
        level.setWeatherParameters(rain ? 0 : left, rain ? left : 0, rain, thunder);
        LivingCue.call(ctx, change ? (thunder ? Cue.THUNDER : rain ? Cue.RAIN : Cue.CLEAR) : null);
    }

    public static void time(CastContext ctx, EffectSpec e, int holdTicks) {
        if (ctx.level().getGameTime() == timeCalled || !allowed(ctx, false)) return;
        ServerLevel level = ctx.level();
        timeCalled = level.getGameTime();
        long now = level.getDayTime();
        Time t = time != null ? time : new Time();
        if (time == null) {
            t.natural = now;
            t.since = level.getGameTime();
        }
        t.from = now;
        t.to = SkyRules.target(now, e, holdTicks <= 0);
        t.tick = 0;
        t.returning = false;
        long game = level.getGameTime();
        t.holdUntil = holdTicks > 0 ? game + SkyRules.SWEEP_TICKS + Math.min(holdTicks, (int) (SkyRules.MAX_HOLD_SECONDS * 20)) : -1;
        t.last = now;
        time = t;
        long phase = Math.floorMod(t.to, (long) SkyRules.DAY);
        LivingCue.call(ctx, Math.abs(t.to - now) > 200 ? (phase >= 12000 && phase < 23000 ? Cue.MOON : Cue.SUN) : null);
    }

    // --- grand works (rf407) ---------------------------------------------------------------------

    /**
     * Why a grand work (a Stormspire) may not change the sky now, or null: the same rule, Overworld and cooldowns as
     * sky powers (shared with them); its carver's operator rights skip the cooldown as theirs would.
     */
    private static String grandAllowed(ServerLevel level, ServerPlayer by, boolean weatherCall) {
        if (!level.getGameRules().getBoolean(RULE)) return "off";
        if (level != level.getServer().overworld()) return weatherCall ? "weather" : "time";
        if (!by.hasPermissions(2) && cooling(level, weatherCall)) return "cooldown";
        return null;
    }

    /**
     * A Stormspire calls a thunderstorm ({@code storm}) or clears the sky for {@code ticks}; it lasts (nothing given
     * back after). Returns why not (a {@code message.relicforge.sky.*} suffix), or null when it's done.
     */
    public static String grandWeather(ServerLevel level, ServerPlayer by, boolean storm, int ticks) {
        String why = grandAllowed(level, by, true);
        if (why != null) return why;
        weatherCalled = level.getGameTime();
        weather = null;
        level.setWeatherParameters(storm ? 0 : ticks, storm ? ticks : 0, storm, storm);
        return null;
    }

    /** A Stormspire turns the day on to the next {@code phase} (dawn or dusk), sweeping the sun there; or why not. */
    public static String grandTime(ServerLevel level, ServerPlayer by, int phase) {
        String why = grandAllowed(level, by, false);
        if (why != null) return why;
        timeCalled = level.getGameTime();
        long now = level.getDayTime();
        long to = Math.floorDiv(now, (long) SkyRules.DAY) * SkyRules.DAY + phase;
        if (to <= now) to += SkyRules.DAY;
        Time t = new Time();
        t.natural = now;
        t.since = level.getGameTime();
        t.from = now;
        t.to = to;
        t.holdUntil = -1;
        t.last = now;
        time = t;
        return null;
    }

    // --- running -----------------------------------------------------------------------------------

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        if (server == null) return;
        ServerLevel overworld = server.overworld();
        if (weather != null) tickWeather(overworld);
        if (time != null) tickTime(server, overworld);
    }

    private static void tickWeather(ServerLevel level) {
        Weather w = weather;
        ServerLevelData data = (ServerLevelData) level.getLevelData();
        if (data.isRaining() != w.setRain || data.isThundering() != w.setThunder) {
            weather = null; // someone else turned the weather: theirs it is
            return;
        }
        if (level.getGameTime() < w.until && level.getGameRules().getBoolean(RULE)) return;
        giveBackWeather(level);
    }

    private static void giveBackWeather(ServerLevel level) {
        Weather w = weather;
        ServerLevelData data = (ServerLevelData) level.getLevelData();
        long now = level.getGameTime();
        int elapsed = (int) Math.min(Integer.MAX_VALUE, now - w.since);
        data.setRaining(w.raining);
        data.setThundering(w.thundering);
        data.setClearWeatherTime(left(w.clearTime, elapsed));
        data.setRainTime(left(w.rainTime, elapsed));
        data.setThunderTime(left(w.thunderTime, elapsed));
        weather = null;
    }

    /** What's left of a vanilla weather timer after {@code elapsed}: 0 (vanilla rolls a new one) once it's run out. */
    private static int left(int timer, int elapsed) {
        return timer <= 0 ? 0 : Math.max(1, timer - elapsed);
    }

    private static void tickTime(MinecraftServer server, ServerLevel overworld) {
        Time t = time;
        long day = overworld.getDayTime();
        boolean cycling = overworld.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT);
        if (day < t.last || day > t.last + (cycling ? 1 : 0) + SkyRules.DRIFT) {
            time = null; // a command or a night slept through moved the sun: the relic lets go
            return;
        }
        long game = overworld.getGameTime();
        long set;
        if (t.tick < SkyRules.SWEEP_TICKS) {
            set = SkyRules.sweep(t.from, t.to, ++t.tick, SkyRules.SWEEP_TICKS);
        } else if (t.returning || t.holdUntil < 0) {
            time = null; // swept back (or a lasting shift): the day runs on from here
            return;
        } else if (game < t.holdUntil && overworld.getGameRules().getBoolean(RULE)) {
            set = t.to; // held
        } else {
            // Back to exactly where the day would be by now, so the day count (and the moon) comes out right.
            t.from = t.to;
            t.to = t.natural + (cycling ? game - t.since : 0);
            t.tick = 0;
            t.returning = true;
            set = t.from;
        }
        for (ServerLevel l : server.getAllLevels()) {
            l.setDayTime(set);
            // The server only tells clients the time once a second; a sweep told that seldom jumps. Every tick, then.
            server.getPlayerList().broadcastAll(new ClientboundSetTimePacket(l.getGameTime(), l.getDayTime(),
                    l.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)), l.dimension());
        }
        t.last = set;
    }

    // --- cues --------------------------------------------------------------------------------------

    /** What the sky turns to; its ordinal is the variant {@link Visuals#works} draws (rf254). */
    private enum Cue { CLEAR, RAIN, THUNDER, SUN, MOON }

    /**
     * rf254: the relic's light climbing into the sky and spreading into what it calls (a sun's flare, clouds closing,
     * a storm's fork, the moon's pale ring), and a sound for the change; nothing when the sky already was so.
     */
    private static final class LivingCue {
        static void call(CastContext ctx, @Nullable Cue cue) {
            if (cue == null) return;
            Vec3 feet = ctx.caster().position();
            Visuals.works(ctx, Visuals.WORKS_SKY, feet, Vec3.ZERO, cue.ordinal());
            ServerLevel level = ctx.level();
            switch (cue) {
                case CLEAR -> RelicSounds.play(level, feet.x, feet.y, feet.z, SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.0f, 1.2f);
                case RAIN -> RelicSounds.play(level, feet.x, feet.y, feet.z, SoundEvents.WEATHER_RAIN_ABOVE, SoundSource.WEATHER, 1.0f, 0.8f);
                case THUNDER -> RelicSounds.play(level, feet.x, feet.y, feet.z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.WEATHER, 1.2f, 0.7f);
                case SUN -> RelicSounds.play(level, feet.x, feet.y, feet.z, SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 1.0f, 0.6f);
                case MOON -> RelicSounds.play(level, feet.x, feet.y, feet.z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.0f, 0.5f);
            }
        }
    }

    /**
     * A server stopping mid-call gives the sky back before the world is saved (rf249): the weather from before and
     * the sun where the day would be, so a held eclipse doesn't come back as the world's time.
     */
    @SubscribeEvent
    public static void stopping(ServerStoppingEvent event) {
        ServerLevel overworld = event.getServer().overworld();
        if (overworld == null) return;
        if (weather != null) {
            ServerLevelData data = (ServerLevelData) overworld.getLevelData();
            if (data.isRaining() == weather.setRain && data.isThundering() == weather.setThunder) giveBackWeather(overworld);
            weather = null;
        }
        if (time != null) {
            Time t = time;
            long day = overworld.getDayTime();
            boolean cycling = overworld.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT);
            if (day >= t.last && day <= t.last + (cycling ? 1 : 0) + SkyRules.DRIFT) { // still ours
                // A lasting shift lands where it was going; a hold goes back to where the day would be.
                long back = t.holdUntil < 0 && !t.returning ? t.to : t.natural + (cycling ? overworld.getGameTime() - t.since : 0);
                for (ServerLevel l : event.getServer().getAllLevels()) l.setDayTime(back);
            }
            time = null;
        }
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        TOLD.clear();
        weather = null;
        time = null;
        weatherCalled = timeCalled = Long.MIN_VALUE;
    }
}
