package snownee.jade.api;

/** Compile-only stand-in (see src/jadeapi/README.md). */
public interface IToggleableProvider extends IJadeProvider {
    default boolean isRequired() {
        return false;
    }

    default boolean enabledByDefault() {
        return true;
    }
}
