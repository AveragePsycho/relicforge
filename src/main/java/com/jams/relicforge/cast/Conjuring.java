package com.jams.relicforge.cast;

import com.jams.relicforge.block.RelicSpikeBlock;
import com.jams.relicforge.core.cast.DeliveryRules;
import com.jams.relicforge.core.conjure.ConjuredSpec;
import com.jams.relicforge.core.visual.ConjureMotion;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.item.ConjuredItem;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.effect.TerrainSpikes;
import com.jams.relicforge.entity.RelicProjectile;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Deliveries that leave something in the world: walls that rise across your aim, traps that
 * wait on the ground, sentinels that float and fire on their own. Walls are real blocks (melting
 * like spikes); traps and sentinels are server-side timers with their own visuals.
 */
public final class Conjuring {
    private Conjuring() {}

    public static final int TRAP_TICKS = DeliveryRules.TRAP_TICKS;
    public static final int MAX_TRAPS = DeliveryRules.MAX_TRAPS;
    public static final int SENTINEL_TICKS = DeliveryRules.SENTINEL_TICKS;
    public static final int SENTINEL_INTERVAL = DeliveryRules.SENTINEL_INTERVAL;
    public static final int MAX_SENTINELS = DeliveryRules.MAX_SENTINELS;
    /** How far a sentinel sees: 16 blocks, scaled with the relic's range (extended_range reaches 24). */
    public static double sentinelReach(CastContext ctx) {
        return DeliveryRules.sentinelReach(ctx.profile());
    }

    private static class Timed {
        boolean done;
    }

    private static final Map<UUID, Deque<Armed>> TRAPS = new HashMap<>();
    private static final Map<UUID, Deque<Timed>> SENTINELS = new HashMap<>();

    private static double durationScale(CastContext ctx) {
        return DeliveryRules.durationScale(ctx.genome());
    }

    /**
     * A caster's queue in {@code registry}. rf295: every mob that ever cast one kept an empty queue here for the
     * life of the server; queues left empty (all sprung, fizzled or expired) are swept out as the map grows.
     */
    private static <T extends Timed> Deque<T> mine(Map<UUID, Deque<T>> registry, UUID caster) {
        if (registry.size() > 32) registry.entrySet().removeIf(e -> e.getValue().isEmpty() && !e.getKey().equals(caster));
        return registry.computeIfAbsent(caster, k -> new ArrayDeque<>());
    }

    // --- wall -------------------------------------------------------------------------------

    /** A wall across the aim at {@code point}: 2 to 3 high, about 2 x radius wide. Whoever it rises under is hit. */
    public static Targeting.Hit wall(CastContext ctx, Vec3 point, Vec3 look) {
        return wall(ctx, point, look, Math.max(1, (int) Math.round(ctx.profile().radius())));
    }

    /** As {@link #wall(CastContext, Vec3, Vec3)}, {@code 2 * half + 1} blocks long (rf99: a kinesis mass's wall). */
    public static Targeting.Hit wall(CastContext ctx, Vec3 point, Vec3 look, int half) {
        Vec3 flat = flat(look);
        boolean masonry = ctx.genome().delivery().equals("rampart");
        // Stand the wall a little in front of the impact so it doesn't bury itself in a hillside.
        Vec3 center = point.subtract(flat.scale(0.5));
        if (!Casters.mayAlterTerrain(ctx)) {
            // No griefing: the wall's surge still hits, but no blocks rise.
            Visuals.shockwave(ctx, center, half);
            return new Targeting.Hit(Targeting.inArea(ctx, center, half), center, 1.0, false);
        }
        List<LivingEntity> hit = wallAt(ctx, center, flat, half, DeliveryRules.wallHeight(ctx.genome()),
                state(ctx, masonry), (int) (DeliveryRules.TERRAIN_TICKS * durationScale(ctx)), new java.util.ArrayList<>());
        return new Targeting.Hit(hit, center, 1.0, false);
    }

    private static Vec3 flat(Vec3 look) {
        Vec3 flat = new Vec3(look.x, 0, look.z);
        return flat.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : flat.normalize();
    }

    /** The conjured block for this relic: masonry (opaque) or crystal (see-through), tinted by element. */
    private static BlockState state(CastContext ctx, boolean masonry) {
        String element = ctx.genome().elements().isEmpty() ? "" : ctx.genome().elements().get(0);
        return (masonry ? ModBlocks.RELIC_RAMPART.get() : ModBlocks.RELIC_WALL.get()).defaultBlockState()
                .setValue(RelicSpikeBlock.ELEMENT, ElementStyle.index(element))
                .setValue(RelicSpikeBlock.PERMANENT, ctx.effects().permanentTerrain());
    }

