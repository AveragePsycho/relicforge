package snownee.jade.api;

import snownee.jade.api.config.IPluginConfig;

/** Compile-only stand-in (see src/jadeapi/README.md). */
public interface IComponentProvider<T extends Accessor<?>> extends IToggleableProvider {
    void appendTooltip(ITooltip tooltip, T accessor, IPluginConfig config);
}
