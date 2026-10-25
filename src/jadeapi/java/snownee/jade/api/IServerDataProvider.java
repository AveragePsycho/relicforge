package snownee.jade.api;

/** Compile-only stand-in (see src/jadeapi/README.md). */
public interface IServerDataProvider<T extends Accessor<?>> extends IJadeProvider {
    void appendServerData(net.minecraft.nbt.CompoundTag data, T accessor);

    default boolean shouldRequestData(T accessor) {
        return true;
    }
}
