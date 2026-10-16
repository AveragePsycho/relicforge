package com.jams.relicforge.loot;

import com.google.common.base.Suppliers;
import com.jams.relicforge.RelicContent;
import com.jams.relicforge.artifact.ArtifactNbt;
import com.jams.relicforge.bearer.RelicBearer;
import com.jams.relicforge.core.artifact.ArtifactGenerator;
import com.jams.relicforge.core.drop.ChunkBudget;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.entity.MutantFacsimile;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraftforge.common.loot.IGlobalLootModifier;
import net.minecraftforge.common.loot.LootModifier;
import org.jetbrains.annotations.NotNull;

import java.util.function.Supplier;

/**
 * Artifact drops (depth pass, step 3): relic bearers sometimes leave a piece of their own rank
 * (elites more often), Facsimiles a piece made of their own parts more often than not. The
 * Mutant's come from its loot table ({@code relicforge:gameplay/mutant_artifacts}, rolled by the
 * {@code relicforge:roll_artifact} function). Tuning lives in
 * {@code data/relicforge/loot_modifiers/artifact_drops.json}.
 */
public class ArtifactDropModifier extends LootModifier {
    public static final Supplier<Codec<ArtifactDropModifier>> CODEC = Suppliers.memoize(() -> RecordCodecBuilder.create(inst ->
            codecStart(inst)
                    .and(Codec.DOUBLE.optionalFieldOf("bearer_chance", 0.12).forGetter(m -> m.bearerChance))
                    .and(Codec.DOUBLE.optionalFieldOf("elite_bonus", 0.15).forGetter(m -> m.eliteBonus))
                    .and(Codec.DOUBLE.optionalFieldOf("facsimile_chance", 0.3).forGetter(m -> m.facsimileChance))
                    .and(Codec.DOUBLE.optionalFieldOf("looting_bonus", 0.03).forGetter(m -> m.lootingBonus))
                    .apply(inst, ArtifactDropModifier::new)));

    private final double bearerChance, eliteBonus, facsimileChance, lootingBonus;

    public ArtifactDropModifier(LootItemCondition[] conditions, double bearerChance, double eliteBonus, double facsimileChance,
                                double lootingBonus) {
        super(conditions);
        this.bearerChance = bearerChance;
        this.eliteBonus = eliteBonus;
        this.facsimileChance = facsimileChance;
        this.lootingBonus = lootingBonus;
    }

    @Override
    protected @NotNull ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> loot, LootContext context) {
        if (!context.getQueriedLootTableId().getPath().startsWith("entities/")) return loot;
        Entity entity = context.getParamOrNull(LootContextParams.THIS_ENTITY);
        if (entity == null || entity instanceof MutantFacsimile) return loot; // the Mutant's table has its own
        RandomSource random = context.getRandom();
        double looting = lootingBonus * context.getLootingModifier();
        double share = ChunkRelicBudget.killShare(entity); // rf374: farmed chunks give fewer
        if (entity instanceof Facsimile) {
            if (random.nextDouble() < (facsimileChance + looting) * share) {
                ChunkRelicBudget.spendKill(entity, ChunkBudget.ARTIFACT);
                double r = random.nextDouble();
                Rarity rarity = r < 0.5 ? Rarity.COMMON : r < 0.85 ? Rarity.UNCOMMON : Rarity.RARE;
                add(loot, random.nextLong(), rarity, ArtifactGenerator.Source.FACSIMILE);
            }
            return loot;
        }
        RelicBearer b = RelicBearer.get(entity).filter(RelicBearer::bears).orElse(null);
        if (b == null) return loot;
        double chance = (bearerChance + (b.elite() ? eliteBonus : 0) + looting) * share;
        if (random.nextDouble() >= chance) return loot;
        ChunkRelicBudget.spendKill(entity, ChunkBudget.ARTIFACT);
        Rarity best = Rarity.COMMON;
        for (int i = 0; i < b.count(); i++) if (b.genome(i).rarity().ordinal() > best.ordinal()) best = b.genome(i).rarity();
        add(loot, random.nextLong(), best, ArtifactGenerator.Source.BEARER);
        return loot;
    }

    static void add(ObjectArrayList<ItemStack> loot, long seed, Rarity rarity, ArtifactGenerator.Source source) {
        RelicContent.artifactGenerator().generate(seed, ArtifactGenerator.Request.of(rarity, source))
                .ifPresent(g -> loot.add(ArtifactNbt.toStack(g)));
    }

    @Override
    public Codec<? extends IGlobalLootModifier> codec() {
        return CODEC.get();
    }
}
