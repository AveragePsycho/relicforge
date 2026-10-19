package com.jams.relicforge.core;

import com.jams.relicforge.core.artifact.Quality;
import com.jams.relicforge.core.exo.ExoFrame;
import com.jams.relicforge.core.exo.ExoMesh;
import com.jams.relicforge.core.exo.ExoModule;
import com.jams.relicforge.core.exo.ExoPanel;
import com.jams.relicforge.core.exo.ExoRules;
import com.jams.relicforge.core.exo.ExoSlot;
import com.jams.relicforge.core.exo.ExoSpec;
import com.jams.relicforge.core.exo.ModuleStack;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rite.ExosuitRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.rite.RiteContext;
import com.jams.relicforge.core.signature.Signature;
import com.jams.relicforge.core.signature.SignatureText;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.Panel;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;

/** The Exosuit: its frame of modules, what they add up to, its panel page, its look and its rite. */
class ExoTest {
    private static ModuleStack mod(ExoModule k) {
        return new ModuleStack(k, Rarity.RARE, Quality.PLAIN);
    }

    private static ExoSpec spec(Rarity suit, String mode) {
        return new ExoSpec(suit, 8, 1, 3, false, mode);
    }

    private static ExoFrame rack(ExoModule... kinds) {
        ExoFrame f = ExoFrame.EMPTY;
        for (ExoModule k : kinds) f = f.load(mod(k), 12);
        return f;
    }

    @Test
    void framesLoadFitAndEject() {
        ExoFrame f = rack(ExoModule.PLATING, ExoModule.THRUSTERS, ExoModule.BEAM);
        assertNull(f.load(mod(ExoModule.BLADE), 3), "a full rack takes no more");
        f = f.fit(ExoSlot.CHEST, 0, Rarity.RARE);
        assertEquals(ExoModule.PLATING, f.in(ExoSlot.CHEST).kind());
        assertEquals(f, f.fit(ExoSlot.BACK, 1, Rarity.RARE), "thrusters wait for a Fabled suit");
        assertEquals(f, f.fit(ExoSlot.ARMS, 1, Rarity.MYTHIC), "thrusters don't go on the arms");
        f = f.fit(ExoSlot.BACK, 1, Rarity.FABLED);
        assertEquals(ExoSlot.BACK, f.slotOf(1));
        // Ejecting the plates moves the thrusters up one and keeps them fitted.
        ExoFrame out = f.eject(0);
        assertEquals(2, out.rack().size());
        assertNull(out.in(ExoSlot.CHEST));
        assertEquals(ExoSlot.BACK, out.slotOf(0));
        assertEquals(f, ExoFrame.fromJson(f.toJson()));
        assertEquals(ExoFrame.EMPTY, ExoFrame.fromJson("not json"));
        // A Rare suit wears only what its slots open for.
        assertEquals(Set.of(ExoSlot.CHEST), f.worn(Rarity.RARE).keySet());
    }

    @Test
    void autoFitFillsWhatItCan() {
        ExoFrame f = rack(ExoModule.PLATING, ExoModule.SERVOS, ExoModule.BEAM, ExoModule.LAUNCHER, ExoModule.LAUNCHER, ExoModule.DRONE);
        ExoFrame rare = f.autoFit(Rarity.RARE);
        for (ExoSlot s : rare.fitted().keySet()) assertTrue(Rarity.RARE.atLeast(s.opens));
        ExoFrame mythic = f.autoFit(Rarity.MYTHIC);
        assertEquals(ExoModule.PLATING, mythic.in(ExoSlot.CHEST).kind(), "the first module that fits a slot takes it");
        assertEquals(ExoModule.BEAM, mythic.fit(ExoSlot.CHEST, 2, Rarity.MYTHIC).in(ExoSlot.CHEST).kind(), "and the player can swap it");
        assertEquals(ExoSlot.values().length - 1, mythic.fitted().size(), "every slot but the arms finds a module");
    }

