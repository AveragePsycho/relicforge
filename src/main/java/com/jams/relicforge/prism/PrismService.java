package com.jams.relicforge.prism;

import com.jams.relicforge.rite.CornerstoneSounds;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.PressBindings;
import com.jams.relicforge.cast.Props;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.cast.CastBindings.Action;
import com.jams.relicforge.core.prism.PrismLight;
import com.jams.relicforge.core.prism.PrismOptics;
import com.jams.relicforge.core.prism.PrismPanel;
import com.jams.relicforge.core.prism.PrismSpec;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.PrismRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.effect.AfflictionService;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.effect.SignatureService;
import com.jams.relicforge.juice.Juice;
import com.jams.relicforge.network.VfxPacket;
import com.jams.relicforge.rite.RiteHandler;
import com.jams.relicforge.summon.ThrallService;
import com.jams.relicforge.support.Allies;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Quaternionf;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The Prism in play (cornerstone idea 28, core.rite.PrismRite). The light is on the relic's stack (core.prism.PrismLight),
 * soaked up every five seconds while it's worn. A beam's path is worked out by core.prism.PrismOptics from the bearer's
 * prisms, each aimed when the light reaches it: at the nearest foe it can see within a beam's range, else the way it
 * was set (a prism on an ally points where they look). Each run of light stops at the first wall and touches everything
 * near its line once a cast. Prisms are props (cast.Props) kept only while the server runs and their bearer is on.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class PrismService {
    private PrismService() {}

    /** The stack tag holding the light. */
    public static final String TAG = "RelicPrism";
    /** Light is soaked up this often (ticks). */
    static final int SOAK_EVERY = 100;

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (!(ctx.caster() instanceof ServerPlayer p) || ctx.echo() || ctx.depth() > 0) return Targeting.Hit.none();
            String action = PressBindings.taken(p, ctx.genome());
            PrismSpec spec = PrismSpec.of(rite);
            ItemStack stack = ThrallService.relicStack(p, ctx.genome().seed());
            if (stack.isEmpty()) return Targeting.Hit.none();
            PrismLight light = light(stack);
            if (PrismRite.NOON.equals(action)) {
                if (spec.noon() && light.light() >= spec.capacity() * PrismSpec.NOON_NEEDS) {
                    setLight(p, stack, light.spend(light.light()));
                    noon(p, ctx);
                }
            } else if (PrismRite.PLACE.equals(action)) {
                if (spec.prisms() > 0) place(p, ctx, spec, light.mode());
            } else {
                PrismLight spent = light.spend(spec.cost());
                if (spent == null) return Targeting.Hit.none();
                setLight(p, stack, spent);
                beam(p, ctx, spec, light.lens());
            }
            return Targeting.Hit.none();
        }

        @Override
        public Component refusal(ServerPlayer player, RelicGenome genome, Rite rite, @Nullable String action) {
            ItemStack stack = ThrallService.relicStack(player, genome.seed());
            if (stack.isEmpty()) return null;
            PrismSpec spec = PrismSpec.of(rite);
            PrismLight light = light(stack);
            if (PrismRite.NOON.equals(action)) {
                if (NOONS.stream().anyMatch(n -> n.owner.equals(player.getUUID()))) return Component.translatable("message.relicforge.prism.noon_now");
                return light.light() < spec.capacity() * PrismSpec.NOON_NEEDS ? Component.translatable("message.relicforge.prism.noon_dim") : null;
            }
            if (PrismRite.PLACE.equals(action)) return null; // a full set: the oldest prism goes
            return light.light() + 1e-9 < spec.cost() ? Component.translatable("message.relicforge.prism.dark") : null;
        }

        @Override
        public List<Action> actions(ServerPlayer player, RelicGenome genome, Rite rite) {
            PrismSpec spec = PrismSpec.of(rite);
            return PrismRite.actions(spec.prisms() > 0, spec.noon() && player.getXRot() <= PrismSpec.NOON_PITCH);
        }

        @Override
        public Page panel(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, Map<String, String> view) {
            PrismLight light = light(stack);
            List<String> crystals = new ArrayList<>();
            for (String l : PrismLight.LENSES) if (!l.equals(PrismLight.CLEAR) && !light.lenses().contains(l) && carries(player, l)) crystals.add(l);
            List<PrismPanel.Standing> standing = new ArrayList<>();
            for (Placed pl : prisms(player.getUUID())) {
                Entity on = pl.on == null ? null : player.serverLevel().getEntity(pl.on);
                Map<String, Object> name = on == null ? null : Txt.lit(on.getName().getString());
                standing.add(new PrismPanel.Standing(pl.id, pl.mode, (int) Math.round(where(player.serverLevel(), pl).distanceTo(player.position())), name));
            }
            return PrismPanel.page(PrismSpec.of(rite), light, crystals, standing, soaking(player) > 0.5);
        }

        @Override
        public void apply(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, PanelAction action, Map<String, String> view) {
            PrismLight light = light(stack);
            String w = action.widget();
            if (w.equals(PrismPanel.LENS)) setLight(player, stack, light.withLens(action.value()));
            else if (w.equals(PrismPanel.MODE)) setLight(player, stack, light.withMode(action.value()));
            else if (w.startsWith(PrismPanel.SET_IN)) {
                String l = w.substring(PrismPanel.SET_IN.length());
                if (!PrismLight.LENSES.contains(l) || light.lenses().contains(l) || !take(player, l)) return;
                setLight(player, stack, light.setIn(l));
                RelicSounds.play(player.level(), player.getX(), player.getY(), player.getZ(), CornerstoneSounds.PRISM.pulse(), SoundSource.PLAYERS, 1f, 1.4f);
            } else if (w.startsWith(PrismPanel.TURN) || w.startsWith(PrismPanel.DOWN)) {
                boolean down = w.startsWith(PrismPanel.DOWN);
                int id;
                try {
                    id = Integer.parseInt(w.substring((down ? PrismPanel.DOWN : PrismPanel.TURN).length()));
                } catch (NumberFormatException e) {
                    return;
                }
                for (Iterator<Placed> it = prisms(player.getUUID()).iterator(); it.hasNext(); ) {
                    Placed pl = it.next();
                    if (pl.id != id) continue;
                    if (down) {
                        Props.remove(pl.prop);
                        it.remove();
                    } else {
                        pl.mode = PrismOptics.next(pl.mode);
                    }
                    return;
                }
            }
        }
    };

    // --- the light on the stack -----------------------------------------------------------------------

    public static PrismLight light(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null || !tag.contains(TAG) ? PrismLight.NEW : PrismLight.fromJson(tag.getString(TAG));
    }

    static void setLight(Player p, ItemStack stack, @Nullable PrismLight l) {
        if (l == null || stack.isEmpty() || l.equals(light(stack))) return;
        stack.getOrCreateTag().putString(TAG, l.toJson());
        com.jams.relicforge.spatial.SpatialCore.get(p).ifPresent(com.jams.relicforge.spatial.SpatialCore::markAllDirty);
    }

    /** How much of a full soak the bearer's spot gives now: 1 under an open day sky, half in rain, a quarter by bright lamps. */
    static double soaking(ServerPlayer p) {
        Level level = p.level();
        BlockPos head = BlockPos.containing(p.getEyePosition());
        boolean sky = level.dimensionType().hasSkyLight() && level.canSeeSky(head);
        if (sky && level.isDay()) return level.isRainingAt(head) || level.isThundering() ? 0.5 : 1;
        if (NOONS.stream().anyMatch(n -> n.owner.equals(p.getUUID()))) return 3;
        return level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, head) >= 14 ? 0.25 : 0;
    }

    private static boolean carries(Player p, String lens) {
        Item crystal = crystalItem(lens);
        if (crystal == null) return false;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) if (p.getInventory().getItem(i).is(crystal)) return true;
        return false;
    }

    private static boolean take(Player p, String lens) {
        Item crystal = crystalItem(lens);
        if (crystal == null) return false;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (s.is(crystal)) {
                s.shrink(1);
                return true;
            }
        }
        return false;
    }

    @Nullable
    private static Item crystalItem(String lens) {
        ResourceLocation id = ResourceLocation.tryParse(PrismLight.crystal(lens));
        return id == null || PrismLight.crystal(lens).isEmpty() ? null : BuiltInRegistries.ITEM.get(id);
    }

    // --- prisms ------------------------------------------------------------------------------------------

    private static final class Placed {
        final int id;
        final ResourceKey<Level> dim;
        final Vec3 at;
        @Nullable final UUID on;
        final Vec3 aim;
        String mode;
        Entity prop;

        Placed(int id, ResourceKey<Level> dim, Vec3 at, @Nullable UUID on, Vec3 aim, String mode, Entity prop) {
            this.id = id;
            this.dim = dim;
            this.at = at;
            this.on = on;
            this.aim = aim;
            this.mode = mode;
            this.prop = prop;
        }
    }

    private static final Map<UUID, List<Placed>> PRISMS = new ConcurrentHashMap<>();
    private static int nextId = 1;

    static List<Placed> prisms(UUID owner) {
        return PRISMS.computeIfAbsent(owner, k -> new ArrayList<>());
    }

    /** Where a prism is now: where it was set, or on its ally's shoulder. */
    static Vec3 where(ServerLevel level, Placed pl) {
        if (pl.on != null && level.getEntity(pl.on) instanceof LivingEntity e) return shoulder(e);
        return pl.at;
    }

    private static Vec3 shoulder(LivingEntity e) {
        Vec3 side = Vec3.directionFromRotation(0, e.getYRot() + 90).scale(0.45);
        return e.position().add(side.x, e.getBbHeight() + 0.25, side.z);
    }

    /** Sets a prism where the bearer looks (on an ally, if they look at one); the oldest goes when there are too many. */
    static void place(ServerPlayer p, CastContext ctx, PrismSpec spec, String mode) {
        ServerLevel level = p.serverLevel();
        List<Placed> mine = prisms(p.getUUID());
        while (mine.size() >= spec.prisms()) {
            Props.remove(mine.get(0).prop);
            mine.remove(0);
        }
        LivingEntity ally = Allies.lookedAt(p);
        Vec3 at;
        UUID on = null;
        if (ally != null && Allies.takesAlong(p, ally) && ally.distanceTo(p) <= PrismSpec.PLACE_REACH && mine.stream().noneMatch(pl -> ally.getUUID().equals(pl.on))) {
            on = ally.getUUID();
            at = shoulder(ally);
        } else {
            Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
            BlockHitResult hit = level.clip(new ClipContext(eye, eye.add(look.scale(PrismSpec.PLACE_REACH)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
            at = hit.getType() == HitResult.Type.BLOCK ? hit.getLocation().add(Vec3.atLowerCornerOf(hit.getDirection().getNormal()).scale(0.6)) : eye.add(look.scale(6));
        }
        var prop = Props.block(level, at, Blocks.AMETHYST_CLUSTER.defaultBlockState(), on != null ? 0.4f : 0.7f,
                new Quaternionf().rotateY((float) Math.toRadians(-p.getYRot())).rotateX(0.5f), true);
        if (prop == null) return;
        mine.add(new Placed(nextId++, level.dimension(), at, on, p.getLookAngle(), mode, prop));
        Visuals.send(level, VfxPacket.Kind.RING, ctx.genome(), at, Vec3.ZERO, 0.6f, 1);
        RelicSounds.play(level, at.x, at.y, at.z, CornerstoneSounds.PRISM.cast(), SoundSource.PLAYERS, 1f, 1.2f);
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/root");
    }

    // --- beams --------------------------------------------------------------------------------------------

    static PrismOptics.V v(Vec3 a) {
        return new PrismOptics.V(a.x, a.y, a.z);
    }

    static Vec3 vec(PrismOptics.V a) {
        return new Vec3(a.x(), a.y(), a.z());
    }

    /** A beam from the bearer's hand along their look, through their prisms. */
    static void beam(ServerPlayer p, CastContext ctx, PrismSpec spec, String lens) {
        ServerLevel level = p.serverLevel();
        List<PrismOptics.Prism> prisms = new ArrayList<>();
        for (Placed pl : prisms(p.getUUID())) {
            if (pl.dim != level.dimension()) continue;
            Vec3 at = where(level, pl);
            if (at.distanceTo(p.position()) > PrismSpec.RANGE * 2) continue;
            prisms.add(new PrismOptics.Prism(pl.id, v(at), v(aimOf(p, level, pl, at)), pl.mode));
        }
        Vec3 eye = p.getEyePosition();
        List<PrismOptics.Segment> runs = PrismOptics.trace(v(eye.add(p.getLookAngle().scale(0.4))), v(p.getLookAngle()), prisms, PrismSpec.RANGE, spec.splitArms(),
                (a, b) -> level.clip(new ClipContext(vec(a), vec(b), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getType() != HitResult.Type.BLOCK);
        Set<UUID> struck = new HashSet<>();
        double base = ctx.profile().damage() * spec.beamShare();
        boolean bent = false;
        for (PrismOptics.Segment s : runs) {
            Vec3 from = vec(s.from()), to = vec(s.to());
            if (s.into() < 0) {
                BlockHitResult wall = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
                if (wall.getType() == HitResult.Type.BLOCK) to = wall.getLocation();
            } else {
                bent = true;
            }
            double power = base * s.power();
            Visuals.ray(ctx, from, to, 3, power);
            double reach = s.focused() ? spec.reach() * 0.6 : spec.reach();
            for (LivingEntity e : Targeting.alongRay(ctx, from, to, reach)) {
                if (!struck.add(e.getUUID()) || Allies.of(p, e)) continue;
                hurt(ctx, p, e, power, lens);
            }
            if (lens.equals(PrismLight.HEALING)) {
                for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(from, to).inflate(reach + 0.5), e -> Allies.of(p, e))) {
                    if (e.getBoundingBox().inflate(reach).clip(from, to).isEmpty() || !struck.add(e.getUUID())) continue;
                    e.heal((float) (power * 0.5));
                    Visuals.send(level, VfxPacket.Kind.HEAL, ctx.genome(), e.position().add(0, 1, 0), Vec3.ZERO, 0.6f, 1);
                }
            }
        }
        RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), CornerstoneSounds.PRISM.cast(), SoundSource.PLAYERS, 0.8f, 1.8f);
        if (bent) com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/prism");
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/root");
    }

    /** Where a prism sends what it catches: at the nearest foe it can see, else where it was aimed (an ally's: where they look). */
    private static Vec3 aimOf(ServerPlayer owner, ServerLevel level, Placed pl, Vec3 at) {
        LivingEntity best = null;
        double bestD = PrismSpec.RANGE * PrismSpec.RANGE;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(PrismSpec.RANGE),
                e -> e.isAlive() && e != owner && Allies.foe(owner, e) && (e instanceof Enemy || e instanceof net.minecraft.world.entity.Mob m && m.getTarget() != null
                        || e instanceof Player))) {
            if (pl.on != null && e.getUUID().equals(pl.on)) continue;
            double d = e.distanceToSqr(at);
            if (d >= bestD) continue;
            Vec3 mid = e.position().add(0, e.getBbHeight() * 0.5, 0);
            if (level.clip(new ClipContext(at, mid, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner)).getType() == HitResult.Type.BLOCK) continue;
            bestD = d;
            best = e;
        }
        if (best != null) return best.position().add(0, best.getBbHeight() * 0.5, 0).subtract(at);
        if (pl.on != null && level.getEntity(pl.on) instanceof LivingEntity ally) return ally.getLookAngle();
        return pl.aim;
    }

    /** The light reaching a creature, through the lens in use. */
    private static void hurt(CastContext ctx, ServerPlayer p, LivingEntity e, double power, String lens) {
        if (glared(e)) power *= PrismSpec.GLARED;
        switch (lens) {
            case PrismLight.HEAT -> {
                AfflictionService.damage(ctx, e, power);
                e.setSecondsOnFire(4);
            }
            case PrismLight.HEALING -> AfflictionService.damage(ctx, e, power * (e.getMobType() == MobType.UNDEAD ? 1.5 : 0.6));
            case PrismLight.BLINDING -> {
                AfflictionService.damage(ctx, e, power * 0.6);
                e.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, e instanceof Player ? 30 : 80, 0, false, true), p);
            }
            default -> AfflictionService.damage(ctx, e, power);
        }
    }

    // --- glare and the prismatic motif ----------------------------------------------------------------------

    private static final Map<UUID, Long> GLARED = new ConcurrentHashMap<>();

    static boolean glared(LivingEntity e) {
        Long until = GLARED.get(e.getUUID());
        return until != null && until > e.level().getGameTime();
    }

    /** The glare payload: dazzled a moment, and takes more from beams for {@code ticks}. */
    public static void glare(LivingEntity target, LivingEntity by, int ticks) {
        if (target == by || !target.isAlive() || target instanceof Player && !Allies.pvp(by, target)) return;
        GLARED.put(target.getUUID(), target.level().getGameTime() + ticks);
        target.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, target instanceof Player ? 20 : 40, 0, false, true), by);
        target.addEffect(new MobEffectInstance(MobEffects.GLOWING, ticks, 0, false, false), by);
    }

    /** The prismatic motif: two thin rays beside the cast, at {@code power} of its strength; and a little light for a Prism worn. */
    public static void prismatic(CastContext ctx, double power) {
        if (!(ctx.caster() instanceof ServerPlayer p) || ctx.echo() || ctx.depth() > 0) return;
        Vec3 eye = p.getEyePosition();
        for (int side : new int[] {-1, 1}) {
            Vec3 dir = vec(v(p.getLookAngle()).yaw(side * 12).normal());
            Vec3 to = eye.add(dir.scale(20));
            BlockHitResult wall = p.level().clip(new ClipContext(eye, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
            if (wall.getType() == HitResult.Type.BLOCK) to = wall.getLocation();
            double dmg = ctx.profile().damage() * power * ctx.intensity();
            Visuals.ray(ctx, eye.add(dir.scale(0.5)), to, 1, dmg);
            List<LivingEntity> along = Targeting.alongRay(ctx, eye, to);
            if (!along.isEmpty()) AfflictionService.damage(ctx, along.get(0), dmg);
        }
        for (RelicGenome g : SignatureService.equipped(p)) {
            if (!g.signature().rite().kind().equals(PrismRite.ID)) continue;
            ItemStack stack = ThrallService.relicStack(p, g.seed());
            if (!stack.isEmpty()) setLight(p, stack, light(stack).soak(3, PrismSpec.of(g.signature().rite()).capacity()));
            return;
        }
    }

    // --- noon (Mythic) -----------------------------------------------------------------------------------------

    private static final class Noon {
        final UUID owner;
        final ResourceKey<Level> dim;
        final Vec3 at;
        final CastContext ctx;
        final long until;

        Noon(ServerPlayer p, CastContext ctx) {
            this.owner = p.getUUID();
            this.dim = p.level().dimension();
            this.at = p.position();
            this.ctx = ctx.withIntensity(1.0);
            this.until = p.level().getGameTime() + PrismSpec.NOON_SECONDS * 20L;
        }
    }

    private static final List<Noon> NOONS = new ArrayList<>();

    /** Noon called down round where the bearer stands: the undead burn, foes are dazzled, allies warmed; the relic soaks fast. */
    static void noon(ServerPlayer p, CastContext ctx) {
        NOONS.add(new Noon(p, ctx));
        ServerLevel level = p.serverLevel();
        Visuals.send(level, VfxPacket.Kind.SHOCKWAVE, ctx.genome(), p.position().add(0, 0.2, 0), Vec3.ZERO, (float) PrismSpec.NOON_RADIUS, 1);
        RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), CornerstoneSounds.PRISM.cast(), SoundSource.PLAYERS, 2f, 0.7f);
        Juice.banner(p, Component.translatable("message.relicforge.prism.noon"), null, PrismPanel.SUN, "banner");
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/prism_mythic");
    }

    private static void tickNoons(MinecraftServer server) {
        for (Iterator<Noon> it = NOONS.iterator(); it.hasNext(); ) {
            Noon n = it.next();
            ServerLevel level = server.getLevel(n.dim);
            ServerPlayer owner = server.getPlayerList().getPlayer(n.owner);
            if (level == null || owner == null || level.getGameTime() >= n.until) {
                it.remove();
                continue;
            }
            double r = PrismSpec.NOON_RADIUS;
            for (int i = 0; i < 3; i++) {
                double a = level.getRandom().nextDouble() * Math.PI * 2, d = Math.sqrt(level.getRandom().nextDouble()) * r;
                Vec3 ground = n.at.add(Math.cos(a) * d, 0, Math.sin(a) * d);
                Visuals.ray(n.ctx, ground.add(0, 30, 0), ground, 3, 4);
            }
            Visuals.send(level, VfxPacket.Kind.RING, n.ctx.genome(), n.at.add(0, 0.1, 0), Vec3.ZERO, (float) r, 1);
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(n.at, n.at).inflate(r, 8, r), e -> e.isAlive())) {
                if (e.position().distanceToSqr(n.at) > r * r) continue;
                if (Allies.of(owner, e)) {
                    e.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 50, 0, false, false));
                    e.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 260, 0, false, false));
                } else if (Allies.foe(owner, e) && (e instanceof Enemy || e instanceof Player)) {
                    e.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 50, 0, false, true), owner);
                    e.addEffect(new MobEffectInstance(MobEffects.GLOWING, 50, 0, false, false), owner);
                    if (e.getMobType() == MobType.UNDEAD) {
                        e.setSecondsOnFire(3);
                        AfflictionService.damage(n.ctx, e, n.ctx.profile().damage() * 0.2);
                    }
                }
            }
        }
    }

    // --- events ------------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % SOAK_EVERY != 0) return;
        double soak = -1;
        for (RelicGenome g : SignatureService.equipped(p)) {
            if (!g.signature().rite().kind().equals(PrismRite.ID)) continue;
            if (soak < 0) soak = soaking(p);
            if (soak <= 0) return;
            PrismSpec spec = PrismSpec.of(g.signature().rite());
            ItemStack stack = ThrallService.relicStack(p, g.seed());
            if (stack.isEmpty()) continue;
            PrismLight before = light(stack);
            PrismLight after = before.soak(spec.gain() * soak * SOAK_EVERY / 20.0, spec.capacity());
            setLight(p, stack, after);
            if (before.light() < spec.capacity() && after.light() >= spec.capacity()) Juice.sound(p, "ready", 1.4f, 0.4f);
        }
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        if (!NOONS.isEmpty() && server.getTickCount() % 20 == 0) tickNoons(server);
        if (PRISMS.isEmpty()) return;
        for (Map.Entry<UUID, List<Placed>> en : PRISMS.entrySet()) {
            ServerPlayer owner = server.getPlayerList().getPlayer(en.getKey());
            for (Iterator<Placed> it = en.getValue().iterator(); it.hasNext(); ) {
                Placed pl = it.next();
                ServerLevel level = server.getLevel(pl.dim);
                if (owner == null || level == null) {
                    Props.remove(pl.prop);
                    it.remove();
                    continue;
                }
                if (pl.on != null) {
                    if (!(level.getEntity(pl.on) instanceof LivingEntity ally) || !ally.isAlive()) {
                        Props.remove(pl.prop);
                        it.remove();
                        continue;
                    }
                    if (pl.prop != null && !pl.prop.isRemoved()) Props.move(pl.prop, shoulder(ally));
                } else if ((pl.prop == null || pl.prop.isRemoved()) && server.getTickCount() % 20 == 0 && level.isLoaded(BlockPos.containing(pl.at))) {
                    // Its chunk came back from disk without it: set its look again.
                    pl.prop = Props.block(level, pl.at, Blocks.AMETHYST_CLUSTER.defaultBlockState(), 0.7f, new Quaternionf().rotateX(0.5f), true);
                }
            }
        }
        if (server.getTickCount() % 400 == 0) {
            long now = server.overworld().getGameTime();
            GLARED.values().removeIf(t -> t < now);
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        List<Placed> mine = PRISMS.remove(event.getEntity().getUUID());
        if (mine != null) for (Placed pl : mine) Props.remove(pl.prop);
        NOONS.removeIf(n -> n.owner.equals(event.getEntity().getUUID()));
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        for (List<Placed> l : PRISMS.values()) for (Placed pl : l) Props.remove(pl.prop);
        PRISMS.clear();
        NOONS.clear();
        GLARED.clear();
    }

}
