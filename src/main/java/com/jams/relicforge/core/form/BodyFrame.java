package com.jams.relicforge.core.form;

/**
 * Where a player-shaped body's joints are this moment, in world space (rf87). The intangible forms
 * hang their cloth, puffs, arcs and tablets from these instead of drawing the player model. Built
 * from what the renderer knows: the feet, the body's and head's turn, the walk cycle and crouching.
 * Proportions follow the vanilla player model (1.8 blocks tall). Pure maths, no Minecraft types.
 */
public final class BodyFrame {
    /** Feet (the bottom centre of the body). */
    public final double x, y, z;
    /** Body yaw and head yaw/pitch in degrees, Minecraft's convention (yaw 0 faces +z, turning towards -x). */
    public final double bodyYaw, headYaw, headPitch;
    /** Walk cycle position and how fast it runs (0 standing, about 1 sprinting). */
    public final double walkPos, walkSpeed;
    /** Size relative to a normal player (Shrink/Grow), and whether crouching. */
    public final double scale;
    public final boolean crouching;

    public BodyFrame(double x, double y, double z, double bodyYaw, double headYaw, double headPitch,
                     double walkPos, double walkSpeed, double scale, boolean crouching) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.bodyYaw = bodyYaw;
        this.headYaw = headYaw;
        this.headPitch = headPitch;
        this.walkPos = walkPos;
        this.walkSpeed = Math.min(1.0, Math.max(0, walkSpeed));
        this.scale = scale;
        this.crouching = crouching;
    }

    public static BodyFrame standing(double x, double y, double z, double yaw) {
        return new BodyFrame(x, y, z, yaw, yaw, 0, 0, 0, 1, false);
    }

    // Model proportions, in blocks at scale 1.
    public static final double HIP = 0.70, SHOULDER = 1.38, NECK = 1.40, HEAD = 1.66, CROWN = 1.88;
    public static final double SHOULDER_HALF = 0.30, HIP_HALF = 0.12, ARM = 0.68, LEG = 0.70;

    /** A point given in the body's own frame: right, up, forward (blocks, before scaling). */
    public double[] local(double right, double up, double forward) {
        double yaw = Math.toRadians(bodyYaw);
        double fx = -Math.sin(yaw), fz = Math.cos(yaw);     // forward
        double rx = -fz, rz = fx;                            // right = forward turned a quarter clockwise
        double drop = crouching ? 0.2 : 0;
        double lean = crouching ? 0.25 * Math.max(0, up - HIP) : 0;
        double s = scale;
        return new double[]{
                x + s * (rx * right + fx * (forward + lean)),
                y + s * (up - (up > HIP ? drop : drop * up / HIP)),
                z + s * (rz * right + fz * (forward + lean))};
    }

    /** The forward direction of the body (unit, horizontal). */
    public double[] forward() {
        double yaw = Math.toRadians(bodyYaw);
        return new double[]{-Math.sin(yaw), 0, Math.cos(yaw)};
    }

    /** The direction the head looks (unit). */
    public double[] look() {
        double yaw = Math.toRadians(headYaw), pitch = Math.toRadians(headPitch);
        return new double[]{-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch)};
    }

    /** Leg swing angle (radians), as the vanilla humanoid model swings it; the arms swing against it. */
    public double swing() {
        return Math.cos(walkPos * 0.6662) * 1.2 * walkSpeed;
    }

    /** Ends of a limb: shoulder or hip, then hand or foot. {@code side} +1 right, -1 left. */
    public double[][] arm(int side) {
        double a = -swing() * side * 0.8;
        double[] root = local(side * SHOULDER_HALF, SHOULDER, 0);
        double[] end = local(side * (SHOULDER_HALF + 0.06), SHOULDER - ARM * Math.cos(a), ARM * Math.sin(a));
        return new double[][]{root, end};
    }

    public double[][] leg(int side) {
        double a = swing() * side;
        double[] root = local(side * HIP_HALF, HIP, 0);
        double[] end = local(side * HIP_HALF, HIP - LEG * Math.cos(a), LEG * Math.sin(a));
        return new double[][]{root, end};
    }

    public double[] head() {
        return local(0, HEAD, 0);
    }

    public double[] chest() {
        return local(0, (SHOULDER + HIP) / 2 + 0.15, 0);
    }

    public double[] pelvis() {
        return local(0, HIP, 0);
    }

    public double height() {
        return CROWN * scale;
    }
}
