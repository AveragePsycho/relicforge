package com.jams.relicforge.client.vfx;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.visual.ColorMath;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import static com.jams.relicforge.client.vfx.Fx.RANDOM;
import static com.jams.relicforge.client.vfx.Fx.jitter;

/**
 * Twin relics on the client (rf127, rank.TwinBond). Linked bearers are joined by a fine thread of light that sags a
 * little between them; a shared blow runs along it as a bright pulse. A twin's echo: a second spark leaves the eyes
 * beside the first. A swap: each bearer's outline unravels into motes that stream to where the other stood. Looking
 * through their eyes: the camera moves into the partner for a few seconds, with a pale vignette, and comes back.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class TwinFx {
    private TwinFx() {}

    private static int eyesLeft;

    static void play(Fx f, Vec3 a, Vec3 b, float r, int s) {
        switch (s) {
            case 0 -> echo(f, a, b);
            case 1 -> thread(f, a, b, true);
            case 2 -> thread(f, a, b, false);
            case 3 -> eyes(f, (int) b.x, (int) r);
            default -> swap(f, a, b);
        }
    }

    private static void echo(Fx f, Vec3 eye, Vec3 look) {
        Vec3 side = Fx.perpendiculars(look)[0];
        for (int k = -1; k <= 1; k += 2) {
            Vec3 p = eye.add(look.scale(0.6)).add(side.scale(0.25 * k));
            for (int i = 0; i < f.count(6); i++) {
                f.glow(0.3f, 10).setMotion(look.x * 0.08 + jitter(0.02), look.y * 0.08 + jitter(0.02), look.z * 0.08 + jitter(0.02))
                        .spawn(f.level, p.x, p.y, p.z);
            }
        }
        f.sound(() -> SoundEvents.AMETHYST_BLOCK_RESONATE, eye, 0.8f, 1.4f);
    }

    /** The thread between two bearers (it sags a little); a shared blow runs down it as a pulse. */
    private static void thread(Fx f, Vec3 a, Vec3 b, boolean blow) {
        int n = (int) Math.min(40, Math.max(6, a.distanceTo(b) * 1.2));
        int colour = ColorMath.mix(f.highlight(), 0xFFFFFF, 0.35f);
        Vec3 prev = a;
        for (int i = 1; i <= n; i++) {
            double t = i / (double) n;
            Vec3 p = a.lerp(b, t).add(0, -Math.sin(t * Math.PI) * Math.min(1.5, a.distanceTo(b) * 0.04), 0);
            if (!blow) WorldFx.beam(prev, p, 0.025f, colour, f.primary(), 12, false);
            prev = p;
        }
        if (!blow) return;
        for (int i = 0; i < n; i++) {
            double t = i / (double) n;
            Vec3 p = a.lerp(b, t).add(0, -Math.sin(t * Math.PI) * Math.min(1.5, a.distanceTo(b) * 0.04), 0);
            f.glow(0.5f, 4 + (int) (t * 8)).spawn(f.level, p.x, p.y, p.z);
        }
        WorldFx.flash(b, 0.8f, colour, 5);
        f.sound(() -> SoundEvents.AMETHYST_BLOCK_HIT, b, 0.9f, 0.7f);
    }

    private static void swap(Fx f, Vec3 from, Vec3 to) {
        int n = f.count(30);
        for (int i = 0; i < n; i++) {
            Vec3 p = from.add(jitter(0.35), (RANDOM.nextDouble() - 0.5) * 1.8, jitter(0.35));
            Vec3 v = to.subtract(p).scale(1 / 14.0);
            f.glow(0.35f, 14).setMotion(v.x, v.y, v.z).spawn(f.level, p.x, p.y, p.z);
        }
        WorldFx.pillar(from.add(0, -1, 0), 2.1f, 0.6f, f.highlight(), 8);
        AirDistortion.wave(from, 1.6f, 0.5f, false);
    }

    private static void eyes(Fx f, int entityId, int ticks) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        Entity other = mc.level.getEntity(entityId);
        if (other == null) {
            mc.player.displayClientMessage(Component.translatable("message.relicforge.twin.unseen").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        mc.setCameraEntity(other);
        eyesLeft = ticks;
        ScreenFx.flash(ColorMath.mix(f.highlight(), 0xFFFFFF, 0.5f), 0.4f, 10);
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || eyesLeft <= 0) return;
        Minecraft mc = Minecraft.getInstance();
        Entity cam = mc.getCameraEntity();
        if (mc.player == null) {
            eyesLeft = 0;
            return;
        }
        if (--eyesLeft <= 0 || cam == null || cam.isRemoved() || cam == mc.player) back(mc);
    }

    private static void back(Minecraft mc) {
        eyesLeft = 0;
        if (mc.player != null && mc.getCameraEntity() != mc.player) {
            mc.setCameraEntity(mc.player);
            ScreenFx.flash(0xFFFFFF, 0.25f, 6);
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (eyesLeft > 0) back(Minecraft.getInstance());
    }
}
