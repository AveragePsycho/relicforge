package com.simibubi.create.api.registry;

/** Stand-in for the offline compile check only (see README.md). */
public interface SimpleRegistry<K, V> {
    void register(K object, V value);
}
