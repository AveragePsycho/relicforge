package com.jams.relicforge.fate;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.cast.PressBindings;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.fate.FateSpec;
import com.jams.relicforge.core.fate.Knot;
import com.jams.relicforge.core.fate.Loom;
import com.jams.relicforge.core.fate.LoomPanel;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.FateweaverRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.visual.PowerCue;
import com.jams.relicforge.effect.AfflictionService;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.juice.Juice;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.rite.Aim;
import com.jams.relicforge.rite.RiteHandler;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.summon.ThrallService;
import com.jams.relicforge.support.Allies;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHealEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The Fateweaver rite in play (core.rite.FateweaverRite, cornerstone 43). The loom (core.fate.Loom) lives on the relic
 * stack; the threads, the loose end in a weaver's hand and the doomed live in memory for their few seconds:
 * <ul>
 *   <li>a blow on a creature tied to another lands a share on the other ({@link #hurt}), never back again;</li>
 *   <li>a creature tied to a block is held within reach of it, or reeled into it when it's a hazard ({@link #tick});</li>
 *   <li>a doomed creature can't be healed and takes blows a little harder ({@link #heal}, {@link #doomed}).</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class FateService {
    private FateService() {}

    /** On the relic stack: its loom as JSON (core.fate.Loom). */
    public static final String TAG = "RelicLoom";
    public static final int FATE_RGB = LoomPanel.FATE_RGB, DOOM_RGB = LoomPanel.DOOM_RGB;
    /** A loose end waits this long for its other end. */
    static final int LOOSE_TICKS = 200;
    /** A thread between two creatures snaps past this many blocks. */
    static final double SNAP = 48;
    /** Threads a bearer's knot payloads hold at once. */
    static final int KNOT_TIES = 3;

    /** One thread: from creature {@code a} to creature {@code b}, or to the point {@code anchor} (a hazard drags). */
    static final class Thread {
        final UUID owner;
        final long relic;
        final RelicGenome genome;
        final UUID a;
        @Nullable final UUID b;
        @Nullable final Vec3 anchor;
        final boolean hazard;
        final double share, length;
        final long made, until;
        final net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dim;
        final boolean payload;

        Thread(UUID owner, RelicGenome genome, UUID a, @Nullable UUID b, @Nullable Vec3 anchor, boolean hazard, double share, double length,
               long made, long until, net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dim, boolean payload) {
            this.owner = owner;
            this.relic = genome.seed();
            this.genome = genome;
            this.a = a;
            this.b = b;
            this.anchor = anchor;
            this.hazard = hazard;
            this.share = share;
            this.length = length;
            this.made = made;
            this.until = until;
            this.dim = dim;
            this.payload = payload;
        }

        boolean holds(UUID e) {
            return a.equals(e) || e.equals(b);
        }

        @Nullable
        UUID other(UUID e) {
            return a.equals(e) ? b : e.equals(b) ? a : null;
        }
    }

    private static final List<Thread> THREADS = new ArrayList<>();
    /** A weaver's loose end: the creature picked first, and until when it waits. */
    record Loose(UUID creature, long until) {}

    private static final Map<UUID, Loose> LOOSE = new ConcurrentHashMap<>();
    /** Doomed creatures: until when (game time). */
    private static final Map<UUID, Long> DOOMED = new ConcurrentHashMap<>();
    /** A bearer's knot payload: the last creature it knotted, and when. */
    record Knotted(UUID creature, long at) {}

    private static final Map<UUID, Knotted> KNOTTED = new ConcurrentHashMap<>();
    /** Set while a shared blow lands, so it never comes back across another thread. */
    private static boolean sharing;

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (ctx.caster() instanceof ServerPlayer p && !ctx.echo() && ctx.depth() == 0) castBy(ctx, p, rite);
            return Targeting.Hit.none();
        }

        @Override
        public Component refusal(ServerPlayer player, RelicGenome genome, Rite rite, @Nullable String action) {
            ItemStack stack = ThrallService.relicStack(player, genome.seed());
            if (stack.isEmpty()) return null;
            return why(CastContext.of(player, genome, 1.0), player, FateSpec.of(rite), read(stack), action);
        }

        @Override
        public List<CastBindings.Action> actions(ServerPlayer player, RelicGenome genome, Rite rite) {
            return FateweaverRite.actions(count(player.getUUID(), genome.seed()) > 0);
        }

        @Override
        public Page panel(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, Map<String, String> view) {
            return LoomPanel.page(read(stack), FateSpec.of(rite), describe(player, genome.seed()));
        }

        @Override
        public void apply(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, PanelAction action, Map<String, String> view) {
            Loom loom = read(stack);
            LoomPanel.Result r = LoomPanel.apply(loom, FateSpec.of(rite), action);
            if (r.change() != null && r.change().what().equals(LoomPanel.LET_GO)) {
                List<Thread> mine = owned(player.getUUID(), genome.seed());
                int i = r.change().index();
                if (i >= 0 && i < mine.size()) {
                    THREADS.remove(mine.get(i));
                    RelicSounds.play(player.level(), player.getX(), player.getY(), player.getZ(), SoundEvents.WOOL_BREAK, SoundSource.PLAYERS, 0.6f, 1.4f);
                    sync(player);
                }
            }
            if (!r.after().equals(loom)) write(stack, r.after());
        }
    };

    // --- the relic's state -----------------------------------------------------------------------------------

    public static Loom read(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null || !tag.contains(TAG) ? Loom.EMPTY : Loom.fromJson(tag.getString(TAG));
    }

    public static void write(ItemStack stack, Loom loom) {
        stack.getOrCreateTag().putString(TAG, loom.toJson());
    }

    /** Threads of {@code owner}'s relic {@code relic}, oldest first. */
    static List<Thread> owned(UUID owner, long relic) {
        List<Thread> out = new ArrayList<>();
        for (Thread t : THREADS) if (t.owner.equals(owner) && t.relic == relic && !t.payload) out.add(t);
        return out;
    }

    static int count(UUID owner, long relic) {
        return owned(owner, relic).size();
    }

    // --- casting ---------------------------------------------------------------------------------------------

    /** Why this press would do nothing (nothing to tie, no thread to cut), or null. Side-effect free. */
    @Nullable
    static Component why(CastContext ctx, ServerPlayer p, FateSpec spec, Loom loom, @Nullable String action) {
        if (FateweaverRite.CUT.equals(action)) {
            LivingEntity aimed = Aim.creature(ctx, spec.reach());
            return aimed != null && tied(p.getUUID(), ctx.genome().seed(), aimed.getUUID()) ? null
                    : Component.translatable("message.relicforge.rite.fateweaver.cut_none");
        }
        Knot k = loom.laid(spec);
        LivingEntity aimed = Aim.creature(ctx, spec.reach());
        if (aimed != null && !tieable(p, aimed)) aimed = null;
        if (k.pattern()) {
            if (aimed == null) return Component.translatable("message.relicforge.rite.fateweaver.tie_none");
            if (k == Knot.NOOSE && (EffectPrimitives.boss(aimed) || nearestHazard(ctx.level(), aimed.blockPosition()) == null))
                return Component.translatable("message.relicforge.rite.fateweaver.noose_none");
            return null;
        }
        LivingEntity loose = loose(p);
        if (loose == null) return aimed == null ? Component.translatable("message.relicforge.rite.fateweaver.tie_none") : null;
        if (aimed != null && aimed != loose) return null;
        if (aimed == null && !EffectPrimitives.boss(loose) && Aim.block(ctx, spec.reach(), true) != null) return null;
        return Component.translatable("message.relicforge.rite.fateweaver.tie_none");
    }

    static void castBy(CastContext ctx, ServerPlayer p, Rite rite) {
        FateSpec spec = FateSpec.of(rite);
        ItemStack stack = ThrallService.relicStack(p, ctx.genome().seed());
        if (stack.isEmpty()) return;
        Loom loom = read(stack);
        String action = PressBindings.taken(p, ctx.genome());
        Component no = why(ctx, p, spec, loom, action);
        if (no != null) {
            Juice.refused(p, no.copy().withStyle(ChatFormatting.GRAY));
            return;
        }
        if (FateweaverRite.CUT.equals(action)) {
            cut(ctx, p, spec, Aim.creature(ctx, spec.reach()));
            return;
        }
        LivingEntity aimed = Aim.creature(ctx, spec.reach());
        if (aimed != null && !tieable(p, aimed)) aimed = null;
        double share = share(ctx.genome(), spec.share());
        Knot k = loom.laid(spec);
        switch (k) {
            case CHAIN, WEB -> pattern(ctx, p, spec, aimed, k, share);
            case NOOSE -> {
                Vec3 hazard = nearestHazard(ctx.level(), aimed.blockPosition());
                if (hazard != null) tie(ctx, p, spec, aimed, null, hazard, true, share);
            }
            default -> {
                LivingEntity loose = loose(p);
                Vec3 hand = Aim.hand(p);
                if (loose == null) {
                    LOOSE.put(p.getUUID(), new Loose(aimed.getUUID(), ctx.level().getGameTime() + LOOSE_TICKS));
                    Visuals.tether(ctx, hand, aimed.getBoundingBox().getCenter());
                    RelicSounds.play(ctx.level(), hand.x, hand.y, hand.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.7f, 1.6f);
                } else if (aimed != null && aimed != loose) {
                    LOOSE.remove(p.getUUID());
                    tie(ctx, p, spec, loose, aimed, null, false, share);
                } else {
                    BlockHitResult hit = Aim.block(ctx, spec.reach(), true);
                    if (hit == null) return;
                    LOOSE.remove(p.getUUID());
                    Anchor anchor = anchor(ctx.level(), hit);
                    tie(ctx, p, spec, loose, null, anchor.at, anchor.hazard, share);
                }
            }
        }
        sync(p);
    }

    /** This relic's share: its spec's, a quarter more with shared fate. */
    static double share(RelicGenome g, double base) {
        return Math.min(1, base + (g.activeMotifs().contains(FateweaverRite.SHARED_FATE) ? FateweaverRite.SHARED_FATE_BONUS : 0));
    }

    /** Whether {@code p} may tie {@code e}: a creature that isn't theirs, a player only where PvP allows. */
    static boolean tieable(ServerPlayer p, LivingEntity e) {
        if (e == p || !e.isAlive() || e.isSpectator() || e instanceof ArmorStand) return false;
        return e instanceof Player ? Allies.pvp(p, e) : !Allies.of(p, e);
    }

    /** The weaver's loose end, if it still waits (alive, near, in time). */
    @Nullable
    static LivingEntity loose(ServerPlayer p) {
        Loose l = LOOSE.get(p.getUUID());
        if (l == null) return null;
        Entity e = p.serverLevel().getEntity(l.creature());
        if (!(e instanceof LivingEntity le) || !le.isAlive() || p.level().getGameTime() > l.until() || le.distanceTo(p) > SNAP) {
            LOOSE.remove(p.getUUID());
            return null;
        }
        return le;
    }

    /** A new thread of {@code p}'s relic; the oldest snaps when it holds too many. */
    static void tie(CastContext ctx, ServerPlayer p, FateSpec spec, LivingEntity a, @Nullable LivingEntity b, @Nullable Vec3 anchor,
                    boolean hazard, double share) {
        if (b == null && EffectPrimitives.boss(a)) return; // bosses aren't dragged about
        long now = ctx.level().getGameTime();
        List<Thread> mine = owned(p.getUUID(), ctx.genome().seed());
        while (mine.size() >= spec.ties() && !mine.isEmpty()) THREADS.remove(mine.remove(0));
        THREADS.add(new Thread(p.getUUID(), ctx.genome(), a.getUUID(), b == null ? null : b.getUUID(), anchor, hazard, share, spec.length(),
                now, now + spec.seconds() * 20L, ctx.level().dimension(), false));
        Vec3 from = a.getBoundingBox().getCenter(), to = b != null ? b.getBoundingBox().getCenter() : anchor;
        Visuals.tinted(ctx.level(), hazard ? 0xE0603A : FATE_RGB, PowerCue.SEAL, from, from, a.getBbWidth(), 0);
        if (b != null) Visuals.tinted(ctx.level(), FATE_RGB, PowerCue.SEAL, to, to, b.getBbWidth(), 0);
        RelicSounds.play(ctx.level(), from.x, from.y, from.z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.8f, 1.4f);
        RelicSounds.play(ctx.level(), to.x, to.y, to.z, SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 0.6f, 1.6f);
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/fateweaver");
    }

    /** A chain or a web, laid in one cast round {@code aimed}. */
    static void pattern(CastContext ctx, ServerPlayer p, FateSpec spec, LivingEntity aimed, Knot k, double share) {
        double reach = k == Knot.CHAIN ? Knot.CHAIN_REACH : Knot.WEB_REACH;
        List<LivingEntity> near = new ArrayList<>();
        near.add(aimed);
        for (LivingEntity e : ctx.level().getEntitiesOfClass(LivingEntity.class, aimed.getBoundingBox().inflate(reach),
                e -> e != aimed && tieable(p, e) && (e instanceof net.minecraft.world.entity.monster.Enemy || e instanceof Player
                        || (e instanceof net.minecraft.world.entity.Mob m && m.getTarget() == p)))) {
            near.add(e);
        }
        List<double[]> points = new ArrayList<>();
        for (LivingEntity e : near) points.add(new double[] {e.getX(), e.getY(), e.getZ()});
        int max = Math.min(spec.pattern(), spec.ties() + 1);
        if (k == Knot.CHAIN) {
            List<Integer> order = Loom.chain(points, max);
            for (int i = 0; i + 1 < order.size(); i++) tie(ctx, p, spec, near.get(order.get(i)), near.get(order.get(i + 1)), null, false, share);
        } else {
            for (int i : Loom.web(points, max)) tie(ctx, p, spec, aimed, near.get(i), null, false, share);
        }
        Vec3 c = aimed.getBoundingBox().getCenter();
        Visuals.tinted(ctx.level(), FATE_RGB, PowerCue.SIGIL_SWEEP, c, c, (float) reach * 0.6f, 0);
    }

    /** Where a thread to the block hit holds, and whether it drags. */
    record Anchor(Vec3 at, boolean hazard) {}

    /**
     * A block's anchor: a hazard (fire, lava, magma, a lit campfire, a cactus, berries, a wither rose, powder snow) drags
     * what's tied to it in; a side face over a drop of four or more pulls it over the edge; anything else just holds.
     */
    static Anchor anchor(ServerLevel level, BlockHitResult hit) {
        BlockPos pos = hit.getBlockPos();
        if (hazard(level, pos)) return new Anchor(Vec3.atCenterOf(pos), true);
        if (hazard(level, pos.above())) return new Anchor(Vec3.atCenterOf(pos.above()), true);
        Direction face = hit.getDirection();
        if (face.getAxis().isHorizontal()) {
            BlockPos beyond = pos.relative(face);
            if (level.getBlockState(beyond).isAir() && drop(level, beyond) >= 4) return new Anchor(Vec3.atCenterOf(beyond).add(0, -1.5, 0), true);
        }
        return new Anchor(hit.getLocation(), false);
    }

    static boolean hazard(ServerLevel level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        if (s.getFluidState().is(FluidTags.LAVA)) return true;
        if (s.is(BlockTags.FIRE) || s.is(Blocks.MAGMA_BLOCK) || s.is(Blocks.CACTUS) || s.is(Blocks.SWEET_BERRY_BUSH) || s.is(Blocks.WITHER_ROSE)
                || s.is(Blocks.POWDER_SNOW)) return true;
        return s.getBlock() instanceof CampfireBlock && s.getValue(CampfireBlock.LIT);
    }

    /** Air blocks straight down from {@code pos} (to eight, or to the void). */
    static int drop(ServerLevel level, BlockPos pos) {
        int n = 0;
        BlockPos.MutableBlockPos m = pos.mutable();
        while (n < 8 && m.getY() > level.getMinBuildHeight()) {
            m.move(Direction.DOWN);
            if (!level.getBlockState(m).getCollisionShape(level, m).isEmpty()) break;
            n++;
        }
        return m.getY() <= level.getMinBuildHeight() ? 8 : n;
    }

    /** The nearest hazard block within {@link Knot#NOOSE_REACH} of {@code from}, or null. */
    @Nullable
    static Vec3 nearestHazard(ServerLevel level, BlockPos from) {
        int r = (int) Knot.NOOSE_REACH;
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dy = -4; dy <= 4; dy++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    m.set(from.getX() + dx, from.getY() + dy, from.getZ() + dz);
                    double d = dx * dx + dy * dy + dz * dz;
                    if (d >= bestD || !level.isLoaded(m) || !hazard(level, m)) continue;
                    bestD = d;
                    best = m.immutable();
                }
            }
        }
        return best == null ? null : Vec3.atCenterOf(best);
    }

    // --- cutting and doom --------------------------------------------------------------------------------------

    static boolean tied(UUID owner, long relic, UUID creature) {
        for (Thread t : THREADS) if (t.owner.equals(owner) && t.relic == relic && t.holds(creature)) return true;
        return false;
    }

    /** Sneak-cast at a tied creature: its threads are cut and it's doomed (a boss only by a Mythic loom). */
    static void cut(CastContext ctx, ServerPlayer p, FateSpec spec, @Nullable LivingEntity aimed) {
        if (aimed == null) return;
        THREADS.removeIf(t -> t.owner.equals(p.getUUID()) && t.relic == ctx.genome().seed() && t.holds(aimed.getUUID()));
        boolean boss = EffectPrimitives.boss(aimed);
        int seconds = spec.doomSeconds(boss);
        Vec3 c = aimed.getBoundingBox().getCenter();
        Visuals.tinted(ctx.level(), DOOM_RGB, PowerCue.SPIRIT_CUT, c, c, aimed.getBbWidth(), 0);
        RelicSounds.play(ctx.level(), c.x, c.y, c.z, SoundEvents.SHEEP_SHEAR, SoundSource.PLAYERS, 1f, 0.5f);
        if (seconds > 0) {
            DOOMED.merge(aimed.getUUID(), ctx.level().getGameTime() + seconds * 20L, Math::max);
            RelicSounds.play(ctx.level(), c.x, c.y, c.z, SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 0.7f, 0.5f);
            if (boss) {
                com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/fateweaver_mythic");
                Juice.banner(p, Component.translatable("message.relicforge.rite.fateweaver.boss_doomed", aimed.getDisplayName()), null, DOOM_RGB, "banner");
            }
        }
        sync(p);
    }

    /** Whether {@code e} is doomed now. */
    public static boolean doomed(LivingEntity e) {
        Long until = DOOMED.get(e.getUUID());
        return until != null && e.level().getGameTime() < until;
    }

    @SubscribeEvent
    public static void heal(LivingHealEvent event) {
        if (!DOOMED.isEmpty() && doomed(event.getEntity())) event.setCanceled(true);
    }

    // --- the knot payload --------------------------------------------------------------------------------------

    /**
     * The knot payload: {@code target} is tied to the last creature this bearer knotted (if it was within reach and a few
     * seconds ago), so blows on one land on the other; either way it's remembered for the next.
     */
    public static void knot(CastContext ctx, LivingEntity target, int ticks, double share) {
        if (!(ctx.caster() instanceof ServerPlayer p) || !tieable(p, target)) return;
        long now = ctx.level().getGameTime();
        Knotted last = KNOTTED.put(p.getUUID(), new Knotted(target.getUUID(), now));
        if (last == null || last.creature().equals(target.getUUID()) || now - last.at() > FateweaverRite.KNOT_MEMORY * 20) return;
        if (!(ctx.level().getEntity(last.creature()) instanceof LivingEntity other) || !other.isAlive()
                || other.distanceTo(target) > FateweaverRite.KNOT_REACH) return;
        for (Thread t : THREADS) if (t.owner.equals(p.getUUID()) && t.holds(target.getUUID()) && target.getUUID().equals(t.other(other.getUUID()))) return;
        List<Thread> knots = new ArrayList<>();
        for (Thread t : THREADS) if (t.owner.equals(p.getUUID()) && t.payload) knots.add(t);
        while (knots.size() >= KNOT_TIES) THREADS.remove(knots.remove(0));
        THREADS.add(new Thread(p.getUUID(), ctx.genome(), other.getUUID(), target.getUUID(), null, false, share(ctx.genome(), share), 0,
                now, now + Math.max(20, ticks), ctx.level().dimension(), true));
        Visuals.tinted(ctx.level(), FATE_RGB, PowerCue.SEAL, target.getBoundingBox().getCenter(), other.getBoundingBox().getCenter(), 0.5f, 0);
        sync(p);
    }

    // --- shared blows ------------------------------------------------------------------------------------------

    /** A doomed creature takes blows harder. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void doomedHurt(LivingHurtEvent event) {
        if (!DOOMED.isEmpty() && doomed(event.getEntity())) event.setAmount((float) (event.getAmount() * FateSpec.DOOM_MULT));
    }

    /** A blow on a tied creature lands a share on whatever it's tied to (once: shared blows never come back). */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void hurt(LivingHurtEvent event) {
        if (sharing || THREADS.isEmpty() || event.isCanceled() || event.getAmount() <= 0) return;
        LivingEntity hurt = event.getEntity();
        if (!(hurt.level() instanceof ServerLevel level)) return;
        if (event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        UUID id = hurt.getUUID();
        List<Thread> through = new ArrayList<>();
        for (Thread t : THREADS) if (t.b != null && t.holds(id) && t.dim == level.dimension()) through.add(t);
        if (through.isEmpty()) return;
        MinecraftServer server = level.getServer();
        boolean lethal = event.getAmount() >= hurt.getHealth();
        Map<UUID, Integer> blows = new HashMap<>(), kills = new HashMap<>();
        sharing = true;
        try {
            for (Thread t : through) {
                UUID otherId = t.other(id);
                if (!(level.getEntity(otherId) instanceof LivingEntity other) || !other.isAlive()) continue;
                ServerPlayer owner = server.getPlayerList().getPlayer(t.owner);
                if (owner == null) continue;
                if (other instanceof Player op && !Allies.pvp(owner, op)) continue;
                CastContext ctx = CastContext.of(owner, t.genome, 1.0);
                double amount = event.getAmount() * t.share;
                Juice.quietly(() -> AfflictionService.damage(ctx, other, amount, "psychic"));
                Vec3 from = hurt.getBoundingBox().getCenter(), to = other.getBoundingBox().getCenter();
                Visuals.tinted(level, FATE_RGB, PowerCue.ARC_HOP, from, to, 0.3f, 0);
                if (!t.payload) {
                    blows.merge(t.owner, 1, Integer::sum);
                    if (other.isDeadOrDying()) kills.merge(t.owner, 1, Integer::sum);
                }
            }
        } finally {
            sharing = false;
        }
        for (Map.Entry<UUID, Integer> e : blows.entrySet()) {
            ServerPlayer owner = server.getPlayerList().getPlayer(e.getKey());
            if (owner == null) continue;
            int killed = kills.getOrDefault(e.getKey(), 0) + (lethal ? 1 : 0);
            learn(owner, through, e.getValue(), killed >= 2 ? Knot.WEB : null);
        }
    }

    /** A loom learns: {@code blows} more shared, and {@code knot} if a moment taught it. */
    private static void learn(ServerPlayer owner, List<Thread> through, int blows, @Nullable Knot knot) {
        for (Thread t : through) {
            if (!t.owner.equals(owner.getUUID()) || t.payload) continue;
            ItemStack stack = ThrallService.relicStack(owner, t.relic);
            if (stack.isEmpty()) return;
            Loom before = read(stack);
            Loom after = before.shared(blows);
            if (knot != null) after = after.learn(knot);
            if (after.equals(before)) return;
            write(stack, after);
            for (Knot k : Knot.values()) if (after.knows(k) && !before.knows(k)) learned(owner, k);
            return;
        }
    }

    private static void learned(ServerPlayer p, Knot k) {
        SpatialCore.get(p).ifPresent(SpatialCore::markAllDirty);
        Juice.banner(p, Component.translatable("message.relicforge.rite.fateweaver.learned", Component.translatable("panel.relicforge.fateweaver.knot." + k.id())),
                null, FATE_RGB, "drop_rare");
    }

    /** A creature tied to a hazard died of it: its weaver's loom learns the noose. */
    @SubscribeEvent
    public static void died(LivingDeathEvent event) {
        LivingEntity dead = event.getEntity();
        if (dead.level().isClientSide() || THREADS.isEmpty()) return;
        var src = event.getSource();
        boolean ofIt = src.is(DamageTypeTags.IS_FIRE) || src.is(DamageTypeTags.IS_FALL) || src.is(net.minecraft.world.damagesource.DamageTypes.CACTUS)
                || src.is(net.minecraft.world.damagesource.DamageTypes.SWEET_BERRY_BUSH) || src.is(net.minecraft.world.damagesource.DamageTypes.FREEZE)
                || src.is(net.minecraft.world.damagesource.DamageTypes.FELL_OUT_OF_WORLD) || src.is(net.minecraft.world.damagesource.DamageTypes.WITHER);
        if (!ofIt) return;
        MinecraftServer server = ((ServerLevel) dead.level()).getServer();
        for (Thread t : List.copyOf(THREADS)) {
            if (!t.hazard || !t.a.equals(dead.getUUID())) continue;
            ServerPlayer owner = server.getPlayerList().getPlayer(t.owner);
            if (owner == null) continue;
            ItemStack stack = ThrallService.relicStack(owner, t.relic);
            if (stack.isEmpty()) continue;
            Loom before = read(stack);
            if (before.knows(Knot.NOOSE)) continue;
            write(stack, before.learn(Knot.NOOSE));
            learned(owner, Knot.NOOSE);
        }
    }

    // --- every tick: anchors hold, threads run out, everyone near sees them ----------------------------------------

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        long now = server.overworld().getGameTime();
        boolean half = server.getTickCount() % 10 == 0;
        if (!THREADS.isEmpty()) {
            for (Iterator<Thread> it = THREADS.iterator(); it.hasNext(); ) {
                Thread t = it.next();
                ServerLevel level = server.getLevel(t.dim);
                Entity a = level == null ? null : level.getEntity(t.a);
                Entity b = level == null || t.b == null ? null : level.getEntity(t.b);
                boolean gone = now >= t.until || !(a instanceof LivingEntity la) || !la.isAlive()
                        || (t.b != null && (!(b instanceof LivingEntity lb) || !lb.isAlive() || a.distanceTo(b) > SNAP));
                if (gone) {
                    it.remove();
                    continue;
                }
                if (t.anchor != null) hold((LivingEntity) a, t);
            }
        }
        if (half) {
            if (!THREADS.isEmpty() || !LOOSE.isEmpty() || !SHOWN.isEmpty()) {
                for (ServerPlayer p : server.getPlayerList().getPlayers()) syncIfHeld(p);
            }
            if (!DOOMED.isEmpty()) {
                DOOMED.values().removeIf(until -> until <= now);
                for (ServerLevel level : server.getAllLevels()) {
                    for (UUID id : DOOMED.keySet()) {
                        if (!(level.getEntity(id) instanceof LivingEntity e) || !e.isAlive()) continue;
                        Vec3 top = e.position().add(0, e.getBbHeight() + 0.3, 0);
                        Visuals.tinted(level, DOOM_RGB, PowerCue.FIZZLE, top, top, 0.3f, 0);
                    }
                }
            }
        }
    }

    /** A creature tied to a block: held within the thread's length, or reeled in when it's a hazard. */
    private static void hold(LivingEntity e, Thread t) {
        Vec3 to = t.anchor.subtract(e.position().add(0, e.getBbHeight() * 0.3, 0));
        double d = to.length();
        if (d < 1e-3) return;
        Vec3 dir = to.scale(1 / d);
        Vec3 v = e.getDeltaMovement();
        if (t.hazard) {
            // Dragged: a steady pull in, a little lift so it doesn't snag on the ground.
            double pull = Math.min(0.16, 0.04 + d * 0.02);
            e.setDeltaMovement(v.add(dir.x * pull, Math.max(dir.y * pull, d > 1.5 ? 0.02 : 0), dir.z * pull));
        } else if (d > t.length) {
            double pull = Math.min(0.5, (d - t.length) * 0.25);
            e.setDeltaMovement(v.scale(0.6).add(dir.scale(pull)));
        } else {
            return;
        }
        e.hurtMarked = true;
        if (!t.hazard) e.fallDistance = 0; // held, not thrown: a yank back is never a fall
    }

    private static boolean hasAny(UUID owner) {
        for (Thread t : THREADS) if (t.owner.equals(owner)) return true;
        return false;
    }

    /** Sends {@code p}'s threads if they have any or a loose end, and cuts their lines once when they've just run out. */
    private static void syncIfHeld(ServerPlayer p) {
        if (hasAny(p.getUUID()) || LOOSE.containsKey(p.getUUID()) || SHOWN.contains(p.getUUID())) sync(p);
    }

    /** Weavers whose lines were last sent with something in them. */
    private static final java.util.Set<UUID> SHOWN = ConcurrentHashMap.newKeySet();

    /** Sends {@code p}'s threads (and loose end) to everyone near. */
    static void sync(ServerPlayer p) {
        List<FatePacket.Line> lines = new ArrayList<>();
        ServerLevel level = p.serverLevel();
        int rgb = FATE_RGB;
        for (Thread t : THREADS) {
            if (!t.owner.equals(p.getUUID()) || t.dim != level.dimension()) continue;
            Entity a = level.getEntity(t.a);
            if (a == null) continue;
            rgb = color(t.genome);
            if (t.b != null) {
                Entity b = level.getEntity(t.b);
                if (b != null) lines.add(new FatePacket.Line(a.getId(), b.getId(), 0, 0, 0, FatePacket.SHARED));
            } else if (t.anchor != null) {
                lines.add(new FatePacket.Line(a.getId(), -1, t.anchor.x, t.anchor.y, t.anchor.z, t.hazard ? FatePacket.HAZARD : FatePacket.ANCHOR));
            }
        }
        LivingEntity loose = loose(p);
        if (loose != null) lines.add(new FatePacket.Line(loose.getId(), p.getId(), 0, 0, 0, FatePacket.LOOSE));
        if (lines.isEmpty()) SHOWN.remove(p.getUUID());
        else SHOWN.add(p.getUUID());
        ModNetwork.CHANNEL.send(PacketDistributor.NEAR.with(PacketDistributor.TargetPoint.p(p.getX(), p.getY(), p.getZ(), 96, level.dimension())),
                new FatePacket(p.getId(), rgb, lines));
    }

    private static int color(RelicGenome g) {
        return com.jams.relicforge.core.visual.VisualProfile.of(g.seed(), g.elements(), g.delivery(), g.rarity().ordinal()).primary();
    }

    /** The relic's live threads, described for its panel: "Zombie and Skeleton, 12s". */
    static List<Map<String, Object>> describe(ServerPlayer p, long relic) {
        List<Map<String, Object>> out = new ArrayList<>();
        long now = p.level().getGameTime();
        for (Thread t : owned(p.getUUID(), relic)) {
            ServerLevel level = p.server.getLevel(t.dim);
            Entity a = level == null ? null : level.getEntity(t.a);
            Entity b = level == null || t.b == null ? null : level.getEntity(t.b);
            Map<String, Object> an = Txt.lit(a == null ? "?" : a.getDisplayName().getString());
            int left = (int) Math.max(0, (t.until - now) / 20);
            if (t.b != null) out.add(Txt.of("panel.relicforge.fateweaver.thread_shared", an, Txt.lit(b == null ? "?" : b.getDisplayName().getString()), left));
            else out.add(Txt.of(t.hazard ? "panel.relicforge.fateweaver.thread_hazard" : "panel.relicforge.fateweaver.thread_anchor", an, left));
        }
        return out;
    }

    // --- lifecycle ---------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void loggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        THREADS.removeIf(t -> t.owner.equals(id));
        LOOSE.remove(id);
        KNOTTED.remove(id);
        SHOWN.remove(id);
    }

    @SubscribeEvent
    public static void changedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        UUID id = event.getEntity().getUUID();
        THREADS.removeIf(t -> t.owner.equals(id));
        LOOSE.remove(id);
    }

    @SubscribeEvent
    public static void stopped(net.minecraftforge.event.server.ServerStoppedEvent event) {
        THREADS.clear();
        LOOSE.clear();
        DOOMED.clear();
        KNOTTED.clear();
        SHOWN.clear();
        sharing = false;
    }
}
