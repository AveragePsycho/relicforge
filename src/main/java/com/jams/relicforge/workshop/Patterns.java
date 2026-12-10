package com.jams.relicforge.workshop;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.block.forge.PatternBenchBlockEntity;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.item.BlueprintItem;
import com.jams.relicforge.item.MoldItem;
import com.jams.relicforge.network.BenchOpenPacket;
import com.jams.relicforge.network.ModNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;

/**
 * rf750 (forging rework): the Pattern Bench. Pressing a mold takes {@link #CLAY} clay balls. Use the bench holding a
 * blueprint and its base's mold is pressed at once (the blueprint goes into the clay and is spent, and that mold is
 * broken out of its casting). Use it otherwise and it shows what it can press: every artifact kind, then any pattern the
 * bench has learned.
 *
 * <p>Learned patterns (the relic half of the rework: delivery-lean matrix patterns found in the wild) are taught with
 * {@link #learn} and pressed by whoever registered their prefix with {@link #presser} ("matrix:" for example).
 */
public final class Patterns {
    private Patterns() {}

    public static final int CLAY = 4;
    private static final double REACH_SQR = 8 * 8;

    /** Pattern id prefix to what pressing it makes (null when it can't be made now). */
    private static final Map<String, BiFunction<ServerPlayer, String, ItemStack>> PRESSERS = new LinkedHashMap<>();

    /** Patterns every bench can press without learning them (a blank relic matrix). */
    private static final List<String> ALWAYS = new ArrayList<>();

    static {
        // Relic forging rework: relic matrices. A blank one is always there; a lean's comes from a found pattern.
        presser(com.jams.relicforge.core.workshop.Matrix.PREFIX, (player, id) -> {
            String lean = com.jams.relicforge.core.workshop.Matrix.fromPattern(id);
            return lean == null ? null : com.jams.relicforge.item.MatrixItem.create(lean);
        });
        ALWAYS.add(com.jams.relicforge.core.workshop.Matrix.pattern(com.jams.relicforge.core.workshop.Matrix.BLANK));
        ALWAYS.add(com.jams.relicforge.core.workshop.Matrix.pattern(com.jams.relicforge.core.workshop.Matrix.SUNDRY)); // R13 A
    }

    /** Registers what pressing a learned pattern whose id starts with {@code prefix} makes. */
    public static void presser(String prefix, BiFunction<ServerPlayer, String, ItemStack> make) {
        PRESSERS.put(prefix, make);
    }

    /** Teaches the bench at {@code pos} a pattern; false if there's no bench there or it knew it already. */
    public static boolean learn(Level level, BlockPos pos, String id) {
        return level.getBlockEntity(pos) instanceof PatternBenchBlockEntity bench && bench.learn(id);
    }

    /** The patterns the bench at {@code pos} has learned (empty if there's none). */
    public static List<String> learned(Level level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof PatternBenchBlockEntity bench ? new ArrayList<>(bench.learned()) : List.of();
    }

