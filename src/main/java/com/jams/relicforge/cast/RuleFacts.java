package com.jams.relicforge.cast;

import com.jams.relicforge.core.compose.Conditions;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.effect.AfflictionService;
import com.jams.relicforge.support.Allies;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.FlyingMob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.animal.AbstractGolem;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.FlyingAnimal;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Answers the questions a rule's {@code "if"} asks about creatures and the world (core.compose.Conditions,
 * rf203), read live from the game when the rule is checked.
 */
public final class RuleFacts {
    private RuleFacts() {}

    /** Below this height (or a baby), a creature counts as small; at or above {@link #LARGE_HEIGHT} as large. */
    static final float SMALL_HEIGHT = 0.9f, LARGE_HEIGHT = 2.5f, LARGE_WIDTH = 1.5f;
    /** How far behind a creature's back the caster must stand (cosine of the angle off its facing). */
    static final double BEHIND_DOT = -0.5;

    /**
     * The situation a rule is checked in: the caster's numbers and what the caster, the target (null for
     * none) and the world look like right now. {@code seed} is the relic whose stacks count.
     */
    public static MotifRule.Situation situation(LivingEntity caster, int casts, int stillTicks, int stacks,
                                                @Nullable LivingEntity target, long seed) {
        return new MotifRule.Situation(caster.getRandom().nextDouble(), casts, caster.getHealth() / Math.max(1f, caster.getMaxHealth()),
                stillTicks, stacks, creature(caster, caster, seed), target == null ? null : creature(target, caster, seed), world(caster));
    }

