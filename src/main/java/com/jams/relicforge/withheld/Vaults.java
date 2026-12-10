package com.jams.relicforge.withheld;

import com.jams.relicforge.core.secret.ActRules;
import com.jams.relicforge.core.secret.FactKind;
import com.jams.relicforge.core.secret.SealRules;
import com.jams.relicforge.core.secret.SecretWeb;
import com.jams.relicforge.core.withheld.Suite;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.secret.WorldSecrets;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * The Vaults in the world (Withheld Index, design "The Vaults"). Each built suite has a {@link Builder} that puts its
 * Vault up where its seal's way Fact says: a bearing and a distance from its dimension's anchor (the overworld's spawn;
 * the middle of the Plenum, the Interstice, the Abyss). It goes up the first time that spot's chunk is loaded, and is
 * remembered for the roll. Its door is the seal's site; past it stand the guardian (back each in-game week, Q10 B) and
 * the Index Cabinet.
 */
@Mod.EventBusSubscriber(modid = com.jams.relicforge.RelicForge.MODID)
public final class Vaults {
    private Vaults() {}

    /** Ticks between passes that put up Vaults and wake guardians. */
    static final int EVERY = 100;
    /** Blocks from a Vault's door that count as inside it (its cabinet, its guardian). */
    public static final int REACH = 40;
    /** Blocks from the door at which a player wakes a guardian that's back. */
    static final int WAKE = 20;
    /** The persistent tag on a guardian: the suite it guards. */
    public static final String GUARDIAN = "relicforge_vault_guardian";

    /** How a suite's Vault is put up and guarded. */
    public interface Builder {
        /**
         * Builds the Vault round {@code at} (the spot the way Fact names, at no height in particular) and returns where
         * its door's lower block stands, or null if it couldn't be built here yet.
         */
        @Nullable
        BlockPos build(ServerLevel level, BlockPos at, Suite suite);

        /** Its guardian, spawned in the Vault whose door is at {@code door} (null for none). */
        @Nullable
        Entity guardian(ServerLevel level, BlockPos door, Suite suite);

        /** Its tells, every {@link #TELL_EVERY} ticks while a player is within {@link #TELL_REACH} of its door. */
        default void tell(ServerLevel level, BlockPos door, Suite suite) {}

        /** The level it's built in (by default its suite's home). */
        @Nullable
        default ServerLevel level(MinecraftServer server, Suite suite) {
            return home(server, suite);
        }

        /** Where it's built (by default where its way Fact points), or null for not yet. */
        @Nullable
        default BlockPos site(MinecraftServer server, Suite suite) {
            return spot(server, suite);
        }

        /** Whether it can be built at {@code at} now (by default: once that chunk is loaded). */
        default boolean ready(ServerLevel level, BlockPos at) {
            return level.hasChunkAt(at);
        }

        /**
         * The box a Vault built with its door at {@code door} stands in, to be recorded and claimed (VaultRecords), or
         * null for a Vault that isn't (one that moves, or lives in ground drawn afresh for every visit).
         */
        @Nullable
        default com.jams.relicforge.core.withheld.Reserves.Box box(BlockPos door) {
            return null;
        }

        /** Whether {@code lower} is another door of this Vault's (an entry somewhere else), besides the one it was built round. */
        default boolean entry(Level level, BlockPos lower) {
            return false;
        }

        /**
         * Which build of its entrance this builder puts up (0 the first). A Vault standing in a world from an older build
         * is taken down ({@link #takeDown}) and put up again the next time its ground is loaded (the 2026-12-10 entrance
         * rework).
         */
        default int shape() {
            return 0;
        }

        /** Takes down what an older build of this Vault put up round {@code door} (its old door), before it's built anew. */
        default void takeDown(ServerLevel level, BlockPos door, int shape) {}

        /** An open door of this Vault used by {@code p}: true if the Vault took them somewhere (else the door swings). */
        default boolean through(ServerPlayer p, BlockPos lower, Suite suite) {
            return false;
        }
    }

    /** Ticks between a Vault's tells, and how near a player must be for them. */
    static final int TELL_EVERY = 20;
    public static final int TELL_REACH = 96;

    private static final Map<Suite, Builder> BUILDERS = new EnumMap<>(Suite.class);

    /** A suite's Vault builder (its guardian, its tells), or null. */
    @Nullable
    public static Builder builder(Suite s) {
        return BUILDERS.get(s);
    }

