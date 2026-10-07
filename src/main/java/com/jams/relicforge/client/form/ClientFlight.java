package com.jams.relicforge.client.form;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.BoonInput;
import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.client.vfx.AirDistortion;
import com.jams.relicforge.client.vfx.Rubble;
import com.jams.relicforge.core.flight.FlightStyle;
import com.jams.relicforge.core.flight.WingRig;
import com.jams.relicforge.core.form.FormWorld;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.visual.VisualProfile;
import com.jams.relicforge.network.FlightPacket;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Quaternionf;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * True Flight on the client (rf98): every flier's wings ({@link WingRig}), the body leaning into its
 * flight, and a hover's downwash. Your own flight starts here the moment you double-tap
 * ({@link BoonInput}); everyone else's comes from the server ({@link FlightPacket}).
 *
 * <p>Fliers lean forward as they pick up speed (a soarer lies almost flat, as on an elytra); the model is
 * turned about the hips and the wings hang from the same tilted back. A hover has no wings: the air
 * under it is pressed down, blowing the ground's dust and loose bits outwards and bending the light.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ClientFlight {
    private ClientFlight() {}

    private static final class Entry {
        final FlightStyle style;
        @Nullable
        final WingRig rig;
        double tilt, lastTilt;
        double x, y, z, yaw, scale;
        boolean landed;

        Entry(FlightStyle style, @Nullable WingRig rig) {
            this.style = style;
            this.rig = rig;
        }
    }

    private static final Map<Integer, Entry> FLIERS = new HashMap<>();
    /** Wings folding away, and what they shed settling, after a landing. */
    private static final Map<Integer, Entry> LANDED = new HashMap<>();
    private static final Set<Integer> TILTED = new HashSet<>();
    private static final Random RANDOM = new Random();

    // --- who is flying -------------------------------------------------------------------------

    public static void apply(FlightPacket msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        boolean own = mc.player != null && msg.entityId() == mc.player.getId();
        switch (msg.kind()) {
            case FlightPacket.START -> {
                if (own && FLIERS.containsKey(msg.entityId())) return;
                FlightStyle style = FlightStyle.ALL.get(Mth.clamp(msg.style(), 0, FlightStyle.ALL.size() - 1));
                start(msg.entityId(), style, msg.seed(), msg.rarity(), msg.elements());
            }
            case FlightPacket.BEAT -> {
                Entry e = FLIERS.get(msg.entityId());
                if (e != null && e.rig != null) e.rig.beat();
            }
            case FlightPacket.STOP -> {
                if (own) BoonInput.landedByServer();
                stop(msg.entityId());
            }
            default -> {}
        }
    }

    /** Your own take-off, drawn at once. */
    public static void startLocal(Player player, @Nullable RelicGenome genome, FlightStyle style) {
        if (genome == null) start(player.getId(), style, 0, 0, List.of());
        else start(player.getId(), style, genome.seed(), genome.rarity().ordinal(), genome.elements());
    }

    public static void beatLocal(Player player) {
        Entry e = FLIERS.get(player.getId());
        if (e != null && e.rig != null) e.rig.beat();
    }

    public static void stopLocal(Player player) {
        stop(player.getId());
    }

    private static void start(int id, FlightStyle style, long seed, int rarity, List<String> elements) {
        WingRig rig = null;
        if (style.winged()) {
            VisualProfile look = VisualProfile.of(seed, elements, "flight", rarity);
            String element = elements.isEmpty() ? "" : elements.get(0);
            rig = WingRig.of(element, seed ^ id, look.primary(), look.secondary(), look.highlight());
        }
        LANDED.remove(id);
        FLIERS.put(id, new Entry(style, rig));
    }

    private static void stop(int id) {
        Entry e = FLIERS.remove(id);
        if (e == null) return;
        e.landed = true;
        if (e.rig != null) {
            e.rig.leave();
            LANDED.put(id, e);
        }
    }

    public static boolean flying(Entity e) {
        return FLIERS.containsKey(e.getId());
    }

    @SubscribeEvent
    public static void onUnload(LevelEvent.Unload event) {
        if (!event.getLevel().isClientSide()) return;
        FLIERS.clear();
        LANDED.clear();
    }

    // --- each tick ---------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            FLIERS.clear();
            LANDED.clear();
            return;
        }
        if (mc.isPaused() || (FLIERS.isEmpty() && LANDED.isEmpty())) return;
        FormWorld world = ClientForms.world(mc.level);
        for (Iterator<Map.Entry<Integer, Entry>> it = FLIERS.entrySet().iterator(); it.hasNext(); ) {
            var en = it.next();
            Entry f = en.getValue();
            Entity e = mc.level.getEntity(en.getKey());
            if (!(e instanceof Player p) || !p.isAlive()) {
                it.remove();
                if (f.rig != null) {
                    f.rig.leave();
                    LANDED.put(en.getKey(), f);
                }
                continue;
            }
            follow(f, p);
            Vec3 v = p.position().subtract(p.xo, p.yo, p.zo);
            double speed = v.length(), flat = v.horizontalDistance();
            f.lastTilt = f.tilt;
            double want = switch (f.style) {
                case SOAR -> Mth.clamp(20 + 70 * flat / 0.6, 20, 82);
                case WINGS -> p.isShiftKeyDown() ? 55 : Mth.clamp(flat * 60, 0, 30);
                case HOVER -> Mth.clamp(flat * 40, 0, 15);
            };
            f.tilt += (want - f.tilt) * 0.2;
            if (f.rig != null) {
                double open = f.style == FlightStyle.WINGS && p.isShiftKeyDown() ? 0.12 : 1;
                double sweep = f.style == FlightStyle.SOAR ? Mth.clamp(speed / 0.9, 0, 1) : 0;
                f.rig.tick(mount(f, 1f, f.tilt), open, sweep, speed, world);
            } else if (p.tickCount % 2 == 0) {
                downwash(mc.level, p, world);
            }
        }
        for (Iterator<Map.Entry<Integer, Entry>> it = LANDED.entrySet().iterator(); it.hasNext(); ) {
            var en = it.next();
            Entry f = en.getValue();
            Entity e = mc.level.getEntity(en.getKey());
            if (e instanceof Player p && p.isAlive()) follow(f, p);
            f.lastTilt = f.tilt;
            f.tilt *= 0.6;
            if (f.rig != null) f.rig.tick(mount(f, 1f, f.tilt), 0, 0, 0, world);
            if (f.rig == null || f.rig.gone()) it.remove();
        }
    }

    private static void follow(Entry f, Player p) {
        f.x = p.getX();
        f.y = p.getY();
        f.z = p.getZ();
        f.yaw = p.yBodyRot;
        f.scale = ClientScales.scale(p, 1f);
    }

    private static WingRig.Mount mount(Entry f, float partial, double tilt) {
        return WingRig.mount(f.x, f.y, f.z, f.yaw, tilt, f.scale <= 0 ? 1 : f.scale);
    }

    /** A hover presses the air down: dust and loose bits blown outwards from under you, and the air bent. */
    private static void downwash(ClientLevel level, Player p, FormWorld world) {
        double reach = 7 * Math.max(1, ClientScales.scale(p, 1f));
        double drop = -1;
        for (double d = 0; d <= reach; d += 0.5) {
            if (world.solid(p.getX(), p.getY() - d, p.getZ())) {
                drop = d;
                break;
            }
        }
        if (drop < 0) return;
        double strength = 1 - drop / reach;
        Vec3 ground = new Vec3(p.getX(), p.getY() - drop, p.getZ());
        BlockPos src = Rubble.groundBlock(level, ground.add(0, 0.2, 0));
        if (src == null) return;
        BlockState state = level.getBlockState(src);
        double top = src.getY() + 1.02;
        int n = 2 + (int) (strength * 5);
        for (int i = 0; i < n; i++) {
            double ang = RANDOM.nextDouble() * Math.PI * 2, r = 0.3 + RANDOM.nextDouble() * 1.2;
            double out = 0.08 + 0.18 * strength;
            if (state.getFluidState().isEmpty()) {
                level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, state), p.getX() + Math.cos(ang) * r, top,
                        p.getZ() + Math.sin(ang) * r, Math.cos(ang) * out, 0.02, Math.sin(ang) * out);
            } else {
                level.addParticle(ParticleTypes.SPLASH, p.getX() + Math.cos(ang) * r, top, p.getZ() + Math.sin(ang) * r,
                        Math.cos(ang) * out, 0.1, Math.sin(ang) * out);
            }
        }
        // Now and then a loose bit of the ground skitters out from under you.
        if (ClientConfig.physicalVfx() && strength > 0.45 && RANDOM.nextDouble() < 0.12 * strength) {
            double ang = RANDOM.nextDouble() * Math.PI * 2;
            Vec3 from = new Vec3(p.getX() + Math.cos(ang) * 0.5, top, p.getZ() + Math.sin(ang) * 0.5);
            float size = 0.05f + RANDOM.nextFloat() * 0.06f;
            Rubble.throwChunk(level, state, src, from.add(0, size, 0), new Vec3(Math.cos(ang) * 0.15, 0.06, Math.sin(ang) * 0.15),
                    size, 30 + RANDOM.nextInt(30));
        }
        if (p.tickCount % 12 == 0) AirDistortion.wave(ground.add(0, 0.15, 0), (float) (1.2 + strength), (float) (0.18 * strength), true);
    }

    // --- drawing -------------------------------------------------------------------------------

    /** Leans the body into its flight, turning it about the hips (the wings hang from the same tilted back). */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void preRender(RenderLivingEvent.Pre<?, ?> event) {
        Entry f = FLIERS.get(event.getEntity().getId());
        if (f == null) f = LANDED.get(event.getEntity().getId());
        if (f == null) return;
        double tilt = Mth.lerp(event.getPartialTick(), f.lastTilt, f.tilt);
        if (Math.abs(tilt) < 0.5) return;
        float yaw = (float) Math.toRadians(Mth.rotLerp(event.getPartialTick(), event.getEntity().yBodyRotO, event.getEntity().yBodyRot));
        float hip = (float) (0.7 * ClientScales.scale(event.getEntity(), event.getPartialTick()));
        PoseStack ps = event.getPoseStack();
        ps.pushPose();
        ps.translate(0, hip, 0);
        // About the body's right (-cos yaw, 0, -sin yaw), turning up towards forward.
        ps.mulPose(new Quaternionf().rotateAxis((float) -Math.toRadians(tilt), (float) -Math.cos(yaw), 0, (float) -Math.sin(yaw)));
        ps.translate(0, -hip, 0);
        TILTED.add(event.getEntity().getId());
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void postRender(RenderLivingEvent.Post<?, ?> event) {
        if (TILTED.remove(event.getEntity().getId())) event.getPoseStack().popPose();
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || (FLIERS.isEmpty() && LANDED.isEmpty())) return;
        float pt = event.getPartialTick();
        var camera = event.getCamera();
        Vec3 cam = camera.getPosition();
        PoseStack.Pose pose = event.getPoseStack().last();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        boolean firstPerson = mc.options.getCameraType() == CameraType.FIRST_PERSON;
        boolean drew = false;
        for (Map<Integer, Entry> map : List.of(FLIERS, LANDED)) {
            for (Map.Entry<Integer, Entry> en : map.entrySet()) {
                Entry f = en.getValue();
                if (f.rig == null) continue;
                Entity e = mc.level.getEntity(en.getKey());
                WingRig.Mount m = null;
                if (e instanceof Player p && p.isAlive() && !(p.isInvisible() && !p.isSpectator())) {
                    double x = Mth.lerp(pt, p.xo, p.getX()), y = Mth.lerp(pt, p.yo, p.getY()), z = Mth.lerp(pt, p.zo, p.getZ());
                    double yaw = Mth.rotLerp(pt, p.yBodyRotO, p.yBodyRot);
                    m = WingRig.mount(x, y, z, yaw, Mth.lerp(pt, f.lastTilt, f.tilt), ClientScales.scale(p, pt));
                }
                boolean own = e == mc.player;
                int light = LevelRenderer.getLightColor(mc.level, BlockPos.containing(f.x, f.y + 1, f.z));
                // Your own wings stay out of first person (Jams: a soarer's lay across the view); what they shed still shows.
                f.rig.draw(new FormDraw(pose, buffers, cam, camera, light, own && firstPerson ? 0.9 : 0), own && firstPerson ? null : m, pt);
                drew = true;
            }
        }
        if (drew) {
            buffers.endBatch(ClientForms.LIT);
            buffers.endBatch(ClientForms.PUFF);
            buffers.endBatch(ClientForms.GLOW);
        }
    }
}
