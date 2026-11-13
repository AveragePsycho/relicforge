package com.jams.relicforge.workshop;

import com.jams.relicforge.artifact.ArtifactNbt;
import com.jams.relicforge.block.forge.SoulFontBlockEntity;
import com.jams.relicforge.core.artifact.ArtifactGenome;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.workshop.SoulRules;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.HoeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PickaxeItem;
import net.minecraft.world.item.ShovelItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TridentItem;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * rf750 (forging rework): the Soul Font's sacrifice. Any artifact, a Lattice Ingot (a wild soul that fits any piece, at
 * Fabled), or a vanilla (or other mod's) sword, tool, bow, trident or piece of armour, read as the nearest artifact kind
 * at Common, or Uncommon when it's enchanted.
 */
public final class SoulFont {
    private SoulFont() {}

    /** What a sacrifice is: the kind it counts as (null for a wild soul), its rank, and its affixes (an artifact's). */
    public record Soul(@Nullable ArtifactKind kind, Rarity rank, boolean wild, List<ArtifactGenome.Affix> affixes, List<String> elements) {}

    @Nullable
    public static Soul read(ItemStack stack) {
        if (stack.isEmpty()) return null;
        var g = ArtifactNbt.fromStack(stack);
        if (g.isPresent()) {
            ArtifactGenome a = g.get();
            List<String> el = new ArrayList<>();
            if (!a.element().isEmpty()) el.add(a.element());
            for (ArtifactGenome.Affix x : a.affixes()) if (!x.element().isEmpty() && !el.contains(x.element())) el.add(x.element());
            return new Soul(a.kind(), a.rarity(), false, a.affixes(), el);
        }
        if (stack.is(ModItems.LATTICE_INGOT.get())) return new Soul(null, Rarity.FABLED, true, List.of(), List.of());
        ArtifactKind k = outsideKind(stack);
        if (k == null) return null;
        return new Soul(k, SoulRules.outsideRank(stack.isEnchanted()), false, List.of(), List.of());
    }

    /** The artifact kind a vanilla piece of gear counts as, or null if it isn't gear. */
    @Nullable
    public static ArtifactKind outsideKind(ItemStack stack) {
        var item = stack.getItem();
        if (item instanceof SwordItem) return ArtifactKind.BLADE;
        if (item instanceof AxeItem) return ArtifactKind.HATCHET;
        if (item instanceof PickaxeItem) return ArtifactKind.PICKAXE;
        if (item instanceof ShovelItem) return ArtifactKind.SHOVEL;
        if (item instanceof HoeItem) return ArtifactKind.HOE;
        if (item instanceof BowItem || item instanceof CrossbowItem) return ArtifactKind.BOW;
        if (item instanceof TridentItem) return ArtifactKind.SPEAR;
        if (item instanceof ArmorItem a) {
            EquipmentSlot slot = a.getEquipmentSlot();
            return switch (slot) {
                case HEAD -> ArtifactKind.HELMET;
                case CHEST -> ArtifactKind.CHESTPLATE;
                case LEGS -> ArtifactKind.LEGGINGS;
                case FEET -> ArtifactKind.BOOTS;
                default -> null;
            };
        }
        return null;
    }

    /** Whether the font would take this at all (it's gear, an artifact, or a Lattice Ingot). */
    public static boolean takes(ItemStack stack) {
        return read(stack) != null;
    }

    /**
     * Laying a sacrifice on the font, or (sneaking, empty-handed) taking it back. True when the use was that.
     */
    public static boolean tend(ServerPlayer player, BlockPos pos) {
        ServerLevel level = player.serverLevel();
        if (!(level.getBlockEntity(pos) instanceof SoulFontBlockEntity font)) return false;
        ItemStack held = player.getMainHandItem();
        if (held.isEmpty() && player.isShiftKeyDown()) {
            // The last one laid comes back first.
            int slot = !font.get(1).isEmpty() ? 1 : 0;
            ItemStack laid = font.get(slot);
            if (laid.isEmpty()) return false;
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, laid);
            font.set(slot, ItemStack.EMPTY);
            level.playSound(null, pos, com.jams.relicforge.registry.ModSounds.forge("soul"), SoundSource.BLOCKS, 0.8f, 1.2f);
            return true;
        }
        if (held.isEmpty() || WorkpieceNbt.is(held) || !takes(held)) return false;
        // rf758: a full 5x5 rim takes a second sacrifice beside the first; otherwise the new one swaps the old out.
        boolean second = !font.get(0).isEmpty() && font.get(1).isEmpty()
                && SoulRules.sacrifices(Stations.rig(level, pos).size()) > 1;
        int slot = second ? 1 : !font.get(0).isEmpty() && !font.get(1).isEmpty() ? 1 : 0;
        ItemStack laid = font.get(slot);
        font.set(slot, held.split(1));
        if (!laid.isEmpty() && !player.getInventory().add(laid)) player.drop(laid, false);
        level.playSound(null, pos, com.jams.relicforge.registry.ModSounds.forge("soul"), SoundSource.BLOCKS, 1f, second ? 0.9f : 0.7f);
        level.playSound(null, pos, SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.BLOCKS, 0.6f, 1.1f);
        return true;
    }

    /** The sacrifice on the font at {@code pos} (empty if none). */
    public static ItemStack laid(ServerLevel level, BlockPos pos) {
        return laid(level, pos, 0);
    }

    /**
     * rf758: the sacrifice in {@code slot} (0 the first, 1 the second). The second only counts while the rim is still a
     * full 5x5; a smaller rim leaves it lying on the font unused.
     */
    public static ItemStack laid(ServerLevel level, BlockPos pos, int slot) {
        if (!(level.getBlockEntity(pos) instanceof SoulFontBlockEntity font)) return ItemStack.EMPTY;
        if (slot > 0 && SoulRules.sacrifices(Stations.rig(level, pos).size()) <= slot) return ItemStack.EMPTY;
        return font.get(slot);
    }

    /** The sacrifices are taken by the binding (only the ones that counted). */
    public static void consume(ServerLevel level, BlockPos pos) {
        if (!(level.getBlockEntity(pos) instanceof SoulFontBlockEntity font)) return;
        boolean both = SoulRules.sacrifices(Stations.rig(level, pos).size()) > 1;
        font.set(0, ItemStack.EMPTY);
        if (both) font.set(1, ItemStack.EMPTY);
    }

    /** The binding's rings: the piece's elements and the sacrifice's, at least two (padded from the seed). */
    public static List<String> rings(List<String> piece, @Nullable Soul soul, long seed) {
        return rings(piece, soul, null, seed);
    }

    /** rf758: the rings with a second sacrifice's elements too (still at most four). */
    public static List<String> rings(List<String> piece, @Nullable Soul soul, @Nullable Soul second, long seed) {
        List<String> out = new ArrayList<>();
        for (String e : piece) if (!out.contains(e)) out.add(e);
        if (soul != null) for (String e : soul.elements()) if (!out.contains(e)) out.add(e);
        if (second != null) for (String e : second.elements()) if (!out.contains(e)) out.add(e);
        List<String> pool = new ArrayList<>(com.jams.relicforge.core.element.ElementBook.all());
        pool.removeAll(out);
        SeededRandom r = new SeededRandom(seed).fork("soul-rings");
        while (out.size() < 2 && !pool.isEmpty()) out.add(pool.remove(r.nextInt(pool.size())));
        while (out.size() > 4) out.remove(out.size() - 1);
        return out;
    }
}
