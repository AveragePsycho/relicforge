package com.jams.relicforge.archivist.writing;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.artifact.ArtifactNbt;
import com.jams.relicforge.core.archivist.writing.ArtifactWriting;
import com.jams.relicforge.core.archivist.writing.RelicWriting;
import com.jams.relicforge.core.archivist.writing.WritingDraft;
import com.jams.relicforge.core.artifact.ArtifactGenome;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.item.RelicItem;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.network.ModNetwork;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.PacketDistributor;

import java.util.List;
import java.util.Optional;

/**
 * The server side of the Archivist's writing (the finale, section 8). Using Ink or Vellum deals the player a seed for the
 * piece and opens the writing on their screen; the finished draft comes back ({@link WritingSubmitPacket}) and is written
 * only if it was drawn on that seed, the player still holds something to write with, and the rules leave it exactly as
 * sent ({@link RelicWriting#write}, {@link ArtifactWriting#write}). Then one is spent, the piece is given (marked
 * {@link #HAND}), and a new seed is dealt for the next.
 *
 * <p>{@link #reward} is what the finale gives each player who took part (Jams F12 A: 3 Ink and 2 Vellum, plus the
 * trophies); the fight itself decides who that is.
 */
public final class WritingService {
    private WritingService() {}

    /** The stack tag marking a relic or artifact as written with Ink or Vellum. */
    public static final String HAND = "ArchivistHand";
    /** F12 A: what each player who took part is given. */
    public static final int INK_PER_PLAYER = 3, VELLUM_PER_PLAYER = 2;
    /** Audit 2026-10-25 (P1, Q4 A): what a player who wasn't at the fight earns once from a deed after it. */
    public static final int LATE_INK = 1, LATE_VELLUM = 1;

    private static String seedKey(WritingDraft.Kind kind) {
        return "relicforge:writing_seed_" + kind.id();
    }

    /** Kept under Player.PERSISTED_NBT_TAG, which Forge carries over death and the End, so dying deals no fresh seed. */
    private static CompoundTag kept(ServerPlayer player) {
        CompoundTag root = player.getPersistentData();
        if (!root.contains(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG))
            root.put(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG, new CompoundTag());
        return root.getCompound(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG);
    }

    /** The seed the player's next piece of this kind is written on, dealt now if they have none. */
    static long seed(ServerPlayer player, WritingDraft.Kind kind) {
        CompoundTag data = kept(player);
        String key = seedKey(kind);
        if (!data.contains(key)) data.putLong(key, player.getRandom().nextLong() | 1L);
        return data.getLong(key);
    }

    private static void reseed(ServerPlayer player, WritingDraft.Kind kind) {
        kept(player).putLong(seedKey(kind), player.getRandom().nextLong() | 1L);
    }

    static Item material(WritingDraft.Kind kind) {
        return kind == WritingDraft.Kind.RELIC ? WritingRegistry.ORIGINAL_INK.get() : WritingRegistry.VELLUM.get();
    }

    /** How much of this kind's material the player carries. */
    static int count(ServerPlayer player, WritingDraft.Kind kind) {
        Item item = material(kind);
        int n = 0;
        for (ItemStack s : player.getInventory().items) if (s.is(item)) n += s.getCount();
        for (ItemStack s : player.getInventory().offhand) if (s.is(item)) n += s.getCount();
        return n;
    }

    /** Opens the writing on the player's screen. */
    public static void open(ServerPlayer player, WritingDraft.Kind kind) {
        send(player, kind, WritingOpenPacket.State.OPEN);
    }

