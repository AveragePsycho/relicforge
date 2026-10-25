package snownee.jade.api;

/** Compile-only stand-in (see src/jadeapi/README.md). */
public interface IWailaCommonRegistration {
    void registerEntityDataProvider(IServerDataProvider<EntityAccessor> dataProvider, Class<? extends net.minecraft.world.entity.Entity> entityClass);
}