    /**
     * P7b: what a pillar or barricade form raises: the block its settings name (core.conjure.FormSpec "block", the Mall's
     * Roller Shutter's shop shutters), else the element's masonry.
     */
    private static BlockState raised(CastContext ctx) {
        String id = com.jams.relicforge.core.conjure.FormSpec.blockOf(com.jams.relicforge.RelicContent.pool(), ctx.genome().form());
        net.minecraft.resources.ResourceLocation rl = id.isEmpty() ? null : net.minecraft.resources.ResourceLocation.tryParse(id);
        net.minecraft.world.level.block.Block block = rl == null ? null : net.minecraftforge.registries.ForgeRegistries.BLOCKS.getValue(rl);
        if (block == null || block == net.minecraft.world.level.block.Blocks.AIR) return state(ctx, true);
        return block.defaultBlockState();
    }

    /**
     * Raises a wall centred on {@code center} across {@code flat}, {@code 2 * half + 1} wide. Returns
     * the creatures it rose under, already thrown back away from the caster.
     */
    private static List<LivingEntity> wallAt(CastContext ctx, Vec3 center, Vec3 flat, int half, int height, BlockState state, int ticks,
                                             List<BlockPos> placedOut) {
        ServerLevel level = ctx.level();
        Vec3 across = new Vec3(-flat.z, 0, flat.x);
        boolean permanent = ctx.effects().permanentTerrain();
        List<LivingEntity> hit = level.getEntitiesOfClass(LivingEntity.class,
                new AABB(center.subtract(across.scale(half)), center.add(across.scale(half))).inflate(1.0, 2.0, 1.0),
                e -> Targeting.isValidTarget(ctx, e));
        int placed = 0;
        for (int k = -half; k <= half; k++) {
            Vec3 at = center.add(across.scale(k));
            BlockPos column = TerrainSpikes.groundAt(level, BlockPos.containing(at));
            if (column == null) continue;
            int rows = 0;
            // rf295: the world's protections (claims, spawn) are asked up front, so a refused wall costs nothing.
            while (rows < height && placeable(level, column.above(rows)) && Casters.mayEdit(ctx, column.above(rows), state)) rows++;
            // The column shoves up out of the ground as one piece, the middle first, rippling outward.
            Vec3 from = new Vec3(0, -rows, 0);
            int delay = ConjureMotion.riseDelay(k, 0);
            for (int h = 0; h < rows; h++) {
                BlockPos pos = column.above(h);
                if (occupied(level, pos)) continue; // shove, don't entomb
                TerrainSpikes.conjureRising(ctx, pos, state, permanent, ticks + delay, from, delay);
                placedOut.add(pos);
                placed++;
            }
        }
        // Whatever it rose under is thrown back away from the caster.
        for (LivingEntity e : hit) {
            Vec3 push = e.position().subtract(ctx.caster().position()).multiply(1, 0, 1);
            if (push.lengthSqr() > 1e-4) e.push(push.normalize().x * 0.8, 0.45, push.normalize().z * 0.8);
            e.hurtMarked = true;
        }
        if (placed > 0) Visuals.wall(ctx, center, across, half);
        return placed > 0 ? hit : List.of();
    }

    private static boolean placeable(ServerLevel level, BlockPos pos) {
        BlockState here = level.getBlockState(pos);
        return here.canBeReplaced() && here.getFluidState().isEmpty();
    }

    private static boolean occupied(ServerLevel level, BlockPos pos) {
        return !level.getEntitiesOfClass(LivingEntity.class, new AABB(pos)).isEmpty();
    }

    // --- traps ------------------------------------------------------------------------------

    /** An armed device: what it does when it goes off, so tripwires can set off its neighbours. */
    private static final class Armed extends Timed {
        final long seed;
        final Vec3 point;
        Runnable fire;
        /** rf252: it went off (its model shows sprung), and its model has been taken away. */
        boolean sprung, gone;

        Armed(long seed, Vec3 point) {
            this.seed = seed;
            this.point = point;
        }
    }

    private static final Map<UUID, Deque<Armed>> DEVICES = new HashMap<>();

    /** Arms a trap at {@code point}. It waits up to 30 seconds and goes off when anything valid steps in. */
    public static void trap(CastContext ctx, Vec3 point) {
        double radius = ctx.profile().radius(); // 2.5, or more with widened
        armTrap(ctx, point, radius, (int) (TRAP_TICKS * durationScale(ctx)), MAX_TRAPS, TRAPS,
                inside -> EffectRunner.resolve(ctx, inside, point), "glyph");
    }

