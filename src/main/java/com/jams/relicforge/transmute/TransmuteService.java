package com.jams.relicforge.transmute;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.block.RelicSpikeBlock;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Casters;
import com.jams.relicforge.cast.ElementStyle;
import com.jams.relicforge.cast.PayloadApplier;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.rite.TransmutationRite;
import com.jams.relicforge.core.transmute.Circle;
import com.jams.relicforge.core.transmute.CircleBook;
import com.jams.relicforge.core.transmute.Ground;
import com.jams.relicforge.core.transmute.Plan;
import com.jams.relicforge.core.transmute.Shape;
import com.jams.relicforge.core.transmute.Toll;
import com.jams.relicforge.core.transmute.TransmutePanel;
import com.jams.relicforge.core.transmute.TransmuteSpec;
import com.jams.relicforge.core.visual.ConjureMotion;
import com.jams.relicforge.effect.AfflictionService;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.effect.TerrainSpikes;
import com.jams.relicforge.network.VfxPacket;
import com.jams.relicforge.rank.Earthworks;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.registry.ModEffects;
import com.jams.relicforge.rite.RiteHandler;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.summon.ThrallService;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Transmutation in play (core.rite.TransmutationRite). A cast claps the relic's ready circle into the ground: the
 * circle is drawn where you stand (or crawls out to where you aim), the ground round it is taken (Earthworks: claims
 * and protections hold, nothing with a block entity, a fluid or an unbreakable hardness) and comes up again as the
 * shape, made of exactly the blocks taken (sand comes up as glass, anything that would fall is made firm). After the
 * rite's seconds the shape crumbles and the ground grows back. What the ground was decides how the shape bites
 * ({@link #bite}); the first time a relic works a ground, and when it masters one, its book gains insight, and so
 * does each kill its shapes make.
 *
 * <p>A shape's blocks are real but never drop anything: breaking one, or blowing it up, just takes it away (the
 * ground it came from still grows back), and a server stopping puts every shape back into the ground at once, so
 * nothing is ever gained or lost. Only a player transmutes ground; a creature bearing the relic raises spikes.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class TransmuteService {
    private TransmuteService() {}

    public static final String BOOK = "relicforge_circles";
    /** How far Petrify looks for the creature you aim at, past the circle's reach. */
    static final double PETRIFY_REACH = 16;

    /** A shape's block in the world. */
    record Made(BlockPos pos, BlockState state) {}

    /** One standing shape: what it's made of, where that came from, and when it goes back. */
    static final class Live {
        final CastContext ctx;
        final ServerLevel level;
        final List<Made> made = new ArrayList<>();
        final List<Earthworks.Taken> taken;
        boolean done;

        Live(CastContext ctx, List<Earthworks.Taken> taken) {
            this.ctx = ctx;
            this.level = ctx.level();
            this.taken = taken;
        }
    }

    private static final Map<UUID, Deque<Live>> BY_OWNER = new ConcurrentHashMap<>();
    private static final Map<ResourceKey<Level>, Map<Long, Live>> AT = new ConcurrentHashMap<>();

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (ctx.echo() || ctx.depth() > 0) return Targeting.Hit.none();
            if (!(ctx.caster() instanceof ServerPlayer p)) {
                bearer(ctx);
                return Targeting.Hit.none();
            }
            // Turning to the next circle never reaches here: it's a free press (CastingService, next).
            com.jams.relicforge.cast.PressBindings.taken(p, ctx.genome());
            clap(ctx.withIntensity(1.0), p, rite, null, false);
            return Targeting.Hit.none();
        }

        @Override
        public void trigger(CastContext ctx, Rite rite, String trigger, LivingEntity subject) {
            if (!trigger.equals(Rite.HIT) || subject == null) return;
            if (ctx.caster() instanceof ServerPlayer p) clap(ctx, p, rite, subject, true);
            else bearer(ctx);
        }

        /** No circle drawn, a clap off the ground or nobody to petrify: no cast, nothing spent. */
        @Override
        public Component refusal(ServerPlayer player, RelicGenome genome, Rite rite, @Nullable String action) {
            return TransmuteService.refusal(player, genome, action);
        }

        @Override
        public List<CastBindings.Action> actions(ServerPlayer player, RelicGenome genome, Rite rite) {
            List<CastBindings.Action> out = new ArrayList<>();
            out.add(CastBindings.Action.of(TransmutationRite.CLAP, 10, CastBindings.Input.CAST));
            CircleBook book = book(ThrallService.relicStack(player, genome.seed()), TransmuteSpec.of(rite));
            if (book.circles().stream().filter(c -> !c.empty()).count() > 1) {
                out.add(CastBindings.Action.of(TransmutationRite.NEXT, 10, CastBindings.Input.SNEAK_CAST));
            }
            return out;
        }

        @Override
        public com.jams.relicforge.core.ui.panel.Page panel(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite,
                Map<String, String> view) {
            TransmuteSpec spec = TransmuteSpec.of(rite);
            return TransmutePanel.page(book(stack, spec), spec, genome.seed());
        }

        @Override
        public void apply(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite,
                com.jams.relicforge.core.ui.panel.PanelAction action, Map<String, String> view) {
            TransmuteSpec spec = TransmuteSpec.of(rite);
            CircleBook book = book(stack, spec);
            TransmutePanel.Applied a = TransmutePanel.apply(book, spec, genome.seed(), action);
            if (a.book().equals(book)) return;
            setBook(stack, a.book());
            SpatialCore.get(player).ifPresent(SpatialCore::markAllDirty);
            if (a.toll() != null) {
                // Human transmutation takes its price at once.
                player.displayClientMessage(Component.translatable("message.relicforge.transmute.toll." + a.toll().id())
                        .withStyle(ChatFormatting.DARK_RED), true);
                player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 1.2f, 0.6f);
                player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.SCULK_SHRIEKER_SHRIEK, SoundSource.PLAYERS, 0.5f, 0.5f);
                player.hurt(player.damageSources().magic(), 1);
                tolls(player);
                com.jams.relicforge.advancement.CodeAdvancements.award(player, "cornerstones/transmutation_mythic");
            }
        }
    };

    // --- the book --------------------------------------------------------------------------------------

    /** The relic's book, fitted to its rite; a fresh one if it has none yet. */
    public static CircleBook book(ItemStack stack, TransmuteSpec spec) {
        CompoundTag tag = stack.getTag();
        CircleBook b = tag == null || !tag.contains(BOOK) ? null : CircleBook.fromJson(tag.getString(BOOK));
        return (b == null ? spec.fresh() : b).fit(spec);
    }

    public static void setBook(ItemStack stack, CircleBook book) {
        if (stack.isEmpty()) return;
        stack.getOrCreateTag().putString(BOOK, book.toJson());
    }

    private static void save(ServerPlayer p, ItemStack stack, CircleBook book) {
        setBook(stack, book);
        SpatialCore.get(p).ifPresent(SpatialCore::markAllDirty);
    }

    /** Sneak-cast: the next drawn circle is ready (free, even while the relic rests). */
    public static void next(ServerPlayer p, RelicGenome genome) {
        ItemStack stack = ThrallService.relicStack(p, genome.seed());
        TransmuteSpec spec = TransmuteSpec.of(genome.signature().rite());
        CircleBook book = book(stack, spec).next();
        save(p, stack, book);
        Circle c = book.ready();
        p.displayClientMessage(Component.translatable("message.relicforge.transmute.ready", book.selected() + 1,
                Component.translatable("panel.relicforge.circles.shape." + c.shape()), c.size()).withStyle(ChatFormatting.GOLD), true);
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.8f, 1.2f);
    }

    /**
     * Before the cast is paid for (the handler's refusal, after the press chose the clap): why the ready circle can't be
     * clapped right now, or null. No circle drawn; a clap off the ground (without circleless); Petrify with no one in
     * reach to petrify.
     */
    @Nullable
    private static Component refusal(ServerPlayer p, RelicGenome genome, @Nullable String action) {
        if (action != null && !action.equals(TransmutationRite.CLAP)) return null; // another move of the relic's own
        Rite rite = genome.signature().rite();
        if (!rite.kind().equals(TransmutationRite.ID) || !rite.trigger().equals(Rite.CAST)) return null;
        TransmuteSpec spec = TransmuteSpec.of(rite);
        ItemStack stack = ThrallService.relicStack(p, genome.seed());
        if (stack.isEmpty()) return null; // not a relic in hand or core: nothing here to refuse
        Circle c = book(stack, spec).ready();
        if (c.empty()) return Component.translatable("message.relicforge.transmute.no_circle", Component.keybind("key.relicforge.panel"));
        if (!p.mayBuild()) return Component.translatable("message.relicforge.transmute.cannot");
        if (!spec.circleless() && !p.onGround() && !p.isInWater()) return Component.translatable("message.relicforge.transmute.airborne");
        if (c.kind() == Shape.PETRIFY) {
            LivingEntity t = aimedAt(p, PETRIFY_REACH);
            // The same test the clap makes, so a petrify that would find nobody is refused before it's paid for.
            if (t == null || t == p || !t.isAlive() || !mayStrike(CastContext.of(p, genome, 1.0), t)) {
                return Component.translatable("message.relicforge.transmute.no_one");
            }
        }
        return null;
    }

    /**
     * Whether a shape may strike or encase {@code e}: a valid target (never your own thralls, servants, summons or spirit)
     * and, for a player, one PvP allows (the bite, the shell and the throw land without an attacker: Allies.pvp).
     */
    static boolean mayStrike(CastContext ctx, LivingEntity e) {
        return Targeting.isValidTarget(ctx, e) && com.jams.relicforge.support.Allies.pvp(ctx.caster(), e);
    }

    // --- clapping --------------------------------------------------------------------------------------

    /**
     * Claps the ready circle. {@code at} non-null (a hit rite): the circle opens under that creature at once, with no
     * clap. Otherwise near circles open at your feet, far ones where you aim, after the clap.
     */
    static void clap(CastContext ctx, ServerPlayer p, Rite rite, @Nullable LivingEntity at, boolean onHit) {
        ItemStack stack = ThrallService.relicStack(p, ctx.genome().seed());
        if (stack.isEmpty()) return;
        TransmuteSpec spec = TransmuteSpec.of(rite);
        CircleBook book = book(stack, spec);
        Circle circle = book.ready();
        if (circle.empty()) {
            if (!onHit) p.displayClientMessage(Component.translatable("message.relicforge.transmute.no_circle", Component.keybind("key.relicforge.panel")).withStyle(ChatFormatting.GRAY), true);
            return;
        }
        if (!Casters.mayAlterTerrain(ctx) || !p.mayBuild()) {
            if (!onHit) p.displayClientMessage(Component.translatable("message.relicforge.transmute.cannot").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        Shape shape = circle.kind();
        ServerLevel level = ctx.level();
        Direction facing = p.getDirection();
        LivingEntity target = shape == Shape.PETRIFY ? (at != null ? at : aimedAt(p, PETRIFY_REACH)) : at;
        if (shape == Shape.PETRIFY && (target == null || !mayStrike(ctx, target))) {
            if (!onHit) p.displayClientMessage(Component.translatable("message.relicforge.transmute.no_one").withStyle(ChatFormatting.GRAY), true);
            return;
        }

        // Where the circle opens.
        BlockPos feet = TerrainSpikes.groundAt(level, p.blockPosition());
        if (feet == null) feet = p.blockPosition();
        BlockPos origin;
        if (target != null) {
            origin = TerrainSpikes.groundAt(level, target.blockPosition());
            if (origin == null) origin = target.blockPosition();
        } else if (circle.far() && shape != Shape.REBUILD) {
            origin = aimedGround(p, spec.reach());
            if (origin == null) origin = feet;
        } else {
            origin = feet;
        }
        int clap = onHit || spec.circleless() ? 0 : TransmuteSpec.CLAP_TICKS;
        int crawl = (int) Math.round(Math.sqrt(origin.distSqr(feet)) / 2);
        float radius = (float) Math.min(spec.harvest(), 1.5 + circle.size());
        Vec3 face = new Vec3(facing.getStepX(), 0, facing.getStepZ());
        Vec3 centre = Vec3.atBottomCenterOf(origin);
        if (clap > 0) {
            RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.2f, 1.6f);
            RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), SoundEvents.STONE_HIT, SoundSource.PLAYERS, 1.0f, 0.6f);
            p.swing(net.minecraft.world.InteractionHand.MAIN_HAND, true);
            p.swing(net.minecraft.world.InteractionHand.OFF_HAND, true);
        }
        if (crawl > 0) Visuals.line(ctx, Vec3.atBottomCenterOf(feet).add(0, 0.1, 0), centre.add(0, 0.1, 0), 3);
        Visuals.send(level, VfxPacket.Kind.TRANSMUTE, ctx.genome(), centre, face, radius, guess(level, origin).ordinal());
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/transmutation");
        BlockPos o = origin;
        LivingEntity t = target;
        RelicScheduler.later(clap + crawl, () -> {
            if (!p.isAlive() || p.level() != level) return;
            answer(ctx, p, spec, circle, o, facing, t, radius);
        });
    }

    /** The ground answers: it's taken, the shape rises, and the book learns. */
    private static void answer(CastContext ctx, ServerPlayer p, TransmuteSpec spec, Circle circle, BlockPos opened, Direction facing,
            @Nullable LivingEntity target, float radius) {
        ServerLevel level = ctx.level();
        Shape shape = circle.kind();
        BlockPos origin = opened;
        // A cannon opened round you stands at your side, not on you.
        if (shape == Shape.CANNON && column(origin.getX(), origin.getZ()) == column(p.getBlockX(), p.getBlockZ())) {
            BlockPos side = TerrainSpikes.groundAt(level, origin.relative(facing.getClockWise(), 2));
            origin = side != null ? side : origin.relative(facing.getClockWise(), 2);
        }
        int size = Math.min(circle.size(), spec.maxSize());
        List<Plan.Cell> cells = Plan.of(shape, size);
        Set<Long> skip = new HashSet<>();
        for (Long col : Plan.footprint(cells)) {
            int x = (int) (col >> 32), z = (int) (long) col;
            BlockPos w = world(origin, facing, x, 0, z);
            skip.add(column(w.getX(), w.getZ()));
        }
        skip.add(column(p.getBlockX(), p.getBlockZ()));
        if (target != null) skip.add(column(target.getBlockX(), target.getBlockZ()));
        int need = shape.cost(size);
        // A dome stands on the ground it covers, so it draws from round its rim.
        int reach = shape == Shape.DOME ? Math.max(spec.harvest(), (int) Math.ceil(shape.dims(size).radius()) + 4) : spec.harvest();
        List<Earthworks.Taken> taken = harvest(ctx, origin, need, reach, skip);
        Map<Ground, Integer> count = new EnumMap<>(Ground.class);
        List<BlockState> material = new ArrayList<>();
        for (Earthworks.Taken tk : taken) {
            Ground g = classify(tk.state());
            count.merge(g, 1, Integer::sum);
            material.add(madeAs(tk.state(), g));
        }
        // Exchange: what the ground can't give, an enemy's blood makes up.
        int missing = need - material.size();
        if (missing > 0 && spec.exchange()) {
            int bled = bleed(ctx, origin, missing, target);
            BlockState flesh = ModBlocks.RELIC_RAMPART.get().defaultBlockState()
                    .setValue(RelicSpikeBlock.ELEMENT, ElementStyle.index("blood")).setValue(RelicSpikeBlock.PERMANENT, false);
            for (int i = 0; i < bled; i++) material.add(flesh);
            if (bled > 0) count.merge(Ground.FLESH, bled, Integer::sum);
        }
        if (material.size() < shape.least(size)) {
            Earthworks.restore(level, taken);
            p.displayClientMessage(Component.translatable("message.relicforge.transmute.thin", material.size(), need).withStyle(ChatFormatting.GRAY), true);
            RelicSounds.play(level, origin.getX() + 0.5, origin.getY(), origin.getZ() + 0.5, SoundEvents.GRAVEL_BREAK, SoundSource.PLAYERS, 0.8f, 1.4f);
            return;
        }
        Ground ground = count.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(Ground.STONE);
        Visuals.send(level, VfxPacket.Kind.TRANSMUTE, ctx.genome(), Vec3.atBottomCenterOf(origin),
                new Vec3(facing.getStepX(), 0, facing.getStepZ()), radius, ground.ordinal() + 16);
        RelicSounds.play(level, origin.getX() + 0.5, origin.getY(), origin.getZ() + 0.5, SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.6f, 0.5f);
        RelicSounds.play(level, origin.getX() + 0.5, origin.getY(), origin.getZ() + 0.5, SoundEvents.ROOTED_DIRT_BREAK, SoundSource.PLAYERS, 1.2f, 0.6f);

        // The book learns from the ground it worked.
        ItemStack stack = ThrallService.relicStack(p, ctx.genome().seed());
        CircleBook book = book(stack, spec);
        CircleBook.Studied studied = book.used(ground);
        if (!stack.isEmpty()) save(p, stack, studied.book());
        if (studied.firstTime()) p.displayClientMessage(Component.translatable("message.relicforge.transmute.studied",
                Component.translatable("panel.relicforge.ground." + ground.id()), studied.gained()).withStyle(ChatFormatting.GOLD), true);
        // A ground mastered is the book's milestone: a banner, as the other cornerstones' big moments are (rf442).
        else if (studied.masteredNow()) com.jams.relicforge.juice.Juice.banner(p, Component.translatable("message.relicforge.transmute.mastered",
                Component.translatable("panel.relicforge.ground." + ground.id()), studied.gained()), null,
                com.jams.relicforge.effect.Statuses.colour(ctx.genome()), "banner");
        double power = spec.power() * shape.hit * ground.power * (studied.book().mastered(ground) ? TransmuteSpec.MASTERY_BONUS : 1.0);

        Live live = new Live(ctx, taken);
        keep(p.getUUID(), live);
        Shaper s = new Shaper(live, p, origin, facing, ground, power, material, size);
        int stand = (int) Math.round(spec.seconds() * 20);
        switch (shape) {
            case SPEAR -> { s.spears(shape.dims(size)); stand /= 2; }
            case WALL -> s.cells(Plan.truncate(cells, material.size()), Shaper.Push.SHOVE);
            case PILLAR -> s.pillar(Plan.truncate(cells, material.size()));
            case LANCE -> s.cells(Plan.truncate(cells, material.size()), Shaper.Push.IMPALE);
            case DOME -> s.cells(Plan.truncate(cells, material.size()), Shaper.Push.NONE);
            case CANNON -> s.cannon(Plan.truncate(cells, Plan.CANNON_BODY), shape.dims(size), material.size() - Plan.CANNON_BODY);
            case PETRIFY -> stand = s.petrify(target, shape.dims(size));
            case REBUILD -> s.rebuild(shape.dims(size));
        }
        RelicScheduler.later(stand, () -> end(live));
    }

    /** Builds one shape: the blocks rising, and what they do to what's in the way. */
    static final class Shaper {
        enum Push { NONE, SHOVE, IMPALE }

        final Live live;
        final CastContext ctx;
        final ServerPlayer p;
        final BlockPos origin;
        final Direction facing;
        final Ground ground;
        final double power;
        final List<BlockState> material;
        final int size;
        final Set<Integer> struck = new HashSet<>();
        int used;
        boolean killed;

        Shaper(Live live, ServerPlayer p, BlockPos origin, Direction facing, Ground ground, double power, List<BlockState> material, int size) {
            this.live = live;
            this.ctx = live.ctx;
            this.p = p;
            this.origin = origin;
            this.facing = facing;
            this.ground = ground;
            this.power = power;
            this.material = material;
            this.size = size;
        }

        @Nullable
        BlockState nextBlock() {
            return used < material.size() ? material.get(used++) : null;
        }

        void cells(List<Plan.Cell> cells, Push push) {
            for (Plan.Cell c : cells) {
                BlockState state = nextBlock();
                if (state == null) return;
                BlockPos pos = world(origin, facing, c.x(), c.y(), c.z());
                rise(live, pos, state, c.delay());
                if (push == Push.NONE || c.y() != 0) continue;
                RelicScheduler.later(c.delay() + 2, () -> {
                    for (LivingEntity e : live.level.getEntitiesOfClass(LivingEntity.class, new AABB(pos).inflate(0.4, 0.5, 0.4))) {
                        if (push == Push.IMPALE) {
                            if (strike(e, 1.0)) launch(e, 0.65);
                        } else if (e != p) {
                            Vec3 out = new Vec3(facing.getStepX(), 0, facing.getStepZ()).scale(0.8);
                            if (strike(e, 1.0) || !Targeting.isValidTarget(ctx, e)) {
                                e.setDeltaMovement(e.getDeltaMovement().add(out.x, 0.35, out.z));
                                e.hurtMarked = true;
                            }
                        }
                    }
                    if (push == Push.IMPALE && c.z() % 3 == 1) RelicSounds.play(live.level, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5,
                            SoundEvents.POINTED_DRIPSTONE_LAND, SoundSource.PLAYERS, 1.0f, 0.6f);
                });
            }
        }

        /** Spears: one up through each enemy in reach (nearest first), the rest round the circle. */
        void spears(Shape.Dims d) {
            Vec3 c = Vec3.atBottomCenterOf(origin);
            List<LivingEntity> foes = new ArrayList<>(Targeting.around(ctx, c, d.radius()));
            foes.removeIf(e -> e == p || !e.onGround() && !e.isInWater());
            foes.sort(java.util.Comparator.comparingDouble(e -> e.distanceToSqr(c)));
            int made = 0;
            for (LivingEntity foe : foes) {
                if (made >= d.count()) break;
                BlockPos g = TerrainSpikes.groundAt(live.level, foe.blockPosition());
                if (g == null) continue;
                if (strike(foe, 1.0)) launch(foe, 0.75);
                spear(g, d.height(), 2 + made);
                made++;
            }
            var rng = live.level.getRandom();
            for (int i = 0; i < d.count() * 4 && made < d.count(); i++) {
                double a = rng.nextDouble() * Math.PI * 2, r = 1.5 + rng.nextDouble() * Math.max(0.5, d.radius() - 1.5);
                BlockPos g = TerrainSpikes.groundAt(live.level, BlockPos.containing(c.x + Math.cos(a) * r, c.y, c.z + Math.sin(a) * r));
                if (g == null || column(g.getX(), g.getZ()) == column(p.getBlockX(), p.getBlockZ())) continue;
                spear(g, d.height(), 2 + made);
                made++;
            }
            RelicSounds.play(live.level, c.x, c.y, c.z, SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, 1.0f, 0.6f);
        }

        private void spear(BlockPos base, int height, int delay) {
            for (int y = 0; y < height; y++) {
                BlockState s = nextBlock();
                if (s == null) return;
                rise(live, base.above(y), s, delay + y * ConjureMotion.ROW_TICKS);
            }
        }

        /** A pillar: under your feet it throws you up onto its top; out where you aim it throws up what stands there. */
        void pillar(List<Plan.Cell> cells) {
            int h = cells.size();
            boolean under = column(origin.getX(), origin.getZ()) == column(p.getBlockX(), p.getBlockZ());
            if (under) {
                p.setDeltaMovement(p.getDeltaMovement().x, lift(h + 0.6), p.getDeltaMovement().z);
                p.hurtMarked = true;
                p.fallDistance = 0;
            } else {
                for (LivingEntity e : live.level.getEntitiesOfClass(LivingEntity.class, new AABB(origin).inflate(0.6, 1, 0.6))) {
                    if (strike(e, 1.0)) launch(e, lift(h + 1.5));
                }
            }
            cells(cells, Push.NONE);
        }

        /** A cannon of the ground beside you: it fires its shells (more ground) at whatever you look at. */
        void cannon(List<Plan.Cell> body, Shape.Dims d, int shells) {
            BlockPos at = origin;
            for (Plan.Cell c : body) {
                BlockState s = nextBlock();
                if (s == null) break;
                rise(live, world(at, facing, c.x(), c.y(), c.z()), s, c.delay());
            }
            BlockState shell = used < material.size() ? material.get(used) : material.get(0);
            Vec3 muzzle = Vec3.atBottomCenterOf(at).add(facing.getStepX() * Plan.MUZZLE_Z, Plan.MUZZLE_Y, facing.getStepZ() * Plan.MUZZLE_Z);
            int n = Math.min(d.count(), Math.max(0, shells));
            for (int k = 0; k < n; k++) {
                RelicScheduler.later(16 + k * 14, () -> {
                    if (live.done || !p.isAlive()) return;
                    Vec3 eye = p.getEyePosition();
                    HitResult hit = live.level.clip(new ClipContext(eye, eye.add(p.getLookAngle().scale(48)), ClipContext.Block.COLLIDER,
                            ClipContext.Fluid.NONE, p));
                    Vec3 land = hit.getLocation();
                    int flight = (int) Math.max(10, Math.min(40, 8 + land.distanceTo(muzzle) * 0.5));
                    Visuals.send(live.level, VfxPacket.Kind.SIEGE, ctx.genome(), muzzle, land, flight, 1);
                    RelicSounds.play(live.level, muzzle.x, muzzle.y, muzzle.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.8f, 1.4f);
                    RelicScheduler.later(flight, () -> {
                        for (LivingEntity e : Targeting.inArea(ctx, land, d.radius())) {
                            if (strike(e, 1.0)) {
                                Vec3 out = e.position().subtract(land).multiply(1, 0, 1);
                                if (out.lengthSqr() > 1e-4) out = out.normalize();
                                e.setDeltaMovement(e.getDeltaMovement().add(out.scale(0.5)).add(0, 0.35, 0));
                                e.hurtMarked = true;
                            }
                        }
                        Visuals.send(live.level, VfxPacket.Kind.SIEGE, ctx.genome(), land, Vec3.ZERO, (float) d.radius(), 2);
                        Visuals.crumble(live.level, BlockPos.containing(land), shell);
                        RelicSounds.play(live.level, land.x, land.y, land.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 1.2f, 0.8f);
                    });
                });
            }
        }

        /** Petrify: a shell of the ground closes round the creature and holds it; when it breaks, so does the creature. */
        int petrify(@Nullable LivingEntity target, Shape.Dims d) {
            int hold = (int) Math.round(d.share() * 20);
            if (target == null || !target.isAlive()) return 10;
            BlockPos feet = target.blockPosition();
            List<BlockPos> shell = new ArrayList<>();
            for (int y = 0; y < 2; y++) {
                for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) if (dx != 0 || dz != 0) shell.add(feet.offset(dx, y, dz));
            }
            shell.add(feet.above(2));
            for (int i = 0; i < shell.size(); i++) {
                BlockState s = nextBlock();
                if (s == null) break;
                rise(live, shell.get(i), s, i / 8 * 3);
            }
            boolean boss = com.jams.relicforge.cast.EffectPrimitives.boss(target);
            if (!boss) {
                target.setDeltaMovement(0, Math.min(0, target.getDeltaMovement().y), 0);
                target.hurtMarked = true;
                target.addEffect(new MobEffectInstance(ModEffects.ROOTED.get(), hold, 0, false, true), p);
                target.addEffect(new MobEffectInstance(ModEffects.STUNNED.get(), hold, 0, false, true), p);
                target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, hold, 4, false, false), p);
            }
            RelicSounds.play(live.level, target.getX(), target.getY(), target.getZ(), SoundEvents.STONE_PLACE, SoundSource.PLAYERS, 1.4f, 0.5f);
            RelicScheduler.later(hold, () -> {
                if (target.isAlive()) strike(target, 1.0);
                RelicSounds.play(live.level, target.getX(), target.getY(), target.getZ(), SoundEvents.DECORATED_POT_SHATTER, SoundSource.PLAYERS, 1.4f, 0.6f);
            });
            return hold;
        }

        /** Rebuild: the ground taken goes into you, a share of your health back, and grows back in its own time. */
        void rebuild(Shape.Dims d) {
            float heal = (float) (p.getMaxHealth() * d.share() * Math.min(1.0, material.size() / (double) Shape.REBUILD.cost(size)));
            int pulses = 4;
            for (int k = 0; k < pulses; k++) {
                RelicScheduler.later(k * 5, () -> {
                    if (!p.isAlive()) return;
                    p.heal(heal / pulses);
                    Visuals.send(live.level, VfxPacket.Kind.HEAL, ctx.genome(), p.position(), Vec3.ZERO, 1.2f, 1);
                });
            }
            // The ground flows into you.
            for (int k = 0; k < Math.min(6, live.taken.size()); k++) {
                Earthworks.Taken t = live.taken.get(k * live.taken.size() / Math.min(6, live.taken.size()));
                Visuals.line(ctx, Vec3.atCenterOf(t.pos()), p.getBoundingBox().getCenter(), 3);
            }
            p.removeEffect(MobEffects.POISON);
            p.removeEffect(MobEffects.WITHER);
            RelicSounds.play(live.level, p.getX(), p.getY(), p.getZ(), SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.PLAYERS, 1.2f, 0.7f);
        }

        /** Hits {@code e} once per shape with the relic's payloads, as hard as the ground and the shape say. */
        boolean strike(LivingEntity e, double mult) {
            // Allies.pvp: the ground's bite and the throw land without an attacker, so a player PvP spares is skipped here.
            if (live.done || e == p || !e.isAlive() || !mayStrike(ctx, e) || !struck.add(e.getId())) return false;
            PayloadApplier.applyTo(ctx.withIntensity(power * mult), e);
            bite(ctx, e, ground);
            if (!e.isAlive() && !killed) {
                killed = true;
                learnKill(p, ctx.genome());
            }
            return true;
        }

        private static void launch(LivingEntity e, double up) {
            if (com.jams.relicforge.cast.EffectPrimitives.boss(e)) return;
            e.setDeltaMovement(e.getDeltaMovement().x * 0.3, Math.max(e.getDeltaMovement().y, up), e.getDeltaMovement().z * 0.3);
            e.hurtMarked = true;
        }
    }

    /** The upward speed that throws a creature about {@code blocks} high (gravity 0.08 a tick, drag 0.98). */
    static double lift(double blocks) {
        for (double v = 0.4; v < 3; v += 0.02) {
            double h = 0, vy = v;
            while (vy > 0) {
                h += vy;
                vy = (vy - 0.08) * 0.98;
            }
            if (h >= blocks) return v;
        }
        return 3;
    }

    /** What the ground a shape was made of does to what it hits, on top of the hit itself. */
    static void bite(CastContext ctx, LivingEntity e, Ground ground) {
        if (!e.isAlive()) return;
        boolean boss = com.jams.relicforge.cast.EffectPrimitives.boss(e);
        switch (ground) {
            case SAND -> e.addEffect(new MobEffectInstance(ModEffects.SHREDDED.get(), 100, 0, false, true), ctx.caster());
            case ICE -> e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 80, 1, false, true), ctx.caster());
            case NETHER -> e.setSecondsOnFire(4);
            case WOOD -> {
                if (!boss) e.addEffect(new MobEffectInstance(ModEffects.ROOTED.get(),
                        com.jams.relicforge.stats.StatEffects.statusTicks(e, ModEffects.ROOTED.get(), 30), 0, false, true), ctx.caster());
            }
            case EARTH -> {
                if (!boss) {
                    e.setDeltaMovement(e.getDeltaMovement().add(0, 0.25, 0));
                    e.hurtMarked = true;
                }
            }
            case CRYSTAL -> e.addEffect(new MobEffectInstance(MobEffects.GLOWING, 120, 0, false, false), ctx.caster());
            case FLESH -> ctx.caster().heal(1.0f);
            default -> {}
        }
    }

    // --- ground -----------------------------------------------------------------------------------------

    /** The family of what a block is made of. */
    public static Ground classify(BlockState state) {
        ResourceLocation id = ForgeRegistries.BLOCKS.getKey(state.getBlock());
        Set<String> tags = state.getTags().map(t -> t.location().toString()).collect(Collectors.toSet());
        return Ground.classify(id == null ? "" : id.toString(), tags);
    }

    /** What the shape's block is when the ground taken was {@code state}. */
    static BlockState madeAs(BlockState state, Ground ground) {
        ResourceLocation id = ForgeRegistries.BLOCKS.getKey(state.getBlock());
        String into = Ground.madeAs(id == null ? "" : id.toString(), ground, state.getBlock() instanceof FallingBlock);
        if (into.isEmpty()) return state;
        Block b = ForgeRegistries.BLOCKS.getValue(new ResourceLocation(into));
        return b == null ? state : b.defaultBlockState();
    }

    /** A guess at the ground under {@code pos}, for the circle's colour before anything is taken. */
    static Ground guess(ServerLevel level, BlockPos pos) {
        BlockState below = level.getBlockState(pos.below());
        return below.isAir() ? Ground.STONE : classify(below);
    }

    /**
     * Takes up to {@code need} blocks of ground round {@code origin}: the top layer ring by ring outward to
     * {@code radius}, then the layer under it. Never a column in {@code skip} (where the shape stands, the caster,
     * a creature it's for), never a block that isn't a full solid cube.
     */
    static List<Earthworks.Taken> harvest(CastContext ctx, BlockPos origin, int need, int radius, Set<Long> skip) {
        ServerLevel level = ctx.level();
        List<int[]> order = Plan.harvestOrder(radius);
        Map<Long, BlockPos> tops = new LinkedHashMap<>();
        for (int[] o : order) {
            int x = origin.getX() + o[0], z = origin.getZ() + o[1];
            if (skip.contains(column(x, z))) continue;
            BlockPos g = TerrainSpikes.groundAt(level, new BlockPos(x, origin.getY(), z));
            if (g != null && Math.abs(g.getY() - origin.getY()) <= 2) tops.put(column(x, z), g.below());
        }
        List<BlockPos> chosen = new ArrayList<>();
        for (int layer = 0; layer < 2 && chosen.size() < need; layer++) {
            for (BlockPos top : tops.values()) {
                if (chosen.size() >= need) break;
                BlockPos pos = top.below(layer);
                BlockState s = level.getBlockState(pos);
                if (!s.isCollisionShapeFullBlock(level, pos) || AT.getOrDefault(level.dimension(), Map.of()).containsKey(pos.asLong())) continue;
                if (layer == 1 && !chosen.contains(top)) continue; // only under ground already taken: a dip, never a hole under a lip
                if (Earthworks.takeable(ctx, pos)) chosen.add(pos);
            }
        }
        return Earthworks.take(ctx, chosen);
    }

    /** Exchange: up to {@code blocks} of material bled from the nearest enemy (the target first). How many it gave. */
    static int bleed(CastContext ctx, BlockPos origin, int blocks, @Nullable LivingEntity target) {
        LivingEntity from = target != null && target.isAlive() && Targeting.isValidTarget(ctx, target) ? target : null;
        if (from == null) {
            Vec3 c = Vec3.atBottomCenterOf(origin);
            from = Targeting.around(ctx, c, 8).stream().filter(e -> e != ctx.caster())
                    .min(java.util.Comparator.comparingDouble(e -> e.distanceToSqr(c))).orElse(null);
        }
        if (from == null) return 0;
        double cap = from.getMaxHealth() * 0.3;
        int give = (int) Math.min(blocks, Math.floor(cap / 0.5));
        if (give <= 0) return 0;
        AfflictionService.damage(ctx, from, give * 0.5);
        Visuals.line(ctx, from.getBoundingBox().getCenter(), Vec3.atBottomCenterOf(origin), 4);
        RelicSounds.play(ctx.level(), from.getX(), from.getY(), from.getZ(), SoundEvents.HONEY_BLOCK_BREAK, SoundSource.PLAYERS, 1.2f, 0.5f);
        return give;
    }

    // --- shapes standing and going back -----------------------------------------------------------------

    /** A block of a shape rising into place {@code delay} ticks from now, if its place is still free when it arrives. */
    static void rise(Live live, BlockPos pos, BlockState state, int delay) {
        ServerLevel level = live.level;
        Visuals.send(level, VfxPacket.Kind.CONJURE_RISE, live.ctx.genome(), Vec3.atLowerCornerOf(pos), new Vec3(0, -1, 0), delay,
                Block.getId(state));
        RelicScheduler.later(ConjureMotion.placeDelay(delay), () -> {
            if (live.done || !level.isLoaded(pos)) return;
            BlockState here = level.getBlockState(pos);
            if (!here.canBeReplaced() || !here.getFluidState().isEmpty()) return;
            if (!level.getEntitiesOfClass(LivingEntity.class, new AABB(pos), LivingEntity::isAlive).isEmpty()) return;
            if (!Casters.mayEdit(live.ctx, pos, state)) return;
            level.setBlock(pos, state, Block.UPDATE_ALL);
            live.made.add(new Made(pos.immutable(), state));
            AT.computeIfAbsent(level.dimension(), k -> new ConcurrentHashMap<>()).put(pos.asLong(), live);
            // Flesh is a conjured block: it melts by itself even after a restart.
            if (state.getBlock() instanceof RelicSpikeBlock) level.scheduleTick(pos, state.getBlock(), 20 * 60);
        });
    }

    private static void keep(UUID owner, Live live) {
        Deque<Live> mine = BY_OWNER.computeIfAbsent(owner, k -> new ArrayDeque<>());
        mine.removeIf(l -> l.done);
        mine.addLast(live);
        while (mine.size() > TransmuteSpec.MAX_LIVE) end(mine.pollFirst());
    }

    /** The shape crumbles and the ground it was taken from grows back. */
    static void end(@Nullable Live live) {
        if (live == null || live.done) return;
        live.done = true;
        Map<Long, Live> at = AT.get(live.level.dimension());
        for (Made m : live.made) {
            // Still the shape's (even stripped, tilled or lit): it goes. Broken already (off the books): whatever's there now
            // is someone else's.
            if (at == null || !at.remove(m.pos().asLong(), live)) continue;
            BlockState now = live.level.getBlockState(m.pos());
            if (now.isAir()) continue;
            live.level.removeBlock(m.pos(), false);
            if (!(now.getBlock() instanceof RelicSpikeBlock)) Visuals.crumble(live.level, m.pos(), now);
        }
        Earthworks.regrow(live.ctx, live.taken, 4);
        REGROWING.add(live);
        mend(live, 4 + live.taken.size() / 60 + 1 + 20, MEND_TRIES);
    }

    /** Shapes whose ground is still growing back: a server stopping puts what's left straight back. */
    private static final Set<Live> REGROWING = ConcurrentHashMap.newKeySet();
    static final int MEND_TRIES = 15, MEND_EVERY = 40;

    /**
     * After the ground's grown back: anything that couldn't (a creature stood in the hole, water ran in) tries again
     * every couple of seconds. A hole someone has built in since is theirs, and is left.
     */
    static void mend(Live live, int delay, int tries) {
        RelicScheduler.later(delay, () -> {
            if (!REGROWING.contains(live)) return;
            boolean left = false;
            for (Earthworks.Taken t : live.taken) {
                BlockPos pos = t.pos();
                if (!live.level.isLoaded(pos)) {
                    left = true;
                    continue;
                }
                if (tracked(live.level, pos)) { // another shape stands in the hole for now
                    left = true;
                    continue;
                }
                if (!open(live.level, pos)) continue; // back, or built in
                if (!live.level.getEntitiesOfClass(LivingEntity.class, new AABB(pos), LivingEntity::isAlive).isEmpty()) {
                    left = true;
                    continue;
                }
                live.level.setBlock(pos, t.state(), Block.UPDATE_ALL);
            }
            if (left && tries > 1) mend(live, MEND_EVERY, tries - 1);
            else REGROWING.remove(live);
        });
    }

    /** Nothing's been put in a hole the ground was taken from: air, fire, or water or lava that ran in (not a source). */
    static boolean open(ServerLevel level, BlockPos pos) {
        BlockState now = level.getBlockState(pos);
        if (now.isAir() || now.is(net.minecraft.world.level.block.Blocks.FIRE)) return true;
        return now.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock && !now.getFluidState().isSource();
    }

    private static boolean tracked(ServerLevel level, BlockPos pos) {
        Map<Long, Live> at = AT.get(level.dimension());
        return at != null && at.containsKey(pos.asLong());
    }

    /** No stripping, tilling or pathing a shape's block into something it can keep. */
    @SubscribeEvent
    public static void onToolUse(BlockEvent.BlockToolModificationEvent event) {
        if (event.getLevel() instanceof ServerLevel level && tracked(level, event.getPos())) event.setCanceled(true);
    }

    /** Nor pushing one off its place with a piston. */
    @SubscribeEvent
    public static void onPiston(net.minecraftforge.event.level.PistonEvent.Pre event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        Map<Long, Live> at = AT.get(level.dimension());
        if (at == null || at.isEmpty()) return;
        var helper = event.getStructureHelper();
        if (helper == null || !helper.resolve()) return;
        for (BlockPos pos : helper.getToPush()) if (at.containsKey(pos.asLong())) {
            event.setCanceled(true);
            return;
        }
        for (BlockPos pos : helper.getToDestroy()) if (at.containsKey(pos.asLong())) {
            event.setCanceled(true);
            return;
        }
    }

    /** A creature breaking one (a wither, a ravager) takes it away dropping nothing, like a hand. */
    @SubscribeEvent
    public static void onMobBreak(net.minecraftforge.event.entity.living.LivingDestroyBlockEvent event) {
        if (!(event.getEntity().level() instanceof ServerLevel level)) return;
        Map<Long, Live> at = AT.get(level.dimension());
        if (at == null || at.remove(event.getPos().asLong()) == null) return;
        event.setCanceled(true);
        level.removeBlock(event.getPos(), false);
    }

    /** Endermen don't carry one off (picking a block up fires no break event). */
    @SubscribeEvent
    public static void onGriefing(net.minecraftforge.event.entity.EntityMobGriefingEvent event) {
        if (!(event.getEntity() instanceof net.minecraft.world.entity.monster.EnderMan man) || !(man.level() instanceof ServerLevel level)) return;
        Map<Long, Live> at = AT.get(level.dimension());
        if (at == null || at.isEmpty()) return;
        BlockPos c = man.blockPosition();
        // The reach of EnderMan's take-block goal: two each way, and up to two above its feet.
        for (BlockPos pos : BlockPos.betweenClosed(c.offset(-2, 0, -2), c.offset(2, 2, 2))) {
            if (at.containsKey(pos.asLong())) {
                event.setResult(net.minecraftforge.eventbus.api.Event.Result.DENY);
                return;
            }
        }
    }

    /** Breaking a shape's block takes it away, dropping nothing (its ground grows back with the rest). */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        Map<Long, Live> at = AT.get(level.dimension());
        Live live = at == null ? null : at.remove(event.getPos().asLong());
        if (live == null) return;
        event.setCanceled(true);
        BlockState s = level.getBlockState(event.getPos());
        level.removeBlock(event.getPos(), false);
        Visuals.crumble(level, event.getPos(), s);
    }

    /** Nor does blowing one up. */
    @SubscribeEvent
    public static void onExplode(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        Map<Long, Live> at = AT.get(level.dimension());
        if (at == null || at.isEmpty()) return;
        event.getAffectedBlocks().removeIf(pos -> {
            if (at.remove(pos.asLong()) == null) return false;
            level.removeBlock(pos, false);
            return true;
        });
    }

    /** A server stopping puts every shape back into its ground at once. */
    @SubscribeEvent
    public static void onStopping(ServerStoppingEvent event) {
        for (Deque<Live> mine : BY_OWNER.values()) {
            for (Live live : mine) {
                if (live.done) continue;
                live.done = true;
                Map<Long, Live> at = AT.get(live.level.dimension());
                for (Made m : live.made) if (at != null && at.remove(m.pos().asLong(), live)) live.level.removeBlock(m.pos(), false);
                REGROWING.add(live);
            }
        }
        for (Live live : REGROWING) {
            for (Earthworks.Taken t : live.taken) if (open(live.level, t.pos())) live.level.setBlock(t.pos(), t.state(), Block.UPDATE_ALL);
        }
        REGROWING.clear();
        BY_OWNER.clear();
        AT.clear();
    }

    // --- the rest ---------------------------------------------------------------------------------------

    /** A creature's transmutation relic: it can't draw circles, so the ground spikes up under its target. */
    static void bearer(CastContext ctx) {
        LivingEntity t = ctx.caster() instanceof net.minecraft.world.entity.Mob m ? m.getTarget() : null;
        if (t != null) TerrainSpikes.erupt(ctx, t.position(), false);
    }

    /** A kill by a shape teaches the relic's book. */
    static void learnKill(ServerPlayer p, RelicGenome genome) {
        Rite rite = genome.signature().rite();
        ItemStack stack = ThrallService.relicStack(p, genome.seed());
        if (stack.isEmpty() || !rite.kind().equals(TransmutationRite.ID)) return;
        CircleBook b = book(stack, TransmuteSpec.of(rite));
        save(p, stack, b.withInsight(b.insight() + TransmuteSpec.KILL_INSIGHT));
    }

    /**
     * The deconstruct payload: a worn piece of armour is broken into what it was made of. A creature's piece falls
     * off as a little of its material; a player's pieces each lose {@code share} of their durability. A transmuting
     * relic's book learns from what was taken apart.
     */
    public static void deconstruct(CastContext ctx, LivingEntity target, double share) {
        if (target == null || target == ctx.caster() || !target.isAlive()) return;
        List<net.minecraft.world.entity.EquipmentSlot> armour = new ArrayList<>();
        for (net.minecraft.world.entity.EquipmentSlot slot : net.minecraft.world.entity.EquipmentSlot.values()) {
            if (slot.getType() == net.minecraft.world.entity.EquipmentSlot.Type.ARMOR && !target.getItemBySlot(slot).isEmpty()) armour.add(slot);
        }
        if (armour.isEmpty()) return;
        boolean off = false;
        if (target instanceof Player victim) {
            for (net.minecraft.world.entity.EquipmentSlot slot : armour) {
                ItemStack piece = victim.getItemBySlot(slot);
                if (!piece.isDamageableItem()) continue;
                piece.hurtAndBreak(Math.max(1, (int) Math.round(piece.getMaxDamage() * share)), victim, v -> v.broadcastBreakEvent(slot));
                if (piece.isEmpty()) off = true; // worn through
            }
        } else {
            var slot = armour.get(target.getRandom().nextInt(armour.size()));
            ItemStack piece = target.getItemBySlot(slot);
            target.setItemSlot(slot, ItemStack.EMPTY);
            off = true;
            ItemStack material = materialOf(piece);
            if (!material.isEmpty()) target.spawnAtLocation(material, 0.5f);
        }
        Vec3 c = target.getBoundingBox().getCenter();
        RelicSounds.play(ctx.level(), c.x, c.y, c.z, SoundEvents.ITEM_BREAK, SoundSource.PLAYERS, 1.0f, 0.7f);
        Visuals.send(ctx.level(), VfxPacket.Kind.SHATTER, ctx.genome(), c, Vec3.ZERO, 0.8f, 1);
        // Only a piece that came off teaches the book (wearing a player's armour down, hit after hit, doesn't).
        if (off && ctx.caster() instanceof ServerPlayer p && ctx.genome().signature().rite().kind().equals(TransmutationRite.ID)) learnKill(p, ctx.genome());
    }

    /** A little of what a piece of armour was made of: a couple of ingots, leather, a diamond, a scrap. */
    static ItemStack materialOf(ItemStack piece) {
        if (!(piece.getItem() instanceof net.minecraft.world.item.ArmorItem armor)) return ItemStack.EMPTY;
        var m = armor.getMaterial();
        if (m == net.minecraft.world.item.ArmorMaterials.LEATHER) return new ItemStack(net.minecraft.world.item.Items.LEATHER, 2);
        if (m == net.minecraft.world.item.ArmorMaterials.CHAIN) return new ItemStack(net.minecraft.world.item.Items.IRON_NUGGET, 5);
        if (m == net.minecraft.world.item.ArmorMaterials.IRON) return new ItemStack(net.minecraft.world.item.Items.IRON_INGOT, 2);
        if (m == net.minecraft.world.item.ArmorMaterials.GOLD) return new ItemStack(net.minecraft.world.item.Items.GOLD_INGOT, 2);
        if (m == net.minecraft.world.item.ArmorMaterials.DIAMOND) return new ItemStack(net.minecraft.world.item.Items.DIAMOND, 1);
        if (m == net.minecraft.world.item.ArmorMaterials.NETHERITE) return new ItemStack(net.minecraft.world.item.Items.NETHERITE_SCRAP, 1);
        if (m == net.minecraft.world.item.ArmorMaterials.TURTLE) return new ItemStack(net.minecraft.world.item.Items.SCUTE, 1);
        return ItemStack.EMPTY;
    }

    // --- tolls ------------------------------------------------------------------------------------------

    private static final Map<Toll, UUID> TOLL_IDS = Map.of(
            Toll.ARM, UUID.fromString("3c9d1f0a-7b42-4e8a-a6d1-2f5c8e0b9a11"),
            Toll.LEG, UUID.fromString("8e2b6c4d-1a90-4f37-b5e2-9d0c7a3f6b22"),
            Toll.HEART, UUID.fromString("d4a7e1b8-5c63-4290-8f1e-6b3d2c9a0e33"));

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % 40 != 0) return;
        tolls(p);
    }

    /** The parts the forbidden circles of the relics in {@code p}'s core have taken, held off them while they sit there. */
    static void tolls(ServerPlayer p) {
        Map<Toll, Integer> owed = new EnumMap<>(Toll.class);
        SpatialCore.get(p).ifPresent(core -> {
            for (int i = 0; i < SpatialCore.SEATS; i++) {
                RelicGenome g = core.genome(i);
                if (g == null || !g.signature().rite().kind().equals(TransmutationRite.ID)) continue;
                CompoundTag tag = core.seatStack(i).getTag();
                CircleBook b = tag == null || !tag.contains(BOOK) ? null : CircleBook.fromJson(tag.getString(BOOK));
                if (b == null) continue;
                for (String t : b.tolls()) Toll.byId(t).ifPresent(tl -> owed.merge(tl, 1, Integer::sum));
            }
        });
        hold(p, Attributes.ATTACK_SPEED, TOLL_IDS.get(Toll.ARM), -Toll.ARM.amount * owed.getOrDefault(Toll.ARM, 0),
                AttributeModifier.Operation.MULTIPLY_TOTAL);
        hold(p, Attributes.MOVEMENT_SPEED, TOLL_IDS.get(Toll.LEG), -Toll.LEG.amount * owed.getOrDefault(Toll.LEG, 0),
                AttributeModifier.Operation.MULTIPLY_TOTAL);
        hold(p, Attributes.MAX_HEALTH, TOLL_IDS.get(Toll.HEART), -Toll.HEART.amount * 2 * owed.getOrDefault(Toll.HEART, 0),
                AttributeModifier.Operation.ADDITION);
        if (p.getHealth() > p.getMaxHealth()) p.setHealth(p.getMaxHealth());
    }

    private static void hold(ServerPlayer p, net.minecraft.world.entity.ai.attributes.Attribute attr, UUID id, double amount,
            AttributeModifier.Operation op) {
        AttributeInstance inst = p.getAttribute(attr);
        if (inst == null) return;
        AttributeModifier now = inst.getModifier(id);
        if (now != null && now.getAmount() == amount) return;
        if (now != null) inst.removeModifier(id);
        if (amount != 0) inst.addTransientModifier(new AttributeModifier(id, "relicforge transmutation toll", amount, op));
    }

    // --- geometry ---------------------------------------------------------------------------------------

    static long column(int x, int z) {
        return ((long) x << 32) ^ (z & 0xFFFFFFFFL);
    }

    /** A cell of a shape's frame (x across, y up, z along {@code facing}) in the world. */
    static BlockPos world(BlockPos origin, Direction facing, int x, int y, int z) {
        Direction right = facing.getClockWise();
        return origin.offset(right.getStepX() * x + facing.getStepX() * z, y, right.getStepZ() * x + facing.getStepZ() * z);
    }

    /** The ground where {@code p} aims, up to {@code reach} blocks: the spot over the block looked at, or under the ray's end. */
    @Nullable
    static BlockPos aimedGround(ServerPlayer p, double reach) {
        ServerLevel level = p.serverLevel();
        Vec3 eye = p.getEyePosition(), end = eye.add(p.getLookAngle().scale(reach));
        BlockHitResult hit = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        BlockPos at = hit.getType() == HitResult.Type.MISS ? BlockPos.containing(end) : hit.getBlockPos().relative(hit.getDirection());
        BlockPos g = TerrainSpikes.groundAt(level, at);
        if (g == null && hit.getType() == HitResult.Type.MISS) g = TerrainSpikes.groundAt(level, at.below(3));
        return g;
    }

    /** The creature {@code p} is looking at within {@code reach}, with nothing solid between. */
    @Nullable
    static LivingEntity aimedAt(ServerPlayer p, double reach) {
        Vec3 eye = p.getEyePosition(), end = eye.add(p.getLookAngle().scale(reach));
        BlockHitResult wall = p.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        if (wall.getType() != HitResult.Type.MISS) end = wall.getLocation();
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(p.level(), p, eye, end,
                p.getBoundingBox().expandTowards(end.subtract(eye)).inflate(1), e -> e instanceof LivingEntity l && l.isAlive() && !e.isSpectator());
        return hit != null && hit.getEntity() instanceof LivingEntity l ? l : null;
    }

}
