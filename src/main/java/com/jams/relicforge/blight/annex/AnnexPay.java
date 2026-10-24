package com.jams.relicforge.blight.annex;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.artifact.ArtifactNbt;
import com.jams.relicforge.core.artifact.ArtifactGenerator;
import com.jams.relicforge.core.blight.annex.AnnexPlan;
import com.jams.relicforge.core.blight.annex.AnnexRewards;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.item.RelicItem;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.registry.ModItems;
import com.jams.relicforge.stats.StatService;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * What the Annex pays (part 5, step 7; numbers in core {@link AnnexRewards}): each cleared site's prize, at its exit,
 * grown by tier and multiplied by its key's risk pay, all of it haul; the party's Assimilation XP and Renown; Kernel
 * Shards and Models from Constructs; Lattice Ingots; Reclaimed relics off a Vault's shelves, saying whose they were;
 * a banner for a world record.
 */
public final class AnnexPay {
    private AnnexPay() {}

    /** Site {@code s} of region {@code r} is cleared: its prize drops at {@code at} and the party is paid. */
    static void site(ServerLevel annex, Breaches.Region r, int i, AnnexPlan.Site s, BlockPos at) {
        SeededRandom rng = new SeededRandom(Seeds.combine(Seeds.combine(r.seed, r.cell), 0xA77E_0000L + i));
        double pay = com.jams.relicforge.core.blight.annex.KeyRisk.pay(r.riskSet());
        AnnexRewards.Prize p = AnnexRewards.paid(AnnexRewards.base(s.kind(), r.tier, s.main()), pay, rng);
        List<ItemStack> out = new ArrayList<>();
        for (int k = 0; k < p.relics(); k++) out.add(relic(AnnexRewards.rarity(r.tier, rng), rng.nextLong()));
        for (int k = 0; k < p.artifacts(); k++) artifact(rng, AnnexRewards.rarity(r.tier, rng)).ifPresent(out::add);
        for (int k = 0; k < p.reclaimed(); k++) out.add(reclaimed(annex.getServer(), r.tier, rng));
        for (int k = 0; k < p.sigils(); k++) {
            ItemStack sigil = com.jams.relicforge.sigil.SigilDrops.annex(rng.nextLong(), r.tier);
            if (!sigil.isEmpty()) out.add(sigil);
        }
        stacks(out, ModItems.BLIGHT_ICHOR.get(), p.ichor());
        stacks(out, ModItems.HEGEMON_KERNEL_SHARD.get(), p.shards());
        stacks(out, ModItems.LATTICE_INGOT.get(), p.ingots());
        // Grand writs: an Annex site's prize now and then holds a Writ Leaf.
        if (rng.nextDouble() < com.jams.relicforge.rune.WritLeaves.ANNEX_CHANCE) out.add(com.jams.relicforge.rune.WritLeaves.blank());
        Vec3 v = Vec3.atBottomCenterOf(at).add(0, 1.5, 0);
        for (ItemStack st : out) drop(annex, v, st, r.cell);
        annex.playSound(null, at, SoundEvents.PLAYER_LEVELUP, SoundSource.BLOCKS, 2f, 0.6f);
        // The party, wherever it is in the region (or below it), is paid the rest.
        Component msg = Component.translatable("annex.relicforge.site_paid", Component.translatable(s.kind().key()), out.size(),
                String.format(java.util.Locale.ROOT, "%.2f", pay)).withStyle(ChatFormatting.GOLD);
        for (ServerPlayer pl : party(annex.getServer(), r)) {
            StatService.award(pl, p.xp());
            com.jams.relicforge.blight.Ledger.of(annex.getServer()).earn(pl, p.renown());
            pl.sendSystemMessage(msg);
        }
    }

    /** A Construct a player killed in region {@code r}: maybe a Kernel Shard; a Second Mind pays more. */
    static void construct(ServerLevel level, Breaches.Region r, Vec3 at, boolean mind, long seed,
                          @javax.annotation.Nullable com.jams.relicforge.core.blight.hegemon.HegemonGenome genome) {
        SeededRandom rng = new SeededRandom(seed);
        if (mind) {
            List<ItemStack> out = new ArrayList<>();
            stacks(out, ModItems.HEGEMON_KERNEL_SHARD.get(), AnnexRewards.MIND_SHARDS);
            out.add(relic(AnnexRewards.rarity(r.tier + AnnexRewards.MIND_TIERS, rng), rng.nextLong()));
            artifact(rng, AnnexRewards.rarity(r.tier + AnnexRewards.MIND_TIERS, rng)).ifPresent(out::add);
            if (genome != null) out.add(com.jams.relicforge.blight.block.HegemonModelBlock.of(genome)); // a trophy: its Model
            for (ItemStack st : out) drop(level, at, st, r.cell);
            return;
        }
        if (r.shards < AnnexRewards.CONSTRUCT_SHARD_CAP && rng.nextDouble() < AnnexRewards.CONSTRUCT_SHARD) {
            r.shards++;
            Breaches.of(level.getServer()).setDirty();
            drop(level, at, new ItemStack(ModItems.HEGEMON_KERNEL_SHARD.get()), r.cell);
        }
        if (genome != null && rng.nextDouble() < AnnexRewards.CONSTRUCT_MODEL) drop(level, at, com.jams.relicforge.blight.block.HegemonModelBlock.of(genome), r.cell);
    }

