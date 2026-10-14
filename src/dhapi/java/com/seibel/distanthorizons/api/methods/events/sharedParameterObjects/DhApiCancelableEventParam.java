package com.seibel.distanthorizons.api.methods.events.sharedParameterObjects;

/** Compile-only stand-in for Distant Horizons' API class of the same name (see src/dhapi/README.md). */
public class DhApiCancelableEventParam<T> extends DhApiEventParam<T> {
    public void cancelEvent() {
        throw new UnsupportedOperationException("stub");
    }
}
