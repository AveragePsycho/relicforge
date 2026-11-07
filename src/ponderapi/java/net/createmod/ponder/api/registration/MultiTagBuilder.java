package net.createmod.ponder.api.registration;

/** Compile-only stand-in (src/ponderapi/README.md). */
public interface MultiTagBuilder {
	interface Tag<T> {
		Tag<T> add(T component);
	}
}
