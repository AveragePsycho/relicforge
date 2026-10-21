package com.jams.relicforge.loot;

import com.google.common.base.Suppliers;
import com.jams.relicforge.RelicContent;
import com.jams.relicforge.artifact.ArtifactNbt;
import com.jams.relicforge.artifact.utility.StaffKey;
import com.jams.relicforge.core.artifact.ArtifactCategory;
import com.jams.relicforge.core.artifact.ArtifactGenerator;
import com.jams.relicforge.core.artifact.ArtifactGenome;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.entity.DepartmentHead;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraftforge.common.loot.IGlobalLootModifier;
import net.minecraftforge.common.loot.LootModifier;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Utility artifacts in loot (rf322, Jams's U3/U6 answers): the Staff Key in dungeon, stronghold, mansion and ancient city
 * chests, the Sodium Lantern and Dowsing Compass in other chests, and a Department Head now and then leaving a key made
 * of its own level's fixture (a hotel room key from the Hotel's). Abyss step 3: the Rebreather in underwater ruins, buried
 * treasure and shipwreck treasure (always of gills, the one thing it's made of). Since rf364 chests give them through the chest tiers
 * ({@link ChestLootModifier}, {@code data/relicforge/relicforge_chest_loot/}), other mods' chests included; this modifier
 * still serves {@code loot_modifiers/utility_department_heads.json} and any pack's own {@code utility_loot} entries.
 */
public class UtilityLootModifier extends LootModifier {
    public static final Supplier<Codec<UtilityLootModifier>> CODEC = Suppliers.memoize(() -> RecordCodecBuilder.create(inst ->
            codecStart(inst)
                    .and(Codec.DOUBLE.optionalFieldOf("chance", 0.05).forGetter(m -> m.chance))
                    .and(Codec.STRING.optionalFieldOf("kind", "").forGetter(m -> m.kind))
                    .and(Codec.DOUBLE.optionalFieldOf("uncommon", 0.35).forGetter(m -> m.uncommon))
                    .and(Codec.DOUBLE.optionalFieldOf("rare", 0.1).forGetter(m -> m.rare))
                    .and(Codec.BOOL.optionalFieldOf("department_heads", false).forGetter(m -> m.heads))
                    .apply(inst, UtilityLootModifier::new)));

    private final double chance, uncommon, rare;
    private final String kind;
    private final boolean heads;

    public UtilityLootModifier(LootItemCondition[] conditions, double chance, String kind, double uncommon, double rare, boolean heads) {
        super(conditions);
        this.chance = chance;
        this.kind = kind;
        this.uncommon = uncommon;
        this.rare = rare;
        this.heads = heads;
    }

    @Override
    protected @NotNull ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> loot, LootContext context) {
        String material = null;
        if (heads) {
            if (!(context.getParamOrNull(LootContextParams.THIS_ENTITY) instanceof DepartmentHead head)) return loot;
            ResourceLocation m = ResourceLocation.tryParse(head.sheet().material());
            if (m != null) material = m.getPath();
        } else {
            Entity e = context.getParamOrNull(LootContextParams.THIS_ENTITY);
            if (e != null && !(e instanceof net.minecraft.world.entity.player.Player)) return loot; // chests only
        }
        RandomSource random = context.getRandom();
        if (random.nextDouble() >= chance) return loot;
        double r = random.nextDouble();
        Rarity rarity = heads ? Rarity.RARE : r < rare ? Rarity.RARE : r < rare + uncommon ? Rarity.UNCOMMON : Rarity.COMMON;
        // A key found in the Backrooms carries its floor's tag (StaffKey.attune).
        make(kind, rarity, material, random.nextLong()).map(s -> key(s) ? StaffKey.attune(s, context.getLevel()) : s).ifPresent(loot::add);
        return loot;
    }

    /**
     * A utility piece for a chest (rf364, loot.ChestLootModifier): a Staff Key at least uncommon and mostly so, a Lantern,
     * Compass or Rebreather mostly common, the odds the rf322 chest modifiers used.
     */
    public static Optional<ItemStack> chestPiece(String kind, RandomSource random) {
        boolean key = kind.equalsIgnoreCase("key");
        double uncommon = key ? 0.8 : 0.3, rare = key ? 0.2 : 0.08;
        double r = random.nextDouble();
        Rarity rarity = r < rare ? Rarity.RARE : r < rare + uncommon ? Rarity.UNCOMMON : Rarity.COMMON;
        return make(kind, rarity, null, random.nextLong());
    }

    /**
     * A Staff Key found on a Backrooms floor (a Lost Property's, the Leviathan's), tagged with that floor: of that floor's
     * fixture if it makes keys ({@code material}, or null for any).
     */
    public static Optional<ItemStack> floorKey(net.minecraft.world.level.Level level, Rarity rarity, String material, long seed) {
        return make("key", rarity, material, seed).map(s -> StaffKey.attune(s, level));
    }

    private static boolean key(ItemStack stack) {
        return stack.getItem() instanceof com.jams.relicforge.artifact.ArtifactItem a && a.kind() == ArtifactKind.KEY;
    }

    private static Optional<ItemStack> make(String kind, Rarity rarity, String material, long seed) {
        ArtifactGenerator.Request req = ArtifactGenerator.Request.of(rarity, ArtifactGenerator.Source.FORGE)
                .category(ArtifactCategory.UTILITY);
        if (!kind.isEmpty()) {
            try {
                req = req.kind(ArtifactKind.valueOf(kind.toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException ignored) {
                return Optional.empty();
            }
        }
        // A Head's own fixture when it makes this kind (not every fixture does), else whatever the kind is made of.
        Optional<ArtifactGenome> g = material != null ? RelicContent.artifactGenerator().generate(seed, req.material(material))
                : Optional.empty();
        if (g.isEmpty()) g = RelicContent.artifactGenerator().generate(seed, req);
        // A key needs at least uncommon: a common roll that found nothing tries one rank up.
        if (g.isEmpty() && rarity == Rarity.COMMON) g = RelicContent.artifactGenerator().generate(seed, req.rarity(Rarity.UNCOMMON));
        return g.map(ArtifactNbt::toStack);
    }

    @Override
    public Codec<? extends IGlobalLootModifier> codec() {
        return CODEC.get();
    }
}
