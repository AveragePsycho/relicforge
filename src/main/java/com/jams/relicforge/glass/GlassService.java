package com.jams.relicforge.glass;

import com.jams.relicforge.rite.CornerstoneSounds;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.cast.PressBindings;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.glass.GlassCollection;
import com.jams.relicforge.core.glass.GlassPanel;
import com.jams.relicforge.core.glass.GlassSpec;
import com.jams.relicforge.core.glass.MirrorSurfaces;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.LookingGlassRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.effect.Allegiance;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.registry.ModDamageTypes;
import com.jams.relicforge.rite.RiteHandler;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.summon.ThrallService;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.EntityItemPickupEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.registries.ForgeRegistries;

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
 * Looking-Glass in play (core.rite.LookingGlassRite). The mirror world is the real world seen from behind the
 * glass, a side you're on rather than a place: whoever is in the glass (a player, and the creature they pulled
 * in) can see, target and hurt only each other, and the world can't see, target or touch them. They walk the
 * same ground, faster; their clients draw the world flipped and drained of colour (client.glass.GlassShader),
 * and everyone else's draw nothing where they are (client.glass.ClientGlass) but their shadow.
 *
 * <ul>
 *   <li>Step in: cast beside (or looking at) a mirror surface ({@link MirrorSurfaces}). Fabled: aim at a creature
 *       too and it comes in with you, yanked in front of you, to fight you alone.</li>
 *   <li>Step out: cast beside another surface, or sneak-cast to step out at the home anchor (any distance; Mythic,
 *       any dimension). Time up, the glass lets you go where you stand. Then the relic rests.</li>
 *   <li>A creature you pulled in that dies in there leaves its reflection: a trophy (on the relic stack), sent out by
 *       sneak-cast as a decoy that draws foes. Mythic: step out with it at half health or less and it stays in the glass
 *       for good (it dies, its reflection kept; a boss also leaves a trapped reflection item).</li>
 *   <li>The reflect payload pushes anything halfway in for a while: slowed, its blows a quarter weaker, and pullable
 *       from farther.</li>
 * </ul>
 * Not saved: a restart, a death, a log-out or a change of dimension puts everyone back on the world's side.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class GlassService {
    private GlassService() {}

    /** On the relic stack: what it has gathered, as JSON (core.glass.GlassCollection). */
    public static final String COLLECTION = "RelicGlass";
    /** Blocks a pack adds to the mirror surfaces. */
    public static final TagKey<Block> SURFACES = TagKey.create(Registries.BLOCK, RelicForge.id("mirror_surfaces"));
    /** On a decoy: the game time it shatters at. */
    private static final String REFLECTION = "RelicforgeReflection";
    private static final UUID SPEED = UUID.fromString("6f1d3c2e-8b0a-4c51-9e7d-3a2b1c0d9e8f");
    /** Hits a decoy takes before it breaks. */
    private static final int DECOY_HITS = 3;
    /** A blow from something half in the glass lands this hard. */
    static final float HALF_BLOW = 0.75f;
    /** A creature you pulled in that wanders this far from you comes back out. */
    private static final double PARTNER_LEASH = 48;

    /** Someone in the glass by their own relic. */
    private static final class Inside {
        final long seed;
        final GlassSpec spec;
        final long until;
        @Nullable UUID partner;
        String partnerNbt = "", partnerType = "", partnerName = "";
        boolean partnerCustom, partnerBoss;

        Inside(long seed, GlassSpec spec, long until) {
            this.seed = seed;
            this.spec = spec;
            this.until = until;
        }
    }

    private static final Map<UUID, Inside> INSIDE = new HashMap<>();
    /** Creature pulled in to whoever pulled it. */
    private static final Map<UUID, UUID> PARTNERS = new HashMap<>();
    /** Half in the glass (the reflect payload) until game time. */
    private static final Map<UUID, Long> HALF = new HashMap<>();
    /** player|seed: when the relic may step in (or send a decoy) again. */
    private static final Map<String, Long> REST = new HashMap<>(), DECOY_REST = new HashMap<>();
    /** Decoys standing: entity to (dimension, game time it breaks, hits left). */
    private static final Map<UUID, Decoy> DECOYS = new HashMap<>();
    private static final Set<ResourceKey<Level>> DIRTY = new HashSet<>();

    private record Decoy(ResourceKey<Level> dimension, long until, int hits) {}

    // --- the rite ---------------------------------------------------------------------------------

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (ctx.echo() || ctx.depth() > 0 || !(ctx.caster() instanceof ServerPlayer p)) return Targeting.Hit.none();
            RelicGenome g = ctx.genome();
            GlassSpec spec = GlassSpec.of(rite, g.rarity());
            String action = PressBindings.taken(p, g);
            if (action == null) action = inside(p) ? LookingGlassRite.STEP_OUT : LookingGlassRite.STEP_IN;
            switch (action) {
                case LookingGlassRite.STEP_OUT -> stepOutHere(p);
                case LookingGlassRite.TO_ANCHOR -> {
                    GlassCollection.Anchor home = collection(ThrallService.relicStack(p, g.seed())).homeAnchor();
                    if (home != null) stepOutAt(p, home);
                }
                case LookingGlassRite.DECOY_OUT -> decoyFromRelic(p, g, spec);
                case LookingGlassRite.PULL -> stepIn(p, g, spec, aimedCreature(p, spec));
                default -> stepIn(p, g, spec, null);
            }
            return Targeting.Hit.none();
        }

        /** Stepping in while the glass rests or with no mirror near, out with none near, a decoy still resting: refused before it's paid for. */
        @Override
        public Component refusal(ServerPlayer p, RelicGenome g, Rite rite, @Nullable String action) {
            if (action == null) action = inside(p) ? LookingGlassRite.STEP_OUT : LookingGlassRite.STEP_IN;
            switch (action) {
                case LookingGlassRite.STEP_OUT -> {
                    return inside(p) && surface(p) == null ? Component.translatable("message.relicforge.rite.looking_glass.no_way_out") : null;
                }
                case LookingGlassRite.TO_ANCHOR -> {
                    // Whether the shard is still in its mirror is left to the cast: its world may not be loaded.
                    GlassCollection.Anchor home = collection(ThrallService.relicStack(p, g.seed())).homeAnchor();
                    Inside in = INSIDE.get(p.getUUID());
                    return home != null && in != null && !reachable(p, in.spec, home)
                            ? Component.translatable("message.relicforge.rite.looking_glass.anchor_far") : null;
                }
                case LookingGlassRite.DECOY_OUT -> {
                    return rested(DECOY_REST, p, g.seed()) ? null
                            : Component.translatable("message.relicforge.rite.looking_glass.decoy_resting", restLeft(DECOY_REST, p, g.seed()));
                }
                default -> {
                    if (inside(p)) return null;
                    if (!rested(REST, p, g.seed())) {
                        return Component.translatable("message.relicforge.rite.looking_glass.resting", restLeft(REST, p, g.seed()));
                    }
                    return surface(p) == null ? Component.translatable("message.relicforge.rite.looking_glass.no_surface") : null;
                }
            }
        }

        @Override
        public List<CastBindings.Action> actions(ServerPlayer p, RelicGenome g, Rite rite) {
            GlassSpec spec = GlassSpec.of(rite, g.rarity());
            boolean in = inside(p);
            GlassCollection c = collection(ThrallService.relicStack(p, g.seed()));
            GlassCollection.Anchor home = c.homeAnchor();
            boolean homeOk = in && home != null && reachable(p, spec, home);
            boolean pullable = !in && spec.pull() && aimedCreature(p, spec) != null && surface(p) != null;
            boolean decoy = !in && spec.keepsTrophies() && c.decoyTrophy() != null && rested(DECOY_REST, p, g.seed());
            return LookingGlassRite.actions(new LookingGlassRite.Where(in, pullable, homeOk, decoy));
        }

        @Override
        public Page panel(ServerPlayer p, ItemStack stack, RelicGenome g, Rite rite, Map<String, String> view) {
            GlassSpec spec = GlassSpec.of(rite, g.rarity());
            return GlassPanel.page(spec, collection(stack), state(p, g, spec), points(p, spec, collection(stack)), view);
        }

        @Override
        public void apply(ServerPlayer p, ItemStack stack, RelicGenome g, Rite rite, PanelAction action, Map<String, String> view) {
            GlassSpec spec = GlassSpec.of(rite, g.rarity());
            GlassCollection c = collection(stack);
            GlassPanel.Change ch = GlassPanel.apply(c, points(p, spec, c), action, view);
            if (ch == null) return;
            GlassCollection next = c;
            switch (ch.what()) {
                case GlassPanel.ADD -> {
                    if (setWhy(p) != null) return;
                    BlockPos at = surface(p);
                    next = c.withAnchor(new GlassCollection.Anchor(c.freshKey("a"), "", p.level().dimension().location().toString(),
                            at.getX(), at.getY(), at.getZ()), spec.anchors());
                    if (next != c) {
                        shimmer(p.serverLevel(), Vec3.atCenterOf(at), 12);
                        RelicSounds.play(p.level(), at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, CornerstoneSounds.GLASS.cast(),
                                SoundSource.PLAYERS, 0.9f, 1.4f);
                        p.displayClientMessage(Component.translatable("message.relicforge.rite.looking_glass.anchor_set"), true);
                    }
                }
                case GlassPanel.NAME -> next = c.renamed(ch.key(), ch.value());
                case GlassPanel.HOME -> next = c.withHome(ch.key());
                case GlassPanel.REMOVE -> next = c.withoutAnchor(ch.key());
                case GlassPanel.OUT -> {
                    GlassCollection.Anchor a = c.anchor(ch.key());
                    if (a != null && inside(p)) stepOutAt(p, a);
                }
                case GlassPanel.DECOY -> next = c.withDecoy(ch.key());
                case GlassPanel.RELEASE -> next = c.withoutTrophy(ch.key());
                default -> {}
            }
            if (!next.equals(c)) {
                setCollection(stack, next);
                SpatialCore.get(p).ifPresent(SpatialCore::markAllDirty);
            }
        }
    };

    // --- who's where ------------------------------------------------------------------------------

    /** Whether {@code e} is in the glass (stepped in, or pulled in). */
    public static boolean inside(Entity e) {
        return e != null && (INSIDE.containsKey(e.getUUID()) || PARTNERS.containsKey(e.getUUID()));
    }

    /** Whether {@code e} is half in the glass (the reflect payload). */
    public static boolean half(Entity e) {
        Long until = e == null ? null : HALF.get(e.getUUID());
        return until != null && e.level().getGameTime() < until;
    }

    /** Whether {@code e}'s casts reach out of the glass (through_the_glass on the relic that took them in). */
    private static boolean reachesOut(Entity e) {
        Inside in = e == null ? null : INSIDE.get(e.getUUID());
        return in != null && in.spec.through();
    }

    /** Whether a relic hit from {@code ctx}'s caster can't touch {@code target}: they're on different sides of the glass. */
    public static boolean apart(CastContext ctx, LivingEntity target) {
        LivingEntity caster = ctx.caster();
        if (inside(caster) == inside(target)) return false;
        return !(inside(caster) && reachesOut(caster));
    }

    // --- stepping in and out ----------------------------------------------------------------------

    private static String key(Player p, long seed) {
        return p.getUUID() + "|" + seed;
    }

    private static boolean rested(Map<String, Long> rest, Player p, long seed) {
        Long at = rest.get(key(p, seed));
        return at == null || p.level().getGameTime() >= at;
    }

    private static int restLeft(Map<String, Long> rest, Player p, long seed) {
        Long at = rest.get(key(p, seed));
        return at == null ? 0 : (int) Math.max(0, Math.ceil((at - p.level().getGameTime()) / 20.0));
    }

    private static void stepIn(ServerPlayer p, RelicGenome g, GlassSpec spec, @Nullable LivingEntity pull) {
        if (inside(p)) return;
        if (!rested(REST, p, g.seed())) {
            refuse(p, Component.translatable("message.relicforge.rite.looking_glass.resting", restLeft(REST, p, g.seed())));
            return;
        }
        BlockPos at = surface(p);
        if (at == null) {
            refuse(p, Component.translatable("message.relicforge.rite.looking_glass.no_surface"));
            return;
        }
        ServerLevel level = p.serverLevel();
        long now = level.getGameTime();
        Inside in = new Inside(g.seed(), spec, now + spec.seconds() * 20L);
        INSIDE.put(p.getUUID(), in);
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/looking_glass");
        AttributeInstance speed = p.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null && speed.getModifier(SPEED) == null && spec.speed() > 0) {
            speed.addTransientModifier(new AttributeModifier(SPEED, "Looking-Glass", spec.speed(), AttributeModifier.Operation.MULTIPLY_TOTAL));
        }
        // What was hunting you loses you.
        for (Mob m : level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(48), m -> m.getTarget() == p)) m.setTarget(null);
        if (pull != null && pullable(pull, p, spec)) take(p, in, pull);
        shimmer(level, Vec3.atCenterOf(at), 24);
        shimmer(level, p.position().add(0, 1, 0), 16);
        RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), CornerstoneSounds.GLASS.cast(), SoundSource.PLAYERS, 1f, 1.5f);
        RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), CornerstoneSounds.GLASS.cast(), SoundSource.PLAYERS, 0.9f, 1.2f);
        DIRTY.add(level.dimension());
    }

    /** Pulls {@code e} in with {@code p}: in front of them if there's room, set on them alone. */
    private static void take(ServerPlayer p, Inside in, LivingEntity e) {
        in.partner = e.getUUID();
        PARTNERS.put(e.getUUID(), p.getUUID());
        HALF.remove(e.getUUID());
        CompoundTag tag = e.saveWithoutId(new CompoundTag());
        for (String k : List.of("UUID", "Pos", "Motion", "Rotation", "Health", "DeathTime", "HurtTime", "HurtByTimestamp", "Brain",
                "Passengers", "Leash", "FallDistance", "Fire", "Air", "OnGround", "PortalCooldown", "ActiveEffects", "Leashed")) tag.remove(k);
        tag.putString("DeathLootTable", "minecraft:empty");
        var type = ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
        in.partnerType = type == null ? "" : type.toString();
        in.partnerNbt = tag.toString();
        in.partnerCustom = e.hasCustomName();
        in.partnerName = e.hasCustomName() ? e.getCustomName().getString() : e.getType().getDescriptionId();
        in.partnerBoss = EffectPrimitives.boss(e);
        Vec3 front = p.position().add(p.getLookAngle().multiply(1, 0, 1).normalize().scale(2.5));
        if (p.level().noCollision(e, e.getBoundingBox().move(front.subtract(e.position())))) e.teleportTo(front.x, front.y, front.z);
        if (e instanceof Mob m) m.setTarget(p);
        shimmer(p.serverLevel(), e.position().add(0, e.getBbHeight() / 2, 0), 20);
        RelicSounds.play(p.level(), e.getX(), e.getY(), e.getZ(), CornerstoneSounds.GLASS.end(), SoundSource.PLAYERS, 0.7f, 1.6f);
    }

    /** Whether {@code e} can be pulled in: a creature, not a player or another's partner; a boss only by a Mythic relic. */
    private static boolean pullable(LivingEntity e, Player p, GlassSpec spec) {
        // Never your own (Allies.of: pets, thralls, puppets, covenant spirits, servants, summons): a Mythic trap would kill them.
        if (!(e instanceof Mob) || !e.isAlive() || inside(e) || com.jams.relicforge.support.Allies.of(p, e)) return false;
        return !EffectPrimitives.boss(e) || spec.trap();
    }

    /** The creature the player aims at that a pull would take, or null. */
    @Nullable
    private static LivingEntity aimedCreature(ServerPlayer p, GlassSpec spec) {
        if (!spec.pull()) return null;
        Vec3 eye = p.getEyePosition();
        Vec3 to = eye.add(p.getLookAngle().scale(GlassSpec.HALF_REACH));
        BlockHitResult wall = p.level().clip(new ClipContext(eye, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        if (wall.getType() != HitResult.Type.MISS) to = wall.getLocation();
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(p.level(), p, eye, to, new AABB(eye, to).inflate(1),
                e -> e instanceof LivingEntity le && pullable(le, p, spec));
        if (hit == null || !(hit.getEntity() instanceof LivingEntity le)) return null;
        double reach = half(le) ? GlassSpec.HALF_REACH : GlassSpec.PULL_REACH;
        return le.distanceTo(p) <= reach ? le : null;
    }

    /** Cast inside: out of the nearest surface, where you stand. */
    private static void stepOutHere(ServerPlayer p) {
        if (!inside(p)) return;
        if (surface(p) == null) {
            refuse(p, Component.translatable("message.relicforge.rite.looking_glass.no_way_out"));
            return;
        }
        leave(p, false);
    }

    /** Out at an anchor (sneak-cast, or the panel): the shard must still be in a mirror. */
    private static void stepOutAt(ServerPlayer p, GlassCollection.Anchor a) {
        Inside in = INSIDE.get(p.getUUID());
        if (in == null) return;
        if (!reachable(p, in.spec, a)) {
            refuse(p, Component.translatable("message.relicforge.rite.looking_glass.anchor_far"));
            return;
        }
        ServerLevel to = level(p.server, a.dimension());
        BlockPos pos = new BlockPos(a.x(), a.y(), a.z());
        if (to == null || !mirror(to, pos)) {
            refuse(p, Component.translatable("message.relicforge.rite.looking_glass.anchor_broken"));
            return;
        }
        Vec3 spot = beside(to, p, pos);
        // The creature you pulled in stays where it was (on the world's side again) unless it's trapped.
        leave(p, false);
        shimmer(p.serverLevel(), p.position().add(0, 1, 0), 16);
        if (to != p.serverLevel()) {
            p.teleportTo(to, spot.x, spot.y, spot.z, p.getYRot(), p.getXRot());
        } else {
            p.teleportTo(spot.x, spot.y, spot.z);
        }
        p.fallDistance = 0;
        shimmer(to, Vec3.atCenterOf(pos), 24);
        RelicSounds.play(to, spot.x, spot.y, spot.z, CornerstoneSounds.GLASS.pulse(), SoundSource.PLAYERS, 1f, 1.2f);
    }

    /**
     * Takes {@code p} out of the glass where they stand: rests the relic, and deals with the creature they pulled in
     * (trapped for good at half health or less on a Mythic relic, else it comes out too).
     *
     * @param timeUp the glass let them go (a moment's slowness)
     */
    private static void leave(ServerPlayer p, boolean timeUp) {
        Inside in = INSIDE.get(p.getUUID());
        if (in == null) return;
        ServerLevel level = p.serverLevel();
        // The trap first, while they're still in there: its death keeps the reflection on this relic.
        UUID partner = in.partner;
        if (partner != null) {
            Entity e = level.getEntity(partner);
            if (e instanceof LivingEntity le && le.isAlive() && in.spec.traps(le.getHealth(), le.getMaxHealth())) {
                trap(p, le);
            }
            PARTNERS.remove(partner);
        }
        INSIDE.remove(p.getUUID());
        AttributeInstance speed = p.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) speed.removeModifier(SPEED);
        REST.put(key(p, in.seed), level.getGameTime() + in.spec.cooldown() * 20L);
        if (timeUp) {
            p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 1, false, false));
            p.displayClientMessage(Component.translatable("message.relicforge.rite.looking_glass.time_up"), true);
        }
        shimmer(level, p.position().add(0, 1, 0), 24);
        RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), CornerstoneSounds.GLASS.pulse(), SoundSource.PLAYERS, 1f, 0.9f);
        RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), CornerstoneSounds.GLASS.end(), SoundSource.PLAYERS, timeUp ? 0.8f : 0.4f, 1.3f);
        DIRTY.add(level.dimension());
    }

    /** Mythic: {@code e} stays in the glass for good. It dies at {@code p}'s hand; the death keeps its reflection. */
    private static void trap(ServerPlayer p, LivingEntity e) {
        if (e instanceof Mob m) m.setLastHurtByPlayer(p);
        e.hurt(ModDamageTypes.source(e.level(), ModDamageTypes.SPATIAL, p), Float.MAX_VALUE);
        if (e.isAlive()) e.kill();
        p.displayClientMessage(Component.translatable("message.relicforge.rite.looking_glass.trapped", e.getDisplayName()), true);
        com.jams.relicforge.juice.Juice.mythic(p, "looking_glass", 0xBFE6F0);
        RelicSounds.play(e.level(), e.getX(), e.getY(), e.getZ(), CornerstoneSounds.GLASS.end(), SoundSource.PLAYERS, 1.2f, 0.6f);
    }

    // --- surfaces and anchors ---------------------------------------------------------------------

    /** Whether the block at {@code pos} shows a reflection. */
    public static boolean mirror(Level level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        if (s.isAir()) return false;
        if (s.is(SURFACES)) return true;
        ResourceLocation id = ForgeRegistries.BLOCKS.getKey(s.getBlock());
        boolean still = s.getFluidState().isSource() && s.getFluidState().is(FluidTags.WATER);
        return MirrorSurfaces.mirror(id == null ? "" : id.toString(), still);
    }

    /** The mirror surface the player can pass through: the one they look at (in reach), else the nearest beside them; or null. */
    @Nullable
    public static BlockPos surface(Player p) {
        Level level = p.level();
        Vec3 eye = p.getEyePosition();
        BlockHitResult look = level.clip(new ClipContext(eye, eye.add(p.getLookAngle().scale(MirrorSurfaces.REACH)),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.SOURCE_ONLY, p));
        if (look.getType() == HitResult.Type.BLOCK && mirror(level, look.getBlockPos())) return look.getBlockPos();
        BlockPos feet = p.blockPosition();
        BlockPos best = null;
        double bestD = Double.MAX_VALUE, near = MirrorSurfaces.NEAR * MirrorSurfaces.NEAR;
        int r = (int) Math.ceil(MirrorSurfaces.NEAR);
        for (BlockPos q : BlockPos.betweenClosed(feet.offset(-r, -1, -r), feet.offset(r, 2, r))) {
            double d = Vec3.atCenterOf(q).distanceToSqr(p.position().add(0, 0.9, 0));
            if (d <= near + 1 && d < bestD && mirror(level, q)) {
                best = q.immutable();
                bestD = d;
            }
        }
        return best;
    }

    /** Why no shard can be left where the player stands (a translation key), or null. */
    @Nullable
    private static String setWhy(ServerPlayer p) {
        if (inside(p)) return "panel.relicforge.glass.set_inside";
        if (surface(p) == null) return "panel.relicforge.glass.set_no_surface";
        return null;
    }

    private static boolean reachable(ServerPlayer p, GlassSpec spec, GlassCollection.Anchor a) {
        return inside(p) && (spec.far() || a.dimension().equals(p.level().dimension().location().toString()));
    }

    @Nullable
    private static ServerLevel level(MinecraftServer server, String dimension) {
        ResourceLocation id = ResourceLocation.tryParse(dimension);
        return id == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, id));
    }

    /** Where to stand stepping out of the mirror at {@code pos}: a free spot beside it, else on top. */
    private static Vec3 beside(ServerLevel level, Player p, BlockPos pos) {
        for (Direction d : List.of(Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST)) {
            for (int dy : new int[] {0, -1}) {
                BlockPos q = pos.relative(d).above(dy);
                Vec3 spot = new Vec3(q.getX() + 0.5, q.getY(), q.getZ() + 0.5);
                AABB box = p.getDimensions(p.getPose()).makeBoundingBox(spot);
                if (level.noCollision(p, box) && !level.getBlockState(q.below()).getCollisionShape(level, q.below()).isEmpty()) return spot;
            }
        }
        return new Vec3(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5);
    }

    private static List<GlassPanel.Point> points(ServerPlayer p, GlassSpec spec, GlassCollection c) {
        List<GlassPanel.Point> out = new ArrayList<>();
        String here = p.level().dimension().location().toString();
        for (GlassCollection.Anchor a : c.anchors()) {
            double d = a.dimension().equals(here) ? Math.sqrt(p.distanceToSqr(a.x() + 0.5, a.y() + 0.5, a.z() + 0.5)) : -1;
            out.add(new GlassPanel.Point(a, d, reachable(p, spec, a)));
        }
        return out;
    }

    private static GlassPanel.State state(ServerPlayer p, RelicGenome g, GlassSpec spec) {
        Inside in = INSIDE.get(p.getUUID());
        if (in != null) {
            int left = (int) Math.max(0, Math.ceil((in.until - p.level().getGameTime()) / 20.0));
            return new GlassPanel.State(true, left, in.partner == null ? "" : in.partnerName, setWhy(p));
        }
        return new GlassPanel.State(false, restLeft(REST, p, g.seed()), "", setWhy(p));
    }

    // --- the collection ---------------------------------------------------------------------------

    public static GlassCollection collection(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null || !tag.contains(COLLECTION) ? GlassCollection.EMPTY : GlassCollection.fromJson(tag.getString(COLLECTION));
    }

    public static void setCollection(ItemStack stack, GlassCollection c) {
        if (stack.isEmpty()) return;
        if (c.isEmpty() && c.home().isEmpty() && c.decoy().isEmpty()) stack.removeTagKey(COLLECTION);
        else stack.getOrCreateTag().putString(COLLECTION, c.toJson());
    }

    /** Keeps the reflection of what {@code p} beat in the glass, on the relic that took them in; a boss on a Mythic relic also leaves an item. */
    private static void keepTrophy(ServerPlayer p, Inside in, LivingEntity dead) {
        GlassCollection.Trophy t = GlassCollection.Trophy.of("", in.partnerType, in.partnerName, in.partnerCustom, in.partnerNbt, in.partnerBoss);
        ItemStack stack = ThrallService.relicStack(p, in.seed);
        if (in.spec.keepsTrophies() && !stack.isEmpty()) {
            GlassCollection c = collection(stack);
            t = GlassCollection.Trophy.of(c.freshKey("t"), t.type(), t.name(), t.custom(), t.nbt(), t.boss());
            setCollection(stack, c.withTrophy(t, in.spec.trophies()));
            SpatialCore.get(p).ifPresent(SpatialCore::markAllDirty);
            p.displayClientMessage(Component.translatable("message.relicforge.rite.looking_glass.trophy", dead.getDisplayName()), true);
        }
        if (in.partnerBoss && in.spec.trap()) {
            ItemStack item = TrappedReflectionItem.of(t);
            if (!p.getInventory().add(item)) p.drop(item, false);
        }
        shimmer(p.serverLevel(), dead.position().add(0, dead.getBbHeight() / 2, 0), 30);
    }

    // --- decoys -----------------------------------------------------------------------------------

    private static void decoyFromRelic(ServerPlayer p, RelicGenome g, GlassSpec spec) {
        if (!spec.keepsTrophies() || inside(p)) return;
        if (!rested(DECOY_REST, p, g.seed())) {
            refuse(p, Component.translatable("message.relicforge.rite.looking_glass.decoy_resting", restLeft(DECOY_REST, p, g.seed())));
            return;
        }
        GlassCollection.Trophy t = collection(ThrallService.relicStack(p, g.seed())).decoyTrophy();
        if (t == null) return;
        if (decoy(p, t, spec.decoySeconds() * 20)) {
            DECOY_REST.put(key(p, g.seed()), p.level().getGameTime() + Math.round(spec.decoySeconds() * GlassSpec.DECOY_REST * 20));
        }
    }

    /**
     * Sends trophy {@code t}'s reflection out where {@code p} aims, for {@code ticks}: it stands still and silent and
     * draws the foes near it onto itself; a few blows break it like glass.
     *
     * @return whether one could be made
     */
    public static boolean decoy(ServerPlayer p, GlassCollection.Trophy t, int ticks) {
        ServerLevel level = p.serverLevel();
        Entity e = null;
        try {
            if (!t.nbt().isEmpty()) {
                CompoundTag tag = TagParser.parseTag(t.nbt());
                tag.putString("id", t.type());
                e = EntityType.loadEntityRecursive(tag, level, x -> x);
            }
        } catch (Exception ex) {
            e = null;
        }
        if (e == null) e = EntityType.byString(t.type()).map(type -> type.create(level)).orElse(null);
        if (!(e instanceof Mob m)) {
            refuse(p, Component.translatable("message.relicforge.rite.looking_glass.decoy_failed"));
            return false;
        }
        Vec3 eye = p.getEyePosition();
        BlockHitResult hit = level.clip(new ClipContext(eye, eye.add(p.getLookAngle().scale(16)), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, p));
        Vec3 at = hit.getType() == HitResult.Type.BLOCK ? Vec3.atBottomCenterOf(hit.getBlockPos().relative(hit.getDirection()))
                : eye.add(p.getLookAngle().scale(8));
        m.setUUID(UUID.randomUUID());
        m.moveTo(at.x, at.y, at.z, p.getYRot() + 180, 0);
        m.setYHeadRot(p.getYRot() + 180);
        m.setNoAi(true);
        m.setSilent(true);
        m.setHealth(m.getMaxHealth());
        m.setPersistenceRequired();
        long until = level.getGameTime() + ticks;
        m.getPersistentData().putLong(REFLECTION, until);
        // Known before it joins, or the join check takes it for a stale one.
        DECOYS.put(m.getUUID(), new Decoy(level.dimension(), until, DECOY_HITS));
        if (!level.addFreshEntity(m)) {
            DECOYS.remove(m.getUUID());
            return false;
        }
        for (Mob foe : level.getEntitiesOfClass(Mob.class, m.getBoundingBox().inflate(12),
                f -> f != m && (Allegiance.target(f) == p || f instanceof Enemy && Allegiance.target(f) == null)
                        && !com.jams.relicforge.effect.Summons.serves(f, p) && !com.jams.relicforge.support.Allies.of(p, f))) {
            Allegiance.lure(foe, m, ticks);
        }
        shimmer(level, at.add(0, m.getBbHeight() / 2, 0), 30);
        RelicSounds.play(level, at.x, at.y, at.z, CornerstoneSounds.GLASS.cast(), SoundSource.PLAYERS, 1.1f, 1.3f);
        return true;
    }

    private static void shatter(Entity e) {
        if (e.isRemoved()) return;
        DECOYS.remove(e.getUUID());
        if (e.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.END_ROD, e.getX(), e.getY() + e.getBbHeight() / 2, e.getZ(), 24,
                    e.getBbWidth() / 2, e.getBbHeight() / 3, e.getBbWidth() / 2, 0.05);
            RelicSounds.play(level, e.getX(), e.getY(), e.getZ(), CornerstoneSounds.GLASS.end(), SoundSource.PLAYERS, 1f, 1.1f);
        }
        e.discard();
    }

    // --- the reflect payload ----------------------------------------------------------------------

    /** Pushes {@code e} halfway into the glass for {@code ticks}: slowed, its blows weaker, pullable from farther. */
    public static void halfIn(LivingEntity e, int ticks) {
        if (inside(e) || !(e.level() instanceof ServerLevel level)) return;
        HALF.merge(e.getUUID(), level.getGameTime() + ticks, Math::max);
        e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ticks, 1, false, false));
        shimmer(level, e.position().add(0, e.getBbHeight() / 2, 0), 12);
        RelicSounds.play(level, e.getX(), e.getY(), e.getZ(), CornerstoneSounds.GLASS.pulse(), SoundSource.PLAYERS, 0.8f, 1.6f);
        DIRTY.add(level.dimension());
    }

    // --- looks and messages -----------------------------------------------------------------------

    private static void shimmer(ServerLevel level, Vec3 at, int count) {
        level.sendParticles(ParticleTypes.END_ROD, at.x, at.y, at.z, count / 2, 0.4, 0.6, 0.4, 0.02);
        level.sendParticles(ParticleTypes.WHITE_ASH, at.x, at.y, at.z, count, 0.5, 0.7, 0.5, 0.01);
    }

    private static void refuse(ServerPlayer p, Component why) {
        com.jams.relicforge.juice.Juice.refused(p, why);
        RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), CornerstoneSounds.GLASS.pulse(), SoundSource.PLAYERS, 0.6f, 0.7f);
    }

    /** Tells every player in {@code level} who's in the glass there (and who's half in). */
    private static void sync(ServerLevel level) {
        List<Integer> in = new ArrayList<>(), halfIds = new ArrayList<>();
        for (UUID id : INSIDE.keySet()) add(level, id, in);
        for (UUID id : PARTNERS.keySet()) add(level, id, in);
        long now = level.getGameTime();
        for (Map.Entry<UUID, Long> h : HALF.entrySet()) if (h.getValue() > now) add(level, h.getKey(), halfIds);
        ModNetwork.CHANNEL.send(PacketDistributor.DIMENSION.with(level::dimension), new GlassPacket(in, halfIds));
    }

    private static void add(ServerLevel level, UUID id, List<Integer> out) {
        Entity e = level.getEntity(id);
        if (e != null) out.add(e.getId());
    }

    // --- events -----------------------------------------------------------------------------------

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        for (UUID id : new ArrayList<>(INSIDE.keySet())) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            Inside in = INSIDE.get(id);
            if (p == null) {
                if (in.partner != null) PARTNERS.remove(in.partner);
                INSIDE.remove(id);
                continue;
            }
            long now = p.level().getGameTime();
            if (now >= in.until) {
                leave(p, true);
                continue;
            }
            if (in.partner != null) {
                Entity e = p.serverLevel().getEntity(in.partner);
                if (e == null || !e.isAlive() || e.distanceTo(p) > PARTNER_LEASH) {
                    PARTNERS.remove(in.partner);
                    in.partner = null;
                    DIRTY.add(p.level().dimension());
                } else if (e instanceof Mob m && m.getTarget() != p) {
                    m.setTarget(p);
                }
            }
            if ((in.until - now) % 20 == 0) {
                p.displayClientMessage(Component.translatable("message.relicforge.rite.looking_glass.left", (int) ((in.until - now) / 20)), true);
            }
            if (now % 10 == 0) p.serverLevel().sendParticles(p, ParticleTypes.WHITE_ASH, true, p.getX(), p.getY() + 1, p.getZ(), 6, 3, 1.5, 3, 0);
        }
        for (Iterator<Map.Entry<UUID, Decoy>> it = DECOYS.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Decoy> d = it.next();
            ServerLevel level = server.getLevel(d.getValue().dimension());
            Entity e = level == null ? null : level.getEntity(d.getKey());
            if (e == null || e.isRemoved()) {
                it.remove();
            } else if (level.getGameTime() >= d.getValue().until()) {
                it.remove();
                shatter(e);
            } else if (level.getGameTime() % 10 == 0) {
                level.sendParticles(ParticleTypes.WHITE_ASH, e.getX(), e.getY() + e.getBbHeight() / 2, e.getZ(), 4,
                        e.getBbWidth() / 2, e.getBbHeight() / 2, e.getBbWidth() / 2, 0);
            }
        }
        if (server.getTickCount() % 20 == 0) {
            long now = server.overworld().getGameTime();
            if (HALF.values().removeIf(t -> t <= now)) for (ServerLevel l : server.getAllLevels()) DIRTY.add(l.dimension());
        }
        if (!DIRTY.isEmpty()) {
            for (ResourceKey<Level> k : DIRTY) {
                ServerLevel l = server.getLevel(k);
                if (l != null) sync(l);
            }
            DIRTY.clear();
        }
    }

    /** Across the glass nothing can set its sights on anything. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void target(LivingChangeTargetEvent event) {
        LivingEntity next = event.getNewTarget();
        if (next != null && inside(event.getEntity()) != inside(next)) event.setCanceled(true);
    }

    /** Nor touch it: only relic hits from someone whose casts reach out of the glass cross it. Decoys break. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void attacked(LivingAttackEvent event) {
        LivingEntity victim = event.getEntity();
        if (DECOYS.containsKey(victim.getUUID())) {
            event.setCanceled(true);
            Decoy d = DECOYS.get(victim.getUUID());
            if (event.getSource().getEntity() != null) {
                if (d.hits() <= 1) shatter(victim);
                else DECOYS.put(victim.getUUID(), new Decoy(d.dimension(), d.until(), d.hits() - 1));
            }
            return;
        }
        Entity attacker = event.getSource().getEntity();
        if (attacker == null || attacker == victim || inside(attacker) == inside(victim)) return;
        if (inside(attacker) && reachesOut(attacker) && event.getSource().is(ModDamageTypes.VARIANT)) return;
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void hurt(LivingHurtEvent event) {
        if (half(event.getSource().getEntity())) event.setAmount(event.getAmount() * HALF_BLOW);
    }

    @SubscribeEvent
    public static void died(LivingDeathEvent event) {
        LivingEntity dead = event.getEntity();
        UUID owner = PARTNERS.remove(dead.getUUID());
        if (owner != null && dead.level().getServer() != null) {
            ServerPlayer p = dead.level().getServer().getPlayerList().getPlayer(owner);
            Inside in = INSIDE.get(owner);
            if (p != null && in != null) {
                in.partner = null;
                keepTrophy(p, in, dead);
            }
            DIRTY.add(dead.level().dimension());
        }
        if (dead instanceof ServerPlayer p && INSIDE.containsKey(p.getUUID())) leave(p, false);
        HALF.remove(dead.getUUID());
    }

    @SubscribeEvent
    public static void loggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) leave(p, false);
    }

    @SubscribeEvent
    public static void changedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) {
            Inside in = INSIDE.remove(p.getUUID());
            if (in != null) {
                if (in.partner != null) PARTNERS.remove(in.partner);
                AttributeInstance speed = p.getAttribute(Attributes.MOVEMENT_SPEED);
                if (speed != null) speed.removeModifier(SPEED);
                REST.put(key(p, in.seed), p.level().getGameTime() + in.spec.cooldown() * 20L);
            }
            DIRTY.add(event.getFrom());
            DIRTY.add(event.getTo());
        }
    }

    @SubscribeEvent
    public static void loggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        DIRTY.add(event.getEntity().level().dimension());
    }

    /** A decoy saved with its chunk is a reflection whose moment has passed. */
    @SubscribeEvent
    public static void joined(EntityJoinLevelEvent event) {
        Entity e = event.getEntity();
        if (!event.getLevel().isClientSide() && e.getPersistentData().contains(REFLECTION) && !DECOYS.containsKey(e.getUUID())) {
            event.setCanceled(true);
        }
    }

    // Behind the glass you can't take or change anything on the world's side.

    @SubscribeEvent
    public static void breaking(BlockEvent.BreakEvent event) {
        if (inside(event.getPlayer())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void placing(BlockEvent.EntityPlaceEvent event) {
        if (inside(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void using(PlayerInteractEvent.RightClickBlock event) {
        if (inside(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void touching(PlayerInteractEvent.EntityInteract event) {
        if (inside(event.getEntity()) != inside(event.getTarget())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void pickingUp(EntityItemPickupEvent event) {
        if (inside(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        INSIDE.clear();
        PARTNERS.clear();
        HALF.clear();
        REST.clear();
        DECOY_REST.clear();
        DECOYS.clear();
        DIRTY.clear();
    }
}