    public static void use(ServerPlayer player, BlockPos pos) {
        ServerLevel level = player.serverLevel();
        if (!(level.getBlockEntity(pos) instanceof PatternBenchBlockEntity bench)) return;
        // Relic forging rework (R3, Jams): a matrix pattern found in the wild is taught to the bench and spent.
        String taught = com.jams.relicforge.item.MatrixPatternItem.lean(player.getMainHandItem());
        if (taught != null) {
            if (bench.learn(com.jams.relicforge.core.workshop.Matrix.pattern(taught))) {
                if (!player.isCreative()) player.getMainHandItem().shrink(1);
                level.playSound(null, pos, SoundEvents.BOOK_PAGE_TURN, SoundSource.BLOCKS, 1f, 0.8f);
                level.playSound(null, pos, SoundEvents.VILLAGER_WORK_CARTOGRAPHER, SoundSource.BLOCKS, 0.8f, 1f);
            } else {
                level.playSound(null, pos, SoundEvents.WOOD_HIT, SoundSource.BLOCKS, 0.6f, 0.5f);
            }
            return;
        }
        String base = BlueprintItem.base(player.getMainHandItem());
        if (!base.isEmpty()) {
            var b = RelicContent.artifacts().base(base).orElse(null);
            if (b == null) return;
            if (!clay(player)) return;
            if (!BlueprintItem.take(player, base)) return;
            pressed(player, pos, MoldItem.create(b.kind(), base));
            return;
        }
        List<String> patterns = new ArrayList<>();
        for (ArtifactKind k : ArtifactKind.values()) {
            // Assemblies step 4: a frame's size is pressed into its mold (a sidearm, a long gun, a heavy frame)
            if (k == ArtifactKind.LOCKWORK) for (com.jams.relicforge.core.assembly.FrameSize f : com.jams.relicforge.core.assembly.FrameSize.values())
                patterns.add(k.id() + "_" + f.id());
            else patterns.add(k.id());
        }
        for (String a : ALWAYS) if (!patterns.contains(a)) patterns.add(a);
        for (String l : bench.learned()) if (!patterns.contains(l)) patterns.add(l);
        patterns.addAll(Components.patterns()); // Assemblies: component molds, always known
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new BenchOpenPacket(pos, patterns, carried(player)));
    }

    /** The bench's screen asks for a pattern to be pressed. */
    public static void press(ServerPlayer player, BlockPos pos, String id) {
        ServerLevel level = player.serverLevel();
        if (player.distanceToSqr(Vec3.atCenterOf(pos)) > REACH_SQR || !(level.getBlockEntity(pos) instanceof PatternBenchBlockEntity bench)) return;
        ItemStack made = id.startsWith(Components.PREFIX) ? Components.press(player, pos, id) : make(player, bench, id);
        if (made == null || made.isEmpty()) return;
        if (!clay(player)) return;
        pressed(player, pos, made);
    }

    @Nullable
    private static ItemStack make(ServerPlayer player, PatternBenchBlockEntity bench, String id) {
        ArtifactKind kind = ArtifactKind.byId(id);
        if (kind != null && kind != ArtifactKind.LOCKWORK) return MoldItem.create(kind, "");
        String frame = frameBase(id);
        if (frame != null) return MoldItem.create(ArtifactKind.LOCKWORK, frame);
        if (!bench.learned().contains(id) && !ALWAYS.contains(id)) return null;
        for (Map.Entry<String, BiFunction<ServerPlayer, String, ItemStack>> e : PRESSERS.entrySet()) {
            if (id.startsWith(e.getKey())) return e.getValue().apply(player, id);
        }
        return null;
    }

    /** A frame pattern's base ("lockwork_heavy"), or null if {@code id} isn't one. */
    @Nullable
    static String frameBase(String id) {
        for (ArtifactKind k : ArtifactKind.values()) {
            if (!k.frame() || !id.startsWith(k.id() + "_")) continue;
            if (com.jams.relicforge.core.assembly.FrameSize.byId(id.substring(k.id().length() + 1)) != null) return id;
        }
        return null;
    }

    private static void pressed(ServerPlayer player, BlockPos pos, ItemStack mold) {
        if (!player.getInventory().add(mold)) player.drop(mold, false);
        ServerLevel level = player.serverLevel();
        level.playSound(null, pos, SoundEvents.MUD_PLACE, SoundSource.BLOCKS, 1f, 0.9f);
        level.playSound(null, pos, SoundEvents.WOOD_HIT, SoundSource.BLOCKS, 0.6f, 0.7f);
    }

    private static int carried(ServerPlayer player) {
        Inventory inv = player.getInventory();
        int n = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) if (inv.getItem(i).is(Items.CLAY_BALL)) n += inv.getItem(i).getCount();
        return n;
    }

    /** Takes the clay for one mold (free in creative); refuses when the smith carries too little. */
    private static boolean clay(ServerPlayer player) {
        if (player.isCreative()) return true;
        if (carried(player) < CLAY) {
            com.jams.relicforge.juice.Juice.refused(player, Component.translatable("workshop.relicforge.bench.clay", CLAY)
                    .withStyle(net.minecraft.ChatFormatting.YELLOW));
            return false;
        }
        Inventory inv = player.getInventory();
        int n = CLAY;
        for (int i = 0; i < inv.getContainerSize() && n > 0; i++) {
            ItemStack s = inv.getItem(i);
            if (!s.is(Items.CLAY_BALL)) continue;
            int k = Math.min(n, s.getCount());
            s.shrink(k);
            n -= k;
        }
        inv.setChanged();
        return true;
    }
}
