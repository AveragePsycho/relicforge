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

/** Rebindable in Controls under "Relic Forge". */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ModKeys {
    private ModKeys() {}

    public static final String CATEGORY = "key.categories.relicforge";

    /** Hold to open the radial menu; release to select the hovered relic. */
    public static final KeyMapping RADIAL = new KeyMapping("key.relicforge.radial",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, CATEGORY);

    /** Cast the selected relic. Tap for instant casts and toggles; hold for channels. */
    public static final KeyMapping CAST = new KeyMapping("key.relicforge.cast",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_V, CATEGORY);

    /** Open the Spatial Core screen: equip relics and feed them at the altar. */
    public static final KeyMapping CORE = new KeyMapping("key.relicforge.core",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_K, CATEGORY);

    /** Dash with the dash boon, in the direction you're moving. Unbound by default: a double-tap also dashes. */
    public static final KeyMapping DASH = new KeyMapping("key.relicforge.dash",
            KeyConflictContext.IN_GAME, InputConstants.UNKNOWN, CATEGORY);

    /** Open the character sheet: Assimilation level, attributes and derived stats. */
    public static final KeyMapping CHARACTER = new KeyMapping("key.relicforge.character",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_J, CATEGORY);

    /** Open the selected relic's panel (rf83): its ossuary, its rooms, whatever it lets you set. */
    public static final KeyMapping PANEL = new KeyMapping("key.relicforge.panel",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_G, CATEGORY);

    /** Unleash the selected Mythic relic's calamity (rf124). */
    public static final KeyMapping UNLEASH = new KeyMapping("key.relicforge.unleash",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_B, CATEGORY);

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

    @SubscribeEvent
    public static void register(RegisterKeyMappingsEvent event) {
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
    }
}
