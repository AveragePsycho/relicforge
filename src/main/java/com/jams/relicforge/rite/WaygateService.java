package com.jams.relicforge.rite;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.cast.PressBindings;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.gate.GateSpec;
import com.jams.relicforge.core.gate.GateTurn;
import com.jams.relicforge.core.gate.GatesPanel;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.rite.WaygateRite;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.dimension.DimensionTravel;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.VfxPacket;
import com.jams.relicforge.rite.WaygateSavedData.Checkpoint;
import com.jams.relicforge.rite.WaygateSavedData.Keeper;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.PortalInfo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.ITeleporter;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.server.ServerLifecycleHooks;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * The waygate rite in play (core.rite.WaygateRite, rf63): each player has at most one pair of gates.
 * The first cast opens a gate where they aim, which waits a while for its twin; the second opens the
 * twin if it's close enough, and from then until the pair closes, whoever the rite lets through and
 * steps into either gate comes out of the other. Walking out of a gate is needed before one takes you
 * again, so nobody bounces. Cast pairs live in memory only: they close when their owner leaves.
 *
 * <p>Since rf67 a gate is drawn as a real portal ({@code WorldFx.portal}): an upright oval facing the
 * way its caster looked, a thin slit while it waits for its twin, opening wide once they're linked.
 *
 * <p>rf118 ({@link GateSpec}): gates are doorways. Whoever walks into one comes out of the other facing
 * out of it, still moving, and arrows, bolts and dropped items pass too. A Fabled relic keeps a
 * checkpoint ({@link WaygateSavedData}), set on its relic panel (the G key); sneak-cast, or the panel,
 * opens a gate in front of you whose twin stands on the checkpoint, at any distance. A Mythic relic
 * keeps several and gives each a permanent portal to another, open with nobody casting, so a world can
 * be stitched together. The motifs: slingshot throws whoever steps out, far shore lets gates home and
 * portals cross dimensions, waystation gives you and your allies a breather as you step out.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class WaygateService {
    private WaygateService() {}

    /** How long a lone first gate waits for its twin, in ticks. */
    static final long FIRST_GATE_TICKS = 600;
    /** Half the width of a gate's mouth, and its height. */
    static final double HALF_WIDTH = 0.6, HEIGHT = 2.0;
    /** How the portal is drawn: half width and half height of the oval, open and while waiting. */
    static final float DRAWN_HALF_WIDTH = 0.72f, DRAWN_HALF_HEIGHT = 1.15f, WAITING_HALF_WIDTH = 0.16f;
    /** Ticks between repeats of the portal packet (the client holds each for 20). */
    static final int REDRAW = 8;
    /** A permanent portal works and is drawn only with a player this close (blocks). */
    static final double NETWORK_AWAKE = 64;
    /** How long a fling keeps its walker safe from the landing, in ticks. */
    static final long FLING_TICKS = 100;
    /** How far in front of you a gate home opens from the panel. */
    static final double PANEL_GATE = 2.5;

    /** What a gate looks like: its relic's colours. */
    record Look(long seed, int rarity, String delivery, List<String> elements) {
        static Look of(RelicGenome g) {
            return new Look(g.seed(), g.rarity().ordinal(), g.delivery(), g.elements());
        }

        static Look of(Keeper k) {
            return new Look(k.relic(), k.rarity(), k.delivery(), k.elements());
        }
    }

    static final class Pair {
        final UUID owner;
        final Look look;
        final GateSpec spec;
        final ResourceKey<Level> dimension;
        final Vec3 a, aFacing;
        @Nullable ResourceKey<Level> bDimension;
        @Nullable Vec3 b, bFacing;
        /** The twin stands on a checkpoint (a gate home). */
        boolean homeward;
        long closesAt;

        Pair(UUID owner, Look look, GateSpec spec, ResourceKey<Level> dimension, Vec3 a, Vec3 aFacing, long closesAt) {
            this.owner = owner;
            this.look = look;
            this.spec = spec;
            this.dimension = dimension;
            this.a = a;
            this.aFacing = aFacing;
            this.closesAt = closesAt;
        }

        boolean linked() {
            return b != null;
        }
    }

    private static final Map<UUID, Pair> PAIRS = new ConcurrentHashMap<>();
    /** Whoever came out of a gate and hasn't stepped clear of every mouth yet. */
    private static final Set<UUID> HELD = ConcurrentHashMap.newKeySet();
    /** Who a slingshot threw, until when (server tick) their landing can't hurt them. */
    private static final Map<UUID, Long> FLUNG = new ConcurrentHashMap<>();
    private static long ticks;

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (ctx.caster() instanceof ServerPlayer p && !ctx.echo() && ctx.depth() == 0) castBy(ctx, p, rite);
            return Targeting.Hit.none();
        }

        @Override
        public List<CastBindings.Action> actions(ServerPlayer player, RelicGenome genome, Rite rite) {
            GateSpec spec = GateSpec.of(rite, genome.rarity());
            Checkpoint home = spec.homeGates() ? home(WaygateSavedData.get(player.server), player.getUUID(), genome.seed()) : null;
            return WaygateRite.actions(home != null && reachable(player, home, spec));
        }

        @Override
        public Page panel(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, Map<String, String> view) {
            return WaygateService.panel(player, genome, rite, view);
        }

        @Override
        public void apply(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, PanelAction action, Map<String, String> view) {
            WaygateService.apply(player, genome, rite, action, view);
        }
    };

    // --- casting -------------------------------------------------------------------------------------

    static void castBy(CastContext ctx, ServerPlayer player, Rite rite) {
        GateSpec spec = GateSpec.of(rite, ctx.genome().rarity());
        remember(player, ctx.genome(), spec);
        String action = PressBindings.taken(player, ctx.genome());
        if (WaygateRite.HOME.equals(action)) {
            WaygateSavedData data = WaygateSavedData.get(player.server);
            Checkpoint home = home(data, player.getUUID(), ctx.genome().seed());
            if (home == null || !reachable(player, home, spec)) {
                tell(player, Component.translatable("message.relicforge.rite.waygate.no_home"));
                return;
            }
            Vec3 aim = Targeting.blockEnd(ctx, ctx.eye(), ctx.look(), Math.max(3, Math.min(ctx.profile().range(), 12)));
            gateHome(player, Look.of(ctx.genome()), spec, standing(ctx.level(), aim.subtract(ctx.look().scale(0.5))), flat(ctx.look()), home);
            return;
        }
        open(ctx, player, spec);
    }

    static void open(CastContext ctx, ServerPlayer player, GateSpec spec) {
        ServerLevel level = ctx.level();
        long now = level.getGameTime();
        Vec3 aim = Targeting.blockEnd(ctx, ctx.eye(), ctx.look(), Math.max(4, Math.min(ctx.profile().range(), 32)));
        Vec3 spot = standing(level, aim.subtract(ctx.look().scale(0.5)));
        Vec3 facing = flat(ctx.look());
        Pair pair = PAIRS.get(player.getUUID());
        boolean waiting = pair != null && !pair.linked() && pair.dimension.equals(level.dimension()) && now < pair.closesAt;
        if (!waiting) {
            shut(player.server, pair);
            pair = new Pair(player.getUUID(), Look.of(ctx.genome()), spec, level.dimension(), spot, facing, now + FIRST_GATE_TICKS);
            PAIRS.put(player.getUUID(), pair);
            tell(player, Component.translatable("message.relicforge.rite.waygate.first"));
        } else {
            if (pair.a.distanceTo(spot) > spec.range()) {
                tell(player, Component.translatable("message.relicforge.rite.waygate.too_far", spec.range()));
                return;
            }
            pair.b = spot;
            pair.bFacing = facing;
            pair.bDimension = level.dimension();
            pair.closesAt = now + spec.seconds() * 20L;
            tell(player, Component.translatable("message.relicforge.rite.waygate.linked", spec.seconds()));
            Visuals.tether(ctx, pair.a.add(0, 1, 0), spot.add(0, 1, 0));
        }
        draw(level, pair.look, pair.a, pair.aFacing, pair.linked());
        if (pair.b != null) draw(level, pair.look, pair.b, pair.bFacing, true);
        com.jams.relicforge.effect.RelicSounds.play(level, spot.x, spot.y, spot.z, SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.PLAYERS, 0.7f, 1.4f);
        com.jams.relicforge.effect.RelicSounds.play(level, spot.x, spot.y, spot.z, SoundEvents.PORTAL_TRIGGER, SoundSource.PLAYERS, 0.15f, 1.8f);
    }

    /** Opens a gate at {@code spot} whose twin stands on {@code home}, linked at once, replacing any open pair. */
    static void gateHome(ServerPlayer player, Look look, GateSpec spec, Vec3 spot, Vec3 facing, Checkpoint home) {
        ServerLevel level = player.serverLevel();
        ServerLevel far = player.server.getLevel(home.dimension());
        if (far == null) return;
        shut(player.server, PAIRS.get(player.getUUID()));
        Pair pair = new Pair(player.getUUID(), look, spec, level.dimension(), spot, facing, level.getGameTime() + spec.seconds() * 20L);
        pair.b = home.pos();
        pair.bFacing = home.facing();
        pair.bDimension = home.dimension();
        pair.homeward = true;
        PAIRS.put(player.getUUID(), pair);
        draw(level, look, spot, facing, true);
        draw(far, look, pair.b, pair.bFacing, true);
        tell(player, Component.translatable("message.relicforge.rite.waygate.homeward", spec.seconds()));
        com.jams.relicforge.effect.RelicSounds.play(level, spot.x, spot.y, spot.z, SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.PLAYERS, 0.8f, 1.1f);
        com.jams.relicforge.effect.RelicSounds.play(level, spot.x, spot.y, spot.z, SoundEvents.PORTAL_TRIGGER, SoundSource.PLAYERS, 0.2f, 1.4f);
        com.jams.relicforge.effect.RelicSounds.play(far, pair.b.x, pair.b.y, pair.b.z, SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.PLAYERS, 0.6f, 1.1f);
    }

    /** Shuts an open pair (if any) where it stands. */
    private static void shut(MinecraftServer server, @Nullable Pair pair) {
        if (pair == null) return;
        PAIRS.remove(pair.owner, pair);
        ServerLevel level = server.getLevel(pair.dimension);
        if (level != null) close(level, pair.look, pair.a, pair.aFacing);
        // A gate home's twin is a checkpoint, which stays where it is.
        ServerLevel bl = pair.bDimension == null ? null : server.getLevel(pair.bDimension);
        if (bl != null && pair.b != null && !pair.homeward) close(bl, pair.look, pair.b, pair.bFacing);
    }

    /** Where a gate stands near {@code at}: on the floor below it (a few blocks at most), in free space. */
    static Vec3 standing(ServerLevel level, Vec3 at) {
        BlockPos pos = BlockPos.containing(at);
        for (int i = 0; i < 6; i++, pos = pos.below()) {
            boolean free = level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()
                    && level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty();
            boolean floor = !level.getBlockState(pos.below()).getCollisionShape(level, pos.below()).isEmpty();
            if (free && floor) return Vec3.atBottomCenterOf(pos);
        }
        return at;
    }

    private static Vec3 flat(Vec3 look) {
        Vec3 f = new Vec3(look.x, 0, look.z);
        return f.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : f.normalize();
    }

    // --- checkpoints ---------------------------------------------------------------------------------

    /** Notes what this relic's portals need when nobody holds it (who may pass, its motifs, its colours). */
    static Keeper remember(ServerPlayer player, RelicGenome g, GateSpec spec) {
        WaygateSavedData data = WaygateSavedData.get(player.server);
        Keeper old = data.keeper(player.getUUID(), g.seed());
        Keeper k = new Keeper(player.getUUID(), g.seed(), old == null ? "" : old.home(), spec.passage(), spec.far(), spec.fling(), spec.rest(),
                g.rarity().ordinal(), g.delivery(), g.elements());
        data.keep(k);
        return k;
    }

    @Nullable
    static Checkpoint home(WaygateSavedData data, UUID owner, long relic) {
        List<Checkpoint> mine = data.of(owner, relic);
        if (mine.isEmpty()) return null;
        Keeper k = data.keeper(owner, relic);
        if (k != null) for (Checkpoint c : mine) if (c.key().equals(k.home())) return c;
        return mine.get(0);
    }

    /** Whether a gate can open from where the player stands to {@code c}. */
    static boolean reachable(ServerPlayer player, Checkpoint c, GateSpec spec) {
        if (player.server.getLevel(c.dimension()) == null) return false;
        if (c.dimension().equals(player.level().dimension())) return true;
        return spec.far() && !DimensionTravel.ours(player.level().dimension());
    }

    /** Why a checkpoint can't be set where the player stands, or null. */
    @Nullable
    static String setWhy(ServerPlayer player) {
        if (DimensionTravel.ours(player.level().dimension())) return "panel.relicforge.gates.not_here";
        if (player.isPassenger() || player.isSpectator()) return "panel.relicforge.gates.on_foot";
        return null;
    }

    // --- the relic panel's gates page (rf118) --------------------------------------------------------

    static Page panel(ServerPlayer player, RelicGenome genome, Rite rite, Map<String, String> view) {
        GateSpec spec = GateSpec.of(rite, genome.rarity());
        WaygateSavedData data = WaygateSavedData.get(player.server);
        Keeper k = remember(player, genome, spec);
        return GatesPanel.page(spec, open(player), points(player, data, genome, spec), k.home(), setWhy(player), view);
    }

    private static GatesPanel.Open open(ServerPlayer player) {
        Pair pair = PAIRS.get(player.getUUID());
        if (pair == null) return GatesPanel.Open.CLOSED;
        ServerLevel level = player.server.getLevel(pair.dimension);
        int left = level == null ? 0 : (int) Math.max(0, Math.ceil((pair.closesAt - level.getGameTime()) / 20.0));
        String state = pair.homeward ? GatesPanel.HOMEWARD : pair.linked() ? GatesPanel.LINKED : GatesPanel.WAITING;
        return new GatesPanel.Open(state, left);
    }

    private static List<GatesPanel.Point> points(ServerPlayer player, WaygateSavedData data, RelicGenome genome, GateSpec spec) {
        List<GatesPanel.Point> out = new ArrayList<>();
        for (Checkpoint c : data.of(player.getUUID(), genome.seed())) {
            double distance = c.dimension().equals(player.level().dimension()) ? Math.sqrt(c.pos().distanceToSqr(player.position())) : -1;
            BlockPos b = BlockPos.containing(c.pos());
            out.add(new GatesPanel.Point(c.key(), c.name(), c.dimension().location().getPath(), b.getX(), b.getY(), b.getZ(), distance,
                    c.target(), reachable(player, c, spec)));
        }
        return out;
    }

    static void apply(ServerPlayer player, RelicGenome genome, Rite rite, PanelAction action, Map<String, String> view) {
        GateSpec spec = GateSpec.of(rite, genome.rarity());
        WaygateSavedData data = WaygateSavedData.get(player.server);
        Keeper keeper = remember(player, genome, spec);
        List<GatesPanel.Point> points = points(player, data, genome, spec);
        GatesPanel.Change change = GatesPanel.apply(points, keeper.home(), action, view);
        if (change == null) return;
        // Whoever stands in a gate they've just made or turned on isn't swept off by it.
        HELD.add(player.getUUID());
        if (change.what().equals(GatesPanel.CLOSE)) {
            Pair pair = PAIRS.get(player.getUUID());
            if (pair != null) {
                shut(player.server, pair);
                tell(player, Component.translatable("message.relicforge.rite.waygate.closed"));
            }
            return;
        }
        if (change.what().equals(GatesPanel.ADD)) {
            if (points.size() >= spec.checkpoints() || setWhy(player) != null) return;
            Checkpoint c = data.add(player.getUUID(), genome.seed(), player.level().dimension(), Vec3.atBottomCenterOf(player.blockPosition()),
                    player.getYRot());
            if (points.isEmpty()) data.keep(keeper.homed(c.key()));
            view.put(GatesPanel.POINT, c.key());
            marked(player.serverLevel(), Look.of(genome), c);
            tell(player, Component.translatable("message.relicforge.rite.waygate.checkpoint_set"));
            return;
        }
        Checkpoint c = data.get(player.getUUID(), genome.seed(), change.key());
        if (c == null) return;
        switch (change.what()) {
            case GatesPanel.NAME -> data.replace(c, c.named(change.value()));
            case GatesPanel.TARGET -> {
                if (!spec.network()) return;
                Checkpoint to = change.value().isEmpty() ? null : data.get(player.getUUID(), genome.seed(), change.value());
                if (to != null && !spec.far() && !to.dimension().equals(c.dimension())) return;
                data.replace(c, c.leading(change.value()));
                // A new portal is two-way unless its far end already leads somewhere.
                if (to != null && to.target().isEmpty()) data.replace(to, to.leading(c.key()));
                tell(player, Component.translatable(to == null ? "message.relicforge.rite.waygate.portal_shut" : "message.relicforge.rite.waygate.portal_open"));
            }
            case GatesPanel.HOME -> data.keep(keeper.homed(c.key()));
            case GatesPanel.OPEN -> {
                if (!reachable(player, c, spec)) return;
                Vec3 facing = flat(player.getLookAngle());
                Vec3 spot = standing(player.serverLevel(), player.position().add(facing.scale(PANEL_GATE)).add(0, 0.5, 0));
                gateHome(player, Look.of(genome), spec, spot, facing, c);
            }
            case GatesPanel.MOVE -> {
                if (setWhy(player) != null) return;
                close(player.server, Look.of(genome), c);
                Checkpoint moved = c.moved(player.level().dimension(), Vec3.atBottomCenterOf(player.blockPosition()), player.getYRot());
                data.replace(c, moved);
                if (!spec.far()) unlinkAcross(data, moved);
                marked(player.serverLevel(), Look.of(genome), moved);
                tell(player, Component.translatable("message.relicforge.rite.waygate.checkpoint_moved"));
            }
            case GatesPanel.REMOVE -> {
                close(player.server, Look.of(genome), c);
                data.remove(c);
                if (c.key().equals(keeper.home())) data.keep(keeper.homed(""));
                tell(player, Component.translatable("message.relicforge.rite.waygate.checkpoint_removed"));
            }
            default -> {}
        }
    }

    /** Portals to or from {@code c} that now cross dimensions, which a relic without far shore can't hold. */
    private static void unlinkAcross(WaygateSavedData data, Checkpoint c) {
        for (Checkpoint o : data.of(c.owner(), c.relic())) {
            Checkpoint now = data.get(o.owner(), o.relic(), o.key());
            if (now == null) continue;
            if (now.key().equals(c.key())) {
                Checkpoint to = now.target().isEmpty() ? null : data.get(c.owner(), c.relic(), now.target());
                if (to != null && !to.dimension().equals(now.dimension())) data.replace(now, now.leading(""));
            } else if (now.target().equals(c.key()) && !now.dimension().equals(c.dimension())) {
                data.replace(now, now.leading(""));
            }
        }
    }

    private static void marked(ServerLevel level, Look look, Checkpoint c) {
        draw(level, look, c.pos(), c.facing(), false);
        com.jams.relicforge.effect.RelicSounds.play(level, c.pos().x, c.pos().y, c.pos().z, SoundEvents.RESPAWN_ANCHOR_SET_SPAWN, SoundSource.PLAYERS, 0.8f, 1.3f);
    }

    private static void close(MinecraftServer server, Look look, Checkpoint c) {
        ServerLevel level = server.getLevel(c.dimension());
        if (level != null) close(level, look, c.pos(), c.facing());
    }

    // --- every tick ----------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        ticks++;
        Set<UUID> seen = new HashSet<>(), sent = new HashSet<>();
        Iterator<Map.Entry<UUID, Pair>> it = PAIRS.entrySet().iterator();
        while (it.hasNext()) {
            Pair pair = it.next().getValue();
            ServerLevel level = server.getLevel(pair.dimension);
            ServerLevel bl = pair.bDimension == null ? null : server.getLevel(pair.bDimension);
            ServerPlayer owner = server.getPlayerList().getPlayer(pair.owner);
            if (level == null || owner == null || level.getGameTime() >= pair.closesAt || (pair.linked() && bl == null)) {
                it.remove();
                if (level != null) close(level, pair.look, pair.a, pair.aFacing);
                if (bl != null && pair.b != null && !pair.homeward) close(bl, pair.look, pair.b, pair.bFacing);
                if (owner != null && pair.linked()) tell(owner, Component.translatable("message.relicforge.rite.waygate.closed"));
                continue;
            }
            long t = level.getGameTime();
            if (t % REDRAW == 0) draw(level, pair.look, pair.a, pair.aFacing, pair.linked());
            if (bl != null && pair.b != null && t % REDRAW == REDRAW / 2) draw(bl, pair.look, pair.b, pair.bFacing, true);
            if (t % 80 == 0) hum(level, pair.a);
            if (bl != null && pair.b != null && t % 80 == 40) hum(bl, pair.b);
            if (!pair.linked()) continue;
            Gate a = new Gate(level, pair.a, pair.aFacing), b = new Gate(bl, pair.b, pair.bFacing);
            Rules rules = new Rules(pair.owner, owner, pair.spec.passage(), pair.spec.fling(), pair.spec.rest(), pair.look);
            pass(a, b, rules, seen, sent);
            pass(b, a, rules, seen, sent);
        }
        network(server, seen, sent);
        HELD.retainAll(seen);
        HELD.addAll(sent);
        if (!FLUNG.isEmpty()) FLUNG.values().removeIf(until -> until < ticks);
    }

    /** The permanent portals (Mythic): drawn while someone is near, passing whoever they let through. */
    private static void network(MinecraftServer server, Set<UUID> seen, Set<UUID> sent) {
        WaygateSavedData data = WaygateSavedData.get(server);
        for (Checkpoint c : data.all()) {
            ServerLevel level = server.getLevel(c.dimension());
            if (level == null || !level.isLoaded(BlockPos.containing(c.pos()))) continue;
            if (level.getNearestPlayer(c.pos().x, c.pos().y, c.pos().z, NETWORK_AWAKE, false) == null) continue;
            Keeper k = data.keeper(c.owner(), c.relic());
            if (k == null) continue;
            Checkpoint to = c.target().isEmpty() ? null : data.get(c.owner(), c.relic(), c.target());
            ServerLevel tl = to == null ? null : server.getLevel(to.dimension());
            if (tl != null && !k.far() && tl != level) tl = null;
            long t = level.getGameTime();
            // Spread the redraws so a network's packets don't all go out on one tick.
            // A gate home standing open on it draws it wide itself: a slit drawn too would make it pulse.
            if ((t + (c.key().hashCode() & 7)) % REDRAW == 0 && !homewardTo(c)) draw(level, Look.of(k), c.pos(), c.facing(), tl != null);
            if (tl != null && (t + (c.key().hashCode() & 63)) % 80 == 0) hum(level, c.pos());
            if (tl == null) continue;
            pass(new Gate(level, c.pos(), c.facing()), new Gate(tl, to.pos(), to.facing()),
                    new Rules(c.owner(), server.getPlayerList().getPlayer(c.owner()), k.passage(), k.fling(), k.rest(), Look.of(k)), seen, sent);
        }
    }

    /** Whether an open gate home has its twin on {@code c}. */
    private static boolean homewardTo(Checkpoint c) {
        for (Pair p : PAIRS.values()) {
            if (p.homeward && p.b != null && c.dimension().equals(p.bDimension) && p.b.distanceToSqr(c.pos()) < 0.01) return true;
        }
        return false;
    }

    record Gate(ServerLevel level, Vec3 pos, Vec3 facing) {
        AABB mouth() {
            return new AABB(pos.x - HALF_WIDTH, pos.y, pos.z - HALF_WIDTH, pos.x + HALF_WIDTH, pos.y + HEIGHT, pos.z + HALF_WIDTH);
        }
    }

    /** Whose gates these are and what they do to whoever steps through. */
    record Rules(UUID ownerId, @Nullable ServerPlayer owner, String passage, double fling, int rest, Look look) {}

    /** Sends whoever just stepped into {@code from} out of {@code to}. */
    private static void pass(Gate from, Gate to, Rules rules, Set<UUID> seen, Set<UUID> sent) {
        boolean sameLevel = from.level() == to.level();
        for (Entity e : from.level().getEntities((Entity) null, from.mouth(), e -> mayPass(rules, e))) {
            seen.add(e.getUUID());
            if (HELD.contains(e.getUUID()) || sent.contains(e.getUUID())) continue;
            // Arrows and bolts only fly within one world.
            if (e instanceof Projectile && !sameLevel) continue;
            if (send(e, from, to, rules)) sent.add(e.getUUID());
        }
    }

    static boolean mayPass(Rules rules, Entity e) {
        if (!e.isAlive() || e.isSpectator() || e.isPassenger() || e.isVehicle()) return false;
        if (e instanceof ItemEntity) return true;
        if (e instanceof Projectile p) {
            // An arrow stuck in the floor stays where it is.
            if (p.getDeltaMovement().lengthSqr() < 0.01) return false;
            Entity shooter = p.getOwner();
            return rules.passage().equals(WaygateRite.ANYONE) || (shooter instanceof LivingEntity l && mayPass(rules, l));
        }
        return e instanceof LivingEntity l && mayPass(rules.ownerId(), rules.owner(), l, rules.passage());
    }

    static boolean mayPass(UUID ownerId, @Nullable ServerPlayer owner, LivingEntity e, String passage) {
        if (!e.isAlive() || e.isSpectator() || e.isPassenger() || EffectPrimitives.boss(e)) return false;
        if (e.getUUID().equals(ownerId)) return true;
        return switch (passage) {
            case WaygateRite.ANYONE -> true;
            case WaygateRite.ALLIES -> friend(ownerId, owner, e);
            default -> false;
        };
    }

    /** One of the owner's own: a teammate, a pet, a thrall or a dominated creature (the last needs them here). */
    public static boolean friend(UUID ownerId, @Nullable ServerPlayer owner, LivingEntity e) {
        if (e.getUUID().equals(ownerId)) return true;
        if (e instanceof TamableAnimal pet && ownerId.equals(pet.getOwnerUUID())) return true;
        if (e instanceof com.jams.relicforge.entity.Facsimile f && ownerId.equals(f.thrallOwner())) return true;
        return owner != null && (owner.isAlliedTo(e) || DominionService.serves(e, owner));
    }

    /** Moves {@code e} from one gate to the other, turned to walk out of it. False if it couldn't go. */
    private static boolean send(Entity e, Gate from, Gate to, Rules rules) {
        double deg = GateTurn.degrees(from.facing().x, from.facing().z, to.facing().x, to.facing().z);
        Vec3 was = e.position();
        Vec3 off = was.subtract(from.pos());
        double[] o = GateTurn.turn(off.x, off.z, deg);
        o = GateTurn.clamp(o[0], o[1], HALF_WIDTH * 0.7);
        // Creatures land on the far gate's floor; what flies keeps its height in the mouth.
        double y = to.pos().y + (e instanceof LivingEntity ? 0 : Math.max(0, Math.min(HEIGHT - 0.3, off.y)));
        Vec3 dest = new Vec3(to.pos().x + o[0], y, to.pos().z + o[1]);
        // A player's motion lives on their client: what the server has is how far they moved last tick.
        Vec3 v = e instanceof ServerPlayer p ? p.position().subtract(p.xo, p.yo, p.zo) : e.getDeltaMovement();
        boolean throwable = e instanceof LivingEntity;
        double[] out = GateTurn.exit(v.x, v.y, v.z, deg, to.facing().x, to.facing().z, throwable ? rules.fling() : 0);
        Vec3 motion = new Vec3(out[0], out[1], out[2]);
        float yaw = (float) (e.getYRot() + deg);

        Entity arrived = e;
        if (e instanceof ServerPlayer p) {
            p.teleportTo(to.level(), dest.x, dest.y, dest.z, yaw, p.getXRot());
            p.setDeltaMovement(motion);
            p.connection.send(new ClientboundSetEntityMotionPacket(p));
        } else if (from.level() == to.level()) {
            e.teleportTo(dest.x, dest.y, dest.z);
            e.setYRot(yaw);
            e.setYHeadRot(yaw);
            e.setDeltaMovement(motion);
            e.hurtMarked = true;
        } else {
            to.level().getChunk(BlockPos.containing(dest));
            arrived = e.changeDimension(to.level(), new ITeleporter() {
                @Override
                public PortalInfo getPortalInfo(Entity entity, ServerLevel destWorld, Function<ServerLevel, PortalInfo> defaultPortalInfo) {
                    return new PortalInfo(dest, motion, yaw, entity.getXRot());
                }

                @Override
                public boolean playTeleportSound(ServerPlayer player, ServerLevel sourceWorld, ServerLevel destWorld) {
                    return false;
                }
            });
            if (arrived == null) return false;
        }
        arrived.fallDistance = 0;
        if (arrived instanceof LivingEntity living) {
            if (rules.fling() > 0) FLUNG.put(living.getUUID(), ticks + FLING_TICKS);
            if (rules.rest() > 0 && friend(rules.ownerId(), rules.owner(), living)) {
                living.addEffect(new MobEffectInstance(MobEffects.REGENERATION, rules.rest() * 20, 0, false, true));
                living.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, rules.rest() * 20, 0, false, true));
            }
        }
        // Small things slip through quietly; creatures make the gate ring.
        if (arrived instanceof LivingEntity) {
            portal(from.level(), rules.look(), VfxPacket.Kind.BLINK, was, was, 0.8f, 1);
            portal(to.level(), rules.look(), VfxPacket.Kind.BLINK, arrived.position(), arrived.position(), 0.8f, 1);
            com.jams.relicforge.effect.RelicSounds.play(from.level(), was.x, was.y, was.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.6f, 1.6f);
            com.jams.relicforge.effect.RelicSounds.play(to.level(), dest.x, dest.y, dest.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.6f,
                    rules.fling() > 0 ? 0.8f : 1.2f);
        }
        return true;
    }

    /** A slingshot's walker lands softly while the throw lasts. */
    @SubscribeEvent
    public static void onFall(LivingFallEvent event) {
        Long until = FLUNG.get(event.getEntity().getUUID());
        if (until == null) return;
        if (until >= ticks) event.setDistance(0);
        FLUNG.remove(event.getEntity().getUUID());
    }

    // --- drawing ---------------------------------------------------------------------------------------

    /** The portal's middle: its oval stands on the gate's floor. */
    private static Vec3 middle(Vec3 gate) {
        return gate.add(0, DRAWN_HALF_HEIGHT + 0.05, 0);
    }

    private static void draw(ServerLevel level, Look look, Vec3 gate, Vec3 facing, boolean open) {
        Vec3 c = middle(gate);
        portal(level, look, VfxPacket.Kind.PORTAL, c, c.add(facing), open ? DRAWN_HALF_WIDTH : WAITING_HALF_WIDTH, DRAWN_HALF_HEIGHT);
    }

    /** A low hum now and then, so an open gate can be heard round a corner. */
    private static void hum(ServerLevel level, Vec3 gate) {
        com.jams.relicforge.effect.RelicSounds.play(level, gate.x, gate.y + 1, gate.z, SoundEvents.PORTAL_AMBIENT, SoundSource.AMBIENT, 0.12f, 1.6f);
    }

    private static void close(ServerLevel level, Look look, Vec3 gate, Vec3 facing) {
        Vec3 c = middle(gate);
        portal(level, look, VfxPacket.Kind.PORTAL_CLOSE, c, c.add(facing), DRAWN_HALF_WIDTH, DRAWN_HALF_HEIGHT);
        com.jams.relicforge.effect.RelicSounds.play(level, gate.x, gate.y, gate.z, SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 0.6f, 1.5f);
    }

    /** One portal packet in a relic's colours (the relic itself may be far away: a permanent portal's often is). */
    private static void portal(ServerLevel level, Look look, VfxPacket.Kind kind, Vec3 a, Vec3 b, float radius, float strength) {
        ModNetwork.CHANNEL.send(PacketDistributor.NEAR.with(PacketDistributor.TargetPoint.p(a.x, a.y, a.z, 72, level.dimension())),
                new VfxPacket(kind, look.seed(), look.rarity(), look.delivery(), look.elements(), a, b, radius, strength));
    }

    private static void tell(ServerPlayer p, Component text) {
        p.displayClientMessage(text.copy().withStyle(ChatFormatting.DARK_AQUA), true);
    }
}
