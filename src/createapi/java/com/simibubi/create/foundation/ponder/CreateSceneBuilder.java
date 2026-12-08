package com.simibubi.create.foundation.ponder;

import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.Selection;

/** Stand-in for the offline compile check only (see README.md): the one Create scene instruction Relicforge uses. */
public class CreateSceneBuilder {
    public CreateSceneBuilder(SceneBuilder baseSceneBuilder) {}

    public WorldInstructions world() {
        return new WorldInstructions();
    }

    public class WorldInstructions {
        public void setKineticSpeed(Selection selection, float speed) {}
    }
}
