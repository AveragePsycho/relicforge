package com.jams.relicforge.client;

import com.jams.relicforge.core.ui.SettingsArt;
import net.minecraftforge.common.ForgeConfigSpec;

/** Client-only settings, in config/relicforge-client.toml. */
public final class ClientConfig {
    private ClientConfig() {}

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();

    public static final ForgeConfigSpec.DoubleValue VFX_DENSITY = BUILDER
            .comment("Multiplier on relic particle counts. Lower it if big fights get heavy; raise it for more spectacle.",
                    "Stacks with the vanilla Particles video setting. Area borders never drop below a readable minimum.")
            .translation("relicforge.configgui.client.vfxDensity")
            .defineInRange("vfxDensity", 1.0, 0.1, 3.0);

    public static final ForgeConfigSpec.BooleanValue PHYSICAL_VFX = BUILDER
            .comment("Relic impacts throw real chunks of the ground that bounce and settle, and heavy hits heave the turf.",
                    "Turn off to keep only the particle debris.")
            .translation("relicforge.configgui.client.physicalVfx")
            .define("physicalVfx", true);

    public static final ForgeConfigSpec.BooleanValue SCREEN_DISTORTION = BUILDER
            .comment("Force blasts and heavy shockwaves bend the air, warping what you see through them.",
                    "Stands down on its own while a shader pack is in use. Turn off if it misbehaves with other screen mods.")
            .translation("relicforge.configgui.client.screenDistortion")
            .define("screenDistortion", true);

    public static final ForgeConfigSpec.DoubleValue SCREEN_EFFECTS = BUILDER
            .comment("Strength of camera shake and screen flashes from relic powers. 0 turns them off.")
            .translation("relicforge.configgui.client.screenEffects")
            .defineInRange("screenEffects", 1.0, 0.0, 2.0);

    public static final ForgeConfigSpec.DoubleValue PAIN_FEEDBACK = BUILDER
            .comment("Pain (2026-10-29): how strongly relic damage you take shows: a glow on the side it came from, a kick of the view",
                    "for heavy blows, a heartbeat when you pay health. 0 draws none of it (vanilla's hurt tilt stays off for relic damage).")
            .translation("relicforge.configgui.client.painFeedback")
            .defineInRange("painFeedback", 1.0, 0.0, 1.0);

    public static final ForgeConfigSpec.EnumValue<com.jams.relicforge.core.gore.GoreSetting> GORE = BUILDER
            .comment("Gore (2026-12-10): FULL sprays, chunks and drips from wounded creatures. REDUCED: a small spray, no drips.",
                    "OFF: no fluid at all (missing limbs still show; they are how a fight reads).")
            .translation("relicforge.configgui.client.gore")
            .defineEnum("gore", com.jams.relicforge.core.gore.GoreSetting.FULL);

    public static final ForgeConfigSpec.EnumValue<com.jams.relicforge.core.horde.FarCrowdSetting> FAR_BLOOM_CROWDS = BUILDER
            .comment("Far Bloom crowds (L7): FULL draws every far body a Bloom city holds out to 256 blocks, SOME a quarter of them, OFF none.")
            .translation("relicforge.configgui.client.farBloomCrowds")
            .defineEnum("farBloomCrowds", com.jams.relicforge.core.horde.FarCrowdSetting.FULL);

    public static final ForgeConfigSpec.EnumValue<com.jams.relicforge.core.crowd.gpu.CrowdBackendSetting> CROWD_BACKEND = BUILDER
            .comment("How Bloom crowds are drawn (horde rework W3). AUTO: on the graphics card through Flywheel when no shader pack",
                    "is on, else the batched way. BATCHED: always the batched way (the processor moves every vertex each frame).",
                    "INSTANCED: the graphics card wherever Flywheel draws, also under a shader pack with Colorwheel installed.",
                    "DIRECT: the graphics card through Relicforge's own buffer, without Flywheel (OpenGL 4.3, no shader pack).")
            .translation("relicforge.configgui.client.crowdBackend")
            .defineEnum("crowdBackend", com.jams.relicforge.core.crowd.gpu.CrowdBackendSetting.AUTO);

    public static final ForgeConfigSpec.BooleanValue GORE_SPATTER = BUILDER
            .comment("Gore impact pass: a few flecks at the edge of the screen when blood gushes within 2 blocks of you. Off by default.")
            .translation("relicforge.configgui.client.goreSpatter")
            .define("goreSpatter", false);

