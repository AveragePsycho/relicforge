package com.jams.relicforge.entity;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jams.relicforge.RelicForge;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.DeferredRegister;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleSupplier;

/**
 * A mob's layered voice (rf312, polish package 13). A cue is two or more vanilla sounds stacked, pitched and some landing
 * a few ticks late, so nothing reads as a sound you know. Played raw, every layer would put its own vanilla subtitle on
 * screen ("Zombie Villager groans", "Warden roars", eight lines for one cue), so each layer plays through a
 * subtitle-less wrapper event, {@code relicforge:layer.<vanilla path>} (sounds.json, {@code "type": "event"}), and the
 * cue's one subtitle comes from {@code relicforge:say.<what>}, a silent carrier that only shows the line ("Facsimile
 * groans"). Both kinds are registered from sounds.json itself (it ships in the jar on both sides), so adding a wrapper
 * is one sounds.json entry; {@code tools/voice_events.py} lists the ones a cue table needs. A missing wrapper falls
 * back to the raw vanilla sound.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class MobVoice {

    /** One layer of a cue. Pitch is the base (before the body's voice); vanilla clamps pitch to 0.5..2. */
    public record Layer(SoundEvent sound, float volume, float pitch, int delay) {}

    /** What a mob can sound like: its subtitle ({@code say.<say>}; null for none) and its layers. */
    public record Cue(String say, Layer... layers) {}

    public static Layer l(SoundEvent sound, float volume, float pitch, int delay) {
        return new Layer(sound, volume, pitch, delay);
    }

    public static Cue cue(String say, Layer... layers) {
        return new Cue(say, layers);
    }

    // --- registering the wrappers ----------------------------------------------------------------------------------

    /** Registers every {@code layer.*} and {@code say.*} event sounds.json declares (called from ModSounds). */
    public static void register(DeferredRegister<SoundEvent> sounds) {
        List<String> names = new ArrayList<>(declared("layer."));
        names.addAll(declared("say."));
        for (String name : names) sounds.register(name, () -> SoundEvent.createVariableRangeEvent(RelicForge.id(name)));
    }

    /** The events our sounds.json declares whose names start with {@code prefix}, in file order. */
    public static List<String> declared(String prefix) {
        List<String> out = new ArrayList<>();
        try (InputStream in = soundsJson()) {
            if (in == null) return out;
            JsonObject all = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            for (String name : all.keySet()) if (name.startsWith(prefix)) out.add(name);
        } catch (Exception e) {
            RelicForge.LOGGER.error("Couldn't read sounds.json", e);
        }
        return out;
    }

    private static InputStream soundsJson() throws java.io.IOException {
        String path = "assets/" + RelicForge.MODID + "/sounds.json";
        var file = net.minecraftforge.fml.ModList.get() == null ? null : net.minecraftforge.fml.ModList.get().getModFileById(RelicForge.MODID);
        if (file != null) {
            java.nio.file.Path p = file.getFile().findResource(path.split("/"));
            if (java.nio.file.Files.exists(p)) return java.nio.file.Files.newInputStream(p);
        }
        return MobVoice.class.getResourceAsStream("/" + path);
    }

    private static final Map<SoundEvent, SoundEvent> LAYERS = new HashMap<>();
    private static final Map<String, SoundEvent> SAYS = new HashMap<>();

    /** The subtitle-less wrapper of a vanilla sound, or the sound itself when it has none. */
    public static SoundEvent quiet(SoundEvent sound) {
        return LAYERS.computeIfAbsent(sound, s -> {
            ResourceLocation id = s.getLocation();
            if (!"minecraft".equals(id.getNamespace())) return s;
            SoundEvent w = BuiltInRegistries.SOUND_EVENT.get(RelicForge.id("layer." + id.getPath()));
            return w != null ? w : s;
        });
    }

    /** The silent carrier of a subtitle, or null. */
    public static SoundEvent say(String what) {
        if (what == null) return null;
        return SAYS.computeIfAbsent(what, w -> BuiltInRegistries.SOUND_EVENT.get(RelicForge.id("say." + w)));
    }

    // --- a voice bound to one mob ----------------------------------------------------------------------------------

    private final Entity owner;
    private final DoubleSupplier voice;
    private final SoundSource source;
    /** Layers still to come: {ticks left, the layer, loudness}. */
    private final List<Object[]> pending = new ArrayList<>();

    /** A voice for {@code owner}; {@code voice} is its own pitch (1 = as written), asked at each layer. */
    public MobVoice(Entity owner, SoundSource source, DoubleSupplier voice) {
        this.owner = owner;
        this.source = source;
        this.voice = voice;
    }

    /** A body's own pitch from its id: 0.9 to 1.06, the same every time it speaks. */
    public static float idVoice(Entity e) {
        long bits = e.getUUID().getLeastSignificantBits();
        return 0.9f + ((bits >>> 7) & 255) / 255f * 0.16f;
    }

    /** Plays a cue (server side), louder or quieter by {@code loudness}. */
    public void play(Cue cue, float loudness) {
        if (cue == null || owner.level().isClientSide() || owner.isSilent()) return;
        sayAt(owner.level(), owner.getX(), owner.getY(), owner.getZ(), cue, source, loudness);
        for (Layer layer : cue.layers()) {
            if (layer.delay() <= 0) emit(layer, loudness);
            else pending.add(new Object[]{layer.delay(), layer, loudness});
        }
    }

    /** Once a tick, server side: plays the layers whose moment has come. A corpse still finishes its cue. */
    public void tick() {
        if (pending.isEmpty()) return;
        List<Object[]> due = new ArrayList<>();
        for (Iterator<Object[]> it = pending.iterator(); it.hasNext(); ) {
            Object[] p = it.next();
            int left = (Integer) p[0] - 1;
            if (left <= 0) {
                due.add(p);
                it.remove();
            } else {
                p[0] = left;
            }
        }
        if (owner.isRemoved()) return;
        for (Object[] p : due) emit((Layer) p[1], (Float) p[2]);
    }

    private void emit(Layer layer, float loudness) {
        layerAt(owner.level(), owner.getX(), owner.getY(), owner.getZ(), layer, source, loudness, (float) voice.getAsDouble());
    }

    // --- a cue at a place, no mob to carry it ----------------------------------------------------------------------

    private record Due(ServerLevel level, double x, double y, double z, Layer layer, SoundSource source, float loudness,
                       float voice, long at) {}

    private static final List<Due> LATER = new ArrayList<>();

    /** Plays a cue at a place (server side); its late layers land on later server ticks. */
    public static void playAt(ServerLevel level, double x, double y, double z, Cue cue, SoundSource source, float loudness, float voice) {
        if (cue == null) return;
        sayAt(level, x, y, z, cue, source, loudness);
        long now = level.getGameTime();
        for (Layer layer : cue.layers()) {
            if (layer.delay() <= 0) layerAt(level, x, y, z, layer, source, loudness, voice);
            else if (LATER.size() < 512) LATER.add(new Due(level, x, y, z, layer, source, loudness, voice, now + layer.delay()));
        }
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || LATER.isEmpty()) return;
        for (Iterator<Due> it = LATER.iterator(); it.hasNext(); ) {
            Due d = it.next();
            MinecraftServer server = d.level().getServer();
            if (server.getLevel(d.level().dimension()) != d.level()) {
                it.remove();
                continue;
            }
            if (d.level().getGameTime() < d.at()) continue;
            it.remove();
            layerAt(d.level(), d.x(), d.y(), d.z(), d.layer(), d.source(), d.loudness(), d.voice());
        }
    }

    /** A stopped world's cues go with it (in singleplayer the list would otherwise hold the old world until the next one plays). */
    @SubscribeEvent
    public static void onServerStopped(net.minecraftforge.event.server.ServerStoppedEvent event) {
        LATER.clear();
    }

    // --- playing -----------------------------------------------------------------------------------------------------

    /** The cue's subtitle: its carrier, as far-reaching as its loudest layer. */
    private static void sayAt(Level level, double x, double y, double z, Cue cue, SoundSource source, float loudness) {
        SoundEvent carrier = say(cue.say());
        if (carrier == null) return;
        float loudest = 0;
        for (Layer layer : cue.layers()) loudest = Math.max(loudest, layer.volume());
        level.playSound(null, x, y, z, carrier, source, Math.max(0.1f, loudest * loudness), 1f);
    }

    private static void layerAt(Level level, double x, double y, double z, Layer layer, SoundSource source, float loudness, float voice) {
        var r = level.getRandom();
        float pitch = Mth.clamp(layer.pitch() * voice * (0.94f + r.nextFloat() * 0.12f), 0.5f, 2f);
        float volume = layer.volume() * loudness * (0.85f + r.nextFloat() * 0.3f);
        level.playSound(null, x, y, z, quiet(layer.sound()), source, volume, pitch);
    }
}
