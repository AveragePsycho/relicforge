package com.jams.relicforge.loot;

import com.google.common.base.Suppliers;
import com.jams.relicforge.RelicContent;
import com.jams.relicforge.artifact.ArtifactNbt;
import com.jams.relicforge.config.ServerConfig;
import com.jams.relicforge.core.artifact.ArtifactGenerator;
import com.jams.relicforge.core.drop.ChestLoot;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.item.RelicShardItem;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.loot.IGlobalLootModifier;
import net.minecraftforge.common.loot.LootModifier;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Relics, artifacts, shards, utility artifacts and blueprints in chests, every mod's included (rf364). Which chests and how good
 * they are come from the chest tiers ({@link ChestLootData}, {@code data/relicforge/relicforge_chest_loot/}); the
 * server's {@code [loot]} config turns it off or scales the odds. Only chest-like rolls count: a roll with a position and
 * no block, tool, damage or non-player entity behind it (chests, barrels, chest minecarts, Lootr's per-player chests).
 */
public class ChestLootModifier extends LootModifier {
    public static final Supplier<Codec<ChestLootModifier>> CODEC = Suppliers.memoize(() -> RecordCodecBuilder.create(inst ->
            codecStart(inst).apply(inst, ChestLootModifier::new)));

    public ChestLootModifier(LootItemCondition[] conditions) {
        super(conditions);
    }

    @Override
    protected @NotNull ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> loot, LootContext context) {
        if (!ServerConfig.chestLoot()) return loot;
        if (context.hasParam(LootContextParams.BLOCK_STATE) || context.hasParam(LootContextParams.TOOL)
                || context.hasParam(LootContextParams.DAMAGE_SOURCE)) return loot;
        Entity e = context.getParamOrNull(LootContextParams.THIS_ENTITY);
        if (e != null && !(e instanceof Player)) return loot;
        Vec3 origin = context.getParamOrNull(LootContextParams.ORIGIN);
        if (origin == null) return loot;
        String table = context.getQueriedLootTableId().toString();
        String path = context.getQueriedLootTableId().getPath();
        if (path.startsWith("entities/") || path.startsWith("blocks/") || path.startsWith("gameplay/")
                || path.startsWith("archaeology/")) return loot;

        // Nether/End step 7: a bastion's treasure keeps a Hoard, one relic for each player who opens it (plenum.Piglins).
        if (com.jams.relicforge.plenum.Piglins.hoardTable(table) && e instanceof net.minecraft.server.level.ServerPlayer sp)
            loot.add(com.jams.relicforge.plenum.Piglins.rolled(context.getLevel(), BlockPos.containing(origin), sp));
        // Secrets step 6: now and then a page torn from the building's files, a clue on it.
        ItemStack cluePage = com.jams.relicforge.secret.Clues.page(context.getLevel(), context.getRandom());
        if (cluePage != null) loot.add(cluePage);
        Optional<ChestLoot.Resolved> r = resolve(context.getLevel(), BlockPos.containing(origin), table);
        if (r.isEmpty()) return loot;
        loot.addAll(stacks(r.get(), context.getRandom(), ServerConfig.chestLootMultiplier()));
        // Assemblies (Q14 A): a scavenged component now and then, more often in Vaults and the Backrooms.
        String where = table + " " + context.getLevel().dimension().location();
        if (context.getRandom().nextDouble() < Math.min(0.5, com.jams.relicforge.workshop.Components.scavengeChance(where) * ServerConfig.chestLootMultiplier()))
            loot.add(com.jams.relicforge.workshop.Components.scavenged(context.getRandom().nextLong()));
        // Sundries (design v2.1): rolled apart, a Backrooms level's own stock among its set pieces.
        SeededRandom srng = new SeededRandom(context.getRandom().nextLong());
        ChestLoot.rollSundry(r.get().tier(), srng, ServerConfig.chestLootMultiplier()).ifPresent(rank -> loot.add(
                com.jams.relicforge.sundry.SundryNbt.toStack(com.jams.relicforge.sundry.Sundries.found(rank, srng.nextLong(), r.get().affinity(),
                        com.jams.relicforge.core.artifact.Quality.PLAIN, com.jams.relicforge.sundry.Sundries.where(context.getLevel())))));
        return loot;
    }

    /** What the chest at this spot rolling this table counts as, structures and dimension included. */
    public static Optional<ChestLoot.Resolved> resolve(ServerLevel level, BlockPos pos, String table) {
        Registry<Structure> registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        List<Structure> inside = new ArrayList<>();
        List<String> ids = new ArrayList<>();
        for (Structure s : level.structureManager().getAllStructuresAt(pos).keySet()) {
            if (!level.structureManager().getStructureAt(pos, s).isValid()) continue;
            ResourceLocation id = registry.getKey(s);
            if (id == null) continue;
            inside.add(s);
            ids.add(id.toString());
        }
        Predicate<String> inTag = tag -> {
            ResourceLocation rl = ResourceLocation.tryParse(tag);
            if (rl == null) return false;
            TagKey<Structure> key = TagKey.create(Registries.STRUCTURE, rl);
            for (Structure s : inside) if (registry.wrapAsHolder(s).is(key)) return true;
            return false;
        };
        return ChestLootData.rules().resolve(table, ids, inTag, level.dimension().location().toString());
    }

    /** The items one chest roll adds. */
    public static List<ItemStack> stacks(ChestLoot.Resolved r, RandomSource random, double multiplier) {
        List<ItemStack> out = new ArrayList<>();
        SeededRandom rng = new SeededRandom(random.nextLong());
        ChestLoot.roll(r.tier(), rng, multiplier).ifPresent(roll -> {
            switch (roll.kind()) {
                case RELIC -> out.add(RelicNbt.toStack(RelicContent.generator().generate(roll.rarity(), rng.nextLong(), r.affinity())));
                case ARTIFACT -> RelicContent.artifactGenerator()
                        .generate(rng.nextLong(), ArtifactGenerator.Request.of(roll.rarity(), ArtifactGenerator.Source.FORGE))
                        .ifPresent(g -> out.add(ArtifactNbt.toStack(g)));
                case SHARD -> out.add(RelicShardItem.create(roll.rarity(), r.affinity(), roll.count()));
            }
        });
        if (ChestLoot.rollCinder(r.tier(), rng, multiplier)) out.add(new ItemStack(com.jams.relicforge.registry.ModItems.PHOENIX_CINDER.get()));
        // Grand writs: a treasure-tier chest now and then holds a Writ Leaf (written with this world's word when carried).
        if (r.tier().rank() >= 3 && rng.nextDouble() < Math.min(ChestLoot.MAX_CINDER, com.jams.relicforge.rune.WritLeaves.CHEST_CHANCE * multiplier)) {
            out.add(com.jams.relicforge.rune.WritLeaves.blank());
        }
        for (String kind : ChestLoot.rollUtility(r, rng, multiplier)) {
            UtilityLootModifier.chestPiece(kind, random).ifPresent(out::add);
        }
        if (ChestLoot.rollBlueprint(r, rng, multiplier)) {
            var base = com.jams.relicforge.core.workshop.Blueprints.draw(RelicContent.artifacts(),
                    com.jams.relicforge.core.artifact.ArtifactCategory.byId(r.blueprints()), rng);
            if (base != null) out.add(com.jams.relicforge.item.BlueprintItem.create(base.id()));
        }
        if (ChestLoot.rollMatrixPattern(r, rng, multiplier)) out.add(com.jams.relicforge.item.MatrixPatternItem.draw(rng));
        return out;
    }

    @Override
    public Codec<? extends IGlobalLootModifier> codec() {
        return CODEC.get();
    }
}
