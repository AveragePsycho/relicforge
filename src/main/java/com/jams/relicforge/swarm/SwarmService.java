package com.jams.relicforge.swarm;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Casters;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.cast.PayloadApplier;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.rite.SwarmRite;
import com.jams.relicforge.core.swarm.Colony;
import com.jams.relicforge.core.swarm.Food;
import com.jams.relicforge.core.swarm.SwarmLook;
import com.jams.relicforge.core.swarm.SwarmPanel;
import com.jams.relicforge.core.swarm.SwarmRules;
import com.jams.relicforge.core.swarm.SwarmSpec;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.effect.AfflictionService;
import com.jams.relicforge.network.VfxPacket.Kind;
import com.jams.relicforge.rite.RiteHandler;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.summon.ThrallService;
import com.jams.relicforge.support.Allies;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.entity.projectile.ThrownEnderpearl;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CaveVines;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.Tags;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.server.ServerLifecycleHooks;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The Swarm cornerstone, the Minecraft half of {@link SwarmRite}: a living cloud kept by every swarm relic seated in a
 * player's core. The colony (core.swarm.Colony) lives on the relic stack; the squads flying about are kept here.
 *
 * <ul>
 *   <li><b>Home</b>, squads circle you; a cast relic's home cloud stings whatever comes at you within a few blocks.</li>
 *   <li><b>Out</b>, a squad flies where it was sent and stings what it finds there, or what fights you nearby; with nothing to
 *       sting it grazes the flowers, cheap ore and glowing things around it ({@link #FOODS}), which feeds the colony. Too far
 *       from you, or its sortie over, it flies home.</li>
 *   <li><b>Shapes</b> (Fabled up): a shield that takes part of every blow and swats projectiles, a spear hurled through
 *       everything in a line, wings that slow your fall and beat you upward, and at Mythic the swarm as your body: you
 *       scatter into it, flying unseen, every blow costing motes instead of health.</li>
 *   <li><b>Nests</b>: the infest primitive lays one in a creature; it hatches into a brood when it dies or the time runs
 *       out, the brood stings round it, and what's left of it joins its layer's colony.</li>
 * </ul>
 *
 * <p>Never players or villagers unless the game rule {@code relicforgeSwarmSpreads} allows it: no nests in them, and no
 * squad picks one out by itself (one sent straight at a player still follows the PvP rules, as any relic hit does).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class SwarmService {
    private SwarmService() {}

    /** On the relic stack: the colony as JSON (core.swarm.Colony). */
    public static final String COLONY = "RelicSwarm";
    /** Whether swarms may nest in, and pick out by themselves, players and villagers (off). */
    public static final GameRules.Key<GameRules.BooleanValue> SPREADS = GameRules.register("relicforgeSwarmSpreads",
            GameRules.Category.MOBS, GameRules.BooleanValue.create(false));

    /** Loads the game rule (called once from mod construction so it's registered before worlds load). */
    public static void init() {
        SPREADS.getId();
    }

    private enum Mode { HOME, OUT, RETURN }

    private static final class Squad {
        final int index;
        Mode mode = Mode.HOME;
        Vec3 pos;
        @Nullable Vec3 point;
        int target = -1;
        long until = Long.MAX_VALUE;
        long nextSting, nextGraze;
        /** Creatures this sortie has stung once: the first sting carries the relic's payloads. */
        final Set<Integer> stung = new HashSet<>();

        Squad(int index, Vec3 pos) {
            this.index = index;
            this.pos = pos;
        }
    }

    private static final class Swarm {
        final UUID owner;
        final long seed;
        RelicGenome genome;
        Rite rite;
        SwarmSpec spec;
        Colony colony;
        final List<Squad> squads = new ArrayList<>();
        String shaped = "";
        long nextUse, nextRecover, lastSync, lastSeen;
        CastContext ctx;
        long ctxAt = Long.MIN_VALUE;
        boolean dirty;
        /** Scattered: the flight the player had before, to give back. */

        Swarm(UUID owner, long seed) {
            this.owner = owner;
            this.seed = seed;
        }

        boolean cast() {
            return rite.trigger().equals(Rite.CAST);
        }

        int home() {
            int n = 0;
            for (Squad s : squads) if (s.mode == Mode.HOME && motes(s) > 0) n++;
            return n;
        }

        int out() {
            int n = 0;
            for (Squad s : squads) if (s.mode != Mode.HOME) n++;
            return n;
        }

        int motes(Squad s) {
            int[] split = SwarmRules.split(colony.motes(), squads.size());
            return s.index < split.length ? split[s.index] : 0;
        }

        SwarmRules.Where where() {
            return new SwarmRules.Where(home(), out(), shaped);
        }
    }

    /** owner|relic seed -> its swarm. */
    private static final Map<String, Swarm> SWARMS = new HashMap<>();

    private static String key(UUID owner, long seed) {
        return owner + "|" + seed;
    }

    // --- the rite's handler ------------------------------------------------------------------------------

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (ctx.caster() instanceof ServerPlayer p) {
                if (ctx.echo() || ctx.depth() > 0) return Targeting.Hit.none();
                Swarm s = swarm(p, ctx.genome());
                if (s == null) return Targeting.Hit.none();
                String action = com.jams.relicforge.cast.PressBindings.taken(p, ctx.genome());
                act(p, s, action == null ? SwarmRules.SEND : action);
            } else if (ctx.caster() instanceof Mob m && m.getTarget() != null) {
                // A bearer's swarm relic looses a brood at what it's fighting.
                SwarmSpec spec = SwarmSpec.of(rite);
                brood(ctx, m.getTarget().position().add(0, m.getTarget().getBbHeight() * 0.6, 0), Math.max(4, spec.start()), 6 * 20);
            }
            return Targeting.Hit.none();
        }

        @Override
        public void trigger(CastContext ctx, Rite rite, String trigger, LivingEntity subject) {
            if (!(ctx.caster() instanceof ServerPlayer p) || !trigger.equals(Rite.HIT)) return;
            Swarm s = swarm(p, ctx.genome());
            if (s == null || s.colony.motes() <= 0) return;
            // A hit sends the swarm after what was hit, for a sortie.
            long now = p.level().getGameTime();
            for (Squad q : s.squads) {
                if (s.motes(q) <= 0) continue;
                send(p, s, q, subject, subject.getBoundingBox().getCenter());
                q.until = now + s.spec.sortie() * 20L;
            }
        }

        /** Sending an empty colony, or scattering one too thin to carry you: refused before it's paid for. */
        @Override
        public Component refusal(ServerPlayer player, RelicGenome genome, Rite rite, @Nullable String action) {
            // Read, not made: the press's actions have woken it already if it can be.
            Swarm s = SWARMS.get(key(player.getUUID(), genome.seed()));
            if (s == null) return null;
            if (action == null) action = SwarmRules.SEND;
            boolean shape = action.equals(SwarmRules.SHAPE) && s.spec.shapeList().contains(s.colony.shape());
            if (!action.equals(SwarmRules.SEND) && !shape) return null;
            if (s.colony.motes() <= 0) return Component.translatable("message.relicforge.swarm.empty");
            return shape && s.colony.shape().equals(SwarmSpec.SCATTER) && s.colony.fullness(s.spec) <= SwarmRules.SCATTER_FLOOR * 2
                    ? Component.translatable("message.relicforge.swarm.too_few") : null;
        }

        @Override
        public List<CastBindings.Action> actions(ServerPlayer player, RelicGenome genome, Rite rite) {
            Swarm s = swarm(player, genome);
            SwarmSpec spec = SwarmSpec.of(rite);
            return SwarmRules.actions(s == null ? new SwarmRules.Where(1, 0, "") : s.where(), spec);
        }

        @Override
        public Page panel(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, Map<String, String> view) {
            SwarmSpec spec = SwarmSpec.of(rite);
            return SwarmPanel.page(colony(player, stack, genome, spec), spec, genome.seed(), view);
        }

        @Override
        public void apply(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, PanelAction action, Map<String, String> view) {
            SwarmSpec spec = SwarmSpec.of(rite);
            Colony before = colony(player, stack, genome, spec);
            Colony after = SwarmPanel.apply(before, spec, genome.seed(), action, view);
            if (after.equals(before)) return;
            save(stack, after);
            Swarm s = SWARMS.get(key(player.getUUID(), genome.seed()));
            if (s != null) {
                s.colony = after;
                if (after.squads() != before.squads() || !after.shape().equals(before.shape())) {
                    unshape(player, s);
                    rebuild(player, s);
                }
            }
            SpatialCore.get(player).ifPresent(SpatialCore::markAllDirty);
            if (after.queens().size() > before.queens().size()) {
                ServerLevel level = player.serverLevel();
                fx(level, s == null ? genome : s.genome, player.getEyePosition(), player.getEyePosition(), 1.5f, SwarmLook.FX_QUEEN);
                level.playSound(null, player.blockPosition(), SoundEvents.BEEHIVE_ENTER, SoundSource.PLAYERS, 1f, 0.7f);
                // A new queen is the colony's milestone: a banner, as the other cornerstones' big moments are (rf442).
                com.jams.relicforge.juice.Juice.banner(player, Component.translatable("message.relicforge.swarm.queen",
                        after.queens().get(after.queens().size() - 1).name()), null,
                        com.jams.relicforge.effect.Statuses.colour(s == null ? genome : s.genome), "banner");
            }
        }
    };

    // --- the colony on the stack ---------------------------------------------------------------------------

    /** The colony on {@code stack} under {@code spec} (a new one if it has none yet), the live one if it's flying. */
    static Colony colony(Player p, ItemStack stack, RelicGenome genome, SwarmSpec spec) {
        Swarm s = SWARMS.get(key(p.getUUID(), genome.seed()));
        if (s != null) return s.colony;
        Colony c = Colony.fromJson(stack.getOrCreateTag().getString(COLONY));
        return (c == null ? Colony.fresh(spec) : c).within(spec);
    }

    private static void save(ItemStack stack, Colony c) {
        if (!stack.isEmpty()) stack.getOrCreateTag().putString(COLONY, c.toJson());
    }

    private static void store(ServerPlayer p, Swarm s) {
        ItemStack stack = ThrallService.relicStack(p, s.seed);
        save(stack, s.colony);
        s.dirty = false;
        long now = p.level().getGameTime();
        // The panel shows the colony from the seat's stack: send it now and then, not on every bite.
        if (now - s.lastSync >= 40) {
            s.lastSync = now;
            SpatialCore.get(p).ifPresent(SpatialCore::markAllDirty);
        }
    }

    /** The colony changed (a bite, a death): kept live, written to the stack on the next tick. */
    private static void change(Swarm s, Colony c) {
        if (c.equals(s.colony)) return;
        s.colony = c;
        s.dirty = true;
    }

    // --- which swarms exist ----------------------------------------------------------------------------------

    @Nullable
    private static Swarm swarm(ServerPlayer p, RelicGenome genome) {
        Rite rite = genome.signature().rite();
        if (!rite.kind().equals(SwarmRite.ID)) return null;
        String k = key(p.getUUID(), genome.seed());
        Swarm s = SWARMS.get(k);
        if (s == null) {
            ItemStack stack = ThrallService.relicStack(p, genome.seed());
            if (stack.isEmpty()) return null;
            s = new Swarm(p.getUUID(), genome.seed());
            s.genome = genome;
            s.rite = rite;
            s.spec = SwarmSpec.of(rite);
            Colony c = Colony.fromJson(stack.getOrCreateTag().getString(COLONY));
            s.colony = (c == null ? Colony.fresh(s.spec) : c).within(s.spec);
            if (c == null) save(stack, s.colony);
            s.lastSeen = p.level().getGameTime();
            s.nextRecover = s.lastSeen + s.colony.recoverySeconds() * 20L;
            SWARMS.put(k, s);
            rebuild(p, s);
        }
        return s;
    }

    /** Squads as the colony asks for, all home. */
    private static void rebuild(ServerPlayer p, Swarm s) {
        s.squads.clear();
        for (int i = 0; i < Math.max(1, s.colony.squads()); i++) s.squads.add(new Squad(i, p.getEyePosition()));
    }

    /** The swarm relics seated in {@code p}'s core now. */
    private static List<RelicGenome> seated(ServerPlayer p) {
        List<RelicGenome> out = new ArrayList<>();
        SpatialCore.get(p).ifPresent(core -> {
            for (int i = 0; i < SpatialCore.SEATS; i++) {
                RelicGenome g = core.genome(i);
                if (g != null && g.signature().rite().kind().equals(SwarmRite.ID)) out.add(g);
            }
        });
        return out;
    }

    // --- ticking ----------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)) return;
        long now = p.level().getGameTime();
        if (now % 20 == 0) {
            // Which swarms this player keeps: one per seated swarm relic; an unseated relic's swarm goes back in.
            Set<Long> seeds = new HashSet<>();
            for (RelicGenome g : seated(p)) {
                Swarm s = swarm(p, g);
                if (s == null) continue;
                seeds.add(g.seed());
                if (!g.equals(s.genome)) {
                    // Rerolled or upgraded with the same seed: its numbers follow the new genome.
                    boolean resize = false;
                    s.genome = g;
                    s.rite = g.signature().rite();
                    SwarmSpec spec = SwarmSpec.of(s.rite);
                    if (!spec.equals(s.spec)) {
                        unshape(p, s);
                        s.spec = spec;
                        change(s, s.colony.within(spec));
                        resize = true;
                    }
                    if (resize) rebuild(p, s);
                }
                s.lastSeen = now;
            }
            Iterator<Swarm> it = SWARMS.values().iterator();
            while (it.hasNext()) {
                Swarm s = it.next();
                if (!s.owner.equals(p.getUUID()) || seeds.contains(s.seed)) continue;
                end(p, s);
                it.remove();
            }
        }
        if (!p.isAlive()) return;
        for (Swarm s : List.copyOf(SWARMS.values())) {
            if (s.owner.equals(p.getUUID())) tick(p, s, now);
        }
    }

    private static CastContext ctx(ServerPlayer p, Swarm s, long now) {
        if (s.ctx == null || now - s.ctxAt >= 20 || s.ctx.genome() != s.genome) {
            s.ctx = CastContext.of(p, s.genome, 1.0);
            s.ctxAt = now;
        }
        return s.ctx;
    }

    private static void tick(ServerPlayer p, Swarm s, long now) {
        ServerLevel level = p.serverLevel();
        // On its own the colony creeps back to what it started with.
        if (now >= s.nextRecover) {
            s.nextRecover = now + s.colony.recoverySeconds() * 20L;
            change(s, s.colony.recovered(s.spec));
        }
        if (!s.shaped.isEmpty()) shapeTick(p, s, now);
        for (Squad q : s.squads) {
            int motes = s.motes(q);
            switch (q.mode) {
                case HOME -> homeTick(p, s, q, now, motes);
                case OUT -> outTick(p, s, q, now, motes);
                case RETURN -> returnTick(p, s, q);
            }
            if (now % SwarmLook.PULSE == q.index % SwarmLook.PULSE) pulse(level, p, s, q, motes);
        }
        if (s.dirty) store(p, s);
    }

    /** Where a home squad circles: round your shoulders, each squad on its own slant. */
    private static Vec3 homeAt(ServerPlayer p, Squad q, long now, int squads) {
        double a = now * 0.12 + q.index * Math.PI * 2 / Math.max(1, squads);
        return p.position().add(Math.cos(a) * 1.3, p.getBbHeight() * 0.85 + Math.sin(a * 0.7) * 0.2, Math.sin(a) * 1.3);
    }

    private static void homeTick(ServerPlayer p, Swarm s, Squad q, long now, int motes) {
        q.pos = homeAt(p, q, now, s.squads.size());
        if (!s.cast() || !s.shaped.isEmpty() || motes <= 0 || now < q.nextSting) return;
        // At home it guards: whatever comes at you within a few blocks gets stung (at half strength).
        LivingEntity foe = nearestPrey(p, s, p.position(), 3.5);
        if (foe == null) return;
        q.nextSting = now + SwarmRules.stingTicks(s.colony);
        sting(p, s, q, foe, motes, 0.5, now);
    }

    private static void outTick(ServerPlayer p, Swarm s, Squad q, long now, int motes) {
        ServerLevel level = p.serverLevel();
        if (motes <= 0) {
            q.mode = Mode.RETURN;
            return;
        }
        if (now >= q.until || q.pos.distanceTo(p.position()) > s.spec.range() * 1.75) {
            q.mode = Mode.RETURN;
            q.target = -1;
            return;
        }
        LivingEntity target = q.target >= 0 && level.getEntity(q.target) instanceof LivingEntity le && le.isAlive() ? le : null;
        if (target == null) {
            q.target = -1;
            // Something else to sting near where it was sent: what's fighting you, or a monster.
            target = nearestPrey(p, s, q.pos, s.spec.radius() + 4);
            if (target != null) q.target = target.getId();
        }
        Vec3 goal = target != null ? target.getBoundingBox().getCenter() : q.point != null ? q.point : q.pos;
        q.pos = fly(q.pos, goal, SwarmRules.flightSpeed(s.colony));
        if (target != null) {
            if (now >= q.nextSting && q.pos.distanceTo(goal) <= s.spec.radius() + target.getBbWidth()) {
                q.nextSting = now + SwarmRules.stingTicks(s.colony);
                List<LivingEntity> round = new ArrayList<>();
                final LivingEntity first = target;
                round.add(first);
                for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(q.pos, q.pos).inflate(s.spec.radius()),
                        e -> e != first && preys(p, s, e))) {
                    if (round.size() >= SwarmRules.stingTargets(motes)) break;
                    round.add(e);
                }
                for (LivingEntity e : round) sting(p, s, q, e, motes, 1.0, now);
            }
        } else if (q.point != null && q.pos.distanceTo(q.point) < 1.5 && now >= q.nextGraze) {
            q.nextGraze = now + SwarmRules.GRAZE_TICKS;
            graze(p, s, q);
        }
    }

    private static void returnTick(ServerPlayer p, Swarm s, Squad q) {
        Vec3 home = homeAt(p, q, p.level().getGameTime(), s.squads.size());
        q.pos = fly(q.pos, home, SwarmRules.flightSpeed(s.colony) * 1.3);
        if (q.pos.distanceTo(home) < 1.2 || q.pos.distanceTo(p.position()) > 96) {
            q.mode = Mode.HOME;
            q.point = null;
            q.target = -1;
            q.until = Long.MAX_VALUE;
            q.stung.clear();
        }
    }

    private static Vec3 fly(Vec3 from, Vec3 to, double speed) {
        Vec3 d = to.subtract(from);
        double len = d.length();
        return len <= speed ? to : from.add(d.scale(speed / len));
    }

    /** The state packet: where the cloud is, what it hangs on, and what it's stinging. */
    private static void pulse(ServerLevel level, ServerPlayer p, Swarm s, Squad q, int motes) {
        int mode = switch (q.mode) {
            case HOME -> shapeMode(s.shaped);
            case OUT -> SwarmLook.OUT;
            case RETURN -> SwarmLook.RETURN;
        };
        if (motes <= 0 && mode != SwarmLook.SCATTER) return;
        Visuals.send(level, Kind.SWARM, s.genome, q.pos, new Vec3(p.getId(), SwarmLook.code(q.index, mode), motes),
                (float) s.spec.radius(), q.target);
    }

    private static int shapeMode(String shape) {
        return switch (shape) {
            case SwarmSpec.SHIELD -> SwarmLook.SHIELD;
            case SwarmSpec.SPEAR -> SwarmLook.SPEAR;
            case SwarmSpec.WINGS -> SwarmLook.WINGS;
            case SwarmSpec.SCATTER -> SwarmLook.SCATTER;
            default -> SwarmLook.HOME;
        };
    }

    // --- picking prey ----------------------------------------------------------------------------------------

    /** Whether a squad may sting {@code e} at all: a valid relic target, a foe of yours, and the spreading rule. */
    private static boolean may(ServerPlayer p, Swarm s, LivingEntity e) {
        if (e == p || !e.isAlive() || e instanceof ArmorStand || !Allies.pvp(p, e)) return false;
        return Targeting.isValidTarget(ctx(p, s, p.level().getGameTime()), e) && !Allies.of(p, e);
    }

    /** Whether a squad picks {@code e} out by itself: a monster, or something fighting you; never a player or villager without the rule. */
    private static boolean picks(ServerPlayer p, LivingEntity e) {
        if ((e instanceof Player || e instanceof AbstractVillager) && !spreads(p.serverLevel())) return false;
        return e instanceof Enemy || e instanceof Mob m && m.getTarget() == p || p.getLastHurtMob() == e && e.isAlive();
    }

    private static boolean preys(ServerPlayer p, Swarm s, LivingEntity e) {
        return picks(p, e) && may(p, s, e);
    }

    @Nullable
    private static LivingEntity nearestPrey(ServerPlayer p, Swarm s, Vec3 at, double radius) {
        LivingEntity best = null;
        double bestD = radius * radius;
        for (LivingEntity e : p.serverLevel().getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(radius), e -> preys(p, s, e))) {
            if (Targeting.disguised(e)) continue;
            double d = e.distanceToSqr(at);
            if (d < bestD) {
                bestD = d;
                best = e;
            }
        }
        return best;
    }

    public static boolean spreads(ServerLevel level) {
        return level.getGameRules().getBoolean(SPREADS);
    }

    // --- stinging ---------------------------------------------------------------------------------------------

    /**
     * One sting on {@code e} at {@code power} of a full sting. The first on each creature in a sortie (every one with the
     * hive_mind motif) is the relic's own hit, payloads and stacks; the rest are the swarm's damage alone.
     */
    private static void sting(ServerPlayer p, Swarm s, @Nullable Squad q, LivingEntity e, int motes, double power, long now) {
        CastContext base = ctx(p, s, now);
        double fullness = Math.min(1, motes * Math.max(1, s.squads.size()) / (double) Math.max(1, s.spec.cap()));
        double share = SwarmRules.stingShare(s.spec, s.colony, fullness) * power;
        CastContext c = base.deeper(share);
        boolean first = q == null || q.stung.add(e.getId());
        if (s.spec.hive() || first) PayloadApplier.applyTo(c, e);
        // The cloud's steady stinging after that is damage over time: it never confirms as a blow (rf442).
        else com.jams.relicforge.juice.Juice.quietly(() -> AfflictionService.damage(c, e, base.profile().damage() * share));
        int venom = SwarmRules.venomSeconds(s.colony), glow = SwarmRules.glowSeconds(s.colony);
        if (e.isAlive() && venom > 0 && !EffectPrimitives.boss(e)) e.addEffect(new MobEffectInstance(MobEffects.POISON, venom * 20, 0), p);
        if (e.isAlive() && glow > 0) e.addEffect(new MobEffectInstance(MobEffects.GLOWING, glow * 20, 0), p);
        fx(p.serverLevel(), s.genome, e.getBoundingBox().getCenter(), q == null ? p.position() : q.pos, e.getBbWidth(), SwarmLook.FX_STING);
        if (p.getRandom().nextDouble() < SwarmRules.lossChance(s.colony)) change(s, s.colony.lost(1));
    }

    // --- grazing ----------------------------------------------------------------------------------------------

    /** What a swarm grazes, block by block, and what it leaves behind. */
    @Nullable
    static Food food(BlockState state) {
        if (state.is(BlockTags.SMALL_FLOWERS) || state.is(BlockTags.TALL_FLOWERS)) return Food.BLOOM;
        if (state.is(Blocks.COAL_ORE) || state.is(Blocks.DEEPSLATE_COAL_ORE) || state.is(Blocks.COPPER_ORE)
                || state.is(Blocks.DEEPSLATE_COPPER_ORE) || state.is(Blocks.REDSTONE_ORE) || state.is(Blocks.DEEPSLATE_REDSTONE_ORE)
                || state.is(Blocks.NETHER_QUARTZ_ORE) || state.is(Blocks.NETHER_GOLD_ORE)) return Food.ORE;
        if (state.is(Blocks.GLOW_LICHEN) || state.is(Blocks.SMALL_AMETHYST_BUD) || state.is(Blocks.MEDIUM_AMETHYST_BUD)
                || state.is(Blocks.LARGE_AMETHYST_BUD) || state.is(Blocks.AMETHYST_CLUSTER)) return Food.GLOW;
        if ((state.is(Blocks.CAVE_VINES) || state.is(Blocks.CAVE_VINES_PLANT)) && state.getValue(CaveVines.BERRIES)) return Food.GLOW;
        return null;
    }

    /** The cheap ores and plants it may eat, by name for the guide and tests. */
    public static final List<String> FOODS = List.of("flowers", "coal, copper, redstone, quartz and nether gold ore",
            "glow lichen, glow berries and amethyst buds");

    private static BlockState eaten(BlockState state) {
        if (state.is(Blocks.CAVE_VINES) || state.is(Blocks.CAVE_VINES_PLANT)) return state.setValue(CaveVines.BERRIES, false);
        if (state.is(Tags.Blocks.ORES_IN_GROUND_DEEPSLATE)) return Blocks.DEEPSLATE.defaultBlockState();
        if (state.is(Tags.Blocks.ORES_IN_GROUND_NETHERRACK) || state.is(Blocks.NETHER_GOLD_ORE) || state.is(Blocks.NETHER_QUARTZ_ORE)) {
            return Blocks.NETHERRACK.defaultBlockState();
        }
        if (state.is(Tags.Blocks.ORES)) return Blocks.STONE.defaultBlockState();
        return Blocks.AIR.defaultBlockState();
    }

    /** An idle squad takes a bite of the nearest food round it. */
    private static void graze(ServerPlayer p, Swarm s, Squad q) {
        // Full, and nothing to raise (no queen slots, jelly ready, or every slot taken): it leaves things be.
        if (s.colony.motes() >= s.spec.cap() && (s.spec.queens() <= 0 || s.colony.jelly() >= 1
                || s.colony.queens().size() >= s.spec.queens())) return;
        ServerLevel level = p.serverLevel();
        BlockPos c = BlockPos.containing(q.pos);
        int r = (int) Math.ceil(SwarmRules.grazeRadius(s.spec));
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        for (BlockPos at : BlockPos.betweenClosed(c.offset(-r, -r, -r), c.offset(r, r, r))) {
            BlockState st = level.getBlockState(at);
            if (food(st) == null) continue;
            double d = at.distSqr(c);
            if (d < bestD) {
                bestD = d;
                best = at.immutable();
            }
        }
        if (best == null) return;
        BlockState st = level.getBlockState(best);
        Food f = food(st);
        BlockState into = eaten(st);
        if (f == null || !Casters.mayEdit(level, p, best, into)) return;
        level.levelEvent(2001, best, Block.getId(st));
        level.setBlock(best, into, Block.UPDATE_ALL);
        double jellyBefore = s.colony.jelly();
        change(s, s.colony.fed(f, 1, s.spec));
        q.point = Vec3.atCenterOf(best);
        fx(level, s.genome, Vec3.atCenterOf(best), q.pos, 0.5f, SwarmLook.FX_GRAZE);
        if (s.colony.raiseWhy(s.spec) == null && jellyBefore < 1 && s.colony.jelly() >= 1) {
            p.displayClientMessage(Component.translatable("message.relicforge.swarm.jelly", Component.keybind("key.relicforge.panel")), true);
        }
    }

    /** Kills feed every swarm their killer keeps (bosses five bites). */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onDeath(LivingDeathEvent event) {
        LivingEntity dead = event.getEntity();
        if (dead.level().isClientSide()) return;
        nestDied(dead);
        if (dead instanceof ServerPlayer p) {
            for (Swarm s : List.copyOf(SWARMS.values())) if (s.owner.equals(p.getUUID())) unshape(p, s);
        }
        if (!(event.getSource().getEntity() instanceof ServerPlayer killer) || killer == dead || dead instanceof ArmorStand
                || dead instanceof Player) return;
        int bites = EffectPrimitives.boss(dead) ? 5 : 1;
        for (Swarm s : SWARMS.values()) {
            if (!s.owner.equals(killer.getUUID())) continue;
            boolean jelly = s.colony.jelly() < 1;
            change(s, s.colony.fed(Food.FLESH, bites, s.spec));
            if (jelly && s.colony.raiseWhy(s.spec) == null) {
                killer.displayClientMessage(Component.translatable("message.relicforge.swarm.jelly", Component.keybind("key.relicforge.panel")), true);
            }
        }
    }

    // --- presses ----------------------------------------------------------------------------------------------

    /** Whether this press is free (CastingService asks before the cooldown and cost): calling back, redirecting, shapes in use. */
    public static boolean free(ServerPlayer p, RelicGenome genome, String action) {
        Swarm s = swarm(p, genome);
        return s != null && SwarmRules.free(action, s.where());
    }

    /** A free swarm press (see {@link #free}). */
    public static void act(ServerPlayer p, RelicGenome genome, String action) {
        Swarm s = swarm(p, genome);
        if (s != null) act(p, s, action);
    }

    private static void act(ServerPlayer p, Swarm s, String action) {
        switch (action) {
            case SwarmRules.SEND -> sendNext(p, s);
            case SwarmRules.RECALL -> recall(p, s);
            case SwarmRules.SHAPE -> shape(p, s);
            case SwarmRules.UNSHAPE -> unshape(p, s);
            case SwarmRules.USE -> use(p, s);
            default -> {}
        }
    }

    /** What the player aims at, up to the swarm's range: a creature, else the block, else the end of the range. */
    private record Aim(@Nullable LivingEntity entity, Vec3 point) {}

    private static Aim aim(ServerPlayer p, double range) {
        Vec3 eye = p.getEyePosition(), look = p.getLookAngle(), end = eye.add(look.scale(range));
        var block = p.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        Vec3 stop = block.getLocation();
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(p, eye, stop, new AABB(eye, stop).inflate(1.5),
                e -> Targeting.living(e) != null && e != p && !e.isSpectator(), eye.distanceToSqr(stop));
        LivingEntity le = hit == null ? null : Targeting.living(hit.getEntity());
        if (le != null) return new Aim(le, le.getBoundingBox().getCenter());
        return new Aim(null, stop.subtract(look.scale(0.6)));
    }

    /** Sends the next squad home where you aim; with every squad out, redirects them all there. */
    private static void sendNext(ServerPlayer p, Swarm s) {
        if (s.colony.motes() <= 0) {
            com.jams.relicforge.juice.Juice.refused(p, Component.translatable("message.relicforge.swarm.empty"));
            return;
        }
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/swarm");
        Aim aim = aim(p, s.spec.range());
        Squad next = null;
        for (Squad q : s.squads) {
            if (q.mode == Mode.HOME && s.motes(q) > 0) {
                next = q;
                break;
            }
        }
        if (next != null) {
            send(p, s, next, aim.entity(), aim.point());
        } else {
            for (Squad q : s.squads) if (q.mode != Mode.HOME) send(p, s, q, aim.entity(), aim.point());
        }
        p.serverLevel().playSound(null, p.blockPosition(), sound(s), SoundSource.PLAYERS, 0.9f, 1.2f);
    }

    private static void send(ServerPlayer p, Swarm s, Squad q, @Nullable LivingEntity target, Vec3 point) {
        if (q.mode == Mode.HOME) q.stung.clear();
        q.mode = Mode.OUT;
        q.point = point;
        q.until = Long.MAX_VALUE;
        // A creature aimed at straight is stung whatever it is (a player as PvP allows); never yourself or an ally.
        q.target = target != null && may(p, s, target) ? target.getId() : -1;
        q.nextGraze = p.level().getGameTime() + SwarmRules.GRAZE_TICKS;
    }

    private static void recall(ServerPlayer p, Swarm s) {
        for (Squad q : s.squads) {
            if (q.mode == Mode.OUT) {
                q.mode = Mode.RETURN;
                q.target = -1;
            }
        }
        p.serverLevel().playSound(null, p.blockPosition(), sound(s), SoundSource.PLAYERS, 0.7f, 0.8f);
    }

    private static net.minecraft.sounds.SoundEvent sound(Swarm s) {
        return switch (s.spec.species()) {
            case CROWS -> SoundEvents.PHANTOM_FLAP;
            case SPARKS -> SoundEvents.BEACON_POWER_SELECT;
            case EMBERS -> SoundEvents.BLAZE_SHOOT;
            case MOTHS -> SoundEvents.ALLAY_ITEM_TAKEN;
            case MOTES -> SoundEvents.AMETHYST_BLOCK_CHIME;
            default -> SoundEvents.BEEHIVE_EXIT;
        };
    }

    // --- shapes -----------------------------------------------------------------------------------------------

    private static void shape(ServerPlayer p, Swarm s) {
        String shape = s.colony.shape();
        if (!s.spec.shapeList().contains(shape) || s.colony.motes() <= 0) return;
        if (shape.equals(SwarmSpec.SCATTER) && s.colony.fullness(s.spec) <= SwarmRules.SCATTER_FLOOR * 2) {
            com.jams.relicforge.juice.Juice.refused(p, Component.translatable("message.relicforge.swarm.too_few"));
            return;
        }
        // Every squad comes home into the shape.
        for (Squad q : s.squads) {
            q.mode = Mode.HOME;
            q.target = -1;
            q.point = null;
        }
        s.shaped = shape;
        s.nextUse = p.level().getGameTime() + 5;
        ServerLevel level = p.serverLevel();
        if (shape.equals(SwarmSpec.SCATTER)) {
            // The first scatter keeps what flight you had; a second scattered relic mustn't overwrite it.
            FLIGHT.putIfAbsent(p.getUUID(), new boolean[]{p.getAbilities().mayfly, p.getAbilities().flying});
            p.getAbilities().mayfly = true;
            p.getAbilities().flying = true;
            p.onUpdateAbilities();
            fx(level, s.genome, p.position().add(0, p.getBbHeight() / 2, 0), p.position(), p.getBbHeight(), SwarmLook.FX_SCATTER);
            com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/swarm_mythic");
        }
        level.playSound(null, p.blockPosition(), sound(s), SoundSource.PLAYERS, 1f, 0.9f);
        p.displayClientMessage(Component.translatable("message.relicforge.swarm.shape." + shape), true);
    }

    private static void unshape(ServerPlayer p, Swarm s) {
        if (s.shaped.isEmpty()) return;
        if (s.shaped.equals(SwarmSpec.SCATTER)) {
            s.shaped = "";
            boolean still = SWARMS.values().stream().anyMatch(o -> o.owner.equals(p.getUUID()) && o.shaped.equals(SwarmSpec.SCATTER));
            if (!still) {
                boolean[] had = FLIGHT.remove(p.getUUID());
                boolean free = p.isCreative() || p.isSpectator();
                boolean mayfly = free || had != null && had[0];
                p.getAbilities().mayfly = mayfly;
                p.getAbilities().flying = mayfly && (had == null || had[1]);
                p.onUpdateAbilities();
                // Only the scatter's own short hidden invisibility, not a potion you drank.
                MobEffectInstance inv = p.getEffect(MobEffects.INVISIBILITY);
                if (inv != null && inv.getDuration() <= 15 && !inv.isVisible()) p.removeEffect(MobEffects.INVISIBILITY);
            }
            p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 60, 0, false, false));
            fx(p.serverLevel(), s.genome, p.position().add(0, p.getBbHeight() / 2, 0), p.position(), p.getBbHeight(), SwarmLook.FX_GATHER);
        }
        s.shaped = "";
    }

    private static void shapeTick(ServerPlayer p, Swarm s, long now) {
        ServerLevel level = p.serverLevel();
        if (s.colony.motes() <= 0) {
            unshape(p, s);
            return;
        }
        switch (s.shaped) {
            case SwarmSpec.SHIELD -> {
                // Arrows and fireballs meeting the shield are swatted out of the air, a mote apiece.
                for (Projectile pr : level.getEntitiesOfClass(Projectile.class, p.getBoundingBox().inflate(2.2),
                        pr -> swats(p, pr))) {
                    fx(level, s.genome, pr.position(), p.position(), 0.5f, SwarmLook.FX_BLOCK);
                    pr.discard();
                    change(s, s.colony.lost(1));
                }
            }
            case SwarmSpec.WINGS -> {
                if (!p.onGround()) p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 10, 0, false, false));
                p.fallDistance = 0;
                // Holding you up tires them: a mote every five seconds aloft.
                if (!p.onGround() && now % 100 == 0) change(s, s.colony.lost(1));
            }
            case SwarmSpec.SCATTER -> {
                p.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 15, 0, false, false));
                p.fallDistance = 0;
                if (!p.getAbilities().flying) {
                    p.getAbilities().flying = true;
                    p.onUpdateAbilities();
                }
                // You are the swarm: it stings everything round you.
                if (now % SwarmRules.stingTicks(s.colony) == 0) {
                    int stung = 0;
                    for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(s.spec.radius() + 1),
                            e -> preys(p, s, e))) {
                        if (stung++ >= SwarmRules.stingTargets(s.colony.motes())) break;
                        sting(p, s, null, e, s.colony.motes(), 1.0, now);
                    }
                }
                if (s.colony.fullness(s.spec) < SwarmRules.SCATTER_FLOOR) {
                    unshape(p, s);
                    p.displayClientMessage(Component.translatable("message.relicforge.swarm.gathered"), true);
                }
            }
            default -> {}
        }
    }

    /** Whether the shield swats {@code pr}: a live, incoming shot from someone not on your side (never a trident, hook or pearl, whose loss would cost their thrower). */
    private static boolean swats(ServerPlayer p, Projectile pr) {
        if (!pr.isAlive() || pr instanceof ThrownTrident || pr instanceof FishingHook || pr instanceof ThrownEnderpearl) return false;
        Entity owner = pr.getOwner();
        if (owner == p || owner instanceof LivingEntity le && Allies.of(p, le)) return false;
        Vec3 v = pr.getDeltaMovement();
        if (v.lengthSqr() < 0.01) return false; // spent, stuck in the ground
        return v.dot(p.getBoundingBox().getCenter().subtract(pr.position())) > 0;
    }

    /** Cast while shaped: hurl the spear, beat the wings, bash with the shield, surge scattered. */
    private static void use(ServerPlayer p, Swarm s) {
        long now = p.level().getGameTime();
        if (now < s.nextUse) return;
        s.nextUse = now + SwarmRules.USE_TICKS;
        ServerLevel level = p.serverLevel();
        Vec3 look = p.getLookAngle();
        switch (s.shaped) {
            case SwarmSpec.SPEAR -> {
                Vec3 eye = p.getEyePosition();
                CastContext base = ctx(p, s, now);
                Vec3 end = Targeting.blockEnd(base, eye, look, SwarmRules.spearRange(s.spec, s.colony));
                CastContext c = base.deeper(SwarmRules.spearShare(s.spec, s.colony));
                for (LivingEntity e : Targeting.alongRay(base, eye, end)) {
                    if (!may(p, s, e)) continue;
                    PayloadApplier.applyTo(c, e);
                    if (!EffectPrimitives.boss(e)) {
                        e.push(look.x * 0.6, 0.2, look.z * 0.6);
                        e.hurtMarked = true;
                    }
                }
                fx(level, s.genome, eye.add(look.scale(0.8)), end, (float) s.spec.radius(), SwarmLook.FX_LANCE);
                level.playSound(null, p.blockPosition(), SoundEvents.TRIDENT_THROW, SoundSource.PLAYERS, 1f, 1.4f);
                // The lance breaks into a cloud where it lands, and stays out there.
                s.shaped = "";
                for (Squad q : s.squads) {
                    q.pos = end;
                    send(p, s, q, null, end);
                }
            }
            case SwarmSpec.WINGS -> {
                p.setDeltaMovement(p.getDeltaMovement().multiply(0.6, 0, 0.6).add(look.x * 0.5, 0.85, look.z * 0.5));
                p.hurtMarked = true;
                p.fallDistance = 0;
                fx(level, s.genome, p.position().add(0, p.getBbHeight() * 0.7, 0), p.position(), 1f, SwarmLook.FX_FLAP);
                level.playSound(null, p.blockPosition(), SoundEvents.PHANTOM_FLAP, SoundSource.PLAYERS, 0.8f, 1.3f);
            }
            case SwarmSpec.SHIELD -> {
                s.nextUse = now + SwarmRules.USE_TICKS * 2;
                for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(3.5), e -> preys(p, s, e))) {
                    sting(p, s, null, e, s.colony.motes(), 1.0, now);
                    Vec3 away = e.position().subtract(p.position()).multiply(1, 0, 1);
                    away = away.lengthSqr() < 1e-4 ? look : away.normalize();
                    if (!EffectPrimitives.boss(e)) {
                        e.push(away.x * 0.9, 0.35, away.z * 0.9);
                        e.hurtMarked = true;
                    }
                }
                fx(level, s.genome, p.position().add(0, p.getBbHeight() / 2, 0), p.position(), 3.5f, SwarmLook.FX_BASH);
                level.playSound(null, p.blockPosition(), SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 1f, 0.7f);
            }
            case SwarmSpec.SCATTER -> {
                p.setDeltaMovement(p.getDeltaMovement().add(look.scale(SwarmRules.SURGE)));
                p.hurtMarked = true;
                fx(level, s.genome, p.position().add(0, p.getBbHeight() / 2, 0), p.position().add(look.scale(4)), 1f, SwarmLook.FX_SCATTER);
                level.playSound(null, p.blockPosition(), sound(s), SoundSource.PLAYERS, 1f, 1.5f);
            }
            default -> {}
        }
    }

    /** The shield takes its share of every blow (a mote per 3 it takes); scattered, blows cost motes instead of health. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onHurt(LivingHurtEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || event.getAmount() <= 0) return;
        for (Swarm s : SWARMS.values()) {
            if (!s.owner.equals(p.getUUID()) || s.shaped.isEmpty()) continue;
            if (s.shaped.equals(SwarmSpec.SHIELD) && !event.getSource().is(net.minecraft.tags.DamageTypeTags.BYPASSES_ARMOR)) {
                double taken = event.getAmount() * SwarmRules.shieldShare(s.colony);
                event.setAmount((float) (event.getAmount() - taken));
                change(s, s.colony.lost(SwarmRules.shieldCost(taken)));
                fx(p.serverLevel(), s.genome, p.getEyePosition(), p.position(), 1f, SwarmLook.FX_BLOCK);
                return;
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onAttacked(LivingAttackEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || event.getAmount() <= 0) return;
        if (event.getSource().is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        for (Swarm s : SWARMS.values()) {
            if (!s.owner.equals(p.getUUID()) || !s.shaped.equals(SwarmSpec.SCATTER)) continue;
            event.setCanceled(true);
            // Cancelling skips vanilla's invulnerability frames, so keep them here: lava mustn't eat a mote a tick.
            if (p.invulnerableTime > 10) return;
            change(s, s.colony.lost(SwarmRules.scatterCost(event.getAmount(), s.colony)));
            fx(p.serverLevel(), s.genome, p.position().add(0, p.getBbHeight() / 2, 0), p.position(), 1f, SwarmLook.FX_STING);
            p.invulnerableTime = 20;
            return;
        }
    }

    // --- nests and broods ---------------------------------------------------------------------------------------

    /** A nest in a creature (the infest primitive): who laid it, from which relic, and when it hatches. */
    private record Nest(UUID host, ServerLevel level, UUID layer, RelicGenome genome, long hatchAt, int motes) {}

    /** A brood hatched from a nest (or loosed by a bearer): a short-lived cloud that stings round it. */
    private static final class Brood {
        final UUID owner;
        final ServerLevel level;
        final RelicGenome genome;
        final CastContext ctx;
        final int id;
        Vec3 pos;
        int motes;
        final long until;
        long nextSting;
        int target = -1;

        Brood(CastContext ctx, int id, Vec3 pos, int motes, long until) {
            this.owner = ctx.caster().getUUID();
            this.level = ctx.level();
            this.genome = ctx.genome();
            this.ctx = ctx;
            this.id = id;
            this.pos = pos;
            this.motes = motes;
            this.until = until;
        }
    }

    private static final Map<UUID, Nest> NESTS = new HashMap<>();
    /** Flight each scattered player had before their first scatter: {mayfly, flying}. */
    private static final Map<UUID, boolean[]> FLIGHT = new HashMap<>();
    private static final List<Brood> BROODS = new ArrayList<>();
    /** Broods hatched mid-tick (a brood's sting killed a nest's host); they join {@link #BROODS} after the loop. */
    private static final List<Brood> HATCHED = new ArrayList<>();
    private static int broodIds;

    /** The infest primitive: lays a nest in {@code host} that hatches after {@code ticks} or when it dies. */
    public static void nest(CastContext ctx, LivingEntity host, int ticks, int motes) {
        if (!host.isAlive() || host == ctx.caster() || host instanceof ArmorStand) return;
        if ((host instanceof Player || host instanceof AbstractVillager) && !spreads(ctx.level())) return;
        if (Allies.of(ctx.caster(), host) || !Allies.pvp(ctx.caster(), host)) return;
        int m = Math.max(1, (int) Math.round(motes * (1 + 0.1 * Math.max(0, ctx.genome().rarity().ordinal() - 1))));
        NESTS.put(host.getUUID(), new Nest(host.getUUID(), ctx.level(), ctx.caster().getUUID(), ctx.genome(),
                ctx.level().getGameTime() + Math.max(20, ticks), m));
        ctx.level().playSound(null, host.blockPosition(), SoundEvents.BEEHIVE_WORK, SoundSource.PLAYERS, 0.8f, 0.8f);
    }

    private static void nestDied(LivingEntity dead) {
        Nest n = NESTS.remove(dead.getUUID());
        // Dying hatches it at once, half again as many: what it fed on fed them too.
        if (n != null) hatch(n, dead.getBoundingBox().getCenter(), (int) Math.round(n.motes() * 1.5));
    }

    private static void hatch(Nest n, Vec3 at, int motes) {
        Entity layer = n.level().getEntity(n.layer());
        if (!(layer instanceof LivingEntity owner)) return;
        CastContext ctx = CastContext.of(owner, n.genome(), 1.0);
        brood(ctx, at, motes, 8 * 20);
    }

    /** A brood of {@code motes} at {@code at}, stinging round it for {@code ticks}. */
    private static void brood(CastContext ctx, Vec3 at, int motes, int ticks) {
        Brood b = new Brood(ctx, broodIds++ & 0xFFFF, at, motes, ctx.level().getGameTime() + ticks);
        HATCHED.add(b);
        fx(ctx.level(), ctx.genome(), at, at, 1f, SwarmLook.FX_HATCH);
        ctx.level().playSound(null, BlockPos.containing(at), SoundEvents.BEEHIVE_EXIT, SoundSource.PLAYERS, 1f, 0.9f);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || NESTS.isEmpty() && BROODS.isEmpty() && HATCHED.isEmpty()) return;
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        Iterator<Nest> nests = NESTS.values().iterator();
        while (nests.hasNext()) {
            Nest n = nests.next();
            Entity host = n.level().getEntity(n.host());
            long now = n.level().getGameTime();
            if (!(host instanceof LivingEntity le) || !le.isAlive()) {
                nests.remove();
                continue;
            }
            if (now >= n.hatchAt()) {
                nests.remove();
                hatch(n, le.getBoundingBox().getCenter(), n.motes());
            } else if (now % 10 == 0) {
                Visuals.send(n.level(), Kind.SWARM, n.genome(), le.position(), new Vec3(le.getId(),
                        SwarmLook.code(SwarmLook.BROOD_SQUAD, SwarmLook.NEST), n.motes()), le.getBbWidth(), -1);
            }
        }
        BROODS.addAll(HATCHED);
        HATCHED.clear();
        Iterator<Brood> broods = BROODS.iterator();
        while (broods.hasNext()) {
            Brood b = broods.next();
            if (broodTick(b)) broods.remove();
        }
        BROODS.addAll(HATCHED);
        HATCHED.clear();
    }

    /** One tick of a brood; true when it's done (its time is up, or it's all dead). */
    private static boolean broodTick(Brood b) {
        long now = b.level.getGameTime();
        Entity o = b.level.getEntity(b.owner);
        if (!(o instanceof LivingEntity owner) || b.motes <= 0) return true;
        if (now >= b.until) {
            // What's left of the brood flies home and joins its layer's colony.
            if (owner instanceof ServerPlayer p) {
                Swarm home = SWARMS.get(key(p.getUUID(), b.genome.seed()));
                for (Swarm s : home != null ? List.of(home) : SWARMS.values()) {
                    if (s.owner.equals(p.getUUID())) {
                        change(s, s.colony.gained(b.motes, s.spec));
                        fx(b.level, b.genome, b.pos, p.getEyePosition(), 1f, SwarmLook.FX_GATHER);
                        break;
                    }
                }
            }
            return true;
        }
        CastContext ctx = b.ctx;
        LivingEntity target = b.target >= 0 && b.level.getEntity(b.target) instanceof LivingEntity le && le.isAlive() ? le : null;
        if (target == null) {
            target = null;
            double best = 36;
            for (LivingEntity e : b.level.getEntitiesOfClass(LivingEntity.class, new AABB(b.pos, b.pos).inflate(6), e -> broodPrey(ctx, owner, e))) {
                double d = e.distanceToSqr(b.pos);
                if (d < best) {
                    best = d;
                    target = e;
                }
            }
            b.target = target == null ? -1 : target.getId();
        }
        if (target != null) {
            b.pos = fly(b.pos, target.getBoundingBox().getCenter(), 0.5);
            if (now >= b.nextSting && b.pos.distanceTo(target.getBoundingBox().getCenter()) < 2 + target.getBbWidth()) {
                b.nextSting = now + 10;
                double share = 0.35 * 0.5 * (0.35 + 0.65 * Math.min(1, b.motes / 12.0));
                AfflictionService.damage(ctx, target, ctx.profile().damage() * share);
                fx(b.level, b.genome, target.getBoundingBox().getCenter(), b.pos, target.getBbWidth(), SwarmLook.FX_STING);
                if (owner.getRandom().nextDouble() < 0.08) b.motes--;
            }
        }
        if (now % SwarmLook.PULSE == 0) {
            Visuals.send(b.level, Kind.SWARM, b.genome, b.pos, new Vec3(-1, SwarmLook.code(SwarmLook.BROOD_SQUAD + (b.id % 8), SwarmLook.BROOD), b.motes),
                    1.5f, target == null ? -1 : target.getId());
        }
        return false;
    }

    private static boolean broodPrey(CastContext ctx, LivingEntity owner, LivingEntity e) {
        if (e == owner || !e.isAlive() || e instanceof ArmorStand || Allies.of(owner, e) || !Allies.pvp(owner, e)) return false;
        if (!Targeting.isValidTarget(ctx, e)) return false;
        if (owner instanceof Mob m && e == m.getTarget()) return true; // a monster's brood goes for what it's fighting
        if ((e instanceof Player || e instanceof AbstractVillager) && !spreads(ctx.level())) return false;
        return e instanceof Enemy || e instanceof Mob m && m.getTarget() == owner || NESTS.containsKey(e.getUUID());
    }

    // --- endings ------------------------------------------------------------------------------------------------

    private static void end(ServerPlayer p, Swarm s) {
        unshape(p, s);
        if (s.dirty) store(p, s);
        for (Squad q : s.squads) fx(p.serverLevel(), s.genome, q.pos, p.getEyePosition(), 1f, SwarmLook.FX_GATHER);
    }

    private static void endAll(ServerPlayer p) {
        Iterator<Swarm> it = SWARMS.values().iterator();
        while (it.hasNext()) {
            Swarm s = it.next();
            if (!s.owner.equals(p.getUUID())) continue;
            end(p, s);
            it.remove();
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) endAll(p);
    }

    @SubscribeEvent
    public static void onChangeDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) endAll(p);
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) endAll(p);
    }

    @SubscribeEvent
    public static void onServerStopped(net.minecraftforge.event.server.ServerStoppedEvent event) {
        SWARMS.clear();
        NESTS.clear();
        BROODS.clear();
        HATCHED.clear();
        FLIGHT.clear();
    }

    private static void fx(ServerLevel level, RelicGenome genome, Vec3 a, Vec3 b, float radius, int what) {
        Visuals.send(level, Kind.SWARM_FX, genome, a, b, radius, what);
    }

    /** Number of live swarms (for tests and debugging). */
    public static int live() {
        return SWARMS.size();
    }

}
