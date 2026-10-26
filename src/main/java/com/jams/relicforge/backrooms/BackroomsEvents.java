package com.jams.relicforge.backrooms;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.backrooms.Epochs;
import com.jams.relicforge.core.backrooms.Overtime;
import com.jams.relicforge.core.backrooms.LevelPlan;
import com.jams.relicforge.core.backrooms.Piece;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;

/** The ways in, the folds, and what lives there. Server side. */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class BackroomsEvents {
    private BackroomsEvents() {}

    /**
     * Facsimiles kept near each player in there: a stalker or two, three in the dark, and more the longer they stay
     * (rf473, core.backrooms.Overtime). The spawner looks once a second; each player is topped up on their shift's beat.
     */
    static final int SPAWN_EVERY = 200, LOOK_EVERY = 20;
    /** Exhaustion a tick from the boiler rooms' heat (a hunger point every forty seconds or so). */
    static final float HEAT = 0.005f;

    /** Suffocating in a wall or falling into the void: now and then, you noclip out of reality instead. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onHurt(LivingHurtEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isCreative() || player.isSpectator()) return;
        var source = event.getSource();
        if (Backrooms.inside(player.level())) {
            // Falling out of the bottom of a level (or a fold): now and then you come to on a Strand instead (NE14).
            if (source.is(DamageTypes.FELL_OUT_OF_WORLD) && com.jams.relicforge.interstice.Lost.roll(player, com.jams.relicforge.interstice.Lost.BACKROOMS_FALL)) {
                event.setCanceled(true);
                return;
            }
            // In here, a wall you're stuck in can let you through into the next level instead (rf150).
            if (source.is(DamageTypes.IN_WALL) && player.getRandom().nextDouble() < Backrooms.noclip()
                    && BackroomsPassages.noclip(player)) event.setCanceled(true);
            return;
        }
        if (!Backrooms.accidents()) return;
        // Drowning deep in the ocean, now and then you come to somewhere else, still under water (Abyss step 3, Q98A).
        if (source.is(DamageTypes.DROWN) && player.getHealth() - event.getAmount() <= 4 && Backrooms.drownsIntoAbyss(player)
                && player.getRandom().nextDouble() < Backrooms.noclip() * Backrooms.DROWN_SHARE) {
            if (Backrooms.drop(player, Backrooms.Cause.NOCLIP, BackroomsLevels.ABYSS)) {
                player.setAirSupply(player.getMaxAirSupply());
                event.setCanceled(true);
            }
            return;
        }
        double chance = source.is(DamageTypes.IN_WALL) ? Backrooms.noclip()
                : source.is(DamageTypes.FELL_OUT_OF_WORLD) ? Backrooms.voidChance() : 0;
        if (chance <= 0 || player.getRandom().nextDouble() >= chance) return;
        Backrooms.Cause cause = source.is(DamageTypes.IN_WALL) ? Backrooms.Cause.NOCLIP : Backrooms.Cause.VOID;
        // The void: a share of those falls land on a Strand in the Interstice instead (NE14). Not from the End's own void.
        if (cause == Backrooms.Cause.VOID && player.level().dimension() != net.minecraft.world.level.Level.END
                && com.jams.relicforge.interstice.Lost.roll(player, com.jams.relicforge.interstice.Lost.VOID_SHARE)) {
            event.setCanceled(true);
            return;
        }
        // Nether step 2 (NE6): stuck in the Nether's bedrock ceiling, you come through into the Boiler Rooms, the plant's
        // front of house. Only inside the ceiling: walking on the roof is untouched.
        if (cause == Backrooms.Cause.NOCLIP && inNetherCeiling(player)) {
            if (Backrooms.drop(player, cause, BackroomsLevels.BOILER_ROOMS)) event.setCanceled(true);
            return;
        }
        if (Backrooms.drop(player, cause)) event.setCanceled(true);
    }

    /** Whether a player's head is in the Nether's bedrock ceiling. */
    static boolean inNetherCeiling(ServerPlayer player) {
        if (player.level().dimension() != net.minecraft.world.level.Level.NETHER || !com.jams.relicforge.config.ServerConfig.netherCeilingNoclip()) return false;
        net.minecraft.core.BlockPos eye = net.minecraft.core.BlockPos.containing(player.getEyePosition());
        return eye.getY() >= 118 && eye.getY() < 128 && player.level().getBlockState(eye).is(net.minecraft.world.level.block.Blocks.BEDROCK);
    }

    /** Killed by a Facsimile: sometimes, instead, it drags you through the wall into its home. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || Backrooms.inside(player.level())) return;
        if (!(event.getSource().getEntity() instanceof Facsimile f) || f.isThrall()) return;
        if (event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        if (!Backrooms.accidents() || player.getRandom().nextDouble() >= Backrooms.dragOnKill()) return;
        player.setHealth(Math.max(2, player.getMaxHealth() * 0.3f));
        player.clearFire();
        if (Backrooms.drop(player, Backrooms.Cause.DRAGGED, Backrooms.homeOf(f))) event.setCanceled(true);
        else player.setHealth(0);
    }

    /** Overtime and the boiler rooms' heat; folds are in {@link #movePlayers}. */
    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) return;
        if (!Backrooms.inside(player.level()) || player.isSpectator()) return;
        OvertimeClock.tick(player); // rf473
        // The boiler rooms' heat wears on you: hunger drains about twice as fast down there (rf150).
        if (player.level().dimension().equals(BackroomsLevels.BOILER_ROOMS.key()) && !player.isCreative()) player.causeFoodExhaustion(HEAT);
    }

    /**
     * rf500: folds and strandings move players from the level's tick, never from the player's own. The player's tick
     * runs inside its connection's tick, which puts the player back where that tick began as soon as it ends; a fold
     * moved from there left the server still standing in the trigger, so it fired again every tick until the client
     * answered, and each relative packet shifted the client once more: off down the endless hall, or a storey at a
     * time out through the Penrose stair's floor into the void.
     */
    private static void movePlayers(ServerLevel level, LevelPlan layout, Epochs epochs) {
        for (ServerPlayer player : level.players()) {
            if (player.isSpectator()) continue;
            movePlayer(player, layout, epochs);
        }
    }

    private static void movePlayer(ServerPlayer player, LevelPlan layout, Epochs epochs) {
        // rf318: out on top of a level's ceiling (a chorus fruit, a pearl, a blink, ground drawn before the tops were
        // sealed): back down somewhere in the level. Creative players may fly where they like.
        if (player.tickCount % 10 == 0 && !player.isCreative() && BackroomsLevels.stranded(layout, player)) {
            BackroomsLevels.Def d = BackroomsLevels.of(player.level());
            Vec3 to = BackroomsLevels.arrival(d, layout, player);
            if (player.isPassenger()) player.stopRiding();
            player.fallDistance = 0;
            player.teleportTo(to.x, to.y, to.z);
            player.setDeltaMovement(Vec3.ZERO);
            player.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.DARKNESS, 40, 0, false, false));
            return;
        }
        Piece.Fold f = layout.foldAt(player.getX(), player.getY(), player.getZ(), epochs);
        if (f == null) return;
        // The Abyss's loop takes a rider round with their mount (AbyssEvents moves the vehicle); nobody is thrown off.
        if (player.isPassenger() && layout instanceof com.jams.relicforge.core.backrooms.AbyssLevel) return;
        if (player.isPassenger()) player.stopRiding();
        // The server side of teleport() takes absolute coordinates (the flags only shape the packet, which the
        // client then applies as a shift of wherever it is now, keeping its speed and view): so add the shift here.
        player.connection.teleport(player.getX() + f.dx(), player.getY() + f.dy(), player.getZ() + f.dz(),
                player.getYRot(), player.getXRot(), EnumSet.allOf(RelativeMovement.class));
        // rf373: round the Abyss's loop and back past where you started.
        if (f.dy() != 0 && layout instanceof com.jams.relicforge.core.backrooms.AbyssLevel) award(player, "main/recirculated", "loop");
    }

    /** Grants an advancement criterion fired from code (a minecraft:impossible one), if the advancement is loaded. */
    static void award(ServerPlayer player, String advancement, String criterion) {
        net.minecraft.advancements.Advancement a = player.server.getAdvancements()
                .getAdvancement(new net.minecraft.resources.ResourceLocation(com.jams.relicforge.RelicForge.MODID, advancement));
        if (a != null) player.getAdvancements().award(a, criterion);
    }

    /** Into the Abyss by any way (a drain, a drowning, a Facsimile's drag): you come to with a full breath. */
    @SubscribeEvent
    public static void onChangedDimension(net.minecraftforge.event.entity.player.PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getTo().equals(BackroomsLevels.ABYSS.key()) && event.getEntity() instanceof ServerPlayer player)
            player.setAirSupply(player.getMaxAirSupply());
    }

    /** No portals out of here: the only ways out are the doors (and dying). */
    @SubscribeEvent
    public static void onPortal(BlockEvent.PortalSpawnEvent event) {
        if (event.getLevel() instanceof ServerLevel level && Backrooms.inside(level)) event.setCanceled(true);
    }

    /**
     * Folds: step into one and you're moved, momentum and view kept, with nothing in sight changing. And what lives
     * here: a Facsimile or two out of sight of each player, more where the lights are dead.
     */
    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level) || !Backrooms.inside(level)) return;
        LevelPlan layout = BackroomsLevels.plan(level);
        if (layout == null) return;
        Epochs epochs = epochs(level);
        movePlayers(level, layout, epochs);
        carry(level, layout, epochs);
        if (level.getGameTime() % LOOK_EVERY != 0 || level.getDifficulty() == Difficulty.PEACEFUL) return;
        // Nothing walks the Abyss: what lives there swims (Abyss step 3).
        if (layout instanceof com.jams.relicforge.core.backrooms.AbyssLevel) {
            AbyssSpawns.tick(level);
            return;
        }
        for (ServerPlayer player : level.players()) {
            if (player.isSpectator()) continue;
            int shift = OvertimeClock.shift(player);
            if (level.getGameTime() % Overtime.spawnEvery(shift) != 0) continue;
            // Dark where the lights have died: more of them.
            boolean dark = level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, player.blockPosition()) < 5;
            int near = level.getEntitiesOfClass(Facsimile.class, new AABB(player.blockPosition()).inflate(48, 12, 48)).size();
            if (near >= Overtime.near(shift, dark)) continue;
            spawnNear(level, player, shift);
        }
    }

    static Epochs epochs(net.minecraft.world.level.Level level) {
        BackroomsLevels.Def d = BackroomsLevels.of(level);
        return d == null ? Epochs.NONE : BackroomsLevels.epochs(d.id());
    }

    /**
     * Folds take whatever else steps into them too: the Facsimile on your heels follows you round the
     * Penrose stair, a thrown item or an arrow carries on. Only near players (nothing else is ticking).
     */
    private static void carry(ServerLevel level, LevelPlan layout, Epochs epochs) {
        if (!layout.hasFolds() || level.players().isEmpty()) return;
        Set<Entity> seen = new HashSet<>();
        for (ServerPlayer player : level.players()) {
            AABB near = player.getBoundingBox().inflate(48, 16, 48);
            for (Entity e : level.getEntities((Entity) null, near, e -> !(e instanceof Player) && !e.isPassenger() && !e.isVehicle() && e.isAlive())) {
                if (!seen.add(e)) continue;
                Piece.Fold f = layout.foldAt(e.getX(), e.getY(), e.getZ(), epochs);
                if (f == null) continue;
                e.teleportTo(e.getX() + f.dx(), e.getY() + f.dy(), e.getZ() + f.dz());
                if (e instanceof Mob mob) mob.getNavigation().stop(); // its path was laid on the other side
            }
        }
    }

    /**
     * A Facsimile on open floor about the player's height, 18 to 36 blocks off (closer on a late shift) and out of sight,
     * made for the player's shift (rf473): late on, sometimes with another at its side, wearing the player's face, or
     * something much worse.
     */
    private static void spawnNear(ServerLevel level, ServerPlayer player, int shift) {
        var random = level.getRandom();
        double min = Overtime.spawnMin(shift), span = Overtime.spawnMax(shift) - min;
        for (int attempt = 0; attempt < 12; attempt++) {
            double angle = random.nextDouble() * Math.PI * 2, dist = min + random.nextDouble() * span;
            int x = player.getBlockX() + (int) Math.round(Math.cos(angle) * dist);
            int z = player.getBlockZ() + (int) Math.round(Math.sin(angle) * dist);
            if (!level.isLoaded(new BlockPos(x, player.getBlockY(), z))) continue;
            BlockPos pos = BackroomsShifts.feet(level, x, player.getBlockY(), z);
            // Audit C: the Pool Rooms' lie on the bottom of still water (FloorHunts.LURK); nobody else spawns in it.
            boolean wet = pos != null && !level.getBlockState(pos).getFluidState().isEmpty();
            if (pos == null || wet && !pool(level)) continue;
            int y = pos.getY();
            // Out of sight.
            Vec3 at = new Vec3(x + 0.5, y + 1.2, z + 0.5);
            if (level.clip(new ClipContext(player.getEyePosition(), at, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player)).getType()
                    == HitResult.Type.MISS) continue;
            Facsimile f = one(level, player, shift, x + 0.5, y, z + 0.5, pos);
            if (f == null) continue;
            if (wet) f.addTag(FloorHunts.LURK);
            // Night shift on: they hunt in pairs (O1A); Lights out: now and then it's a Mutant come for them instead (O6A).
            if (random.nextDouble() < Overtime.pairChance(shift)) one(level, player, shift, x + 0.5 + random.nextDouble() - 0.5, y,
                    z + 0.5 + random.nextDouble() - 0.5, pos);
            if (random.nextDouble() < Overtime.mutantChance(shift)) f.turnMutant();
            return;
        }
    }

    /** Moves {@code f} up from the floor at {@code pos} until its head is under the ceiling (at most 8 blocks); false if there's none. */
    private static boolean underCeiling(ServerLevel level, Facsimile f, BlockPos pos) {
        for (int dy = 2; dy <= 8; dy++) {
            BlockPos c = pos.above(dy);
            if (level.getBlockState(c).getCollisionShape(level, c).isEmpty()) continue;
            double top = c.getY() + level.getBlockState(c).getCollisionShape(level, c).min(net.minecraft.core.Direction.Axis.Y);
            double y = top - f.getBbHeight() - 0.01;
            if (y < pos.getY() + 0.5) return false;   // too low a ceiling to be worth it
            double was = f.getY();
            f.moveTo(f.getX(), y, f.getZ(), f.getYRot(), 0);
            if (level.noCollision(f)) return true;
            f.moveTo(f.getX(), was, f.getZ(), f.getYRot(), 0);
            return false;
        }
        return false;
    }

    /** The chance a Facsimile made on a floor wears one of its fixtures (audit C). */
    static final double FLOOR_FIXTURE = 0.7;
    /** Audit C: the share of the Lobby's that come as mimics, and of the Hotel's and Boiler Rooms' that wait. */
    static final double LOBBY_MIMIC = 0.3, WAITS = 0.5;

    private static boolean pool(ServerLevel level) {
        BackroomsLevels.Def d = BackroomsLevels.of(level);
        return d != null && "pool_rooms".equals(d.id());
    }

    /** One Facsimile made for {@code player}'s shift at a spot; null (and gone) if it doesn't fit there. */
    @javax.annotation.Nullable
    private static Facsimile one(ServerLevel level, ServerPlayer player, int shift, double x, double y, double z, BlockPos pos) {
        BackroomsLevels.Def def = BackroomsLevels.of(level);
        String floor = def == null ? "" : def.id();
        // Audit C: in the Lobby some come as mimics, sat as a door, a stretch of wall, a pillar or a chair.
        boolean mimic = "lobby".equals(floor) && level.getRandom().nextDouble() < LOBBY_MIMIC;
        Facsimile f = (mimic ? ModEntities.MIMIC_FACSIMILE.get() : ModEntities.FACSIMILE.get()).create(level);
        if (f == null) return null;
        f.moveTo(x, y, z, level.getRandom().nextFloat() * 360, 0);
        OvertimeClock.prepare(f, player, shift);
        f.finalizeSpawn(level, level.getCurrentDifficultyAt(pos), MobSpawnType.NATURAL, null, null);
        if (level.getRandom().nextDouble() < Overtime.faceChance(shift)) f.wearFace(player);
        // Audit C: most wear a piece of their floor, and each floor's hunt its own way (FloorHunts).
        if (!mimic && level.getRandom().nextDouble() < FLOOR_FIXTURE) f.wearFloorFixture(floor, level.getRandom().nextLong());
        if ("mall".equals(floor)) f.addQuirk("unseen");
        if (("hotel".equals(floor) || "boiler_rooms".equals(floor)) && level.getRandom().nextDouble() < WAITS) f.addTag(FloorHunts.WAIT);
        if (!level.noCollision(f)) {
            f.discard();
            return null;
        }
        // Night shift on: now and then one is up on the ceiling instead, waiting for its prey to walk under (audit B).
        boolean up = level.getRandom().nextDouble() < Overtime.ceilingChance(shift) && underCeiling(level, f, pos);
        level.addFreshEntityWithPassengers(f);
        if (up && !f.hangFromCeiling()) f.moveTo(x, y, z, f.getYRot(), 0);
        return f;
    }
}
