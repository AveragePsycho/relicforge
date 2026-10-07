#version 150

// Bent-air shockwaves (rf79). Each wave is a shell of compressed air around a blast; whatever is seen
// through the shell's edge, or on the ground where it sweeps, is pushed outward on screen with a
// touch of colour fringing. Waves come from AirDistortion.java, eight floats each:
// centre relative to the camera (xyz), shell radius, band thickness, strength, sweeps the ground (0/1), unused.

uniform sampler2D DiffuseSampler;
uniform sampler2D DepthMain;
uniform samplerBuffer DataBuffer;
uniform int InstanceCount;
uniform mat4 invProjMat;
uniform mat4 invViewMat;

in vec2 texCoord;
in vec2 oneTexel;

out vec4 fragColor;

const int STRIDE = 8;

float fetch(int i) {
    return texelFetch(DataBuffer, i).r;
}

// The point this pixel shows, relative to the camera, in world axes.
vec3 sceneAt(vec2 uv, float depth) {
    vec4 view = invProjMat * vec4(uv * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    view /= view.w;
    return (invViewMat * view).xyz;
}

// Pull in (negative) just inside the band, push out just beyond it; peaks at +-1.
float lens(float x) {
    return 2.33 * x * exp(-x * x);
}

void main() {
    if (InstanceCount <= 0) {
        fragColor = vec4(texture(DiffuseSampler, texCoord).rgb, 1.0);
        return;
    }
    float depth = texture(DepthMain, texCoord).r;
    vec3 scene = sceneAt(texCoord, depth);
    float sceneDist = length(scene);
    vec3 dir = scene / max(sceneDist, 1e-4);
    bool sky = depth >= 1.0;
    if (sky) sceneDist = 1e6;

    mat4 worldToClip = inverse(invProjMat) * inverse(invViewMat);
    float aspect = oneTexel.y / oneTexel.x;

    vec2 offset = vec2(0.0);
    float glow = 0.0;
    for (int i = 0; i < InstanceCount; i++) {
        int b = i * STRIDE;
        vec3 centre = vec3(fetch(b), fetch(b + 1), fetch(b + 2));
        float radius = fetch(b + 3);
        float width = max(fetch(b + 4), 0.05);
        float strength = fetch(b + 5);
        float ground = fetch(b + 6);
        if (strength <= 0.0) continue;

        // Which way is "outward" on screen: away from where the blast is drawn, or from the middle
        // of the screen when it is behind the camera.
        vec4 clip = worldToClip * vec4(centre, 1.0);
        vec2 away = clip.w > 0.05 ? texCoord - (clip.xy / clip.w * 0.5 + 0.5) : texCoord - vec2(0.5);
        away.x *= aspect;
        away = length(away) > 1e-5 ? normalize(away) : vec2(0.0, 1.0);
        away.x /= aspect;

        // The shell's rim: where this pixel's line of sight grazes the sphere, if that point is in
        // front of whatever the pixel shows. A lens profile: pulled in just inside the shell, pushed
        // out just beyond it, so straight edges seen through it visibly kink.
        float along = dot(centre, dir);
        float graze = length(centre - dir * along);
        float x = (graze - radius) / width;
        float rim = lens(x) * clamp((sceneDist - along) / width + 0.5, 0.0, 1.0);
        if (along <= 0.0) rim = 0.0;
        float bend = rim * clamp(4.0 / max(along, 1.0), 0.15, 1.0);
        float bright = exp(-x * x) * step(0.0, along) * clamp((sceneDist - along) / width + 0.5, 0.0, 1.0);

        // The shell washing over the camera itself: a brief bend across the whole view.
        float pass = (length(centre) - radius) / (width * 2.5);
        bend += exp(-pass * pass) * 0.3;

        // The ground ring: the sweep along the surface around a blast that hit the ground.
        if (ground > 0.5 && !sky) {
            vec3 p = scene - centre;
            float gx = (length(p.xz) - radius) / (width * 1.3);
            float height = exp(-p.y * p.y / 1.5);
            bend += lens(gx) * height * clamp(4.0 / max(sceneDist, 1.0), 0.15, 1.0) * 0.8;
            bright += exp(-gx * gx) * height * 0.6;
        }

        offset += away * bend * strength * 0.045;
        glow += bright * strength * 0.03;
    }

    vec2 uv = clamp(texCoord + offset, oneTexel, 1.0 - oneTexel);
    float spread = length(offset);
    vec2 fringe = spread > 1e-6 ? offset / spread * spread * 0.3 : vec2(0.0);
    vec3 colour = vec3(
            texture(DiffuseSampler, clamp(uv + fringe, oneTexel, 1.0 - oneTexel)).r,
            texture(DiffuseSampler, uv).g,
            texture(DiffuseSampler, clamp(uv - fringe, oneTexel, 1.0 - oneTexel)).b);
    fragColor = vec4(colour + glow, 1.0);
}