    private static void send(ServerPlayer player, WritingDraft.Kind kind, WritingOpenPacket.State state) {
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new WritingOpenPacket(kind, seed(player, kind), count(player, kind), state));
    }

    /** A finished draft from the screen. */
    static void submit(ServerPlayer player, WritingDraft draft) {
        WritingDraft.Kind kind = draft.kind();
        if (draft.seed() != seed(player, kind)) {
            send(player, kind, WritingOpenPacket.State.REFUSED);
            return;
        }
        if (count(player, kind) <= 0) {
            player.displayClientMessage(Component.translatable(kind == WritingDraft.Kind.RELIC
                    ? "message.relicforge.writing.no_ink" : "message.relicforge.writing.no_vellum").withStyle(ChatFormatting.RED), true);
            send(player, kind, WritingOpenPacket.State.REFUSED);
            return;
        }
        ItemStack piece;
        Component name;
        RelicGenome claim = null;
        if (kind == WritingDraft.Kind.RELIC) {
            Optional<RelicGenome> relic = new RelicWriting(RelicContent.pool()).write(draft);
            if (relic.isEmpty()) {
                refused(player, kind);
                return;
            }
            piece = RelicNbt.toStack(relic.get());
            claim = relic.get();
            name = Component.literal(relic.get().name()).withStyle(RelicItem.color(relic.get().rarity()));
        } else {
            Optional<ArtifactGenome> artifact = new ArtifactWriting(RelicContent.artifacts()).write(draft);
            if (artifact.isEmpty()) {
                refused(player, kind);
                return;
            }
            piece = ArtifactNbt.toStack(artifact.get());
            com.jams.relicforge.artifact.AlloyBook.made(player, artifact.get().alloy().named()); // rf490
            name = Component.literal(artifact.get().name()).withStyle(RelicItem.color(artifact.get().rarity()));
        }
        if (piece.isEmpty()) {
            refused(player, kind);
            return;
        }
        spend(player, material(kind));
        if (claim != null) com.jams.relicforge.rank.SingularMythics.forged(player.server, claim); // a written Mythic claims its calamity, as a forged one does
        piece.getOrCreateTag().putBoolean(HAND, true);
        give(player, piece);
        if (kind == WritingDraft.Kind.RELIC) com.jams.relicforge.advancement.CodeAdvancements.award(player, "beyond/ink");
        reseed(player, kind);
        player.level().playSound(null, player.blockPosition(), SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.PLAYERS, 0.9f, 0.6f);
        player.level().playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1f, 0.7f);
        player.displayClientMessage(Component.translatable("message.relicforge.writing.written", name).withStyle(ChatFormatting.DARK_AQUA), false);
        send(player, kind, WritingOpenPacket.State.WRITTEN);
    }

    private static void refused(ServerPlayer player, WritingDraft.Kind kind) {
        send(player, kind, WritingOpenPacket.State.REFUSED);
    }

    private static void spend(ServerPlayer player, Item item) {
        for (List<ItemStack> list : List.of(player.getInventory().offhand, player.getInventory().items)) {
            for (ItemStack s : list) {
                if (s.is(item)) {
                    s.shrink(1);
                    return;
                }
            }
        }
    }

    static void give(ServerPlayer player, ItemStack stack) {
        if (!player.getInventory().add(stack) || !stack.isEmpty()) player.drop(stack, false); // add() can take only part of a stack
    }

    /** Whether a relic or artifact was written with Ink or Vellum. */
    public static boolean written(ItemStack stack) {
        return stack.getTag() != null && stack.getTag().getBoolean(HAND);
    }

    /** "In the Archivist's hand", under a written piece's name (RelicItem and ArtifactTooltip call this). */
    public static void handLine(ItemStack stack, List<Component> tooltip) {
        if (written(stack)) tooltip.add(Component.translatable("tooltip.relicforge.archivist_hand").withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.ITALIC));
    }

    /**
     * The finale's rewards for one player who took part (F12 A): {@link #INK_PER_PLAYER} Original Ink,
     * {@link #VELLUM_PER_PLAYER} Vellum, a Shard of the Sun and a Sealed Eye. Call it once per player per world; the Godbox
     * rewinds the world, not this.
     */
    public static void reward(ServerPlayer player) {
        give(player, new ItemStack(WritingRegistry.ORIGINAL_INK.get(), INK_PER_PLAYER));
        give(player, new ItemStack(WritingRegistry.VELLUM.get(), VELLUM_PER_PLAYER));
        give(player, new ItemStack(WritingRegistry.SUN_SHARD_ITEM.get()));
        give(player, new ItemStack(WritingRegistry.SEALED_EYE_ITEM.get()));
        // Grand writs: everyone who saw the finale through takes a Writ Leaf away.
        give(player, com.jams.relicforge.rune.WritLeaves.blank());
        // Sundries (S16 A): a Mainspring, Fabled or better.
        give(player, com.jams.relicforge.sundry.SundryDrops.roll(player, "archivist", 3, com.jams.relicforge.core.relic.Rarity.FABLED));
    }

    /**
     * For a player who joined after the finale (or missed it): {@link #LATE_INK} Original Ink and {@link #LATE_VELLUM}
     * Vellum, once, from a research deed in the world after it (SetPieces.lateDeed). Less than those who fought it get.
     */
    public static void lateReward(ServerPlayer player) {
        give(player, new ItemStack(WritingRegistry.ORIGINAL_INK.get(), LATE_INK));
        give(player, new ItemStack(WritingRegistry.VELLUM.get(), LATE_VELLUM));
        com.jams.relicforge.juice.Juice.banner(player, new ItemStack(WritingRegistry.ORIGINAL_INK.get()).getHoverName().copy(), null, 0x8FD8FF, "banner");
    }
}
