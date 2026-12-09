package com.jams.relicforge.compat.create.client;

import com.jams.relicforge.compat.create.CreateKineticsAccess;
import net.minecraftforge.client.event.EntityRenderersEvent;

/** Create integration: renderers for the Create-only blocks. Called only when Create is installed. */
public final class CreateKineticsClient {
    private CreateKineticsClient() {}

    public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(CreateKineticsAccess.governorShaft(), GovernorShaftRenderer::new);
        // The Governor's Ponder scene turns its shaft with Create's own scene instruction.
        com.jams.relicforge.compat.PonderHooks.spinner = (scene, at, rpm) ->
                new com.simibubi.create.foundation.ponder.CreateSceneBuilder(scene).world().setKineticSpeed(at, rpm);
    }
}
