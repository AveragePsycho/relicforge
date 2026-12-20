package com.jams.relicforge.core.crowd.gpu;

/**
 * The client's "Crowd drawing" setting (horde rework W3). AUTO: the GPU path where it is known to be right (Flywheel
 * on, no shader pack), else the batched one. BATCHED: always the CPU-transformed batches. INSTANCED: the GPU path
 * wherever Flywheel is on, also under a shader pack through Colorwheel (untested there; falls back where Flywheel is off).
 * DIRECT (round 7c): the graphics card through Relicforge's own buffer and one draw, no Flywheel (needs OpenGL 4.3; no
 * shader pack; falls back to batched on any GL error). Auto doesn't pick it until it has been benched in game.
 */
public enum CrowdBackendSetting { AUTO, BATCHED, INSTANCED, DIRECT }
