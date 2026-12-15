package com.jams.relicforge.client.gun;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.assembly.Assembly;
import com.jams.relicforge.core.assembly.AssemblyCompiler;
import com.jams.relicforge.core.assembly.Family;
import com.jams.relicforge.core.assembly.FrameSize;
import com.jams.relicforge.core.assembly.GunState;
import com.jams.relicforge.core.assembly.Hands;
import com.jams.relicforge.core.assembly.LayoutData;
import com.jams.relicforge.core.assembly.Part;
import com.jams.relicforge.item.ComponentItem;
import com.jams.relicforge.registry.ModItems;
import com.jams.relicforge.workshop.Frames;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.mojang.math.Transformation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.ChunkRenderTypeSet;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.client.model.BakedModelWrapper;
import net.minecraftforge.client.model.QuadTransformers;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.registries.ForgeRegistries;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Assemblies step 4c: a built Lockwork piece drawn from its parts, exactly where the Assembly Bench seats them
 * (core.assembly.LayoutData, the same anchors the mockups and the bench use), so the gun in the hand is the gun on the
 * bench. The frame keeps its own tints (its metal, rank and alloy); each part's metal, trim and dark faces get their own
 * tint ({@link #TINT} + 3 * its slot + 0/1/2), its metal's colour, the barrel and muzzle reddening as they heat. Its
 * transforms are worked out from the gun's own bounds: a long rifle fits its slot, and in the hand it is held at its grip.
 */
public final class GunModels {
    private GunModels() {}

    public static final int TINT = 20;

    private static final Map<ResourceLocation, BakedModel> PARTS = new HashMap<>();
    private static final Map<String, GunModel> COMPOSED = new HashMap<>();

    static ResourceLocation model(String name) {
        return RelicForge.id("item/assembly/" + name);
    }

    static ResourceLocation frame(FrameSize size) {
        return model("frame_lockwork_" + size.id());
    }

    /** The frame models the composer can draw on: Lockwork in its three sizes, the other families standard only. */
    static final List<String> FRAMES = List.of("frame_lockwork_compact", "frame_lockwork_standard", "frame_lockwork_heavy",
            "frame_bellows_standard", "frame_drive_standard", "frame_tool_standard");

    /** The kinds whose item model is drawn from their parts. */
    static final List<ArtifactKind> KINDS = List.of(ArtifactKind.LOCKWORK, ArtifactKind.BELLOWS);

    static ResourceLocation frame(Assembly a) {
        String fam = a.family().id();
        return fam.equals("lockwork") ? frame(a.size()) : model("frame_" + fam + "_standard");
    }

    /** ModelEvent.RegisterAdditional: every part and frame model, baked on their own to be put together. */
    public static void register(ModelEvent.RegisterAdditional event) {
        for (String name : LayoutData.MODELS) event.register(model(name));
        for (String name : LayoutData.BARE) event.register(model(name));
        for (String name : LayoutData.ACTIONS) event.register(model(name));
        for (String name : LayoutData.ROUNDS) event.register(model(name));
        for (String f : FRAMES) event.register(model(f));
        for (String r : RIG_MODELS) event.register(rigModel(r));
    }

    /** Rig parts drawn fitted to each forged kind (tools/gen_rig_models.py): models/item/rig/<kind>/<name>. */
    private static final List<String> RIG_MODELS = rigModels();

    private static List<String> rigModels() {
        List<String> out = new ArrayList<>();
        for (String k : List.of("blade", "dagger", "greatsword", "katana", "rapier", "claws", "battleaxe", "hammer", "spear", "scythe", "mace", "polearm"))
            for (String n : List.of("housing", "drive_chain", "drive_piston", "drive_flywheel", "drive_arc_coil", "reservoir_vial", "reservoir_coil"))
                out.add(k + "/" + n);
        for (String k : List.of("pickaxe", "shovel", "hatchet", "hoe"))
            for (String n : List.of("housing", "seat_enchant", "reservoir_vial", "reservoir_coil"))
                out.add(k + "/" + n);
        return List.copyOf(out);
    }

    static ResourceLocation rigModel(String name) {
        return RelicForge.id("item/rig/" + name);
    }

    /** ModelEvent.ModifyBakingResult: keeps the parts and wraps the Lockwork frame's item model. */
    public static void wrap(ModelEvent.ModifyBakingResult event) {
        PARTS.clear();
        COMPOSED.clear();
        RIGS.clear();
        Map<ResourceLocation, BakedModel> models = event.getModels();
        BakedModel missing = models.get(net.minecraft.client.resources.model.ModelBakery.MISSING_MODEL_LOCATION);
        for (String name : LayoutData.MODELS) keep(models, missing, model(name));
        for (String name : LayoutData.BARE) keep(models, missing, model(name));
        for (String name : LayoutData.ACTIONS) keep(models, missing, model(name));
        for (String name : LayoutData.ROUNDS) keep(models, missing, model(name));
        for (String f : FRAMES) keep(models, missing, model(f));
        for (String r : RIG_MODELS) keep(models, missing, rigModel(r));
        for (ArtifactKind kind : KINDS) {
            ResourceLocation key = ForgeRegistries.ITEMS.getKey(ModItems.artifact(kind));
            if (key == null) continue;
            ModelResourceLocation mrl = new ModelResourceLocation(key, "inventory");
            BakedModel original = models.get(mrl);
            if (original != null) models.put(mrl, new Wrapped(original));
        }
    }

    private static void keep(Map<ResourceLocation, BakedModel> models, BakedModel missing, ResourceLocation id) {
        BakedModel m = models.get(id);
        if (m != null && m != missing) PARTS.put(id, m);
    }

    /** The gun model a held Lockwork piece draws with (its parts), or null. */
    @Nullable
    public static GunModel of(ItemStack stack) {
        Assembly a = Frames.assembly(stack);
        if (a == null) return null;
        boolean out = feedOut(stack, a);
        String key = a.encode() + (out ? "#out" : "");
        GunModel g = COMPOSED.get(key);
        if (g == null) {
            g = compose(a, out);
            if (g == null) return null;
            if (COMPOSED.size() > 512) COMPOSED.clear();
            COMPOSED.put(key, g);
        }
        return g;
    }

    /** Mid-reload (between pulling the old one and seating the new), a box, stick or drum magazine is out of the gun. */
    private static boolean feedOut(ItemStack stack, Assembly a) {
        if (!magazine(a)) return false;
        float p = reloadProgress(stack, 0);
        return p >= MAG_OUT && p < MAG_IN;
    }

    /** Reload beats, as fractions of the reload: the old magazine comes out, the new one is seated. */
    public static final float MAG_OUT = 0.15f, MAG_IN = 0.72f;

    /** Whether the build's feed is a magazine that comes out whole (box, stick, drum). */
    public static boolean magazine(Assembly a) {
        Part feed = a.part("feed");
        return feed != null && (feed.variant().equals("box") || feed.variant().equals("stick") || feed.variant().equals("drum"));
    }

    /** Where a part's attach point sits on its frame, in model pixels (LayoutData's keys). */
    @Nullable
    static double[] anchor(Assembly a, String slot, Part p) {
        String fam = a.family().id();
        if (!fam.equals("lockwork")) return LayoutData.ANCHORS.get(fam + "|" + slot);
        String m = a.mount().id();
        String bv = a.has("barrel") ? a.part("barrel").variant() : "standard";
        String key = switch (slot) {
            case "muzzle" -> "lockwork|" + m + "|muzzle||" + bv;
            case "under" -> "lockwork|" + m + "|under|" + p.variant() + "|" + bv;
            case "feed" -> p.variant().equals("tube") ? "lockwork|" + m + "|feed|tube|" + bv : "lockwork|" + m + "|feed|" + p.variant();
            default -> "lockwork|" + m + "|" + slot;
        };
        return LayoutData.ANCHORS.get(key);
    }

    /** How far through a reload the held piece is, 0..1, or -1 when it isn't reloading. */
    public static float reloadProgress(ItemStack stack, float pt) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return -1;
        GunState s = com.jams.relicforge.gun.GunService.state(stack);
        long now = level.getGameTime();
        if (!s.reloading(now)) return -1;
        var p = Frames.profile(stack);
        int total = p == null ? 40 : com.jams.relicforge.core.assembly.GunRules.reloadTicks(p);
        return Mth.clamp(1 - (float) (s.reloadAt - (now + pt)) / total, 0, 1);
    }

    @Nullable
    static GunModel compose(Assembly a, boolean feedOut) {
        BakedModel frame = PARTS.get(frame(a));
        if (frame == null) return null;
        RandomSource rand = RandomSource.create(42);
        Map<Direction, List<BakedQuad>> sides = new EnumMap<>(Direction.class);
        List<BakedQuad> loose = new ArrayList<>();
        for (Direction d : Direction.values()) sides.put(d, new ArrayList<>(frame.getQuads(null, d, rand)));
        loose.addAll(frame.getQuads(null, null, rand));
        Bounds all = new Bounds();
        Map<String, double[]> slotAt = new java.util.HashMap<>();
        Map<String, double[]> touches = new java.util.HashMap<>();
        all.add(loose);
        for (List<BakedQuad> q : sides.values()) all.add(q);
        Bounds sight = null, bore = null, under = null, barrel = null, feedB = null, rear = new Bounds();
        List<BakedQuad> feedQuads = List.of();
        List<Family.Slot> slots = a.family().slots();
        // a fitted sight takes the frame's own sights off (Jams 2026-12-11): the raised rear always, the barrel's front
        // post unless the irons look down onto it
        Part sightPart = a.family() == Family.LOCKWORK ? a.part("sight") : null;
        boolean bareLock = sightPart != null;
        boolean bareBarrel = sightPart != null && !sightPart.variant().equals("irons");
        for (int i = 0; i < slots.size(); i++) {
            String slot = slots.get(i).id();
            Part p = a.part(slot);
            if (p == null) continue;
            boolean held = feedOut && slot.equals("feed"); // out of the gun: kept aside for the hand to carry
            String name = ComponentItem.model(p);
            if ((slot.equals("lock") && bareLock) || (slot.equals("barrel") && bareBarrel)) {
                if (LayoutData.BARE.contains(name + "_bare")) name = name + "_bare";
            }
            BakedModel m = PARTS.get(model(name));
            double[] at = anchor(a, slot, p);
            if (m == null || at == null) continue;
            Transformation t = new Transformation(new Matrix4f().translation((float) at[0] / 16f, (float) at[1] / 16f, (float) at[2] / 16f));
            var move = QuadTransformers.applying(t);
            int base = TINT + 3 * i;
            Bounds own = new Bounds();
            List<BakedQuad> mine = new ArrayList<>();
            for (Direction d : Direction.values()) {
                List<BakedQuad> q = retint(move.process(m.getQuads(null, d, rand)), base);
                own.add(q);
                mine.addAll(q);
                if (!held) sides.get(d).addAll(q);
            }
            List<BakedQuad> q = retint(move.process(m.getQuads(null, null, rand)), base);
            own.add(q);
            mine.addAll(q);
            if (slot.equals("feed")) {
                feedQuads = mine;
                feedB = own;
            }
            // where a hand holds it (Jams 2026-12-13 touch points): the grip for the main hand, a foregrip or handguard
            // or the barrel for the off hand
            double[] tp = LayoutData.TOUCH.get(name);
            if (tp != null && !held) touches.put(slot, new double[]{at[0] + 8 + tp[0], at[1] + 8 + tp[1], at[2] + 8 + tp[2], tp[3], tp[4], tp[5]});
            // the whole gun's size counts the feed even while it's out, so the gun doesn't grow mid-reload (Jams's clip)
            all.add(own);
            if (!own.empty()) slotAt.put(slot, new double[]{(own.min[0] + own.max[0]) / 2, (own.min[1] + own.max[1]) / 2, (own.min[2] + own.max[2]) / 2});
            if (held) continue;
            loose.addAll(q);
            if (slot.equals("stock") || slot.equals("grip")) rear.add(own);
            if (slot.equals("sight")) sight = own;
            // the bore: where a shot or a stream leaves (barrel and muzzle device, or a sprayer's nozzle)
            if (slot.equals("barrel") || slot.equals("muzzle") || slot.equals("nozzle")) {
                if (bore == null) bore = new Bounds();
                bore.add(own);
            }
            if (slot.equals("under") || slot.equals("tank")) under = own;
            if (slot.equals("barrel")) barrel = own;
        }
        // the moving parts (Jams 2026-12-12 mockups): at rest in the model everyone sees; first person draws them apart
        // and moves them (GunActions)
        List<Moving> moving = new ArrayList<>();
        Bounds forend = null;
        String lockKind = "";
        if (a.family() == Family.LOCKWORK && a.part("lock") != null) {
            lockKind = a.part("lock").variant();
            String mt = a.mount().id();
            int li = 0;
            for (int i = 0; i < slots.size(); i++) if (slots.get(i).id().equals("lock")) li = i;
            int base = TINT + 3 * li;
            boolean port = switch (lockKind) {
                case "semi", "burst", "auto", "pump" -> true;
                default -> false;
            };
            List<String> roles = new ArrayList<>();
            if (port) {
                List<BakedQuad> q = actionQuads("act_port_" + mt, null, base, rand);
                loose.addAll(q);
                all.add(q);
                roles.add("carrier");
                roles.add("case");
            }
            if (!lockKind.equals("pump") && port) roles.add("charger");
            if (lockKind.equals("bolt")) {
                roles.add("bolt");
                roles.add("handle");
            }
            for (String role : roles) {
                List<BakedQuad> q = actionQuads("act_" + role + "_" + mt, null, base, rand);
                if (q.isEmpty()) continue;
                Bounds b = new Bounds();
                b.add(q);
                moving.add(new Moving(role, q, b));
                if (role.equals("case")) continue; // only while jammed, and only in first person
                loose.addAll(q);
                all.add(b);
            }
            // the pump's forend: under whatever barrel is fitted, a little ahead of the receiver
            if (lockKind.equals("pump") && barrel != null && !barrel.empty()) {
                Transformation t = new Transformation(new Matrix4f().translation((float) (barrel.min[0] + 1.25 - 8) / 16f,
                        (float) (barrel.min[1] - 8) / 16f, 0));
                List<BakedQuad> q = actionQuads("act_forend_" + mt, t, base, rand);
                double[] ft = LayoutData.TOUCH.get("act_forend_" + mt);
                if (ft != null) touches.put("forend", new double[]{barrel.min[0] + 1.25 + ft[0], barrel.min[1] + ft[1], 8 + ft[2], ft[3], ft[4], ft[5]});
                if (!q.isEmpty()) {
                    forend = new Bounds();
                    forend.add(q);
                    moving.add(new Moving("forend", q, forend));
                    loose.addAll(q);
                    all.add(forend);
                }
            }
        }
        var profile = AssemblyCompiler.compile(a);
        // held at the grip (a hand's breadth below its anchor); sighted down the sight's line, or the receiver's top
        String fam = a.family().id();
        double[] grip = LayoutData.ANCHORS.getOrDefault(fam.equals("lockwork") ? "lockwork|" + a.mount().id() + "|grip" : fam + "|grip",
                new double[]{-5, -1, 0});
        double[] hold = {8 + grip[0], 8 + grip[1] - 1.2, 8};
        // the eye line (Jams 2026-12-10 ADS shots): through the rear notch to the barrel's front post, the middle of a
        // reflex lens, or down a scope's tube; with no sight, over the receiver to the post
        double[] eye, post = null;
        String optic = "none";
        boolean postOnBarrel = barrel != null && !barrel.empty() && a.part("barrel") != null && !a.part("barrel").variant().equals("cluster");
        double[] barrelPost = postOnBarrel ? new double[]{barrel.max[0] - 0.55, barrel.max[1], 8} : null;
        if (sight != null && !sight.empty()) {
            optic = a.part("sight").variant();
            double cx = (sight.min[0] + sight.max[0]) / 2;
            switch (optic) {
                case "irons" -> {
                    eye = new double[]{cx, sight.max[1] - 0.1, 8}; // level with the ears' tops, the post between them
                    post = barrelPost;
                }
                case "bead" -> {
                    // along the rib: the rear bead's top to the front bead's (Jams 2026-12-10: was looking into the receiver)
                    eye = new double[]{sight.min[0] + 0.3, sight.max[1] - 0.15, 8};
                    post = new double[]{sight.max[0] - 0.25, sight.max[1], 8};
                }
                case "reflex" -> eye = new double[]{cx, sight.min[1] + 1.2, 8}; // the middle of the mini reflex's window (2.4 gun units = 1.2 model px)
                default -> eye = new double[]{cx, sight.min[1] + 1.0, 8}; // a scope's tube
            }
        } else {
            eye = new double[]{hold[0], all.max[1] + 0.3, 8};
            post = barrelPost;
        }
        // the cheek rides the stock's comb: the eye never sits below the stock's top, or the stock fills the view
        if (!rear.empty() && !optic.startsWith("scope") && eye[1] < rear.max[1] + 0.5) eye[1] = rear.max[1] + 0.5;
        // the muzzle: the far end of the bore, on its centre line
        double[] muzzle = bore != null && !bore.empty()
                ? new double[]{bore.max[0], (bore.min[1] + bore.max[1]) / 2, (bore.min[2] + bore.max[2]) / 2}
                : new double[]{all.max[0], (all.min[1] + all.max[1]) / 2, 8};
        // the off hand: on a foregrip or tank if there is one, else under the barrel a third of the way along
        double[] fore, foreMid;
        if (under != null && !under.empty() && a.part("under") != null && !a.part("under").variant().equals("bayonet")) {
            fore = new double[]{(under.min[0] + under.max[0]) / 2, under.min[1] + 0.5, 8};
            foreMid = new double[]{fore[0], (under.min[1] + under.max[1]) / 2, 8};
        } else if (forend != null) {
            // a pump is held by its forend, and works it
            fore = new double[]{(forend.min[0] + forend.max[0]) / 2, forend.min[1] + 0.5, 8};
            foreMid = new double[]{fore[0], (forend.min[1] + forend.max[1]) / 2, 8};
        } else if (bore != null && !bore.empty() && a.family() == Family.LOCKWORK) {
            // the handguard: a hand's width ahead of the receiver, a third of the way along the barrel, just under it
            double x = Math.max(hold[0] + 4, bore.min[0] + (bore.max[0] - bore.min[0]) * 0.35);
            fore = new double[]{Math.min(x, bore.max[0] - 2), bore.min[1] - 0.2, 8};
            // what the hand closes round there: the barrel's own height at that point, not the muzzle device's
            Bounds b = barrel != null && !barrel.empty() ? barrel : bore;
            foreMid = new double[]{fore[0], (b.min[1] + b.max[1]) / 2, 8};
        } else {
            fore = new double[]{hold[0] + (all.max[0] - hold[0]) * 0.45, hold[1] + 2.5, 8};
            foreMid = fore;
        }
        GunModel out = new GunModel(frame, sides, loose, all, hold, eye, muzzle, fore, post, optic, profile.hands, a.size());
        out.foreMid = foreMid;
        // an empty slot's point on the frame (the Assembly Bench's leader lines): where a usual part for it would sit
        for (Family.Slot fs : slots) {
            if (slotAt.containsKey(fs.id())) continue;
            String v = switch (fs.id()) {
                case "feed" -> "box";
                case "under" -> "foregrip";
                default -> "";
            };
            double[] at = anchor(a, fs.id(), Part.of(fs.kind(), v, a.mount(), "", 0, 0));
            if (at != null) slotAt.put(fs.id(), new double[]{at[0] + 8, at[1] + 8, at[2] + 8});
        }
        out.slotAt = Map.copyOf(slotAt);
        out.moving = List.copyOf(moving);
        out.mainTouch = touches.get("grip");
        double[] offT = touches.get("forend");
        if (offT == null && a.part("under") != null) offT = touches.get("under");
        if (offT == null && touches.containsKey("barrel")) {
            offT = touches.get("barrel").clone();
            offT[0] = Math.max(offT[0], hold[0] + 4); // a hand's width ahead of the grip, as before
        }
        out.offTouch = offT;
        out.lockKind = lockKind;
        out.feedQuads = List.copyOf(feedQuads);
        out.feed = feedB == null || feedB.empty() ? null : feedB;
        out.feedKind = a.part("feed") == null ? "" : a.part("feed").variant();
        out.magazine = magazine(a);
        return out;
    }

    /** A round's quads (model space, centred on 0.5): {@code round_<kind>_<spent|live>}; empty if the model is missing. */
    static List<BakedQuad> roundQuads(String kind, boolean live) {
        BakedModel m = PARTS.get(model("round_" + kind + "_" + (live ? "live" : "spent")));
        if (m == null) return List.of();
        RandomSource rand = RandomSource.create(0);
        List<BakedQuad> out = new ArrayList<>();
        for (Direction d : Direction.values()) out.addAll(m.getQuads(null, d, rand));
        out.addAll(m.getQuads(null, null, rand));
        return out;
    }

    /** A moving part's quads (model space, tinted as the lock), moved by {@code t} if given; empty if the model is missing. */
    private static List<BakedQuad> actionQuads(String name, @Nullable Transformation t, int base, RandomSource rand) {
        BakedModel m = PARTS.get(model(name));
        if (m == null) return List.of();
        List<BakedQuad> out = new ArrayList<>();
        var move = t == null ? null : QuadTransformers.applying(t);
        for (Direction d : Direction.values()) out.addAll(m.getQuads(null, d, rand));
        out.addAll(m.getQuads(null, null, rand));
        return retint(move == null ? out : move.process(out), base);
    }

    /** One moving part of a gun: what it is (carrier, case, charger, bolt, handle, forend), its quads and their bounds. */
    public record Moving(String role, List<BakedQuad> quads, Bounds box) {}

    // --- a rig on a forged piece (Assemblies step 6) -----------------------------------------------------------

    private static final Map<String, BakedModel> RIGS = new HashMap<>();

    /**
     * A forged piece's rig parts (drive, reservoir, Enchant Seat), stood upright along the piece and placed on its own
     * fitting anchors (core.assembly.FitAnchors), tinted as a frame's parts are. Null when none can be drawn.
     */
    @Nullable
    public static BakedModel rig(Assembly a, String kind) {
        String key = kind + "#" + a.encode();
        BakedModel known = RIGS.get(key);
        if (known != null || RIGS.containsKey(key)) return known;
        Map<Direction, List<BakedQuad>> sides = new EnumMap<>(Direction.class);
        for (Direction d : Direction.values()) sides.put(d, new ArrayList<>());
        List<BakedQuad> loose = new ArrayList<>();
        RandomSource rand = RandomSource.create(42);
        List<Family.Slot> slots = a.family().slots();
        BakedModel first = null;
        boolean housed = false;
        for (int i = 0; i < slots.size(); i++) {
            String slot = slots.get(i).id();
            Part p = a.part(slot);
            if (p == null || slot.equals("head")) continue;
            int base = TINT + 3 * i;
            // fitted to the kind (Jams 2026-12-10: in line with the mockups): the drive or seat brings its housing
            BakedModel fitted = PARTS.get(rigModel(kind + "/" + slot + "_" + p.variant()));
            if (fitted != null) {
                if (first == null) first = fitted;
                add(sides, loose, fitted, null, base, rand);
                BakedModel housing = PARTS.get(rigModel(kind + "/housing"));
                if (!housed && housing != null && !slot.equals("reservoir")) {
                    add(sides, loose, housing, null, base, rand);
                    housed = true;
                }
                continue;
            }
            BakedModel m = PARTS.get(model(ComponentItem.model(p)));
            double[] at = rigAnchor(kind, slot);
            if (m == null || at == null) continue;
            if (first == null) first = m;
            // parts are modelled lying along x; a forged piece stands along y
            Matrix4f mat = new Matrix4f().translation((float) at[0] / 16f, (float) at[1] / 16f, (float) at[2] / 16f)
                    .rotateZ((float) Math.toRadians(90)).scale(0.8f).translate(-0.5f, -0.5f, -0.5f);
            add(sides, loose, m, QuadTransformers.applying(new Transformation(mat)), base, rand);
        }
        BakedModel out = first == null ? null : new GunModel(first, sides, loose, new Bounds(), new double[3], new double[3], new double[3], new double[3], null, "none", Hands.ONE, FrameSize.STANDARD);
        if (RIGS.size() > 512) RIGS.clear();
        RIGS.put(key, out);
        return out;
    }

    /** Where a rig part sits on a forged kind: a drive at the guard or haft, a seat on the haft, a reservoir by the grip. */
    @Nullable
    static double[] rigAnchor(String kind, String slot) {
        double[] a = switch (slot) {
            case "drive" -> first(kind, "guard", "haft", "wrap");
            case "seat" -> first(kind, "haft", "wrap", "grip");
            case "reservoir" -> first(kind, "grip", "wrap", "haft");
            default -> null;
        };
        if (a == null) return null;
        double[] out = a.clone();
        if (slot.equals("reservoir")) out[2] += 1.6; // hung on the side, clear of the hand
        if (slot.equals("seat")) out[1] += 2.5;
        return out;
    }

    private static double[] first(String kind, String... slots) {
        for (String s : slots) {
            double[] a = com.jams.relicforge.core.assembly.FitAnchors.of(kind, s);
            if (a != null) return a;
        }
        return null;
    }

    private static void add(Map<Direction, List<BakedQuad>> sides, List<BakedQuad> loose, BakedModel m,
                            @Nullable net.minecraftforge.client.model.IQuadTransformer move, int base, RandomSource rand) {
        for (Direction d : Direction.values()) {
            List<BakedQuad> q = m.getQuads(null, d, rand);
            sides.get(d).addAll(retint(move == null ? q : move.process(q), base));
        }
        List<BakedQuad> q = m.getQuads(null, null, rand);
        loose.addAll(retint(move == null ? q : move.process(q), base));
    }

    private static List<BakedQuad> retint(List<BakedQuad> in, int base) {
        List<BakedQuad> out = new ArrayList<>(in.size());
        for (BakedQuad q : in) {
            int t = q.getTintIndex();
            out.add(t < 0 || t > 2 ? q : new BakedQuad(q.getVertices(), base + t, q.getDirection(), q.getSprite(), q.isShade()));
        }
        return out;
    }

    /** A model's extent, in model pixels. */
    static final class Bounds {
        final double[] min = {1e9, 1e9, 1e9}, max = {-1e9, -1e9, -1e9};

        void add(List<BakedQuad> quads) {
            for (BakedQuad q : quads) {
                int[] v = q.getVertices();
                int stride = v.length / 4;
                for (int k = 0; k < 4; k++) {
                    for (int c = 0; c < 3; c++) {
                        double x = Float.intBitsToFloat(v[k * stride + c]) * 16;
                        min[c] = Math.min(min[c], x);
                        max[c] = Math.max(max[c], x);
                    }
                }
            }
        }

        void add(Bounds b) {
            for (int c = 0; c < 3; c++) {
                min[c] = Math.min(min[c], b.min[c]);
                max[c] = Math.max(max[c], b.max[c]);
            }
        }

        boolean empty() {
            return min[0] > max[0];
        }

        double[] centre() {
            return new double[]{(min[0] + max[0]) / 2, (min[1] + max[1]) / 2, (min[2] + max[2]) / 2};
        }
    }

    // --- tints ---------------------------------------------------------------------------------------------

    private static final Map<String, int[]> TINTS = new HashMap<>();
    private static final Map<String, boolean[]> HOT = new HashMap<>();

    /** A part's tint ({@link #TINT} + 3 * slot + 0 metal / 1 trim / 2 dark), the barrel and muzzle reddening with heat. */
    public static int tint(ItemStack stack, int tint) {
        CompoundTag tag = stack.getTag();
        if (tag == null) return -1;
        String enc = tag.getString(Frames.TAG);
        int[] known = TINTS.get(enc);
        if (known == null) {
            Assembly a = Frames.assembly(stack);
            if (a == null) a = Assembly.decode(enc); // a forged piece's rig (step 6)
            if (a == null) return -1;
            List<Family.Slot> slots = a.family().slots();
            known = new int[slots.size() * 3];
            for (int i = 0; i < slots.size(); i++) {
                Part p = a.part(slots.get(i).id());
                int metal = ComponentItem.tint(p == null ? "" : p.material());
                known[3 * i] = metal;
                var pk = slots.get(i).kind();
                known[3 * i + 1] = pk == com.jams.relicforge.core.assembly.PartKind.RESERVOIR ? 0x6FC8FF // a reservoir's Mana
                        : pk == com.jams.relicforge.core.assembly.PartKind.DRIVE ? 0xF0E078 // a drive's lit grooves
                        : pk == com.jams.relicforge.core.assembly.PartKind.SEAT ? 0xC070FF // a seat's enchant
                        : p != null && !p.runes().isEmpty() ? 0x9FE6F0 : 0xC8A060; // cut runes glow; else brass trim
                known[3 * i + 2] = shade(metal, 0.62);
            }
            boolean[] hot = new boolean[slots.size()];
            for (int i = 0; i < slots.size(); i++) {
                var kind = slots.get(i).kind();
                hot[i] = kind == com.jams.relicforge.core.assembly.PartKind.BARREL || kind == com.jams.relicforge.core.assembly.PartKind.MUZZLE
                        || kind == com.jams.relicforge.core.assembly.PartKind.NOZZLE;
            }
            if (TINTS.size() > 512) {
                TINTS.clear();
                HOT.clear();
            }
            TINTS.put(enc, known);
            HOT.put(enc, hot);
        }
        int k = tint - TINT;
        if (k < 0 || k >= known.length) return -1;
        int c = known[k];
        int slot = k / 3;
        // heat shows on the barrel and muzzle (or a sprayer's nozzle), never in words
        boolean[] hot = HOT.get(enc);
        if (hot != null && slot < hot.length && hot[slot]) {
            ClientLevel level = Minecraft.getInstance().level;
            if (level != null && tag.contains(com.jams.relicforge.gun.GunService.STATE)) {
                GunState s = com.jams.relicforge.gun.GunService.state(stack);
                double h = Math.min(1, s.heat(level.getGameTime(), AssemblyCompiler.COOL));
                if (h > 0.05) c = mix(c, 0xFF5A1E, Math.pow(h, 1.4) * 0.75);
            }
        }
        return c;
    }

    private static int shade(int rgb, double f) {
        return ((int) ((rgb >> 16 & 255) * f) << 16) | ((int) ((rgb >> 8 & 255) * f) << 8) | (int) ((rgb & 255) * f);
    }

    private static int mix(int a, int b, double t) {
        int r = (int) ((a >> 16 & 255) * (1 - t) + (b >> 16 & 255) * t);
        int g = (int) ((a >> 8 & 255) * (1 - t) + (b >> 8 & 255) * t);
        int bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
        return r << 16 | g << 8 | bl;
    }

    // --- the models --------------------------------------------------------------------------------------------

    /** The frame's item model, drawing a built frame from its parts. */
    private static final class Wrapped extends BakedModelWrapper<BakedModel> {
        private final ItemOverrides overrides;

        Wrapped(BakedModel original) {
            super(original);
            this.overrides = new ItemOverrides() {
                @Nullable
                @Override
                public BakedModel resolve(BakedModel model, ItemStack stack, @Nullable ClientLevel level, @Nullable LivingEntity entity, int seed) {
                    GunModel g = of(stack);
                    return g != null ? g : original;
                }
            };
        }

        @Override
        public ItemOverrides getOverrides() {
            return overrides;
        }
    }

    /** A gun put together: its quads, its bounds, where it's held and where it's sighted, and how it's carried. */
    public static final class GunModel extends BakedModelWrapper<BakedModel> {
        private final Map<Direction, List<BakedQuad>> sides;
        private final List<BakedQuad> loose;
        public final Bounds bounds;
        /** Model pixels: the hand's grip, the eye's line down the sight, where shots leave, where the off hand holds. */
        public final double[] hold, eye, muzzle, fore;
        /** The middle of what the off hand holds (barrel or handguard), straight above {@link #fore}. */
        public double[] foreMid;
        /** Each slot's point on the piece (model pixels): its fitted part's middle, or where one would sit. */
        public Map<String, double[]> slotAt = Map.of();

        /** The whole piece's extent (model pixels): {minX, minY, minZ, maxX, maxY, maxZ}. */
        public double[] extent() {
            return new double[]{bounds.min[0], bounds.min[1], bounds.min[2], bounds.max[0], bounds.max[1], bounds.max[2]};
        }
        /** The front post the eye lines up on (model pixels), or null where the sight has none (reflex, scope). */
        @Nullable
        public final double[] post;
        /** The feed's quads (model space, tinted as on the gun) and bounds, for a reload's hands; and its variant. */
        public List<BakedQuad> feedQuads = List.of();
        @Nullable
        public Bounds feed;
        public String feedKind = "";
        public boolean magazine;
        /** The moving parts, drawn apart in first person (GunActions), and the lock they belong to. */
        public List<Moving> moving = List.of();
        /** Touch points (model pixels, then the unit way into the part), or null: the grip, and the off hand's hold. */
        @Nullable
        public double[] mainTouch, offTouch;
        public String lockKind = "";
        private FirstPerson firstPersonView;
        /** The sight's variant: irons, bead, reflex, scope2, scope4, scope8, or none. */
        public final String optic;
        public final Hands hands;
        public final FrameSize size;

        GunModel(BakedModel frame, Map<Direction, List<BakedQuad>> sides, List<BakedQuad> loose, Bounds bounds, double[] hold, double[] eye,
                 double[] muzzle, double[] fore, @Nullable double[] post, String optic, Hands hands, FrameSize size) {
            super(frame);
            this.post = post;
            this.optic = optic;
            this.sides = sides;
            this.loose = List.copyOf(loose);
            this.bounds = bounds;
            this.hold = hold;
            this.eye = eye;
            this.muzzle = muzzle;
            this.fore = fore;
            this.hands = hands;
            this.size = size;
        }

        /** Whether aiming looks through a scope (the view goes to the scope's picture, the gun out of it). */
        public boolean scoped() {
            return optic.startsWith("scope");
        }

        /** Blocks per model pixel in first person: every build is sized to read at its class's length, whatever its parts. */
        public double scale() {
            double target = size == FrameSize.COMPACT ? 0.5 : size == FrameSize.HEAVY ? 1.0 : 0.8; // Jams 2026-12-10: less clutter
            return target / Math.max(8, length());
        }

        /** Blocks per model pixel in third person (Jams 2026-12-10: frames read far too small at the old sizes). */
        public double scaleWorn() {
            double target = size == FrameSize.COMPACT ? 0.65 : size == FrameSize.HEAVY ? 1.35 : 1.1;
            return target / Math.max(8, length());
        }

        /** Its length nose to tail, in model pixels. */
        public double length() {
            if (bounds.empty()) return 16;
            // a tall build (a sprayer's tank, a drum) reads as big as a long one
            return Math.max(bounds.max[0] - bounds.min[0], 1.5 * (bounds.max[1] - bounds.min[1]));
        }

        /**
         * Where model pixel {@code p} lands in the first-person hand pose {@code m} (the pose {@link GunPoses#place} left
         * and this model's first-person turn): the item renderer's own steps, done once on one point.
         */
        public org.joml.Vector3f firstPerson(Matrix4f m, double[] p) {
            double s = scale();
            org.joml.Vector4f v = new org.joml.Vector4f((float) ((p[0] - hold[0]) * s), (float) ((p[1] - hold[1]) * s),
                    (float) ((p[2] - hold[2]) * s), 1);
            new Matrix4f(m).rotateY((float) Math.toRadians(90)).transform(v);
            return new org.joml.Vector3f(v.x, v.y, v.z);
        }

        @Override
        public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand) {
            return side == null ? loose : sides.getOrDefault(side, List.of());
        }

        @Override
        public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand, ModelData data,
                                        @Nullable RenderType type) {
            return getQuads(state, side, rand);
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
            return originalModel.getRenderTypes(stack, fabulous);
        }

        @Override
        public ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource rand, ModelData data) {
            return originalModel.getRenderTypes(state, rand, data);
        }

        @Override
        public boolean isGui3d() {
            return true;
        }

        @Override
        public boolean usesBlockLight() {
            return true;
        }

        /**
         * The item renderer then moves the model by half a block and draws it; this puts the point that should sit at the
         * origin there: the grip in a hand, the middle elsewhere, fitted to the slot in an inventory.
         */
        @Override
        public BakedModel applyTransform(ItemDisplayContext ctx, PoseStack ps, boolean leftHand) {
            switch (ctx) {
                case FIRST_PERSON_RIGHT_HAND, FIRST_PERSON_LEFT_HAND -> {
                    ps.mulPose(Axis.YP.rotationDegrees(90)); // the muzzle away from the eye
                    at(ps, scale(), hold);
                    // the moving parts are drawn by GunActions, where they are this frame
                    if (!moving.isEmpty()) {
                        if (firstPersonView == null) firstPersonView = new FirstPerson(this);
                        return firstPersonView;
                    }
                }
                case THIRD_PERSON_RIGHT_HAND, THIRD_PERSON_LEFT_HAND -> {
                    ps.translate(0, hands == Hands.HIP ? -0.02 : 0.02, -0.02);
                    // pointed along the aim, not the grip arm (the arm pose worked out the turn)
                    org.joml.Quaternionf held = GunPoses.takeHeld();
                    if (held != null) ps.mulPose(held);
                    // the muzzle out past the hand (Jams 2026-12-10: -90 held every gun barrel-first at the holder)
                    ps.mulPose(Axis.YP.rotationDegrees(90));
                    at(ps, scaleWorn(), hold);
                    // where this gun's muzzle is in the world, so others' shots leave the barrel that's drawn
                    GunClient.noteWornMuzzle(ps.last().pose(), muzzle);
                }
                case GUI -> fit(ps, new Matrix4f().rotateZ((float) Math.toRadians(30)).rotateY((float) Math.toRadians(-20)), 0.95);
                case FIXED -> fit(ps, new Matrix4f().rotateZ((float) Math.toRadians(0)), 0.9);
                case GROUND -> fit(ps, new Matrix4f(), 0.5);
                default -> fit(ps, new Matrix4f(), 0.6);
            }
            return this;
        }

        /** Scales by {@code s} blocks a pixel with {@code p} (model pixels) at the origin. */
        private static void at(PoseStack ps, double s, double[] p) {
            ps.scale((float) (s * 16), (float) (s * 16), (float) (s * 16));
            ps.translate(0.5 - p[0] / 16, 0.5 - p[1] / 16, 0.5 - p[2] / 16);
        }

        /** Turned by {@code rot}, sized so its turned extent is {@code size} blocks across, centred. */
        private void fit(PoseStack ps, Matrix4f rot, double size) {
            double[] c = bounds.centre();
            double x0 = 1e9, x1 = -1e9, y0 = 1e9, y1 = -1e9;
            for (int i = 0; i < 8; i++) {
                Vector4f v = new Vector4f((float) ((i & 1) == 0 ? bounds.min[0] : bounds.max[0]) - (float) c[0],
                        (float) ((i & 2) == 0 ? bounds.min[1] : bounds.max[1]) - (float) c[1],
                        (float) ((i & 4) == 0 ? bounds.min[2] : bounds.max[2]) - (float) c[2], 1).mul(rot);
                x0 = Math.min(x0, v.x);
                x1 = Math.max(x1, v.x);
                y0 = Math.min(y0, v.y);
                y1 = Math.max(y1, v.y);
            }
            double ext = Math.max(1e-3, Math.max(x1 - x0, y1 - y0)) / 16;
            ps.mulPoseMatrix(rot);
            float s = (float) (size / ext);
            ps.scale(s, s, s);
            ps.translate(0.5 - c[0] / 16, 0.5 - c[1] / 16, 0.5 - c[2] / 16);
        }
    }

    /** A gun in first person: everything but its moving parts, which GunActions draws moved. */
    private static final class FirstPerson extends BakedModelWrapper<GunModel> {
        private final List<BakedQuad> loose;
        private final GunModel gun;

        FirstPerson(GunModel g) {
            super(g);
            gun = g;
            java.util.Set<BakedQuad> skip = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
            for (Moving mv : g.moving) skip.addAll(mv.quads());
            List<BakedQuad> keep = new ArrayList<>();
            for (BakedQuad q : g.getQuads(null, null, RandomSource.create())) if (!skip.contains(q)) keep.add(q);
            loose = List.copyOf(keep);
        }

        @Override
        public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand) {
            return side == null ? loose : gun.getQuads(state, side, rand);
        }

        @Override
        public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand, ModelData data,
                                        @Nullable RenderType type) {
            return getQuads(state, side, rand);
        }

        @Override
        public List<BakedModel> getRenderPasses(ItemStack stack, boolean fabulous) {
            return List.of(this);
        }

        @Override
        public BakedModel applyTransform(ItemDisplayContext ctx, PoseStack ps, boolean leftHand) {
            return this;
        }
    }
}
