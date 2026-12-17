// Horde rework W3: the body's bounding sphere is written per instance (relative to the drawing origin), so the indirect
// backend culls whole bodies on the GPU. A hidden body sends a sphere far below the world.
void flw_transformBoundingSphere(in FlwInstance i, inout vec3 center, inout float radius) {
    center = i.sphere.xyz;
    radius = i.sphere.w;
}
