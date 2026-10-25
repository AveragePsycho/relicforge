package com.jams.relicforge.magnet;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.cast.PressBindings;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.cast.CastBindings.Action;
import com.jams.relicforge.core.magnet.Armature;
import com.jams.relicforge.core.magnet.MagnetPanel;
import com.jams.relicforge.core.magnet.MagnetRules;
import com.jams.relicforge.core.magnet.MagnetSpec;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.MagnetismRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.effect.AfflictionService;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.effect.SignatureService;
import com.jams.relicforge.network.VfxPacket;
import com.jams.relicforge.rite.RiteHandler;
import com.jams.relicforge.summon.ThrallService;
import com.jams.relicforge.support.Allies;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterials;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Magnetism in play (cornerstone idea 27, core.rite.MagnetismRite). Charges live on the server only (a pole fades in
 * seconds): creatures by UUID, blocks by place, each with the numbers of the relic that charged it. Every tick each
 * bearer's poles pull and push one another (core.magnet.MagnetRules): what they charged, the blocks they charged, the
 * lodestones near them (found once a second, Fabled) and the bearer themselves if they carry a pole. Opposites closing
 * fast slam and are hurt; shots bend. The bearer's own pole is kept on the relic's stack.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class MagnetService {
    private MagnetService() {}

    /** The stack tag holding the bearer's own pole. */
    public static final String TAG = "RelicPole";
    /** Shots bend this much a tick (a share of their speed) toward an opposite, or away from a like bearer. */
    static final double BEND = 0.08;
    /** A pair that slammed can't slam again for this many ticks. */
    static final int SNAP_REST = 10;
    private static final Vector3f RED = new Vector3f(0.88f, 0.31f, 0.25f), BLUE = new Vector3f(0.25f, 0.44f, 0.88f);

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (!(ctx.caster() instanceof ServerPlayer p) || ctx.echo() || ctx.depth() > 0) return Targeting.Hit.none();
            String action = PressBindings.taken(p, ctx.genome());
            ItemStack stack = ThrallService.relicStack(p, ctx.genome().seed());
            MagnetSpec spec = armature(stack).arm(MagnetSpec.of(rite));
            BEARERS.put(p.getUUID(), new Bearer(spec, ctx.genome(), pole(stack)));
            if (MagnetismRite.SELF.equals(action)) {
                setPole(p, stack, MagnetRules.next(pole(stack)));
                return Targeting.Hit.none();
            }
            if (MagnetismRite.FLIP.equals(action)) {
                if (spec.flip()) flip(p, ctx, spec, stack);
                return Targeting.Hit.none();
            }
            int pole = MagnetismRite.SOUTH.equals(action) ? MagnetRules.SOUTH : MagnetRules.NORTH;
            Aim a = aim(p, spec);
            if (a == null) return Targeting.Hit.none();
            if (a.entity() != null) charge(a.entity(), p, ctx, spec, pole);
            else chargeBlock(p, ctx, spec, a.pos(), pole);
            RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 1f, pole > 0 ? 1.3f : 0.8f);
            com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/root");
            com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/magnetism");
            return Targeting.Hit.none();
        }

        @Override
        public Component refusal(ServerPlayer player, RelicGenome genome, Rite rite, @Nullable String action) {
            return null;
        }

        @Override
        public List<Action> actions(ServerPlayer player, RelicGenome genome, Rite rite) {
            MagnetSpec spec = MagnetSpec.of(rite);
            return MagnetismRite.actions(aim(player, spec) != null, spec.flip());
        }

        @Override
        public Page panel(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, Map<String, String> view) {
            int creatures = 0, blocks = 0;
            for (Charge c : CHARGES.values()) if (c.owner.equals(player.getUUID())) creatures++;
            for (BlockCharge b : BLOCKS.values()) if (b.owner.equals(player.getUUID())) blocks++;
            int lodestones = LODESTONES.getOrDefault(player.getUUID(), List.of()).size();
            Map<Armature.Metal, Integer> have = new java.util.EnumMap<>(Armature.Metal.class);
            for (Armature.Metal m : Armature.Metal.values()) {
                int n = carried(player, m);
                if (n > 0) have.put(m, n);
            }
            return MagnetPanel.page(MagnetSpec.of(rite), pole(stack), new MagnetPanel.Field(creatures, blocks, lodestones), armature(stack), have);
        }

        @Override
        public void apply(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, PanelAction action, Map<String, String> view) {
            if (action.widget().equals(MagnetPanel.POLE)) {
                setPole(player, stack, MagnetRules.of(action.value()));
            } else if (action.widget().startsWith(MagnetPanel.ATTUNE)) {
                attune(player, stack, MagnetSpec.of(rite), Armature.Metal.byId(action.widget().substring(MagnetPanel.ATTUNE.length())));
            } else if (action.widget().equals(MagnetPanel.CLEAR)) {
                CHARGES.values().removeIf(c -> c.owner.equals(player.getUUID()));
                BLOCKS.values().removeIf(b -> b.owner.equals(player.getUUID()));
            }
        }
    };

    // --- the bearer's own pole -----------------------------------------------------------------------

    public static int pole(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null ? MagnetRules.NONE : Integer.signum(tag.getInt(TAG));
    }

    static void setPole(ServerPlayer p, ItemStack stack, int pole) {
        if (stack.isEmpty()) return;
        stack.getOrCreateTag().putInt(TAG, pole);
        com.jams.relicforge.spatial.SpatialCore.get(p).ifPresent(com.jams.relicforge.spatial.SpatialCore::markAllDirty);
        Bearer b = BEARERS.get(p.getUUID());
        if (b != null) BEARERS.put(p.getUUID(), new Bearer(b.spec, b.genome, pole));
        if (pole != MagnetRules.NONE) ring(p.serverLevel(), p.position().add(0, 1, 0), p.getBbWidth(), pole, 10);
        RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.LODESTONE_COMPASS_LOCK, SoundSource.PLAYERS, 1f, pole > 0 ? 1.2f : pole < 0 ? 0.8f : 0.5f);
    }

    // --- the armature (polish P10) ---------------------------------------------------------------------

    public static final String ARMATURE = "RelicMagnetArmature";

    public static Armature armature(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null ? Armature.EMPTY : Armature.decode(tag.getString(ARMATURE));
    }

    /** Pieces of {@code m} in {@code p}'s inventory. */
    static int carried(ServerPlayer p, Armature.Metal m) {
        var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(new net.minecraft.resources.ResourceLocation(m.item));
        int n = 0;
        for (ItemStack s : p.getInventory().items) if (s.is(item)) n += s.getCount();
        return n;
    }

    /** Attunes one piece of {@code m} from {@code p}'s inventory into the relic, if it has room and they carry one. */
    static void attune(ServerPlayer p, ItemStack stack, MagnetSpec spec, @Nullable Armature.Metal m) {
        if (m == null || stack.isEmpty()) return;
        Armature a = armature(stack);
        Armature after = a.attuned(m, Armature.slots(spec));
        if (after == a) return;
        var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(new net.minecraft.resources.ResourceLocation(m.item));
        boolean paid = false;
        for (ItemStack s : p.getInventory().items) {
            if (s.is(item)) {
                s.shrink(1);
                paid = true;
                break;
            }
        }
        if (!paid) return;
        stack.getOrCreateTag().putString(ARMATURE, after.encode());
        com.jams.relicforge.spatial.SpatialCore.get(p).ifPresent(com.jams.relicforge.spatial.SpatialCore::markAllDirty);
        RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.SMITHING_TABLE_USE, SoundSource.PLAYERS, 0.8f, 1.3f);
        RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.LODESTONE_COMPASS_LOCK, SoundSource.PLAYERS, 1f, 1f);
        ring(p.serverLevel(), p.position().add(0, 1, 0), p.getBbWidth(), MagnetRules.NORTH, 8);
        ring(p.serverLevel(), p.position().add(0, 1, 0), p.getBbWidth(), MagnetRules.SOUTH, 8);
    }

    /** A bearer's relic, found once a second (or when they cast): its numbers and their own pole. */
    private record Bearer(MagnetSpec spec, RelicGenome genome, int pole) {}

    private static final Map<UUID, Bearer> BEARERS = new ConcurrentHashMap<>();

    /** The pole a bearer carries now, or none. */
    static int poleOf(UUID player) {
        Bearer b = BEARERS.get(player);
        return b == null ? MagnetRules.NONE : b.pole;
    }

    // --- aiming and charging ------------------------------------------------------------------------------

    record Aim(@Nullable LivingEntity entity, @Nullable BlockPos pos) {}

    @Nullable
    static Aim aim(ServerPlayer p, MagnetSpec spec) {
        Vec3 eye = p.getEyePosition();
        Vec3 end = eye.add(p.getLookAngle().scale(MagnetSpec.REACH));
        BlockHitResult wall = p.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        Vec3 stop = wall.getLocation();
        LivingEntity best = null;
        double bestD = Double.MAX_VALUE;
        for (Entity raw : p.level().getEntities(p, new AABB(eye, stop).inflate(1), e -> e instanceof LivingEntity || e.isPickable())) {
            LivingEntity e = Targeting.living(raw);
            if (e == null || e == p || !e.isAlive() || e.isSpectator()) continue;
            if (e instanceof Player && !Allies.takesAlong(p, e) && !Allies.pvp(p, e)) continue; // a stranger isn't flung about without a fight
            var hit = raw.getBoundingBox().inflate(0.3).clip(eye, stop);
            if (hit.isPresent() && hit.get().distanceToSqr(eye) < bestD) {
                bestD = hit.get().distanceToSqr(eye);
                best = e;
            }
        }
        if (best != null) return new Aim(best, null);
        if (spec.blocks() && wall.getType() == HitResult.Type.BLOCK && !p.level().getBlockState(wall.getBlockPos()).isAir()) {
            return new Aim(null, wall.getBlockPos());
        }
        return null;
    }

    /** A creature's charge: who gave it, its pole, when it fades, the field it makes. */
    private static final class Charge {
        final UUID owner;
        final RelicGenome genome;
        final ResourceKey<Level> dim;
        int pole;
        long until;
        final double field, force, snap;

        Charge(UUID owner, RelicGenome genome, ResourceKey<Level> dim, int pole, long until, double field, double force, double snap) {
            this.owner = owner;
            this.genome = genome;
            this.dim = dim;
            this.pole = pole;
            this.until = until;
            this.field = field;
            this.force = force;
            this.snap = snap;
        }
    }

    private static final class BlockCharge {
        final UUID owner;
        final ResourceKey<Level> dim;
        final BlockPos pos;
        int pole;
        final long until;
        final double strength;

        BlockCharge(UUID owner, ResourceKey<Level> dim, BlockPos pos, int pole, long until, double strength) {
            this.owner = owner;
            this.dim = dim;
            this.pos = pos;
            this.pole = pole;
            this.until = until;
            this.strength = strength;
        }
    }

    private static final Map<UUID, Charge> CHARGES = new ConcurrentHashMap<>();
    private static final Map<String, BlockCharge> BLOCKS = new ConcurrentHashMap<>();
    /** Lodestones near each bearer, found once a second (Fabled). */
    private static final Map<UUID, List<BlockPos>> LODESTONES = new ConcurrentHashMap<>();
    /** Pairs that just slammed, and when they may again. */
    private static final Map<String, Long> SNAPPED = new HashMap<>();

    static void charge(LivingEntity e, ServerPlayer by, CastContext ctx, MagnetSpec spec, int pole) {
        CHARGES.put(e.getUUID(), new Charge(by.getUUID(), ctx.genome(), e.level().dimension(), pole, e.level().getGameTime() + spec.chargeSeconds() * 20L,
                spec.field(), spec.force(), spec.snapShare()));
        ring((ServerLevel) e.level(), e.position().add(0, e.getBbHeight() * 0.5, 0), e.getBbWidth(), pole, 14);
    }

    static void chargeBlock(ServerPlayer p, CastContext ctx, MagnetSpec spec, BlockPos pos, int pole) {
        ServerLevel level = p.serverLevel();
        BlockState s = level.getBlockState(pos);
        double strength = s.is(Blocks.LODESTONE) ? MagnetRules.LODESTONE : metal(s) ? MagnetRules.METAL : 1;
        long until = s.is(Blocks.LODESTONE) ? Long.MAX_VALUE : level.getGameTime() + spec.blockSeconds() * 20L;
        BLOCKS.put(key(level.dimension(), pos), new BlockCharge(p.getUUID(), level.dimension(), pos.immutable(), pole, until, strength));
        ring(level, Vec3.atCenterOf(pos), 1.1f, pole, 14);
    }

    private static String key(ResourceKey<Level> dim, BlockPos pos) {
        return dim.location() + "|" + pos.asLong();
    }

    /** Metal blocks (iron and what's made of it) pull far harder. */
    static boolean metal(BlockState s) {
        return s.is(Blocks.IRON_BLOCK) || s.is(Blocks.IRON_BARS) || s.is(Blocks.IRON_DOOR) || s.is(Blocks.IRON_TRAPDOOR) || s.is(BlockTags.RAILS)
                || s.is(BlockTags.ANVIL) || s.is(Blocks.CAULDRON) || s.is(Blocks.CHAIN) || s.is(Blocks.HOPPER) || s.is(Blocks.RAW_IRON_BLOCK)
                || s.is(Blocks.HEAVY_WEIGHTED_PRESSURE_PLATE) || s.is(Blocks.LODESTONE) || s.is(Blocks.LIGHTNING_ROD);
    }

    /** How magnetic a creature is: its iron, a golem's whole body, a boss's bulk. */
    static double magnetism(LivingEntity e) {
        int iron = 0;
        for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            if (e.getItemBySlot(slot).getItem() instanceof ArmorItem a && (a.getMaterial() == ArmorMaterials.IRON || a.getMaterial() == ArmorMaterials.CHAIN)) iron++;
        }
        double m = MagnetRules.ironFactor(iron);
        if (e instanceof IronGolem) m *= 2;
        if (EffectPrimitives.boss(e)) m *= MagnetRules.BOSS;
        return m;
    }

    /** The polarize payload: charged opposite to the caster's own pole (north if they carry none). */
    public static void polarize(LivingEntity target, LivingEntity by, CastContext ctx, int ticks) {
        if (!(by instanceof ServerPlayer p) || target == by || target instanceof Player && !Allies.pvp(p, target)) return;
        int mine = poleOf(p.getUUID());
        int pole = mine == MagnetRules.NONE ? MagnetRules.NORTH : MagnetRules.flip(mine);
        Bearer b = BEARERS.get(p.getUUID());
        MagnetSpec spec = b != null ? b.spec : new MagnetSpec(ticks / 20, ticks / 20 * 3, 7, 0.45, 0.5, false, false, false);
        CHARGES.put(target.getUUID(), new Charge(p.getUUID(), ctx.genome(), target.level().dimension(), pole, target.level().getGameTime() + ticks,
                spec.field(), spec.force(), spec.snapShare()));
        ring((ServerLevel) target.level(), target.position().add(0, target.getBbHeight() * 0.5, 0), target.getBbWidth(), pole, 10);
    }

    /** The attraction motif: charged opposite to its bearer a moment, or yanked toward them if they carry no pole. */
    public static void attract(LivingEntity target, LivingEntity by, CastContext ctx, int ticks) {
        if (!(by instanceof ServerPlayer p) || target == by || !target.isAlive() || target instanceof Player && !Allies.pvp(p, target)) return;
        int mine = poleOf(p.getUUID());
        if (mine != MagnetRules.NONE) {
            polarize(target, by, ctx, ticks);
            return;
        }
        if (EffectPrimitives.boss(target)) return;
        Vec3 to = p.position().subtract(target.position());
        if (to.lengthSqr() < 4) return;
        Vec3 pull = to.normalize().scale(0.9 * magnetism(target));
        target.push(pull.x, 0.25, pull.z);
        target.hurtMarked = true;
        ring((ServerLevel) target.level(), target.position().add(0, target.getBbHeight() * 0.5, 0), target.getBbWidth(), MagnetRules.NORTH, 8);
    }

    /** Mythic: every pole round the bearer flips, and every foe there uncharged takes the bearer's pole, so they fly off. */
    static void flip(ServerPlayer p, CastContext ctx, MagnetSpec spec, ItemStack stack) {
        ServerLevel level = p.serverLevel();
        int mine = pole(stack);
        if (mine == MagnetRules.NONE) {
            mine = MagnetRules.NORTH;
            setPole(p, stack, mine);
        }
        double r2 = MagnetSpec.FLIP_RADIUS * MagnetSpec.FLIP_RADIUS;
        for (Map.Entry<UUID, Charge> en : CHARGES.entrySet()) {
            Charge c = en.getValue();
            if (!c.owner.equals(p.getUUID()) || c.dim != level.dimension()) continue;
            Entity e = level.getEntity(en.getKey());
            if (e != null && e.distanceToSqr(p) <= r2) c.pole = MagnetRules.flip(c.pole);
        }
        for (BlockCharge b : BLOCKS.values()) {
            if (b.owner.equals(p.getUUID()) && b.dim == level.dimension() && Vec3.atCenterOf(b.pos).distanceToSqr(p.position()) <= r2) b.pole = MagnetRules.flip(b.pole);
        }
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(MagnetSpec.FLIP_RADIUS),
                e -> e != p && e.isAlive() && Allies.foe(p, e) && !CHARGES.containsKey(e.getUUID()))) {
            if (e.distanceToSqr(p) <= r2) charge(e, p, ctx, spec, mine);
        }
        Visuals.send(level, VfxPacket.Kind.SHOCKWAVE, ctx.genome(), p.position().add(0, 0.2, 0), Vec3.ZERO, (float) MagnetSpec.FLIP_RADIUS, 1);
        RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), SoundEvents.LODESTONE_COMPASS_LOCK, SoundSource.PLAYERS, 1.5f, 0.5f);
        RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 1f, 1.6f);
        com.jams.relicforge.juice.Juice.mythic(p, "magnetism", 0x6F8FE0);
    }

    // --- the fields ----------------------------------------------------------------------------------------

    /** One pole in a field: where, which way, how strong, and the creature (null for a block) it moves. */
    private record Pole(Vec3 at, int pole, double strength, @Nullable LivingEntity body, double width) {}

    private static void tick(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        // Group by owner: each bearer's poles only answer to each other.
        Map<UUID, List<Pole>> fields = new HashMap<>();
        Map<UUID, Charge> numbers = new HashMap<>();
        Map<UUID, ServerLevel> levels = new HashMap<>();
        for (Iterator<Map.Entry<UUID, Charge>> it = CHARGES.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Charge> en = it.next();
            Charge c = en.getValue();
            ServerLevel level = server.getLevel(c.dim);
            Entity e = level == null ? null : level.getEntity(en.getKey());
            if (!(e instanceof LivingEntity le) || !le.isAlive() || level.getGameTime() >= c.until) {
                it.remove();
                continue;
            }
            fields.computeIfAbsent(c.owner, k -> new ArrayList<>()).add(new Pole(le.position().add(0, le.getBbHeight() * 0.5, 0), c.pole, magnetism(le), le, le.getBbWidth()));
            numbers.putIfAbsent(c.owner, c);
            levels.putIfAbsent(c.owner, level);
        }
        for (Iterator<BlockCharge> it = BLOCKS.values().iterator(); it.hasNext(); ) {
            BlockCharge b = it.next();
            ServerLevel level = server.getLevel(b.dim);
            if (level == null || b.until <= now && b.until != Long.MAX_VALUE || !level.isLoaded(b.pos) || level.getBlockState(b.pos).isAir()) {
                it.remove();
                continue;
            }
            if (levels.containsKey(b.owner) && levels.get(b.owner) != level) continue;
            fields.computeIfAbsent(b.owner, k -> new ArrayList<>()).add(new Pole(Vec3.atCenterOf(b.pos), b.pole, b.strength, null, 1));
            levels.putIfAbsent(b.owner, level);
        }
        for (Map.Entry<UUID, Bearer> en : BEARERS.entrySet()) {
            ServerPlayer p = server.getPlayerList().getPlayer(en.getKey());
            if (p == null) continue;
            Bearer b = en.getValue();
            ServerLevel level = levels.get(p.getUUID());
            if (level != null && level != p.level()) continue;
            List<Pole> mine = fields.get(p.getUUID());
            for (BlockPos l : LODESTONES.getOrDefault(p.getUUID(), List.of())) {
                if (BLOCKS.containsKey(key(p.level().dimension(), l))) continue;
                if (mine == null) fields.put(p.getUUID(), mine = new ArrayList<>());
                mine.add(new Pole(Vec3.atCenterOf(l), MagnetRules.NORTH, MagnetRules.LODESTONE, null, 1));
            }
            if (b.pole != MagnetRules.NONE && mine != null) mine.add(new Pole(p.position().add(0, p.getBbHeight() * 0.5, 0), b.pole, magnetism(p), p, p.getBbWidth()));
            levels.putIfAbsent(p.getUUID(), p.serverLevel());
        }
        for (Map.Entry<UUID, List<Pole>> en : fields.entrySet()) {
            ServerLevel level = levels.get(en.getKey());
            if (level == null || en.getValue().size() < 2 && !BEARERS.containsKey(en.getKey())) continue;
            Bearer b = BEARERS.get(en.getKey());
            double field = b != null ? b.spec.field() : numbers.containsKey(en.getKey()) ? numbers.get(en.getKey()).field : 7;
            double force = b != null ? b.spec.force() : numbers.containsKey(en.getKey()) ? numbers.get(en.getKey()).force : 0.45;
            double snap = b != null ? b.spec.snapShare() : numbers.containsKey(en.getKey()) ? numbers.get(en.getKey()).snap : 0.5;
            RelicGenome genome = b != null ? b.genome : numbers.containsKey(en.getKey()) ? numbers.get(en.getKey()).genome : null;
            ServerPlayer owner = server.getPlayerList().getPlayer(en.getKey());
            move(level, owner, genome, en.getValue(), field, force, snap, now);
            if (owner != null) bend(level, owner, en.getValue(), field);
            if (now % 10 == 0) for (Pole p : en.getValue()) ring(level, p.at(), (float) p.width(), p.pole(), p.body() == null ? 3 : 5);
        }
        if (now % 200 == 0) SNAPPED.values().removeIf(t -> t < now);
    }

    private static void move(ServerLevel level, @Nullable ServerPlayer owner, @Nullable RelicGenome genome, List<Pole> poles, double field, double force,
                             double snap, long now) {
        for (Pole a : poles) {
            if (a.body() == null) continue;
            Vec3 total = Vec3.ZERO;
            for (Pole b : poles) {
                if (b == a) continue;
                Vec3 to = b.at().subtract(a.at());
                double d = to.length();
                double push = MagnetRules.push(a.pole(), a.strength(), b.pole(), b.strength(), d, field, force);
                if (push == 0) continue;
                total = total.add(to.scale(push / Math.max(d, 1e-3)));
                // Opposites closing fast slam together, and both are hurt.
                if (push > 0 && owner != null && genome != null && d < (a.width() + b.width()) * 0.5 + MagnetSpec.SNAP_GAP + 0.5) {
                    Vec3 rel = a.body().getDeltaMovement().subtract(b.body() == null ? Vec3.ZERO : b.body().getDeltaMovement());
                    if (rel.dot(to) / Math.max(d, 1e-3) > MagnetSpec.SNAP_SPEED) slam(level, owner, genome, a, b, snap, now);
                }
            }
            if (total.lengthSqr() < 1e-6) continue;
            double len = total.length();
            if (len > MagnetSpec.MAX_PUSH) total = total.scale(MagnetSpec.MAX_PUSH / len);
            LivingEntity e = a.body();
            e.setDeltaMovement(e.getDeltaMovement().add(total));
            e.hurtMarked = true;
            if (owner != null && (e == owner || Allies.of(owner, e))) e.fallDistance = 0;
        }
    }

    private static void slam(ServerLevel level, ServerPlayer owner, RelicGenome genome, Pole a, Pole b, double share, long now) {
        String pair = a.body().getUUID() + "|" + (b.body() == null ? BlockPos.containing(b.at()).asLong() : b.body().getUUID().toString());
        String back = (b.body() == null ? "" : b.body().getUUID() + "|") + a.body().getUUID();
        if (SNAPPED.getOrDefault(pair, 0L) > now || SNAPPED.getOrDefault(back, 0L) > now) return;
        SNAPPED.put(pair, now + SNAP_REST);
        CastContext ctx = CastContext.of(owner, genome, 1.0);
        double dmg = ctx.profile().damage() * share;
        for (LivingEntity e : new LivingEntity[] {a.body(), b.body()}) {
            if (e == null || e == owner || Allies.of(owner, e) || e instanceof Player && !Allies.pvp(owner, e)) continue;
            AfflictionService.damage(ctx, e, dmg);
        }
        Vec3 at = a.at().lerp(b.at(), 0.5);
        Visuals.send(level, VfxPacket.Kind.IMPACT, genome, at, Vec3.ZERO, 1f, 1);
        RelicSounds.play(level, at.x, at.y, at.z, SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.7f, 1.6f);
    }

    /** The bearer's shots bend toward creatures charged opposite to them; a like-charged foe's shots swerve off the bearer. */
    private static void bend(ServerLevel level, ServerPlayer owner, List<Pole> poles, double field) {
        int mine = poleOf(owner.getUUID());
        if (mine == MagnetRules.NONE) return;
        for (Projectile shot : level.getEntitiesOfClass(Projectile.class, owner.getBoundingBox().inflate(field * 2),
                s -> s.isAlive() && !(s instanceof com.jams.relicforge.entity.RelicProjectile) && s.getDeltaMovement().lengthSqr() > 0.04)) {
            Vec3 v = shot.getDeltaMovement();
            Vec3 steer = null;
            if (shot.getOwner() == owner) {
                Pole best = null;
                double bestD = field * field;
                for (Pole p : poles) {
                    if (p.body() == null || p.body() == owner || p.pole() != MagnetRules.flip(mine)) continue;
                    double d = p.at().distanceToSqr(shot.position());
                    if (d < bestD) {
                        bestD = d;
                        best = p;
                    }
                }
                if (best != null) steer = best.at().subtract(shot.position()).normalize();
            } else if (shot.getOwner() instanceof LivingEntity from && CHARGES.containsKey(from.getUUID()) && CHARGES.get(from.getUUID()).pole == mine
                    && shot.distanceToSqr(owner) < 36) {
                steer = shot.position().subtract(owner.position().add(0, 1, 0)).normalize();
            }
            if (steer == null) continue;
            double speed = v.length();
            Vec3 nv = v.normalize().add(steer.scale(BEND * 4)).normalize().scale(speed);
            shot.setDeltaMovement(nv);
            shot.hurtMarked = true;
        }
    }

    /** A ring of the pole's colour round something charged: red north, blue south. */
    static void ring(ServerLevel level, Vec3 at, float width, int pole, int count) {
        if (pole == MagnetRules.NONE) return;
        DustParticleOptions dust = new DustParticleOptions(pole > 0 ? RED : BLUE, 0.9f);
        double r = width * 0.5 + 0.35;
        double turn = level.getGameTime() * 0.3;
        for (int i = 0; i < count; i++) {
            double a = turn + i * Math.PI * 2 / count;
            level.sendParticles(dust, at.x + Math.cos(a) * r, at.y, at.z + Math.sin(a) * r, 1, 0, 0, 0, 0);
        }
    }

    // --- events ----------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % 20 != 0) return;
        RelicGenome found = null;
        for (RelicGenome g : SignatureService.equipped(p)) if (g.signature().rite().kind().equals(MagnetismRite.ID)) found = g;
        if (found == null) {
            BEARERS.remove(p.getUUID());
            LODESTONES.remove(p.getUUID());
            return;
        }
        ItemStack held = ThrallService.relicStack(p, found.seed());
        MagnetSpec spec = armature(held).arm(MagnetSpec.of(found.signature().rite()));
        BEARERS.put(p.getUUID(), new Bearer(spec, found, pole(held)));
        if (!spec.blocks()) {
            LODESTONES.remove(p.getUUID());
            return;
        }
        List<BlockPos> near = new ArrayList<>();
        int r = MagnetSpec.LODESTONE_REACH;
        BlockPos c = p.blockPosition();
        for (BlockPos at : BlockPos.betweenClosed(c.offset(-r, -r, -r), c.offset(r, r, r))) {
            if (p.level().getBlockState(at).is(Blocks.LODESTONE)) near.add(at.immutable());
            if (near.size() >= 8) break;
        }
        if (near.isEmpty()) LODESTONES.remove(p.getUUID());
        else LODESTONES.put(p.getUUID(), near);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (!CHARGES.isEmpty() || !BLOCKS.isEmpty() || !BEARERS.isEmpty()) tick(event.getServer());
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        BEARERS.remove(id);
        LODESTONES.remove(id);
        CHARGES.remove(id);
        CHARGES.values().removeIf(c -> c.owner.equals(id));
        BLOCKS.values().removeIf(b -> b.owner.equals(id));
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        CHARGES.clear();
        BLOCKS.clear();
        BEARERS.clear();
        LODESTONES.clear();
        SNAPPED.clear();
    }
}
