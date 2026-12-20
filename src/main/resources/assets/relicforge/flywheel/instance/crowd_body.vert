// Horde rework W3: one crowd body per instance. The mesh holds every part of the body in part space (pixels); each
// vertex carries its part in the overlay slot (low 5 bits, 32 = a stump box). The instance holds a palette of part
// matrices (3 rows of 4 each, body and part transform together, relative to the drawing origin), the parts hidden by
// lost limbs and the stumps shown, light, overlay and a colour. See client/crowd/flywheel and core/crowd/gpu.
void flw_instanceVertex(in FlwInstance i) {
    int tag = flw_vertexOverlay.x;
    int part = tag & 31;
    uint bit = 1u << uint(part);
    bool show = (tag & 32) != 0 ? (i.stumps & bit) != 0u : (i.hidden & bit) == 0u;
    vec4 r0 = i.rows[part * 3];
    vec4 r1 = i.rows[part * 3 + 1];
    vec4 r2 = i.rows[part * 3 + 2];
    vec4 p = vec4(flw_vertexPos.xyz, 1.0);
    // Mould (tag 64) and face decals (tag 64 + 128) sit lifted off their face in the mesh, enough for the far range;
    // close by they come back in toward it by the instance's lift scale (core.bake.BodyBaker.liftBack).
    if ((tag & 64) != 0) {
        float lift = (tag & 128) != 0 ? 0.25 : 0.15;
        p.xyz -= flw_vertexNormal * (lift * (1.0 - i.lift));
    }
    // A part that isn't drawn folds into one point: its triangles have no area.
    flw_vertexPos = show ? vec4(dot(r0, p), dot(r1, p), dot(r2, p), 1.0) : vec4(i.sphere.xyz, 1.0);
    vec3 n = flw_vertexNormal;
    flw_vertexNormal = vec3(dot(r0.xyz, n), dot(r1.xyz, n), dot(r2.xyz, n));
    flw_vertexColor *= i.color;
    flw_vertexOverlay = i.overlay;
    // Glow quads carry full light in the mesh; the rest take the body's light.
    flw_vertexLight = max(vec2(i.light) / 256.0, flw_vertexLight);
}
