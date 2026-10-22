package com.jams.relicforge.client.vfx;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.block.RelicSpikeBlock;
import com.jams.relicforge.cast.ElementStyle;
import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.core.conjure.OrbitSpec;
import com.jams.relicforge.core.visual.ConjureMotion;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.registry.ModItems;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.RenderTypeHelper;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Orbiting constructs drawn as real objects (rf89, {@link OrbitSpec}): conjured blades lying flat with
 * their edges out, spears chasing each other point first, tumbling boulders of the element's masonry,
 * or a swarm of its crystal. The server sends the ring's state each pulse ({@code ORBIT}); positions come
 * from game time, so they match where the server hits. The ring tears up out of the ground when it
 * forms, scrapes chips off any block a construct grinds through, sheds its constructs with their momentum
 * when it ends, and a hurled construct flies, then lodges in a wall, crumbles, or shatters.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class OrbitRender {
    private OrbitRender() {}

    private static final RandomSource RANDOM = RandomSource.create();
    /** Without a pulse for this long, the ring is gone (out of range, relic moved, caster died). */
    private static final int EXPIRE_TICKS = 25;
    /** A hurled blade or spear stays stuck where it landed this long. */
    private static final int LODGE_TICKS = 40;

    private static final Map<Integer, Ring> RINGS = new HashMap<>();
    private static final List<Flight> FLIGHTS = new ArrayList<>();
    private static final List<Flight> LODGED = new ArrayList<>();
    private static final Map<String, float[]> BOUNDS = new HashMap<>();

    private static final class Ring {
        final int entity;
        final Fx f;
        final OrbitSpec spec;
        final int form;
        long born, lastSeen;
        float radius;
        int mask;
        final long[] hiddenUntil;

        Ring(int entity, Fx f, int form, long born) {
            this.entity = entity;
            this.f = f;
            this.form = form;
            this.spec = OrbitSpec.of(OrbitSpec.FORMS.get(form), f.rarity);
            this.born = born;
            this.hiddenUntil = new long[spec.count()];
        }

        boolean shows(int i, long now) {
            return (mask & (1 << i)) == 0 && hiddenUntil[i] <= now;
        }
    }

    /** A hurled construct in the air, or (once it lands in a block) lodged there. */
    private record Flight(Fx f, int form, Vec3 from, Vec3 to, long start, int ticks, boolean onBlock, int construct) {
        Vec3 dir() {
            Vec3 d = to.subtract(from);
            return d.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : d.normalize();
        }
    }

    // --- packets -------------------------------------------------------------------------------

    static void state(Fx f, Vec3 feet, Vec3 b, float radius) {
        long now = f.level.getGameTime();
        int id = (int) Math.round(b.x), code = (int) Math.round(b.z);
        int form = Math.min(OrbitSpec.FORMS.size() - 1, code & 15);
        boolean fresh = code >= 16;
        Ring r = RINGS.get(id);
        if (r == null || fresh || r.f.seed != f.seed || r.form != form) {
            // Joining a ring already up (walked into range): it's whole, no assembly.
            r = new Ring(id, f, form, fresh ? now : now - OrbitSpec.ASSEMBLE_TICKS);
            RINGS.put(id, r);
            if (fresh) assemble(r);
        }
        r.radius = radius;
        r.mask = (int) Math.round(b.y);
        r.lastSeen = now;
    }

    static void hit(Fx f, Vec3 at, Vec3 motion, int code) {
        int form = code & 7;
        boolean swat = (code & 8) != 0;
        String id = OrbitSpec.FORMS.get(Math.min(3, form));
        boolean physical = ClientConfig.physicalVfx();
        switch (id) {
            case OrbitSpec.BOULDERS -> {
                BlockState stone = block(f, true);
                if (physical) {
                    for (int i = 0; i < 3; i++) {
                        Rubble.throwChunk(f.level, stone, BlockPos.containing(at), at.add(jitter(0.3), jitter(0.3), jitter(0.3)),
                                motion.scale(0.15).add(jitter(0.08), 0.12 + RANDOM.nextDouble() * 0.1, jitter(0.08)),
                                0.1f + RANDOM.nextFloat() * 0.1f, 30 + RANDOM.nextInt(30));
                    }
                }
                blockDust(f.level, stone, at, 6);
                sound(f.level, at, swat ? SoundEvents.SHIELD_BLOCK : stone.getSoundType().getHitSound(), 0.9f, swat ? 0.8f : 0.6f);
                if (!swat) sound(f.level, at, SoundEvents.PLAYER_ATTACK_KNOCKBACK, 0.7f, 0.7f);
            }
            case OrbitSpec.SHARDS -> {
                int rgb = ElementStyle.of(f.look().id()).color();
                if (physical) {
                    for (int i = 0; i < 2; i++) {
                        Rubble.throwShard(at, motion.scale(0.2).add(jitter(0.1), 0.1 + RANDOM.nextDouble() * 0.1, jitter(0.1)),
                                0.06f + RANDOM.nextFloat() * 0.06f, rgb);
                    }
                }
                sound(f.level, at, SoundEvents.AMETHYST_BLOCK_HIT, 0.6f, 1.3f + RANDOM.nextFloat() * 0.4f);
            }
            default -> {
                // Steel on flesh: a spray of sparks along the cut, and the element bleeding off the edge.
                for (int i = 0; i < 5; i++) {
                    Vec3 v = motion.scale(0.3).add(jitter(0.15), RANDOM.nextDouble() * 0.15, jitter(0.15));
                    f.level.addParticle(ParticleTypes.CRIT, at.x, at.y, at.z, v.x, v.y, v.z);
                }
                f.body(f.look(), 0.6f, 8).setMotion(motion.scale(0.06)).spawn(f.level, at.x, at.y, at.z);
                boolean spear = id.equals(OrbitSpec.SPEARS);
                sound(f.level, at, spear ? SoundEvents.TRIDENT_HIT : SoundEvents.PLAYER_ATTACK_SWEEP, 0.6f, spear ? 1.2f : 1.5f);
            }
        }
    }

    static void loose(Fx f, Vec3 from, Vec3 to, int ticks, int code) {
        long now = f.level.getGameTime();
        int form = Math.min(3, code & 7), construct = code >> 4;
        boolean onBlock = (code & 8) != 0;
        for (Ring r : RINGS.values()) {
            if (r.f.seed == f.seed && construct < r.hiddenUntil.length) r.hiddenUntil[construct] = now + ticks + OrbitSpec.REGROW_TICKS;
        }
        FLIGHTS.add(new Flight(f, form, from, to, now, Math.max(1, ticks), onBlock, construct));
        boolean block = form >= 2;
        sound(f.level, from, block ? SoundEvents.ENDER_DRAGON_FLAP : SoundEvents.TRIDENT_THROW, 0.7f, block ? 1.5f : 1.1f);
    }

    static void end(Fx f, Vec3 feet, Vec3 b) {
        Ring r = RINGS.remove((int) Math.round(b.x));
        if (r != null) shed(r);
    }

    // --- tick: scraping, expiry, landings ---------------------------------------------------------

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            clear();
            return;
        }
        long now = level.getGameTime();
        Iterator<Ring> it = RINGS.values().iterator();
        while (it.hasNext()) {
            Ring r = it.next();
            Entity e = level.getEntity(r.entity);
            if (e == null || now - r.lastSeen > EXPIRE_TICKS) {
                it.remove();
                if (e != null) shed(r);
                continue;
            }
            if (ClientConfig.physicalVfx() && now % 2 == 0 && now >= r.born + OrbitSpec.ASSEMBLE_TICKS) scrape(r, e, now);
        }
        Iterator<Flight> fl = FLIGHTS.iterator();
        while (fl.hasNext()) {
            Flight f = fl.next();
            if (now < f.start() + f.ticks()) continue;
            fl.remove();
            land(f, now);
        }
        LODGED.removeIf(f -> {
            if (now < f.start() + LODGE_TICKS) return false;
            Vec3 at = f.to().subtract(f.dir().scale(0.4));
            f.f().body(f.f().look(), 0.7f, 12).setMotion(0, 0.02, 0).spawn(level, at.x, at.y, at.z);
            sound(level, at, SoundEvents.AMETHYST_BLOCK_BREAK, 0.4f, 1.6f);
            return true;
        });
    }

    /** A construct grinding through a block (a wall you walk past, the ground on a slope) throws chips of it. */
    private static void scrape(Ring r, Entity e, long now) {
        ClientLevel level = r.f.level;
        for (int i = 0; i < r.spec.count(); i++) {
            if (!r.shows(i, now)) continue;
            Vec3 p = position(r, e.position(), i, now, now - r.born);
            BlockPos bp = BlockPos.containing(p);
            BlockState state = level.getBlockState(bp);
            if (state.isAir() || state.getCollisionShape(level, bp).isEmpty() || state.getBlock() instanceof RelicSpikeBlock) continue;
            double a = r.spec.angle(i, now);
            Vec3 along = new Vec3(-Math.sin(a), 0, Math.cos(a));
            Rubble.throwChunk(level, state, bp, p.subtract(along.scale(0.2)),
                    along.scale(-0.12).add(jitter(0.06), 0.15 + RANDOM.nextDouble() * 0.1, jitter(0.06)),
                    0.07f + RANDOM.nextFloat() * 0.08f, 30 + RANDOM.nextInt(30));
            blockDust(level, state, p, 2);
            if (now % 6 == 0) sound(level, p, state.getSoundType().getHitSound(), 0.5f, 0.7f);
        }
    }

    /** The ring tearing up out of the ground (blocks) or condensing out of the element (weapons). */
    private static void assemble(Ring r) {
        Entity e = r.f.level.getEntity(r.entity);
        if (e == null) return;
        ClientLevel level = r.f.level;
        boolean block = r.form >= 2;
        for (int i = 0; i < r.spec.count(); i++) {
            Vec3 p = position(r, e.position(), i, r.born + OrbitSpec.ASSEMBLE_TICKS, OrbitSpec.ASSEMBLE_TICKS);
            if (!block) {
                for (int k = 0; k < 4; k++) {
                    Vec3 from = p.add(jitter(1.2), jitter(1.2), jitter(1.2));
                    r.f.body(r.f.look(k), 0.7f, 8).setMotion(p.subtract(from).scale(0.12)).spawn(level, from.x, from.y, from.z);
                }
                continue;
            }
            BlockPos ground = surface(level, BlockPos.containing(p.x, e.getY() - 0.5, p.z));
            if (ground == null || !ClientConfig.physicalVfx()) continue;
            BlockState state = level.getBlockState(ground);
            Vec3 foot = Vec3.atBottomCenterOf(ground.above());
            for (int k = 0; k < 3; k++) {
                double ang = RANDOM.nextDouble() * Math.PI * 2;
                Rubble.throwChunk(level, state, ground, foot.add(Math.cos(ang) * 0.4, 0.1, Math.sin(ang) * 0.4),
                        new Vec3(Math.cos(ang) * 0.1, 0.22 + RANDOM.nextDouble() * 0.15, Math.sin(ang) * 0.1),
                        0.1f + RANDOM.nextFloat() * 0.12f, 40 + RANDOM.nextInt(40));
            }
            Heave.start(level, foot, 1.2f, 0.25f);
            if (i == 0) sound(level, foot, state.getSoundType().getBreakSound(), 0.8f, 0.6f);
        }
        if (!block) sound(level, e.position(), SoundEvents.TRIDENT_RETURN, 0.8f, 1.3f);
    }

    /** The ring ending: blocks fall and break with the speed they had, crystal shatters, weapons fade out. */
    private static void shed(Ring r) {
        ClientLevel level = r.f.level;
        Entity e = level.getEntity(r.entity);
        if (e == null) return;
        long now = level.getGameTime();
        boolean physical = ClientConfig.physicalVfx();
        for (int i = 0; i < r.spec.count(); i++) {
            if (!r.shows(i, now)) continue;
            Vec3 p = position(r, e.position(), i, now, now - r.born);
            double a = r.spec.angle(i, now);
            Vec3 along = new Vec3(-Math.sin(a), 0, Math.cos(a)).scale(r.spec.speed() * r.radius);
            switch (r.form) {
                case 2 -> {
                    BlockState stone = block(r.f, true);
                    if (physical) {
                        for (int k = 0; k < 4; k++) {
                            Rubble.throwChunk(level, stone, BlockPos.containing(p), p.add(jitter(0.25), jitter(0.25), jitter(0.25)),
                                    along.add(jitter(0.05), RANDOM.nextDouble() * 0.08, jitter(0.05)), 0.16f + RANDOM.nextFloat() * 0.14f,
                                    50 + RANDOM.nextInt(50));
                        }
                    }
                    blockDust(level, stone, p, 8);
                    sound(level, p, stone.getSoundType().getBreakSound(), 0.8f, 0.7f);
                }
                case 3 -> {
                    int rgb = ElementStyle.of(r.f.look().id()).color();
                    if (physical) {
                        for (int k = 0; k < 3; k++) {
                            Rubble.throwShard(p, along.add(jitter(0.08), 0.05 + RANDOM.nextDouble() * 0.1, jitter(0.08)),
                                    0.07f + RANDOM.nextFloat() * 0.07f, rgb);
                        }
                    }
                    if (i % 2 == 0) sound(level, p, SoundEvents.AMETHYST_CLUSTER_BREAK, 0.6f, 1.3f);
                }
                default -> {
                    for (int k = 0; k < 3; k++) {
                        r.f.body(r.f.look(k), 0.7f, 12).setMotion(along.scale(0.4).add(jitter(0.02), 0.02, jitter(0.02)))
                                .spawn(level, p.x, p.y, p.z);
                    }
                    if (i == 0) sound(level, p, SoundEvents.AMETHYST_BLOCK_RESONATE, 0.7f, 1.6f);
                }
            }
        }
    }

    /** A hurled construct arriving. */
    private static void land(Flight f, long now) {
        ClientLevel level = f.f().level;
        Vec3 at = f.to(), dir = f.dir();
        boolean physical = ClientConfig.physicalVfx();
        BlockPos struck = BlockPos.containing(at.add(dir.scale(0.2)));
        BlockState wall = level.getBlockState(struck);
        if (f.onBlock() && physical && !wall.isAir()) {
            for (int k = 0; k < 3; k++) {
                Rubble.throwChunk(level, wall, struck, at.subtract(dir.scale(0.1)),
                        dir.scale(-0.15).add(jitter(0.08), 0.15 + RANDOM.nextDouble() * 0.1, jitter(0.08)),
                        0.08f + RANDOM.nextFloat() * 0.1f, 40 + RANDOM.nextInt(40));
            }
            blockDust(level, wall, at, 6);
        }
        switch (f.form()) {
            case 2 -> {
                BlockState stone = block(f.f(), true);
                if (physical) {
                    for (int k = 0; k < ConjureMotion.CRUMBLE_CHUNKS; k++) {
                        Rubble.throwChunk(level, stone, struck, at.add(jitter(0.3), jitter(0.3), jitter(0.3)),
                                dir.scale(0.1).add(jitter(0.1), 0.1 + RANDOM.nextDouble() * 0.15, jitter(0.1)),
                                0.16f + RANDOM.nextFloat() * 0.16f, 50 + RANDOM.nextInt(60));
                    }
                    if (f.onBlock()) Heave.start(level, at, 1.8f, 0.3f);
                }
                blockDust(level, stone, at, 10);
                sound(level, at, stone.getSoundType().getBreakSound(), 1.0f, 0.6f);
                sound(level, at, SoundEvents.GENERIC_EXPLODE, 0.35f, 1.6f);
            }
            case 3 -> {
                int rgb = ElementStyle.of(f.f().look().id()).color();
                if (physical) {
                    for (int k = 0; k < ConjureMotion.SHATTER_SHARDS; k++) {
                        Vec3 out = new Vec3(jitter(1), jitter(1), jitter(1)).normalize();
                        Rubble.throwShard(at.add(out.scale(0.2)), out.scale(0.14).add(0, 0.1, 0), 0.06f + RANDOM.nextFloat() * 0.08f, rgb);
                    }
                }
                sound(level, at, SoundEvents.AMETHYST_CLUSTER_BREAK, 0.9f, 1.1f);
            }
            default -> {
                if (f.onBlock()) {
                    // It sticks where it struck, quivering, and fades a couple of seconds later.
                    LODGED.add(new Flight(f.f(), f.form(), f.from(), f.to(), now, 0, true, f.construct()));
                    sound(level, at, SoundEvents.TRIDENT_HIT_GROUND, 1.0f, 1.0f);
                } else {
                    for (int k = 0; k < 8; k++) {
                        Vec3 v = dir.scale(0.3).add(jitter(0.2), RANDOM.nextDouble() * 0.2, jitter(0.2));
                        level.addParticle(ParticleTypes.CRIT, at.x, at.y, at.z, v.x, v.y, v.z);
                    }
                    f.f().body(f.f().look(), 0.9f, 10).setMotion(dir.scale(0.05)).spawn(level, at.x, at.y, at.z);
                    sound(level, at, SoundEvents.TRIDENT_HIT, 1.0f, 1.0f);
                }
            }
        }
    }

    // --- render --------------------------------------------------------------------------------

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        if (RINGS.isEmpty() && FLIGHTS.isEmpty() && LODGED.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        float partial = event.getPartialTick();
        long tick = level.getGameTime();
        double now = tick + partial;
        Vec3 cam = event.getCamera().getPosition();
        PoseStack stack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        Set<RenderType> used = new HashSet<>();
        for (Ring r : RINGS.values()) {
            Entity e = level.getEntity(r.entity);
            if (e == null) continue;
            Vec3 base = e.getPosition(partial);
            double age = now - r.born;
            for (int i = 0; i < r.spec.count(); i++) {
                if (!r.shows(i, tick)) continue;
                Vec3 p = position(r, base, i, now, age);
                drawConstruct(stack, buffers, used, level, cam, r.f, r.form, p, r.spec.angle(i, now), now + i * 13, i,
                        (float) Math.min(1, Math.max(0.05, age / OrbitSpec.ASSEMBLE_TICKS)));
            }
        }
        for (Flight f : FLIGHTS) {
            double t = Math.min(1, (now - f.start()) / f.ticks());
            Vec3 p = f.from().lerp(f.to(), t);
            if (f.form() == 2) p = p.add(0, 0.6 * 4 * t * (1 - t), 0); // a heavy stone lobs
            drawThrown(stack, buffers, used, level, cam, f, p, now, false);
        }
        for (Flight f : LODGED) drawThrown(stack, buffers, used, level, cam, f, f.to().subtract(f.dir().scale(0.35)), now, true);
        for (RenderType type : used) buffers.endBatch(type);
    }

    /** Where construct {@code i} is: on the ring, or (while it forms) rising to it from the ground. */
    private static Vec3 position(Ring r, Vec3 base, int i, double time, double age) {
        double a = r.spec.angle(i, time);
        double radius = r.radius, y = r.spec.height() + r.spec.bob(i, time);
        if (age < OrbitSpec.ASSEMBLE_TICKS && r.form >= 2) {
            float p = ConjureMotion.progress((float) (age * ConjureMotion.ARRIVE_TICKS / OrbitSpec.ASSEMBLE_TICKS));
            y = -0.6 + (y + 0.6) * p;
            radius *= 0.6 + 0.4 * p;
        }
        return base.add(Math.cos(a) * radius, y, Math.sin(a) * radius);
    }

    private static void drawConstruct(PoseStack stack, MultiBufferSource buffers, Set<RenderType> used, ClientLevel level, Vec3 cam,
                                      Fx f, int form, Vec3 p, double angle, double time, int i, float grow) {
        stack.pushPose();
        stack.translate(p.x - cam.x, p.y - cam.y, p.z - cam.z);
        stack.mulPose(Axis.YP.rotation((float) -angle));
        int light = LevelRenderer.getLightColor(level, BlockPos.containing(p));
        switch (form) {
            case 1 -> {
                // Point first along the orbit, turning slowly about its shaft.
                stack.mulPose(Axis.XP.rotationDegrees(90));
                stack.mulPose(Axis.YP.rotation((float) (time * 0.15)));
                drawItem(stack, buffers, used, f, "spear", 0.6f * grow, light);
            }
            case 2 -> {
                stack.mulPose(Axis.ZP.rotation((float) (time * 0.12 + i)));
                stack.mulPose(Axis.XP.rotation((float) (time * 0.07)));
                drawBlock(stack, buffers, used, level, block(f, true), p, 0.62f, 0.62f, light);
            }
            case 3 -> {
                stack.mulPose(Axis.ZP.rotation((float) (time * 0.3 + i)));
                stack.mulPose(Axis.XP.rotation((float) (time * 0.21 + i * 0.7)));
                drawBlock(stack, buffers, used, level, block(f, false), p, 0.22f, 0.42f, light);
            }
            default -> {
                // Flat, edge out: a spoke of a spinning saw, tipped a little so its face catches the light.
                stack.mulPose(Axis.XP.rotationDegrees(75));
                stack.mulPose(Axis.ZP.rotationDegrees(-90));
                drawItem(stack, buffers, used, f, "blade", 0.8f * grow, light);
            }
        }
        stack.popPose();
    }

    private static void drawThrown(PoseStack stack, MultiBufferSource buffers, Set<RenderType> used, ClientLevel level, Vec3 cam,
                                   Flight f, Vec3 p, double now, boolean lodged) {
        Vec3 d = f.dir();
        stack.pushPose();
        stack.translate(p.x - cam.x, p.y - cam.y, p.z - cam.z);
        int light = LevelRenderer.getLightColor(level, BlockPos.containing(p));
        double spin = (now - f.start()) * 0.6;
        // Turn so local +z runs along the flight.
        stack.mulPose(Axis.YP.rotation((float) Math.atan2(d.x, d.z)));
        stack.mulPose(Axis.XP.rotation((float) -Math.asin(Math.max(-1, Math.min(1, d.y)))));
        switch (f.form()) {
            case 2 -> {
                stack.mulPose(Axis.XP.rotation((float) spin * 0.5f));
                drawBlock(stack, buffers, used, level, block(f.f(), true), p, 0.62f, 0.62f, light);
            }
            case 3 -> {
                stack.mulPose(Axis.XP.rotation((float) spin));
                drawBlock(stack, buffers, used, level, block(f.f(), false), p, 0.22f, 0.42f, light);
            }
            default -> {
                // Point first along the flight; a lodged one quivers.
                stack.mulPose(Axis.XP.rotationDegrees(90));
                if (lodged) {
                    double age = now - f.start();
                    stack.mulPose(Axis.ZP.rotationDegrees((float) (Math.sin(age * 2.2) * 6 * Math.max(0, 1 - age / 14))));
                } else if (f.form() == 0) {
                    stack.mulPose(Axis.ZP.rotation((float) spin));
                }
                drawItem(stack, buffers, used, f.f(), f.form() == 1 ? "spear" : "blade", f.form() == 1 ? 0.6f : 0.8f, light);
            }
        }
        stack.popPose();
    }

    /** A block model centred on the pose (scaled {@code w} wide and {@code h} tall), in the level's light. */
    private static void drawBlock(PoseStack stack, MultiBufferSource buffers, Set<RenderType> used, ClientLevel level, BlockState state,
                                  Vec3 at, float w, float h, int light) {
        BlockRenderDispatcher blocks = Minecraft.getInstance().getBlockRenderer();
        BakedModel model = blocks.getBlockModel(state);
        stack.pushPose();
        stack.scale(w, h, w);
        stack.translate(-0.5, -0.5, -0.5);
        RandomSource random = RandomSource.create(42);
        for (RenderType chunkType : model.getRenderTypes(state, random, ModelData.EMPTY)) {
            RenderType type = RenderTypeHelper.getEntityRenderType(chunkType, false);
            used.add(type);
            VertexConsumer vc = buffers.getBuffer(type);
            for (Direction dir : DIRECTIONS) {
                random.setSeed(42);
                for (BakedQuad q : model.getQuads(state, dir, random, ModelData.EMPTY, chunkType)) {
                    vc.putBulkData(stack.last(), q, 1f, 1f, 1f, 1f, light, OverlayTexture.NO_OVERLAY, false);
                }
            }
        }
        stack.popPose();
    }

    private static final Direction[] DIRECTIONS = {Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST, null};

    /**
     * A conjured weapon's item model, its length along the pose's +y and centred on it, the glowing parts
     * tinted the relic's colour (and full-bright from the model's own light).
     */
    private static void drawItem(PoseStack stack, MultiBufferSource buffers, Set<RenderType> used, Fx f, String form, float scale, int light) {
        var item = ModItems.conjured(form);
        if (item == null) return;
        Minecraft mc = Minecraft.getInstance();
        BakedModel model = mc.getItemRenderer().getModel(new ItemStack(item), f.level, null, 0);
        float[] b = BOUNDS.computeIfAbsent(form, k -> bounds(model));
        int rgb = f.primary();
        float r = (rgb >> 16 & 255) / 255f, g = (rgb >> 8 & 255) / 255f, bl = (rgb & 255) / 255f;
        stack.pushPose();
        stack.scale(scale, scale, scale);
        stack.translate(-b[0], -b[1], -b[2]);
        RenderType type = Sheets.translucentCullBlockSheet();
        used.add(type);
        VertexConsumer vc = buffers.getBuffer(type);
        RandomSource random = RandomSource.create(42);
        for (Direction dir : DIRECTIONS) {
            random.setSeed(42);
            for (BakedQuad q : model.getQuads(null, dir, random)) {
                boolean tinted = q.isTinted() && q.getTintIndex() == 1;
                vc.putBulkData(stack.last(), q, tinted ? r : 1f, tinted ? g : 1f, tinted ? bl : 1f, 1f, light, OverlayTexture.NO_OVERLAY, false);
            }
        }
        stack.popPose();
    }

    /** The centre of a model's quads, so it turns about its middle. */
    private static float[] bounds(BakedModel model) {
        float[] min = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE}, max = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        RandomSource random = RandomSource.create(42);
        boolean any = false;
        for (Direction dir : DIRECTIONS) {
            for (BakedQuad q : model.getQuads(null, dir, random)) {
                int[] v = q.getVertices();
                int stride = v.length / 4;
                for (int k = 0; k < 4; k++) {
                    for (int c = 0; c < 3; c++) {
                        float x = Float.intBitsToFloat(v[k * stride + c]);
                        min[c] = Math.min(min[c], x);
                        max[c] = Math.max(max[c], x);
                    }
                    any = true;
                }
            }
        }
        if (!any) return new float[]{0.5f, 0.5f, 0.5f};
        return new float[]{(min[0] + max[0]) / 2, (min[1] + max[1]) / 2, (min[2] + max[2]) / 2};
    }

    // --- helpers -------------------------------------------------------------------------------

    /** The element's own conjured material (rf82): masonry for boulders, crystal for shards. */
    private static BlockState block(Fx f, boolean masonry) {
        var block = masonry ? ModBlocks.RELIC_RAMPART.get() : ModBlocks.RELIC_WALL.get();
        int element = Math.max(0, ElementStyle.index(f.look().id()));
        return block.defaultBlockState().setValue(RelicSpikeBlock.ELEMENT, element);
    }

    private static BlockPos surface(ClientLevel level, BlockPos from) {
        BlockPos.MutableBlockPos p = from.mutable();
        for (int k = 0; k < 4; k++, p.move(Direction.DOWN)) {
            if (level.getBlockState(p).isFaceSturdy(level, p, Direction.UP)) return p.immutable();
        }
        return null;
    }

    private static void blockDust(ClientLevel level, BlockState state, Vec3 at, int n) {
        BlockParticleOption dust = new BlockParticleOption(ParticleTypes.BLOCK, state);
        for (int k = 0; k < n; k++) {
            level.addParticle(dust, at.x + jitter(0.3), at.y + jitter(0.3), at.z + jitter(0.3), jitter(0.1), 0.05, jitter(0.1));
        }
    }

    private static void sound(ClientLevel level, Vec3 at, SoundEvent sound, float volume, float pitch) {
        level.playLocalSound(at.x, at.y, at.z, sound, SoundSource.PLAYERS, volume, pitch * (0.9f + RANDOM.nextFloat() * 0.2f), false);
    }

    private static double jitter(double r) {
        return (RANDOM.nextDouble() * 2 - 1) * r;
    }

    private static void clear() {
        RINGS.clear();
        FLIGHTS.clear();
        LODGED.clear();
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) clear();
    }
}
