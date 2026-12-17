package com.jams.relicforge.client.workshop;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.assembly.FitAnchors;
import com.jams.relicforge.core.workshop.Stage;
import com.jams.relicforge.core.workshop.WorkState;
import com.jams.relicforge.registry.ModItems;
import com.jams.relicforge.workshop.WorkpieceNbt;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.ChunkRenderTypeSet;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.client.model.BakedModelWrapper;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Workshop guidance T1 and T3 (Jams 2026-12-17): a cast workpiece is drawn in its kind's own shape from the first pour,
 * so a blade looks like a blade, and its surface says what it still needs: rough with a sprue stub fresh from the mold,
 * black scale after the hammer, blued once quenched, bright once finished, with a faint glint once bound (tint
 * {@link #STAGE}, coloured by {@link #colour}). A Traveller card hangs from its grip on a cord. Kinds with a fitting
 * core use the bare core (the fittings come later); others their whole model. Other works keep the billet.
 */
public final class WorkpieceModels {
    private WorkpieceModels() {}

    /** The tint every quad of a cast piece is drawn with: its stage's colour, glowing with its heat. */
    public static final int STAGE = 40;

    static final ResourceLocation SPRUE = RelicForge.id("item/workpiece/sprue");
    static final ResourceLocation TRAVELLER = RelicForge.id("item/workpiece/traveller");

    private static final Map<String, BakedModel> SHAPES = new HashMap<>();
    private static final Map<String, BakedModel> HELD = new HashMap<>();
    private static final Map<String, BakedModel> BUILT = new HashMap<>();
    private static BakedModel sprue, traveller;
    private static final Cache<CompoundTag, BakedModel> BY_TAG = CacheBuilder.newBuilder().weakKeys().maximumSize(512).build();

    public static void register(ModelEvent.RegisterAdditional event) {
        event.register(SPRUE);
        event.register(TRAVELLER);
    }

    /** After {@link ComposedModels#wrap}: keeps each kind's shape and wraps the workpiece's item model. */
    public static void wrap(ModelEvent.ModifyBakingResult event) {
        SHAPES.clear();
        HELD.clear();
        BUILT.clear();
        BY_TAG.invalidateAll();
        Map<ResourceLocation, BakedModel> models = event.getModels();
        BakedModel missing = models.get(net.minecraft.client.resources.model.ModelBakery.MISSING_MODEL_LOCATION);
        sprue = usable(models.get(SPRUE), missing);
        traveller = usable(models.get(TRAVELLER), missing);
        for (ArtifactKind k : ArtifactKind.values()) {
            net.minecraft.world.item.Item item;
            try {
                item = ModItems.artifact(k);
            } catch (RuntimeException e) {
                continue;
            }
            ResourceLocation key = item == null ? null : ForgeRegistries.ITEMS.getKey(item);
            if (key == null) continue;
            BakedModel whole = usable(models.get(new ModelResourceLocation(key, "inventory")), missing);
            if (whole == null) continue;
            String kind = k.id();
            BakedModel core = FitAnchors.KINDS.contains(kind) ? usable(models.get(ComposedModels.core(kind)), missing) : null;
            SHAPES.put(kind, core != null ? core : whole);
            HELD.put(kind, whole);
        }
        ResourceLocation key = ForgeRegistries.ITEMS.getKey(ModItems.WORKPIECE.get());
        if (key == null) return;
        ModelResourceLocation mrl = new ModelResourceLocation(key, "inventory");
        BakedModel billet = models.get(mrl);
        if (billet != null) models.put(mrl, new Wrapped(billet));
    }

    @Nullable
    private static BakedModel usable(@Nullable BakedModel m, @Nullable BakedModel missing) {
        return m == null || m == missing ? null : m;
    }

    /** What a cast piece looks like at this point of its route (the stages it has done). */
    public static String look(WorkState w) {
        if (w.done(Stage.SOUL)) return "bound";
        if (w.done(Stage.FINISH)) return "finished";
        if (w.done(Stage.QUENCH)) return "quenched";
        if (w.done(Stage.SHAPE)) return "shaped";
        return "cast";
    }

    /** The stage colour of tint {@link #STAGE}, drawn toward the heat's glow while the piece is hot. */
    public static int colour(ItemStack stack, long now) {
        WorkState w = WorkpieceNbt.read(stack);
        int base = switch (look(w)) {
            case "bound" -> 0xD6CEF2;
            case "finished" -> 0xDCE0E4;
            case "quenched" -> 0x7E8CA0;
            case "shaped" -> 0x4C4642;
            default -> 0x9C9286; // rough cast iron-grey with the mold's sand on it
        };
        double heat = now < 0 ? 0 : WorkpieceNbt.heat(stack, now);
        if (heat <= 0) return base;
        int glow = WorkpieceNbt.heatColor(heat);
        double f = Math.min(1, heat * 1.1);
        return mix(base, glow, f);
    }

    private static int mix(int a, int b, double f) {
        int r = (int) Math.round((a >> 16 & 255) * (1 - f) + (b >> 16 & 255) * f);
        int g = (int) Math.round((a >> 8 & 255) * (1 - f) + (b >> 8 & 255) * f);
        int bl = (int) Math.round((a & 255) * (1 - f) + (b & 255) * f);
        return r << 16 | g << 8 | bl;
    }

    /** The workpiece's item model: a cast piece in its kind's shape, anything else the billet. */
    private static final class Wrapped extends BakedModelWrapper<BakedModel> {
        private final ItemOverrides overrides;

        Wrapped(BakedModel billet) {
            super(billet);
            this.overrides = new ItemOverrides() {
                @Nullable
                @Override
                public BakedModel resolve(BakedModel model, ItemStack stack, @Nullable ClientLevel level, @Nullable LivingEntity entity, int seed) {
                    CompoundTag tag = stack.getTag();
                    if (tag == null || !WorkpieceNbt.is(stack)) return billet;
                    BakedModel known = BY_TAG.getIfPresent(tag);
                    if (known != null) return known;
                    WorkState w = WorkpieceNbt.read(stack);
                    BakedModel out = billet;
                    if (w.cast() && w.lean != null && SHAPES.containsKey(w.lean)) {
                        String look = look(w);
                        String key = w.lean + "|" + look;
                        out = BUILT.computeIfAbsent(key, x -> build(w.lean, look));
                    }
                    BY_TAG.put(tag, out);
                    return out;
                }
            };
        }

        @Override
        public ItemOverrides getOverrides() {
            return overrides;
        }
    }

    private static BakedModel build(String kind, String look) {
        BakedModel shape = SHAPES.get(kind);
        List<BakedQuad> quads = new ArrayList<>();
        RandomSource rand = RandomSource.create(0);
        for (Direction d : DIRS) for (BakedQuad q : shape.getQuads(null, d, rand)) quads.add(retint(q, STAGE, 0, 0, 0));
        double[] b = FitAnchors.bounds(kind);
        if (b == null) b = new double[]{4, 0, 6, 12, 16, 10};
        double cx = (b[0] + b[3]) / 2, cz = (b[2] + b[5]) / 2;
        // The sprue stands where the metal came in: the far end of the head, broken off at the hammer.
        if (sprue != null && look.equals("cast")) {
            for (Direction d : DIRS) for (BakedQuad q : sprue.getQuads(null, d, rand)) quads.add(retint(q, STAGE, cx - 8, b[4] - 8.4, cz - 8));
        }
        // The Traveller hangs from the grip (or the haft's foot), where tongs or a hand would hold it.
        if (traveller != null) {
            double[] at = grip(kind);
            double x = at != null ? at[0] : cx, y = at != null ? at[1] : b[1] + 1, z = at != null ? at[2] : cz;
            for (Direction d : DIRS) for (BakedQuad q : traveller.getQuads(null, d, rand)) quads.add(retint(q, q.getTintIndex(), x - 8 + 0.5, y - 8, z - 8));
        }
        return new Drawn(HELD.getOrDefault(kind, shape), shape, quads);
    }

    @Nullable
    private static double[] grip(String kind) {
        for (String slot : new String[]{"grip", "haft", "wrap"}) {
            double[] a = FitAnchors.of(kind, slot);
            if (a != null) return a;
        }
        return null;
    }

    private static final Direction[] DIRS = {null, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};

    /** A copy of {@code q} with tint {@code tint}, moved by (dx, dy, dz) model pixels. */
    private static BakedQuad retint(BakedQuad q, int tint, double dx, double dy, double dz) {
        int[] v = q.getVertices().clone();
        if (dx != 0 || dy != 0 || dz != 0) {
            int stride = v.length / 4;
            for (int i = 0; i < 4; i++) {
                int o = i * stride;
                v[o] = Float.floatToRawIntBits(Float.intBitsToFloat(v[o]) + (float) (dx / 16));
                v[o + 1] = Float.floatToRawIntBits(Float.intBitsToFloat(v[o + 1]) + (float) (dy / 16));
                v[o + 2] = Float.floatToRawIntBits(Float.intBitsToFloat(v[o + 2]) + (float) (dz / 16));
            }
        }
        return new BakedQuad(v, tint, q.getDirection(), q.getSprite(), q.isShade());
    }

    /** A built look: its quads, drawn with the hand transforms of the kind's finished item. */
    private static final class Drawn extends BakedModelWrapper<BakedModel> {
        private final List<BakedQuad> quads;
        private final BakedModel shape;

        Drawn(BakedModel transforms, BakedModel shape, List<BakedQuad> quads) {
            super(transforms);
            this.shape = shape;
            this.quads = List.copyOf(quads);
        }

        @Override
        public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand) {
            return side == null ? quads : List.of();
        }

        @Override
        public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand, ModelData data,
                                        @Nullable RenderType type) {
            return side == null ? quads : List.of();
        }

        @Override
        public ItemOverrides getOverrides() {
            return ItemOverrides.EMPTY;
        }

        @Override
        public List<BakedModel> getRenderPasses(ItemStack stack, boolean fabulous) {
            return List.of(this);
        }

        @Override
        public List<RenderType> getRenderTypes(ItemStack stack, boolean fabulous) {
            return shape.getRenderTypes(stack, fabulous);
        }

        @Override
        public ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource rand, ModelData data) {
            return shape.getRenderTypes(state, rand, data);
        }
    }
}
