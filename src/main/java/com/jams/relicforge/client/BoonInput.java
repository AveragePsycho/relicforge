package com.jams.relicforge.client;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.vfx.BoonVfx;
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
        BoonVfx.local(ClientCoreState.genome(b.slot()), cue, player.position(), dir, (float) b.magnitude());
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
