package com.jams.relicforge.client.shape;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.shape.Shape;
import com.jams.relicforge.core.shape.ShapeRules;
import com.jams.relicforge.core.shape.Worn;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.network.ShapePacket;
import com.jams.relicforge.registry.ModEntities;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderArmEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Metamorph on the client (rf122): what each player has grown ({@link ShapePacket}), knitting in and out over
 * {@link ShapeRules#KNIT_TICKS}; their grafts drawn on their model ({@link GraftLayer}, {@link GraftDraw}), on your own
 * arm in first person, and as the full body a Facsimile puppet drawn in the player's place.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ClientShapes {
    private ClientShapes() {}

    /** One player's shapes. {@code shown[slot]} is what's drawn in each slot now, {@code knit[slot]} how far it's grown (0..1). */
    public static final class Entry {
        Worn worn = Worn.NONE;
        List<Shape> carried = List.of();
        int tint = 0xFFFFFF;
        @Nullable BodyGenome apex;
        @Nullable Facsimile puppet;
        final Shape[] shown = new Shape[Shape.Slot.values().length];
        final float[] knit = new float[shown.length], knitO = new float[shown.length];
        /** Its grafted limbs in motion (rf147). */
        final ShapeRig rig = new ShapeRig();
        /** A creature its tendrils hold (entity id), or -1. */
        int holding = -1;

        boolean on() {
            return !carried.isEmpty();
        }

        /** How far the shape in {@code slot} has grown at {@code partial}, eased. */
        float grown(Shape.Slot slot, float partial) {
            float k = Mth.lerp(partial, knitO[slot.ordinal()], knit[slot.ordinal()]);
            return k * k * (3 - 2 * k);
        }

        @Nullable
        Shape shown(Shape.Slot slot) {
            return shown[slot.ordinal()];
        }
    }

    private static final Map<Integer, Entry> ENTRIES = new ConcurrentHashMap<>();
    private static float biomass;
    private static boolean canApex;
    /** The puppet broke drawing once: draw the player plainly from then on. */
    private static boolean puppetBroken;

    public static void apply(ShapePacket msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && msg.entityId() == mc.player.getId()) {
            biomass = msg.biomass();
            canApex = msg.canApex();
        }
        if (!msg.on()) {
            Entry e = ENTRIES.get(msg.entityId());
            if (e != null) {
                // Knits away rather than vanishing: kept until every slot has unknit.
                e.worn = Worn.NONE;
                e.carried = List.of();
                e.apex = null;
                e.puppet = null;
                e.holding = -1;
            }
            return;
        }
        Entry e = ENTRIES.computeIfAbsent(msg.entityId(), k -> new Entry());
        e.worn = Worn.decode(msg.worn());
        // (Worn.decode keeps one per slot; a relic can carry two arms, so the list is read plainly.)
        List<Shape> carried = new ArrayList<>();
        for (String id : msg.carried().split(",")) Shape.byId(id).ifPresent(carried::add);
        e.carried = List.copyOf(carried);
        e.tint = msg.tint();
        BodyGenome apex = msg.apex().isEmpty() ? null : BodyGenome.fromJson(msg.apex());
        if (apex == null) e.puppet = null;
        else if (e.apex == null || !apex.toJson().equals(e.apex.toJson())) e.puppet = null;
        e.apex = apex;
    }

    /** A creature held (or let go: {@code target} -1) by a player's tendrils. */
    static void hold(int entityId, int target) {
        Entry e = ENTRIES.get(entityId);
        if (e != null) e.holding = target;
    }

    @Nullable
    static Entry entry(Entity e) {
        return e == null ? null : ENTRIES.get(e.getId());
    }

    static Map<Integer, Entry> entries() {
        return ENTRIES;
    }

    // --- what the HUD, the wheel and the senses ask ------------------------------------------------------

    public static float biomass() {
        return biomass;
    }

    public static boolean canApex() {
        return canApex;
    }

    /** Your own shapes, or null with no metamorph relic on. */
    @Nullable
    public static Worn ownWorn() {
        Minecraft mc = Minecraft.getInstance();
        Entry e = mc.player == null ? null : ENTRIES.get(mc.player.getId());
        return e == null || !e.on() ? null : e.worn;
    }

    public static boolean ownApex() {
        Minecraft mc = Minecraft.getInstance();
        Entry e = mc.player == null ? null : ENTRIES.get(mc.player.getId());
        return e != null && e.apex != null;
    }

    /** Many eyes: the living show through walls (SenseRenderer). */
    public static boolean seesLife() {
        Minecraft mc = Minecraft.getInstance();
        Entry e = mc.player == null ? null : ENTRIES.get(mc.player.getId());
        return e != null && e.on() && (e.worn.has(Shape.MANY_EYES) || (e.apex != null && e.carried.contains(Shape.MANY_EYES)));
    }

    // --- knitting ---------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            ENTRIES.clear();
            return;
        }
        float step = 1f / ShapeRules.KNIT_TICKS;
        ENTRIES.entrySet().removeIf(en -> {
            Entity ent = mc.level.getEntity(en.getKey());
            Entry e = en.getValue();
            boolean empty = true;
            for (Shape.Slot slot : Shape.Slot.values()) {
                int i = slot.ordinal();
                e.knitO[i] = e.knit[i];
                Shape want = e.apex != null ? null : e.worn.in(slot);
                // Arms grow only while the main hand is empty (but a musclemass swells them whatever you hold).
                if (slot == Shape.Slot.ARMS && ent instanceof Player p && !p.getMainHandItem().isEmpty()) want = null;
                if (e.shown[i] == want) {
                    if (want != null) e.knit[i] = Math.min(1, e.knit[i] + step);
                } else {
                    e.knit[i] -= step;
                    if (e.knit[i] <= 0 || e.shown[i] == null) {
                        e.knit[i] = 0;
                        e.knitO[i] = 0;
                        e.shown[i] = want;
                    }
                }
                if (e.shown[i] != null) empty = false;
            }
            if (ent instanceof Player p) {
                if (e.apex == null && !empty) {
                    boolean blocking = e.shown(Shape.Slot.HIDE) == Shape.BONE_SHIELD && p.isCrouching();
                    e.rig.tick(p, GraftDraw.armShape(e), e.shown(Shape.Slot.LEGS), blocking);
                    if (p == mc.player) tickOwnBody(mc.player, e);
                }
                if (e.apex != null) tickPuppet(mc, p, e);
                if (e.holding >= 0) ShapeFx.holdStrand(p, mc.level.getEntity(e.holding));
            }
            return ent == null || (!e.on() && empty);
        });
    }

    /**
     * Your own body with shapes out (rf147; players move themselves, so this is client side): falls pull harder, so
     * a jump comes down rather than drifting; clingers climb whatever wall they walk into, shifting their grip now and
     * then (a slip that also keeps the server from taking a long climb for flying), and hang on, sliding, while sneaking.
     */
    private static void tickOwnBody(net.minecraft.client.player.LocalPlayer p, Entry e) {
        if (p.getAbilities().flying || p.isFallFlying() || p.isInWater() || p.isInLava() || p.isPassenger() || p.onClimbable()
                || p.hasEffect(net.minecraft.world.effect.MobEffects.SLOW_FALLING) || p.hasEffect(net.minecraft.world.effect.MobEffects.LEVITATION)) {
            return;
        }
        net.minecraft.world.phys.Vec3 v = p.getDeltaMovement();
        boolean clinging = e.shown(Shape.Slot.LEGS) == Shape.CLINGERS && e.grown(Shape.Slot.LEGS, 1) > 0.6f && p.horizontalCollision;
        if (clinging && p.zza > 0 && !p.isCrouching()) {
            boolean regrip = p.tickCount % ShapeRules.REGRIP_EVERY == 0;
            p.setDeltaMovement(v.x, regrip ? -0.1 : ShapeRules.CLIMB_SPEED, v.z);
            p.resetFallDistance();
            if (regrip) ShapeFx.grip(p);
            return;
        }
        if (clinging && p.isCrouching() && !p.onGround()) {
            p.setDeltaMovement(v.x, Math.max(v.y, ShapeRules.CLING_SLIDE), v.z);
            p.resetFallDistance();
            return;
        }
        if (!p.onGround() && v.y < 0.05) p.setDeltaMovement(v.x, v.y - ShapeRules.FALL_PULL, v.z);
    }

    private static void tickPuppet(Minecraft mc, Player p, Entry e) {
        if (puppetBroken || e.apex == null) return;
        Facsimile f = e.puppet;
        if (f == null) {
            f = ModEntities.FACSIMILE.get().create(mc.level);
            if (f == null) return;
            f.previewBody(e.apex);
            e.puppet = f;
            f.setPos(p.getX(), p.getY(), p.getZ());
            f.xo = p.xo;
            f.yo = p.yo;
            f.zo = p.zo;
        }
        f.xo = f.getX();
        f.yo = f.getY();
        f.zo = f.getZ();
        f.xOld = f.xo;
        f.yOld = f.yo;
        f.zOld = f.zo;
        f.setPos(p.getX(), p.getY(), p.getZ());
        f.yBodyRotO = f.yBodyRot;
        f.yBodyRot = p.yBodyRot;
        f.yHeadRotO = f.yHeadRot;
        f.yHeadRot = p.yHeadRot;
        f.yRotO = f.getYRot();
        f.setYRot(p.getYRot());
        f.xRotO = f.getXRot();
        f.setXRot(p.getXRot());
        f.setOnGround(p.onGround());
        f.tickCount = p.tickCount;
        f.attackAnim = p.attackAnim;
        f.oAttackAnim = p.oAttackAnim;
        f.swinging = p.swinging;
        f.swingTime = p.swingTime;
        f.hurtTime = p.hurtTime;
        float moved = (float) Mth.length(f.getX() - f.xo, 0, f.getZ() - f.zo);
        f.walkAnimation.update(Math.min(moved * 4, 1), 0.4f);
        // Its feet plant and stride, its hands brace and its blows lean in, as a real one's would (rf137: it used to skate).
        try {
            f.tickPresentation();
        } catch (RuntimeException ex) {
            RelicForge.LOGGER.warn("Couldn't move a metamorph's full body's limbs; drawing players plainly from now on", ex);
            puppetBroken = true;
        }
    }

    // --- drawing ------------------------------------------------------------------------------------------

    /** Hides the vanilla arms a graft replaces; as the full body, draws the puppet instead of the player. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        if (event.isCanceled()) return;
        Player p = event.getEntity();
        Entry e = ENTRIES.get(p.getId());
        if (e == null) return;
        if (e.apex != null && e.puppet != null && !puppetBroken) {
            event.setCanceled(true);
            try {
                PoseStack pose = event.getPoseStack();
                EntityRenderer<? super Facsimile> r = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(e.puppet);
                float yaw = Mth.rotLerp(event.getPartialTick(), p.yRotO, p.getYRot());
                r.render(e.puppet, yaw, event.getPartialTick(), pose, event.getMultiBufferSource(), event.getPackedLight());
            } catch (RuntimeException ex) {
                RelicForge.LOGGER.warn("Couldn't draw a metamorph's full body; drawing players plainly from now on", ex);
                puppetBroken = true;
            }
            return;
        }
        PlayerModel<AbstractClientPlayer> m = event.getRenderer().getModel();
        if (GraftDraw.replacesArms(e)) {
            m.leftArm.visible = false;
            m.rightArm.visible = false;
            m.leftSleeve.visible = false;
            m.rightSleeve.visible = false;
        }
        if (GraftDraw.replacesLegs(e)) {
            m.leftLeg.visible = false;
            m.rightLeg.visible = false;
            m.leftPants.visible = false;
            m.rightPants.visible = false;
        }
    }

    /** Players whose body {@link #onRenderPlayerLean} leaned this frame (their pose is popped in Post). */
    private static final java.util.Set<Integer> LEANED = new java.util.HashSet<>();

    /**
     * The whole body moves with its shapes (rf147): it leans into a sprint and into a heavy blow, banks into turns, and
     * squashes as it lands. Last of all the listeners, so nothing cancels the render after the pose is pushed.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRenderPlayerLean(RenderPlayerEvent.Pre event) {
        Player p = event.getEntity();
        Entry e = ENTRIES.get(p.getId());
        if (e == null || e.apex != null || !e.on()) return;
        float partial = event.getPartialTick();
        ShapeRig r = e.rig;
        float lean = Mth.lerp(partial, r.leanO, r.lean), bank = Mth.lerp(partial, r.bankO, r.bank), squash = Mth.lerp(partial, r.squashO, r.squash);
        if (Math.abs(lean) < 0.05f && Math.abs(bank) < 0.05f && squash < 0.005f) return;
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        LEANED.add(p.getId());
        double yaw = Math.toRadians(Mth.rotLerp(partial, p.yBodyRotO, p.yBodyRot));
        float c = (float) Math.cos(yaw), s = (float) Math.sin(yaw);
        // Forward is (-sin, 0, cos); leaning tips the body about (cos, 0, sin), banking about forward itself.
        pose.mulPose(new org.joml.Quaternionf().rotationAxis((float) Math.toRadians(lean), c, 0, s));
        pose.mulPose(new org.joml.Quaternionf().rotationAxis((float) Math.toRadians(bank), -s, 0, c));
        float k = 0.16f * squash;
        pose.scale(1 + k * 0.5f, 1 - k, 1 + k * 0.5f);
    }

    @SubscribeEvent
    public static void onRenderPlayerPost(RenderPlayerEvent.Post event) {
        if (LEANED.remove(event.getEntity().getId())) event.getPoseStack().popPose();
        PlayerModel<AbstractClientPlayer> m = event.getRenderer().getModel();
        m.leftArm.visible = true;
        m.rightArm.visible = true;
        m.leftLeg.visible = true;
        m.rightLeg.visible = true;
        // (Sleeves follow the skin's own settings, which the renderer sets again before every player.)
    }

    /** Your own grafted arm in first person. */
    @SubscribeEvent
    public static void onRenderArm(RenderArmEvent event) {
        AbstractClientPlayer p = event.getPlayer();
        Entry e = ENTRIES.get(p.getId());
        if (e == null || !GraftDraw.replacesArms(e)) return;
        if (!(Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(p) instanceof PlayerRenderer r)) return;
        event.setCanceled(true);
        PlayerModel<AbstractClientPlayer> m = r.getModel();
        m.attackTime = 0;
        m.crouching = false;
        m.swimAmount = 0;
        m.setupAnim(p, 0, 0, 0, 0, 0);
        boolean left = event.getArm() == HumanoidArm.LEFT;
        (left ? m.leftArm : m.rightArm).xRot = 0;
        float partial = Minecraft.getInstance().getFrameTime();
        GraftDraw.drawArm(event.getPoseStack(), event.getMultiBufferSource(), event.getPackedLight(), m, e, p.tickCount + partial, left,
                p.getAttackAnim(partial));
    }

    @SubscribeEvent
    public static void onRenderHand(RenderHandEvent event) {
        if (ownApex()) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        ENTRIES.clear();
        biomass = 0;
        canApex = false;
    }
}