    @Test
    void loadoutsAddUp() {
        ExoFrame f = rack(ExoModule.PLATING, ExoModule.SERVOS, ExoModule.SHIELD, ExoModule.THRUSTERS, ExoModule.BEAM, ExoModule.LAUNCHER)
                .fit(ExoSlot.LEGS, 1, Rarity.MYTHIC).fit(ExoSlot.ARMS, 2, Rarity.MYTHIC).fit(ExoSlot.BACK, 3, Rarity.MYTHIC)
                .fit(ExoSlot.CHEST, 4, Rarity.MYTHIC).fit(ExoSlot.SHOULDER_R, 5, Rarity.MYTHIC);
        ExoRules.Loadout l = ExoRules.of(spec(Rarity.MYTHIC, ""), f.worn(Rarity.MYTHIC));
        assertTrue(l.flight());
        assertTrue(l.safeFall());
        assertTrue(l.shield() > 0 && l.shield() <= ExoRules.SHIELD_MAX);
        assertEquals(2, l.weapons().size());
        assertEquals(ExoRules.BEAM_HEAT + ExoRules.LAUNCHER_HEAT, l.volleyHeat(), 1e-9);

        ExoRules.Loadout light = ExoRules.of(new ExoSpec(Rarity.MYTHIC, 8, 1, 3, true, ""), f.worn(Rarity.MYTHIC));
        assertTrue(light.armour() < l.armour(), "a light frame wears less armour");
        assertTrue(light.speed() > l.speed());
        assertTrue(light.flightHeat() < l.flightHeat());
        assertTrue(light.vent() > l.vent());

        ExoRules.Weapon beam = l.weapons().get(0);
        assertTrue(ExoRules.share(beam, ExoSpec.SIEGE, false) > ExoRules.share(beam, "", false));
        assertTrue(ExoRules.heat(beam, ExoSpec.SIEGE) < ExoRules.heat(beam, ""));
        assertTrue(ExoRules.share(beam, ExoSpec.PHANTOM, true) > ExoRules.share(beam, ExoSpec.PHANTOM, false));
        // Better metal and better forging make a stronger module.
        assertTrue(new ModuleStack(ExoModule.BEAM, Rarity.MYTHIC, Quality.PERFECT).grade()
                > new ModuleStack(ExoModule.BEAM, Rarity.COMMON, Quality.FLAWED).grade());
    }

    @Test
    void everyPanelActionDoesWhatItOffers() {
        for (Rarity suit : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
            ExoSpec spec = new ExoSpec(suit, 12, 1, 3, false, suit == Rarity.MYTHIC ? ExoSpec.SIEGE : "");
            ExoFrame f = rack(ExoModule.values());
            Map<String, String> view = new HashMap<>();
            for (int round = 0; round < 3; round++) {
                Page page = ExoPanel.page(f, spec, true, view);
                Panel panel = new Panel("relic:7", Txt.lit("Suit"), 0xFF9A3C, List.of(page));
                for (PanelAction a : offered(page)) {
                    assertNull(a.check(panel), "offered but refused: " + a);
                    if (a.viewOnly(panel)) {
                        view.put(a.widget(), a.value());
                        continue;
                    }
                    if (a.widget().equals(ExoPanel.LOAD)) continue;
                    ExoPanel.Result r = ExoPanel.apply(f, spec, a, view);
                    for (Map.Entry<ExoSlot, Integer> e : r.frame().fitted().entrySet()) {
                        assertTrue(suit.atLeast(e.getKey().opens), "fitted a closed slot after " + a);
                        assertTrue(r.frame().rack().get(e.getValue()).kind().fits(e.getKey()));
                    }
                    if (a.widget().equals(ExoPanel.EJECT)) {
                        assertNotNull(r.ejected());
                        assertEquals(f.rack().size() - 1, r.frame().rack().size());
                        continue;
                    }
                    f = r.frame();
                }
            }
        }
    }