    // After BUILDERS: static initialisers run in order, and register() needs the map.
    static {
        register(Suite.RIGGING, new com.jams.relicforge.withheld.rigging.DomeFooting());
        register(Suite.CONFISCATION, com.jams.relicforge.withheld.confiscation.Renovation.INSTANCE);
        register(Suite.PIPEWORK, new com.jams.relicforge.withheld.pipework.BlindMain());
        register(Suite.CRADLE, new com.jams.relicforge.withheld.cradle.UnwovenKnot());
        register(Suite.BALLAST, new com.jams.relicforge.withheld.ballast.Bathysphere());
        register(Suite.ABLATIVE, com.jams.relicforge.withheld.ablative.DecommissionedLine.INSTANCE);
        register(Suite.REFILING, new com.jams.relicforge.withheld.refiling.CellZero());
        register(Suite.EXTRUDE, com.jams.relicforge.withheld.extrude.UnfiledDrawer.INSTANCE);
    }

    /**
     * Marks Vault blocks as built, so a Backrooms level's shuffles (backrooms.BackroomsShuffle) leave their regions
     * standing, the way a player's build pins its region.
     */
    public static void pin(ServerLevel level, BlockPos... at) {
        var placed = com.jams.relicforge.realm.PlacedBlocks.get(level);
        for (BlockPos p : at) placed.mark(p);
    }

    /** Lifts a {@link #pin}. */
    public static void unpin(ServerLevel level, BlockPos at) {
        com.jams.relicforge.realm.PlacedBlocks.get(level).unmark(at);
    }

    /** Registers a suite's builder (each Vault's own class does, on load). */
    public static void register(Suite s, Builder b) {
        BUILDERS.put(s, b);
    }

    /** The level a suite's Vault stands in, or null. */
    @Nullable
    public static ServerLevel home(MinecraftServer server, Suite s) {
        if (s.home.isEmpty()) return null;
        return server.getLevel(ResourceKey.create(Registries.DIMENSION, new ResourceLocation(s.home)));
    }

    /** Where a way line counts from in {@code level}: the overworld's spawn, elsewhere the middle of the dimension. */
    public static BlockPos anchor(ServerLevel level) {
        return level.dimension() == Level.OVERWORLD ? level.getSharedSpawnPos() : BlockPos.ZERO;
    }

    /** A suite's seal on this world's web, or null if the web has none (not built, or the secrets reroll it away). */
    @Nullable
    public static SecretWeb.Seal seal(MinecraftServer server, Suite s) {
        for (SecretWeb.Seal x : WorldSecrets.web(server).seals) if (x.kind() == s.seal) return x;
        return null;
    }

    /** The knock groups of a suite's seal (its knock pattern Fact), or a plain three: what its tells beat out. */
    public static int[] knocks(MinecraftServer server, Suite s) {
        SecretWeb.Seal seal = seal(server, s);
        if (seal != null) {
            SecretWeb web = WorldSecrets.web(server);
            for (int id : seal.facts()) {
                SecretWeb.Fact f = web.facts.get(id);
                if (f.kind() == FactKind.KNOCK_PATTERN) return com.jams.relicforge.core.secret.SealRules.knocks(f);
            }
        }
        return new int[]{3};
    }

    /** The suite a seal belongs to, if it's a Vault's. */
    @Nullable
    public static Suite suite(SecretWeb web, SecretWeb.Fact f) {
        return Suite.ofSeal(web.seals.get(f.seal()).kind());
    }

    /** Where a suite's way Fact puts its Vault (x and z; y is the builder's), or null if its lead isn't a way. */
    @Nullable
    public static BlockPos spot(MinecraftServer server, Suite s) {
        SecretWeb.Seal seal = seal(server, s);
        ServerLevel level = home(server, s);
        if (seal == null || level == null) return null;
        SecretWeb.Fact lead = WorldSecrets.web(server).facts.get(seal.facts()[0]);
        if (lead.kind() != FactKind.WAY) return null;
        int[] off = ActRules.way(lead.line());
        BlockPos a = anchor(level);
        return new BlockPos(a.getX() + off[0], 64, a.getZ() + off[1]);
    }

    /** Whether the Vault's seal is open (its door lets you through). */
    public static boolean open(MinecraftServer server, Suite s) {
        SecretWeb.Seal seal = seal(server, s);
        return seal != null && WorldSecrets.openSeals(server).contains(seal.id());
    }

    // --- the pass ------------------------------------------------------------------------------------