    /** A world-record tier cleared: a banner for each of the party, naming the tier. */
    static ItemStack banner(int tier, String party, long day) {
        ItemStack b = new ItemStack(net.minecraft.world.item.Items.BLACK_BANNER);
        net.minecraft.nbt.CompoundTag be = new net.minecraft.nbt.CompoundTag();
        net.minecraft.nbt.ListTag pats = new net.minecraft.nbt.ListTag();
        String[][] p = {{"gra", "3"}, {"cr", "3"}, {"mc", "9"}, {"bo", "15"}};
        for (String[] x : p) {
            net.minecraft.nbt.CompoundTag t = new net.minecraft.nbt.CompoundTag();
            t.putString("Pattern", x[0]);
            t.putInt("Color", Integer.parseInt(x[1]));
            pats.add(t);
        }
        be.put("Patterns", pats);
        b.getOrCreateTag().put("BlockEntityTag", be);
        b.setHoverName(Component.translatable("item.relicforge.annex_banner", tier).withStyle(ChatFormatting.AQUA));
        net.minecraft.nbt.ListTag lore = new net.minecraft.nbt.ListTag();
        lore.add(net.minecraft.nbt.StringTag.valueOf(Component.Serializer.toJson(
                Component.translatable("item.relicforge.annex_banner.line", party, day).withStyle(ChatFormatting.GRAY))));
        b.getOrCreateTagElement("display").put("Lore", lore);
        return b;
    }

    /** The party's players online in region {@code r} or below it. */
    static List<ServerPlayer> party(MinecraftServer server, Breaches.Region r) {
        List<ServerPlayer> out = new ArrayList<>();
        Breaches b = Breaches.of(server);
        for (UUID u : r.party) {
            ServerPlayer pl = server.getPlayerList().getPlayer(u);
            if (pl != null && b.where(pl) == r) out.add(pl);
        }
        return out;
    }

    static ItemStack relic(Rarity rarity, long seed) {
        RelicGenome g = RelicContent.generator().generate(rarity, seed, Set.of());
        return RelicNbt.toStack(g.withLevel(AnnexRewards.LEVEL));
    }

    /** A relic off the Index's shelves: Fabled or better, saying whose it was (a player the Blight took, or this world). */
    static ItemStack reclaimed(MinecraftServer server, int tier, SeededRandom rng) {
        ItemStack st = relic(AnnexRewards.reclaimedRarity(tier, rng), rng.nextLong());
        // Some come off the shelves already touched (step 7c): a quarter at tier 1, up to half.
        if (rng.nextDouble() < com.jams.relicforge.core.rank.Grafts.reclaimedChance(tier)) {
            RelicNbt.fromStack(st).ifPresent(g -> st.getOrCreateTag().put(RelicNbt.ROOT,
                    RelicNbt.write(g.withRank(g.rank().withGraft(com.jams.relicforge.core.rank.Grafts.roll(rng.nextLong()))))));
        }
        List<String> fallen = com.jams.relicforge.blight.Hives.fallen(server);
        String from = !fallen.isEmpty() && rng.nextDouble() < 0.5 ? fallen.get(rng.nextInt(fallen.size()))
                : server.getWorldData().getLevelName();
        RelicItem.setReclaimed(st, from);
        return st;
    }

    /** An artifact of the Blight's (or a bearer's), a rank lower if nothing fits. */
    static Optional<ItemStack> artifact(SeededRandom rng, Rarity rarity) {
        var gen = RelicContent.artifactGenerator();
        for (int down = 0; down < Rarity.values().length; down++) {
            Rarity at = Rarity.values()[Math.max(0, rarity.ordinal() - down)];
            for (ArtifactGenerator.Source src : new ArtifactGenerator.Source[]{ArtifactGenerator.Source.BLIGHT, ArtifactGenerator.Source.BEARER}) {
                var g = gen.generate(rng.nextLong(), ArtifactGenerator.Request.of(at, src));
                if (g.isPresent()) return Optional.of(ArtifactNbt.toStack(g.get()));
            }
        }
        return Optional.empty();
    }

    private static void stacks(List<ItemStack> out, net.minecraft.world.item.Item item, int n) {
        while (n > 0) {
            int k = Math.min(n, item.getMaxStackSize());
            out.add(new ItemStack(item, k));
            n -= k;
        }
    }

    private static void drop(ServerLevel level, Vec3 at, ItemStack st, int cell) {
        Haul.mark(st, cell); // haul like anything else taken here: lost if you die before you're out
        ItemEntity e = new ItemEntity(level, at.x, at.y, at.z, st, (level.random.nextDouble() - 0.5) * 0.2, 0.25, (level.random.nextDouble() - 0.5) * 0.2);
        e.setUnlimitedLifetime();
        e.setGlowingTag(true);
        level.addFreshEntity(e);
    }
}
