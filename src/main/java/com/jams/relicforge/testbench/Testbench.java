package com.jams.relicforge.testbench;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.compat.create.CreateCompat;
import com.jams.relicforge.core.artifact.ArtifactCategory;
import com.jams.relicforge.core.artifact.ArtifactGenerator;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.testbench.TestbenchPlan;
import com.jams.relicforge.item.CastShotItem;
import com.jams.relicforge.item.PartMoldItem;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.item.RelicShardItem;
import com.jams.relicforge.registry.ModCreativeTabs;
import com.jams.relicforge.workshop.SampleAssemblies;
import com.jams.relicforge.workshop.Stations;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Clearable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.EnchantedBookItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The testbench in the world ({@link TestbenchPlan}): clears the ground, lays the plan, reads every station it built to
 * check it reached its level, stocks the store's chests and fills the mob yard. Operators only, through
 * {@code /relicforge testbench} (command.TestbenchCommand).
 */
public final class Testbench {
    private Testbench() {}

    /** The tag on every mob the bench spawned, so a respawn clears only those. */
    public static final String MOB_TAG = "relicforge_testbench";

    /** Where the last bench in each dimension was laid (its plan's origin), for respawning its mobs and restocking. */
    private static final Map<net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level>, BlockPos> LAST = new java.util.HashMap<>();

    /** What a build did: stations that didn't reach their level, chests stocked, mobs spawned, ids not found. */
    public record Report(int stations, List<String> below, int chests, int mobs, Set<String> missing) {}

    /** The origin that puts the player on the bench's entrance, facing in. */
    public static BlockPos originFor(BlockPos feet, TestbenchPlan.Plan plan) {
        int[] e = plan.entrance();
        return feet.offset(-e[0], -e[1], -e[2]);
    }

    @javax.annotation.Nullable
    public static BlockPos last(ServerLevel level) {
        return LAST.get(level.dimension());
    }

