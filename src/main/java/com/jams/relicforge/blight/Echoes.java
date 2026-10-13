package com.jams.relicforge.blight;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.blight.HiveGrowth;
import com.jams.relicforge.core.blight.works.Echo;
import com.jams.relicforge.network.BlightWritingPacket;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/**
 * How a Hive learns from players and copies them without understanding (the Works design sections 2 and 6, rf219).
 * <ul>
 *   <li>It hates what you build: every block a player places in a territory with Works is logged ({@code Hive.placed})
 *   for its Porters to take apart and carry to the Index (Tenders' TAKE task).</li>
 *   <li>It reads: signs it takes apart and books it hoards give it lines ({@code Hive.read}).</li>
 *   <li>It listens: footsteps, chest lids, doors, villagers ({@code Hive.heard}), and replays them from its Works,
 *   slowed and bent into its chord ({@link Echo#bend}). Never speech.</li>
 *   <li>It writes: now and then, for one beat, a glyph wall by a player resolves into text cut up from what it read
 *   ({@link Echo#cutUp}), sometimes a player's name ({@link BlightWritingPacket}).</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Echoes {
    private Echoes() {}

    /** The most player blocks a Hive keeps track of. */
    static final int PLACED_KEEP = 512;

    /** What each Hive has learned of each player's ways (not saved; an effigy keeps its player's). */
    private static final java.util.Map<Long, java.util.Map<java.util.UUID, com.jams.relicforge.core.blight.works.Pattern>> PATTERNS = new java.util.HashMap<>();

    /** A Hive is gone: what it learned goes with it (rf304; the map never shrank before). */
    static void forget(Hives.Hive h) {
        PATTERNS.remove(h.id);
    }

    @SubscribeEvent
    public static void onServerStopped(net.minecraftforge.event.server.ServerStoppedEvent event) {
        PATTERNS.clear();
    }

    static com.jams.relicforge.core.blight.works.Pattern pattern(Hives.Hive h, java.util.UUID player) {
        var m = PATTERNS.computeIfAbsent(h.id, k -> new java.util.HashMap<>());
        if (m.size() > 16 && !m.containsKey(player)) m.clear();
        return m.computeIfAbsent(player, k -> new com.jams.relicforge.core.blight.works.Pattern());
    }

    /** A player broke a block in a territory: where they mined, for its copies. */
    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || event.getPlayer() == null || HiveWorks.works(event.getState())
                || event.getPlayer() instanceof net.minecraftforge.common.util.FakePlayer) return; // rf304: nor the Hive's own asking
        BlockPos pos = event.getPos();
        Hives.Hive h = Hives.of(level).at(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        if (h == null || h.works.isEmpty()) return;
        pattern(h, event.getPlayer().getUUID()).mined(pos.asLong());
        h.placed.remove(pos.asLong());
    }

    // --- learning ------------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof Player)) return;
        BlockPos pos = event.getPos();
        Hives.Hive h = Hives.of(level).at(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        if (h == null || h.works.isEmpty() || HiveWorks.works(event.getPlacedBlock())) return;
        h.placed.remove(pos.asLong());
        h.placed.add(pos.asLong());
        while (h.placed.size() > PLACED_KEEP) h.placed.removeFirstLong();
        Hives.of(level).setDirty();
    }

    @SubscribeEvent
    public static void onUse(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        BlockPos pos = event.getPos();
        Hives.Hive h = Hives.of(level).at(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        if (h == null || h.works.isEmpty()) return;
        BlockState s = level.getBlockState(pos);
        SoundEvent heard = null;
        if (s.getBlock() instanceof ChestBlock) heard = SoundEvents.CHEST_OPEN;
        else if (level.getBlockEntity(pos) instanceof BarrelBlockEntity) heard = SoundEvents.BARREL_OPEN;
        else if (s.getBlock() instanceof DoorBlock) heard = SoundEvents.WOODEN_DOOR_OPEN;
        else if (s.getBlock() instanceof TrapDoorBlock) heard = SoundEvents.WOODEN_TRAPDOOR_OPEN;
        else if (s.getBlock() instanceof FenceGateBlock) heard = SoundEvents.FENCE_GATE_OPEN;
        if (heard != null) hear(level, h, heard);
    }

    static void hear(ServerLevel level, Hives.Hive h, SoundEvent sound) {
        ResourceLocation id = BuiltInRegistries.SOUND_EVENT.getKey(sound);
        if (id == null) return;
        String key = id.toString();
        h.heard.remove(key);
        h.heard.addFirst(key);
        while (h.heard.size() > Echo.HEARD_KEEP) h.heard.removeLast();
        Hives.of(level).setDirty();
    }

    /** Lines it read (a sign's, a book's pages broken into lines). */
    static void read(ServerLevel level, Hives.Hive h, List<String> lines) {
        for (String l : lines) {
            String t = l.strip();
            if (t.isEmpty() || t.length() > 120) continue;
            h.read.remove(t);
            h.read.addFirst(t);
        }
        while (h.read.size() > Echo.READ_KEEP) h.read.removeLast();
        Hives.of(level).setDirty();
    }

    /** A sign it took apart: what was written on it, both sides. */
    static void readSign(ServerLevel level, Hives.Hive h, SignBlockEntity sign) {
        List<String> lines = new ArrayList<>();
        for (boolean front : new boolean[]{true, false}) {
            var text = sign.getText(front);
            for (int i = 0; i < 4; i++) {
                String l = text.getMessage(i, false).getString();
                if (!l.isBlank()) lines.add(l);
            }
        }
        read(level, h, lines);
    }

    /** A book it hoarded: its pages' lines (the first few pages). */
    static void readBook(ServerLevel level, Hives.Hive h, ItemStack book) {
        CompoundTag tag = book.getTag();
        if (tag == null || !(book.is(Items.WRITTEN_BOOK) || book.is(Items.WRITABLE_BOOK))) return;
        List<String> lines = new ArrayList<>();
        ListTag pages = tag.getList("pages", Tag.TAG_STRING);
        for (int i = 0; i < Math.min(4, pages.size()); i++) {
            String page = pages.getString(i);
            if (book.is(Items.WRITTEN_BOOK)) {
                try {
                    var c = net.minecraft.network.chat.Component.Serializer.fromJson(page);
                    if (c != null) page = c.getString();
                } catch (RuntimeException ignored) {
                    // a plain-text page
                }
            }
            for (String l : page.split("\n")) if (!l.isBlank()) lines.add(l);
        }
        read(level, h, lines);
    }

    // --- echoing, every tick while watched -----------------------------------------------------------------------

    static void tick(ServerLevel level, Hives.Hive h, long now) {
        if (h.works.isEmpty() || HiveMind.hushed(level, h)) return;
        long slot = now + Math.floorMod(h.id, 97);
        if (slot % 100 == 0) listen(level, h);
        if (slot % Echo.SOUND_EVERY == 50 && !h.heard.isEmpty() && level.getRandom().nextInt(2) == 0) replay(level, h, now);
        if (slot % Echo.WRITE_EVERY == 25 && level.getRandom().nextInt(2) == 0) write(level, h, now);
        Takeovers.echoes(level, h, now);
    }

    /** Footsteps of players moving through it; villagers' mutters. */
    private static void listen(ServerLevel level, Hives.Hive h) {
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || !p.onGround() || !h.holds(p.getX(), p.getY(), p.getZ())) continue;
            pattern(h, p.getUUID()).sample(p.blockPosition().asLong());
            if (p.getDeltaMovement().horizontalDistanceSqr() < 1e-3) continue;
            BlockState below = level.getBlockState(p.blockPosition().below());
            if (!below.isAir()) hear(level, h, below.getSoundType(level, p.blockPosition().below(), p).getStepSound());
        }
        int r = h.radius();
        if (!level.getEntitiesOfClass(Villager.class, new AABB(h.heart).inflate(r, HiveGrowth.HEIGHT, r),
                v -> h.holds(v.getX(), v.getY(), v.getZ())).isEmpty()) hear(level, h, SoundEvents.VILLAGER_AMBIENT);
    }

    /** A sound it heard, from a Work block by a player, slowed and doubled a fifth up. */
    private static void replay(ServerLevel level, Hives.Hive h, long now) {
        ServerPlayer p = listener(level, h);
        if (p == null) return;
        BlockPos from = worksNear(level, p.blockPosition(), 10, null);
        if (from == null) return;
        List<String> heard = List.copyOf(h.heard);
        SoundEvent s = BuiltInRegistries.SOUND_EVENT.get(new ResourceLocation(heard.get(level.getRandom().nextInt(heard.size()))));
        if (s == null) return;
        float[] pitch = Echo.bend(now ^ h.id);
        level.playSound(null, from, s, SoundSource.HOSTILE, 0.8f, pitch[0]);
        level.playSound(null, from, s, SoundSource.HOSTILE, 0.35f, pitch[1]);
    }

    /** A glyph wall by a player shows, for a beat, text cut up from what it read, or a name. */
    private static void write(ServerLevel level, Hives.Hive h, long now) {
        ServerPlayer p = listener(level, h);
        if (p == null) return;
        List<String> names = new ArrayList<>();
        for (CompoundTag e : h.effigies) names.add(e.getString("Name"));
        for (java.util.UUID u : Tenders.noticed(h).keySet()) {
            Player np = level.getPlayerByUUID(u);
            if (np != null) names.add(np.getGameProfile().getName());
        }
        String text = Echo.cutUp(List.copyOf(h.read), names, now ^ (h.id * 31));
        if (text.isEmpty()) return;
        Direction[] face = new Direction[1];
        BlockPos wall = worksNear(level, p.blockPosition(), 9, face);
        if (wall == null) return;
        BlightWritingPacket msg = new BlightWritingPacket(wall, face[0], text, now);
        for (ServerPlayer o : level.players())
            if (o.blockPosition().closerThan(wall, 48)) ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> o), msg);
    }

    /** A player in the territory, if any. */
    private static ServerPlayer listener(ServerLevel level, Hives.Hive h) {
        List<ServerPlayer> in = new ArrayList<>();
        for (ServerPlayer p : level.players()) if (!p.isSpectator() && h.holds(p.getX(), p.getY(), p.getZ())) in.add(p);
        return in.isEmpty() ? null : in.get(level.getRandom().nextInt(in.size()));
    }

    /**
     * A Works block near {@code at} (a glyph wall with an open face toward {@code at} when {@code face} is given,
     * which then gets that face), or null.
     */
    private static BlockPos worksNear(ServerLevel level, BlockPos at, int r, Direction[] face) {
        var rnd = level.getRandom();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int i = 0; i < 80; i++) {
            m.set(at.getX() + rnd.nextInt(2 * r + 1) - r, at.getY() + rnd.nextInt(7) - 2, at.getZ() + rnd.nextInt(2 * r + 1) - r);
            BlockState s = level.getBlockState(m);
            if (face == null) {
                if (HiveWorks.works(s)) return m.immutable();
                continue;
            }
            if (!s.is(ModBlocks.BLIGHT_GLYPH.get())) continue;
            Direction best = null;
            double bd = 0;
            for (Direction d : Direction.Plane.HORIZONTAL) {
                if (!level.getBlockState(m.relative(d)).isAir()) continue;
                double dot = (at.getX() - m.getX()) * d.getStepX() + (at.getZ() - m.getZ()) * d.getStepZ();
                if (dot > bd) {
                    bd = dot;
                    best = d;
                }
            }
            if (best != null) {
                face[0] = best;
                return m.immutable();
            }
        }
        return null;
    }

    // --- debug (/relicforge blight echo) -------------------------------------------------------------------------

    public static String debug(ServerLevel level, Hives.Hive h, ServerPlayer p, String what) {
        long now = level.getGameTime();
        switch (what) {
            case "render" -> {
                var e = com.jams.relicforge.registry.ModEntities.BLIGHT_RENDERING.get().create(level);
                if (e == null) return "Can't";
                net.minecraft.world.phys.Vec3 at = p.position().add(p.getLookAngle().multiply(4, 0, 4));
                e.moveTo(at.x, p.getY(), at.z);
                e.setup("minecraft:cow", new CompoundTag(), h.aspect.colour);
                level.addFreshEntity(e);
                return "Rendering a cow";
            }
            case "write" -> {
                var hit = p.pick(12, 1, false);
                if (!(hit instanceof net.minecraft.world.phys.BlockHitResult bh) || bh.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK)
                    return "Look at a block";
                List<String> names = new ArrayList<>(List.of(p.getGameProfile().getName()));
                String text = Echo.cutUp(List.copyOf(h.read), h.read.isEmpty() ? names : List.of(), now);
                Direction face = bh.getDirection().getAxis().isVertical() ? p.getDirection().getOpposite() : bh.getDirection();
                ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new BlightWritingPacket(bh.getBlockPos(), face, text, now));
                return "Writing: " + text + " (read " + h.read.size() + " lines)";
            }
            case "sound" -> {
                if (h.heard.isEmpty()) return "It has heard nothing yet";
                replay(level, h, now);
                return "Heard: " + String.join(", ", h.heard);
            }
            case "copy" -> {
                // A copy of you from what it has seen of you so far, printed by you.
                var ways = pattern(h, p.getUUID());
                CompoundTag e = new CompoundTag();
                e.putString("Name", p.getGameProfile().getName());
                e.putUUID("Id", p.getUUID());
                ListTag armour = new ListTag();
                for (ItemStack s : p.getInventory().armor) armour.add(s.copy().save(new CompoundTag()));
                e.put("Armour", armour);
                e.put("Hand", p.getMainHandItem().copyWithCount(1).save(new CompoundTag()));
                e.putLongArray("Route", ways.size() > 0 ? ways.points() : new long[]{p.blockPosition().asLong()});
                e.putByteArray("Flags", ways.size() > 0 ? ways.flags() : new byte[]{com.jams.relicforge.core.blight.works.Pattern.STAND});
                var c = com.jams.relicforge.registry.ModEntities.BLIGHT_COPY.get().create(level);
                if (c == null) return "Can't";
                c.moveTo(p.getX() + 2, p.getY(), p.getZ(), p.getYRot(), 0);
                c.setup(e, h.id, h.aspect.colour);
                level.addFreshEntity(c);
                return "A copy, " + ways.size() + " points learned";
            }
            case "take" -> {
                Tenders.state(h).takeAt = 0;
                return h.placed.size() + " player blocks logged";
            }
            default -> {
                return "render, write, sound, copy or take";
            }
        }
    }
}