    public static final ForgeConfigSpec.DoubleValue FORGE_WINDOW = BUILDER
            .comment("Accessibility: widens every forge workshop minigame's timing window and target (1 = as designed, 2 = twice as forgiving).")
            .translation("relicforge.configgui.client.forgeWindow")
            .defineInRange("forgeWindow", 1.0, 1.0, 2.0);

    public static final ForgeConfigSpec.BooleanValue FORGE_SKIP = BUILDER
            .comment("Accessibility: show a Skip button on the forge workshop's minigames. Skipping finishes the work at once with a fixed Plain result.")
            .translation("relicforge.configgui.client.forgeSkip")
            .define("forgeSkip", false);

    public static final ForgeConfigSpec.BooleanValue SHOW_OWN_STACKS = BUILDER
            .comment("Show the blessings and afflictions stacking on you, above the relic panel.")
            .translation("relicforge.configgui.client.showOwnStacks")
            .define("showOwnStacks", true);

    public static final ForgeConfigSpec.BooleanValue SHOW_CREATURE_STACKS = BUILDER
            .comment("Show what is stacking on other creatures over their heads. Look straight at one for the details.")
            .translation("relicforge.configgui.client.showCreatureStacks")
            .define("showCreatureStacks", true);

    public static final ForgeConfigSpec.IntValue CREATURE_STACK_RANGE = BUILDER
            .comment("How far away (blocks) creatures still show their stacks.")
            .translation("relicforge.configgui.client.creatureStackRange")
            .defineInRange("creatureStackRange", 24, 4, 64);

    public static final ForgeConfigSpec.BooleanValue INDOOR_SKY = BUILDER
            .comment("The overworld stands inside a superstructure: a vast dome tiled with screens that pretend to be the sky and get",
                    "it slightly wrong, and the structure's wall rising from fog on the horizon. Purely visual. Turn off for the vanilla sky.",
                    "/skyscreen glitch|repair|refresh shows the screens' slips on demand.")
            .translation("relicforge.configgui.client.indoorSky")
            .define("indoorSky", true);

    public static final ForgeConfigSpec.BooleanValue INDOOR_SKY_UNDER_SHADERS = BUILDER
            .comment("Draw Relicforge's skies (the indoor dome, the Annex) while a shader pack is on (Oculus or OptiFine). They are",
                    "drawn after the pack has finished, wherever nothing else is, so they skip the pack's sky, sun and clouds.",
                    "Off, the pack draws its own sky. The built wall is blocks and shows either way.")
            .translation("relicforge.configgui.client.indoorSkyUnderShaders")
            .define("indoorSkyUnderShaders", false);

    public static final ForgeConfigSpec.DoubleValue SHADER_SKY_CONTRAST = BUILDER
            .comment("Under a shader pack: a curve on the skies' colours to sit with the pack's look. Above 1 is darker and",
                    "more contrasty, below 1 lighter and flatter.")
            .translation("relicforge.configgui.client.shaderSkyContrast")
            .defineInRange("shaderSkyContrast", 1.0, 0.25, 4.0);

    public static final ForgeConfigSpec.DoubleValue SHADER_SKY_BRIGHTNESS = BUILDER
            .comment("Under a shader pack: how bright the skies are drawn, to match the pack's exposure.")
            .translation("relicforge.configgui.client.shaderSkyBrightness")
            .defineInRange("shaderSkyBrightness", 1.0, 0.05, 8.0);

    public static final ForgeConfigSpec.BooleanValue WALL_LOD = BUILDER
            .comment("Level of detail for the painted wall on the horizon (the dome's wall past render distance). On, its cracks",
                    "and pattern fade with distance and its haze is built coarser, so it reads as flat paint from far off and",
                    "costs less. Off, every block of its pattern shows at any distance.")
            .translation("relicforge.configgui.client.wallLod")
            .define("wallLod", true);

    public static final ForgeConfigSpec.BooleanValue STATIC_GRAIN = BUILDER
            .comment("Accessibility: the Blight's Static draws a flickering grain over the whole screen while a Hive's Crown sees you.",
                    "Turn off to drop the grain (the effect's icon still shows). It also follows screenEffects: 0 turns it off.")
            .translation("relicforge.configgui.client.staticGrain")
            .define("staticGrain", true);

