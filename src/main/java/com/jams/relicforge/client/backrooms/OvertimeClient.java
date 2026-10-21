package com.jams.relicforge.client.backrooms;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.backrooms.BackroomsLevels;
import com.jams.relicforge.core.backrooms.Overtime;
import com.jams.relicforge.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * rf473: how a player's Backrooms Overtime shows, with no words (O12A). The server tells this client its shift
 * (network.OvertimePacket); the server itself puts the lights out round them and puts their face on the things. Here:
 * the hum creeps louder and sags flat (still under the backroomsHum setting, HumVolume), the fog closes in and goes
 * colder, doors and footsteps come from rooms nobody is in, and reaching Lights out plays one long sting.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class OvertimeClient {
    private OvertimeClient() {}

    /** The shift, -1 when not inside. */
    private static int shift = -1;
    /** Eased toward the shift so the hum and fog slide rather than jump. */
    private static float eased;

    /** Hum pitch and volume at each shift: Late a little sharp-edged and louder, then sagging flat. */
    private static final float[] PITCH = {1f, 0.98f, 0.95f, 0.91f, 0.82f};
    private static final float[] VOLUME = {1f, 1.12f, 1.22f, 1.3f, 1.15f};
    /** The fog's reach at each shift, a share of the level's own. */
    private static final float[] FOG = {1f, 1f, 0.85f, 0.75f, 0.62f};
    /** How far the fog colour is drawn toward a cold grey-blue. */
    private static final float[] COLD = {0f, 0f, 0.05f, 0.18f, 0.3f};
    private static final float COLD_R = 0.42f, COLD_G = 0.47f, COLD_B = 0.55f;
    /** One in this many ticks, a noise from an empty room (After hours on; 0: never). */
    private static final int[] NOISE_ODDS = {0, 0, 500, 300, 200};

    public static void set(int to) {
        int was = shift;
        shift = to;
        if (to >= 0 && was < 0) eased = to; // just come in (or logged in): no slide up from nothing
        Minecraft mc = Minecraft.getInstance();
        if (to == Overtime.LIGHTS_OUT && was >= 0 && was < Overtime.LIGHTS_OUT && mc.getSoundManager() != null) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(ModSounds.BACKROOMS_LIGHTS_OUT.get(), 1f, 0.9f));
        }
    }

    private static boolean inside() {
        Minecraft mc = Minecraft.getInstance();
        return shift >= 0 && mc.level != null && BackroomsLevels.of(mc.level) != null;
    }

    /** Looks up a per-shift value at the eased shift, between the two shifts either side. */
    private static float at(float[] table) {
        if (!inside()) return table[0];
        float s = Mth.clamp(eased, 0, table.length - 1);
        int lo = (int) Math.floor(s), hi = Math.min(table.length - 1, lo + 1);
        return Mth.lerp(s - lo, table[lo], table[hi]);
    }

    static float humPitch() {
        return at(PITCH);
    }

    static float humVolume() {
        return at(VOLUME);
    }

    // --- footsteps and doors -------------------------------------------------------------------------------

    /** A walker no one can see: steps left, ticks to the next, where it is and which way it's going. */
    private static int steps, nextStep;
    private static double wx, wy, wz, wdx, wdz;

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (!inside() || mc.player == null || mc.isPaused()) {
            steps = 0;
            if (shift < 0) eased = 0;
            return;
        }
        eased += Mth.clamp(shift - eased, -0.01f, 0.01f); // a shift's worth in five seconds
        RandomSource random = mc.player.getRandom();
        if (steps > 0 && --nextStep <= 0) {
            steps--;
            nextStep = 7 + random.nextInt(3);
            wx += wdx;
            wz += wdz;
            mc.level.playLocalSound(wx, wy, wz, SoundEvents.WOOL_STEP, SoundSource.HOSTILE, 0.5f, 0.7f + random.nextFloat() * 0.1f, false);
        }
        int odds = NOISE_ODDS[Mth.clamp(shift, 0, NOISE_ODDS.length - 1)];
        if (odds <= 0 || steps > 0 || random.nextInt(odds) != 0) return;
        double angle = random.nextDouble() * Math.PI * 2, dist = 16 + random.nextDouble() * 12;
        double x = mc.player.getX() + Math.cos(angle) * dist, y = mc.player.getY(), z = mc.player.getZ() + Math.sin(angle) * dist;
        switch (random.nextInt(3)) {
            case 0 -> {
                // Someone crosses a room you're not in.
                steps = 4 + random.nextInt(5);
                nextStep = 1;
                wx = x;
                wy = y;
                wz = z;
                double across = angle + Math.PI / 2 * (random.nextBoolean() ? 1 : -1);
                wdx = Math.cos(across) * 0.8;
                wdz = Math.sin(across) * 0.8;
            }
            case 1 -> mc.level.playLocalSound(x, y, z, random.nextBoolean() ? SoundEvents.WOODEN_DOOR_CLOSE : SoundEvents.WOODEN_DOOR_OPEN,
                    SoundSource.HOSTILE, 0.45f, 0.75f + random.nextFloat() * 0.1f, false);
            default -> mc.level.playLocalSound(x, y, z, SoundEvent.createVariableRangeEvent(RelicForge.id("backrooms.distant")),
                    SoundSource.AMBIENT, 0.7f, 0.9f, false);
        }
    }

    // --- the fog -------------------------------------------------------------------------------------------

    /** The fog's reach, times this (BackroomsClient's fog). */
    static float fog() {
        return at(FOG);
    }

    @SubscribeEvent
    public static void fogColour(ViewportEvent.ComputeFogColor event) {
        float c = at(COLD);
        if (c <= 0) return;
        // The same brightness as the fog it replaces, only colder.
        float r = event.getRed(), g = event.getGreen(), b = event.getBlue();
        float bright = Math.max(0.2f, r + g + b) / (COLD_R + COLD_G + COLD_B);
        event.setRed(Mth.lerp(c, r, COLD_R * bright));
        event.setGreen(Mth.lerp(c, g, COLD_G * bright));
        event.setBlue(Mth.lerp(c, b, COLD_B * bright));
    }
}