    @Test
    void everyExoTextIsTranslated() throws Exception {
        String lang = Files.readString(Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        Set<String> keys = new TreeSet<>();
        for (Rarity suit : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
            for (String mode : List.of("", ExoSpec.SIEGE, ExoSpec.PHANTOM)) {
                ExoFrame full = rack(ExoModule.values()).autoFit(Rarity.MYTHIC);
                collectKeys(ExoPanel.page(full, spec(suit, mode), true, Map.of()).toMap(), keys);
                collectKeys(ExoPanel.page(ExoFrame.EMPTY, spec(suit, mode), false, Map.of()).toMap(), keys);
            }
        }
        for (ExoModule m : ExoModule.values()) {
            keys.add(m.langKey());
            keys.add("exo.relicforge.does." + m.id());
        }
        for (Quality q : Quality.values()) keys.add("artifact.relicforge.quality." + q.id());
        for (Rite r : List.of(rite(Rarity.RARE, false), rite(Rarity.FABLED, true), rite(Rarity.MYTHIC, false))) {
            for (SignatureText.Line line : new ExosuitRite().explain(r, "x", 40)) keys.add("rite.relicforge." + line.key().replaceFirst("^rite\\.relicforge\\.", ""));
        }
        for (String k : ExoSpec.MODES) keys.add("rite.relicforge.exosuit.mode." + k);
        keys.add("explain.relicforge.word.suited");
        keys.add("item.relicforge.exo_module");
        keys.add("item.relicforge.exo_schematic");
        keys.add("workshop.relicforge.job.module");
        for (String k : keys) assertTrue(lang.contains("\"" + k + "\""), "missing lang key " + k);
    }

    @Test
    void everyModuleHasALookInEverySlotItFits() {
        int frameBoxes = ExoMesh.boxes(new int[0]).size();
        assertTrue(frameBoxes > 10);
        for (ExoModule m : ExoModule.values()) {
            for (ExoSlot s : m.slots()) {
                int[] slots = new int[ExoSlot.values().length];
                java.util.Arrays.fill(slots, -1);
                slots[s.ordinal()] = m.ordinal();
                List<ExoMesh.Box> boxes = ExoMesh.boxes(slots);
                assertTrue(boxes.stream().anyMatch(b -> b.module() == m.ordinal()), m + " draws nothing on " + s);
            }
        }
    }

    private static Rite rite(Rarity r, boolean light) {
        RiteContext ctx = new RiteContext(11, r, List.of(), List.of("fire"), Signature.Side.AFFLICTION, ExosuitRite.ID,
                light ? Set.of(ExosuitRite.LIGHT_FRAME) : Set.of(), Set.of(), Set.of());
        return new ExosuitRite().compose(ctx, new SeededRandom(5), 1);
    }

    @Test
    void theRiteGrowsWithRank() {
        ExoSpec rare = ExoSpec.of(rite(Rarity.RARE, false)), fabled = ExoSpec.of(rite(Rarity.FABLED, true)),
                mythic = ExoSpec.of(rite(Rarity.MYTHIC, false));
        assertEquals(Rarity.RARE, rare.suit());
        assertTrue(rare.rack() < fabled.rack() && fabled.rack() < mythic.rack());
        assertTrue(rare.mode().isEmpty() && fabled.mode().isEmpty());
        assertTrue(ExoSpec.MODES.contains(mythic.mode()), "Mythic picks a second mode");
        assertTrue(fabled.light());
        assertFalse(rare.slots().contains(ExoSlot.BACK));
        assertTrue(fabled.slots().contains(ExoSlot.BACK));
        assertTrue(mythic.slots().contains(ExoSlot.SHOULDER_L));
        // Standing alone, the suit racks one more module.
        RiteContext ctx = new RiteContext(11, Rarity.RARE, List.of(), List.of("fire"), Signature.Side.AFFLICTION, ExosuitRite.ID,
                Set.of(), Set.of(), Set.of());
        assertEquals(rare.rack() + 1, ExoSpec.of(new ExosuitRite().compose(ctx.alone(), new SeededRandom(5), 1)).rack());
    }

    private static List<PanelAction> offered(Page page) {
        List<PanelAction> out = new ArrayList<>();
        for (Widget w : page.body().flatten()) {
            if (w.id().isEmpty() || !Widgets.ACTIVE.contains(w.kind()) || !w.enabled()) continue;
            switch (w.kind()) {
                case Widgets.BUTTON -> out.add(new PanelAction(page.id(), w.id(), ""));
                case Widgets.CHOICE, Widgets.STRIP -> {
                    for (Map<String, Object> o : w.options()) out.add(new PanelAction(page.id(), w.id(), String.valueOf(o.get("value"))));
                }
                default -> {}
            }
        }
        return out;
    }

    private static void collectKeys(Object o, Set<String> out) {
        if (o instanceof Map<?, ?> m) {
            if (m.get("k") instanceof String k) out.add(k);
            for (Object v : m.values()) collectKeys(v, out);
        } else if (o instanceof List<?> l) {
            for (Object v : l) collectKeys(v, out);
        }
    }
}