    public static final ForgeConfigSpec.IntValue CORNER_HUD_OFFSET = BUILDER
            .comment("Pushes the top-corner plaques (the tracked Ledger contract, the Annex haul) this many pixels down,",
                    "to clear a minimap or another mod's corner display. They already step below your status effect icons on their own.")
            .translation("relicforge.configgui.client.cornerHudOffset")
            .defineInRange("cornerHudOffset", 0, 0, 256);

    public static final ForgeConfigSpec.BooleanValue BLOOM_FILM_DETAIL = BUILDER
            .comment("The Bloom's mould close by (within about 12 blocks): raised specks on it and spores drifting off it.",
                    "Off, the mould is drawn flat everywhere, which costs less. Far off it is always flat.")
            .translation("relicforge.configgui.client.bloomFilmDetail")
            .define("bloomFilmDetail", true);

    public static final ForgeConfigSpec.DoubleValue BACKROOMS_HUM = BUILDER
            .comment("Accessibility: volume of the Backrooms' constant hum, the buzz of the fluorescent lights and the room tone under",
                    "it, on every level (1 = as designed, 0 = silent). Changes take effect at once. Distant noises and music are unaffected.")
            .translation("relicforge.configgui.client.backroomsHum")
            .defineInRange("backroomsHum", 1.0, 0.0, 1.0);

    public static final ForgeConfigSpec.DoubleValue PLANT_DRONE = BUILDER
            .comment("Accessibility: volume of the low plant drone near the Nether's Mains (1 = as designed, 0 = silent).")
            .translation("relicforge.configgui.client.plantDrone")
            .defineInRange("plantDrone", 1.0, 0.0, 1.0);

    public static final ForgeConfigSpec.DoubleValue INTERSTICE_HUM = BUILDER
            .comment("Accessibility: volume of the Interstice's thrum along the Strands and the whoosh of pulses running by",
                    "(1 = as designed, 0 = silent).")
            .translation("relicforge.configgui.client.intersticeHum")
            .defineInRange("intersticeHum", 1.0, 0.0, 1.0);

    public static final ForgeConfigSpec.DoubleValue INTERSTICE_RIPPLES = BUILDER
            .comment("The Interstice: how strongly ripples run along the Strands near you (0 = none, 1 = full). Faint by default.")
            .translation("relicforge.configgui.client.intersticeRipples")
            .defineInRange("intersticeRipples", 0.3, 0.0, 1.0);

    public static final ForgeConfigSpec.BooleanValue INTERSTICE_SWAY = BUILDER
            .comment("The Interstice: the view sways a little while you stand on a Strand far from an island (accessibility: off",
                    "keeps the camera still). The far Strands sway either way.")
            .translation("relicforge.configgui.client.intersticeSway")
            .define("intersticeSway", true);

    public static final ForgeConfigSpec.IntValue MINIMAP_SIZE = BUILDER
            .comment("Side of the Minimap relic's map on screen, in GUI pixels.")
            .translation("relicforge.configgui.client.minimapSize")
            .defineInRange("minimapSize", com.jams.relicforge.core.nav.MinimapRules.SIZE,
                    com.jams.relicforge.core.nav.MinimapRules.MIN_SIZE, com.jams.relicforge.core.nav.MinimapRules.MAX_SIZE);

    public static final ForgeConfigSpec.BooleanValue MINIMAP_RIGHT = BUILDER
            .comment("Put the Minimap relic's map in the top-right corner (under your status effect icons) instead of the top left.")
            .translation("relicforge.configgui.client.minimapRight")
            .define("minimapRight", false);

    public static final ForgeConfigSpec.BooleanValue SHOW_TITLES = BUILDER
            .comment("Show other players' worn research titles after their names (nameplates, chat, tab list). Your own always shows.")
            .translation("relicforge.configgui.client.showTitles")
            .define("showTitles", true);

    public static final ForgeConfigSpec.BooleanValue HIT_FEEDBACK = BUILDER
            .comment("rf442: your relic and artifact blows confirm: a tick at your ear and a mark at the crosshair, a sharper one for a",
                    "crit and a kill. Turn off for vanilla's own feedback only.")
            .translation("relicforge.configgui.client.hitFeedback")
            .define("hitFeedback", true);

    public static final ForgeConfigSpec.BooleanValue HIT_STOP = BUILDER
            .comment("rf442: heavy blows hang for a split second (the creature struck holds still, then the knockback lands).")
            .translation("relicforge.configgui.client.hitStop")
            .define("hitStop", true);