    /**
     * The waiting part every trap shares: checks four times a second, goes off on the first valid
     * creature inside {@code radius}, and is capped per caster (the oldest fizzles).
     */
    private static Armed armTrap(CastContext ctx, Vec3 point, double radius, int ticks, int max, Map<UUID, Deque<Armed>> registry,
                                 java.util.function.Consumer<List<LivingEntity>> onTrigger, String form) {
        return armTrap(ctx, point, radius, ticks, max, registry, onTrigger, form, false, 0);
    }

    /**
     * As above; {@code drawn} (rf252) shows a placed form written as data as its own model on the ground while it waits
     * (com.jams.relicforge.network.FormDevicePacket), turned to {@code yaw}, and plays its own sound when it springs.
     */
    private static Armed armTrap(CastContext ctx, Vec3 point, double radius, int ticks, int max, Map<UUID, Deque<Armed>> registry,
                                 java.util.function.Consumer<List<LivingEntity>> onTrigger, String form, boolean drawn, float yaw) {
        ServerLevel level = ctx.level();
        Armed trap = new Armed(ctx.genome().seed(), point);
        int device = drawn ? com.jams.relicforge.network.FormDevicePacket.nextId() : 0;
        if (drawn) com.jams.relicforge.network.FormDevicePacket.send(level, device, ctx.genome(), point, yaw, ticks + 20,
                com.jams.relicforge.network.FormDevicePacket.SET);
        Deque<Armed> mine = mine(registry, ctx.caster().getUUID());
        mine.addLast(trap);
        while (mine.size() > max) mine.removeFirst().done = true; // the oldest fizzles

        Visuals.trap(level, ctx.genome(), point, radius, false);
        com.jams.relicforge.effect.RelicSounds.play(level, point.x, point.y, point.z, SoundEvents.TRIPWIRE_ATTACH, SoundSource.PLAYERS, 0.8f, 0.7f);
        trap.fire = () -> {
            if (trap.done) return;
            trap.done = true;
            trap.sprung = true;
            mine.remove(trap);
            Visuals.trap(level, ctx.genome(), point, radius, true);
            com.jams.relicforge.effect.RelicSounds.play(level, point.x, point.y, point.z,
                    form.equals("mine") ? SoundEvents.GENERIC_EXPLODE : SoundEvents.EVOKER_FANGS_ATTACK, SoundSource.PLAYERS, drawn ? 0.6f : 1f, 0.9f);
            if (drawn) {
                ConjuredForms.ownSound(level, ctx.genome(), point, 1f);
                com.jams.relicforge.network.FormDevicePacket.send(level, device, ctx.genome(), point, yaw, 0,
                        com.jams.relicforge.network.FormDevicePacket.SPRUNG);
            }
            onTrigger.accept(Targeting.inArea(ctx, point, radius));
            if (ctx.genome().activeMotifs().contains("tripwire")) tripwire(ctx, trap);
        };
        int checks = ticks / 5;
        RelicScheduler.repeat(20, checks, 5, i -> {
            if (trap.done) {
                // Fizzled (the oldest of too many) or sprung: take its model away once.
                if (drawn && !trap.gone) {
                    trap.gone = true;
                    if (!trap.sprung) com.jams.relicforge.network.FormDevicePacket.send(level, device, ctx.genome(), point, yaw, 0,
                            com.jams.relicforge.network.FormDevicePacket.GONE);
                }
                return;
            }
            if (ctx.caster().isRemoved()) {
                trap.done = true;
                trap.gone = true;
                if (drawn) com.jams.relicforge.network.FormDevicePacket.send(level, device, ctx.genome(), point, yaw, 0,
                        com.jams.relicforge.network.FormDevicePacket.GONE);
                return;
            }
            if (!Targeting.inArea(ctx, point, radius).isEmpty()) {
                trap.fire.run();
            } else if (i % 4 == 0) {
                Visuals.trap(level, ctx.genome(), point, radius, false);
                // Re-sent every second, so someone who comes along later sees it too.
                if (drawn) com.jams.relicforge.network.FormDevicePacket.send(level, device, ctx.genome(), point, yaw, (checks - i) * 5 + 5,
                        com.jams.relicforge.network.FormDevicePacket.SET);
            }
            if (i == checks - 1) {
                trap.done = true;
                mine.remove(trap);
                if (drawn) com.jams.relicforge.network.FormDevicePacket.send(level, device, ctx.genome(), point, yaw, 0,
                        com.jams.relicforge.network.FormDevicePacket.GONE);
            }
        });
        return trap;
    }

    /** tripwire: one trap going off sets off this relic's other traps nearby. */
    private static void tripwire(CastContext ctx, Armed origin) {
        Deque<Armed> devices = DEVICES.get(ctx.caster().getUUID());
        if (devices == null) return;
        for (Armed other : List.copyOf(devices)) {
            if (other == origin || other.done || other.seed != origin.seed || other.fire == null) continue;
            if (other.point.distanceTo(origin.point) > ConjuredSpec.TRIPWIRE_RADIUS) continue;
            Visuals.line(ctx, origin.point.add(0, 0.3, 0), other.point.add(0, 0.3, 0), 2);
            RelicScheduler.later(4, other.fire);
        }
    }

