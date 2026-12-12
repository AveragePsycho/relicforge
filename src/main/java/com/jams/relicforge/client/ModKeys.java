package com.jams.relicforge.client;

import com.jams.relicforge.RelicForge;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/**
 * Rebindable in Controls under "Relic Forge".
 *
 * <p>rf558 defaults: no two Relic Forge keys share a key, and none sits on G (Curios), J or B (JourneyMap, backpacks)
 * or V (Simple Voice Chat): radial R, cast X, core K, sheet O, panel Y, pocket I, unleash U, ascend N (Act 3), next in
 * emblem H, invoke Z, quiet M (in inventories), Kit ` (sundries), Ponder . (the looked-at block's scenes). Cast on X shares vanilla's creative-only "Load Hotbar Activator".
 * {@code KeyDefaultsTest} reads these lines and fails on a clash.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ModKeys {
    private ModKeys() {}

    public static final String CATEGORY = "key.categories.relicforge";

    /** Hold to open the radial menu; release to select the hovered relic. */
    public static final KeyMapping RADIAL = new KeyMapping("key.relicforge.radial",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, CATEGORY);

    /** Cast the selected relic. Tap for instant casts and toggles; hold for channels. */
    public static final KeyMapping CAST = new KeyMapping("key.relicforge.cast",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_X, CATEGORY);

    /** Open the Spatial Core screen: equip relics and feed them at the altar. */
    public static final KeyMapping CORE = new KeyMapping("key.relicforge.core",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_K, CATEGORY);

    /** Dash with the dash boon, in the direction you're moving. Unbound by default: a double-tap also dashes. */
    public static final KeyMapping DASH = new KeyMapping("key.relicforge.dash",
            KeyConflictContext.IN_GAME, InputConstants.UNKNOWN, CATEGORY);

    /** Open the character sheet: Assimilation level, attributes and derived stats. */
    public static final KeyMapping CHARACTER = new KeyMapping("key.relicforge.character",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_O, CATEGORY);

    /** Open the selected relic's panel (rf83): its ossuary, its rooms, whatever it lets you set. */
    public static final KeyMapping PANEL = new KeyMapping("key.relicforge.panel",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_Y, CATEGORY);

    /** Unleash the selected Mythic relic's calamity (rf124). */
    public static final KeyMapping UNLEASH = new KeyMapping("key.relicforge.unleash",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_U, CATEGORY);

    /** Invoke the held artifact's sigil stones; sneaking, the worn pieces' and trinkets' (rf270). */
    public static final KeyMapping INVOKE = new KeyMapping("key.relicforge.invoke_sigil",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_Z, CATEGORY);

    /** Open the Sub-space Pocket (I; P is vanilla's social screen). */
    public static final KeyMapping POCKET = new KeyMapping("key.relicforge.pocket",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_I, CATEGORY);

    /** Pick the next relic in the selected emblem without opening the radial menu (Emblems step 4). */
    public static final KeyMapping NEXT_IN_EMBLEM = new KeyMapping("key.relicforge.next_in_emblem",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_H, CATEGORY);

    /** rf494: over an artifact with a property, or a reactive or passive relic, in any inventory: on, muted, off. */
    public static final KeyMapping QUIET = new KeyMapping("key.relicforge.quiet",
            KeyConflictContext.GUI, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_M, CATEGORY);

    /** Hold to fan the Spatial Core's Kit (sundries); release on one to use it. */
    public static final KeyMapping KIT = new KeyMapping("key.relicforge.kit",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_GRAVE_ACCENT, CATEGORY);

    /** UI/UX design (2026-11-07): with Ponder installed, opens the Ponder scenes of the Relicforge block you're looking at. */
    public static final KeyMapping PONDER = new KeyMapping("key.relicforge.ponder",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_PERIOD, CATEGORY);

    /** Assemblies step 4 (Q24 A): with a Lockwork or Bellows piece in hand, reload. Shares R with the radial, which steps aside then. */
    public static final KeyMapping RELOAD = new KeyMapping("key.relicforge.reload",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, CATEGORY);

    /**
     * Assemblies step 4: the fire selector (single, burst, auto) of a held gun. The doc's B is Sophisticated Backpacks' and
     * JourneyMap's, so it sits on Alt + R (Jams 2026-12-12: Shift is crouching, which must not change what a gun key does).
     */
    public static final KeyMapping FIRE_MODE = new KeyMapping("key.relicforge.fire_mode",
            KeyConflictContext.IN_GAME, net.minecraftforge.client.settings.KeyModifier.ALT, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, CATEGORY);

    /** Whether the local player holds a gun (a Lockwork frame) in the main hand: its keys are live and the radial's R yields. */
    public static boolean gunHeld() {
        var p = net.minecraft.client.Minecraft.getInstance().player;
        return p != null && com.jams.relicforge.workshop.Frames.is(p.getMainHandItem());
    }

    /** Live only with a gun in hand. */
    public static final net.minecraftforge.client.settings.IKeyConflictContext GUN = new net.minecraftforge.client.settings.IKeyConflictContext() {
        @Override
        public boolean isActive() {
            return KeyConflictContext.IN_GAME.isActive() && gunHeld();
        }

        @Override
        public boolean conflicts(net.minecraftforge.client.settings.IKeyConflictContext other) {
            return other == this || other == KeyConflictContext.UNIVERSAL;
        }
    };

    /** In game, but stepping aside while a gun is held (the radial gives R to reload). */
    public static final net.minecraftforge.client.settings.IKeyConflictContext NOT_GUN = new net.minecraftforge.client.settings.IKeyConflictContext() {
        @Override
        public boolean isActive() {
            return KeyConflictContext.IN_GAME.isActive() && !gunHeld();
        }

        @Override
        public boolean conflicts(net.minecraftforge.client.settings.IKeyConflictContext other) {
            return other == this || other == KeyConflictContext.IN_GAME || other == KeyConflictContext.UNIVERSAL;
        }
    };

    static {
        RELOAD.setKeyConflictContext(GUN);
        FIRE_MODE.setKeyConflictContext(GUN);
        RADIAL.setKeyConflictContext(NOT_GUN);
    }

    @SubscribeEvent
    public static void register(RegisterKeyMappingsEvent event) {
        event.register(RELOAD);
        event.register(FIRE_MODE);
        event.register(PONDER);
        event.register(QUIET);
        event.register(NEXT_IN_EMBLEM);
        event.register(CHARACTER);
        event.register(DASH);
        event.register(RADIAL);
        event.register(CAST);
        event.register(CORE);
        event.register(PANEL);
        event.register(UNLEASH);
        event.register(INVOKE);
        event.register(POCKET);
        event.register(KIT);
    }
}