    public static final ForgeConfigSpec.DoubleValue FEEDBACK_VOLUME = BUILDER
            .comment("rf442: volume of the feedback sounds (hit confirms, refused presses, a relic ready again, drops and pickups,",
                    "banners). 0 silences them.")
            .translation("relicforge.configgui.client.feedbackVolume")
            .defineInRange("feedbackVolume", 1.0, 0.0, 1.0);

    public static final ForgeConfigSpec.BooleanValue DROP_BEAMS = BUILDER
            .comment("rf442: ranked drops on the ground glow in their rank's colour: sparks from Uncommon, a beam from Rare.")
            .translation("relicforge.configgui.client.dropBeams")
            .define("dropBeams", true);

    public static final ForgeConfigSpec.EnumValue<com.jams.relicforge.core.rune.works.WritLook.Setting> WRIT_VFX = BUILDER
            .comment("How writs on works' walls are drawn. FULL: glowing cartouches, threads and sparks up close. LOW: cartouches and",
                    "glow, no fine detail or particles. OFF: the cut grooves alone. Particles also follow the vanilla Particles setting.")
            .translation("relicforge.configgui.client.writVfx")
            .defineEnum("writVfx", com.jams.relicforge.core.rune.works.WritLook.Setting.FULL);

    public static final ForgeConfigSpec.DoubleValue WRIT_SOUND = BUILDER
            .comment("Volume of writs on works' walls as their beads run (ticks, a deed's thunk, a give's clunk, a Gate's whoosh).",
                    "Only the nearest couple of writs are heard. 0 silences them.")
            .translation("relicforge.configgui.client.writSound")
            .defineInRange("writSound", 1.0, 0.0, 1.0);

    public static final ForgeConfigSpec.BooleanValue LOOKING_GLASS_FLIP = BUILDER
            .comment("Accessibility: behind a Looking-Glass relic's mirror the world is drawn flipped left to right. Turn off to keep",
                    "it drained of colour but the right way round (easier on the stomach).")
            .translation("relicforge.configgui.client.lookingGlassFlip")
            .define("lookingGlassFlip", true);

    public static final ForgeConfigSpec.BooleanValue ADVANCEMENT_BINDER = BUILDER
            .comment("The advancements screen as a coffee-stained ring binder while one of Relic Forge's dividers is open, and its",
                    "advancements' toasts as paper slips. Off: plain vanilla screen and toasts.")
            .translation("relicforge.configgui.client.advancementBinder")
            .define("advancementBinder", true);

    public static final ForgeConfigSpec.BooleanValue SHOW_CREW = BUILDER
            .comment("While you're in a Crew: Crew-mates' frames down the left edge and pips at the screen's edge pointing to them.")
            .translation("relicforge.configgui.client.showCrew")
            .define("showCrew", true);

    public static final ForgeConfigSpec.DoubleValue CREW_X = BUILDER
            .comment("Where the Crew frames sit across the screen: 0 = left edge, 1 = right edge. Easiest set by dragging them",
                    "from the Crew page's Move button.")
            .translation("relicforge.configgui.client.crewX")
            .defineInRange("crewX", 0.0, 0.0, 1.0);

    public static final ForgeConfigSpec.DoubleValue CREW_Y = BUILDER
            .comment("Where the Crew frames sit down the screen: 0 = top, 1 = bottom.")
            .translation("relicforge.configgui.client.crewY")
            .defineInRange("crewY", 0.4, 0.0, 1.0);

    public static final ForgeConfigSpec SPEC = BUILDER.build();

    // --- the settings screen (plan 08) ------------------------------------------------------------

    /**
     * One option as the settings screen ({@code client/ui/SettingsScreen}) shows it: the value, the tab it sits on, how a
     * number reads and how far one step moves it. Its control follows its type (a lever for a BooleanValue, a slider for
     * a DoubleValue or IntValue, a cycling plaque for an EnumValue); a slider's range is the spec's own.
     */
    public record Option(ForgeConfigSpec.ConfigValue<?> value, SettingsArt.Tab tab, SettingsArt.Unit unit, double step) {
        public String name() {
            java.util.List<String> path = value.getPath();
            return path.get(path.size() - 1);
        }

        private ForgeConfigSpec.ValueSpec spec() {
            return SPEC.getSpec().get(value.getPath());
        }

        /** The label's lang key, the spec's translation key (the footer's tooltip is this plus ".tooltip"). */
        public String label() {
            return spec().getTranslationKey();
        }