    /**
     * A conjured trap set by hand. Glyphs go off like the ground trap; mines are small and hit
     * hard, throwing their victims up; snares root whoever steps in; totems don't wait at all,
     * they pulse at everything near them until they crumble.
     */
    public static boolean placeTrap(ServerPlayer p, ItemStack stack, ConjuredSpec spec, BlockPos clicked, Direction face, Vec3 click) {
        ServerLevel level = p.serverLevel();
        Vec3 point;
        if (face == Direction.UP) {
            point = click;
        } else {
            BlockPos ground = TerrainSpikes.groundAt(level, clicked.relative(face));
            if (ground == null) return false;
            point = Vec3.atBottomCenterOf(ground);
        }
        RelicGenome g = ConjuredItem.genome(stack).orElse(null);
        if (g == null) return false;
        CastContext ctx = CastContext.of(p, g, spec.hitIntensity() * ConjuredItem.power(stack));
        double widen = ctx.profile().radius() / 2.5; // 1, or 1.5 with widened
        boolean tether = g.activeMotifs().contains("tether");
        boolean aftershock = g.activeMotifs().contains("aftershock");
        // rf252: a trap written as data stands on the ground as its own model, turned the way you faced, and may have a trick.
        boolean drawn = !com.jams.relicforge.core.conjure.FormSpec.builtIn(g.form());
        float yaw = p.getYRot();
        boolean jaws = spec.trick().equals("jaws");
        switch (spec.form()) {
            case "totem" -> totem(ctx, point, spec, drawn, yaw);
            case "mine" -> {
                double radius = ConjuredSpec.MINE_RADIUS * widen;
                armTrap(ctx, point, radius, spec.deviceTicks(), spec.maxDevices(), DEVICES, inside -> {
                    for (LivingEntity e : inside) {
                        Vec3 out = e.position().subtract(point).multiply(1, 0, 1);
                        Vec3 n = out.lengthSqr() < 1e-4 ? Vec3.ZERO : out.normalize().scale(0.5);
                        e.push(n.x, 0.75, n.z);
                        e.hurtMarked = true;
                    }
                    Visuals.shockwave(ctx, point, radius * 1.6);
                    EffectRunner.resolve(ctx, trapTrick(ctx, spec, inside, point), point);
                    if (aftershock) ConjuredForms.aftershock(ctx, point);
                }, "mine", drawn, yaw);
            }
            case "snare" -> {
                double radius = 1.5 * widen;
                armTrap(ctx, point, radius, spec.deviceTicks(), spec.maxDevices(), DEVICES, inside -> {
                    if (jaws) {
                        // Jaws hold only the one they close on (and hold it longer: trapTrick).
                        EffectRunner.resolve(ctx, trapTrick(ctx, spec, inside, point), point);
                        return;
                    }
                    List<LivingEntity> caught = new java.util.ArrayList<>(inside);
                    if (tether) {
                        // tether: the snare's lines lash out and drag in everything a little further away too.
                        for (LivingEntity e : Targeting.inArea(ctx, point, radius * 2.5)) {
                            if (caught.contains(e)) continue;
                            Vec3 pull = point.subtract(e.position()).multiply(1, 0, 1);
                            if (pull.lengthSqr() > 1e-4) e.setDeltaMovement(pull.normalize().scale(0.9).add(0, 0.2, 0));
                            e.hurtMarked = true;
                            caught.add(e);
                        }
                    }
                    for (LivingEntity e : caught) {
                        e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ConjuredSpec.SNARE_ROOT_TICKS, 6, false, true));
                        e.setDeltaMovement(0, Math.min(0, e.getDeltaMovement().y), 0);
                        e.hurtMarked = true;
                        Visuals.tether(ctx, point.add(0, 0.05, 0), e.getBoundingBox().getCenter());
                    }
                    EffectRunner.resolve(ctx, trapTrick(ctx, spec, caught, point), point);
                }, "snare", drawn, yaw);
            }
            default -> { // glyph
                double radius = ctx.profile().radius();
                armTrap(ctx, point, radius, spec.deviceTicks(), spec.maxDevices(), DEVICES,
                        inside -> EffectRunner.resolve(ctx, trapTrick(ctx, spec, inside, point), point), "glyph", drawn, yaw);
            }
        }
        return true;
    }

    /**
     * rf252: a placed form's trick on what set it off, returning who the relic lands on. hobble (caltrops): each is
     * slowed and stops sprinting. jaws (a bear trap): only the nearest is caught, held fast where it stands.
     */
    private static List<LivingEntity> trapTrick(CastContext ctx, ConjuredSpec spec, List<LivingEntity> inside, Vec3 point) {
        switch (spec.trick()) {
            case "hobble" -> {
                for (LivingEntity e : inside) {
                    e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ConjuredSpec.HOBBLE_TICKS, 1, false, true), ctx.caster());
                    e.setSprinting(false);
                    Visuals.burst(ctx, e.position().add(0, 0.2, 0), 5);
                }
                return inside;
            }
            case "jaws" -> {
                LivingEntity caught = inside.stream().min(java.util.Comparator.comparingDouble(e -> e.position().distanceToSqr(point))).orElse(null);
                if (caught == null) return inside;
                if (!EffectPrimitives.boss(caught)) {
                    caught.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ConjuredSpec.JAWS_TICKS, 6, false, true), ctx.caster());
                    caught.setDeltaMovement(0, Math.min(0, caught.getDeltaMovement().y), 0);
                    caught.hurtMarked = true;
                }
                Visuals.tether(ctx, point.add(0, 0.05, 0), caught.getBoundingBox().getCenter());
                Visuals.burst(ctx, caught.position().add(0, 0.3, 0), 10);
                return List.of(caught);
            }
            default -> {
                return inside;
            }
        }
    }

    /**
     * Totems stand and pulse the relic at everything within reach (resonance: twice as often). P7b: one written as data
     * (the Hotel's Service Bell) stands on the ground as its own model while it lasts and plays its own sound each time it
     * goes off.
     */
    private static void totem(CastContext ctx, Vec3 point, ConjuredSpec spec, boolean drawn, float yaw) {
        ServerLevel level = ctx.level();
        int device = drawn ? com.jams.relicforge.network.FormDevicePacket.nextId() : 0;
        if (drawn) com.jams.relicforge.network.FormDevicePacket.send(level, device, ctx.genome(), point, yaw, spec.deviceTicks(),
                com.jams.relicforge.network.FormDevicePacket.SET);
        Armed totem = new Armed(ctx.genome().seed(), point);
        Deque<Armed> mine = mine(DEVICES, ctx.caster().getUUID());
        mine.addLast(totem);
        while (mine.size() > spec.maxDevices()) mine.removeFirst().done = true;
        Vec3 head = point.add(0, 1.3, 0);
        int interval = ctx.genome().activeMotifs().contains("resonance") ? ConjuredSpec.TOTEM_INTERVAL / 2 : ConjuredSpec.TOTEM_INTERVAL;
        double radius = ConjuredSpec.TOTEM_RADIUS * ctx.profile().radius() / 2.5;
        Visuals.summon(level, ctx.genome(), head, true);
        com.jams.relicforge.effect.RelicSounds.play(level, point.x, point.y, point.z, SoundEvents.AMETHYST_CLUSTER_PLACE, SoundSource.PLAYERS, 1f, 0.6f);
        totem.fire = () -> pulse(ctx, point, radius, drawn);
        int pulses = spec.deviceTicks() / 10;
        RelicScheduler.repeat(10, pulses, 10, i -> {
            if (totem.gone) return;
            if (totem.done || ctx.caster().isRemoved() || i == pulses - 1) {
                // Run out, replaced (the oldest of too many) or its caster gone: its model goes with it, once.
                totem.done = true;
                totem.gone = true;
                mine.remove(totem);
                Visuals.summon(level, ctx.genome(), head, true);
                if (drawn) com.jams.relicforge.network.FormDevicePacket.send(level, device, ctx.genome(), point, yaw, 0,
                        com.jams.relicforge.network.FormDevicePacket.GONE);
                return;
            }
            Visuals.summon(level, ctx.genome(), head, false);
            if ((i * 10) % interval == 0) pulse(ctx, point, radius, drawn);
            // Re-sent every second, so someone who comes along later sees it too.
            if (drawn && i % 2 == 0) com.jams.relicforge.network.FormDevicePacket.send(level, device, ctx.genome(), point, yaw,
                    (pulses - i) * 10, com.jams.relicforge.network.FormDevicePacket.SET);
        });
    }

    private static void pulse(CastContext ctx, Vec3 point, double radius, boolean drawn) {
        List<LivingEntity> inside = Targeting.inArea(ctx, point, radius);
        Visuals.ring(ctx, point.add(0, 0.15, 0), radius);
        if (inside.isEmpty()) return;
        if (drawn) ConjuredForms.ownSound(ctx.level(), ctx.genome(), point, 1f); // the desk bell's ding
        else com.jams.relicforge.effect.RelicSounds.play(ctx.level(), point.x, point.y, point.z, SoundEvents.BEACON_AMBIENT, SoundSource.PLAYERS, 0.6f, 1.6f);
        for (LivingEntity e : inside) Visuals.line(ctx, point.add(0, 1.3, 0), e.getBoundingBox().getCenter(), 2);
        EffectRunner.resolve(ctx, inside, point);
    }

    // --- structures ---------------------------------------------------------------------------

    /**
     * A conjured structure raised by hand where you click. Pillars and barricades are masonry and
     * strike whatever they rise under; bridges and domes are see-through crystal. All of them melt
     * after a while (unless permanent) and can shatter like spikes.
     */
    public static boolean raise(ServerPlayer p, ItemStack stack, ConjuredSpec spec, BlockPos clicked, Direction face) {
        ServerLevel level = p.serverLevel();
        RelicGenome g = ConjuredItem.genome(stack).orElse(null);
        if (g == null || !p.mayBuild()) return false;
        CastContext ctx = CastContext.of(p, g, spec.hitIntensity() * ConjuredItem.power(stack));
        boolean permanent = ctx.effects().permanentTerrain();
        int ticks = spec.deviceTicks();
        boolean wider = g.activeModifiers().contains("widened");
        BlockPos base = level.getBlockState(clicked).canBeReplaced() ? clicked : clicked.relative(face);
        Direction facing = p.getDirection();
        List<BlockPos> placed = new java.util.ArrayList<>();
        List<LivingEntity> struck = new java.util.ArrayList<>();
        Vec3 center = Vec3.atBottomCenterOf(base);

        switch (spec.form()) {
            case "pillar" -> {
                // Rises from where you click; what stands next to it is hurled up and away.
                BlockState state = raised(ctx);
                int rows = 0;
                while (rows < ConjuredSpec.PILLAR_HEIGHT + (wider ? 1 : 0) && placeable(level, base.above(rows))
                        && Casters.mayEdit(ctx, base.above(rows), state)) rows++;
                for (int h = 0; h < rows; h++) {
                    BlockPos pos = base.above(h);
                    if (occupied(level, pos)) continue;
                    TerrainSpikes.conjureRising(ctx, pos, state, permanent, ticks, new Vec3(0, -rows, 0), 0);
                    placed.add(pos);
                }
                if (!placed.isEmpty()) {
                    for (LivingEntity e : Targeting.inArea(ctx, center, 1.6 + (wider ? 0.8 : 0))) {
                        Vec3 out = e.position().subtract(center).multiply(1, 0, 1);
                        Vec3 n = out.lengthSqr() < 1e-4 ? Vec3.ZERO : out.normalize().scale(0.4);
                        e.push(n.x, 0.9, n.z);
                        e.hurtMarked = true;
                        struck.add(e);
                    }
                }
            }
            case "barricade" -> {
                Vec3 flat = new Vec3(facing.getStepX(), 0, facing.getStepZ());
                List<BlockPos> laid = new java.util.ArrayList<>();
                struck.addAll(wallAt(ctx, center, flat, 2 + (wider ? 1 : 0), DeliveryRules.wallHeight(g), raised(ctx), ticks, laid));
                // Anchor (for resonance) on the barricade's own block nearest the click.
                laid.stream().min(java.util.Comparator.comparingDouble(b -> b.distSqr(base))).ifPresent(placed::add);
            }
            case "bridge" -> {
                // A walkway out from the edge you click, level with it.
                Direction dir = face.getAxis().isHorizontal() ? face : facing;
                BlockPos start = face == Direction.UP ? clicked.relative(dir) : clicked.relative(face);
                int length = ConjuredSpec.BRIDGE_LENGTH + (g.activeModifiers().contains("extended_range") ? 4 : 0);
                BlockState state = state(ctx, false);
                // Each span slides out of the one behind it, laid like track.
                Vec3 back = new Vec3(-dir.getStepX(), -dir.getStepY(), -dir.getStepZ());
                for (int i = 0; i < length; i++) {
                    BlockPos pos = start.relative(dir, i);
                    if (!placeable(level, pos) || !Casters.mayEdit(ctx, pos, state)) break;
                    if (occupied(level, pos)) continue;
                    int delay = ConjureMotion.extrudeDelay(i);
                    TerrainSpikes.conjureRising(ctx, pos, state, permanent, ticks + i * 3, back, delay);
                    placed.add(pos);
                }
            }
            case "dome" -> {
                // A crystal shell around where you click: cover to shoot out of (it doesn't stop your own relics).
                int r = ConjuredSpec.DOME_RADIUS + (wider ? 1 : 0);
                BlockState state = state(ctx, false);
                for (int dx = -r; dx <= r; dx++) for (int dy = 0; dy <= r; dy++) for (int dz = -r; dz <= r; dz++) {
                    double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
                    if (d < r - 0.5 || d >= r + 0.5) continue;
                    BlockPos pos = base.offset(dx, dy, dz);
                    if (!placeable(level, pos) || occupied(level, pos) || !Casters.mayEdit(ctx, pos, state)) continue;
                    // The shell grows ring by ring from the ground up.
                    TerrainSpikes.conjureRising(ctx, pos, state, permanent, ticks + dy * 4, Vec3.ZERO, ConjureMotion.growDelay(dy));
                    placed.add(pos);
                }
            }
            default -> {}
        }
        if (placed.isEmpty()) return false;

        Visuals.rise(ctx, center, spec.form().equals("pillar") ? ConjuredSpec.PILLAR_HEIGHT : 1.5);
        ConjuredForms.ownSound(level, g, center, 1f); // P7b: a form written as data comes down with its own sound (a shutter's rattle)
        com.jams.relicforge.effect.RelicSounds.play(level, center.x, center.y, center.z, spec.form().equals("bridge") || spec.form().equals("dome")
                ? SoundEvents.AMETHYST_BLOCK_PLACE : SoundEvents.DEEPSLATE_BRICKS_PLACE, SoundSource.PLAYERS, 1f, 0.8f);
        if (!struck.isEmpty()) EffectRunner.resolve(ctx, struck, center);
        if (g.activeMotifs().contains("resonance")) resonate(ctx, placed.get(0), center, ticks);
        return true;
    }

    /** resonance: a standing structure hums, pulsing the relic at whatever comes near. */
    private static void resonate(CastContext ctx, BlockPos anchor, Vec3 center, int ticks) {
        ServerLevel level = ctx.level();
        // The structure is still rising when this is set up (rf82): it hums whenever its anchor block stands.
        CastContext hum = ctx.withIntensity(ctx.intensity() / ConjuredSpec.RISE_SHARE * ConjuredSpec.RESONANCE_SHARE);
        int pulses = ticks / ConjuredSpec.RESONANCE_INTERVAL;
        RelicScheduler.repeat(ConjuredSpec.RESONANCE_INTERVAL, pulses, ConjuredSpec.RESONANCE_INTERVAL, i -> {
            if (ctx.caster().isRemoved()) return;
            if (!(level.getBlockState(anchor).getBlock() instanceof RelicSpikeBlock)) return;
            pulse(hum, center, ConjuredSpec.RESONANCE_RADIUS + 1.5, false);
        });
    }

    // --- sentinels --------------------------------------------------------------------------

    /** Summons a floating sentinel that fires the relic's bolt at the nearest valid target in sight. */
    public static void sentinel(CastContext ctx, Vec3 point) {
        ServerLevel level = ctx.level();
        int ticks = (int) (SENTINEL_TICKS * durationScale(ctx));
        // rf289: the Mall's Window Display (the "mannequin" look): a shop mannequin stands there instead, and fires.
        long due = level.getGameTime() + ticks + 20;
        BlockPos stand = Targeting.settings(ctx.genome().delivery()).look().equals("mannequin") ? mannequin(ctx, point, due) : null;
        Vec3 at = stand != null ? Vec3.atBottomCenterOf(stand).add(0, 2.05, 0) : point.add(0, 1.4, 0);
        Timed sentinel = new Timed();
        Deque<Timed> mine = mine(SENTINELS, ctx.caster().getUUID());
        mine.addLast(sentinel);
        while (mine.size() > MAX_SENTINELS + com.jams.relicforge.leaf.margin.MarginKeys.moreHands(ctx.caster())
                + com.jams.relicforge.leaf.ascend.AscendWarden.moreSentinels(ctx.caster())) mine.removeFirst().done = true;

        Visuals.summon(level, ctx.genome(), at, true);
        int pulses = ticks / 10;
        RelicScheduler.repeat(10, pulses, 10, i -> {
            if (sentinel.done) return;
            if (ctx.caster().isRemoved() || i == pulses - 1) {
                sentinel.done = true;
                mine.remove(sentinel);
                Visuals.summon(level, ctx.genome(), at, true); // dissolves in the same burst it arrived in
                return;
            }
            if (stand == null) Visuals.summon(level, ctx.genome(), at, false);
            if ((i * 10) % SENTINEL_INTERVAL != 0) return;
            // One bolt per target (extra_target adds targets); split_cast forks each bolt in two at half power.
            int volley = 1 + ctx.profile().extraTargets();
            List<LivingEntity> targets = level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(sentinelReach(ctx)),
                            e -> Targeting.isValidTarget(ctx, e) && visible(ctx, at, e))
                    .stream().sorted(Comparator.comparingDouble(e -> e.distanceToSqr(at))).limit(volley).toList();
            if (targets.isEmpty()) return;
            if (stand != null) face(level, stand, targets.get(0).position().subtract(at), due);
            for (LivingEntity target : targets) {
                Vec3 dir = target.getBoundingBox().getCenter().subtract(at).normalize();
                if (ctx.effects().split()) {
                    RelicProjectile.launchFrom(ctx, at.add(dir.scale(0.5)), dir.yRot(0.12f), 0.3);
                    RelicProjectile.launchFrom(ctx, at.add(dir.scale(0.5)), dir.yRot(-0.12f), 0.3);
                } else {
                    RelicProjectile.launchFrom(ctx, at.add(dir.scale(0.5)), dir, 0.6);
                }
            }
            com.jams.relicforge.effect.RelicSounds.play(level, at.x, at.y, at.z, SoundEvents.SHULKER_SHOOT, SoundSource.PLAYERS, 0.6f, 1.3f);
        });
    }

    /**
     * rf289: a shop mannequin lent on the ground at (or just below) {@code point} for the sentinel's life, facing the way
     * the caster looks (it goes back by itself when {@code due} comes); where it stands, or null if there's no room for one
     * (or the caster may not change the ground here).
     */
    @org.jetbrains.annotations.Nullable
    private static BlockPos mannequin(CastContext ctx, Vec3 point, long due) {
        ServerLevel level = ctx.level();
        if (!Casters.mayAlterTerrain(ctx)) return null;
        com.jams.relicforge.effect.LentBlocks lent = com.jams.relicforge.effect.LentBlocks.get(level);
        BlockPos p = BlockPos.containing(point);
        for (int down = 0; down <= 4; down++, p = p.below()) {
            if (!level.getBlockState(p).isAir() || !level.getBlockState(p.above()).isAir()) continue;
            if (!level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)) continue;
            if (lent.lent(p) || lent.lent(p.above()) || !level.getEntitiesOfClass(LivingEntity.class, new AABB(p).expandTowards(0, 1, 0)).isEmpty()) return null;
            Direction face = Direction.getNearest(-ctx.look().x, 0, -ctx.look().z);
            if (!face.getAxis().isHorizontal()) face = Direction.NORTH;
            lent.lendQuietly(level, p, piece(com.jams.relicforge.core.backrooms.Tile.FIX_MANNEQUIN, face), due);
            lent.lendQuietly(level, p.above(), piece(com.jams.relicforge.core.backrooms.Tile.FIX_MANNEQUIN_TOP, face), due);
            com.jams.relicforge.effect.RelicSounds.play(level, p.getX() + 0.5, p.getY(), p.getZ() + 0.5, SoundEvents.ARMOR_STAND_PLACE, SoundSource.PLAYERS, 1.0f, 0.8f);
            return p;
        }
        return null;
    }

    private static BlockState piece(int piece, Direction face) {
        return ModBlocks.MALL_FIXTURE.get().defaultBlockState()
                .setValue(com.jams.relicforge.backrooms.BackroomsFurnitureBlock.VARIANT, piece)
                .setValue(com.jams.relicforge.backrooms.BackroomsFurnitureBlock.FACING, face);
    }

    /** It turns to face what it fires at (still lent till the same time: a spot lent again keeps what was there first). */
    private static void face(ServerLevel level, BlockPos stand, Vec3 to, long due) {
        Direction face = Direction.getNearest(to.x, 0, to.z);
        BlockState s = level.getBlockState(stand);
        if (!face.getAxis().isHorizontal() || !s.is(ModBlocks.MALL_FIXTURE.get())
                || s.getValue(com.jams.relicforge.backrooms.BackroomsFurnitureBlock.FACING) == face) return;
        com.jams.relicforge.effect.LentBlocks lent = com.jams.relicforge.effect.LentBlocks.get(level);
        if (!lent.lent(stand) || !lent.lent(stand.above())) return;
        lent.lendQuietly(level, stand, s.setValue(com.jams.relicforge.backrooms.BackroomsFurnitureBlock.FACING, face), due);
        BlockState top = level.getBlockState(stand.above());
        if (top.is(ModBlocks.MALL_FIXTURE.get())) lent.lendQuietly(level, stand.above(),
                top.setValue(com.jams.relicforge.backrooms.BackroomsFurnitureBlock.FACING, face), due);
    }

    private static boolean visible(CastContext ctx, Vec3 from, LivingEntity target) {
        return ctx.level().clip(new ClipContext(from, target.getEyePosition(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, ctx.caster()))
                .getType() == HitResult.Type.MISS;
    }

    public static void clear() {
        TRAPS.clear();
        DEVICES.clear();
        SENTINELS.clear();
    }
}
