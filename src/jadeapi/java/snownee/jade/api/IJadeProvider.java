package snownee.jade.api;

/** Compile-only stand-in (see src/jadeapi/README.md). */
public interface IJadeProvider {
    net.minecraft.resources.ResourceLocation getUid();

    default int getDefaultPriority() {
        return 0;
    }
}