        public SettingsArt.Kind kind() {
            if (value instanceof ForgeConfigSpec.BooleanValue) return SettingsArt.Kind.TOGGLE;
            if (value instanceof ForgeConfigSpec.EnumValue<?>) return SettingsArt.Kind.CYCLE;
            return SettingsArt.Kind.SLIDER;
        }

        public double min() {
            ForgeConfigSpec.Range<?> r = spec().getRange();
            return r == null ? 0 : ((Number) r.getMin()).doubleValue();
        }

        public double max() {
            ForgeConfigSpec.Range<?> r = spec().getRange();
            return r == null ? 1 : ((Number) r.getMax()).doubleValue();
        }

        /** The value now, or its default before the config has loaded. */
        public Object current() {
            if (!SPEC.isLoaded()) return value.getDefault();
            try {
                return value.get();
            } catch (IllegalStateException notLoadedYet) {
                return value.getDefault();
            }
        }

        /** An enum option's choices, in declared order. */
        private Enum<?>[] choices() {
            return ((Enum<?>) value.getDefault()).getDeclaringClass().getEnumConstants();
        }

        /** The choices' lang keys: {@code screen.relicforge.settings.choice.<name>.<choice>}. */
        public java.util.List<String> choiceKeys() {
            if (kind() != SettingsArt.Kind.CYCLE) return java.util.List.of();
            java.util.List<String> out = new java.util.ArrayList<>();
            for (Enum<?> e : choices()) out.add("screen.relicforge.settings.choice." + name() + "." + e.name().toLowerCase(java.util.Locale.ROOT));
            return out;
        }

        private double asNumber(Object v) {
            if (v instanceof Boolean b) return b ? 1 : 0;
            if (v instanceof Enum<?> e) return e.ordinal();
            return ((Number) v).doubleValue();
        }

        /** The option as a row to draw; {@code lever} is where a toggle's lever is drawn now (0 off to 1 on). */
        public SettingsArt.Row row(float lever) {
            SettingsArt.Kind k = kind();
            double min = k == SettingsArt.Kind.SLIDER ? min() : 0, max = k == SettingsArt.Kind.SLIDER ? max() : 1;
            return new SettingsArt.Row(name(), label(), k, asNumber(current()), min, max, step, asNumber(value.getDefault()), unit,
                    choiceKeys(), lever);
        }

        /** Sets the option at once (not yet saved): a toggle on at 0.5 and up, a slider to the number, a cycle to that choice. */
        @SuppressWarnings({"unchecked", "rawtypes"})
        public void set(double v) {
            Object to;
            if (value instanceof ForgeConfigSpec.BooleanValue) to = v >= 0.5;
            else if (value instanceof ForgeConfigSpec.IntValue) to = (int) Math.round(v);
            else if (value instanceof ForgeConfigSpec.EnumValue<?>) {
                Enum<?>[] all = choices();
                to = all[Math.floorMod((int) Math.round(v), all.length)];
            } else to = v;
            if (to.equals(current()) || !SPEC.isLoaded()) return;
            try {
                ((ForgeConfigSpec.ConfigValue) value).set(to);
            } catch (RuntimeException notLoadedYet) {
                // no config to write into yet
            }
        }

        /** Back to how the mod ships. */
        public void reset() {
            set(asNumber(value.getDefault()));
        }
    }

    private static Option toggle(ForgeConfigSpec.BooleanValue v, SettingsArt.Tab tab) {
        return new Option(v, tab, SettingsArt.Unit.TIMES, 1);
    }

    private static Option slider(ForgeConfigSpec.ConfigValue<?> v, SettingsArt.Tab tab, SettingsArt.Unit unit, double step) {
        return new Option(v, tab, unit, step);
    }

    /**
     * Every option, in the order the settings screen shows it, each on its tab. A new option shows up in game by being
     * added here; {@code SettingsListTest} fails while one is missing.
     */
    public static final java.util.List<Option> OPTIONS;

