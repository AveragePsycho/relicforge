package com.jams.relicforge.barrier;

import com.jams.relicforge.rite.CornerstoneSounds;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.block.RelicSpikeBlock;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Casters;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.cast.ElementStyle;
import com.jams.relicforge.cast.PayloadApplier;
import com.jams.relicforge.cast.PressBindings;
import com.jams.relicforge.cast.RuleFacts;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.core.barrier.BarrierArts;
import com.jams.relicforge.core.barrier.BarrierPanel;
import com.jams.relicforge.core.barrier.BarrierSpec;
import com.jams.relicforge.core.barrier.BoxMath;
import com.jams.relicforge.core.barrier.Technique;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.BarrierRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.effect.AfflictionService;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.effect.TerrainSpikes;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.rite.RiteHandler;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.summon.ThrallService;
import com.jams.relicforge.support.Allies;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityTeleportEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Barrier Arts in play (core.rite.BarrierRite, cornerstone 40). What the relic has learned (core.barrier.BarrierArts) is
 * on its stack; the boxes of force themselves live here, in memory (a relog or a restart lets them go):
 * <ul>
 *   <li>A cast raises the chain's next technique: a box round what you aim at (fitted as closely as your aim was true), a
 *       cage round a crowd, a nested box, or force blocks (a slab to cross on, a pillar, a wall, a stair).</li>
 *   <li>A box keeps what it closed in and everything else out, projectiles too, until its hold runs out. Sneak-cast
 *       crushes the newest: it closes on what it holds and hurts it each second (at Mythic it closes to nothing, and what
 *       it closed on is erased).</li>
 *   <li>The encase payload wraps what it hits in a tight box for a moment; a hit-triggered Barrier relic boxes what it hit.</li>
 * </ul>
 * Clients draw the boxes from {@link BarrierPacket}.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class BarrierService {
    private BarrierService() {}

    public static final String TAG = "RelicBarrier";
    static final int FORCE_RGB = BarrierPanel.FORCE_RGB, CRUSH_RGB = 0xFF6A5A;
    /** A chain left idle this long starts over. */
    static final int CHAIN_IDLE_TICKS = 120;
    /** Ticks a crush takes to close. */
    static final int CRUSH_TICKS = 30;
    /** At Mythic, what a closing box erases: creatures below this share of their health die; the most blocks it takes. */
    static final double ERASE_BELOW = 0.35;
    static final int ERASE_BLOCKS = 64;
    /** How far players see boxes. */
    static final double VIEW = 96;

    /** A box of force. */
    static final class ForceBox {
        final int id;
        final UUID owner;
        final long relic;
        final ServerLevel level;
        final CastContext ctx;
        final Set<UUID> captives = new HashSet<>();
        final boolean small;
        final int layers;
        final double fit;
        final boolean erase;
        final boolean crushMotif;
        BoxMath.Box box;
        BoxMath.Box from, to;
        long until;
        long crushAt = -1;
        boolean spot;

        ForceBox(int id, CastContext ctx, BoxMath.Box box, double fit, long until, boolean small, int layers, boolean erase) {
            this.id = id;
            this.owner = ctx.caster().getUUID();
            this.relic = ctx.genome().seed();
            this.level = ctx.level();
            this.ctx = ctx;
            this.box = box;
            this.fit = fit;
            this.until = until;
            this.small = small;
            this.layers = layers;
            this.erase = erase;
            this.crushMotif = ctx.genome().activeMotifs().contains(BarrierRite.CRUSH_MOTIF);
        }

        boolean crushing() {
            return crushAt >= 0;
        }
    }

    private static final List<ForceBox> BOXES = new CopyOnWriteArrayList<>();
    private static int nextId = 1;
    private static final Map<UUID, Long> LAST_CAST = new ConcurrentHashMap<>();
    /** Levels that had boxes last sync, so clients are told once when the last one goes. */
    private static final Set<ServerLevel> SHOWN = ConcurrentHashMap.newKeySet();

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (ctx.caster() instanceof ServerPlayer p && !ctx.echo() && ctx.depth() == 0) castBy(ctx, p, rite);
            return Targeting.Hit.none();
        }

        @Override
        public List<CastBindings.Action> actions(ServerPlayer player, RelicGenome genome, Rite rite) {
            return BarrierRite.actions(newest(player.getUUID(), genome.seed(), true) != null);
        }

        /** A hit-triggered Barrier relic boxes what it hit. */
        @Override
        public void trigger(CastContext ctx, Rite rite, String trigger, LivingEntity subject) {
            if (!trigger.equals(Rite.HIT) || !subject.isAlive() || EffectPrimitives.boss(subject)) return;
            BarrierSpec spec = BarrierSpec.of(rite);
            boxAround(ctx, spec, List.of(subject), 0.3, false, 1);
        }

        @Override
        public Page panel(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, Map<String, String> view) {
            BarrierSpec spec = BarrierSpec.of(rite);
            return BarrierPanel.page(read(stack).fitted(genome.rarity(), spec.slots()), spec, genome.rarity(), mine(player.getUUID(), genome.seed()));
        }

        @Override
        public void apply(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, PanelAction action, Map<String, String> view) {
            BarrierSpec spec = BarrierSpec.of(rite);
            BarrierArts a = read(stack).fitted(genome.rarity(), spec.slots());
            BarrierPanel.Result r = BarrierPanel.apply(a, spec, genome.rarity(), action);
            if (r.release()) {
                for (ForceBox b : BOXES) if (b.owner.equals(player.getUUID()) && b.relic == genome.seed()) end(b, false);
                return;
            }
            if (!r.after().equals(a)) save(player, stack, r.after());
        }
    };

    // --- the relic's state -----------------------------------------------------------------------------------

    public static BarrierArts read(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null || !tag.contains(TAG) ? BarrierArts.FRESH : BarrierArts.fromJson(tag.getString(TAG));
    }

    static void save(Player p, ItemStack stack, BarrierArts a) {
        stack.getOrCreateTag().putString(TAG, a.toJson());
        SpatialCore.get(p).ifPresent(SpatialCore::markAllDirty);
    }

    /** Boxes this player's relic keeps up (encasing payload boxes aside). */
    static int mine(UUID owner, long relic) {
        int n = 0;
        for (ForceBox b : BOXES) if (b.owner.equals(owner) && b.relic == relic && !b.small) n++;
        return n;
    }

    @Nullable
    static ForceBox newest(UUID owner, long relic, boolean crushable) {
        ForceBox best = null;
        for (ForceBox b : BOXES) {
            if (!b.owner.equals(owner) || b.relic != relic || b.small || (crushable && b.crushing())) continue;
            if (best == null || b.id > best.id) best = b;
        }
        return best;
    }

    // --- casting ---------------------------------------------------------------------------------------------

    static void castBy(CastContext ctx, ServerPlayer p, Rite rite) {
        ItemStack stack = ThrallService.relicStack(p, ctx.genome().seed());
        if (stack.isEmpty()) return;
        BarrierSpec spec = BarrierSpec.of(rite);
        Rarity rarity = ctx.genome().rarity();
        String action = PressBindings.taken(p, ctx.genome());
        if (BarrierRite.CRUSH.equals(action)) {
            ForceBox b = newest(p.getUUID(), ctx.genome().seed(), true);
            if (b != null) {
                crush(b);
                save(p, stack, read(stack).fitted(rarity, spec.slots()).crushedOne());
            }
            return;
        }
        BarrierArts arts = read(stack).fitted(rarity, spec.slots());
        long now = ctx.level().getGameTime();
        Long last = LAST_CAST.put(p.getUUID(), now);
        if (last == null || now - last > CHAIN_IDLE_TICKS) arts = arts.reset();
        Technique t = arts.next();
        double fit = switch (t) {
            case BOX -> box(ctx, p, spec, 1);
            case NESTED -> box(ctx, p, spec, 2);
            case CAGE -> cage(ctx, p, spec);
            case SLAB, PILLAR, WALL, STAIR -> build(ctx, p, spec, t) ? 0 : -1;
        };
        if (fit < 0) {
            com.jams.relicforge.juice.Juice.refused(p, Component.translatable("message.relicforge.barrier.no_room"));
            return;
        }
        int step = arts.step();
        save(p, stack, arts.raised(fit, spec.practiceMult()));
        // Each step of a chain rings a little higher.
        RelicSounds.play(ctx.level(), p.getX(), p.getY(), p.getZ(), CornerstoneSounds.BARRIER.pulse(), SoundSource.PLAYERS, 0.8f, 0.9f + 0.15f * step);
    }

    /** A box round what you aim at, or round the spot you aim at; returns its fit. */
    static double box(CastContext ctx, ServerPlayer p, BarrierSpec spec, int layers) {
        LivingEntity aimed = RuleFacts.aimed(ctx);
        if (aimed != null && aimed.distanceTo(p) <= BarrierRite.REACH && boxable(p, aimed)) {
            Vec3 toMid = aimed.getBoundingBox().getCenter().subtract(p.getEyePosition()).normalize();
            double off = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, toMid.dot(p.getLookAngle())))));
            double margin = BoxMath.margin(off, spec.trueEdge());
            ForceBox b = boxAround(ctx, spec, List.of(aimed), layers > 1 ? Math.min(margin, 0.15) : margin, false, layers);
            return b == null ? -1 : b.fit;
        }
        // No creature in the sights: a block-sized box on the spot (a doorway shut, or, at Mythic, something to erase).
        Vec3 at = Targeting.blockEnd(ctx, p.getEyePosition(), p.getLookAngle(), Math.min(BarrierRite.REACH, Math.max(6, ctx.profile().range())));
        BlockPos pos = BlockPos.containing(at.subtract(p.getLookAngle().scale(0.1)));
        BoxMath.Box spot = new BoxMath.Box(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1, pos.getY() + 1, pos.getZ() + 1);
        ForceBox b = add(ctx, spec, spot, 0, List.of(), false, layers);
        if (b != null) b.spot = true;
        return b == null ? -1 : 0;
    }

    /** A cage round every foe near where you aim. */
    static double cage(CastContext ctx, ServerPlayer p, BarrierSpec spec) {
        Vec3 at = Targeting.blockEnd(ctx, p.getEyePosition(), p.getLookAngle(), BarrierRite.REACH);
        List<LivingEntity> crowd = new ArrayList<>();
        for (LivingEntity e : ctx.level().getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(4), e -> e != p && e.isAlive())) {
            if (boxable(p, e) && !EffectPrimitives.boss(e)) crowd.add(e);
        }
        if (crowd.isEmpty()) return box(ctx, p, spec, 1);
        ForceBox b = boxAround(ctx, spec, crowd, 0.5, false, 1);
        return b == null ? -1 : b.fit;
    }

    /** Whether a box may close round {@code e}: a foe, never a friend (a player only where PvP allows). */
    static boolean boxable(LivingEntity caster, LivingEntity e) {
        return e != caster && e.isAlive() && Allies.foe(caster, e) && !(e instanceof com.jams.relicforge.entity.Facsimile f && f.isThrall());
    }

    @Nullable
    static ForceBox boxAround(CastContext ctx, BarrierSpec spec, List<LivingEntity> held, double margin, boolean small, int layers) {
        AABB union = held.get(0).getBoundingBox();
        double bodies = 0;
        for (LivingEntity e : held) {
            union = union.minmax(e.getBoundingBox());
            bodies += e.getBoundingBox().getSize() <= 0 ? 0 : volume(e.getBoundingBox());
        }
        BoxMath.Box box = of(union.inflate(margin));
        double fit = Math.max(0, Math.min(1, bodies / Math.max(1e-6, box.volume())));
        return add(ctx, spec, box, fit, held, small, layers);
    }

    @Nullable
    static ForceBox add(CastContext ctx, BarrierSpec spec, BoxMath.Box box, double fit, List<LivingEntity> held, boolean small, int layers) {
        long now = ctx.level().getGameTime();
        double struggle = 1;
        for (LivingEntity e : held) struggle = Math.max(struggle, EffectPrimitives.boss(e) ? 4 : e instanceof Player ? 1.5 : 1);
        int hold = small ? (int) Math.round(BarrierRite.ENCASE_SECONDS * 20) : (int) Math.round(spec.holdTicks(fit) * (layers > 1 ? 1.6 : 1) / struggle);
        ForceBox b = new ForceBox(nextId++, ctx, box, fit, now + Math.max(10, hold), small, layers, spec.erase());
        for (LivingEntity e : held) b.captives.add(e.getUUID());
        if (!small) {
            // The oldest gives way past the relic's count.
            List<ForceBox> mine = new ArrayList<>();
            for (ForceBox o : BOXES) if (o.owner.equals(b.owner) && o.relic == b.relic && !o.small) mine.add(o);
            mine.sort(java.util.Comparator.comparingInt(o -> o.id));
            while (mine.size() >= spec.boxes()) end(mine.remove(0), true);
        }
        BOXES.add(b);
        if (!held.isEmpty() && ctx.caster() instanceof ServerPlayer op) com.jams.relicforge.advancement.CodeAdvancements.award(op, "cornerstones/barrier");
        for (LivingEntity e : held) {
            if (e instanceof Mob m) m.getNavigation().stop();
            e.setDeltaMovement(Vec3.ZERO);
            e.hurtMarked = true;
        }
        Vec3 c = new Vec3(box.cx(), box.cy(), box.cz());
        RelicSounds.play(ctx.level(), c.x, c.y, c.z, CornerstoneSounds.BARRIER.cast(), SoundSource.PLAYERS, 0.5f, 1.8f);
        RelicSounds.play(ctx.level(), c.x, c.y, c.z, CornerstoneSounds.BARRIER.cast(), SoundSource.PLAYERS, 1.0f, 0.7f);
        sync(ctx.level());
        return b;
    }

    static void crush(ForceBox b) {
        b.crushAt = b.level.getGameTime();
        b.from = b.box;
        AABB bodies = null;
        for (LivingEntity e : captives(b)) bodies = bodies == null ? e.getBoundingBox() : bodies.minmax(e.getBoundingBox());
        BoxMath.Box body = bodies == null ? b.box.inflate(-0.25) : of(bodies);
        b.to = BoxMath.crushed(body, b.erase);
        b.until = Math.max(b.until, b.crushAt + CRUSH_TICKS + 60);
        RelicSounds.play(b.level, b.box.cx(), b.box.cy(), b.box.cz(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.5f, 0.6f);
        RelicSounds.play(b.level, b.box.cx(), b.box.cy(), b.box.cz(), CornerstoneSounds.BARRIER.cast(), SoundSource.PLAYERS, 0.7f, 0.5f);
        sync(b.level);
    }

    /** Force blocks: a slab ahead, a pillar where you aim, a wall across the aim, a stair. Whether any rose. */
    static boolean build(CastContext ctx, ServerPlayer p, BarrierSpec spec, Technique t) {
        ServerLevel level = ctx.level();
        String element = ctx.genome().elements().isEmpty() ? "" : ctx.genome().elements().get(0);
        BlockState state = ModBlocks.RELIC_WALL.get().defaultBlockState().setValue(RelicSpikeBlock.ELEMENT, ElementStyle.index(element))
                .setValue(RelicSpikeBlock.PERMANENT, false);
        int ticks = spec.structSeconds() * 20;
        int tier = Math.max(0, ctx.genome().rarity().ordinal() - Rarity.RARE.ordinal());
        Vec3 look = p.getLookAngle();
        Vec3 flat = new Vec3(look.x, 0, look.z).lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : new Vec3(look.x, 0, look.z).normalize();
        Vec3 across = new Vec3(-flat.z, 0, flat.x);
        BlockPos feet = p.blockPosition();
        List<BlockPos> cells = new ArrayList<>();
        switch (t) {
            case SLAB -> {
                int length = 6 + 2 * tier;
                for (int i = 1; i <= length; i++) {
                    for (int w = -1; w <= 1; w++) {
                        Vec3 at = Vec3.atCenterOf(feet).add(flat.scale(i)).add(across.scale(w));
                        cells.add(BlockPos.containing(at.x, feet.getY() - 1, at.z));
                    }
                }
            }
            case PILLAR -> {
                Vec3 aim = Targeting.blockEnd(ctx, p.getEyePosition(), look, BarrierRite.REACH);
                BlockPos ground = TerrainSpikes.groundAt(level, BlockPos.containing(aim));
                if (ground == null) return false;
                int height = 4 + tier;
                for (int h = 0; h < height; h++) cells.add(ground.above(h));
                // What stands there rides it up.
                for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(ground).expandTowards(0, height, 0).inflate(0.2))) {
                    if (e == p || boxable(p, e) || Allies.of(p, e)) e.teleportTo(e.getX(), ground.getY() + height + 0.05, e.getZ());
                }
            }
            case WALL -> {
                Vec3 aim = Targeting.blockEnd(ctx, p.getEyePosition(), look, 8);
                Vec3 center = aim.distanceTo(p.position()) < 3 ? p.position().add(flat.scale(3)) : aim.subtract(flat.scale(0.5));
                int half = 2 + tier;
                for (int k = -half; k <= half; k++) {
                    BlockPos column = TerrainSpikes.groundAt(level, BlockPos.containing(center.add(across.scale(k))));
                    if (column == null) continue;
                    for (int h = 0; h < 3; h++) cells.add(column.above(h));
                }
            }
            case STAIR -> {
                int steps = 5 + 2 * tier;
                for (int i = 0; i < steps; i++) {
                    for (int w = 0; w <= 1; w++) {
                        Vec3 at = Vec3.atCenterOf(feet).add(flat.scale(i + 1)).add(across.scale(w));
                        cells.add(BlockPos.containing(at.x, feet.getY() + i, at.z));
                    }
                }
            }
            default -> { }
        }
        int placed = 0;
        for (int i = 0; i < cells.size(); i++) {
            BlockPos pos = cells.get(i);
            BlockState here = level.getBlockState(pos);
            if (!here.canBeReplaced() || !here.getFluidState().isEmpty() || !Casters.mayEdit(ctx, pos, state)) continue;
            if (!level.getEntitiesOfClass(LivingEntity.class, new AABB(pos), LivingEntity::isAlive).isEmpty()) continue;
            int delay = Math.min(12, i / 3);
            TerrainSpikes.conjureRising(ctx, pos, state, false, ticks + delay, Vec3.ZERO, delay);
            placed++;
        }
        return placed > 0;
    }

    // --- the boxes in the world ------------------------------------------------------------------------------

    static List<LivingEntity> captives(ForceBox b) {
        List<LivingEntity> out = new ArrayList<>();
        for (UUID id : b.captives) {
            if (b.level.getEntity(id) instanceof LivingEntity e && e.isAlive()) out.add(e);
        }
        return out;
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (BOXES.isEmpty()) {
            if (!SHOWN.isEmpty()) for (ServerLevel l : new ArrayList<>(SHOWN)) sync(l);
            return;
        }
        Set<ServerLevel> changed = new HashSet<>();
        for (ForceBox b : BOXES) {
            long now = b.level.getGameTime();
            Entity owner = b.level.getEntity(b.owner);
            if (now >= b.until || owner == null || !owner.isAlive()) {
                if (b.crushing() && b.erase && !b.small) erase(b);
                end(b, !b.crushing());
                continue;
            }
            List<LivingEntity> held = captives(b);
            if (!b.spot && held.isEmpty()) {
                end(b, false);
                continue;
            }
            if (b.crushing()) {
                double t = (now - b.crushAt) / (double) CRUSH_TICKS;
                b.box = BoxMath.lerp(b.from, b.to, t);
                if (t >= 1 && b.erase && !b.small) {
                    erase(b);
                    end(b, false);
                    continue;
                }
                if ((now - b.crushAt) % 20 == 10) squeeze(b, held);
                changed.add(b.level);
            }
            hold(b, held);
            if (now % 4 == 0) changed.add(b.level);
        }
        for (ServerLevel l : changed) sync(l);
    }

    /** Keeps what the box holds inside and everything else out. */
    static void hold(ForceBox b, List<LivingEntity> held) {
        for (LivingEntity e : held) {
            double[] d = BoxMath.keepIn(of(e.getBoundingBox()), b.box);
            if (d[0] == 0 && d[1] == 0 && d[2] == 0) continue;
            move(e, d);
        }
        AABB area = aabb(b.box).inflate(0.5);
        for (Entity e : b.level.getEntities((Entity) null, area, e -> !b.captives.contains(e.getUUID()) && e.isAlive())) {
            if (e instanceof Projectile proj) {
                // Nothing flies through force: it stops dead at the wall and falls.
                if (aabb(b.box).intersects(e.getBoundingBox())) {
                    proj.setDeltaMovement(Vec3.ZERO);
                    proj.hurtMarked = true;
                }
                continue;
            }
            if (!(e instanceof LivingEntity le)) continue;
            // Only foes are kept out: the caster's side walks through, and a spot box (a shut doorway) never walls in a
            // player, only mobs and shots (audit P2).
            if (b.spot && le instanceof Player || !Allies.foe(b.ctx.caster(), le)) continue;
            double[] d = BoxMath.keepOut(of(le.getBoundingBox()), b.box);
            if (d[0] == 0 && d[1] == 0 && d[2] == 0) continue;
            move(le, d);
        }
    }

    private static void move(LivingEntity e, double[] d) {
        Vec3 v = e.getDeltaMovement();
        if (e instanceof ServerPlayer sp) sp.teleportTo(sp.getX() + d[0], sp.getY() + d[1], sp.getZ() + d[2]);
        else e.setPos(e.getX() + d[0], e.getY() + d[1], e.getZ() + d[2]);
        e.setDeltaMovement(d[0] != 0 ? 0 : v.x, d[1] != 0 ? Math.max(0, v.y) : v.y, d[2] != 0 ? 0 : v.z);
        if (e instanceof Mob m) m.getNavigation().stop();
        e.hurtMarked = true;
    }

    /** A crushing box hurts what it holds once a second (and with the crush motif, lays the relic's payloads). */
    static void squeeze(ForceBox b, List<LivingEntity> held) {
        BarrierSpec spec = BarrierSpec.of(b.ctx.genome().signature().rite());
        double amount = b.ctx.profile().damage() * spec.crushShare() * (b.layers > 1 ? 1.5 : 1) * (0.5 + b.fit);
        for (LivingEntity e : held) {
            com.jams.relicforge.juice.Juice.quietly(() -> AfflictionService.damage(b.ctx, e, amount));
            if (b.crushMotif && e.isAlive()) PayloadApplier.applyTo(b.ctx.withIntensity(0.35), e);
            Vec3 c = e.getBoundingBox().getCenter();
            b.level.sendParticles(ParticleTypes.CRIT, c.x, c.y, c.z, 6, e.getBbWidth() * 0.3, e.getBbHeight() * 0.3, e.getBbWidth() * 0.3, 0.05);
        }
        RelicSounds.play(b.level, b.box.cx(), b.box.cy(), b.box.cz(), SoundEvents.CHAIN_BREAK, SoundSource.PLAYERS, 0.6f, 0.5f);
    }

    /** Mythic: a box closed to nothing erases what it closed on. */
    static void erase(ForceBox b) {
        BoxMath.Box from = b.from == null ? b.box : b.from;
        if (b.ctx.caster() instanceof ServerPlayer op && !captives(b).isEmpty()) com.jams.relicforge.juice.Juice.mythic(op, BarrierRite.ID, 0x9FD8FF);
        for (LivingEntity e : captives(b)) {
            // Players are never erased outright, only hurt (audit P2).
            if (!EffectPrimitives.boss(e) && !(e instanceof Player) && e.getHealth() <= e.getMaxHealth() * ERASE_BELOW) {
                AfflictionService.damage(b.ctx, e, e.getMaxHealth() * 100.0);
            } else {
                AfflictionService.damage(b.ctx, e, b.ctx.profile().damage() * 3);
            }
        }
        int taken = 0;
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(from.minX() + 0.01, from.minY() + 0.01, from.minZ() + 0.01),
                BlockPos.containing(from.maxX() - 0.01, from.maxY() - 0.01, from.maxZ() - 0.01))) {
            if (taken >= ERASE_BLOCKS) break;
            BlockState s = b.level.getBlockState(pos);
            if (s.isAir() || s.getDestroySpeed(b.level, pos) < 0 || b.level.getBlockEntity(pos) != null) continue;
            if (!Casters.mayEdit(b.ctx, pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState())) continue;
            b.level.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            taken++;
        }
        Vec3 c = new Vec3(from.cx(), from.cy(), from.cz());
        b.level.sendParticles(ParticleTypes.REVERSE_PORTAL, c.x, c.y, c.z, 40, 0.4, 0.4, 0.4, 0.15);
        b.level.sendParticles(ParticleTypes.END_ROD, c.x, c.y, c.z, 12, 0.1, 0.1, 0.1, 0.2);
        RelicSounds.play(b.level, c.x, c.y, c.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.8f, 0.4f);
        RelicSounds.play(b.level, c.x, c.y, c.z, CornerstoneSounds.BARRIER.end(), SoundSource.PLAYERS, 0.8f, 1.6f);
    }

    static void end(ForceBox b, boolean shatter) {
        if (!BOXES.remove(b)) return;
        Vec3 c = new Vec3(b.box.cx(), b.box.cy(), b.box.cz());
        if (shatter) {
            b.level.sendParticles(ParticleTypes.END_ROD, c.x, c.y, c.z, 10, (b.box.maxX() - b.box.minX()) / 3, (b.box.maxY() - b.box.minY()) / 3,
                    (b.box.maxZ() - b.box.minZ()) / 3, 0.02);
            RelicSounds.play(b.level, c.x, c.y, c.z, CornerstoneSounds.BARRIER.end(), SoundSource.PLAYERS, 0.8f, 1.4f);
        }
        sync(b.level);
    }

    // --- the encase payload ----------------------------------------------------------------------------------

    /** The encase payload: a tight box round what it hits, for a moment. Never a boss, never a friend. */
    public static void encase(CastContext ctx, LivingEntity target, EffectSpec e) {
        if (target == ctx.caster() || !target.isAlive() || EffectPrimitives.boss(target) || !Allies.foe(ctx.caster(), target)) return;
        for (ForceBox b : BOXES) if (b.small && b.captives.contains(target.getUUID())) return;
        BarrierSpec spec = BarrierSpec.of(ctx.genome().signature().rite());
        ForceBox b = boxAround(ctx, spec, List.of(target), 0.05, true, 1);
        if (b != null) b.until = ctx.level().getGameTime() + Math.round(e.num("seconds", BarrierRite.ENCASE_SECONDS) * 20);
    }

    /** Whether {@code e} is held in a box of force (for code that roots or slows it). */
    public static boolean boxed(LivingEntity e) {
        for (ForceBox b : BOXES) if (b.captives.contains(e.getUUID())) return true;
        return false;
    }

    // --- lifecycle -------------------------------------------------------------------------------------------

    /** A box's captive can't pearl or chorus its way out. */
    @SubscribeEvent
    public static void teleport(EntityTeleportEvent event) {
        if (event instanceof EntityTeleportEvent.EnderPearl || event instanceof EntityTeleportEvent.ChorusFruit) {
            if (event.getEntity() instanceof LivingEntity e && boxed(e)) event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void died(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof Player p) || event.isCanceled()) return;
        for (ForceBox b : BOXES) if (b.owner.equals(p.getUUID())) end(b, true);
    }

    @SubscribeEvent
    public static void loggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        for (ForceBox b : BOXES) if (b.owner.equals(id)) end(b, false);
        LAST_CAST.remove(id);
    }

    @SubscribeEvent
    public static void changedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        UUID id = event.getEntity().getUUID();
        for (ForceBox b : BOXES) if (b.owner.equals(id)) end(b, false);
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent event) {
        BOXES.clear();
        LAST_CAST.clear();
        SHOWN.clear();
    }

    // --- sync ------------------------------------------------------------------------------------------------

    /** Tells the players in {@code level} near any box what boxes stand there now. */
    static void sync(ServerLevel level) {
        List<BarrierPacket.Entry> entries = new ArrayList<>();
        for (ForceBox b : BOXES) {
            if (b.level != level) continue;
            entries.add(new BarrierPacket.Entry(b.id, (float) b.box.minX(), (float) b.box.minY(), (float) b.box.minZ(), (float) b.box.maxX(),
                    (float) b.box.maxY(), (float) b.box.maxZ(), color(b), (b.crushing() ? 1 : 0) | (b.layers > 1 ? 2 : 0) | (b.small ? 4 : 0)));
        }
        if (entries.isEmpty() && !SHOWN.remove(level)) return;
        if (!entries.isEmpty()) SHOWN.add(level);
        BarrierPacket packet = new BarrierPacket(entries);
        for (ServerPlayer p : level.players()) {
            boolean near = entries.isEmpty();
            for (BarrierPacket.Entry e : entries) {
                if (p.distanceToSqr((e.x0() + e.x1()) / 2, (e.y0() + e.y1()) / 2, (e.z0() + e.z1()) / 2) < VIEW * VIEW) {
                    near = true;
                    break;
                }
            }
            if (near) ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), packet);
        }
    }

    static int color(ForceBox b) {
        if (b.crushing()) return CRUSH_RGB;
        List<String> el = b.ctx.genome().elements();
        return el.isEmpty() ? FORCE_RGB : com.jams.relicforge.core.visual.ColorMath.mix(ElementStyle.of(el.get(0)).color(), FORCE_RGB, 0.5f);
    }

    static BoxMath.Box of(AABB a) {
        return new BoxMath.Box(a.minX, a.minY, a.minZ, a.maxX, a.maxY, a.maxZ);
    }

    static AABB aabb(BoxMath.Box b) {
        return new AABB(b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ());
    }

    private static double volume(AABB a) {
        return a.getXsize() * a.getYsize() * a.getZsize();
    }
}
