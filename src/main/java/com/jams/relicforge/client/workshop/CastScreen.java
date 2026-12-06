package com.jams.relicforge.client.workshop;

import com.jams.relicforge.core.ui.ForgeKit;
import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.artifact.Alloying;
import com.jams.relicforge.core.artifact.ArtifactCategory;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.artifact.ArtifactMaterial;
import com.jams.relicforge.core.stats.Stats;
import com.jams.relicforge.core.ui.ForgeFrame;
import com.jams.relicforge.core.workshop.CastGame;
import com.jams.relicforge.core.workshop.Mold;
import com.jams.relicforge.core.workshop.StageReport;
import com.jams.relicforge.core.workshop.Volatility;
import com.jams.relicforge.network.ForgeActionPacket;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.StageOpenPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Instrument family. rf750 (forging rework): the Casting Forge, in four steps on one screen.
 * <ol>
 *   <li><b>Load.</b> The meltables on the shelves round the kiln: click one to put a unit of it in the kiln, right-click
 *       to take one back. The mold wants its units exactly; a material this kiln can't get hot enough for sits cold and
 *       grey. Then Melt.</li>
 *   <li><b>Melt.</b> The bellows, as the furnace always played ({@link HeatScreen}).</li>
 *   <li><b>Skim.</b> Dross floats on the melt: click a dark fleck to lift it on the skimmer, then carry it over the slag bucket
 *   to tip it in, one at a time, before the pour. Space pours.</li>
 *   <li><b>Pour.</b> rf792: grab the crucible (hold the mouse) and carry it: left and right slides it along over the
 *       mold, dragging down leans it (Space leans it and A/D slide it from the keyboard). Let go and it settles level where
 *       it is. The stream has to land in the pour cup, and it throws further as the pot tips and runs harder; the pot
 *       has to lean further as it empties. The mold fills along its channel, and where it narrows the pour must slow: a
 *       trickle skins over and goes dark (a cold shut), a flood brims over the cup.</li>
 * </ol>
 */
public class CastScreen extends HeatScreen {
    /** Before Melt nothing is in the kiln yet: closing costs nothing, so it doesn't ask. */
    @Override
    protected boolean underway() {
        return phase != Phase.LOAD;
    }

    private enum Phase { LOAD, MELT, SKIM, POUR }

    /** One shelf entry: a metal (material set), or for a relic cast a shard or a relic (relic forging rework). */
    private record Entry(int index, ItemStack icon, ArtifactMaterial material, int count, int melt, boolean fits,
                         boolean relic, com.jams.relicforge.core.relic.Rarity rank, String name, double molten) {
        Entry(int index, ItemStack icon, ArtifactMaterial material, int count, int melt, boolean fits, boolean relic,
              com.jams.relicforge.core.relic.Rarity rank, String name) {
            this(index, icon, material, count, melt, fits, relic, rank, name, -1);
        }

        /** rf769: units already molten in the kiln's store (count is units, molten its purity). */
        boolean isMolten() {
            return molten >= 0;
        }
    }

    /** A relic cast's lumen: a cool violet-white instead of the metal's ember. */
    private static final int LUMEN = ForgeKit.Cast.LUMEN;

    private Phase phase = Phase.LOAD;
    private final ArtifactKind kind;
    /** Relic forging rework: the matrix's lean when this is a relic cast, else null. */
    private final String lean;
    /** The order entries were first dragged in (a fusion's first relic is its keystone). */
    private final List<Integer> order = new ArrayList<>();
    private final int level, capacity, units, flecks;
    private final boolean fuel;
    /** rf767: an Exo Schematic's cast: one metal, any that melts here. */
    private final boolean module;
    private final List<Entry> entries = new ArrayList<>();
    private final int[] chosen;
    private Button meltButton;
    // The melt's result, held while the dross is skimmed and the metal poured.
    private double purity;
    private List<Double> meltsOut = List.of();
    private StageReport meltCard;
    // The skim.
    private final double[][] dross;
    private final boolean[] skimmed;
    private int skimmedCount, skimTicks;
    /** The fleck on the skimmer, carried to the slag bucket (-1 none); where the mouse was last drawn. */
    private int carried = -1;
    private double skimMouseX, skimMouseY;
    // The pour.
    private CastGame pour;
    /** The hand on the crucible each tick: {lean step, place step} ({@link CastGame#encode}). */
    private final List<int[]> hand = new ArrayList<>();
    /** Where the hand holds the pot: its lean (0..1) and its place along the bench (0..1). */
    private double handTilt, handX = 0.75;
    /** Held by the mouse: the drag line it was grabbed at (dragging below it leans the pot). */
    private boolean grabbed;
    private double grabY;
    /** From the keyboard: Space leans, A/D slide. */
    private boolean tipping, slideLeft, slideRight;
    /** How far down the mouse drags to lean the pot all the way. */
    private static final double TIP_PX = 60;
    /** Minigame visual pass: the skim and the pour, drawn in core. */
    private final com.jams.relicforge.core.workshop.view.CastView castView;