    /** Builds the bench with its plan origin (layer 0, the floor's corner) at {@code origin}. */
    public static Report build(ServerLevel level, BlockPos origin, boolean mobs) {
        TestbenchPlan.Plan plan = TestbenchPlan.build();
        Set<String> missing = new java.util.TreeSet<>();
        clear(level, origin, plan);
        List<TestbenchPlan.Block> blocks = new ArrayList<>(plan.blocks());
        if (CreateCompat.installed()) blocks.addAll(plan.createOnly());
        // Every block first without telling its neighbours, then each told once, so joined blocks (channels, ducts,
        // floors, kiln walls) take their joins from a finished build.
        List<BlockPos> placed = new ArrayList<>();
        for (TestbenchPlan.Block b : blocks) {
            BlockState s = state(b, missing);
            if (s == null) continue;
            BlockPos at = origin.offset(b.x(), b.y(), b.z());
            level.setBlock(at, s, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            placed.add(at);
        }
        chests(level, origin, plan);
        for (BlockPos at : placed) {
            BlockState s = level.getBlockState(at);
            BlockState joined = Block.updateFromNeighbourShapes(s, level, at);
            if (joined != s) level.setBlock(at, joined, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
        for (BlockPos at : placed) level.blockUpdated(at, level.getBlockState(at).getBlock());
        // Read every station the way it reads itself (this also sets its core's look from its level).
        List<String> below = new ArrayList<>();
        for (TestbenchPlan.Core c : plan.cores()) {
            Stations.Reading r = Stations.read(level, origin.offset(c.x(), c.y(), c.z()));
            int got = r == null ? 0 : r.level();
            if (got < c.level()) below.add(c.station() + " " + got + "/" + c.level());
        }
        LAST.put(level.dimension(), origin.immutable());
        int stocked = stock(level, origin, plan);
        int spawned = mobs ? mobs(level, origin, plan) : 0;
        return new Report(plan.cores().size(), below, stocked, spawned, missing);
    }

    /** Clears the bench's ground: chests and the like emptied first so nothing spills, then air above the floor. */
    private static void clear(ServerLevel level, BlockPos origin, TestbenchPlan.Plan plan) {
        BlockState air = Blocks.AIR.defaultBlockState();
        for (int x = 0; x < plan.sx(); x++) for (int z = 0; z < plan.sz(); z++) for (int y = 0; y <= TestbenchPlan.CLEAR; y++) {
            BlockPos at = origin.offset(x, y, z);
            BlockEntity be = level.getBlockEntity(at);
            if (be != null) Clearable.tryClear(be);
            if (y > 0 && !level.getBlockState(at).isAir()) level.setBlock(at, air, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
        AABB box = box(origin, plan);
        for (Entity e : level.getEntitiesOfClass(Entity.class, box, e -> e.getTags().contains(MOB_TAG)
                || e instanceof net.minecraft.world.entity.item.ItemEntity)) e.discard();
    }

    private static AABB box(BlockPos origin, TestbenchPlan.Plan plan) {
        return new AABB(origin, origin.offset(plan.sx(), TestbenchPlan.CLEAR + 1, plan.sz()));
    }

    /** A plan block as a state, its properties set where the block has them; null (and noted) for an id not registered. */
    @javax.annotation.Nullable
    static BlockState state(TestbenchPlan.Block b, Set<String> missing) {
        ResourceLocation id = ResourceLocation.tryParse(b.id());
        if (id == null || !ForgeRegistries.BLOCKS.containsKey(id)) {
            missing.add(b.id());
            return null;
        }
        BlockState s = ForgeRegistries.BLOCKS.getValue(id).defaultBlockState();
        for (Map.Entry<String, String> e : b.props().entrySet()) s = with(s, e.getKey(), e.getValue());
        return s;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static BlockState with(BlockState s, String name, String value) {
        Property p = s.getBlock().getStateDefinition().getProperty(name);
        if (p == null) return s;
        Optional v = p.getValue(value);
        return v.isPresent() ? s.setValue(p, (Comparable) v.get()) : s;
    }

    /** The store's chests: doubles facing the entrance, the left half of each pair on the east. */
    private static void chests(ServerLevel level, BlockPos origin, TestbenchPlan.Plan plan) {
        List<TestbenchPlan.Chest> all = plan.chests();
        for (int i = 0; i < all.size(); i++) {
            TestbenchPlan.Chest c = all.get(i);
            // Facing south, a LEFT chest's other half is to its west: pairs run west (RIGHT) then east (LEFT).
            ChestType type = i % 2 == 0 ? ChestType.RIGHT : ChestType.LEFT;
            BlockState s = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.SOUTH).setValue(ChestBlock.TYPE, type);
            level.setBlock(origin.offset(c.x(), c.y(), c.z()), s, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
    }

    // --- the store -----------------------------------------------------------------------------------

    /** A shelf of the store: its name and what it holds. */
    record Shelf(String name, List<ItemStack> items) {}

    /** Stocks the store (again): every chest emptied, then one shelf after another, each starting a fresh double chest. */
    public static int stock(ServerLevel level, BlockPos origin, TestbenchPlan.Plan plan) {
        List<ChestBlockEntity> chests = new ArrayList<>();
        for (TestbenchPlan.Chest c : plan.chests()) {
            if (level.getBlockEntity(origin.offset(c.x(), c.y(), c.z())) instanceof ChestBlockEntity be) {
                be.clearContent();
                be.setCustomName(null);
                chests.add(be);
            }
        }
        int pair = 0, used = 0;
        for (Shelf shelf : shelves(level)) {
            List<ItemStack> items = shelf.items();
            int i = 0;
            while (i < items.size() && pair * 2 + 1 < chests.size()) {
                ChestBlockEntity a = chests.get(pair * 2), b = chests.get(pair * 2 + 1);
                Component name = Component.literal(shelf.name());
                a.setCustomName(name);
                b.setCustomName(name);
                for (int slot = 0; slot < 54 && i < items.size(); slot++, i++) (slot < 27 ? a : b).setItem(slot % 27, items.get(i).copy());
                a.setChanged();
                b.setChanged();
                pair++;
                used++;
            }
        }
        return used;
    }

    private static ItemStack of(Item item, int count) {
        return new ItemStack(item, Math.min(count, item.getMaxStackSize()));
    }

    private static List<ItemStack> items(int count, Item... items) {
        List<ItemStack> out = new ArrayList<>();
        for (Item i : items) out.add(of(i, count));
        return out;
    }

    /** Every shelf, in the store's order. Data-driven where the data is: materials, reagents, the workshop tab. */
    static List<Shelf> shelves(ServerLevel level) {
        List<Shelf> out = new ArrayList<>();
        // The workshop: everything the Relics tab shows for it (stations, parts, tools, molds, matrices, brews, shards).
        List<ItemStack> workshop = new ArrayList<>();
        CreativeModeTab.Output into = (stack, vis) -> workshop.add(stack.copyWithCount(Math.min(16, stack.getMaxStackSize())));
        ModCreativeTabs.workshop(into);
        out.add(new Shelf("Workshop", workshop));

        out.add(new Shelf("Metals and fuel", items(64, Items.IRON_INGOT, Items.GOLD_INGOT, Items.COPPER_INGOT, Items.NETHERITE_INGOT,
                Items.NETHERITE_SCRAP, Items.RAW_IRON, Items.RAW_GOLD, Items.RAW_COPPER, Items.IRON_ORE, Items.GOLD_ORE, Items.COPPER_ORE,
                Items.ANCIENT_DEBRIS, Items.IRON_BLOCK, Items.GOLD_BLOCK, Items.COPPER_BLOCK, Items.IRON_NUGGET, Items.GOLD_NUGGET,
                Items.DIAMOND, Items.EMERALD, Items.AMETHYST_SHARD, Items.QUARTZ, Items.LAPIS_LAZULI, Items.REDSTONE, Items.GLOWSTONE_DUST,
                Items.COAL, Items.CHARCOAL, Items.COAL_BLOCK, Items.BLAZE_ROD, Items.BLAZE_POWDER, Items.LAVA_BUCKET, Items.LAVA_BUCKET,
                Items.LAVA_BUCKET, Items.LAVA_BUCKET, Items.WATER_BUCKET, Items.BUCKET, Items.LEATHER, Items.STRING, Items.WHITE_WOOL,
                Items.PAPER, Items.BOOK, Items.FEATHER, Items.INK_SAC, Items.GLOW_INK_SAC, Items.SLIME_BALL, Items.HONEYCOMB, Items.FLINT,
                Items.STICK, Items.OAK_PLANKS, Items.BONE, Items.GUNPOWDER, Items.ENDER_PEARL, Items.OBSIDIAN, Items.GLASS_BOTTLE,
                Items.EXPERIENCE_BOTTLE)));

        // Every artifact material, as the item it is made of (relicforge/artifact/material/*.json).
        Set<String> seen = new java.util.LinkedHashSet<>();
        for (var m : RelicContent.artifacts().materials()) if (m.repair() != null && !m.repair().isEmpty()) seen.add(m.repair());
        out.add(new Shelf("Artifact materials", stacks(seen, 64)));

        // Every alchemy reagent (relicforge/reagent/*.json).
        Set<String> reagents = new java.util.LinkedHashSet<>();
        for (var r : RelicContent.reagents().all()) if (r.item() != null && !r.item().isEmpty()) reagents.add(r.item());
        out.add(new Shelf("Alchemy reagents", stacks(reagents, 64)));

        // Relics to fuse and shards of every rank.
        List<ItemStack> relics = new ArrayList<>();
        for (Rarity r : new Rarity[]{Rarity.COMMON, Rarity.UNCOMMON, Rarity.RARE}) relics.add(RelicShardItem.create(r, Set.of(), 64));
        for (Rarity r : Rarity.values())
            for (int i = 0; i < 4; i++) relics.add(RelicNbt.toStack(RelicContent.generator().generate(r, Seeds.combine(0x7E57, r.ordinal() * 8 + i), Set.of())));
        out.add(new Shelf("Relics and shards", relics));

        // Assemblies: one finished piece of each family, empty frames, a loose part of every kind and shape, molds and shot.
        List<ItemStack> assembly = new ArrayList<>(SampleAssemblies.finished());
        assembly.addAll(SampleAssemblies.emptyFrames());
        assembly.addAll(SampleAssemblies.components());
        for (String metal : List.of("iron", "gold", "copper", "netherite")) assembly.add(CastShotItem.create(metal, 64));
        assembly.add(PartMoldItem.create(PartMoldItem.SHOT, 2));
        for (com.jams.relicforge.core.assembly.PartKind k : com.jams.relicforge.core.assembly.PartKind.values()) {
            if (!PartMoldItem.cast(k)) continue;
            for (var v : k.variants()) {
                List<com.jams.relicforge.core.assembly.Mount> mounts = com.jams.relicforge.core.assembly.Makes.mounts(k, v.id());
                if (mounts.isEmpty()) continue;
                assembly.add(PartMoldItem.create(com.jams.relicforge.core.assembly.Makes.part(k, v.id(), mounts.get(0)).encode(), 2));
            }
        }
        out.add(new Shelf("Assemblies", assembly));

        out.add(new Shelf("Enchanted books", books()));

        // Gore and limbs: vanilla weapons of each wound family, and forged weapons of every kind.
        List<ItemStack> gore = new ArrayList<>(items(1, Items.NETHERITE_SWORD, Items.DIAMOND_SWORD, Items.IRON_SWORD, Items.NETHERITE_AXE,
                Items.IRON_AXE, Items.TRIDENT, Items.BOW, Items.CROSSBOW, Items.SHIELD, Items.FLINT_AND_STEEL, Items.TNT));
        gore.add(of(Items.ARROW, 64));
        gore.add(of(Items.SPECTRAL_ARROW, 64));
        var gen = RelicContent.artifactGenerator();
        for (ArtifactKind kind : ArtifactKind.values()) {
            if (kind.category != ArtifactCategory.WEAPON) continue;
            gen.generate(Seeds.ofString("testbench_" + kind.name()), ArtifactGenerator.Request.of(Rarity.RARE, ArtifactGenerator.Source.FORGE).kind(kind))
                    .ifPresent(g -> gore.add(com.jams.relicforge.artifact.ArtifactNbt.toStack(g)));
        }
        out.add(new Shelf("Gore and limbs", gore));

        List<ItemStack> eggs = new ArrayList<>();
        for (var egg : ModCreativeTabs.SPAWN_EGGS) eggs.add(of(egg.get(), 16));
        eggs.addAll(items(16, Items.ZOMBIE_SPAWN_EGG, Items.SKELETON_SPAWN_EGG, Items.SPIDER_SPAWN_EGG, Items.CREEPER_SPAWN_EGG,
                Items.HUSK_SPAWN_EGG, Items.VINDICATOR_SPAWN_EGG, Items.ENDERMAN_SPAWN_EGG, Items.IRON_GOLEM_SPAWN_EGG, Items.COW_SPAWN_EGG,
                Items.PIG_SPAWN_EGG, Items.SHEEP_SPAWN_EGG, Items.HORSE_SPAWN_EGG, Items.LLAMA_SPAWN_EGG, Items.WOLF_SPAWN_EGG,
                Items.VILLAGER_SPAWN_EGG, Items.CHICKEN_SPAWN_EGG));
        eggs.add(of(Items.NAME_TAG, 16));
        eggs.add(of(Items.LEAD, 16));
        out.add(new Shelf("Spawn eggs", eggs));

        if (CreateCompat.installed()) out.add(new Shelf("Create", stacks(new java.util.LinkedHashSet<>(CREATE), 64)));
        return out;
    }

    /** Create's parts the integration touches (funnels, pipes, shafts, the basin and mixer, the wrench and goggles). */
    static final List<String> CREATE = List.of("create:wrench", "create:goggles", "create:andesite_alloy", "create:shaft", "create:cogwheel",
            "create:large_cogwheel", "create:gearbox", "create:creative_motor", "create:hand_crank", "create:water_wheel", "create:basin",
            "create:mechanical_mixer", "create:mechanical_press", "create:encased_fan", "create:andesite_funnel", "create:brass_funnel",
            "create:chute", "create:belt_connector", "create:depot", "create:fluid_pipe", "create:mechanical_pump", "create:fluid_tank",
            "create:spout", "create:item_drain", "create:mechanical_drill", "create:mechanical_harvester", "create:mechanical_bearing",
            "create:cart_assembler", "create:linear_chassis", "create:super_glue", "create:crushing_wheel", "create:millstone",
            "create:blaze_burner", "create:stressometer", "create:speedometer", "create:display_link", "create:display_board",
            "relicforge:mana_brazier");

    private static List<ItemStack> stacks(Iterable<String> ids, int count) {
        List<ItemStack> out = new ArrayList<>();
        for (String id : ids) {
            ResourceLocation rl = ResourceLocation.tryParse(id);
            if (rl == null || !ForgeRegistries.ITEMS.containsKey(rl)) continue;
            out.add(of(ForgeRegistries.ITEMS.getValue(rl), count));
        }
        return out;
    }

    /** Books for the Enchant Seat: the enchantments a tool or weapon takes, at their top level. */
    private static List<ItemStack> books() {
        List<ItemStack> out = new ArrayList<>();
        for (Enchantment e : ForgeRegistries.ENCHANTMENTS.getValues()) {
            if (e.isCurse()) continue;
            out.add(EnchantedBookItem.createForEnchantment(new EnchantmentInstance(e, e.getMaxLevel())));
        }
        return out;
    }

    // --- the mob yard ------------------------------------------------------------------------------

    /** Walkers for the hostile pen: gaits, limps and crawls under fire. (Facsimiles climb, so they stand with the dummies.) */
    static final List<String> HOSTILE = List.of("minecraft:zombie", "minecraft:husk", "minecraft:skeleton", "minecraft:vindicator",
            "minecraft:zombie_villager", "minecraft:pillager", "minecraft:zombie");
    /** Animals for the passive pen: quadrupeds, layers (wool, armour, decor) and a villager. */
    static final List<String> PASSIVE = List.of("minecraft:cow", "minecraft:pig", "minecraft:sheep", "minecraft:chicken", "minecraft:horse",
            "minecraft:llama", "minecraft:wolf", "minecraft:villager", "minecraft:donkey");
    /** Dummies: they stand still (no AI), one of every body plan the gore system knows. */
    static final List<String> DUMMIES = List.of("relicforge:facsimile", "relicforge:mutant_facsimile", "relicforge:sunken_facsimile",
            "relicforge:winged_facsimile", "relicforge:blight_tender", "minecraft:zombie", "minecraft:skeleton", "minecraft:creeper", "minecraft:enderman",
            "minecraft:spider", "minecraft:villager", "minecraft:pillager", "minecraft:iron_golem", "minecraft:cow", "minecraft:sheep",
            "minecraft:pig", "minecraft:horse", "minecraft:llama", "minecraft:wolf", "minecraft:chicken", "minecraft:goat", "minecraft:fox",
            "minecraft:polar_bear", "minecraft:blaze", "minecraft:witch", "minecraft:piglin_brute", "minecraft:ravager");

    /** Fills the yard (again): the bench's old mobs go first. */
    public static int mobs(ServerLevel level, BlockPos origin, TestbenchPlan.Plan plan) {
        for (Entity e : level.getEntitiesOfClass(Entity.class, box(origin, plan), e -> e.getTags().contains(MOB_TAG))) e.discard();
        int n = 0, dummy = 0;
        Map<String, Integer> next = new LinkedHashMap<>();
        for (TestbenchPlan.Pen pen : plan.pens()) {
            List<String> who = switch (pen.kind()) {
                case "hostile" -> HOSTILE;
                case "passive" -> PASSIVE;
                default -> dummy < DUMMIES.size() ? List.of(DUMMIES.get(dummy++)) : List.of();
            };
            boolean still = pen.kind().equals("dummy");
            int i = 0;
            for (String id : who) {
                int w = pen.x1() - pen.x0() + 1, d = pen.z1() - pen.z0() + 1;
                int x = pen.x0() + (i * 3) % w, z = pen.z0() + ((i * 3) / w * 2) % d;
                i++;
                if (spawn(level, origin.offset(x, 1, z), id, still)) n++;
            }
        }
        return n;
    }

    private static boolean spawn(ServerLevel level, BlockPos at, String id, boolean still) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl == null || !ForgeRegistries.ENTITY_TYPES.containsKey(rl)) return false;
        EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(rl);
        Entity e = type.spawn(level, at, MobSpawnType.COMMAND);
        if (e == null) return false;
        e.addTag(MOB_TAG);
        if (e instanceof Mob m) {
            m.setPersistenceRequired();
            if (still) {
                m.setNoAi(true);
                m.setYRot(180);
                m.setYHeadRot(180);
                m.setYBodyRot(180);
            }
            // Undead keep a helmet on, in case the roof is ever broken open.
            if (m.isInvertedHealAndHarm() && m.getItemBySlot(EquipmentSlot.HEAD).isEmpty()) m.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
            // Horses saddled and armoured, llamas in decor: the gore layers that draw their own body copy.
            if (m instanceof net.minecraft.world.entity.animal.horse.AbstractHorse h) {
                h.getSlot(400).set(new ItemStack(Items.SADDLE));
                h.getSlot(401).set(new ItemStack(m instanceof net.minecraft.world.entity.animal.horse.Llama ? Items.RED_CARPET : Items.IRON_HORSE_ARMOR));
            }
        }
        return true;
    }
}
