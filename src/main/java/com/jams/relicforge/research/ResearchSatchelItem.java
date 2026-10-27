package com.jams.relicforge.research;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.artifact.ArtifactNbt;
import com.jams.relicforge.core.artifact.ArtifactGenerator;
import com.jams.relicforge.core.drop.ChunkBudget;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.research.Grade;
import com.jams.relicforge.core.research.ResearchBag;
import com.jams.relicforge.core.research.RevealRules;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.juice.Juice;
import com.jams.relicforge.item.RelicShardItem;
import com.jams.relicforge.loot.ChunkRelicBudget;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Research (rf398): a Research Satchel, a sealed leather folio the Ledger pays research in. Its seal is in its grade's
 * colour. Opened (use), it gives what {@link ResearchBag} rolls for its grade, themed on its deed: the deed's element
 * leans its relics, shards and artifacts, and the place it happened gives the materials. Each relic and shard spends the
 * chunk budget where the deed was (rf374). It also holds a Research Slip, worth Renown at a Ledger board.
 */
public class ResearchSatchelItem extends Item {
    public static final String GRADE = "Grade", TAGS = "Tags", DEED = "Deed", SEED = "Seed", DIM = "Dim", POS = "Pos";

    public ResearchSatchelItem(Properties p) {
        super(p);
    }

    public static ItemStack create(Grade g, Set<String> tags, String deed, long seed, ServerPlayer at) {
        ItemStack s = new ItemStack(ModItems.RESEARCH_SATCHEL.get());
        CompoundTag t = s.getOrCreateTag();
        t.putString(GRADE, g.id());
        ListTag l = new ListTag();
        for (String x : tags) l.add(StringTag.valueOf(x));
        t.put(TAGS, l);
        if (!deed.isEmpty()) t.putString(DEED, deed);
        t.putLong(SEED, seed);
        if (at != null) {
            t.putString(DIM, at.level().dimension().location().toString());
            t.putLong(POS, at.blockPosition().asLong());
        }
        return s;
    }

    public static Grade grade(ItemStack s) {
        Grade g = s.getTag() == null ? null : Grade.byId(s.getTag().getString(GRADE));
        return g == null ? Grade.NOTE : g;
    }

    static Set<String> tags(ItemStack s) {
        Set<String> out = new LinkedHashSet<>();
        if (s.getTag() != null) for (Tag x : s.getTag().getList(TAGS, Tag.TAG_STRING)) out.add(x.getAsString());
        return out;
    }

