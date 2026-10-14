package com.seibel.distanthorizons.api.methods.events.abstractEvents;

import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiCancelableEventParam;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiRenderParam;

/** Compile-only stand-in for Distant Horizons' API class of the same name (see src/dhapi/README.md). */
public abstract class DhApiBeforeRenderEvent {
    public abstract void beforeRender(DhApiCancelableEventParam<DhApiRenderParam> event);
}