    static {
        SettingsArt.Tab fx = SettingsArt.Tab.EFFECTS, sound = SettingsArt.Tab.SOUND, sky = SettingsArt.Tab.SKY,
                hud = SettingsArt.Tab.HUD, forge = SettingsArt.Tab.FORGING;
        SettingsArt.Unit times = SettingsArt.Unit.TIMES, percent = SettingsArt.Unit.PERCENT, share = SettingsArt.Unit.SHARE,
                blocks = SettingsArt.Unit.BLOCKS, px = SettingsArt.Unit.PIXELS;
        OPTIONS = java.util.List.of(
                slider(VFX_DENSITY, fx, times, 0.1),
                toggle(PHYSICAL_VFX, fx),
                toggle(SCREEN_DISTORTION, fx),
                slider(SCREEN_EFFECTS, fx, times, 0.1),
                slider(PAIN_FEEDBACK, fx, percent, 0.05),
                new Option(GORE, fx, times, 1),
                toggle(GORE_SPATTER, fx),
                new Option(FAR_BLOOM_CROWDS, fx, times, 1),
                new Option(CROWD_BACKEND, fx, times, 1),
                toggle(HIT_FEEDBACK, fx),
                toggle(HIT_STOP, fx),
                toggle(DROP_BEAMS, fx),
                toggle(STATIC_GRAIN, fx),
                new Option(WRIT_VFX, fx, times, 1),

                slider(BACKROOMS_HUM, sound, percent, 0.05),
                slider(PLANT_DRONE, sound, percent, 0.05),
                slider(INTERSTICE_HUM, sound, percent, 0.05),
                slider(FEEDBACK_VOLUME, sound, percent, 0.05),
                slider(WRIT_SOUND, sound, percent, 0.05),

                toggle(INDOOR_SKY, sky),
                toggle(INDOOR_SKY_UNDER_SHADERS, sky),
                slider(SHADER_SKY_CONTRAST, sky, times, 0.05),
                slider(SHADER_SKY_BRIGHTNESS, sky, times, 0.05),
                toggle(WALL_LOD, sky),
                toggle(BLOOM_FILM_DETAIL, sky),
                slider(INTERSTICE_RIPPLES, sky, percent, 0.05),
                toggle(INTERSTICE_SWAY, sky),
                toggle(LOOKING_GLASS_FLIP, sky),

                toggle(SHOW_OWN_STACKS, hud),
                toggle(SHOW_CREATURE_STACKS, hud),
                slider(CREATURE_STACK_RANGE, hud, blocks, 1),
                slider(CORNER_HUD_OFFSET, hud, px, 1),
                slider(MINIMAP_SIZE, hud, px, 4),
                toggle(MINIMAP_RIGHT, hud),
                toggle(SHOW_TITLES, hud),
                toggle(SHOW_CREW, hud),
                slider(CREW_X, hud, share, 0.01),
                slider(CREW_Y, hud, share, 0.01),
                toggle(ADVANCEMENT_BINDER, hud),

                slider(FORGE_WINDOW, forge, times, 0.05),
                toggle(FORGE_SKIP, forge));
    }

    /** The options on one tab, in screen order. */
    public static java.util.List<Option> options(SettingsArt.Tab tab) {
        return OPTIONS.stream().filter(o -> o.tab() == tab).toList();
    }

    /** Writes the settings file (when the settings screen closes). */
    public static void save() {
        try {
            SPEC.save();
        } catch (RuntimeException notLoadedYet) {
            // nothing to save into yet
        }
    }

    public static boolean showCrew() {
        try {
            return SHOW_CREW.get();
        } catch (IllegalStateException notLoadedYet) {
            return true;
        }
    }

    /** Where the Crew frames sit, as shares of the room the screen leaves them: {x, y}, each 0 to 1. */
    public static double[] crewPosition() {
        try {
            return new double[]{CREW_X.get(), CREW_Y.get()};
        } catch (IllegalStateException notLoadedYet) {
            return new double[]{0.0, 0.4};
        }
    }

    /** Moves the Crew frames (from the Crew page's mover) and saves it. */
    public static void setCrewPosition(double x, double y) {
        setCrewPositionLive(x, y);
        try {
            SPEC.save();
        } catch (IllegalStateException notLoadedYet) {
            // nothing to save into yet
        }
    }

    /** Moves the Crew frames without writing the file (while they're being dragged). */
    public static void setCrewPositionLive(double x, double y) {
        try {
            CREW_X.set(Math.max(0, Math.min(1, x)));
            CREW_Y.set(Math.max(0, Math.min(1, y)));
        } catch (IllegalStateException notLoadedYet) {
            // nothing to move yet
        }
    }

    public static boolean lookingGlassFlip() {
        try {
            return LOOKING_GLASS_FLIP.get();
        } catch (IllegalStateException notLoadedYet) {
            return true;
        }
    }