    /** Puts up any built Vault whose spot is loaded, and wakes guardians that are back near players. */
    static void pass(MinecraftServer server) {
        if (WorldSecrets.off(server)) return;
        Withheld d = Withheld.of(server);
        for (Suite s : Suite.BUILT) {
            Builder b = BUILDERS.get(s);
            if (b == null) continue;
            Withheld.Spot v = d.vaults.get(s);
            if (v == null) {
                ServerLevel level = b.level(server, s);
                BlockPos at = level == null ? null : b.site(server, s);
                if (at == null || !b.ready(level, at)) continue;
                BlockPos door = b.build(level, at, s);
                if (door != null) {
                    Withheld.built(server, s, new Withheld.Spot(level.dimension().location(), door.immutable()));
                    Withheld.shaped(server, s, b.shape());
                    VaultRecords.record(level, s, b.box(door));
                }
                continue;
            }
            ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, v.dim()));
            // Built to an older shape (the entrance rework): the old one comes down and the new one goes up in its place.
            if (level != null && Withheld.shape(server, s) < b.shape() && level.hasChunkAt(v.pos())) {
                BlockPos at = b.site(server, s);
                if (at != null && b.ready(level, at)) {
                    b.takeDown(level, v.pos(), Withheld.shape(server, s));
                    VaultRecords.forget(server, s);
                    BlockPos door = b.build(level, at, s);
                    if (door != null) {
                        Withheld.built(server, s, new Withheld.Spot(level.dimension().location(), door.immutable()));
                        Withheld.shaped(server, s, b.shape());
                        Withheld.remark(server, s);
                        VaultRecords.record(level, s, b.box(door));
                    }
                }
                continue;
            }
            // Built before Vaults kept records (or before this one did): built again where it stands, then recorded.
            var was = level == null ? null : b.box(v.pos());
            if (was != null && was.volume() <= com.jams.relicforge.core.withheld.Reserves.MOST && !VaultRecords.has(server, s)
                    && level.hasChunkAt(v.pos())) {
                BlockPos at = b.site(server, s);
                BlockPos door = at == null || !b.ready(level, at) ? null : b.build(level, at, s);
                if (door != null) {
                    // Moved (Cell Zero out of the Research Floor's plan): its guardian goes with the old room.
                    if (!door.equals(v.pos()))
                        for (LivingEntity g : level.getEntitiesOfClass(LivingEntity.class, new AABB(v.pos()).inflate(REACH),
                                e -> s.id.equals(e.getPersistentData().getString(GUARDIAN)))) g.discard();
                    Withheld.built(server, s, new Withheld.Spot(level.dimension().location(), door.immutable()));
                    VaultRecords.record(level, s, b.box(door));
                }
                continue;
            }
            if (level == null || !level.hasChunkAt(v.pos()) || !open(server, s)) continue;
            // A suite whose wing stands in the Stacks wakes its guardian there, in the arena.
            if (com.jams.relicforge.withheld.stacks.Stacks.has(s)) continue;
            if (!Withheld.guardianBack(server, s) || guarded(level, v.pos(), s)) continue;
            boolean near = false;
            for (ServerPlayer p : level.players())
                if (!p.isSpectator() && p.distanceToSqr(Vec3.atCenterOf(v.pos())) <= WAKE * WAKE) near = true;
            if (near) wake(level, v.pos(), s, b);
        }
    }

    /** Every built Vault near a player shows its tells. */
    static void tells(MinecraftServer server) {
        if (WorldSecrets.off(server)) return;
        Withheld d = Withheld.of(server);
        for (Map.Entry<Suite, Withheld.Spot> e : d.vaults.entrySet()) {
            Builder b = BUILDERS.get(e.getKey());
            ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, e.getValue().dim()));
            if (b == null || level == null || !level.hasChunkAt(e.getValue().pos())) continue;
            Vec3 c = Vec3.atCenterOf(e.getValue().pos());
            boolean near = false;
            for (ServerPlayer p : level.players()) if (!p.isSpectator() && p.distanceToSqr(c) <= (double) TELL_REACH * TELL_REACH) near = true;
            if (near) b.tell(level, e.getValue().pos(), e.getKey());
        }
    }

    static void wake(ServerLevel level, BlockPos door, Suite s, Builder b) {
        Entity g = b.guardian(level, door, s);
        if (g == null) return;
        g.getPersistentData().putString(GUARDIAN, s.id);
        level.playSound(null, door, com.jams.relicforge.secret.BuildingSounds.HUM_DROP, SoundSource.HOSTILE, 1f, 0.5f);
    }

    /** Whether a living guardian of {@code s} is in its Vault. */
    static boolean guarded(ServerLevel level, BlockPos door, Suite s) {
        List<LivingEntity> near = level.getEntitiesOfClass(LivingEntity.class, new AABB(door).inflate(REACH),
                e -> e.isAlive() && s.id.equals(e.getPersistentData().getString(GUARDIAN)));
        return !near.isEmpty();
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        LivingEntity e = event.getEntity();
        if (e.level().isClientSide() || !e.getPersistentData().contains(GUARDIAN)) return;
        Suite s = Suite.byId(e.getPersistentData().getString(GUARDIAN));
        if (s != null && e.level() instanceof ServerLevel sl) {
            Withheld.guardianFell(sl.getServer(), s);
            sl.playSound(null, e.blockPosition(), com.jams.relicforge.secret.BuildingSounds.HUM_BACK, SoundSource.HOSTILE, 1f, 0.6f);
        }
    }

    // --- the door ------------------------------------------------------------------------------------

    /** The suite whose Vault door's lower block is {@code lower} in {@code level}, or null. */
    @Nullable
    public static Suite at(Level level, BlockPos lower) {
        if (!(level instanceof ServerLevel sl)) return null;
        Withheld d = Withheld.of(sl.getServer());
        for (Map.Entry<Suite, Withheld.Spot> e : d.vaults.entrySet())
            if (e.getValue().dim().equals(level.dimension().location()) && e.getValue().pos().equals(lower)) return e.getKey();
        for (Map.Entry<Suite, Builder> e : BUILDERS.entrySet()) if (e.getValue().entry(level, lower)) return e.getKey();
        return null;
    }

    /** The seal site a Vault door is, or null for a door that's no Vault's (or not this roll's). */
    @Nullable
    public static SealRules.Site site(Level level, BlockPos lower) {
        Suite s = at(level, lower);
        return s == null ? null : SealRules.site(s.seal);
    }

    /** A hand on a Vault's door: shut, its House Script panel; open, it swings. */
    public static void door(ServerPlayer p, BlockPos lower, BlockState state) {
        // In the Stacks, a Vault door is the wing's way back out.
        if (com.jams.relicforge.withheld.stacks.Stacks.is(p.level())) {
            com.jams.relicforge.withheld.stacks.Stacks.leave(p);
            return;
        }
        Suite s = at(p.level(), lower);
        if (s == null) {   // a dead door: an old roll's, or set by hand
            p.level().playSound(null, lower, com.jams.relicforge.secret.BuildingSounds.CREAK, SoundSource.BLOCKS, 0.5f, 0.4f);
            return;
        }
        if (!open(p.server, s)) {
            com.jams.relicforge.secret.Seals.panel(p, lower, SealRules.site(s.seal));
            return;
        }
        // A suite with its wing in the Stacks: the door leads there (Vault dungeons step 4).
        if (com.jams.relicforge.withheld.stacks.Stacks.has(s) && com.jams.relicforge.withheld.stacks.Stacks.enter(p, s, lower)) return;
        Builder b = BUILDERS.get(s);
        if (b != null && b.through(p, lower, s)) return;
        VaultDoorBlock.swing(p.serverLevel(), lower, state);
    }

    /** The suite of the Vault {@code pos} stands in (within {@link #REACH} of its door), or null. */
    @Nullable
    public static Suite inside(Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel sl)) return null;
        if (com.jams.relicforge.withheld.stacks.Stacks.is(level)) return com.jams.relicforge.withheld.stacks.Stacks.suiteAt(pos);
        Withheld d = Withheld.of(sl.getServer());
        for (Map.Entry<Suite, Withheld.Spot> e : d.vaults.entrySet())
            if (e.getValue().dim().equals(level.dimension().location()) && e.getValue().pos().distSqr(pos) <= (double) REACH * REACH) return e.getKey();
        return null;
    }

    /**
     * A hand on an Index Cabinet: while the guardian stands, a dry creak; else the suite is filed (if it wasn't) and the
     * player takes their card from their own drawer, once.
     */
    public static void cabinet(ServerPlayer p, BlockPos pos) {
        ServerLevel level = p.serverLevel();
        Suite s = inside(level, pos);
        Withheld.Spot v = s == null ? null : Withheld.vault(p.server, s);
        // A wing's cabinet stands past its arena: the Vault's own (if it has one) only creaks.
        boolean held = com.jams.relicforge.withheld.stacks.Stacks.is(level) ? Withheld.guardianBack(p.server, s)
                : s != null && com.jams.relicforge.withheld.stacks.Stacks.has(s) || v != null && guarded(level, v.pos(), s);
        if (s == null || v == null || !open(p.server, s) || held) {
            level.playSound(null, pos, com.jams.relicforge.secret.BuildingSounds.CREAK, SoundSource.BLOCKS, 0.6f, 0.5f);
            return;
        }
        level.playSound(null, pos, net.minecraft.sounds.SoundEvents.CHISELED_BOOKSHELF_PICKUP, SoundSource.BLOCKS, 1f, 0.6f);
        if (Withheld.file(p.server, s, p.getGameProfile().getName())) {
            com.jams.relicforge.advancement.CodeAdvancements.award(p, "incidents/filed");
            com.jams.relicforge.journey.Journeys.touch(p, "vault_filed");
        }
        if (Withheld.takeCard(p.server, s, p.getUUID())) {
            net.minecraft.world.item.ItemStack card = IndexCardItem.of(s);
            if (!p.getInventory().add(card)) p.drop(card, false);
            level.playSound(null, pos, net.minecraft.sounds.SoundEvents.BOOK_PAGE_TURN, SoundSource.BLOCKS, 1f, 1f);
        }
    }

    /** For the test kit: the spot a suite's Vault stands at or will (its door once built). */
    @Nullable
    public static BlockPos where(MinecraftServer server, Suite s) {
        Withheld.Spot v = Withheld.vault(server, s);
        return v != null ? v.pos() : spot(server, s);
    }

    /** Whether a block is a Vault's door. */
    public static boolean isDoor(BlockState s) {
        return s.is(ModBlocks.VAULT_DOOR.get());
    }

    /**
     * The test kit's {@code /relicforge secrets goto vault <n>}: stands {@code p} outside Vault n's door, or where it will
     * go up (the Unfiled Drawer: a trip down to its floor; the Decommissioned Line: a Breach region's, so only said).
     */
    public static String gotoVault(ServerPlayer p, int n) {
        Suite s = Suite.values()[n - 1];
        MinecraftServer server = p.server;
        Withheld.Spot v = Withheld.vault(server, s);
        if (v != null) {
            ResourceKey<Level> dim = ResourceKey.create(Registries.DIMENSION, v.dim());
            BlockState st = server.getLevel(dim) == null ? null : server.getLevel(dim).getBlockState(v.pos());
            net.minecraft.core.Direction out = st != null && st.hasProperty(VaultDoorBlock.FACING) ? st.getValue(VaultDoorBlock.FACING) : net.minecraft.core.Direction.NORTH;
            Vec3 at = Vec3.atBottomCenterOf(v.pos().relative(out, 2));
            com.jams.relicforge.dimension.DimensionTravel.send(p, dim, at, out.getOpposite().toYRot());
            return "V" + n + " " + s.title() + ": its door at " + v.pos().toShortString() + " in " + v.dim() + (open(server, s) ? " (open)" : " (sealed)");
        }
        if (s == Suite.EXTRUDE) {
            int depth = com.jams.relicforge.withheld.extrude.UnfiledDrawer.depth(server);
            if (depth < 0) return "V8: no drawer this roll (its seal isn't on the web)";
            com.jams.relicforge.secret.OffPlan.ride(server, depth, List.of(p), null);
            return "V8: riding down to B" + depth + "; the drawer is in the floor's south wall, east of the lift";
        }
        if (s == Suite.REFILING) {
            var arr = com.jams.relicforge.secret.ResearchFloor.arrival(server);
            if (arr == null) return "V7: the Research Floor isn't loaded";
            com.jams.relicforge.dimension.DimensionTravel.send(p, arr.getKey().dimension(), arr.getValue(), 0);
            return "V7: on the Research Floor; Cell Zero goes up now someone's here (goto vault 7 again for its door)";
        }
        if (s == Suite.ABLATIVE) return "V6: built in each Breach region you stand in, at the landing plus the way line's offset";
        ServerLevel level = BUILDERS.get(s) == null ? null : BUILDERS.get(s).level(server, s);
        BlockPos at = level == null ? null : BUILDERS.get(s).site(server, s);
        if (at == null) return "V" + n + ": nowhere yet this roll (its lead or level isn't there)";
        p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.SLOW_FALLING, 400, 0));
        com.jams.relicforge.dimension.DimensionTravel.send(p, level.dimension(), Vec3.atBottomCenterOf(at.above(40)), 0);
        return "V" + n + " " + s.title() + ": not built yet, it goes up round " + at.getX() + ", " + at.getZ() + " once that chunk loads (you're over it)";
    }
}
