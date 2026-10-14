package org.spongepowered.asm.mixin.injection;

public @interface At {
    String value();
    String target() default "";
    int ordinal() default -1;
    boolean remap() default true;
}
