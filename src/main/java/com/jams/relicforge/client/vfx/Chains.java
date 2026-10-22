package com.jams.relicforge.client.vfx;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.control.ChainRules;
import com.jams.relicforge.core.visual.ChainShape;
import com.jams.relicforge.network.ChainPacket;
import com.jams.relicforge.network.ChainWrenchPacket;
import com.jams.relicforge.network.ModNetwork;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Physical chains (rf97): real iron links (the vanilla chain texture, lit like an entity) that lance
 * out of the blocks around a creature, hang and sag, rattle when it heaves, snap one by one as it
 * struggles, and fall and pile on the ground or slither back into their blocks. Also holds the local
 * player to their own chains (the server holds everyone else) and turns their swings into wrenches.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class Chains {
    private Chains() {}

    /** A binding not heard of for this long is gone (its creature left view, or a packet was lost). */
    static final int TIMEOUT = 40;
    /** A snapped piece lies this long before it sinks away, and sinks for this long. */
    static final int LIE_TICKS = 60, SINK_TICKS = 20;

    /** ChainService.Style ordinals. */
    static final int CHAINED = 0, GRAPPLE = 1, YANK = 2;

    private static final Map<Integer, Bound> BOUND = new HashMap<>();
    private static final List<Piece> PIECES = new ArrayList<>();

    /** One chain still holding (or just shot out). */
    private static final class Held {
        final Vec3 anchor;
        double length;
        final double start;
        float health;
        ChainShape.Rope rope;

        Held(Vec3 anchor, double length, float health) {
            this.anchor = anchor;
            this.length = this.start = length;
            this.health = health;
        }
    }

    private static final class Bound {
        final int entityId, style;
        final List<Held> links = new ArrayList<>();
        int age, heard;
        float reel, minLength;
        Vec3 lastPos;
        /** The local player let go of their grapple: no longer held, though the chain is still drawn till the server ends it. */
        boolean letGo;
        /** The length of the local player's own grapple last told to the server. */
        float sentLength = -1;

        Bound(int entityId, int style) {
            this.entityId = entityId;
            this.style = style;
        }
    }

    /** A loose length of chain: hanging from its block, lying on the ground, or pulling back in. */
    private static final class Piece {
        ChainShape.Rope rope;
        final Vec3 anchor;
        int age;
        /** Pulls back into its anchor block, a link at a time. */
        final boolean retract;

        /** {@code rope}'s first node is where it's held (when pinned at its start). */
        Piece(ChainShape.Rope rope, boolean retract) {
            this.rope = rope;
            this.anchor = new Vec3(rope.x[0], rope.y[0], rope.z[0]);
            this.retract = retract;
        }
    }

    // --- from the server --------------------------------------------------------------------------

    public static void receive(ChainPacket msg) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        Entity entity = level.getEntity(msg.entityId());
        Bound b = BOUND.get(msg.entityId());
        if (msg.mode() != ChainPacket.UPDATE) {
            if (b != null) end(level, b, entity, msg.mode() == ChainPacket.END_RETRACT);
            BOUND.remove(msg.entityId());
            return;
        }
        if (!(entity instanceof LivingEntity living)) return;
        boolean fresh = b == null;
        if (fresh) {
            b = new Bound(msg.entityId(), msg.style());
            b.age = msg.age();
            BOUND.put(msg.entityId(), b);
            b.lastPos = living.position();
        }
        b.heard = 0;
        b.reel = msg.reel();
        b.minLength = msg.minLength();
        List<ChainPacket.Link> in = msg.links();
        for (int i = 0; i < in.size(); i++) {
            ChainPacket.Link l = in.get(i);
            if (i >= b.links.size()) {
                Held h = new Held(l.anchor(), l.length(), l.health());
                b.links.add(h);
                if (msg.age() < ChainRules.SHOOT_TICKS && b.style != GRAPPLE) burstFrom(level, h.anchor, attach(living, b.style, h.anchor, 1));
                continue;
            }
            Held h = b.links.get(i);
            // The local player's own grapple is reeled and paid out on this machine; take the server's length otherwise.
            if (!(b.style == GRAPPLE && living == mc.player)) h.length = l.length();
            if (h.health > 0 && l.health() <= 0) snap(level, h, living);
            else if (l.health() < h.health && h.rope != null) jolt(h, living, 0.25);
            h.health = l.health();
        }
    }

    /** The binding is over: holding chains snap (and fall) or pull back into their blocks. */
    private static void end(ClientLevel level, Bound b, Entity entity, boolean retract) {
        for (Held h : b.links) {
            if (h.health <= 0 || h.rope == null) continue;
            h.health = 0;
            if (retract) {
                h.rope.pinEnd = false;
                PIECES.add(new Piece(h.rope, true));
            } else if (entity instanceof LivingEntity living) {
                snap(level, h, living);
            } else {
                h.rope.pinEnd = false;
                PIECES.add(new Piece(h.rope, false));
            }
        }
        // Whatever still hung from the creature lets go.
        for (Piece p : PIECES) if (p.rope.pinEnd && !p.retract) p.rope.pinEnd = false;
    }

    /** A chain gives: it parts somewhere along its length, both halves fly apart, and bits of link scatter. */
    private static void snap(ClientLevel level, Held h, LivingEntity living) {
        if (h.rope == null) return;
        ChainShape.Rope r = h.rope;
        int at = (int) Math.round(r.n * (0.3 + Fx.RANDOM.nextFloat() * 0.4));
        ChainShape.Rope[] halves = r.snap(at);
        // The parted ends whip apart.
        Vec3 cut = new Vec3(r.x[at], r.y[at], r.z[at]);
        Vec3 along = attach(living, CHAINED, h.anchor, 1).subtract(h.anchor).normalize();
        halves[0].kick(halves[0].n - 1, -along.x * 0.35, 0.12, -along.z * 0.35);
        halves[1].kick(0, along.x * 0.35, 0.12, along.z * 0.35);
        // The creature's half falls away from it at once: nothing holds it to the body any more.
        halves[1].pinEnd = false;
        PIECES.add(new Piece(halves[0], false));
        PIECES.add(new Piece(halves[1], false));
        BlockState chain = Blocks.CHAIN.defaultBlockState();
        for (int i = 0; i < 3; i++) {
            Vec3 v = new Vec3((Fx.RANDOM.nextFloat() - 0.5) * 0.3, 0.12 + Fx.RANDOM.nextFloat() * 0.18, (Fx.RANDOM.nextFloat() - 0.5) * 0.3);
            Rubble.throwChunk(level, chain, BlockPos.containing(cut), cut, v, 0.09f, 30);
        }
        h.rope = null;
    }

    /** Chains tearing out of the block they bite into: chunks of it thrown out toward the creature. */
    private static void burstFrom(ClientLevel level, Vec3 anchor, Vec3 toward) {
        Vec3 dir = toward.subtract(anchor).normalize();
        BlockPos pos = BlockPos.containing(anchor.subtract(dir.scale(0.05)));
        BlockState state = level.getBlockState(pos);
        if (state.isAir()) return;
        for (int i = 0; i < 4; i++) {
            Vec3 v = dir.scale(0.12 + Fx.RANDOM.nextFloat() * 0.12).add((Fx.RANDOM.nextFloat() - 0.5) * 0.15,
                    0.1 + Fx.RANDOM.nextFloat() * 0.15, (Fx.RANDOM.nextFloat() - 0.5) * 0.15);
            Rubble.throwChunk(level, state, pos, anchor.add(dir.scale(0.1)), v, 0.12f + Fx.RANDOM.nextFloat() * 0.1f, 40);
        }
    }

    /**
     * Where a chain meets the creature: on a loop round its body at the hold height, on the side facing
     * the anchor. {@code pt} is the partial tick (1 for its position this tick).
     */
    static Vec3 attach(LivingEntity e, int style, Vec3 anchor, float pt) {
        Vec3 pos = e.getPosition(pt);
        if (style == GRAPPLE) {
            // In the hand: for your own first-person view, just below and right of the eye; otherwise at the arm.
            Minecraft mc = Minecraft.getInstance();
            if (e == mc.player && mc.options.getCameraType().isFirstPerson()) {
                Vec3 look = e.getViewVector(pt), right = look.cross(new Vec3(0, 1, 0));
                right = right.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : right.normalize();
                return e.getEyePosition(pt).add(look.scale(0.45)).add(right.scale(0.28)).add(0, -0.3, 0);
            }
            Vec3 hand = pos.add(0, e.getBbHeight() * 0.72, 0);
            Vec3 to = anchor.subtract(hand);
            return to.lengthSqr() < 1e-4 ? hand : hand.add(to.normalize().scale(0.35));
        }
        if (style == YANK) return pos.add(0, e.getBbHeight() * 0.5, 0);
        Vec3 c = pos.add(0, e.getBbHeight() * 0.45, 0);
        double r = loopRadius(e);
        Vec3 flat = new Vec3(anchor.x - c.x, 0, anchor.z - c.z);
        if (flat.lengthSqr() < 1e-4) return c;
        return c.add(flat.normalize().scale(r));
    }

    static double loopRadius(LivingEntity e) {
        return e.getBbWidth() * 0.5 + 0.07;
    }

    /** A shove along the chain near the creature: it heaved. */
    private static void jolt(Held h, LivingEntity e, double strength) {
        if (h.rope == null) return;
        Vec3 dir = attach(e, CHAINED, h.anchor, 1).subtract(h.anchor).normalize().scale(strength);
        int i = Math.max(1, h.rope.n - 2);
        h.rope.kick(i, dir.x, dir.y + 0.05, dir.z);
        h.rope.kick(i / 2, (Fx.RANDOM.nextFloat() - 0.5) * strength, strength * 0.5, (Fx.RANDOM.nextFloat() - 0.5) * strength);
    }

    // --- the local player --------------------------------------------------------------------------

    /** True when the local player is held by chains (so their swings wrench at them). */
    public static boolean localChained() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return false;
        Bound b = BOUND.get(mc.player.getId());
        return b != null && b.style == CHAINED;
    }

    @SubscribeEvent
    public static void onAttack(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isAttack() || !localChained()) return;
        Minecraft mc = Minecraft.getInstance();
        Bound b = BOUND.get(mc.player.getId());
        ModNetwork.CHANNEL.sendToServer(ChainWrenchPacket.wrench());
        Held weakest = null;
        for (Held h : b.links) if (h.health > 0 && (weakest == null || h.health < weakest.health)) weakest = h;
        if (weakest != null) jolt(weakest, mc.player, 0.5);
        ScreenFx.shake(0.25f, 4);
    }

    /** The local player kept within their chains' reach of the blocks they bite into (the server does this for everyone else). */
    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !event.player.level().isClientSide()) return;
        Minecraft mc = Minecraft.getInstance();
        if (event.player != mc.player) return;
        Bound b = BOUND.get(mc.player.getId());
        if (b == null || b.age < ChainRules.SHOOT_TICKS || b.letGo) return;
        LivingEntity p = mc.player;
        if (b.style != CHAINED) {
            haul(b, p);
            return;
        }
        Vec3 start = p.position().add(0, p.getBbHeight() * 0.45, 0), at = start;
        for (int pass = 0; pass < 3; pass++) {
            for (Held h : b.links) {
                if (h.health <= 0) continue;
                Vec3 off = at.subtract(h.anchor);
                double d = off.length(), max = h.length + ChainRules.SLACK;
                if (d > max && d > 1e-6) at = h.anchor.add(off.scale(max / d));
            }
        }
        Vec3 moved = at.subtract(start);
        if (moved.lengthSqr() < 1e-8) return;
        p.setPos(p.getX() + moved.x, p.getY() + moved.y, p.getZ() + moved.z);
        Vec3 dir = moved.normalize(), v = p.getDeltaMovement();
        double out = -v.dot(dir);
        if (out > 0) p.setDeltaMovement(v.add(dir.scale(out)));
        p.fallDistance = 0;
    }

    /**
     * The local player on a chain (rf97b). Their own grapple: holding jump climbs it, holding sneak lets it
     * back out, and on a taut chain in the air they swing round the hook like a pendulum, the movement keys
     * pushing along the arc (core ChainRules.swing). Casting the grapple again lets go (cast bindings); the
     * speed they had carries them on. Caught by someone else's hook: hauled in by the same chain.
     */
    private static void haul(Bound b, LivingEntity p) {
        Held h = b.links.isEmpty() ? null : b.links.get(0);
        if (h == null || h.health <= 0) return;
        Minecraft mc = Minecraft.getInstance();
        Vec3 at = p.position().add(0, p.getBbHeight() * 0.45, 0);
        double[] wish = {0, 0, 0};
        if (b.style == GRAPPLE && mc.player != null && mc.player.input != null) {
            var in = mc.player.input;
            h.length = ChainRules.length(h.length, in.jumping, in.shiftKeyDown);
            // A climb from slack takes up the slack first, so jump always does something you can feel.
            double d = at.distanceTo(h.anchor);
            if (in.jumping && !in.shiftKeyDown && h.length > d) h.length = Math.max(ChainRules.GRAPPLE_MIN, d - ChainRules.GRAPPLE_REEL);
            if (Math.abs(h.length - b.sentLength) > 0.2 || (b.age % 10 == 0 && h.length != b.sentLength)) {
                b.sentLength = (float) h.length;
                ModNetwork.CHANNEL.sendToServer(new ChainWrenchPacket(b.sentLength));
            }
            float yaw = mc.player.getYRot() * ((float) Math.PI / 180f);
            double fx = -Math.sin(yaw), fz = Math.cos(yaw); // forward
            double wx = fx * in.forwardImpulse + fz * in.leftImpulse, wz = fz * in.forwardImpulse - fx * in.leftImpulse;
            double wl = Math.sqrt(wx * wx + wz * wz);
            if (wl > 1e-6) wish = new double[]{wx / wl, 0, wz / wl};
        }
        if (b.style == GRAPPLE) {
            Vec3 v = p.getDeltaMovement();
            double[] nv = ChainRules.swing(new double[]{at.x, at.y, at.z}, new double[]{h.anchor.x, h.anchor.y, h.anchor.z}, h.length,
                    new double[]{v.x, v.y, v.z}, wish, !p.onGround());
            p.setDeltaMovement(nv[0], nv[1], nv[2]);
        } else {
            Vec3 to = h.anchor.subtract(at);
            double over = to.length() - h.length;
            if (over <= 0) return;
            Vec3 dir = to.normalize(), v = p.getDeltaMovement();
            double away = -v.dot(dir);
            if (away > 0) v = v.add(dir.scale(away));
            p.setDeltaMovement(v.add(dir.scale(ChainRules.pull(over))));
        }
        p.fallDistance = 0;
    }

    // --- ticking -------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            BOUND.clear();
            PIECES.clear();
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            BOUND.clear();
            PIECES.clear();
            return;
        }
        if (mc.isPaused()) return;
        ChainShape.Solid solid = (x, y, z) -> {
            BlockPos pos = BlockPos.containing(x, y, z);
            BlockState s = level.getBlockState(pos);
            return !s.isAir() && !s.getCollisionShape(level, pos).isEmpty()
                    && y - pos.getY() < s.getCollisionShape(level, pos).max(net.minecraft.core.Direction.Axis.Y);
        };
        Iterator<Bound> it = BOUND.values().iterator();
        while (it.hasNext()) {
            Bound b = it.next();
            Entity entity = level.getEntity(b.entityId);
            if (++b.heard > TIMEOUT || !(entity instanceof LivingEntity living) || !entity.isAlive()) {
                end(level, b, entity, true);
                it.remove();
                continue;
            }
            b.age++;
            Vec3 pos = living.position();
            double moved = b.lastPos == null ? 0 : pos.distanceTo(b.lastPos);
            b.lastPos = pos;
            for (Held h : b.links) {
                if (h.health <= 0) continue;
                boolean local = living == mc.player && b.style == GRAPPLE;
                if (b.reel > 0 && !local && b.age >= ChainRules.SHOOT_TICKS) h.length = Math.max(b.minLength, h.length - b.reel);
                Vec3 end = attach(living, b.style, h.anchor, 1);
                // The point in the block a little behind the face, so the chain looks driven in.
                Vec3 into = h.anchor.add(h.anchor.subtract(end).normalize().scale(0.12));
                double[] a = {into.x, into.y, into.z};
                double want = h.length * ChainShape.SAG + 0.12;
                if (h.rope == null) h.rope = new ChainShape.Rope(a, a, want);
                else if (Math.abs(h.rope.length() - want) > ChainShape.LINK) h.rope = h.rope.resized(want); // reeled in or paid out
                double shot = ChainShape.shoot(b.age, ChainRules.SHOOT_TICKS);
                if (shot < 1) {
                    // Lancing out: laid straight along the flight of the tip. Chains fly from their block to the
                    // creature; a grapple's hook flies from the hand to the block it will bite.
                    Vec3 from = b.style == GRAPPLE ? end : into, to = b.style == GRAPPLE ? into : end;
                    Vec3 tip = from.lerp(to, shot);
                    for (int i = 0; i < h.rope.n; i++) {
                        double t = i / (double) (h.rope.n - 1);
                        Vec3 p = b.style == GRAPPLE ? tip.lerp(end, t) : into.lerp(tip, t);
                        h.rope.place(i, p.x, p.y, p.z);
                    }
                    if (b.style == GRAPPLE && b.age + 1 >= ChainRules.SHOOT_TICKS) burstFrom(level, h.anchor, end);
                    continue;
                }
                h.rope.step(a, new double[]{end.x, end.y, end.z}, solid);
                if (moved > 0.03) jolt(h, living, Math.min(0.2, moved * 0.6));
                // Now and then it heaves against its chains, harder as one gives.
                if (b.style == CHAINED && Fx.RANDOM.nextInt(14) == 0) jolt(h, living, 0.08 + 0.2 * (1 - h.health));
            }
        }
        Iterator<Piece> pit = PIECES.iterator();
        while (pit.hasNext()) {
            Piece p = pit.next();
            p.age++;
            double[] a = {p.anchor.x, p.anchor.y, p.anchor.z};
            if (p.retract) {
                // A link at a time back into the block.
                if (p.age % 2 == 0) {
                    if (p.rope.n <= 2) {
                        pit.remove();
                        continue;
                    }
                    p.rope = p.rope.head(p.rope.n - 1);
                }
                p.rope.step(a, null, solid);
                continue;
            }
            p.rope.step(p.rope.pinStart ? a : null, null, solid);
            if (p.age > LIE_TICKS) {
                if (p.rope.pinStart) {
                    // Hanging from its block: pulls back in.
                    p.rope.pinEnd = false;
                    if (p.age % 2 == 0) {
                        if (p.rope.n <= 2) {
                            pit.remove();
                            continue;
                        }
                        p.rope = p.rope.head(p.rope.n - 1);
                    }
                } else {
                    p.rope.shift(0, -0.012, 0);
                    if (p.age > LIE_TICKS + SINK_TICKS) pit.remove();
                }
            }
        }
    }

    // --- drawing ---------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || (BOUND.isEmpty() && PIECES.isEmpty())) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        float pt = event.getPartialTick();
        Vec3 cam = event.getCamera().getPosition();
        PoseStack.Pose last = event.getPoseStack().last();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        VertexConsumer vc = buffers.getBuffer(Sheets.cutoutBlockSheet());
        TextureAtlasSprite sprite = mc.getBlockRenderer().getBlockModelShaper().getParticleIcon(Blocks.CHAIN.defaultBlockState());
        boolean firstPerson = mc.options.getCameraType().isFirstPerson();
        for (Bound b : BOUND.values()) {
            Entity entity = level.getEntity(b.entityId);
            if (!(entity instanceof LivingEntity living)) continue;
            for (Held h : b.links) if (h.health > 0 && h.rope != null) rope(vc, last, level, cam, sprite, h.rope, pt);
            boolean self = entity == mc.player && firstPerson;
            if (b.style == CHAINED && !self) loop(vc, last, level, cam, sprite, living, pt);
        }
        for (Piece p : PIECES) rope(vc, last, level, cam, sprite, p.rope, pt);
        buffers.endBatch(Sheets.cutoutBlockSheet());
    }

    /** The loop of links round the creature's body that the chains hang from. */
    private static void loop(VertexConsumer vc, PoseStack.Pose pose, ClientLevel level, Vec3 cam, TextureAtlasSprite sprite,
                             LivingEntity e, float pt) {
        Vec3 c = e.getPosition(pt).add(0, e.getBbHeight() * 0.45, 0);
        double r = loopRadius(e);
        int links = Math.max(6, (int) Math.ceil(Math.PI * 2 * r / ChainShape.LINK));
        double[][] ring = ChainShape.loop(c.x, c.y, c.z, r, links, e.tickCount * 0.0);
        int light = LevelRenderer.getLightColor(level, BlockPos.containing(c));
        for (int i = 0; i < links; i++) {
            double[] a = ring[i], b2 = ring[(i + 1) % links];
            link(vc, pose, cam, sprite, new Vec3(a[0], a[1], a[2]), new Vec3(b2[0], b2[1], b2[2]), (i & 1) == 0, light);
        }
    }

    private static void rope(VertexConsumer vc, PoseStack.Pose pose, ClientLevel level, Vec3 cam, TextureAtlasSprite sprite,
                             ChainShape.Rope r, float pt) {
        Vec3 prev = null;
        for (int i = 0; i < r.n; i++) {
            Vec3 p = new Vec3(r.px[i] + (r.x[i] - r.px[i]) * pt, r.py[i] + (r.y[i] - r.py[i]) * pt, r.pz[i] + (r.z[i] - r.pz[i]) * pt);
            if (prev != null) {
                int light = LevelRenderer.getLightColor(level, BlockPos.containing(prev.lerp(p, 0.5)));
                link(vc, pose, cam, sprite, prev, p, (i & 1) == 0, light);
            }
            prev = p;
        }
    }

    /**
     * One link from a to b: the chain texture's two strips on two crossed planes along the link (the
     * way vanilla's chain block is built), both sides drawn, lit where it hangs. {@code even} picks
     * which half of the strip, so the links run on from one to the next.
     */
    static void link(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, TextureAtlasSprite sprite, Vec3 a, Vec3 b, boolean even, int light) {
        Vec3 d = b.subtract(a);
        double len = d.length();
        if (len < 1e-4) return;
        Vec3 axis = d.scale(1 / len);
        Vec3 ref = Math.abs(axis.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 s1 = axis.cross(ref).normalize(), s2 = axis.cross(s1).normalize();
        float half = (float) (ChainShape.WIDTH / 2);
        float v0 = sprite.getV(even ? 0 : 8), v1 = sprite.getV(even ? 8 : 16);
        plane(vc, pose, cam, a, b, s1, s2, half, sprite.getU(0), sprite.getU(3), v0, v1, light);
        plane(vc, pose, cam, a, b, s2, s1, half, sprite.getU(3), sprite.getU(6), v0, v1, light);
    }

    private static void plane(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, Vec3 a, Vec3 b, Vec3 side, Vec3 normal, float half,
                              float u0, float u1, float v0, float v1, int light) {
        Matrix4f m = pose.pose();
        Matrix3f nm = pose.normal();
        Vec3 sa = side.scale(half);
        Vec3[] q = {a.subtract(sa), a.add(sa), b.add(sa), b.subtract(sa)};
        float[] us = {u0, u1, u1, u0}, vs = {v0, v0, v1, v1};
        Vector3f n = new Vector3f((float) normal.x, (float) normal.y, (float) normal.z);
        for (int k = 0; k < 4; k++) vertex(vc, m, nm, cam, q[k], us[k], vs[k], light, n);
        n.negate();
        for (int k = 3; k >= 0; k--) vertex(vc, m, nm, cam, q[k], us[k], vs[k], light, n);
    }

    private static void vertex(VertexConsumer vc, Matrix4f m, Matrix3f nm, Vec3 cam, Vec3 p, float u, float v, int light, Vector3f n) {
        vc.vertex(m, (float) (p.x - cam.x), (float) (p.y - cam.y), (float) (p.z - cam.z)).color(255, 255, 255, 255).uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(nm, n.x, n.y, n.z).endVertex();
    }
}