    public static boolean hitFeedback() {
        try {
            return HIT_FEEDBACK.get();
        } catch (IllegalStateException notLoadedYet) {
            return true;
        }
    }

    public static boolean hitStop() {
        try {
            return HIT_STOP.get();
        } catch (IllegalStateException notLoadedYet) {
            return true;
        }
    }

    public static float feedbackVolume() {
        try {
            return FEEDBACK_VOLUME.get().floatValue();
        } catch (IllegalStateException notLoadedYet) {
            return 1.0f;
        }
    }

    public static boolean dropBeams() {
        try {
            return DROP_BEAMS.get();
        } catch (IllegalStateException notLoadedYet) {
            return true;
        }
    }

    /** How writs on works' walls are drawn (writ visuals wave 1). */
    public static com.jams.relicforge.core.rune.works.WritLook.Setting writVfx() {
        try {
            return WRIT_VFX.get();
        } catch (IllegalStateException notLoadedYet) {
            return com.jams.relicforge.core.rune.works.WritLook.Setting.FULL;
        }
    }

    /** Volume of writs' bead sounds (writ visuals wave 4). */
    public static float writSound() {
        try {
            return WRIT_SOUND.get().floatValue();
        } catch (IllegalStateException notLoadedYet) {
            return 1.0f;
        }
    }

    /** Other players' titles after their names (rf398). */
    public static boolean showTitles() {
        try {
            return SHOW_TITLES.get();
        } catch (IllegalStateException notLoadedYet) {
            return true;
        }
    }

    /** The minimap's side on screen (rf386). */
    public static int minimapSize() {
        try {
            return MINIMAP_SIZE.get();
        } catch (IllegalStateException notLoadedYet) {
            return com.jams.relicforge.core.nav.MinimapRules.SIZE;
        }
    }

    public static boolean minimapRight() {
        try {
            return MINIMAP_RIGHT.get();
        } catch (IllegalStateException notLoadedYet) {
            return false;
        }
    }

    /** The Interstice's ripple dial (0 to 1). */
    public static float intersticeRipples() {
        try {
            return INTERSTICE_RIPPLES.get().floatValue();
        } catch (IllegalStateException notLoadedYet) {
            return 0.3f;
        }
    }

    public static boolean intersticeSway() {
        try {
            return INTERSTICE_SWAY.get();
        } catch (IllegalStateException notLoadedYet) {
            return true;
        }
    }

    /** Multiplier on the plant drone near Mains (Nether step 2). */
    public static float plantDrone() {
        try {
            return PLANT_DRONE.get().floatValue();
        } catch (IllegalStateException notLoadedYet) {
            return 1.0f;
        }
    }

    /** Multiplier on the Interstice's thrum and pulse whooshes (Nether/End step 7). */
    public static float intersticeHum() {
        try {
            return INTERSTICE_HUM.get().floatValue();
        } catch (IllegalStateException notLoadedYet) {
            return 1.0f;
        }
    }

    /** Bloom v3: raised specks and drifting spores on the mould close by (off: flat only). */
    public static boolean bloomFilmDetail() {
        try {
            return BLOOM_FILM_DETAIL.get();
        } catch (IllegalStateException notLoadedYet) {
            return true;
        }
    }

    /** Multiplier on the Backrooms' hum loops (rf381). */
    public static float backroomsHum() {
        try {
            return BACKROOMS_HUM.get().floatValue();
        } catch (IllegalStateException notLoadedYet) {
            return 1.0f;
        }
    }

    /** Whether Relicforge's skies (the dome, the Annex) draw through their own shaders under a pack. */
    public static boolean skiesUnderShaders() {
        try {
            return INDOOR_SKY_UNDER_SHADERS.get();
        } catch (IllegalStateException notLoadedYet) {
            return false;
        }
    }

    /** Whether the painted wall fades its detail with distance (rf362). */
    public static boolean wallLod() {
        try {
            return WALL_LOD.get();
        } catch (IllegalStateException notLoadedYet) {
            return true;
        }
    }

    public static double shaderSkyContrast() {
        try {
            return SHADER_SKY_CONTRAST.get();
        } catch (IllegalStateException notLoadedYet) {
            return 1.0;
        }
    }

    public static double shaderSkyBrightness() {
        try {
            return SHADER_SKY_BRIGHTNESS.get();
        } catch (IllegalStateException notLoadedYet) {
            return 1.0;
        }
    }

