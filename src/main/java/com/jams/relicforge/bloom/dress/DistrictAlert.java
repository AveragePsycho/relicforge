package com.jams.relicforge.bloom.dress;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.bloom.BloomSites;
import com.jams.relicforge.city.CityBiomes;
import com.jams.relicforge.city.CityOutbreak;
import com.jams.relicforge.core.horde.CityField;
import com.jams.relicforge.horde.HordeService;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * A district's alert (core rules "Senses": noise raises a district's alert; outbreak thread G carries it as sound). Every
 * noise the Bloom hears in a city ({@link HordeService#noise}) adds to the alert of its 128-block district, which drains
 * over half a minute or so. The level it reaches, 0 calm, 1 stirred, 2 roused, 3 horde, is answered from the dark: a
 * call from deeper in the city, placed for each player nearby toward the crowd that is answering (G5 A), a lone cry when
 * a district stirs, a few voices when it is roused, the chorus once a horde is coming. What the levels send (packs, the
 * horde) is the horde's to decide; {@link #level} is there for it to read.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class DistrictAlert {
    private DistrictAlert() {}

    static final int SIZE = 128;
    static final float[] THRESHOLD = {0, 1.0f, 3.0f, 6.0f};
    static final float CAP = 10f;
    /** Kept each second (half-life about 25 s). */
    static final float KEEP = 0.973f;
    /** Calls are placed this far from a listener, toward the crowd. */
    static final double CALL_DISTANCE = 40;

    static final class District {
        float alert;
        /** The share of the alert players made (the Bloom's own sounds count a quarter, and not here: N4, N6). */
        float player;
        int level;
        long nextCall;
        /** Where the loudest recent player noise was (a called horde sweeps there, N6), its weight and time. */
        double sx, sz;
        float sw;
        long st;
    }

    /** Per level: whether it was night at the last pass (dusk doubles what's left of a loud day, N9). */
    private static final Map<ServerLevel, Boolean> WAS_NIGHT = new WeakHashMap<>();

    private static final Map<ServerLevel, Long2ObjectOpenHashMap<District>> DISTRICTS = new WeakHashMap<>();

    static long key(double x, double z) {
        return (long) Math.floorDiv((int) Math.floor(x), SIZE) << 32 | (Math.floorDiv((int) Math.floor(z), SIZE) & 0xFFFFFFFFL);
    }

    /** The alert level (0..3) of the district round {@code pos}. */
    public static int level(ServerLevel level, BlockPos pos) {
        Long2ObjectOpenHashMap<District> m = DISTRICTS.get(level);
        District d = m == null ? null : m.get(key(pos.getX(), pos.getZ()));
        return d == null ? 0 : d.level;
    }

    /** The raw alert of the district round {@code pos} (0 calm .. 10). */
    public static float value(ServerLevel level, BlockPos pos) {
        Long2ObjectOpenHashMap<District> m = DISTRICTS.get(level);
        District d = m == null ? null : m.get(key(pos.getX(), pos.getZ()));
        return d == null ? 0 : d.alert;
    }

    /** The player-made share of the district's alert round {@code pos} (what may call a horde, N6). */
    public static float playerValue(ServerLevel level, BlockPos pos) {
        Long2ObjectOpenHashMap<District> m = DISTRICTS.get(level);
        District d = m == null ? null : m.get(key(pos.getX(), pos.getZ()));
        return d == null ? 0 : d.player;
    }

    /** Where the loudest player noise of the last minute in the district round {@code pos} was, or null. */
    public static Vec3 source(ServerLevel level, BlockPos pos) {
        Long2ObjectOpenHashMap<District> m = DISTRICTS.get(level);
        District d = m == null ? null : m.get(key(pos.getX(), pos.getZ()));
        if (d == null || d.sw <= 0 || level.getGameTime() - d.st > 1200) return null;
        return new Vec3(d.sx, pos.getY(), d.sz);
    }

    /** A noise of {@code radius} and {@code strength} (0..1) at a spot: louder and wider noises raise it more. */
    public static void heard(ServerLevel level, double x, double y, double z, double radius, float strength) {
        heard(level, x, y, z, radius, strength, false);
    }

    /**
     * As above; {@code bloom}: the Bloom's own sound (a cry, a move, glass it broke), which counts a quarter and never
     * toward the player share (N4). By day the alert builds at half speed (N9).
     */
    public static void heard(ServerLevel level, double x, double y, double z, double radius, float strength, boolean bloom) {
        if (radius <= 0 || strength <= 0 || !CityOutbreak.active(level.getServer())) return;
        BlockPos pos = BlockPos.containing(x, y, z);
        if (!CityBiomes.city(level, pos)) return;
        District d = DISTRICTS.computeIfAbsent(level, l -> new Long2ObjectOpenHashMap<>()).computeIfAbsent(key(x, z), k -> new District());
        float gain = strength * (float) Math.min(3.0, radius / 24.0) * (bloom ? 0.25f : 1f)
                * (com.jams.relicforge.horde.HordeService.night(level) ? 1f : 0.5f);
        d.alert = Math.min(CAP, d.alert + gain);
        if (!bloom) {
            d.player = Math.min(CAP, d.player + gain);
            long now = level.getGameTime();
            float w = d.sw * (float) Math.pow(KEEP, (now - d.st) / 20.0);
            if (gain >= w) { d.sx = x; d.sz = z; d.sw = gain; d.st = now; }
        }
        int now = levelOf(d.alert);
        if (now > d.level) {
            d.level = now;
            d.nextCall = 0;
        }
    }

    public static void heard(ServerLevel level, BlockPos pos, double radius, float strength) {
        heard(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, radius, strength);
    }

    static int levelOf(float alert) {
        int l = 0;
        for (int i = 1; i < THRESHOLD.length; i++) if (alert >= THRESHOLD[i]) l = i;
        return l;
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.level instanceof ServerLevel level) || level.getGameTime() % 20 != 7) return;
        Long2ObjectOpenHashMap<District> m = DISTRICTS.get(level);
        if (m == null || m.isEmpty()) return;
        long now = level.getGameTime();
        boolean night = com.jams.relicforge.horde.HordeService.night(level);
        Boolean was = WAS_NIGHT.put(level, night);
        boolean dusk = night && was != null && !was;
        var it = m.long2ObjectEntrySet().fastIterator();
        while (it.hasNext()) {
            var en = it.next();
            District d = en.getValue();
            d.alert *= KEEP;
            d.player *= KEEP;
            if (dusk) {
                // A loud day makes a bad night: what's left of it doubles at nightfall.
                d.alert = Math.min(CAP, d.alert * 2);
                d.player = Math.min(CAP, d.player * 2);
                int l = levelOf(d.alert);
                if (l > d.level) { d.level = l; d.nextCall = 0; }
            }
            // Falls a level only once well under it, so a district doesn't flicker on the line.
            while (d.level > 0 && d.alert < THRESHOLD[d.level] * 0.6f) d.level--;
            if (d.level == 0 && d.alert < 0.05f) {
                it.remove();
                continue;
            }
            if (d.level > 0 && now >= d.nextCall) {
                call(level, en.getLongKey(), d.level);
                int gap = switch (d.level) { case 1 -> 600; case 2 -> 360; default -> 220; };
                d.nextCall = now + gap + level.random.nextInt(gap / 2);
            }
        }
    }

    /** Sends the district's call to each player in or near it, from the answering crowd's side. */
    static void call(ServerLevel level, long key, int alertLevel) {
        SoundEvent ev = BloomSounds.get(switch (alertLevel) { case 1 -> "call.stir"; case 2 -> "call.answer"; default -> "call.horde"; });
        if (ev == null) return;
        double cx = (int) (key >> 32) * (double) SIZE + SIZE / 2.0, cz = (int) key * (double) SIZE + SIZE / 2.0;
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator()) continue;
            double dx = p.getX() - cx, dz = p.getZ() - cz;
            if (dx * dx + dz * dz > 160 * 160) continue;
            Vec3 toward = crowd(level, p);
            Vec3 at = p.position().add(toward.scale(CALL_DISTANCE));
            float pitch = 0.92f + level.random.nextFloat() * 0.16f;
            p.connection.send(new ClientboundSoundPacket(Holder.direct(ev), SoundSource.HOSTILE, at.x, p.getY() + 2, at.z,
                    alertLevel >= 3 ? 6.0f : 4.0f, pitch, level.random.nextLong()));
        }
    }

    /** A flat unit vector from {@code p} toward the crowd that answers: the fullest city cell within 160 blocks, or else deeper into the city. */
    static Vec3 crowd(ServerLevel level, ServerPlayer p) {
        HordeService.Instance in = HordeService.get(level);
        if (in != null) {
            CityField f = in.city();
            int best = 0;
            double bx = 0, bz = 0;
            int r = 160 / 32;
            for (int i = -r; i <= r; i++) for (int j = -r; j <= r; j++) {
                long k = CityField.keyAt(p.getX() + i * 32, p.getZ() + j * 32);
                if (!f.isCity(k)) continue;
                int c = f.count(k);
                if (c > best) {
                    best = c;
                    bx = CityField.cellX(k) * 32 + 16;
                    bz = CityField.cellZ(k) * 32 + 16;
                }
            }
            Vec3 v = new Vec3(bx - p.getX(), 0, bz - p.getZ());
            if (best > 0 && v.lengthSqr() > 16) return v.normalize();
        }
        double bestEdge = -1, ang = level.random.nextDouble() * Math.PI * 2;
        for (int k = 0; k < 8; k++) {
            double a = k * Math.PI / 4;
            double e = BloomSites.edge(level, BlockPos.containing(p.getX() + Math.cos(a) * 96, p.getY(), p.getZ() + Math.sin(a) * 96));
            if (e > bestEdge) {
                bestEdge = e;
                ang = a;
            }
        }
        return new Vec3(Math.cos(ang), 0, Math.sin(ang));
    }

    @SubscribeEvent
    public static void onUnload(LevelEvent.Unload e) {
        if (e.getLevel() instanceof ServerLevel l) DISTRICTS.remove(l);
    }
}