    // rf481: the seal is pulled at (hold use) before it gives, longer the better the grade, rustling higher as it goes.

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(player.getItemInHand(hand));
    }

    @Override
    public int getUseDuration(ItemStack stack) {
        return RevealRules.openTicks(grade(stack));
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.NONE; // client.juice.SatchelReveal shakes it in the hand instead
    }

    @Override
    public void onUseTick(Level level, LivingEntity who, ItemStack stack, int left) {
        if (!(who instanceof ServerPlayer p)) return;
        int total = getUseDuration(stack), held = total - left;
        if (held % RevealRules.RUSTLE_EVERY == 0) Juice.sound(p, "satchel_rustle", RevealRules.rustlePitch(held / (double) total), 0.55f);
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity who) {
        if (!(who instanceof ServerPlayer p)) return stack;
        open(p, stack);
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "ledger/satchel");
        stack.shrink(1);
        return stack;
    }

    /** Gives what the satchel holds. */
    static void open(ServerPlayer p, ItemStack stack) {
        Grade g = grade(stack);
        CompoundTag t = stack.getOrCreateTag();
        long seed = t.contains(SEED) ? t.getLong(SEED) : p.getRandom().nextLong();
        SeededRandom r = new SeededRandom(seed);
        ResearchBag bag = ResearchBag.roll(g, r.fork("bag"));
        Set<String> tags = tags(stack);
        String element = "";
        Set<String> affinity = new LinkedHashSet<>();
        for (String x : tags) {
            if (!x.startsWith("element:")) continue;
            affinity.add(x);
            if (element.isEmpty()) element = x.substring("element:".length());
        }
        List<ItemStack> out = new ArrayList<>();
        out.add(RelicShardItem.create(bag.shardRarity(), affinity, bag.shards()));
        SeededRandom mr = r.fork("materials");
        Materials m = Materials.of(tags);
        for (int i = 0; i < bag.materials(); i++) {
            Item item = item(mr.pick(m.common()));
            if (item != null) out.add(new ItemStack(item, mr.nextInt(4, 8)));
        }
        for (int i = 0; i < bag.rareMaterials(); i++) {
            Item item = item(mr.pick(m.rare()));
            if (item != null) out.add(new ItemStack(item, 1));
        }
        SeededRandom rr = r.fork("relics");
        for (Rarity x : bag.relics()) out.add(RelicNbt.toStack(RelicContent.generator().generate(x, rr.nextLong(), affinity)));
        SeededRandom ar = r.fork("artifacts");
        for (Rarity x : bag.artifacts()) {
            long s = ar.nextLong();
            ArtifactGenerator.Request req = ArtifactGenerator.Request.of(x, ArtifactGenerator.Source.FORGE);
            var a = element.isEmpty() ? java.util.Optional.<com.jams.relicforge.core.artifact.ArtifactGenome>empty()
                    : RelicContent.artifactGenerator().generate(s, req.element(element));
            if (a.isEmpty()) a = RelicContent.artifactGenerator().generate(s, req);
            a.map(ArtifactNbt::toStack).ifPresent(out::add);
        }
        // Sundries (design v2.1): now and then one, more often and better in a better satchel (a Breakthrough's may keep its uses).
        SeededRandom sr = r.fork("sundry");
        if (sr.nextDouble() < 0.15 + 0.1 * g.ordinal()) {
            Rarity sx = g.atLeast(Grade.BREAKTHROUGH) ? Rarity.RARE : g.atLeast(Grade.FINDING) ? Rarity.UNCOMMON : Rarity.COMMON;
            out.add(com.jams.relicforge.sundry.SundryNbt.toStack(com.jams.relicforge.sundry.Sundries.found(sx, sr.nextLong(), affinity,
                    com.jams.relicforge.core.artifact.Quality.PLAIN, "")));
        }
        out.add(ResearchSlipItem.create(g));
        spend(p, t, bag);
        Juice.reveal(p, g.ordinal(), out); // before giving: giving can merge the stacks away
        for (ItemStack x : out) Research.give(p, x);
        // The flourish: papers fan out, the seal breaks.
        ServerLevel level = p.serverLevel();
        level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(Items.PAPER)), p.getX(), p.getEyeY() - 0.3, p.getZ(),
                10 + 4 * g.ordinal(), 0.25, 0.15, 0.25, 0.12);
        level.sendParticles(ParticleTypes.ENCHANT, p.getX(), p.getEyeY(), p.getZ(), 20 + 10 * g.ordinal(), 0.4, 0.4, 0.4, 0.6);
        if (g.atLeast(Grade.DISCOVERY)) level.sendParticles(ParticleTypes.WAX_ON, p.getX(), p.getEyeY() - 0.2, p.getZ(), 12, 0.3, 0.2, 0.3, 0.05);
        // Onlookers hear the leather give; the opener hears the seal and the cards (client.juice.SatchelReveal).
        level.playSound(p, p.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1f, 0.8f);
        level.playSound(p, p.blockPosition(), SoundEvents.ARMOR_EQUIP_LEATHER, SoundSource.PLAYERS, 0.8f, 1.2f);
    }

    /** Each relic and shard spends the chunk budget where the deed happened (or where it's opened, for owed bags). */
    private static void spend(ServerPlayer p, CompoundTag t, ResearchBag bag) {
        ServerLevel level = p.serverLevel();
        BlockPos pos = p.blockPosition();
        if (t.contains(DIM)) {
            ResourceLocation rl = ResourceLocation.tryParse(t.getString(DIM));
            ServerLevel at = rl == null ? null : p.server.getLevel(ResourceKey.create(Registries.DIMENSION, rl));
            if (at != null) {
                level = at;
                pos = BlockPos.of(t.getLong(POS));
            }
        }
        double cost = bag.relics().size() * ChunkBudget.RELIC + bag.shards() * ChunkBudget.SHARD;
        ChunkRelicBudget.spend(level, pos, cost);
    }

    @Nullable
    private static Item item(String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        Item i = rl == null ? null : ForgeRegistries.ITEMS.getValue(rl);
        return i == null || i == Items.AIR ? null : i;
    }

    /** The place's materials for a bag: what a satchel of research done there carries. */
    record Materials(List<String> common, List<String> rare) {
        static final Map<String, Materials> BY_TAG = Map.of(
                "blight", new Materials(List.of("relicforge:blight_ichor"), List.of("relicforge:blight_ichor", "relicforge:sigil_stone")),
                "abyss", new Materials(List.of("relicforge:facsimile_scale", "relicforge:facsimile_fin", "relicforge:facsimile_gill"),
                        List.of("relicforge:leviathan_baleen")),
                "backrooms", new Materials(List.of("relicforge:ceiling_tile_scrap", "relicforge:facsimile_sinew", "relicforge:facsimile_plate"),
                        List.of("relicforge:lane_rope_float", "relicforge:headlight_lens", "relicforge:pressure_gauge", "relicforge:hotel_room_key",
                                "relicforge:mannequin_hand", "relicforge:library_card", "relicforge:locker_key")),
                "nether", new Materials(List.of("minecraft:quartz", "minecraft:gold_ingot", "minecraft:blaze_rod"), List.of("minecraft:netherite_scrap")),
                "end", new Materials(List.of("minecraft:ender_pearl", "minecraft:chorus_fruit"), List.of("minecraft:shulker_shell")));
        static final Materials DEFAULT = new Materials(List.of("minecraft:iron_ingot", "minecraft:gold_ingot", "minecraft:copper_ingot",
                "minecraft:amethyst_shard", "relicforge:facsimile_tooth", "relicforge:facsimile_rib"), List.of("minecraft:diamond", "minecraft:emerald"));

        static Materials of(Set<String> tags) {
            for (String k : List.of("blight", "abyss", "backrooms", "nether", "end")) if (tags.contains(k)) return BY_TAG.get(k);
            return DEFAULT;
        }
    }

    @Override
    public Component getName(ItemStack stack) {
        Grade g = grade(stack);
        return Component.translatable("item.relicforge.research_satchel.graded", Component.translatable(g.langKey()))
                .withStyle(s -> s.withColor(g.colour & 0xFFFFFF));
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
        CompoundTag t = stack.getTag();
        if (t != null && t.contains(DEED)) tip.add(Writeups.of(t.getString(DEED)).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        else tip.add(Component.translatable("item.relicforge.research_satchel.owed").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        tip.add(Component.translatable("item.relicforge.research_satchel.use").withStyle(ChatFormatting.DARK_GRAY));
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return grade(stack).atLeast(Grade.BREAKTHROUGH);
    }
}
