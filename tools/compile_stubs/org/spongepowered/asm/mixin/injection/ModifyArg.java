package org.spongepowered.asm.mixin.injection;

/** Compile stub (the real one ships with Mixin, which Forge provides at run time). */
public @interface ModifyArg {
    String[] method() default {};
    At at();
    int index() default -1;
    int require() default -1;
    boolean remap() default true;
}
