package com.jams.relicforge.rune;

import com.jams.relicforge.core.rune.works.Cell;
import com.jams.relicforge.core.rune.works.GrandRules;
import com.jams.relicforge.core.rune.works.WorksRules;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The Lode Garden (grand works step 5, rf410; design automation/grand-runeworks-design.md 2.10): a Resonant cube vault
 * round an inside 3 to 9 each way, filled with stone, deepslate or netherrack, its keystone in a wall with a Leviathan's
 * baleen or jaw framed on it (its core) and a seed framed beside it: a raw ore, a gem, or an ore block. Ore of the
 * seed's kind blooms through the stone inside, {@link GrandRules#GARDEN_GROWTH} a second for every block still stone,
 * each paid for in Mana by kind ({@link GrandRules#gardenCost}); stone grows stone ore, deepslate deepslate ore,
 * netherrack the Nether's. Fed an earth brew through its Intakes it grows at full speed, each ore drinking
 * {@link GrandRules#GARDEN_SIP} mB; unfed, at half. Mine it out (a Bore, or a pickaxe through an opened wall) and fill it
 * with stone again.
 */
final class Gardens {
    private Gardens() {}

    /** Works setting: growth banked toward the next ore, in thousandths. */
    static final String GROWTH = "growth";

    /** One kind of ore: what it's called for its price, and its block in stone, deepslate and netherrack (null: none). */
    record Lode(String kind, Block stone, Block deep, Block nether) {
        Block in(BlockState host) {
            if (host.is(BlockTags.DEEPSLATE_ORE_REPLACEABLES)) return deep;
            if (host.is(BlockTags.STONE_ORE_REPLACEABLES)) return stone;
            if (host.is(Blocks.NETHERRACK)) return nether;
            return null;
        }
    }

    private static final Lode COAL = new Lode("coal", Blocks.COAL_ORE, Blocks.DEEPSLATE_COAL_ORE, null);
    private static final Lode IRON = new Lode("iron", Blocks.IRON_ORE, Blocks.DEEPSLATE_IRON_ORE, null);
    private static final Lode COPPER = new Lode("copper", Blocks.COPPER_ORE, Blocks.DEEPSLATE_COPPER_ORE, null);
    private static final Lode GOLD = new Lode("gold", Blocks.GOLD_ORE, Blocks.DEEPSLATE_GOLD_ORE, Blocks.NETHER_GOLD_ORE);
    private static final Lode REDSTONE = new Lode("redstone", Blocks.REDSTONE_ORE, Blocks.DEEPSLATE_REDSTONE_ORE, null);
    private static final Lode LAPIS = new Lode("lapis", Blocks.LAPIS_ORE, Blocks.DEEPSLATE_LAPIS_ORE, null);
    private static final Lode DIAMOND = new Lode("diamond", Blocks.DIAMOND_ORE, Blocks.DEEPSLATE_DIAMOND_ORE, null);
    private static final Lode EMERALD = new Lode("emerald", Blocks.EMERALD_ORE, Blocks.DEEPSLATE_EMERALD_ORE, null);
    // The Nether's own grow in any of the three.
    private static final Lode QUARTZ = new Lode("quartz", Blocks.NETHER_QUARTZ_ORE, Blocks.NETHER_QUARTZ_ORE, Blocks.NETHER_QUARTZ_ORE);
    private static final Lode DEBRIS = new Lode("debris", Blocks.ANCIENT_DEBRIS, Blocks.ANCIENT_DEBRIS, Blocks.ANCIENT_DEBRIS);

    private static final List<Lode> VANILLA = List.of(COAL, IRON, COPPER, GOLD, REDSTONE, LAPIS, DIAMOND, EMERALD, QUARTZ, DEBRIS);

    // --- the cycle ---------------------------------------------------------------------------------------

    static void run(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        ModuleState m = n.ins.module;
        if (!core(c.level, n.pos)) {
            m.status = "works.relicforge.status.garden_core";
            return;
        }
        Lode lode = seed(c.level, n.pos);
        if (lode == null) {
            m.status = "works.relicforge.status.garden_seed";
            return;
        }
        List<BlockPos> room = room(c.level, m, lode);
        if (room.isEmpty()) {
            m.status = "works.relicforge.status.garden_full";
            return;
        }
        boolean fed = fed(m);
        double growth = growth(n.ins) + GrandRules.gardenRate(room.size(), fed) * (WorksRules.CYCLE_TICKS / 20.0);
        double cost = GrandRules.gardenCost(lode.kind);
        double before = n.ins.charge;
        boolean starved = false;
        while (growth >= 1 && !room.isEmpty()) {
            if (n.ins.charge < cost) {
                starved = true;
                break;
            }
            BlockPos p = room.remove(c.level.random.nextInt(room.size()));
            Block ore = lode.in(c.level.getBlockState(p));
            if (ore == null) continue;
            c.level.setBlockAndUpdate(p, ore.defaultBlockState());
            c.level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ore.defaultBlockState()), p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, 8, 0.3, 0.3, 0.3, 0.05);
            c.level.playSound(null, p, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.7f, 0.6f);
            n.ins.charge -= cost;
            if (fed) sip(m);
            fed = fed(m);
            growth -= 1;
        }
        if (n.ins.charge != before) WorksRuntime.syncCharge(c, n, before);
        // A starved or full Garden keeps at most one ore's worth waiting.
        growth = Math.min(growth, 1);
        m.status = starved ? "works.relicforge.status.garden_starved"
                : fed ? "works.relicforge.status.garden_growing" : "works.relicforge.status.garden_hungry";
        String g = Long.toString(Math.round(growth * 1000));
        if (!g.equals(n.ins.settings.get(GROWTH))) {
            n.ins.settings.put(GROWTH, g);
            c.data.setDirty();
        }
    }

    static double growth(Inscription ins) {
        try {
            return Long.parseLong(ins.settings.getOrDefault(GROWTH, "0")) / 1000.0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** The blocks inside where its seed's ore can still grow. */
    private static List<BlockPos> room(ServerLevel level, ModuleState m, Lode lode) {
        List<BlockPos> room = new ArrayList<>();
        for (Cell cell : m.shape.space()) {
            BlockPos p = WorksTerrain.pos(cell);
            if (!level.isLoaded(p)) continue;
            if (lode.in(level.getBlockState(p)) != null) room.add(p);
        }
        return room;
    }

    // --- its feeds, core and seed ------------------------------------------------------------------------

    /** An earth brew, the Garden's nutrient. */
    static boolean accepts(FluidStack f) {
        return WorksFluids.brewOf(f).map(b -> b.elements().contains("earth")).orElse(false);
    }

    private static boolean fed(ModuleState m) {
        return accepts(m.tank) && m.tank.getAmount() >= GrandRules.GARDEN_SIP;
    }

    private static void sip(ModuleState m) {
        m.tank = m.tank.getAmount() <= GrandRules.GARDEN_SIP ? FluidStack.EMPTY : new FluidStack(m.tank, m.tank.getAmount() - GrandRules.GARDEN_SIP);
    }

    /** The item frames hung on its keystone block. */
    private static List<ItemFrame> frames(ServerLevel level, BlockPos key) {
        List<ItemFrame> out = new ArrayList<>();
        for (ItemFrame f : level.getEntitiesOfClass(ItemFrame.class, new AABB(key).inflate(1))) {
            if (f.getPos().relative(f.getDirection().getOpposite()).equals(key) && !f.getItem().isEmpty()) out.add(f);
        }
        return out;
    }

    /** Whether a Leviathan's baleen or jaw is framed on its keystone. */
    static boolean core(ServerLevel level, BlockPos key) {
        for (ItemFrame f : frames(level, key)) if (isCore(f.getItem())) return true;
        return false;
    }

    static boolean isCore(ItemStack s) {
        return s.is(ModItems.LEVIATHAN_BALEEN.get()) || s.is(ModItems.LEVIATHAN_JAW.get());
    }

    /** The ore its framed seed grows, or null with none (or none it knows). */
    static Lode seed(ServerLevel level, BlockPos key) {
        for (ItemFrame f : frames(level, key)) {
            ItemStack s = f.getItem();
            if (isCore(s)) continue;
            Lode lode = lode(s);
            if (lode != null) return lode;
        }
        return null;
    }

    /** The ore a seed grows: a vanilla raw ore, gem or ore block, or a modded raw material or gem with ores to match. */
    static Lode lode(ItemStack s) {
        Lode v = vanilla(s.getItem());
        if (v != null) return v;
        for (TagKey<Item> tag : (Iterable<TagKey<Item>>) s.getTags()::iterator) {
            ResourceLocation id = tag.location();
            if (!id.getNamespace().equals("forge")) continue;
            String kind = id.getPath().startsWith("raw_materials/") ? id.getPath().substring("raw_materials/".length())
                    : id.getPath().startsWith("gems/") ? id.getPath().substring("gems/".length()) : null;
            if (kind == null || kind.isEmpty()) continue;
            Lode modded = modded(kind);
            if (modded != null) return modded;
        }
        return null;
    }

    private static Lode vanilla(Item item) {
        if (item == Items.COAL) return COAL;
        if (item == Items.RAW_IRON) return IRON;
        if (item == Items.RAW_COPPER) return COPPER;
        if (item == Items.RAW_GOLD) return GOLD;
        if (item == Items.REDSTONE) return REDSTONE;
        if (item == Items.LAPIS_LAZULI) return LAPIS;
        if (item == Items.DIAMOND) return DIAMOND;
        if (item == Items.EMERALD) return EMERALD;
        if (item == Items.QUARTZ) return QUARTZ;
        if (item == Items.NETHERITE_SCRAP) return DEBRIS;
        for (Lode l : VANILLA) {
            for (Block b : new Block[]{l.stone, l.deep, l.nether}) if (b != null && b.asItem() == item) return l;
        }
        return null;
    }

    /** A modded ore by its forge:ores/<kind> blocks: the deepslate one for deepslate, a nether one for netherrack. */
    private static Lode modded(String kind) {
        var tags = ForgeRegistries.BLOCKS.tags();
        if (tags == null) return null;
        TagKey<Block> ores = TagKey.create(Registries.BLOCK, new ResourceLocation("forge", "ores/" + kind));
        Block stone = null, deep = null, nether = null;
        for (Block b : tags.getTag(ores)) {
            ResourceLocation id = ForgeRegistries.BLOCKS.getKey(b);
            String path = id == null ? "" : id.getPath();
            if (path.contains("deepslate")) {
                if (deep == null) deep = b;
            } else if (path.contains("nether")) {
                if (nether == null) nether = b;
            } else if (stone == null) stone = b;
        }
        if (stone == null && deep == null && nether == null) return null;
        if (stone == null) stone = deep != null ? deep : nether;
        if (deep == null) deep = stone;
        return new Lode(kind, stone, deep, nether);
    }

    // --- its page ------------------------------------------------------------------------------------------

    static void notes(ServerLevel level, BlockPos pos, Inscription ins, ModuleState m, List<Map<String, Object>> notes) {
        notes.add(Txt.of("works.relicforge.note.garden_core"));
        Lode lode = seed(level, pos);
        if (lode == null) {
            notes.add(Txt.of("works.relicforge.note.garden_seed"));
            return;
        }
        notes.add(Txt.of("works.relicforge.note.garden_grows", Txt.of(lode.stone.getDescriptionId()), (double) Math.round(GrandRules.gardenCost(lode.kind))));
        if (m.shape == null || !m.shape.ok()) return;
        int room = room(level, m, lode).size();
        // Ores a minute, fed and unfed.
        notes.add(Txt.of("works.relicforge.note.garden_rate", (double) room,
                Math.round(GrandRules.gardenRate(room, true) * 600) / 10.0, Math.round(GrandRules.gardenRate(room, false) * 600) / 10.0));
        notes.add(Txt.of("works.relicforge.note.garden_feed", (double) (m.tank.isEmpty() || !accepts(m.tank) ? 0 : m.tank.getAmount()), (double) GrandRules.GARDEN_SIP));
    }
}