    public static boolean staticGrain() {
        try {
            return STATIC_GRAIN.get() && SCREEN_EFFECTS.get() > 0;
        } catch (IllegalStateException notLoadedYet) {
            return true;
        }
    }

    public static int cornerHudOffset() {
        try {
            return CORNER_HUD_OFFSET.get();
        } catch (IllegalStateException notLoadedYet) {
            return 0;
        }
    }

    /**
     * How many of {@code base} ambient particles to spawn this time, scaled by {@link #vfxDensity()} and the vanilla
     * Particles setting; the fraction left over is spent by chance, so low settings thin a stream rather than stop it.
     */
    public static int particles(int base, net.minecraft.util.RandomSource random) {
        double vanilla = switch (net.minecraft.client.Minecraft.getInstance().options.particles().get()) {
            case ALL -> 1.0;
            case DECREASED -> 0.5;
            case MINIMAL -> 0.25;
        };
        double n = base * vfxDensity() * vanilla;
        int whole = (int) n;
        return whole + (random.nextDouble() < n - whole ? 1 : 0);
    }

    public static boolean indoorSky() {
        try {
            return INDOOR_SKY.get() && (INDOOR_SKY_UNDER_SHADERS.get() || !ShaderPacks.inUse());
        } catch (IllegalStateException notLoadedYet) {
            return true;
        }
    }

    public static boolean physicalVfx() {
        try {
            return PHYSICAL_VFX.get();
        } catch (IllegalStateException notLoadedYet) {
            return true;
        }
    }

    public static boolean screenDistortion() {
        try {
            return SCREEN_DISTORTION.get();
        } catch (IllegalStateException notLoadedYet) {
            return true;
        }
    }

    public static boolean showOwnStacks() {
        try {
            return SHOW_OWN_STACKS.get();
        } catch (IllegalStateException notLoadedYet) {
            return true;
        }
    }

    public static boolean showCreatureStacks() {
        try {
            return SHOW_CREATURE_STACKS.get();
        } catch (IllegalStateException notLoadedYet) {
            return true;
        }
    }

    public static int creatureStackRange() {
        try {
            return CREATURE_STACK_RANGE.get();
        } catch (IllegalStateException notLoadedYet) {
            return 24;
        }
    }

    public static double forgeWindow() {
        try {
            return FORGE_WINDOW.get();
        } catch (IllegalStateException notLoadedYet) {
            return 1.0;
        }
    }

    public static boolean forgeSkip() {
        try {
            return FORGE_SKIP.get();
        } catch (IllegalStateException notLoadedYet) {
            return false;
        }
    }

    public static boolean goreSpatter() {
        try {
            return GORE_SPATTER.get();
        } catch (IllegalStateException notLoadedYet) {
            return false;
        }
    }

    /** How many far Bloom crowd figures to draw. */
    /** Horde rework W3: which path draws the Bloom crowd. */
    public static com.jams.relicforge.core.crowd.gpu.CrowdBackendSetting crowdBackend() {
        try {
            return CROWD_BACKEND.get();
        } catch (IllegalStateException notLoadedYet) {
            return com.jams.relicforge.core.crowd.gpu.CrowdBackendSetting.AUTO;
        }
    }

    public static com.jams.relicforge.core.horde.FarCrowdSetting farBloomCrowds() {
        try {
            return FAR_BLOOM_CROWDS.get();
        } catch (IllegalStateException notLoadedYet) {
            return com.jams.relicforge.core.horde.FarCrowdSetting.FULL;
        }
    }

    /** Gore's fluid setting. */
    public static com.jams.relicforge.core.gore.GoreSetting gore() {
        try {
            return GORE.get();
        } catch (IllegalStateException notLoadedYet) {
            return com.jams.relicforge.core.gore.GoreSetting.FULL;
        }
    }

    public static double painFeedback() {
        try {
            return PAIN_FEEDBACK.get();
        } catch (IllegalStateException notLoadedYet) {
            return 1.0;
        }
    }

    public static double screenEffects() {
        try {
            return SCREEN_EFFECTS.get();
        } catch (IllegalStateException notLoadedYet) {
            return 1.0;
        }
    }

    /** Safe to call any time; falls back to 1 before the config has loaded. */
    public static double vfxDensity() {
        try {
            return VFX_DENSITY.get();
        } catch (IllegalStateException notLoadedYet) {
            return 1.0;
        }
    }
}