    public CastScreen(StageOpenPacket open) {
        super(open);
        List<String> o = open.options();
        lean = com.jams.relicforge.core.workshop.Matrix.fromPattern(o.get(1));
        kind = lean == null ? ArtifactKind.byId(o.get(1)) : null;
        level = parse(o, 3);
        capacity = parse(o, 4);
        units = parse(o, 5);
        flecks = Math.max(0, parse(o, 6));
        fuel = o.size() > 7 && o.get(7).equals("fuel");
        module = lean == null && o.size() > 2 && com.jams.relicforge.workshop.CastingService.MODULE_BASE.equals(o.get(2));
        if (lean != null) {
            // A relic cast's shelves: shards and relics, "index|item|relic or shard|count|rank|ok|name|seed".
            for (int i = 9; i < o.size(); i++) {
                String[] p = o.get(i).split("\\|", -1);
                if (p.length < 7) continue;
                var item = ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse(p[1]));
                com.jams.relicforge.core.relic.Rarity rank;
                try {
                    rank = com.jams.relicforge.core.relic.Rarity.byId(p[4]);
                } catch (RuntimeException e) {
                    continue;
                }
                if (item == null) continue;
                entries.add(new Entry(Integer.parseInt(p[0]), new ItemStack(item), null, Integer.parseInt(p[3]), 0, p[5].equals("1"),
                        p[2].equals("relic"), rank, p[6]));
            }
        }
        for (int i = 8; i < o.size() && lean == null; i++) {
            String[] p = o.get(i).split("\\|");
            if (p.length < 6) continue;
            ArtifactMaterial m = RelicContent.artifacts().material(p[2]).orElse(null);
            var item = ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse(p[1]));
            if (m == null || item == null) continue;
            double molten = -1;
            if (p.length > 6 && !p[6].isEmpty()) {
                try {
                    molten = Double.parseDouble(p[6]);
                } catch (NumberFormatException ignored) {
                }
            }
            entries.add(new Entry(Integer.parseInt(p[0]), new ItemStack(item), m, Integer.parseInt(p[3]), Integer.parseInt(p[4]), p[5].equals("1"),
                    false, null, "", molten));
        }
        chosen = new int[entries.size()];
        java.util.Random r = new java.util.Random(open.seed());
        dross = new double[flecks][4];
        for (double[] d : dross) {
            d[0] = r.nextDouble();
            d[1] = r.nextDouble();
            d[2] = (r.nextDouble() - 0.5) * 0.006;
            d[3] = (r.nextDouble() - 0.5) * 0.006;
        }
        skimmed = new boolean[flecks];
        panelH = 220;
        castView = new com.jams.relicforge.core.workshop.view.CastView(open.seed()).lumen(lean != null);
    }

    private static int parse(List<String> o, int i) {
        try {
            return Integer.parseInt(o.get(i));
        } catch (RuntimeException e) {
            return 0;
        }
    }

    @Override
    protected void init() {
        super.init();
        meltButton = addRenderableWidget(button(Component.translatable("screen.relicforge.cast.melt"), b -> melt(), px + panelW - 70, py + panelH - 30, 60, 16));
        meltButton.visible = phase == Phase.LOAD;
    }

    @Override
    protected boolean holding(ItemStack inHand) {
        return true; // nothing is carried to a cast: the metal is in the kiln
    }

    @Override
    protected boolean cinderWouldSave() {
        return false;
    }

    @Override
    protected Component hint() {
        return Component.translatable("screen.relicforge.workshop.hint.cast." + phase.name().toLowerCase(java.util.Locale.ROOT));
    }

    // --- load ------------------------------------------------------------------------------------

    private Map<String, Integer> clutch() {
        Map<String, Integer> c = new LinkedHashMap<>();
        for (int i = 0; i < entries.size(); i++) if (chosen[i] > 0 && entries.get(i).material != null) c.merge(entries.get(i).material.id(), chosen[i], Integer::sum);
        return c;
    }

    // --- a relic cast's load (relic forging rework) -------------------------------------------------

    private int relicsChosen() {
        int n = 0;
        for (int i = 0; i < entries.size(); i++) if (chosen[i] > 0 && entries.get(i).relic) n += chosen[i];
        return n;
    }

    private int shardsChosen() {
        int n = 0;
        for (int i = 0; i < entries.size(); i++) if (chosen[i] > 0 && !entries.get(i).relic && !spring(entries.get(i))) n += chosen[i];
        return n;
    }

    /** rf767: a Mainspring on the shelf (a sundry matrix winds it with the shards or relic). */
    private static boolean spring(Entry e) {
        return com.jams.relicforge.workshop.HearthPlan.mainspring(e.icon());
    }

    private int springsChosen() {
        int n = 0;
        for (int i = 0; i < entries.size(); i++) if (chosen[i] > 0 && spring(entries.get(i))) n += chosen[i];
        return n;
    }

    /** The ranks going in (a shard counts once per rank, a relic once each). */
    private List<com.jams.relicforge.core.relic.Rarity> ranks() {
        List<com.jams.relicforge.core.relic.Rarity> out = new ArrayList<>();
        for (int i = 0; i < entries.size(); i++) {
            if (chosen[i] <= 0 || spring(entries.get(i))) continue;
            for (int k = 0; k < (entries.get(i).relic ? chosen[i] : 1); k++) out.add(entries.get(i).rank);
        }
        return out;
    }

    /** A relic cast's charge: ten shards of one rank, or two to five relics no more than two ranks apart. */
    private boolean relicReady() {
        if (!fuel) return false;
        int relics = relicsChosen(), shards = shardsChosen();
        if (relics > 0 && shards > 0) return false;
        // R13 A: a sundry matrix takes three shards, or one relic to press.
        if (sundry()) return springsChosen() <= 1 && (shards == com.jams.relicforge.core.workshop.Matrix.SUNDRY_SHARDS || relics == 1);
        if (springsChosen() > 0) return false;
        List<com.jams.relicforge.core.relic.Rarity> r = ranks();
        if (shards > 0) return shards == com.jams.relicforge.core.workshop.Matrix.SHARDS && r.stream().distinct().count() == 1;
        return relics >= com.jams.relicforge.core.fusion.Fusion.MIN_INPUTS && relics <= com.jams.relicforge.core.fusion.Fusion.MAX_INPUTS
                && com.jams.relicforge.core.fusion.Fusion.closeEnough(r);
    }

    /** How many more of this entry the charge can take. */
    private boolean sundry() {
        return com.jams.relicforge.core.workshop.Matrix.SUNDRY.equals(lean);
    }

    private boolean roomFor(Entry e) {
        if (spring(e)) return sundry() && springsChosen() < 1;
        if (sundry()) return e.relic ? shardsChosen() == 0 && relicsChosen() < 1
                : relicsChosen() == 0 && shardsChosen() < com.jams.relicforge.core.workshop.Matrix.SUNDRY_SHARDS;
        if (e.relic) return shardsChosen() == 0 && relicsChosen() < com.jams.relicforge.core.fusion.Fusion.MAX_INPUTS;
        return relicsChosen() == 0 && shardsChosen() < com.jams.relicforge.core.workshop.Matrix.SHARDS;
    }

    /** The rank the work reaches for: the shards', or the fusion's ceiling (the twist at the melt is for it). */
    private com.jams.relicforge.core.relic.Rarity reach() {
        List<com.jams.relicforge.core.relic.Rarity> r = ranks();
        if (r.isEmpty()) return com.jams.relicforge.core.relic.Rarity.COMMON;
        return relicsChosen() > 0 ? com.jams.relicforge.core.fusion.FusionOdds.ceiling(r) : r.get(0);
    }

    private int total() {
        int n = 0;
        for (int c : chosen) n += c;
        return n;
    }

    /** Whether the charge is one the kiln will take: the mold's units, a sound alloy, every metal fitting the kind. */
    private boolean ready() {
        if (lean != null) return relicReady();
        Map<String, Integer> c = clutch();
        if (module) return fuel && total() == units && total() <= capacity && c.size() == 1;
        if (!fuel || total() != units || total() > capacity || c.isEmpty() || Alloying.check(c) != Alloying.Problem.NONE) return false;
        for (String id : c.keySet()) {
            ArtifactMaterial m = RelicContent.artifacts().material(id).orElse(null);
            if (m == null || !m.fits(kind) || c.size() > 1 && kind.category == ArtifactCategory.UTILITY) return false;
        }
        return true;
    }

    private boolean usable(Entry e) {
        return e.fits && (e.isMolten() || e.melt <= level);
    }

    @Override
    protected boolean lumen() {
        return lean != null;
    }

    @Override
    protected boolean spyGlass() {
        return open.rigOf().has("spy_glass");
    }

    @Override
    protected int bellows() {
        return Math.max(1, open.rigOf().count("bellows"));
    }

    private void melt() {
        if (phase != Phase.LOAD || !ready()) return;
        List<String> picks = new ArrayList<>();
        for (int i : order) if (chosen[i] > 0) picks.add(entries.get(i).index + ":" + chosen[i]);
        ModNetwork.CHANNEL.sendToServer(new ForgeActionPacket(open.pos(), "load", picks));
        if (lean != null) {
            // A fusion melts its relics one after another in stepped bands; shards melt as one.
            List<String> steps = new ArrayList<>();
            int relics = relicsChosen();
            for (int i = 0; i < relics && relics > 1 && !sundry(); i++) steps.add("relic:" + i);
            // The twist lands as the lumen starts to run (R5 A): Fabled work meets one, Mythic two.
            com.jams.relicforge.core.relic.Rarity reach = reach();
            com.jams.relicforge.core.relic.Rarity cap = com.jams.relicforge.core.relic.Rarity.MYTHIC;
            try {
                cap = com.jams.relicforge.core.relic.Rarity.byId(open.options().get(8));
            } catch (RuntimeException ignored) {
            }
            if (!cap.atLeast(reach)) reach = com.jams.relicforge.core.fusion.Fusion.topRank(ranks());
            if (!sundry()) lateTwist(com.jams.relicforge.core.workshop.Twist.relicMelt(open.seed(), reach));
            restart(steps, Volatility.of(List.of()));
            phase = Phase.MELT;
            meltButton.visible = false;
            sound(SoundEvents.AMETHYST_BLOCK_RESONATE, 0.8f, 0.8f);
            return;
        }
        // rf769: a charge all drawn from the kiln's store is molten already: straight to the skim, at the store's purity.
        boolean allMolten = !order.isEmpty();
        double pure = 0;
        int n = 0;
        for (int i : order) {
            if (chosen[i] <= 0) continue;
            Entry e = entries.get(i);
            allMolten &= e.isMolten();
            pure += Math.max(0, e.molten) * chosen[i];
            n += chosen[i];
        }
        if (allMolten && n > 0) {
            purity = pure / n;
            meltsOut = List.of();
            phase = Phase.SKIM;
            meltButton.visible = false;
            sound(com.jams.relicforge.registry.ModSounds.forge("pour"), 1f, 0.8f);
            return;
        }
        Map<String, Integer> c = clutch();
        List<ArtifactMaterial> mats = new ArrayList<>();
        List<String> elements = new ArrayList<>();
        for (String id : c.keySet()) {
            RelicContent.artifacts().material(id).ifPresent(m -> {
                mats.add(m);
                for (String x : m.elements()) if (Stats.ELEMENTS.contains(x) && !elements.contains(x)) elements.add(x);
            });
        }
        List<String> order = new ArrayList<>();
        if (mats.size() > 1) for (ArtifactMaterial m : Alloying.meltOrder(mats)) order.add(m.id());
        restart(order, Volatility.of(elements));
        phase = Phase.MELT;
        meltButton.visible = false;
        sound(com.jams.relicforge.registry.ModSounds.forge("fire"), 0.8f, 1f);
    }

    private boolean loadClick(double mx, double my, int button) {
        for (int i = 0; i < entries.size(); i++) {
            int x = rowX(i), y = rowY(i);
            if (mx < x || mx >= x + 112 || my < y || my >= y + 20) continue;
            Entry e = entries.get(i);
            if (button == 0 && usable(e) && chosen[i] < e.count && (lean != null ? roomFor(e) : total() < units)) {
                if (chosen[i] == 0) order.add(i);
                chosen[i]++;
                sound(SoundEvents.CHAIN_PLACE, 1.1f + 0.05f * total(), 0.6f);
            } else if (button == 1 && chosen[i] > 0) {
                chosen[i]--;
                if (chosen[i] == 0) order.remove(Integer.valueOf(i));
                sound(SoundEvents.CHAIN_STEP, 0.9f, 0.5f);
            } else {
                sound(SoundEvents.WOOD_HIT, 0.6f, 0.4f);
            }
            return true;
        }
        return false;
    }

    private int rowX(int i) {
        return px + 10 + (i % 2) * 118;
    }

    private int rowY(int i) {
        return py + 60 + (i / 2) * 22;
    }

    // --- the melt's end --------------------------------------------------------------------------

    @Override
    protected void send(boolean disaster, double score, double aux, String lean, List<String> picks, List<Double> strengths, int medium,
                        List<Integer> dips, List<String> runes, Component outcomeText, StageReport card) {
        if (phase == Phase.MELT && !disaster) {
            purity = score;
            meltsOut = strengths;
            meltCard = card;
            phase = Phase.SKIM;
            sound(com.jams.relicforge.registry.ModSounds.forge("pour"), 1f, 0.8f);
            return;
        }
        super.send(disaster, score, aux, lean, picks, strengths, medium, dips, runes, outcomeText, card);
    }

    // --- ticks and input ---------------------------------------------------------------------------

    @Override
    protected void tickGame() {
        if (finished()) return;
        switch (phase) {
            case LOAD -> {
                if (meltButton != null) meltButton.active = ready();
            }
            case MELT -> super.tickGame();
            case SKIM -> {
                skimTicks++;
                for (int i = 0; i < flecks; i++) {
                    if (skimmed[i]) continue;
                    double[] d = dross[i];
                    d[0] += d[2];
                    d[1] += d[3];
                    if (d[0] < 0.05 || d[0] > 0.95) d[2] = -d[2];
                    if (d[1] < 0.05 || d[1] > 0.95) d[3] = -d[3];
                }
                castView.tickSkim(pool());
                // A loaded skimmer carried over the slag bucket tips its fleck in.
                if (carried >= 0) {
                    int[] b = com.jams.relicforge.core.workshop.view.CastView.bucket(pool());
                    if (skimMouseX >= b[0] - 4 && skimMouseX < b[0] + b[2] + 4 && skimMouseY >= b[1] - 10 && skimMouseY < b[1] + b[3]) {
                        carried = -1;
                        skimmedCount++;
                        castView.dropped(pool());
                        sound(SoundEvents.GRAVEL_FALL, 1.2f, 0.5f);
                        if (skimmedCount == flecks) startPour();
                    }
                }
                if (skimTicks > 20 * 12) startPour();
            }
            case POUR -> {
                if (grabbed) {
                    handX = com.jams.relicforge.core.workshop.view.CastView.along(scene(), skimMouseX);
                    handTilt = Math.max(0, Math.min(1, (skimMouseY - grabY) / TIP_PX));
                } else {
                    handTilt = tipping ? Math.min(1, handTilt + 0.03) : Math.max(0, handTilt - 0.08);
                    if (slideLeft) handX = Math.max(0, handX - 0.01);
                    if (slideRight) handX = Math.min(1, handX + 0.01);
                }
                int[] step = {(int) Math.round(handTilt * CastGame.TILT_STEPS), (int) Math.round(handX * CastGame.X_STEPS)};
                hand.add(step);
                double missedBefore = pour.missed();
                pour.tick(step[0] / (double) CastGame.TILT_STEPS, step[1] / (double) CastGame.X_STEPS);
                castView.tickPour(pour, pour.tilt(), scene());
                if (pour.flow() > 0 && ticks() % 4 == 0) sound(com.jams.relicforge.registry.ModSounds.forge("drip"), 0.8f + (float) pour.tilt() * 0.4f, 0.3f);
                if (pour.missed() > missedBefore + 1e-4 && ticks() % 3 == 0) sound(com.jams.relicforge.registry.ModSounds.forge("hiss"), 1.6f, 0.15f);
                if (pour.done()) poured();
            }
        }
    }

    private void startPour() {
        if (phase != Phase.SKIM) return;
        if (carried >= 0) {
            // Still on the spoon when the skim ends: it slides back in and counts for nothing.
            castView.spilled();
            carried = -1;
        }
        phase = Phase.POUR;
        pour = lean != null ? CastGame.matrix(lean, open.window()) : new CastGame(kind, open.window());
        for (String id : clutch().keySet()) {
            RelicContent.artifacts().material(id).ifPresent(mat -> castView.tint(ForgeKit.rgb(mat.tint())));
            break;
        }
        sound(com.jams.relicforge.registry.ModSounds.forge("pour"), 1f, 0.8f);
    }

    private void poured() {
        double integrity = pour.integrity();
        double pure = CastGame.purity(purity, skimmedCount, flecks);
        StageReport card = pour.report(pure);
        Component text = Component.translatable("screen.relicforge.workshop.result", Component.translatable("workshop.relicforge.measure.cast"),
                Math.round((pure + integrity) / 2 * 100) + "%");
        sound(com.jams.relicforge.registry.ModSounds.forge("quench"), 1.1f, 0.8f);
        super.send(false, purity, skimmedCount, "", List.of(), meltsOut, 0, List.of(), CastGame.encode(hand), text, card);
    }

    @Override
    protected boolean clicked(double mouseX, double mouseY, int button) {
        // The buttons (Melt, Skip) first; the melt's own clicks pump the bellows (before the melt that changes nothing).
        for (var l : children()) if (l.mouseClicked(mouseX, mouseY, button)) return true;
        switch (phase) {
            case LOAD -> {
                return loadClick(mouseX, mouseY, button);
            }
            case MELT -> {
                return super.clicked(mouseX, mouseY, button);
            }
            case SKIM -> {
                // One fleck at a time: the skimmer has to be emptied in the bucket before it takes another.
                if (carried >= 0) return true;
                int[] pool = pool();
                for (int i = 0; i < flecks; i++) {
                    if (skimmed[i]) continue;
                    double[] at = com.jams.relicforge.core.workshop.view.CastView.fleck(pool, dross[i][0], dross[i][1]);
                    double fx = at[0], fy = at[1];
                    if (Math.abs(mouseX - fx) <= 6 && Math.abs(mouseY - fy) <= 5) {
                        skimmed[i] = true;
                        carried = i;
                        castView.picked(fx, fy);
                        sound(SoundEvents.BUCKET_FILL, 1.4f, 0.4f);
                        return true;
                    }
                }
                return true;
            }
            case POUR -> {
                if (button == 0) {
                    // Take hold of the shank where the pot is now leaning, so it doesn't jump.
                    grabbed = true;
                    grabY = mouseY - pour.tilt() * TIP_PX;
                    sound(SoundEvents.CHAIN_HIT, 0.9f, 0.4f);
                }
                return true;
            }
        }
        return false;
    }

    @Override
    protected boolean released(double mouseX, double mouseY, int button) {
        if (phase == Phase.POUR && button == 0) {
            grabbed = false;
            handTilt = 0;
        }
        return super.released(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_SPACE) {
            switch (phase) {
                case LOAD -> melt();
                case MELT -> {
                    return super.keyPressed(key, scan, mods);
                }
                case SKIM -> startPour();
                case POUR -> tipping = true;
            }
            return true;
        }
        if (phase == Phase.POUR && (key == GLFW.GLFW_KEY_A || key == GLFW.GLFW_KEY_LEFT)) {
            slideLeft = true;
            return true;
        }
        if (phase == Phase.POUR && (key == GLFW.GLFW_KEY_D || key == GLFW.GLFW_KEY_RIGHT)) {
            slideRight = true;
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean keyReleased(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_SPACE && phase == Phase.POUR) tipping = false;
        if (key == GLFW.GLFW_KEY_A || key == GLFW.GLFW_KEY_LEFT) slideLeft = false;
        if (key == GLFW.GLFW_KEY_D || key == GLFW.GLFW_KEY_RIGHT) slideRight = false;
        return super.keyReleased(key, scan, mods);
    }

    // --- drawing ---------------------------------------------------------------------------------

    /** The melt's pool on the skim: x, y, w, h. */
    private int[] pool() {
        return new int[]{px + 18, py + 36, panelW - 92, 130};
    }

    @Override
    protected void drawGame(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        switch (phase) {
            case LOAD -> drawLoad(g, mouseX, mouseY);
            case MELT -> super.drawGame(g, mouseX, mouseY, partialTick);
            case SKIM -> {
                castView.aim(mouseX, mouseY);
                skimMouseX = mouseX;
                skimMouseY = mouseY;
                castView.drawSkim(canvas(g, mouseX, mouseY), scene(), pool(), dross, skimmed, purity, 1 - skimTicks / (20.0 * 12), partialTick,
                        ticks() + partialTick);
            }
            case POUR -> {
                skimMouseX = mouseX;
                skimMouseY = mouseY;
                castView.drawPour(canvas(g, mouseX, mouseY), scene(), pour,
                    lean != null ? com.jams.relicforge.core.workshop.Matrix.profile(lean) : Mold.profile(kind), partialTick, ticks() + partialTick);
            }
        }
    }

    /**
     * The load (minigame visual pass): the kiln's shelves as oak cubbies round its mouth, each holding its metal;
     * the mold (or matrix) above with a socket per unit, each lighting with ember as a unit goes in.
     */
    private void drawLoad(GuiGraphics g, int mouseX, int mouseY) {
        var c = canvas(g, mouseX, mouseY);
        int[] sc = scene();
        c.batch(() -> {
            com.jams.relicforge.core.workshop.bench.Surfaces.fill(c, com.jams.relicforge.core.workshop.bench.Surfaces.Kind.DARK_OAK, sc[0], sc[1], sc[2], sc[3], 13);
            // The mold's plate across the top.
            com.jams.relicforge.core.workshop.bench.Surfaces.fill(c, com.jams.relicforge.core.workshop.bench.Surfaces.Kind.KILN, sc[0], sc[1], sc[2], 30, 7);
            com.jams.relicforge.core.workshop.bench.Surfaces.ledge(c, sc[0], sc[1] + 30, sc[2], ForgeKit.Cast.LEDGE);
        });
        boolean relics = lean != null && relicsChosen() > 0;
        int slots, n;
        int lit;
        if (lean != null) {
            slots = sundry() ? (relics ? 1 : com.jams.relicforge.core.workshop.Matrix.SUNDRY_SHARDS)
                    : relics ? com.jams.relicforge.core.fusion.Fusion.MAX_INPUTS : com.jams.relicforge.core.workshop.Matrix.SHARDS;
            n = relics ? relicsChosen() : shardsChosen();
            lit = LUMEN;
        } else {
            slots = units;
            n = total();
            lit = ForgeKit.Cast.LIT;
        }
        Component m = lean != null ? (com.jams.relicforge.core.workshop.Matrix.BLANK.equals(lean) ? Component.translatable("item.relicforge.matrix.blank")
                : Component.translatable("item.relicforge.matrix.of", Component.translatable("workshop.relicforge.family." + lean)))
                : module ? Component.translatable("item.relicforge.exo_schematic")
                : Component.translatable("item.relicforge.mold.of", Component.translatable("artifact.relicforge.kind." + kind.id()));
        text(g, m, sc[0] + 6, sc[1] + 4, sc[2] / 2, ForgeKit.Cast.LABEL);
        Component cap = Component.translatable("screen.relicforge.cast.kiln", level, capacity);
        g.drawString(font, cap, sc[0] + sc[2] - 6 - font.width(cap), sc[1] + 4, ForgeFrame.BRASS_LIGHT, false);
        // rf754: several molds poured together make a long row; it narrows to fit.
        int step = Math.max(4, Math.min(relics ? 20 : 14, (sc[2] - 12) / Math.max(1, slots)));
        c.batch(() -> {
            for (int i = 0; i < slots; i++) {
                int x = sc[0] + 6 + i * step, y = sc[1] + 16;
                com.jams.relicforge.core.workshop.bench.Px.sunk(c, x, y, step - 2, 9, ForgeKit.Cast.WELL);
                if (i < n) {
                    c.fill(x + 1, y + 2, x + step - 3, y + 8, lit);
                    c.fill(x + 1, y + 2, x + step - 3, y + 3, com.jams.relicforge.core.workshop.bench.Px.lighter(lit, 0.5));
                    com.jams.relicforge.core.workshop.bench.Px.glow(c, x + step / 2.0, y + 5, step, 6, com.jams.relicforge.core.workshop.bench.Px.alpha(lit, 0.3));
                }
            }
        });
        if (entries.isEmpty()) centred(g, Component.translatable("screen.relicforge.cast.shelves_bare"), px + panelW / 2, py + 100, MUTED);
        for (int i = 0; i < entries.size() && i < 12; i++) {
            Entry e = entries.get(i);
            int x = rowX(i), y = rowY(i);
            boolean ok = usable(e), over = mouseX >= x && mouseX < x + 112 && mouseY >= y && mouseY < y + 20;
            int ci = i;
            c.batch(() -> {
                // A cubby in the shelf: sunk, lit warm when it has given metal to the charge.
                com.jams.relicforge.core.workshop.bench.Px.sunk(c, x, y, 112, 20, chosen[ci] > 0 ? ForgeKit.Cast.ROW_CHOSEN : over && ok ? ForgeKit.Cast.ROW_HOVER : ForgeKit.Cast.ROW);
                if (chosen[ci] > 0) com.jams.relicforge.core.workshop.bench.Px.glow(c, x + 10, y + 10, 16, 10, ForgeKit.Cast.ROW_GLOW);
                com.jams.relicforge.core.workshop.bench.Px.sunk(c, x + 1, y + 1, 18, 18, ForgeKit.Cast.SLOT);
            });
            g.renderItem(e.icon, x + 2, y + 2);
            if (e.isMolten()) g.fill(x + 2, y + 15, x + 18, y + 18, ForgeKit.Cast.MOLTEN); // rf769: molten in the kiln already
            if (!ok) g.fill(x + 2, y + 2, x + 18, y + 18, ForgeKit.Cast.TOO_COLD); // too cold for this kiln, or not for this mold
            Component label = e.relic && !e.name.isEmpty() ? Component.literal(e.name)
                    : e.rank != null && !e.relic ? Component.translatable("rarity.relicforge." + e.rank.id()).append(" ").append(e.icon.getHoverName())
                    : e.icon.getHoverName();
            text(g, label, x + 22, y + 2, 68, ok ? TEXT : MUTED);
            g.drawString(font, "x" + (e.count - chosen[i]), x + 22, y + 11, MUTED, false);
            if (chosen[i] > 0) {
                String st = "+" + chosen[i];
                g.drawString(font, st, x + 108 - font.width(st), y + 6, GOLD, false);
            }
        }
        if (!fuel) g.drawString(font, Component.translatable("screen.relicforge.cast.no_fuel"), px + 10, py + panelH - 26, BAD, false);
    }
}
