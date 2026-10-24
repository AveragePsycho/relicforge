package org.spongepowered.asm.mixin.injection.callback;

/** Compile-only stand-in for Mixin's class of the same name (the real one comes with Forge at runtime). */
public class CallbackInfoReturnable<R> extends CallbackInfo {
    public R getReturnValue() { return null; }
    public void setReturnValue(R value) {}
}
