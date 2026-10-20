package com.jams.relicforge.grove;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Casters;
import com.jams.relicforge.cast.PressBindings;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.grove.GrovePanel;
import com.jams.relicforge.core.grove.GroveSpec;
import com.jams.relicforge.core.grove.Seed;
import com.jams.relicforge.core.grove.SeedLibrary;
import com.jams.relicforge.core.grove.Species;
import com.jams.relicforge.core.grove.WildSeeds;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.GroveRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.dimension.DimensionTravel;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.effect.SignatureService;
import com.jams.relicforge.juice.Juice;
import com.jams.relicforge.rite.RiteHandler;
import com.jams.relicforge.summon.ThrallService;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CactusBlock;
import net.minecraft.world.level.block.ChorusFlowerBlock;
import net.minecraft.world.level.block.ChorusPlantBlock;
import net.minecraft.world.level.block.KelpBlock;
import net.minecraft.world.level.block.KelpPlantBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The Grove in play (core.rite.GroveRite): planting, the seed library on the relic stack, its panel page, wild seeds
 * found in the world, the seedling payload's marks, the overgrowth motif's tending, the World Tree and the root road.
 * The plants themselves live in {@link GrovePlant}; their roll call in {@link GroveSavedData}.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class GroveService {
    private GroveService() {}

    /** On the relic stack: its seed library (core.grove.SeedLibrary#encode). */
    public static final String LIBRARY = "RelicGrove";
    /** How far a sow cast reaches, and how far you can look to uproot one of your plants. */
    static final double SOW_RANGE = 24, UPROOT_RANGE = 8;

    /** A seedling hit's mark: what sprouts if the creature dies before it runs out. */
    private record Mark(UUID owner, long relic, long until, double damage, String element) {}

    private static final Map<UUID, Mark> MARKS = new ConcurrentHashMap<>();

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (!(ctx.caster() instanceof ServerPlayer p) || ctx.echo() || ctx.depth() > 0) return Targeting.Hit.none();
            String action = PressBindings.taken(p, ctx.genome());
            if (GroveRite.UPROOT.equals(action)) {
                GrovePlant plant = lookedAt(p, ctx.genome().seed());
                if (plant != null) uproot(p, plant);
                else refuse(p, "message.relicforge.grove.no_plant"); // it moved out of sight between press and cast
            } else if (GroveRite.ROAD.equals(action)) {
                road(p, ctx.genome(), rite);
            } else {
                Vec3 aim = Targeting.blockEnd(ctx, ctx.eye(), ctx.look(), Math.min(SOW_RANGE, Math.max(6, ctx.profile().range())));
                plant(p, ctx.genome(), rite, aim.subtract(ctx.look().scale(0.3)), ctx.profile().damage(), true);
            }
            return Targeting.Hit.none();
        }

        @Override
        public void trigger(CastContext ctx, Rite rite, String trigger, LivingEntity subject) {
            if (!(ctx.caster() instanceof ServerPlayer p) || subject == null) return;
            if (trigger.equals(Rite.KILL) && ctx.level().getRandom().nextDouble() >= GroveSpec.of(rite).chance()) return;
            plant(p, ctx.genome(), rite, subject.position(), ctx.profile().damage(), false);
        }

        /** A sowing with no ground where it aims: refused before it's paid for (whether the land is theirs, the cast asks). */
        @Override
        public Component refusal(ServerPlayer player, RelicGenome genome, Rite rite, @Nullable String action) {
            if (GroveRite.UPROOT.equals(action) || GroveRite.ROAD.equals(action)) return null; // only offered when there's one
            CastContext ctx = CastContext.of(player, genome, 1.0);
            Vec3 aim = Targeting.blockEnd(ctx, ctx.eye(), ctx.look(), Math.min(SOW_RANGE, Math.max(6, ctx.profile().range())));
            // (A library is never out of seeds: an empty one is given the starting two.)
            return ground(player.serverLevel(), aim.subtract(ctx.look().scale(0.3))) == null
                    ? Component.translatable("message.relicforge.grove.no_ground") : null;
        }

        @Override
        public List<CastBindings.Action> actions(ServerPlayer player, RelicGenome genome, Rite rite) {
            return GroveRite.actions(lookedAt(player, genome.seed()) != null, roadOpen(player, genome, rite) != null);
        }

        @Override
        public Page panel(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, Map<String, String> view) {
            GroveSpec spec = GroveSpec.of(rite);
            return GrovePanel.page(library(stack, genome), spec, plants(player, genome), tree(player, genome, spec), crossRefused(player), view);
        }

        @Override
        public void apply(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, PanelAction action, Map<String, String> view) {
            GroveSpec spec = GroveSpec.of(rite);
            SeedLibrary lib = library(stack, genome);
            GrovePanel.Change change = GrovePanel.apply(lib, spec, action, view);
            switch (change.world()) {
                case GrovePanel.CROSS -> {
                    if (crossRefused(player) != null) return;
                    if (!player.getAbilities().instabuild) player.giveExperienceLevels(-GroveSpec.CROSS_LEVELS);
                    setLibrary(stack, change.library());
                    Seed child = change.library().next();
                    RelicSounds.at(player, SoundEvents.BONE_MEAL_USE, SoundSource.PLAYERS, 1f, 1.2f);
                    player.serverLevel().sendParticles(ParticleTypes.HAPPY_VILLAGER, player.getX(), player.getY() + 1.2, player.getZ(), 12, 0.5, 0.4, 0.5, 0);
                    if (child != null) Juice.banner(player, Component.translatable("message.relicforge.grove.crossed", name(child)),
                            Component.translatable("message.relicforge.grove.crossed_line"), SEED_RGB, null);
                }
                case GrovePanel.TREE_RAISE -> raiseTree(player, genome, rite, spec);
                case GrovePanel.TREE_FELL -> fellTree(player, genome);
                default -> setLibrary(stack, change.library());
            }
        }
    };

    // --- the library ---------------------------------------------------------------------------------

    /** The relic's library; a relic that has never had one starts with two of the green world's seeds. */
    public static SeedLibrary library(ItemStack stack, RelicGenome genome) {
        CompoundTag tag = stack.getTag();
        SeedLibrary lib = tag == null || !tag.contains(LIBRARY) ? SeedLibrary.EMPTY : SeedLibrary.decode(tag.getString(LIBRARY));
        if (lib.empty()) {
            lib = SeedLibrary.starting(genome.seed(), genome.elements().contains("verdant"));
            if (!stack.isEmpty()) setLibrary(stack, lib);
        }
        return lib;
    }

    public static void setLibrary(ItemStack stack, SeedLibrary lib) {
        if (!stack.isEmpty()) stack.getOrCreateTag().putString(LIBRARY, lib.encode());
    }

    /** The Grove's colour on banners (the panel's graft gold). */
    private static final int SEED_RGB = 0xE6B85C;

    /** A press that did nothing: why, and the refusal's thunk (rf442). */
    static void refuse(ServerPlayer p, String key) {
        Juice.refused(p, Component.translatable(key));
    }

    private static Component name(Seed s) {
        return s.grafted() ? Component.translatable("grove.relicforge.hybrid", Component.translatable("grove.relicforge.species." + s.species()),
                Component.translatable("grove.relicforge.species." + s.graft()))
                : Component.translatable("grove.relicforge.species." + s.species());
    }

    @Nullable
    private static String crossRefused(ServerPlayer p) {
        return p.getAbilities().instabuild || p.experienceLevel >= GroveSpec.CROSS_LEVELS ? null : "panel.relicforge.grove.no_levels";
    }

    // --- planting ------------------------------------------------------------------------------------

    /**
     * Plants the relic's picked seed near {@code at}, on the ground, where its keeper may build.
     *
     * @param damage what one of the relic's hits deals
     * @param loud   tell the keeper if it can't (a cast); a kill or hit that can't plant says nothing
     */
    @Nullable
    public static GrovePlant plant(ServerPlayer p, RelicGenome genome, Rite rite, Vec3 at, double damage, boolean loud) {
        ServerLevel level = p.serverLevel();
        SeedLibrary lib = library(ThrallService.relicStack(p, genome.seed()), genome);
        Seed seed = lib.next();
        GroveSpec spec = GroveSpec.of(rite);
        Vec3 spot = ground(level, at);
        if (seed == null || spot == null) {
            if (loud) refuse(p, "message.relicforge.grove.no_ground");
            return null;
        }
        if (!Casters.mayEdit(level, p, BlockPos.containing(spot), Blocks.OAK_SAPLING.defaultBlockState())) {
            if (loud) refuse(p, "message.relicforge.grove.not_yours");
            return null;
        }
        GrovePlant plant = spawn(level, p.getUUID(), genome.seed(), seed, spec, damage * spec.power() * seed.vigour(), lead(genome), spot, false, -1);
        if (plant == null) return null;
        List<UUID> gone = GroveSavedData.get(p.server).add(new GroveSavedData.Plant(plant.getUUID(), p.getUUID(), genome.seed(),
                level.dimension(), spot, level.getGameTime(), false, seed.species(), seed.graft()), spec.plants());
        for (UUID id : gone) if (loaded(p.server, id) instanceof GrovePlant old) old.wither(false);
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/root");
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/grove");
        return plant;
    }

    @Nullable
    static GrovePlant spawn(ServerLevel level, UUID owner, long relic, Seed seed, GroveSpec spec, double damage, String element, Vec3 spot,
                            boolean tree, long expires) {
        GrovePlant plant = GroveContent.PLANT.get().create(level);
        if (plant == null) return null;
        plant.setup(owner, relic, seed, spec, damage, element, tree, expires);
        plant.moveTo(spot.x, spot.y, spot.z, level.getRandom().nextFloat() * 360f, 0);
        level.addFreshEntity(plant);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.ROOTED_DIRT.defaultBlockState()), spot.x, spot.y + 0.1, spot.z,
                tree ? 60 : 16, tree ? 1.2 : 0.3, 0.1, tree ? 1.2 : 0.3, 0.1);
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, spot.x, spot.y + 0.3, spot.z, 6, 0.3, 0.2, 0.3, 0);
        level.playSound(null, spot.x, spot.y, spot.z, SoundEvents.ROOTED_DIRT_PLACE, SoundSource.PLAYERS, 1f, 0.9f);
        level.playSound(null, spot.x, spot.y, spot.z, SoundEvents.BONE_MEAL_USE, SoundSource.PLAYERS, 0.8f, 1.1f);
        return plant;
    }

    /** Ground to plant on near {@code at}: an open spot over something solid, searched a little up and down. */
    @Nullable
    static Vec3 ground(ServerLevel level, Vec3 at) {
        BlockPos start = BlockPos.containing(at);
        for (int dy = 2; dy >= -6; dy--) {
            BlockPos pos = start.offset(0, dy, 0);
            BlockState here = level.getBlockState(pos), below = level.getBlockState(pos.below());
            boolean free = here.getCollisionShape(level, pos).isEmpty() && here.getFluidState().isEmpty()
                    && level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty();
            boolean floor = below.isFaceSturdy(level, pos.below(), net.minecraft.core.Direction.UP);
            if (free && floor) return Vec3.atBottomCenterOf(pos);
        }
        return null;
    }

    private static String lead(RelicGenome g) {
        return g.elements().isEmpty() ? "verdant" : g.elements().get(0);
    }

    @Nullable
    static Entity loaded(MinecraftServer server, UUID id) {
        for (ServerLevel l : server.getAllLevels()) {
            Entity e = l.getEntity(id);
            if (e != null) return e;
        }
        return null;
    }

    // --- uprooting and the root road -----------------------------------------------------------------

    /** The keeper's plant of this relic that they look at, within reach, or null. */
    @Nullable
    static GrovePlant lookedAt(ServerPlayer p, long relic) {
        Vec3 eye = p.getEyePosition(), end = eye.add(p.getLookAngle().scale(UPROOT_RANGE));
        AABB box = p.getBoundingBox().expandTowards(p.getLookAngle().scale(UPROOT_RANGE)).inflate(1);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(p.level(), p, eye, end, box,
                e -> e instanceof GrovePlant g && p.getUUID().equals(g.owner()) && g.relic() == relic && !g.tree());
        return hit != null && hit.getEntity() instanceof GrovePlant g ? g : null;
    }

    static void uproot(ServerPlayer p, GrovePlant plant) {
        p.displayClientMessage(Component.translatable("message.relicforge.grove.uprooted"), true);
        plant.wither(false);
    }

    /** Where the root road leads from where {@code p} stands, or null if it doesn't (no tree, too far from the groves). */
    @Nullable
    static Vec3 roadOpen(ServerPlayer p, RelicGenome genome, Rite rite) {
        if (!GroveSpec.of(rite).tree()) return null;
        GroveSavedData data = GroveSavedData.get(p.server);
        GroveSavedData.Plant tree = data.tree(p.getUUID(), genome.seed());
        if (tree == null || !tree.dimension().equals(p.level().dimension())) return null;
        double reach = GroveSpec.ROAD_REACH * GroveSpec.ROAD_REACH;
        if (tree.pos().distanceToSqr(p.position()) <= reach) {
            // At the tree: to the grove planted last, away from it.
            GroveSavedData.Plant newest = null;
            for (GroveSavedData.Plant q : data.of(p.getUUID(), genome.seed())) {
                if (!q.tree() && q.dimension().equals(tree.dimension()) && q.pos().distanceToSqr(tree.pos()) > 24 * 24) newest = q;
            }
            return newest == null ? null : newest.pos();
        }
        for (GroveSavedData.Plant q : data.of(p.getUUID(), genome.seed())) {
            if (!q.tree() && q.dimension().equals(tree.dimension()) && q.pos().distanceToSqr(p.position()) <= reach) return tree.pos();
        }
        return null;
    }

    static void road(ServerPlayer p, RelicGenome genome, Rite rite) {
        Vec3 to = roadOpen(p, genome, rite);
        if (to == null) {
            refuse(p, "message.relicforge.grove.no_road");
            return;
        }
        ServerLevel level = p.serverLevel();
        Vec3 from = p.position();
        Vec3 land = ground(level, to.add(1.5, 0, 0));
        if (land == null) land = ground(level, to.add(0, 0, 1.5));
        if (land == null) land = to.add(0, 0.2, 0);
        roots(level, from);
        p.teleportTo(land.x, land.y, land.z);
        p.fallDistance = 0;
        roots(level, land);
    }

    private static void roots(ServerLevel level, Vec3 at) {
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.ROOTED_DIRT.defaultBlockState()), at.x, at.y + 0.2, at.z,
                40, 0.5, 0.3, 0.5, 0.15);
        level.sendParticles(ParticleTypes.CHERRY_LEAVES, at.x, at.y + 1.2, at.z, 12, 0.6, 0.6, 0.6, 0);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.ROOTED_DIRT_BREAK, SoundSource.PLAYERS, 1.2f, 0.6f);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.AZALEA_LEAVES_FALL, SoundSource.PLAYERS, 1f, 0.8f);
    }

    // --- the World Tree ------------------------------------------------------------------------------

    @Nullable
    private static String treeRefused(ServerPlayer p) {
        if (DimensionTravel.ours(p.level().dimension())) return "panel.relicforge.grove.tree_not_here";
        if (!p.onGround() || p.isPassenger()) return "panel.relicforge.grove.tree_on_foot";
        return null;
    }

    private static GrovePanel.Tree tree(ServerPlayer p, RelicGenome genome, GroveSpec spec) {
        if (!spec.tree()) return GrovePanel.Tree.NONE;
        GroveSavedData.Plant t = GroveSavedData.get(p.server).tree(p.getUUID(), genome.seed());
        if (t == null) return new GrovePanel.Tree(false, 0, 0, 0, "", treeRefused(p));
        BlockPos b = BlockPos.containing(t.pos());
        return new GrovePanel.Tree(true, b.getX(), b.getY(), b.getZ(), t.dimension().location().getPath().replace('_', ' '), null);
    }

    private static void raiseTree(ServerPlayer p, RelicGenome genome, Rite rite, GroveSpec spec) {
        GroveSavedData data = GroveSavedData.get(p.server);
        if (!spec.tree() || data.tree(p.getUUID(), genome.seed()) != null || treeRefused(p) != null) return;
        ServerLevel level = p.serverLevel();
        Vec3 spot = ground(level, p.position().add(p.getLookAngle().multiply(1, 0, 1).normalize().scale(2.5)));
        if (spot == null) {
            refuse(p, "message.relicforge.grove.no_ground");
            return;
        }
        if (!Casters.mayEdit(level, p, BlockPos.containing(spot), Blocks.OAK_SAPLING.defaultBlockState())) {
            refuse(p, "message.relicforge.grove.not_yours");
            return;
        }
        CastContext ctx = CastContext.of(p, genome, 1.0);
        GrovePlant tree = spawn(level, p.getUUID(), genome.seed(), Seed.wild(Species.WARD_OAK.id()), spec, ctx.profile().damage() * spec.power(),
                lead(genome), spot, true, -1);
        if (tree == null) return;
        data.add(new GroveSavedData.Plant(tree.getUUID(), p.getUUID(), genome.seed(), level.dimension(), spot, level.getGameTime(), true,
                Species.WARD_OAK.id(), ""), spec.plants());
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/grove_mythic");
        RelicSounds.play(level, spot.x, spot.y, spot.z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.5f, 0.5f);
        Juice.banner(p, Component.translatable("message.relicforge.grove.tree_raised"), Component.translatable("message.relicforge.grove.tree_raised_line"),
                0x7FD36B, "banner");
    }

    private static void fellTree(ServerPlayer p, RelicGenome genome) {
        GroveSavedData data = GroveSavedData.get(p.server);
        GroveSavedData.Plant t = data.tree(p.getUUID(), genome.seed());
        if (t == null) return;
        if (loaded(p.server, t.id()) instanceof GrovePlant g) g.wither(true);
        data.remove(t.id());
        p.displayClientMessage(Component.translatable("message.relicforge.grove.tree_felled"), true);
    }

    private static List<GrovePanel.Plant> plants(ServerPlayer p, RelicGenome genome) {
        List<GrovePanel.Plant> out = new ArrayList<>();
        List<GroveSavedData.Plant> all = new ArrayList<>(GroveSavedData.get(p.server).of(p.getUUID(), genome.seed()));
        java.util.Collections.reverse(all); // newest first
        for (GroveSavedData.Plant q : all) {
            // A plant far away (not loaded) is listed by its roll call, with no growth to show.
            Entity e = loaded(p.server, q.id());
            double growth = e instanceof GrovePlant g ? g.growth() : -1;
            double distance = q.dimension().equals(p.level().dimension()) ? Math.sqrt(q.pos().distanceToSqr(p.position())) : -1;
            out.add(new GrovePanel.Plant(q.species(), q.graft(), growth, q.tree(), distance));
        }
        return out;
    }

    // --- the seedling payload and the overgrowth motif (EffectPrimitives) ----------------------------

    /** plant_seed: {@code target} carries a seed for {@code ticks}; if it dies meanwhile, it sprouts where it fell. */
    public static void seed(CastContext ctx, LivingEntity target, int ticks) {
        if (!(ctx.caster() instanceof ServerPlayer p) || target == ctx.caster() || !target.isAlive()) return;
        MARKS.put(target.getUUID(), new Mark(p.getUUID(), ctx.genome().seed(), ctx.level().getGameTime() + ticks, ctx.profile().damage(),
                lead(ctx.genome())));
        target.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN, ticks, 0), p);
        ctx.level().sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.MOSS_BLOCK.defaultBlockState()),
                target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ(), 10, 0.3, 0.4, 0.3, 0.05);
    }

    /** tend_grove: the caster's plants within {@code radius} of the hit grow {@code share}, and their working pods spit at it. */
    public static void tend(CastContext ctx, LivingEntity target, double share, double radius) {
        if (!(ctx.caster() instanceof ServerPlayer p) || target == null) return;
        for (GrovePlant g : ctx.level().getEntitiesOfClass(GrovePlant.class, target.getBoundingBox().inflate(radius),
                g -> p.getUUID().equals(g.owner()) && !g.isRemoved())) {
            g.keeperNow(p);
            g.tend(share);
            g.volley(target);
        }
    }

    // --- events --------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        LivingEntity dead = event.getEntity();
        if (!(dead.level() instanceof ServerLevel level)) return;
        Mark mark = MARKS.remove(dead.getUUID());
        if (MARKS.size() > 256) sweep(level.getGameTime());
        if (mark != null && level.getGameTime() <= mark.until()) sprout(level, mark, dead.position());
        if (event.getSource().getEntity() instanceof ServerPlayer killer && !(dead instanceof Player)) {
            boolean blighted = com.jams.relicforge.blight.Blight.get(dead) != null;
            double chance = blighted ? WildSeeds.BLIGHT_SLAY_CHANCE : WildSeeds.SLAY_CHANCE;
            if (level.getRandom().nextDouble() < chance) {
                find(killer, blighted ? WildSeeds.BLIGHT : place(level, dead.blockPosition()));
            }
        }
    }

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer p) || !(event.getLevel() instanceof ServerLevel level) || p.isCreative()) return;
        if (!plantLike(event.getState()) || level.getRandom().nextDouble() >= WildSeeds.CUT_CHANCE) return;
        find(p, place(level, event.getPos()));
    }

    private static boolean plantLike(BlockState s) {
        var b = s.getBlock();
        return b instanceof BushBlock || b instanceof LeavesBlock || b instanceof CactusBlock || b instanceof VineBlock
                || b instanceof ChorusPlantBlock || b instanceof ChorusFlowerBlock || b instanceof KelpBlock || b instanceof KelpPlantBlock;
    }

    private static String place(ServerLevel level, BlockPos pos) {
        String biome = level.getBiome(pos).unwrapKey().map(k -> k.location().toString()).orElse("");
        return WildSeeds.of(level.dimension().location().toString(), biome);
    }

    /** Every Grove relic {@code p} has on that lacks {@code species} takes its wild seed, room allowing. */
    private static void find(ServerPlayer p, String species) {
        boolean found = false;
        for (RelicGenome g : SignatureService.equipped(p)) {
            Rite rite = g.signature().rite();
            if (!rite.kind().equals(GroveRite.ID)) continue;
            ItemStack stack = ThrallService.relicStack(p, g.seed());
            if (stack.isEmpty()) continue;
            SeedLibrary lib = library(stack, g);
            if (lib.hasSpecies(species)) continue;
            SeedLibrary next = lib.with(Seed.wild(species), GroveSpec.of(rite).library(), false);
            if (next == lib) continue;
            setLibrary(stack, next);
            found = true;
        }
        if (!found) return;
        // One banner however many relics took it.
        RelicSounds.at(p, SoundEvents.CAVE_VINES_PICK_BERRIES, SoundSource.PLAYERS, 1f, 1.2f);
        Juice.banner(p, Component.translatable("message.relicforge.grove.found", name(Seed.wild(species))),
                Component.translatable("message.relicforge.grove.found_line"), SEED_RGB, "pickup_uncommon");
    }

    /** A seeded creature fell: its keeper's Grove relic plants its picked seed there; without one, a stray bramble. */
    private static void sprout(ServerLevel level, Mark mark, Vec3 at) {
        ServerPlayer p = level.getServer().getPlayerList().getPlayer(mark.owner());
        if (p == null || p.level() != level) return;
        for (RelicGenome g : SignatureService.equipped(p)) {
            if (g.seed() != mark.relic()) continue;
            Rite rite = g.signature().rite();
            if (rite.kind().equals(GroveRite.ID)) {
                plant(p, g, rite, at, mark.damage(), false);
                return;
            }
        }
        Vec3 spot = ground(level, at);
        if (spot == null || !Casters.mayEdit(level, p, BlockPos.containing(spot), Blocks.OAK_SAPLING.defaultBlockState())) return;
        GroveSpec stray = new GroveSpec(1, 15, 1, 16, 2, false, false, 0);
        spawn(level, p.getUUID(), mark.relic(), Seed.wild(Species.THORN.id()), stray, mark.damage(), mark.element(), spot, false,
                level.getGameTime() + GroveSpec.STRAY_SECONDS * 20L);
    }

    /** Forgets marks on creatures long gone (called when the marks pile up). */
    static void sweep(long now) {
        MARKS.values().removeIf(m -> m.until() < now);
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        MARKS.clear(); // game times (and creatures) of the world just closed
    }
}
