package com.jams.relicforge.client;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.vfx.BoonVfx;
import com.jams.relicforge.client.form.ClientFlight;
import com.jams.relicforge.core.flight.FlightMotion;
import com.jams.relicforge.core.flight.FlightStyle;
import com.jams.relicforge.core.role.BoonCue;
import com.jams.relicforge.core.role.BoonMotion;
import com.jams.relicforge.core.role.DashInput;
import com.jams.relicforge.core.role.RoleLoadout;
import com.jams.relicforge.network.BoonPacket;
import com.jams.relicforge.network.ModNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;

/**
 * The movement boons, on the client (vanilla lets the client move its own player). Everything is on
 * jump: press it in the air to double jump, hold it while falling to glide, hold it against a wall to
 * cling and let go to kick off. Dash is a double-tap of back, left or right (forward too while in the
 * air: on the ground a double-tap forward is vanilla's sprint), or the optional Dash key.
 *
 * <p>True Flight (rf98): a double-tap of jump in the air takes off; while up, jump beats the wings (or
 * climbs, hovering) and sneak dives or sinks; touching down lands.
 *
 * <p>Each use tells the server ({@link BoonPacket}), which charges Stamina and forgives the fall. The
 * client checks its own (slightly stale) Stamina first and spends it locally so a quick second press
 * can't use the same Stamina twice.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class BoonInput {
    private BoonInput() {}

    private static final DashInput DASH_TAPS = new DashInput();
    private static boolean jumpWasDown;
    private static int airTicks;
    private static int airJumpsLeft;
    private static int clingsLeft = BoonMotion.CLINGS_PER_AIR;
    private static boolean gliding;
    /** A cling ran out during this hold of jump: no new cling until jump is let go. */
    private static boolean clingHeld;
    @Nullable
    private static BoonMotion.Cling cling;
    private static int dashTicks, dashCooldown;
    private static double dashX, dashZ, dashSpeed;
    // True Flight (rf98).
    private static boolean flying;
    private static FlightStyle flightStyle = FlightStyle.WINGS;
    private static int lastJumpPress = -100, flightAge, beatCooldown;
    private static final FlightMotion.KickGuard KICK_GUARD = new FlightMotion.KickGuard();

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !event.player.level().isClientSide()) return;
        Minecraft mc = Minecraft.getInstance();
        if (event.player != mc.player) return;
        LocalPlayer player = mc.player;
        RoleLoadout l = ClientCoreState.loadout();

        boolean free = !player.isSpectator() && !player.getAbilities().flying && !player.isPassenger()
                && !player.isFallFlying() && !player.onClimbable() && !player.isInWater() && !player.isInLava();
        boolean grounded = player.onGround() || !free;
        // A screen opening mid-air freezes jump as it was, rather than counting as letting go.
        boolean jumpDown = mc.screen == null ? mc.options.keyJump.isDown() : jumpWasDown;
        boolean jumpPressed = jumpDown && !jumpWasDown;
        jumpWasDown = jumpDown;
        if (!jumpDown) clingHeld = false;
        if (dashCooldown > 0) dashCooldown--;

        // True Flight: a double-tap of jump in the air takes off; while up, nothing else on jump applies.
        RoleLoadout.Boon flight = l.boon("flight");
        if (flying) {
            fly(mc, player, flight, free, jumpDown, jumpPressed);
            return;
        }
        if (jumpPressed && flight != null && free) {
            if (!player.onGround() && player.tickCount - lastJumpPress <= FlightMotion.DOUBLE_TAP_TICKS && sustainable(flight)) {
                takeOff(player, flight);
                return;
            }
            lastJumpPress = player.tickCount;
        }

        if (grounded) {
            airTicks = 0;
            airJumpsLeft = l.has("double_jump") ? BoonMotion.airJumps(l.magnitude("double_jump")) : 0;
            clingsLeft = BoonMotion.CLINGS_PER_AIR;
            stopGlide();
            stopCling();
        } else {
            airTicks++;
        }

        if (com.jams.relicforge.client.vfx.NullStones.nullified(player.position())) {
            // Movement boons don't answer inside a nullification zone (rf97e).
            stopGlide();
            stopCling();
            return;
        }
        tickDash(mc, player, l, grounded);
        if (!free || grounded) return;

        Vec3 v = player.getDeltaMovement();
        @Nullable double[] wall = l.has("wall_cling") ? wallNormal(player) : null;

        // Wall cling: hold jump against a wall; let go to kick off.
        if (cling != null) {
            if (!jumpDown) {
                double[] k = wall != null ? BoonMotion.kick(wall[0], wall[1], player.getLookAngle().x, player.getLookAngle().z)
                        : new double[]{0, BoonMotion.KICK_UP * 0.6, 0};
                player.setDeltaMovement(k[0], k[1], k[2]);
                player.resetFallDistance();
                cling = null;
                Vec3 out = new Vec3(k[0], k[1], k[2]);
                ModNetwork.CHANNEL.sendToServer(new BoonPacket(BoonPacket.Action.KICK, out));
                fx(player, l, "wall_cling", BoonCue.KICK, out);
                return;
            }
            boolean holds = wall != null && sustainable(l.boon("wall_cling"))
                    && cling.travel(player.getX() - player.xo, player.getZ() - player.zo);
            if (!holds) {
                stopCling();
                clingHeld = true; // let go of jump before clinging again
            } else {
                player.setDeltaMovement(v.x, Math.max(v.y, -BoonMotion.CLING_SLIDE), v.z);
                player.resetFallDistance();
                if (player.tickCount % 2 == 0) fx(player, l, "wall_cling", BoonCue.CLING, new Vec3(wall[0], 0, wall[1]));
                return;
            }
        } else if (wall != null && jumpDown && !jumpPressed && !clingHeld && v.y < 0 && clingsLeft > 0
                && airTicks >= BoonMotion.AIR_JUMP_DELAY && sustainable(l.boon("wall_cling"))) {
            // Holding jump while you come down against a wall (a fresh press there is a double jump).
            stopGlide();
            cling = new BoonMotion.Cling(l.magnitude("wall_cling"));
            clingsLeft--;
            player.setDeltaMovement(v.x, Math.max(v.y, -BoonMotion.CLING_SLIDE), v.z);
            player.resetFallDistance();
            Vec3 normal = new Vec3(wall[0], 0, wall[1]);
            ModNetwork.CHANNEL.sendToServer(new BoonPacket(BoonPacket.Action.CLING_START, normal));
            fx(player, l, "wall_cling", BoonCue.CLING, normal);
            player.playSound(SoundEvents.WOOL_PLACE, 0.6f, 1.2f);
            return;
        }

        // Double jump: press jump in the air.
        if (jumpPressed && airJumpsLeft > 0 && airTicks >= BoonMotion.AIR_JUMP_DELAY) {
            RoleLoadout.Boon b = l.boon("double_jump");
            if (b != null && BoonMotion.affordable(ClientCoreState.stamina, b.profile().useCost())) {
                stopGlide();
                airJumpsLeft--;
                airTicks = 0;
                player.setDeltaMovement(v.x, BoonMotion.AIR_JUMP, v.z);
                player.resetFallDistance();
                ClientCoreState.spendStamina(b.profile().useCost());
                ModNetwork.CHANNEL.sendToServer(new BoonPacket(BoonPacket.Action.DOUBLE_JUMP));
                fx(player, l, "double_jump", BoonCue.DOUBLE_JUMP, Vec3.ZERO);
                return;
            }
        }

        // Glide: hold jump while falling.
        if (l.has("glide")) {
            boolean want = jumpDown && sustainable(l.boon("glide")) && (gliding ? v.y < 0.05 : v.y < -BoonMotion.GLIDE_OPEN);
            if (want && !gliding) {
                gliding = true;
                ModNetwork.CHANNEL.sendToServer(new BoonPacket(BoonPacket.Action.GLIDE_START));
            } else if (!want) {
                stopGlide();
            }
            if (gliding) {
                double fall = BoonMotion.glideFall(l.magnitude("glide"));
                Vec3 look = player.getLookAngle();
                Vec3 flat = new Vec3(look.x, 0, look.z);
                double speed = Math.hypot(v.x, v.z);
                double vx = v.x, vz = v.z;
                if (flat.lengthSqr() > 1e-6 && speed < BoonMotion.GLIDE_SPEED) {
                    flat = flat.normalize().scale(BoonMotion.GLIDE_PUSH);
                    vx += flat.x;
                    vz += flat.z;
                }
                player.setDeltaMovement(vx, Math.max(v.y, -fall), vz);
                player.resetFallDistance();
                if (player.tickCount % 2 == 0) fx(player, l, "glide", BoonCue.GLIDE, new Vec3(vx, 0, vz));
            }
        }
    }

    private static void takeOff(LocalPlayer player, RoleLoadout.Boon b) {
        flying = true;
        flightAge = 0;
        beatCooldown = 0;
        lastJumpPress = -100;
        flightStyle = FlightStyle.of(b.elements());
        KICK_GUARD.reset();
        stopGlide();
        stopCling();
        Vec3 v = player.getDeltaMovement();
        player.setDeltaMovement(v.x, Math.max(v.y, FlightMotion.takeOffLift(flightStyle)), v.z);
        player.resetFallDistance();
        ModNetwork.CHANNEL.sendToServer(new BoonPacket(BoonPacket.Action.FLIGHT_START));
        ClientFlight.startLocal(player, ClientCoreState.genome(b.slot()), flightStyle);
        if (flightStyle.winged()) ClientFlight.beatLocal(player);
    }

    /** One tick in the air on True Flight: the controls become the flight's (core.flight.FlightMotion). */
    private static void fly(Minecraft mc, LocalPlayer player, @Nullable RoleLoadout.Boon b, boolean free, boolean jumpDown, boolean jumpPressed) {
        flightAge++;
        if (beatCooldown > 0) beatCooldown--;
        if (b == null || !free || (player.onGround() && flightAge > FlightMotion.LAND_GRACE) || !sustainable(b)) {
            land(true);
            return;
        }
        boolean beat = false;
        if (flightStyle.winged() && jumpPressed && beatCooldown == 0 && BoonMotion.affordable(ClientCoreState.stamina, FlightMotion.BEAT_COST)) {
            beat = true;
            beatCooldown = FlightMotion.BEAT_EVERY;
            ClientCoreState.spendStamina(FlightMotion.BEAT_COST);
            ModNetwork.CHANNEL.sendToServer(new BoonPacket(BoonPacket.Action.BEAT));
            ClientFlight.beatLocal(player);
            player.playSound(SoundEvents.ENDER_DRAGON_FLAP, 0.35f, 1.1f + player.getRandom().nextFloat() * 0.2f);
        }
        boolean keys = mc.screen == null;
        FlightMotion.Input in = new FlightMotion.Input(player.getYRot(), player.getXRot(),
                keys ? player.input.forwardImpulse : 0, keys ? player.input.leftImpulse : 0,
                jumpDown, keys && player.input.shiftKeyDown, beat);
        Vec3 v = player.getDeltaMovement();
        double[] next = FlightMotion.step(flightStyle, FlightMotion.undoAir(new double[]{v.x, v.y, v.z}), in, b.magnitude());
        next[1] = KICK_GUARD.vy(next[1]);
        player.setDeltaMovement(next[0], next[1], next[2]);
        player.resetFallDistance();
    }

    private static void land(boolean tellServer) {
        if (!flying) return;
        flying = false;
        LocalPlayer player = Minecraft.getInstance().player;
        if (tellServer) ModNetwork.CHANNEL.sendToServer(new BoonPacket(BoonPacket.Action.FLIGHT_STOP));
        if (player != null) ClientFlight.stopLocal(player);
    }

    /** The server landed you (out of Stamina, in water, mounted, or it refused the take-off). */
    public static void landedByServer() {
        land(false);
    }

    /** Whether the local player is on True Flight right now. */
    public static boolean flying() {
        return flying;
    }

    /** Dash: a double-tap or the Dash key, along the ground or through the air. */
    private static void tickDash(Minecraft mc, LocalPlayer player, RoleLoadout l, boolean grounded) {
        boolean keysFree = mc.screen == null;
        int key = DASH_TAPS.tick(player.tickCount,
                keysFree && mc.options.keyUp.isDown(), keysFree && mc.options.keyDown.isDown(),
                keysFree && mc.options.keyLeft.isDown(), keysFree && mc.options.keyRight.isDown());
        if (key == DashInput.FORWARD && grounded) key = -1; // that's vanilla's sprint
        while (ModKeys.DASH.consumeClick()) {
            if (key < 0) key = inputDirection(player);
        }

        if (dashTicks > 0) {
            dashTicks--;
            Vec3 v = player.getDeltaMovement();
            double carry = dashTicks == 0 ? 0.35 : 1.0; // don't skid on after it ends
            player.setDeltaMovement(dashX * dashSpeed * carry, grounded ? v.y : Math.max(v.y, 0), dashZ * dashSpeed * carry);
            player.resetFallDistance();
            return;
        }
        if (key < 0 || dashCooldown > 0 || player.isSpectator() || player.isPassenger() || player.getAbilities().flying) return;
        RoleLoadout.Boon b = l.boon("dash");
        if (b == null || !BoonMotion.affordable(ClientCoreState.stamina, b.profile().useCost())) return;
        double[] d = DashInput.direction(key, player.getYRot());
        dashX = d[0];
        dashZ = d[1];
        dashSpeed = BoonMotion.dashSpeed(b.magnitude());
        dashTicks = BoonMotion.DASH_TICKS;
        dashCooldown = BoonMotion.DASH_COOLDOWN;
        DASH_TAPS.reset();
        ClientCoreState.spendStamina(b.profile().useCost());
        Vec3 dir = new Vec3(dashX, 0, dashZ);
        ModNetwork.CHANNEL.sendToServer(new BoonPacket(BoonPacket.Action.DASH, dir));
        fx(player, l, "dash", BoonCue.DASH, dir);
    }

    /** Draws a movement boon's visual on this client at once (the server shows it to everyone else). */
    private static void fx(LocalPlayer player, RoleLoadout l, String boon, BoonCue cue, Vec3 dir) {
        RoleLoadout.Boon b = l.boon(boon);
        if (b == null) return;
        com.jams.relicforge.client.vfx.ClientMuffle.run(ClientCoreState.isSilent(b.slot()), // rf494: a silent relic's boon
                () -> BoonVfx.local(ClientCoreState.genome(b.slot()), cue, player.position(), dir, (float) b.magnitude()));
    }

    /** Which way the movement keys point now (forward if none). */
    private static int inputDirection(LocalPlayer player) {
        float f = player.input.forwardImpulse, s = player.input.leftImpulse;
        if (Math.abs(s) > Math.abs(f)) return s > 0 ? DashInput.LEFT : DashInput.RIGHT;
        return f < 0 ? DashInput.BACK : DashInput.FORWARD;
    }

    /** The outward normal of a wall you're right up against, or null. Diagonal corners give a diagonal. */
    @Nullable
    private static double[] wallNormal(LocalPlayer player) {
        AABB box = player.getBoundingBox();
        double nx = 0, nz = 0, step = 0.08;
        if (!player.level().noCollision(player, box.move(step, 0, 0))) nx -= 1;
        if (!player.level().noCollision(player, box.move(-step, 0, 0))) nx += 1;
        if (!player.level().noCollision(player, box.move(0, 0, step))) nz -= 1;
        if (!player.level().noCollision(player, box.move(0, 0, -step))) nz += 1;
        if (nx == 0 && nz == 0) return null;
        return new double[]{nx, nz};
    }

    /** Enough Stamina (as the client last heard) for one more tick of a gliding or clinging boon. */
    private static boolean sustainable(@Nullable RoleLoadout.Boon b) {
        return b != null && ClientCoreState.stamina >= b.profile().costPerSecond() / 20.0;
    }

    private static void stopGlide() {
        if (!gliding) return;
        gliding = false;
        ModNetwork.CHANNEL.sendToServer(new BoonPacket(BoonPacket.Action.GLIDE_STOP));
    }

    private static void stopCling() {
        if (cling == null) return;
        cling = null;
        ModNetwork.CHANNEL.sendToServer(new BoonPacket(BoonPacket.Action.CLING_STOP));
    }

    /** Whether the local player is gliding or clinging right now (for visuals and the HUD). */
    public static boolean gliding() { return gliding; }

    public static boolean clinging() { return cling != null; }
}