    /** The creature a cast is aimed at: a mob's own target, else the first one along the aim within range. */
    @Nullable
    public static LivingEntity aimed(CastContext ctx) {
        if (ctx.caster() instanceof Mob m && m.getTarget() != null && m.getTarget().isAlive()) return m.getTarget();
        Vec3 eye = ctx.eye();
        double range = Math.max(4, ctx.profile().range());
        Vec3 end = eye.add(ctx.look().scale(range));
        BlockHitResult wall = ctx.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, ctx.caster()));
        if (wall.getType() != HitResult.Type.MISS) end = wall.getLocation();
        List<LivingEntity> ray = Targeting.alongRay(ctx, eye, end);
        return ray.isEmpty() ? null : ray.get(0);
    }

    // --- creatures --------------------------------------------------------------------------------

    public static Conditions.Subject creature(LivingEntity e, LivingEntity caster, long seed) {
        return new Conditions.Subject() {
            public boolean is(String word) {
                return RuleFacts.is(e, caster, word);
            }

            public boolean hasEffect(String id) {
                MobEffect effect = effect(id);
                return effect != null && e.hasEffect(effect);
            }

            public double health() {
                return e.getHealth() / Math.max(1f, e.getMaxHealth());
            }

            public double distance() {
                return e == caster ? 0 : Math.sqrt(e.distanceToSqr(caster));
            }

            public int stacks() {
                return AfflictionService.stacksFrom(e, seed);
            }

            public double resource(String id) {
                // rf238: only the caster's own resources are asked about (resource_above / resource_below).
                return e == caster && e instanceof Player p ? Resources.held(p, id, seed) : Double.NaN;
            }
        };
    }

    static boolean is(LivingEntity e, LivingEntity caster, String word) {
        if (word.startsWith("#")) {
            ResourceLocation tag = ResourceLocation.tryParse(word.substring(1));
            return tag != null && e.getType().is(TagKey.create(Registries.ENTITY_TYPE, tag));
        }
        if (word.indexOf(':') >= 0) {
            ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
            return id != null && id.toString().equals(word);
        }
        return switch (word) {
            // kinds
            case "undead" -> e.getMobType() == MobType.UNDEAD;
            case "arthropod" -> e.getMobType() == MobType.ARTHROPOD;
            case "illager" -> e.getMobType() == MobType.ILLAGER;
            case "aquatic" -> e.getMobType() == MobType.WATER || e instanceof WaterAnimal;
            case "boss" -> EffectPrimitives.boss(e);
            case "player" -> e instanceof Player;
            case "animal" -> e instanceof Animal;
            case "monster" -> e instanceof Enemy;
            case "golem" -> e instanceof AbstractGolem;
            case "villager" -> e instanceof AbstractVillager;
            case "flying" -> e instanceof FlyingMob || e instanceof FlyingAnimal;
            case "ally" -> e != caster && Allies.of(caster, e);
            case "baby" -> e.isBaby();
            case "large" -> e.getBbHeight() >= LARGE_HEIGHT || e.getBbWidth() >= LARGE_WIDTH;
            case "small" -> e.isBaby() || e.getBbHeight() < SMALL_HEIGHT;
            // states
            case "burning" -> e.isOnFire();
            case "frozen" -> e.getTicksFrozen() > 0 || AfflictionService.imprisoned(e);
            case "wet" -> e.isInWaterRainOrBubble();
            case "in_water" -> e.isInWater();
            case "underwater" -> e.isUnderWater();
            case "in_lava" -> e.isInLava();
            case "airborne" -> !e.onGround() && !e.isInWater() && !e.isInLava() && !e.isPassenger() && !e.onClimbable();
            case "sneaking" -> e.isCrouching();
            case "sprinting" -> e.isSprinting();
            case "mounted" -> e.isPassenger();
            case "gliding" -> e.isFallFlying();
            case "blocking" -> e.isBlocking();
            case "full_health" -> e.getHealth() >= e.getMaxHealth();
            case "invisible" -> e.isInvisible();
            case "glowing" -> e.isCurrentlyGlowing();
            case "suited" -> com.jams.relicforge.exo.Exosuits.suited(e); // wearing a deployed Exosuit
            case "in_transit" -> com.jams.relicforge.interstice.Transit.recently(e); // Nether/End step 7: just teleported or came through a gate
            // the target against the caster
            case "behind" -> e != caster && behind(e, caster);
            case "unaware" -> e != caster && !(e instanceof Player) && !(e instanceof Mob m && m.getTarget() == caster);
            case "unlooking" -> e != caster && com.jams.relicforge.bloom.relic.BloomRelicFx.unlooking(e, caster);
            case "heard" -> e != caster && com.jams.relicforge.bloom.relic.BloomRelicFx.heard(e);
            default -> false;
        };
    }

    /** Whether {@code caster} stands behind {@code e}'s back. */
    static boolean behind(LivingEntity e, LivingEntity caster) {
        Vec3 facing = Vec3.directionFromRotation(0, e.yBodyRot);
        Vec3 to = caster.position().subtract(e.position());
        Vec3 flat = new Vec3(to.x, 0, to.z);
        if (flat.lengthSqr() < 1e-4) return false;
        return flat.normalize().dot(facing) < BEHIND_DOT;
    }

    @Nullable
    private static MobEffect effect(String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        return rl == null ? null : ForgeRegistries.MOB_EFFECTS.getValue(rl);
    }

    // --- the world --------------------------------------------------------------------------------

    /** Day 0..12000, dusk to 13000, night to 23000, dawn to 24000 (Minecraft's day clock). */
    static final int DUSK = 12000, NIGHT = 13000, DAWN = 23000;

    /** rf561: fixed-time dimensions that read as night for time words (the Backrooms is never day). */
    static final TagKey<net.minecraft.world.level.dimension.DimensionType> ALWAYS_NIGHT =
            TagKey.create(Registries.DIMENSION_TYPE, new ResourceLocation("relicforge", "always_night"));

    public static Conditions.World world(LivingEntity caster) {
        Level level = caster.level();
        BlockPos feet = caster.blockPosition();
        BlockPos head = BlockPos.containing(caster.getEyePosition());
        return new Conditions.World() {
            public boolean is(String word) {
                boolean clock = !level.dimensionType().hasFixedTime();
                if (!clock && level.dimensionTypeRegistration().is(ALWAYS_NIGHT)) {
                    if (word.equals("night")) return true;
                    if (word.equals("day") || word.equals("dusk") || word.equals("dawn")) return false;
                }
                long t = Math.floorMod(level.getDayTime(), 24000L);
                return switch (word) {
                    case "day" -> clock && t < DUSK;
                    case "dusk" -> clock && t >= DUSK && t < NIGHT;
                    case "night" -> clock && t >= NIGHT && t < DAWN;
                    case "dawn" -> clock && t >= DAWN;
                    case "clear" -> !level.isRaining();
                    case "rain" -> level.isRaining() && precipitation() == Biome.Precipitation.RAIN;
                    case "snow" -> level.isRaining() && precipitation() == Biome.Precipitation.SNOW;
                    case "thunder" -> level.isThundering();
                    // rf254: the moon only counts while it's up (night), not all through that day.
                    case "full_moon" -> clock && t >= NIGHT && t < DAWN && level.getMoonPhase() == 0;
                    case "new_moon" -> clock && t >= NIGHT && t < DAWN && level.getMoonPhase() == 4;
                    case "open_sky" -> level.canSeeSky(head);
                    case "underground" -> level.dimensionType().hasSkyLight() && !level.canSeeSky(head) && feet.getY() < level.getSeaLevel();
                    // Nether/End step 7: in the Plenum within reach of a Main (the plant-bred motif).
                    case "plant" -> com.jams.relicforge.interstice.Transit.nearMain(level, feet);
                    default -> false;
                };
            }

            private Biome.Precipitation precipitation() {
                return level.getBiome(feet).value().getPrecipitationAt(feet);
            }

            public boolean inBiome(String idOrTag) {
                Holder<Biome> biome = level.getBiome(feet);
                if (idOrTag.startsWith("#")) {
                    ResourceLocation tag = ResourceLocation.tryParse(idOrTag.substring(1));
                    return tag != null && biome.is(TagKey.create(Registries.BIOME, tag));
                }
                ResourceLocation id = ResourceLocation.tryParse(idOrTag);
                return id != null && biome.is(id);
            }

            public boolean inDimension(String id) {
                return level.dimension().location().toString().equals(id);
            }

            public double light() {
                return level.getMaxLocalRawBrightness(head);
            }

            public double y() {
                return caster.getY();
            }

            public boolean foesWithin(double radius) {
                return com.jams.relicforge.support.Allies.nearestFoe(caster, radius) != null;
            }

            // Strange side (RM10): strata, deepest on the Off-Plan floors.
            public double depth() {
                if (level.dimension().equals(com.jams.relicforge.secret.OffPlan.level())) {
                    var info = com.jams.relicforge.secret.OffPlan.slotInfo(
                            com.jams.relicforge.core.backrooms.OffPlanLevel.slotOf(feet.getX(), feet.getZ()));
                    return Conditions.OFF_PLAN_DEPTH + (info == null ? 0 : info.depth());
                }
                if (com.jams.relicforge.backrooms.BackroomsLevels.is(level)) return Conditions.BACKROOMS_DEPTH;
                return Conditions.depthOf(caster.getY());
            }

            // Strange side (RM16): the caster and their Crew-mates near.
            public int crewWithin(double radius) {
                if (!(caster instanceof net.minecraft.server.level.ServerPlayer p)) return 1;
                return com.jams.relicforge.party.Crews.near(p, p.position(), radius).size();
            }
        };
    }
}
