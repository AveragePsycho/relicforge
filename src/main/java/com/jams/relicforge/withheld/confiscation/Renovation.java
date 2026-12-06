package com.jams.relicforge.withheld.confiscation;

import net.minecraft.world.phys.Vec3;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.backrooms.BackroomsLevels;
import com.jams.relicforge.backrooms.BackroomsPalette;
import com.jams.relicforge.core.backrooms.Tile;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.secret.FactKind;
import com.jams.relicforge.core.secret.SecretWeb;
import com.jams.relicforge.core.secret.Word;
import com.jams.relicforge.core.withheld.Suite;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.registry.ModEntities;
import com.jams.relicforge.secret.WorldSecrets;
import com.jams.relicforge.withheld.IndexCabinetBlock;
import com.jams.relicforge.withheld.VaultDoorBlock;
import com.jams.relicforge.withheld.Vaults;
import com.jams.relicforge.withheld.Withheld;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * V2, the Renovation (Withheld Index): a wing of one Backrooms level closed for works, behind plastic sheeting. Its lead
 * is a thin-wall Fact: the level, the side, the hour. Its way in is a Riveted Door set into a wall of that level with
 * sheeting hung over it, and it is somewhere else on each visit: when nobody has been near it for a while, the next
 * player into the level finds it moved (and the wet-floor sign beside it with it). Fresh paint drips behind it.
 *
 * <p>Once its seal is open the door lets onto the wing itself, built once far out in the same level: bare drywall,
 * torn carpet, paint buckets, sheeting, the Lost Property cage, the Clerk (a Facsimile that wears what it took off the
 * players it touched) and the Index Cabinet. The wing's own door takes you back out where you came in.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Renovation extends SavedData {
    /** The Vault's builder. */
    public static final Vaults.Builder INSTANCE = new Wing();

    /** Ticks between passes that place and move the way in. */
    static final int EVERY = 200;
    /** Ticks with no player near the way in before the next visit finds it moved. */
    static final long AWAY = 6000;
    /** How near a player counts as near the way in. */
    static final double NEAR = 48;
    /** How far out the wing is built (both ways, from the level's middle). */
    static final int OUT = 24000;
    /** The wing's half-width (x), depth (z) and height. */
    static final int HALF = 7, DEPTH = 13, TALL = 5;
    /** A player's way back out of the wing. */
    static final String FROM = "relicforge_renovation_from";

    // --- saved: the way in -------------------------------------------------------------------------------

    @Nullable BlockPos entry;
    @Nullable ResourceLocation dim;
    long lastNear;
    int roll;
    /** What the door and sheeting replaced, to put back when it moves: positions and states. */
    final List<BlockPos> replacedAt = new ArrayList<>();
    final List<BlockState> replaced = new ArrayList<>();

    static Renovation of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(Renovation::load, Renovation::new, "relicforge_renovation");
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.putInt("Roll", roll);
        tag.putLong("LastNear", lastNear);
        if (entry != null && dim != null) {
            tag.putLong("Entry", entry.asLong());
            tag.putString("Dim", dim.toString());
        }
        ListTag list = new ListTag();
        for (int i = 0; i < replacedAt.size(); i++) {
            CompoundTag t = new CompoundTag();
            t.putLong("Pos", replacedAt.get(i).asLong());
            t.put("State", NbtUtils.writeBlockState(replaced.get(i)));
            list.add(t);
        }
        tag.put("Replaced", list);
        return tag;
    }

    static Renovation load(CompoundTag tag) {
        Renovation d = new Renovation();
        d.roll = tag.getInt("Roll");
        d.lastNear = tag.getLong("LastNear");
        if (tag.contains("Entry")) {
            d.entry = BlockPos.of(tag.getLong("Entry"));
            d.dim = new ResourceLocation(tag.getString("Dim"));
        }
        for (Tag x : tag.getList("Replaced", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) x;
            d.replacedAt.add(BlockPos.of(t.getLong("Pos")));
            d.replaced.add(NbtUtils.readBlockState(net.minecraft.core.registries.BuiltInRegistries.BLOCK.asLookup(), t.getCompound("State")));
        }
        return d;
    }

    // --- which level ------------------------------------------------------------------------------------

    /** The Backrooms level its lead names (the thin-wall Fact's first word), or null. */
    @Nullable
    static BackroomsLevels.Def levelOf(MinecraftServer server) {
        SecretWeb.Seal seal = Vaults.seal(server, Suite.CONFISCATION);
        if (seal == null) return null;
        SecretWeb.Fact lead = WorldSecrets.web(server).facts.get(seal.facts()[0]);
        if (lead.kind() != FactKind.THIN_WALL || lead.line().length == 0) return null;
        int i = lead.line()[0] - Word.LOBBY.ordinal();
        if (i < 0 || i >= Word.LEVEL_IDS.length) return null;
        return BackroomsLevels.byId(Word.LEVEL_IDS[i]);
    }

    @Nullable
    static ServerLevel level(MinecraftServer server) {
        BackroomsLevels.Def def = levelOf(server);
        return def == null ? null : server.getLevel(def.key());
    }

    // --- the way in ---------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !Suite.BUILT.contains(Suite.CONFISCATION)) return;
        MinecraftServer server = event.getServer();
        int t = server.getTickCount();
        if (t % 40 == 11) drips(server);
        if (t % EVERY != 13 || WorldSecrets.off(server)) return;
        pass(server);
    }

    static void pass(MinecraftServer server) {
        ServerLevel level = level(server);
        if (level == null) return;
        Renovation d = of(server);
        int r = WorldSecrets.of(server).roll();
        if (d.roll != r) {
            d.roll = r;
            d.entry = null;
            d.dim = null;
            d.replacedAt.clear();
            d.replaced.clear();
            d.setDirty();
        }
        List<ServerPlayer> here = level.players().stream().filter(p -> !p.isSpectator()).toList();
        if (here.isEmpty()) return;
        long now = level.getGameTime();
        boolean standing = d.entry != null && d.dim != null && d.dim.equals(level.dimension().location())
                && (!level.isLoaded(d.entry) || level.getBlockState(d.entry).is(ModBlocks.VAULT_DOOR.get()));
        if (standing) {
            boolean near = false;
            for (ServerPlayer p : here) if (p.distanceToSqr(d.entry.getX() + 0.5, d.entry.getY(), d.entry.getZ() + 0.5) < NEAR * NEAR) near = true;
            if (near) {
                d.lastNear = now;
                d.setDirty();
                return;
            }
            if (now - d.lastNear < AWAY) return;
            // Nobody's been by for a while: the next one in finds it somewhere else.
            d.takeDown(level);
        }
        ServerPlayer p = here.get(level.random.nextInt(here.size()));
        if (d.putUp(level, p, level.random)) {
            d.lastNear = now;
            d.setDirty();
        }
    }

    /** Puts the door, its sheeting and the wet-floor sign back to what they replaced. */
    void takeDown(ServerLevel level) {
        for (int i = 0; i < replacedAt.size(); i++) if (level.isLoaded(replacedAt.get(i))) level.setBlock(replacedAt.get(i), replaced.get(i), Block.UPDATE_ALL);
        for (BlockPos q : replacedAt) Vaults.unpin(level, q);
        replacedAt.clear();
        replaced.clear();
        entry = null;
        setDirty();
    }

    /** Sets the way in into a wall down a hall from {@code p}. */
    boolean putUp(ServerLevel level, ServerPlayer p, RandomSource rng) {
        for (int t = 0; t < 32; t++) {
            double a = rng.nextDouble() * Math.PI * 2, r = 12 + rng.nextDouble() * 16;
            BlockPos feet = BlockPos.containing(p.getX() + Math.cos(a) * r, p.getY(), p.getZ() + Math.sin(a) * r);
            if (!level.isLoaded(feet)) continue;
            for (int dy = 1; dy >= -2; dy--) {
                BlockPos f = feet.above(dy);
                if (!level.getBlockState(f).isAir() || !level.getBlockState(f.above()).isAir()
                        || !level.getBlockState(f.below()).isFaceSturdy(level, f.below(), Direction.UP)) continue;
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    BlockPos lower = f.relative(d), upper = lower.above();
                    if (!solid(level, lower) || !solid(level, upper) || !solid(level, upper.above())) continue;
                    if (level.getBlockEntity(lower) != null || level.getBlockEntity(upper) != null) continue;
                    place(level, lower, d.getOpposite(), f);
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean solid(ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        return s.isSolidRender(level, p) && s.getDestroySpeed(level, p) >= 0;
    }

    private void keep(ServerLevel level, BlockPos p) {
        replacedAt.add(p.immutable());
        replaced.add(level.getBlockState(p));
    }

    /** The door at {@code lower} facing {@code facing}, sheeting hung in front, a wet-floor sign beside. */
    void place(ServerLevel level, BlockPos lower, Direction facing, BlockPos front) {
        keep(level, lower);
        keep(level, lower.above());
        VaultDoorBlock.place(level, lower, facing, ModBlocks.VAULT_DOOR.get().defaultBlockState());
        Vaults.pin(level, lower);   // the Backrooms don't shuffle it away while it stands
        for (BlockPos s : new BlockPos[]{front, front.above()}) {
            keep(level, s);
            level.setBlock(s, Blocks.WHITE_STAINED_GLASS_PANE.defaultBlockState(), Block.UPDATE_ALL);
        }
        Direction side = facing.getClockWise();
        BlockPos sign = front.relative(side, 2);
        if (level.getBlockState(sign).isAir() && level.getBlockState(sign.below()).isFaceSturdy(level, sign.below(), Direction.UP)) {
            keep(level, sign);
            level.setBlock(sign, BackroomsPalette.state(Tile.piece(Tile.MALL_DECOR, Tile.W, Tile.DECOR_WET_FLOOR)), Block.UPDATE_ALL);
        }
        entry = lower.immutable();
        dim = level.dimension().location();
        setDirty();
    }

    /** Fresh paint, dripping somewhere behind the wall, for whoever stands near the way in. */
    static void drips(MinecraftServer server) {
        Renovation d = of(server);
        if (d.entry == null || d.dim == null) return;
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, d.dim));
        if (level == null || !level.isLoaded(d.entry)) return;
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(d.entry.getX() + 0.5, d.entry.getY(), d.entry.getZ() + 0.5) > 14 * 14) continue;
            if (level.random.nextInt(3) == 0)
                p.playNotifySound(SoundEvents.POINTED_DRIPSTONE_DRIP_WATER, SoundSource.AMBIENT, 0.6f, 0.7f + level.random.nextFloat() * 0.2f);
        }
    }

    // --- the wing -----------------------------------------------------------------------------------------

    static final class Wing implements Vaults.Builder {
        @Nullable
        @Override
        public ServerLevel level(MinecraftServer server, Suite suite) {
            return Renovation.level(server);
        }

        /** Far out in the same level, at the height its way in first went up. */
        @Nullable
        @Override
        public BlockPos site(MinecraftServer server, Suite suite) {
            Renovation d = of(server);
            return d.entry == null ? null : new BlockPos(OUT, d.entry.getY(), OUT);
        }

        @Override
        public boolean ready(ServerLevel level, BlockPos at) {
            return !level.players().isEmpty();
        }

        @Nullable
        @Override
        public BlockPos build(ServerLevel level, BlockPos at, Suite suite) {
            // Its chunks are made now, if nobody has been out this far.
            for (int cx = (at.getX() - HALF - 2) >> 4; cx <= (at.getX() + HALF + 2) >> 4; cx++)
                for (int cz = (at.getZ() - 2) >> 4; cz <= (at.getZ() + DEPTH + 2) >> 4; cz++) level.getChunk(cx, cz);
            SeededRandom rng = new SeededRandom(Seeds.combine(level.getSeed(), Seeds.ofString("renovation")));
            int x = at.getX(), y = at.getY(), z = at.getZ();
            BlockState drywall = Blocks.CALCITE.defaultBlockState(), paper = ModBlocks.BACKROOMS_WALLPAPER.get().defaultBlockState();
            for (int dx = -HALF - 1; dx <= HALF + 1; dx++)
                for (int dz = -1; dz <= DEPTH + 1; dz++)
                    for (int dy = -1; dy <= TALL; dy++) {
                        BlockPos p = new BlockPos(x + dx, y + dy, z + dz);
                        boolean wallX = dx == -HALF - 1 || dx == HALF + 1, wallZ = dz == -1 || dz == DEPTH + 1;
                        BlockState s;
                        if (dy == -1) s = rng.nextInt(3) == 0 ? ModBlocks.BACKROOMS_CONCRETE.get().defaultBlockState() : ModBlocks.BACKROOMS_CARPET.get().defaultBlockState();
                        else if (dy == TALL) s = (dx % 4 == 0 && dz % 4 == 2 && rng.nextInt(3) > 0) ? ModBlocks.FLUORESCENT_PANEL.get().defaultBlockState()
                                : ModBlocks.BACKROOMS_CEILING.get().defaultBlockState();
                        else if (wallX || wallZ) s = rng.nextInt(4) == 0 ? paper : drywall;   // the old wallpaper stripped back to drywall
                        else s = Blocks.AIR.defaultBlockState();
                        level.setBlock(p, s, Block.UPDATE_CLIENTS);
                    }
            // The way back out, in the near wall.
            BlockPos door = new BlockPos(x, y, z - 1);
            VaultDoorBlock.place(level, door, Direction.SOUTH, ModBlocks.VAULT_DOOR.get().defaultBlockState());
            // Sheeting hung across the wing in two rows, with gaps to get by, and CAUTION tape on the floor under it.
            for (int row : new int[]{4, 9}) {
                int gap = rng.nextInt(2 * HALF - 2) - HALF + 1;
                for (int dx = -HALF; dx <= HALF; dx++) {
                    if (Math.abs(dx - gap) <= 1) continue;
                    for (int dy = 1; dy < TALL; dy++)
                        level.setBlock(new BlockPos(x + dx, y + dy, z + row), Blocks.WHITE_STAINED_GLASS_PANE.defaultBlockState(), Block.UPDATE_CLIENTS);
                    level.setBlock(new BlockPos(x + dx, y, z + row), Blocks.YELLOW_CARPET.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
            // Paint buckets and a stepladder (scaffolding).
            for (int[] c : new int[][]{{-5, 2}, {-4, 2}, {5, 6}, {-6, 11}})
                level.setBlock(new BlockPos(x + c[0], y, z + c[1]), Blocks.CAULDRON.defaultBlockState(), Block.UPDATE_CLIENTS);
            level.setBlock(new BlockPos(x + 4, y, z + 2), Blocks.SCAFFOLDING.defaultBlockState(), Block.UPDATE_CLIENTS);
            level.setBlock(new BlockPos(x + 4, y + 1, z + 2), Blocks.SCAFFOLDING.defaultBlockState(), Block.UPDATE_CLIENTS);
            // The Lost Property cage: iron bars round boxes of other people's things.
            for (int dx = -HALF; dx <= -HALF + 3; dx++)
                for (int dz = 6; dz <= 8; dz++)
                    for (int dy = 0; dy < 3; dy++) {
                        boolean edge = dx == -HALF + 3 || dz == 6 || dz == 8;
                        BlockPos p = new BlockPos(x + dx, y + dy, z + dz);
                        if (edge) level.setBlock(p, Blocks.IRON_BARS.defaultBlockState(), Block.UPDATE_CLIENTS);
                        else if (dy == 0) level.setBlock(p, rng.nextInt(2) == 0 ? Blocks.BROWN_WOOL.defaultBlockState() : Blocks.LIGHT_GRAY_WOOL.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
            level.setBlock(new BlockPos(x - HALF + 1, y + 2, z + 7), Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, false), Block.UPDATE_CLIENTS);
            // The cabinet against the far wall.
            level.setBlock(new BlockPos(x, y, z + DEPTH), ModBlocks.INDEX_CABINET.get().defaultBlockState().setValue(IndexCabinetBlock.FACING, Direction.NORTH),
                    Block.UPDATE_CLIENTS);
            // Pinned, so the level's shuffles leave the wing standing (its corners may sit in other regions).
            Vaults.pin(level, door, new BlockPos(x, y, z + DEPTH), new BlockPos(x - HALF, y - 1, z), new BlockPos(x + HALF, y - 1, z),
                    new BlockPos(x - HALF, y - 1, z + DEPTH), new BlockPos(x + HALF, y - 1, z + DEPTH));
            return door;
        }

        @Override
        public boolean entry(Level level, BlockPos lower) {
            if (!(level instanceof ServerLevel sl)) return false;
            Renovation d = of(sl.getServer());
            return d.entry != null && d.entry.equals(lower) && level.dimension().location().equals(d.dim);
        }

        /** Through the way in to the wing's door; out of the wing's door to where you came in. */
        @Override
        public boolean through(ServerPlayer p, BlockPos lower, Suite suite) {
            Withheld.Spot wing = Withheld.vault(p.server, suite);
            if (wing == null) return false;
            ServerLevel level = p.serverLevel();
            if (entry(level, lower)) {
                CompoundTag from = new CompoundTag();
                from.putString("Dim", level.dimension().location().toString());
                from.putDouble("X", p.getX());
                from.putDouble("Y", p.getY());
                from.putDouble("Z", p.getZ());
                p.getPersistentData().put(FROM, from);
                ServerLevel to = p.server.getLevel(ResourceKey.create(Registries.DIMENSION, wing.dim()));
                if (to == null) return false;
                BlockPos in = wing.pos().south();
                level.playSound(null, lower, SoundEvents.WOOL_BREAK, SoundSource.BLOCKS, 0.8f, 0.6f);
                p.teleportTo(to, in.getX() + 0.5, in.getY(), in.getZ() + 0.5, 0, 0);
                to.playSound(null, in, SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 0.8f, 0.6f);
                return true;
            }
            if (!lower.equals(wing.pos())) return false;
            CompoundTag from = p.getPersistentData().getCompound(FROM);
            ServerLevel back = from.contains("Dim") ? p.server.getLevel(ResourceKey.create(Registries.DIMENSION, new ResourceLocation(from.getString("Dim")))) : null;
            Renovation d = of(p.server);
            if (back == null && d.entry != null && d.dim != null) {
                back = p.server.getLevel(ResourceKey.create(Registries.DIMENSION, d.dim));
                BlockPos out = d.entry;
                from.putDouble("X", out.getX() + 0.5);
                from.putDouble("Y", out.getY());
                from.putDouble("Z", out.getZ() + 0.5);
            }
            if (back == null) return false;
            p.getPersistentData().remove(FROM);
            p.teleportTo(back, from.getDouble("X"), from.getDouble("Y"), from.getDouble("Z"), p.getYRot(), 0);
            back.playSound(null, p.blockPosition(), SoundEvents.WOOL_BREAK, SoundSource.BLOCKS, 0.8f, 0.6f);
            return true;
        }

        @Nullable
        @Override
        public Entity guardian(ServerLevel level, BlockPos door, Suite suite) {
            Facsimile f = ModEntities.FACSIMILE.get().create(level);
            if (f == null) return null;
            BlockPos at = door.offset(2, 0, DEPTH / 2 + 1);
            f.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 180, 0);
            f.finalizeSpawn(level, level.getCurrentDifficultyAt(at), MobSpawnType.EVENT, null, null);
            f.setPersistenceRequired();
            var hp = f.getAttribute(Attributes.MAX_HEALTH);
            if (hp != null) hp.addPermanentModifier(new AttributeModifier(UUID.fromString("7c1f2a3e-0b44-4d1e-9a51-3f0d6a7e1b02"), "Clerk",
                    Math.max(0, 140 - hp.getBaseValue()), AttributeModifier.Operation.ADDITION));
            f.setHealth(f.getMaxHealth());
            f.getPersistentData().putBoolean(CLERK, true);
            level.addFreshEntity(f);
            SceneFx.play(level, SceneVerb.PUFF, SceneLook.PAPER, new Vec3(at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5), 0.75f, 7); // was POOF
            return f;
        }
    }

    // --- the Clerk ----------------------------------------------------------------------------------------

    /** The Clerk's tag, beside Vaults.GUARDIAN. */
    static final String CLERK = "relicforge_clerk";

    /**
     * The Clerk's own moves, on top of its Facsimile fighting: every few seconds it pats down whoever's nearest, taking
     * their best potion effect for itself (or their grip, a while), and the first time it touches someone it puts on a
     * copy of their helmet and chestplate and takes up a copy of what they hold (it drops none of it).
     */
    @SubscribeEvent
    public static void onClerkTick(LivingEvent.LivingTickEvent event) {
        LivingEntity c = event.getEntity();
        if (!(c.level() instanceof ServerLevel level) || !(c instanceof Facsimile f) || !c.getPersistentData().getBoolean(CLERK)) return;
        if (c.tickCount % 100 != 0) return;
        ServerPlayer target = null;
        double best = 4 * 4;
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || p.isCreative()) continue;
            double d = p.distanceToSqr(c);
            if (d < best) {
                best = d;
                target = p;
            }
        }
        if (target == null) return;
        MobEffectInstance e = ConfiscationFx.bestGood(target);
        if (e != null) {
            target.removeEffect(e.getEffect());
            c.addEffect(new MobEffectInstance(e.getEffect(), Math.min(e.getDuration(), 600), e.getAmplifier()));
        } else {
            target.addEffect(new MobEffectInstance(com.jams.relicforge.registry.ModEffects.DISARMED.get(), 60, 0, false, true), c);
        }
        String worn = "relicforge_clerk_wore_" + target.getUUID();
        if (!c.getPersistentData().getBoolean(worn)) {
            c.getPersistentData().putBoolean(worn, true);
            for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.MAINHAND}) {
                var s = target.getItemBySlot(slot);
                if (s.isEmpty()) continue;
                f.setItemSlot(slot, s.copyWithCount(1));
                f.setDropChance(slot, 0f);
            }
        }
        RelicSounds.play(level, target.getX(), target.getY(), target.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.HOSTILE, 0.8f, 0.5f);
        RelicSounds.play(level, target.getX(), target.getY(), target.getZ(), SoundEvents.BOOK_PUT, SoundSource.HOSTILE, 0.7f, 0.8f);
    }
}
