package com.jams.relicforge.effect;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.control.DuelRules;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.dimension.DimensionTravel;
import com.jams.relicforge.dimension.ModDimensions;
import com.jams.relicforge.network.VfxPacket;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.portal.PortalInfo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.ITeleporter;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.living.LivingExperienceDropEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

/**
 * Duels (rf97f), server side. The caster and what they hit are taken out of the world into an arena
 * rolled from the relic (core.control.DuelRules), built in the pocket dimension off the realm grid,
 * and fight to the death; the winner is sent back a few seconds after the kill, or both are when
 * time runs out. Whatever the fallen drop turns up back where they were taken from, so nothing is
 * lost in the arena. Leaving any other way (logging out, falling off, a datapack pulling the
 * dimension) forfeits. Nothing here is saved: a restart sends everyone home through the pocket's
 * keeper, which doesn't know these arenas.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class DuelService {
    private DuelService() {}

    /** Arenas sit at negative x (outside the realm grid) and far along z (clear of banishment's limbo). */
    private static final int ARENA_X = -4096, ARENA_Y = 100, ARENA_Z = 8192, ARENA_SPACING = 64, ARENA_SLOTS = 32;

    private record Origin(ResourceKey<Level> dimension, Vec3 pos, float yaw) {}

    private static final class Fighter {
        final UUID id;
        final boolean player;
        final Origin origin;
        /** Dead, or gone some other way: either way there's no one to send back. */
        boolean gone;

        Fighter(LivingEntity e) {
            this.id = e.getUUID();
            this.player = e instanceof ServerPlayer;
            this.origin = new Origin(e.level().dimension(), e.position(), e.getYRot());
        }
    }

    private static final class Duel {
        final int slot;
        final BlockPos center;
        final DuelRules.Arena arena;
        final RelicGenome genome;
        final Fighter caster, target;
        final long until;
        long endAt = -1;

        Duel(int slot, DuelRules.Arena arena, RelicGenome genome, Fighter caster, Fighter target, long until) {
            this.slot = slot;
            this.center = new BlockPos(ARENA_X - slot * ARENA_SPACING, ARENA_Y, ARENA_Z);
            this.arena = arena;
            this.genome = genome;
            this.caster = caster;
            this.target = target;
            this.until = until;
        }

        Fighter other(Fighter f) {
            return f == caster ? target : caster;
        }

        @Nullable
        Fighter of(UUID id) {
            return caster.id.equals(id) ? caster : target.id.equals(id) ? target : null;
        }
    }

    private static final List<Duel> DUELS = new ArrayList<>();

    /** Challenges {@code target}: both go to the arena. False if either can't (a boss, already duelling, out of the world). */
    public static boolean challenge(CastContext ctx, LivingEntity target, int ticks) {
        if (!(ctx.caster() instanceof ServerPlayer caster) || target == caster || !target.isAlive() || target.isSpectator()) return false;
        // rf295: the mod's own bosses too (Department Heads, Hegemons, Sovereigns...), and no player PvP spares.
        if (com.jams.relicforge.cast.EffectPrimitives.boss(target) || target.isPassenger() || target.isVehicle()) return false;
        if (!com.jams.relicforge.support.Allies.pvp(caster, target)) return false;
        if (target.level() != caster.level() || DimensionTravel.ours(caster.level().dimension())) return false;
        if (duelOf(caster.getUUID()) != null || duelOf(target.getUUID()) != null) return false;
        ServerLevel from = caster.serverLevel();
        ServerLevel arenaLevel = from.getServer().getLevel(ModDimensions.POCKET);
        int slot = freeSlot();
        if (arenaLevel == null || slot < 0) return false;
        long now = from.getServer().overworld().getGameTime();
        DuelRules.Arena arena = DuelRules.arena(ctx.genome().elements(), ctx.genome().seed());
        Duel duel = new Duel(slot, arena, ctx.genome(), new Fighter(caster), new Fighter(target), now + Math.max(200, ticks));
        forceChunks(arenaLevel, duel, true);
        build(arenaLevel, duel, false);

        // The ground takes them where they stand.
        Visuals.send(from, VfxPacket.Kind.DUEL_TAKE, duel.genome, caster.position(), Vec3.ZERO, caster.getBbWidth(), caster.getBbHeight());
        Visuals.send(from, VfxPacket.Kind.DUEL_TAKE, duel.genome, target.position(), Vec3.ZERO, target.getBbWidth(), target.getBbHeight());
        from.playSound(null, caster.getX(), caster.getY(), caster.getZ(), SoundEvents.WARDEN_DIG, SoundSource.PLAYERS, 1.0f, 0.8f);
        from.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.WARDEN_DIG, SoundSource.PLAYERS, 1.0f, 0.8f);

        double[] cs = arena.start(true), ts = arena.start(false);
        Vec3 cAt = Vec3.atBottomCenterOf(duel.center).add(cs[0], 0, cs[1]);
        Vec3 tAt = Vec3.atBottomCenterOf(duel.center).add(ts[0], 0, ts[1]);
        if (!DimensionTravel.send(caster, ModDimensions.POCKET, cAt, facing(cAt, tAt))) {
            teardown(arenaLevel, duel);
            return false;
        }
        boolean moved = target instanceof ServerPlayer tp ? DimensionTravel.send(tp, ModDimensions.POCKET, tAt, facing(tAt, cAt))
                : move(target, arenaLevel, tAt, facing(tAt, cAt)) != null;
        if (!moved) {
            sendBack(from.getServer(), duel, duel.caster);
            teardown(arenaLevel, duel);
            return false;
        }
        DUELS.add(duel);
        // Once they're there, the walls rise round them a course at a time.
        RelicScheduler.later(DuelRules.SETTLE_TICKS, () -> {
            if (DUELS.contains(duel)) Visuals.send(arenaLevel, VfxPacket.Kind.DUEL_ARENA, duel.genome, Vec3.atBottomCenterOf(duel.center),
                    Vec3.ZERO, arena.radius(), -1);
            for (int y = 0; y <= DuelRules.WALL_HEIGHT; y++) {
                final int course = y;
                RelicScheduler.later(course * DuelRules.COURSE_TICKS + 1, () -> {
                    if (!DUELS.contains(duel)) return;
                    buildCourse(arenaLevel, duel, course);
                    Visuals.send(arenaLevel, VfxPacket.Kind.DUEL_ARENA, duel.genome, Vec3.atBottomCenterOf(duel.center), Vec3.ZERO,
                            arena.radius(), course);
                    arenaLevel.playSound(null, duel.center.getX(), duel.center.getY(), duel.center.getZ(), SoundEvents.DEEPSLATE_BRICKS_PLACE,
                            SoundSource.PLAYERS, 1.4f, 0.5f + course * 0.06f);
                });
            }
        });
        return true;
    }

    /** Is this creature in a duel? (Other systems leave duellists alone where that matters.) */
    public static boolean duelling(Entity e) {
        return duelOf(e.getUUID()) != null;
    }

    /**
     * Ends {@code fighter}'s duel in a second with nobody fallen (Release's spirit trials, 2026-10-19: the spirit spares a
     * beaten challenger): whoever is still standing is sent back. False if they aren't in a duel that's still on.
     */
    public static boolean yieldFight(LivingEntity fighter) {
        Duel d = duelOf(fighter.getUUID());
        if (d == null || d.endAt >= 0 || fighter.getServer() == null) return false;
        d.endAt = fighter.getServer().overworld().getGameTime() + 20;
        return true;
    }

    @Nullable
    private static Duel duelOf(UUID id) {
        for (Duel d : DUELS) if (d.of(id) != null) return d;
        return null;
    }

    // --- the fight --------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || DUELS.isEmpty()) return;
        MinecraftServer server = event.getServer();
        ServerLevel arenaLevel = server.getLevel(ModDimensions.POCKET);
        long now = server.overworld().getGameTime();
        for (Iterator<Duel> it = DUELS.iterator(); it.hasNext(); ) {
            Duel d = it.next();
            if (d.endAt < 0) {
                // Anyone no longer in the arena (fell off, pulled out some other way) has left the fight: the other wins.
                for (Fighter f : new Fighter[]{d.caster, d.target}) {
                    if (d.endAt < 0 && !f.gone && !present(server, arenaLevel, d, f)) {
                        f.gone = true;
                        d.endAt = now + 20;
                    }
                }
                if (d.endAt < 0 && now >= d.until) {
                    d.endAt = now;
                    say(server, d, Component.translatable("message.relicforge.duel_time").withStyle(ChatFormatting.GRAY));
                } else if (d.endAt < 0 && now % 20 == 0) {
                    say(server, d, Component.translatable("message.relicforge.duel_clock", DuelRules.secondsLeft(now, d.until))
                            .withStyle(ChatFormatting.GOLD));
                    if (arenaLevel != null) aim(arenaLevel, d);
                }
            }
            if (d.endAt >= 0 && now >= d.endAt) {
                it.remove();
                finish(server, arenaLevel, d);
            }
        }
    }

    /** A creature in the arena keeps its mind on the fight. */
    private static void aim(ServerLevel arenaLevel, Duel d) {
        for (Fighter f : new Fighter[]{d.caster, d.target}) {
            if (f.player || !(arenaLevel.getEntity(f.id) instanceof Mob mob)) continue;
            Entity foe = arenaLevel.getEntity(d.other(f).id);
            if (foe instanceof LivingEntity living && living.isAlive()) mob.setTarget(living);
        }
    }

    private static boolean present(MinecraftServer server, @Nullable ServerLevel arenaLevel, Duel d, Fighter f) {
        if (arenaLevel == null) return false;
        Entity e = f.player ? server.getPlayerList().getPlayer(f.id) : arenaLevel.getEntity(f.id);
        if (e == null || e.isRemoved() || e.level() != arenaLevel) return false;
        Vec3 c = Vec3.atBottomCenterOf(d.center);
        return Math.abs(e.getX() - c.x) < d.arena.radius() + 3 && Math.abs(e.getZ() - c.z) < d.arena.radius() + 3
                && e.getY() > c.y - 6;
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        Duel d = duelOf(event.getEntity().getUUID());
        if (d == null || d.endAt >= 0) return;
        d.of(event.getEntity().getUUID()).gone = true;
        MinecraftServer server = event.getEntity().level().getServer();
        d.endAt = server.overworld().getGameTime() + DuelRules.AFTERMATH_TICKS;
        say(server, d, Component.translatable("message.relicforge.duel_fallen", event.getEntity().getDisplayName())
                .withStyle(ChatFormatting.GOLD));
    }

    /** What the fallen drop goes back to where they were taken from, so it's never lost in an arena about to be torn down. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDrops(LivingDropsEvent event) {
        Duel d = duelOf(event.getEntity().getUUID());
        if (d == null || event.isCanceled()) return;
        Fighter f = d.of(event.getEntity().getUUID());
        ServerLevel home = event.getEntity().level().getServer().getLevel(f.origin.dimension());
        if (home == null) return;
        for (ItemEntity drop : event.getDrops()) {
            ItemEntity there = new ItemEntity(home, f.origin.pos().x, f.origin.pos().y + 0.5, f.origin.pos().z, drop.getItem().copy());
            there.setDefaultPickUpDelay();
            home.addFreshEntity(there);
        }
        event.getDrops().clear();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onExperience(LivingExperienceDropEvent event) {
        Duel d = duelOf(event.getEntity().getUUID());
        if (d == null || event.isCanceled() || event.getDroppedExperience() <= 0) return;
        Fighter f = d.of(event.getEntity().getUUID());
        ServerLevel home = event.getEntity().level().getServer().getLevel(f.origin.dimension());
        if (home == null) return;
        ExperienceOrb.award(home, f.origin.pos(), event.getDroppedExperience());
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        Duel d = duelOf(event.getEntity().getUUID());
        // Gone mid-fight: the other wins. On their next login the pocket's keeper finds them outside
        // any realm and sends them home to their saved return point (where the duel took them from).
        if (d != null && d.endAt < 0) {
            d.of(event.getEntity().getUUID()).gone = true;
            d.endAt = event.getEntity().level().getServer().overworld().getGameTime() + 20;
        } else if (d != null) {
            d.of(event.getEntity().getUUID()).gone = true;
        }
    }

    /**
     * rf295: a crash skips {@link #onServerStopping}, and the arenas' forced chunks were saved with the world, so they
     * stayed loaded forever. No duel survives a restart, so on start every forced chunk in the arena strip is let go.
     */
    @SubscribeEvent
    public static void onServerStarted(net.minecraftforge.event.server.ServerStartedEvent event) {
        ServerLevel arenaLevel = event.getServer().getLevel(ModDimensions.POCKET);
        if (arenaLevel == null) return;
        int margin = ARENA_SPACING;
        int minX = (ARENA_X - ARENA_SLOTS * ARENA_SPACING - margin) >> 4, maxX = (ARENA_X + margin) >> 4;
        int minZ = (ARENA_Z - margin) >> 4, maxZ = (ARENA_Z + margin) >> 4;
        for (long packed : arenaLevel.getForcedChunks().toLongArray()) {
            int cx = net.minecraft.world.level.ChunkPos.getX(packed), cz = net.minecraft.world.level.ChunkPos.getZ(packed);
            if (cx >= minX && cx <= maxX && cz >= minZ && cz <= maxZ) arenaLevel.setChunkForced(cx, cz, false);
        }
    }

    /** Anything still in an arena when the server stops goes home first. */
    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        ServerLevel arenaLevel = event.getServer().getLevel(ModDimensions.POCKET);
        for (Duel d : DUELS) finish(event.getServer(), arenaLevel, d);
        DUELS.clear();
    }

    // --- ending -----------------------------------------------------------------------------------

    private static void finish(MinecraftServer server, @Nullable ServerLevel arenaLevel, Duel d) {
        for (Fighter f : new Fighter[]{d.caster, d.target}) if (!f.gone) sendBack(server, d, f);
        if (arenaLevel != null) {
            teardown(arenaLevel, d);
            forceChunks(arenaLevel, d, false);
        }
    }

    /** Back where they were taken from, the ground giving them up. */
    private static void sendBack(MinecraftServer server, Duel d, Fighter f) {
        ServerLevel home = server.getLevel(f.origin.dimension());
        ServerLevel arenaLevel = server.getLevel(ModDimensions.POCKET);
        if (home == null) return;
        Vec3 at = f.origin.pos();
        float width = 0.6f, height = 1.8f;
        if (f.player) {
            ServerPlayer p = server.getPlayerList().getPlayer(f.id);
            if (p == null || p.level() != arenaLevel) return;
            p.stopRiding();
            p.fallDistance = 0;
            p.teleportTo(home, at.x, at.y, at.z, f.origin.yaw(), p.getXRot());
            DimensionTravel.clearReturn(p);
            width = p.getBbWidth();
            height = p.getBbHeight();
        } else {
            Entity e = arenaLevel == null ? null : arenaLevel.getEntity(f.id);
            if (e == null || !e.isAlive()) return;
            if (e instanceof Mob mob) mob.setTarget(null);
            Entity back = move(e, home, at, f.origin.yaw());
            if (back == null) return;
            width = back.getBbWidth();
            height = back.getBbHeight();
        }
        Visuals.send(home, VfxPacket.Kind.DUEL_RETURN, d.genome, at, Vec3.ZERO, width, height);
        home.playSound(null, at.x, at.y, at.z, SoundEvents.ROOTED_DIRT_BREAK, SoundSource.PLAYERS, 1.2f, 0.6f);
    }

    private static void say(MinecraftServer server, Duel d, Component message) {
        for (Fighter f : new Fighter[]{d.caster, d.target}) {
            if (!f.player) continue;
            ServerPlayer p = server.getPlayerList().getPlayer(f.id);
            if (p != null) p.displayClientMessage(message, true);
        }
    }

    // --- the arena --------------------------------------------------------------------------------

    /** Lays the floor (and with {@code all}, everything). The walls and pillars rise course by course after. */
    private static void build(ServerLevel level, Duel d, boolean all) {
        int r = d.arena.reach();
        for (int dy = -DuelRules.FLOOR_DEPTH; dy < (all ? DuelRules.TOP + 1 : 0); dy++) layer(level, d, dy, r);
    }

    private static void buildCourse(ServerLevel level, Duel d, int course) {
        layer(level, d, course, d.arena.reach());
        // The pillars and the stands are taller than a course on the last one: finish them with it.
        if (course == DuelRules.WALL_HEIGHT) for (int dy = course + 1; dy <= DuelRules.TOP; dy++) layer(level, d, dy, d.arena.reach());
    }

    private static void layer(ServerLevel level, Duel d, int dy, int r) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                DuelRules.Part part = d.arena.part(dx, dy, dz);
                if (part == DuelRules.Part.AIR) continue;
                p.set(d.center.getX() + dx, d.center.getY() + dy, d.center.getZ() + dz);
                level.setBlock(p, state(d.arena.theme().block(part)), Block.UPDATE_CLIENTS);
            }
        }
    }

    private static BlockState state(String id) {
        ResourceLocation key = ResourceLocation.tryParse(id);
        Block block = key == null ? null : BuiltInRegistries.BLOCK.get(key);
        return block == null ? Blocks.STONE.defaultBlockState() : block.defaultBlockState();
    }

    /** Takes the arena down again: every block of it, and anything left lying in it. */
    private static void teardown(ServerLevel level, Duel d) {
        int r = d.arena.reach();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dy = -DuelRules.FLOOR_DEPTH; dy <= Math.max(DuelRules.TOP, DuelRules.WALL_HEIGHT + 4); dy++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    p.set(d.center.getX() + dx, d.center.getY() + dy, d.center.getZ() + dz);
                    if (!level.getBlockState(p).isAir()) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
        }
        AABB box = new AABB(d.center).inflate(r + 2, 12, r + 2);
        for (Entity e : level.getEntities((Entity) null, box, e -> !(e instanceof net.minecraft.world.entity.player.Player))) e.discard();
    }

    private static void forceChunks(ServerLevel level, Duel d, boolean force) {
        int r = d.arena.reach() + 1;
        for (int cx = (d.center.getX() - r) >> 4; cx <= (d.center.getX() + r) >> 4; cx++) {
            for (int cz = (d.center.getZ() - r) >> 4; cz <= (d.center.getZ() + r) >> 4; cz++) level.setChunkForced(cx, cz, force);
        }
    }

    private static int freeSlot() {
        for (int s = 0; s < ARENA_SLOTS; s++) {
            final int slot = s;
            if (DUELS.stream().noneMatch(d -> d.slot == slot)) return s;
        }
        return -1;
    }

    private static float facing(Vec3 from, Vec3 to) {
        return (float) (Math.toDegrees(Math.atan2(to.z - from.z, to.x - from.x)) - 90);
    }

    @Nullable
    private static Entity move(Entity entity, ServerLevel to, Vec3 at, float yaw) {
        return entity.changeDimension(to, new ITeleporter() {
            @Override
            public Entity placeEntity(Entity e, ServerLevel current, ServerLevel dest, float y, Function<Boolean, Entity> reposition) {
                return reposition.apply(false);
            }

            @Override
            public PortalInfo getPortalInfo(Entity e, ServerLevel dest, Function<ServerLevel, PortalInfo> defaultPortalInfo) {
                return new PortalInfo(at, Vec3.ZERO, yaw, e.getXRot());
            }

            @Override
            public boolean playTeleportSound(ServerPlayer player, ServerLevel source, ServerLevel dest) {
                return false;
            }
        });
    }
}
