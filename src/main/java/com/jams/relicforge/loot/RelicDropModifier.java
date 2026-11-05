package com.jams.relicforge.loot;

import com.google.common.base.Suppliers;
import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.drop.ChunkBudget;
import com.jams.relicforge.core.drop.DropTable;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.item.RelicShardItem;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraftforge.common.loot.IGlobalLootModifier;
import net.minecraftforge.common.loot.LootModifier;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Supplier;

/**
 * Adds relic and shard drops to creature loot. All tuning lives in
 * {@code data/relicforge/loot_modifiers/relic_drops.json}: chances, Looting bonus, whether
 * passive creatures count, and which creatures lean towards which elements and deliveries.
 * Affinity rules take entity ids or {@code #tags}, so other mods' creatures can be added there.
 */
public class RelicDropModifier extends LootModifier {

    /** One affinity rule: creatures matching {@code entities} pass {@code affinity} to their drops. */
    public record AffinityRule(List<String> entities, List<String> affinity) {
        public static final Codec<AffinityRule> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.listOf().fieldOf("entities").forGetter(AffinityRule::entities),
                Codec.STRING.listOf().fieldOf("affinity").forGetter(AffinityRule::affinity)
        ).apply(i, AffinityRule::new));

        boolean matches(EntityType<?> type) {
            for (String e : entities) {
                if (e.startsWith("#")) {
                    ResourceLocation id = ResourceLocation.tryParse(e.substring(1));
                    if (id != null && type.is(TagKey.create(Registries.ENTITY_TYPE, id))) return true;
                } else {
                    ResourceLocation key = ForgeRegistries.ENTITY_TYPES.getKey(type);
                    if (key != null && key.toString().equals(e)) return true;
                }
            }
            return false;
        }
    }

    public record Config(double relicChance, double shardChance, double lootingBonus, boolean hostileOnly,
                         List<AffinityRule> affinities) {
        public static final MapCodec<Config> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.DOUBLE.optionalFieldOf("relic_chance", DropTable.Settings.DEFAULT.relicChance()).forGetter(Config::relicChance),
                Codec.DOUBLE.optionalFieldOf("shard_chance", DropTable.Settings.DEFAULT.shardChance()).forGetter(Config::shardChance),
                Codec.DOUBLE.optionalFieldOf("looting_bonus", DropTable.Settings.DEFAULT.lootingBonus()).forGetter(Config::lootingBonus),
                Codec.BOOL.optionalFieldOf("hostile_only", true).forGetter(Config::hostileOnly),
                AffinityRule.CODEC.listOf().optionalFieldOf("affinities", List.of()).forGetter(Config::affinities)
        ).apply(i, Config::new));

        DropTable.Settings settings() {
            return new DropTable.Settings(relicChance, shardChance, lootingBonus);
        }
    }

    public static final Supplier<Codec<RelicDropModifier>> CODEC = Suppliers.memoize(() -> RecordCodecBuilder.create(inst ->
            codecStart(inst).and(Config.CODEC.forGetter(m -> m.config)).apply(inst, RelicDropModifier::new)));

    private final Config config;
    /** A cat's eye's second roll (rf453) is at this many times the odds. */
    static final double CATS_EYE_ODDS = 3;

    public RelicDropModifier(LootItemCondition[] conditions, Config config) {
        super(conditions);
        this.config = config;
    }

    @Override
    protected @NotNull ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> loot, LootContext context) {
        if (!context.getQueriedLootTableId().getPath().startsWith("entities/")) return loot;
        Entity entity = context.getParamOrNull(LootContextParams.THIS_ENTITY);
        if (!(entity instanceof LivingEntity living) || entity instanceof Player) return loot;
        if (config.hostileOnly() && !(entity instanceof Enemy)) return loot;
        if (entity.getType().is(com.jams.relicforge.bearer.BearerEvents.KEEPS_RELICS)) return loot; // a boss has loot of its own

        SeededRandom rng = new SeededRandom(context.getRandom().nextLong());
        net.minecraft.server.level.ServerLevel level = context.getLevel();
        // rf374: a chunk that has given a lot lately (a mob farm) gives less, and the kill spends its budget (once, rf396).
        double share = ChunkRelicBudget.killShare(entity);
        if (share <= 0) return loot;
        DropTable.Settings s = config.settings();
        s = new DropTable.Settings(s.relicChance() * share, s.shardChance() * share, s.lootingBonus());
        // rf396: rolled on the creature's own health, not what scaling to nearby players added (that would lift rarity
        // past the Uncommon cap scaling keeps everywhere else).
        Optional<DropTable.Drop> drop = DropTable.roll(rng, s, com.jams.relicforge.bearer.MobLevels.baseMaxHealth(living), context.getLootingModifier());
        // rf453: a Fortune relic's cat's eye may roll a kill that gave nothing again.
        if (drop.isEmpty() && (s.relicChance() > 0 || s.shardChance() > 0)) {
            DropTable.Settings eye = new DropTable.Settings(s.relicChance() * CATS_EYE_ODDS, s.shardChance() * CATS_EYE_ODDS, s.lootingBonus());
            drop = com.jams.relicforge.rite.FortuneService.treasure(context.getParamOrNull(LootContextParams.LAST_DAMAGE_PLAYER), living,
                    () -> DropTable.roll(rng.fork("cats_eye"), eye, com.jams.relicforge.bearer.MobLevels.baseMaxHealth(living), context.getLootingModifier()));
        }
        Set<String> affinity = affinityOf(entity.getType());
        // Crews (G10A): each Crew-mate who took part rolls their own, at the normal rate, dropped for them alone.
        Player killer = context.getParamOrNull(LootContextParams.LAST_DAMAGE_PLAYER);
        if (killer != null) {
            for (net.minecraft.server.level.ServerPlayer mate : com.jams.relicforge.party.CrewLoot.sharers(killer, living)) {
                SeededRandom mine = rng.fork("crew:" + mate.getUUID());
                Optional<DropTable.Drop> extra = DropTable.roll(mine, s, com.jams.relicforge.bearer.MobLevels.baseMaxHealth(living), context.getLootingModifier());
                if (extra.isEmpty()) continue;
                // Audit 2026-10-25 (P1): each mate's drop is charged in full, so a Crew draws on a chunk as hard as it
                // takes from it (one kill's own drops share a charge; several players' don't).
                ChunkRelicBudget.spend(entity, extra.get().kind() == DropTable.Kind.RELIC ? ChunkBudget.RELIC : ChunkBudget.SHARD);
                com.jams.relicforge.party.CrewLoot.dropFor(mate, living, stack(level, extra.get(), mine.nextLong(), affinity, smith(mate), com.jams.relicforge.leaf.ascend.AscendSmith.shards(mate)));
            }
        }
        if (drop.isEmpty()) return loot;
        ChunkRelicBudget.spendKill(entity, drop.get().kind() == DropTable.Kind.RELIC ? ChunkBudget.RELIC : ChunkBudget.SHARD);
        loot.add(stack(level, drop.get(), rng.nextLong(), affinity, smith(killer), com.jams.relicforge.leaf.ascend.AscendSmith.shards(killer)));
        return loot;
    }

    /** New Leaf, Smith-Born: creatures never drop relics for the walker, only shards. */
    private static boolean smith(Player p) {
        return com.jams.relicforge.leaf.LeafPaths.walks(p, com.jams.relicforge.core.leaf.Path.SMITH_BORN);
    }

    private static ItemStack stack(net.minecraft.server.level.ServerLevel level, DropTable.Drop d, long seed, Set<String> affinity, boolean smith, int moreShards) {
        if (smith && d.kind() == DropTable.Kind.RELIC)
            return RelicShardItem.create(d.rarity(), affinity, com.jams.relicforge.core.leaf.PathRules.SMITH_SHARDS_PER_RELIC + moreShards);
        if (d.kind() == DropTable.Kind.RELIC) {
            // The Withheld Index: struck lines and filed suites in their own dimension.
            ItemStack w = com.jams.relicforge.withheld.WithheldDrops.relic(level, d.rarity(), seed, affinity);
            if (w != null) return w;
        }
        return switch (d.kind()) {
            case RELIC -> RelicNbt.toStack(RelicContent.generator().generate(d.rarity(), seed, affinity));
            case SHARD -> RelicShardItem.create(d.rarity(), affinity, d.count());
        };
    }

    private Set<String> affinityOf(EntityType<?> type) {
        Set<String> out = new TreeSet<>();
        for (AffinityRule rule : config.affinities()) {
            if (rule.matches(type)) out.addAll(rule.affinity());
        }
        return out;
    }

    @Override
    public Codec<? extends IGlobalLootModifier> codec() {
        return CODEC.get();
    }
}
