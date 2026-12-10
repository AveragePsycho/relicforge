package com.jams.relicforge.workshop;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.assembly.Cut;
import com.jams.relicforge.core.assembly.Part;
import com.jams.relicforge.core.assembly.PartKind;
import com.jams.relicforge.core.assembly.Runes;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rune.RuneDef;
import com.jams.relicforge.core.visual.StationMove;
import com.jams.relicforge.core.workshop.JobKind;
import com.jams.relicforge.core.workshop.RuneScript;
import com.jams.relicforge.core.workshop.Stage;
import com.jams.relicforge.core.workshop.StationLevel;
import com.jams.relicforge.item.ComponentItem;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.StageLeavePacket;
import com.jams.relicforge.network.StageOpenPacket;
import com.jams.relicforge.network.StageResultPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Assemblies step 2: the Inlay Bench's work on components (Q6, Q10 A).
 *
 * <ul>
 *   <li>Held with a free groove: pick one of the runes a component takes, then draw it on the slate as a forged
 *       piece's runes are drawn ({@link RuneScript}). How it's drawn is how strong the cut is; a broken rune still sits
 *       in its groove, barely holding, and strains the frame a little.</li>
 *   <li>A gold ingot held: cut an empty Enchant Seat (its grooves by the bench's level).</li>
 *   <li>An empty Enchant Seat held, an enchanted book in the other hand: the book's enchantment is lifted into the
 *       seat, and the book is spent.</li>
 * </ul>
 */
public final class ComponentRunes {
    private ComponentRunes() {}

    /** In the open packet's options: a rune is being cut into the held component. */
    public static final String TAG = "@cut";
    /** A rune drawn faster than this many ticks is not believed. */
    static final int LEAST = 16;

    private record Pending(BlockPos pos, String rune, String shape, long openedAt, com.jams.relicforge.core.workshop.Rig rig) {}

    private static final Map<UUID, Pending> PENDING = new ConcurrentHashMap<>();

    /** A use of the Inlay Bench with no workpiece in hand: true if it was a component's (handled here). */
    public static boolean use(ServerPlayer player, BlockPos pos) {
        ItemStack held = player.getMainHandItem();
        ServerLevel level = player.serverLevel();
        int lvl = Math.max(1, Stations.level(level, pos));
        if (held.is(Items.GOLD_INGOT) && player.isShiftKeyDown()) {
            // a seat is cut from gold (sneaking, so a smith carrying gold for other work isn't caught by it)
            if (!player.isCreative()) held.shrink(1);
            give(player, Components.seat(lvl, player.getGameProfile().getName()));
            level.playSound(null, pos, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 0.8f, 1.4f);
            StationFx.play(level, StationMove.STRIKE_GOOD, StationFx.colour(null), Vec3.atCenterOf(pos).add(0, 0.6, 0));
            return true;
        }
        Part part = ComponentItem.read(held);
        if (part == null) return false;
        if (part.kind() == PartKind.SEAT && part.material().isEmpty()) {
            ItemStack book = player.getOffhandItem();
            Part lifted = Components.lift(part, book);
            if (lifted == null) {
                WorkshopService.refuseShared(player, Component.translatable("workshop.relicforge.assembly.no_book"));
                return true;
            }
            if (held.getCount() > 1) {
                held.shrink(1);
                give(player, ComponentItem.create(lifted));
            } else {
                ComponentItem.write(held, lifted);
            }
            if (!player.isCreative()) book.shrink(1);
            level.playSound(null, pos, SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.BLOCKS, 0.9f, 1.1f);
            StationFx.play(level, StationMove.STRIKE_PERFECT, StationFx.colour(null), Vec3.atCenterOf(pos).add(0, 0.6, 0));
            return true;
        }
        if (!part.kind().grooved() || part.runes().size() >= part.grooves()) {
            WorkshopService.refuseShared(player, Component.translatable("workshop.relicforge.assembly.no_groove"));
            return true;
        }
        List<String> runes = new ArrayList<>(Runes.COMPONENT);
        runes.removeIf(r -> RelicContent.runes().get(r) == null || !part.cuttable(r));
        java.util.Collections.sort(runes);
        if (runes.isEmpty()) return false;
        List<Component> opts = new ArrayList<>();
        for (String r : runes) opts.add(Component.translatable("rune.relicforge.name." + r));
        com.jams.relicforge.evolve.Choices.ask(player, Component.translatable("screen.relicforge.make.rune"), opts, i -> {
            if (!Components.near(player, pos) || ComponentItem.read(player.getMainHandItem()) == null) return;
            open(player, pos, runes.get(i), lvl);
        });
        return true;
    }

    private static void open(ServerPlayer player, BlockPos pos, String rune, int lvl) {
        RuneDef d = RelicContent.runes().get(rune);
        if (d == null) return;
        ServerLevel level = player.serverLevel();
        com.jams.relicforge.core.workshop.Rig rig = Stations.rig(level, pos);
        boolean known = WorkshopEvents.knownRunes(player).contains(rune);
        RuneScript.Glyph g = new RuneScript.Glyph(0, d.id(), d.clause().id(), d.shape(), RuneScript.Mode.GUIDED, known);
        long seed = Seeds.combine(level.getGameTime(), player.getUUID().getLeastSignificantBits());
        PENDING.put(player.getUUID(), new Pending(pos.immutable(), rune, d.shape(), level.getGameTime(), rig));
        List<String> options = List.of(TAG, String.valueOf(lvl));
        List<List<StageOpenPacket.Choice>> choices = List.of(List.of());
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new StageOpenPacket(pos, Stage.INSCRIBE, false,
                StationLevel.window(lvl), seed, 0, List.of(), options, choices, 1.0, JobKind.ARTIFACT.ordinal(), Rarity.COMMON.ordinal(),
                List.of(), List.of(g.encode()), false, "none", rig.station().isEmpty() ? "" : rig.encode()));
    }

    /** The slate's result: true if it was a component's cut (handled here). */
    public static boolean result(ServerPlayer player, StageResultPacket msg) {
        Pending p = PENDING.get(player.getUUID());
        if (p == null || !p.pos.equals(msg.pos()) || msg.stage() != Stage.INSCRIBE) return false;
        PENDING.remove(player.getUUID());
        if (!Components.near(player, p.pos)) return true;
        ItemStack held = player.getMainHandItem();
        Part part = ComponentItem.read(held);
        if (part == null || !part.cuttable(p.rune)) return true;
        RuneDef d = RelicContent.runes().get(p.rune);
        if (d == null) return true;
        RuneScript.Glyph g = new RuneScript.Glyph(0, d.id(), d.clause().id(), d.shape(), RuneScript.Mode.GUIDED, true);
        RuneScript.Drawn drawn = msg.runes().isEmpty() ? null : RuneScript.Drawn.decode(msg.runes().get(0));
        long took = player.level().getGameTime() - p.openedAt;
        RuneScript.Mark m = RuneScript.mark(g, drawn, RuneScript.Desk.of(p.rig), false);
        double strength = m.broken() ? RuneScript.BROKEN : m.strength();
        if (took < LEAST / 2) strength = RuneScript.BROKEN; // not drawn by a hand
        if (!m.broken()) WorkshopEvents.drewRune(player, p.rune);
        Part cut = part.cut(new Cut(p.rune, strength));
        if (held.getCount() > 1) {
            held.shrink(1);
            give(player, ComponentItem.create(cut));
        } else {
            ComponentItem.write(held, cut);
        }
        ServerLevel level = player.serverLevel();
        level.playSound(null, p.pos, m.broken() ? SoundEvents.ITEM_BREAK : SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.7f,
                m.over() ? 1.5f : 1.1f);
        StationFx.play(level, m.broken() ? StationMove.STRIKE_GOOD : StationMove.STRIKE_PERFECT, StationFx.colour(null),
                Vec3.atCenterOf(p.pos).add(0, 0.6, 0));
        return true;
    }

    /** The slate was left: nothing is cut, nothing is lost. */
    public static boolean leave(ServerPlayer player, StageLeavePacket msg) {
        Pending p = PENDING.get(player.getUUID());
        if (p == null || !p.pos.equals(msg.pos()) || msg.stage() != Stage.INSCRIBE) return false;
        PENDING.remove(player.getUUID());
        return true;
    }

    public static void forget(UUID player) {
        PENDING.remove(player);
    }

    private static void give(ServerPlayer player, ItemStack s) {
        if (!player.getInventory().add(s)) player.drop(s, false);
    }
}
