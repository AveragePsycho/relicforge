package com.jams.relicforge.rune;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.backrooms.boss.BossSheet;
import com.jams.relicforge.core.blight.hegemon.Hegemon;
import com.jams.relicforge.core.rune.works.Cell;
import com.jams.relicforge.core.rune.works.GrandRules;
import com.jams.relicforge.core.rune.works.Side;
import com.jams.relicforge.core.rune.works.WorksRules;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.entity.AnnexConstruct;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.item.BossKeepsakeItem;
import com.jams.relicforge.registry.ModEntities;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * The Breach Engine (grand works step 6, rf415; design automation/grand-runeworks-design.md 2.11, Jams G9A): a square
 * ring of Resonant frame round an open shaft that runs down to the bottom of the world, with a key framed on its
 * keystone: a Department Head's name badge opens it onto that boss's level, a Hegemon's model onto the Annex (so only a
 * place you've beaten). It costs {@link GrandRules#BREACH_UPKEEP} Mana a second while it runs, and every five minutes it
 * draws a handful of that place's materials up to its Outflows ({@link GrandRules#breachDraw}). Each draw may bring an
 * incursion up with it: Facsimiles from the Backrooms, water mimics from the Abyss, constructs from the Annex, out round
 * the ring. Eight conduits carved on the ring's top (its seal faces) halve the odds.
 */
public final class BreachEngines {
    private BreachEngines() {}

    /** Works setting: the game time of its next draw. */
    static final String NEXT = "breach_next";

    static void run(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        ModuleState m = n.ins.module;
        String place = place(c.level, n.pos);
        if (place == null) {
            m.status = "works.relicforge.status.breach_key";
            forget(c, n);
            return;
        }
        long next = next(n.ins);
        // The shaft is walked when it starts and again at each draw, not every second.
        if (next == 0 && !deep(c.level, m)) {
            m.status = "works.relicforge.status.breach_shallow";
            return;
        }
        double cost = GrandWorks.upkeep(n.ins, GrandRules.BREACH_UPKEEP) * WorksRules.CYCLE_TICKS / 20.0;
        if (n.ins.charge < cost) {
            // Short a second: it waits, but keeps its place toward the next draw.
            m.status = "works.relicforge.status.breach_starved";
            return;
        }
        double before = n.ins.charge;
        n.ins.charge -= cost;
        WorksRuntime.syncCharge(c, n, before);
        m.status = "works.relicforge.status.breach_drilling";
        rumble(c, n);
        if (next == 0 || next > c.now + GrandRules.BREACH_GAP) {
            setNext(c, n, c.now + GrandRules.BREACH_GAP);
            return;
        }
        if (c.now < next) return;
        if (m.roomOut() < 8) {
            m.status = "works.relicforge.status.breach_full";
            return;
        }
        setNext(c, n, c.now + GrandRules.BREACH_GAP);
        if (!deep(c.level, m)) {
            m.status = "works.relicforge.status.breach_shallow";
            forget(c, n);
            return;
        }
        draw(c, n, place);
        boolean sealed = seals(c, n) >= GrandRules.BREACH_SEALS;
        if (c.level.random.nextDouble() < GrandRules.breachIncursion(sealed)) incursion(c, n, place);
    }

    private static void forget(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        if (n.ins.settings.remove(NEXT) != null) c.data.setDirty();
    }

    private static long next(Inscription ins) {
        try {
            return Long.parseLong(ins.settings.getOrDefault(NEXT, "0"));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static void setNext(WorksRuntime.Cycle c, WorksRuntime.Node n, long at) {
        n.ins.settings.put(NEXT, Long.toString(at));
        c.data.setDirty();
    }

    /** The place its framed key opens onto, or null without one. */
    static String place(ServerLevel level, BlockPos key) {
        for (ItemFrame f : level.getEntitiesOfClass(ItemFrame.class, new AABB(key).inflate(1))) {
            if (!f.getPos().relative(f.getDirection().getOpposite()).equals(key)) continue;
            ItemStack s = f.getItem();
            String badge = s.is(ModItems.NAME_BADGE.get()) ? BossKeepsakeItem.level(s) : null;
            if (badge != null && !"abyss".equals(badge) && BossSheet.of(badge) == null) badge = null;
            var id = net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(s.getItem());
            String own = id != null && RelicForge.MODID.equals(id.getNamespace()) ? id.getPath() : null;
            String place = GrandRules.breachPlace(badge, s.is(ModItems.HEGEMON_MODEL.get()), own);
            if (place != null) return place;
        }
        return null;
    }

    /** Whether its shaft runs open from its mouth down to near the bottom of the world: its middle and its four corners. */
    private static boolean deep(ServerLevel level, ModuleState m) {
        if (m.shape.space().isEmpty()) return false;
        int x0 = Integer.MAX_VALUE, z0 = x0, x1 = Integer.MIN_VALUE, z1 = x1, y = 0;
        for (Cell c : m.shape.space()) {
            x0 = Math.min(x0, c.x()); z0 = Math.min(z0, c.z());
            x1 = Math.max(x1, c.x()); z1 = Math.max(z1, c.z());
            y = c.y();
        }
        int[][] columns = {{(x0 + x1) / 2, (z0 + z1) / 2}, {x0, z0}, {x0, z1}, {x1, z0}, {x1, z1}};
        int floor = level.getMinBuildHeight() + GrandRules.BREACH_FLOOR;
        for (int[] col : columns) {
            BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(col[0], y, col[1]);
            while (at.getY() > floor) {
                at.move(0, -1, 0);
                // Water and lava fill a shaft without closing it; a solid block (waterlogged or not) does.
                var state = level.getBlockState(at);
                if (!state.isAir() && !(state.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock)) return false;
            }
        }
        return true;
    }

    /** The middle of its shaft's mouth. */
    private static BlockPos mouth(ModuleState m) {
        long sx = 0, sz = 0;
        int y = 0;
        for (Cell c : m.shape.space()) {
            sx += c.x();
            sz += c.z();
            y = c.y();
        }
        int size = Math.max(1, m.shape.space().size());
        return new BlockPos((int) Math.floorDiv(sx, size), y, (int) Math.floorDiv(sz, size));
    }

    /** Conduits carved on the top of its ring: its seal faces. */
    private static int seals(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        int k = 0;
        for (Cell b : n.ins.module.shape.blocks()) if (c.conduits.contains(b.face(Side.UP))) k++;
        return k;
    }

    /** One draw: the place's materials into its outflow buffer. */
    private static void draw(WorksRuntime.Cycle c, WorksRuntime.Node n, String place) {
        BossSheet sheet = BossSheet.of(place);
        String material = sheet == null ? null : sheet.material();
        List<String> ids = GrandRules.breachDraw(place, material, new Random(c.level.random.nextLong()));
        for (String id : ids) {
            ResourceLocation rl = id.contains(":") ? ResourceLocation.tryParse(id) : RelicForge.id(id);
            Item item = rl == null ? null : ForgeRegistries.ITEMS.getValue(rl);
            if (item == null || item == Items.AIR) continue;
            ModuleState.add(n.ins.module.out, new ItemStack(item));
        }
        c.data.setDirty();
        BlockPos mouth = WorksTerrain.pos(n.ins.module.shape.space().iterator().next());
        c.level.playSound(null, mouth, SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), SoundSource.BLOCKS, 1.2f, 0.6f);
        c.level.sendParticles(ParticleTypes.REVERSE_PORTAL, mouth.getX() + 0.5, mouth.getY() + 0.5, mouth.getZ() + 0.5, 40, 1, 0.5, 1, 0.05);
    }

    /** The drill's noise and its shaft's glow while it runs. */
    private static void rumble(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        if (n.ins.module.cycle % 4 != 0) return;
        BlockPos mouth = WorksTerrain.pos(n.ins.module.shape.space().iterator().next());
        c.level.playSound(null, mouth, SoundEvents.GRINDSTONE_USE, SoundSource.BLOCKS, 0.5f, 0.4f);
        c.level.sendParticles(ParticleTypes.SMOKE, mouth.getX() + 0.5, mouth.getY(), mouth.getZ() + 0.5, 6, 1, 0.2, 1, 0.01);
    }

    /** What lives there comes up: one to three of them, out round the ring. */
    private static void incursion(WorksRuntime.Cycle c, WorksRuntime.Node n, String place) {
        ServerLevel level = c.level;
        if (level.getDifficulty() == Difficulty.PEACEFUL) return;
        BlockPos mid = mouth(n.ins.module);
        // Nothing comes up to an empty site, and no more once enough are already loose round it.
        if (level.getNearestPlayer(mid.getX() + 0.5, mid.getY(), mid.getZ() + 0.5, INCURSION_PLAYER, false) == null) return;
        AABB round = new AABB(mid).inflate(INCURSION_PLAYER);
        int loose = level.getEntitiesOfClass(Facsimile.class, round).size() + level.getEntitiesOfClass(AnnexConstruct.class, round).size();
        if (loose >= INCURSION_CAP) return;
        int count = Math.min(1 + level.random.nextInt(3), INCURSION_CAP - loose), r = n.ins.module.shape.size() / 2 + 2, made = 0;
        for (int attempt = 0; attempt < count * 6 && made < count; attempt++) {
            double a = level.random.nextDouble() * Math.PI * 2;
            int x = mid.getX() + (int) Math.round(Math.cos(a) * (r + level.random.nextInt(3)));
            int z = mid.getZ() + (int) Math.round(Math.sin(a) * (r + level.random.nextInt(3)));
            BlockPos at = ground(level, new BlockPos(x, mid.getY() + 3, z));
            if (at == null || !level.isPositionEntityTicking(at)) continue;
            if (spawn(level, at, place)) made++;
        }
        if (made == 0) return;
        level.playSound(null, n.pos, SoundEvents.WARDEN_EMERGE, SoundSource.HOSTILE, 1.5f, 0.8f);
        for (ServerPlayer p : level.players()) {
            if (p.blockPosition().distSqr(n.pos) < 64 * 64) {
                p.displayClientMessage(Component.translatable("message.relicforge.breach.incursion").withStyle(ChatFormatting.DARK_RED), true);
            }
        }
    }

    /** How near a player must be for an incursion, and the most of them loose round it at once. */
    static final int INCURSION_PLAYER = 48, INCURSION_CAP = 6;

    /** Standing room at or below {@code from} (a solid floor, two open blocks above it), or null within 12 blocks. */
    public static BlockPos ground(ServerLevel level, BlockPos from) {
        BlockPos.MutableBlockPos at = from.mutable();
        for (int i = 0; i < 15; i++, at.move(0, -1, 0)) {
            BlockPos below = at.below();
            if (level.getBlockState(below).isFaceSturdy(level, below, net.minecraft.core.Direction.UP)
                    && level.getBlockState(at).getCollisionShape(level, at).isEmpty() && level.getFluidState(at).isEmpty()
                    && level.getBlockState(at.above()).getCollisionShape(level, at.above()).isEmpty()) {
                return at.immutable();
            }
        }
        return null;
    }

    /** One of {@code place}'s creatures at {@code at} (Nether/End step 8: a Dragon's tear spills them too). */
    public static boolean spawn(ServerLevel level, BlockPos at, String place) {
        // Nether/End step 7: the plant sends its Stokers up, the Interstice its Splicers.
        if ("plant".equals(place)) return com.jams.relicforge.plenum.Stokers.stoker(level, at, level.random.nextLong()) != null;
        if ("interstice".equals(place)) return com.jams.relicforge.interstice.Splicers.splicer(level, at, level.random.nextLong()) != null;
        if ("annex".equals(place)) return AnnexConstruct.make(level, at, level.random.nextInt(1 << 30), 2 * Hegemon.MIN_STRAIN) != null;
        // The Abyss's water mimics only come where a disguise fits; elsewhere a Facsimile comes up instead.
        if ("abyss".equals(place) && com.jams.relicforge.backrooms.AbyssSpawns.waterMimic(level, at) != null) return true;
        Facsimile f = ModEntities.FACSIMILE.get().create(level);
        if (f == null) return false;
        f.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.random.nextFloat() * 360, 0);
        f.finalizeSpawn(level, level.getCurrentDifficultyAt(at), MobSpawnType.EVENT, null, null);
        if (!level.noCollision(f)) {
            f.discard();
            return false;
        }
        level.addFreshEntityWithPassengers(f);
        level.sendParticles(ParticleTypes.PORTAL, f.getX(), f.getY() + 1, f.getZ(), 20, 0.4, 0.8, 0.4, 0.2);
        return true;
    }

    // --- its page ------------------------------------------------------------------------------------------

    static void notes(ServerLevel level, BlockPos pos, Inscription ins, ModuleState m, List<Map<String, Object>> notes) {
        notes.add(Txt.of("works.relicforge.note.breach_core"));
        String place = place(level, pos);
        if (place != null) notes.add(Txt.of("works.relicforge.note.breach_place", Txt.of("works.relicforge.breach.place." + place)));
        notes.add(Txt.of("works.relicforge.note.breach_upkeep", GrandRules.BREACH_UPKEEP, (double) (GrandRules.BREACH_GAP / 1200)));
        long next = next(ins);
        if (next > 0 && place != null) {
            notes.add(Txt.of("works.relicforge.note.breach_next", (double) Math.max(0, (next - level.getGameTime()) / 20)));
        }
        notes.add(Txt.of("works.relicforge.note.breach_seals", (double) GrandRules.BREACH_SEALS,
                (double) Math.round(GrandRules.breachIncursion(false) * 100), (double) Math.round(GrandRules.breachIncursion(true) * 100)));
    }
}
