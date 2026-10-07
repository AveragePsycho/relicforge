#version 150

// Stopped time (rf118). Inside each field the world loses its colour: everything the field holds turns
// to grey, a moment of inverted colour first for the World Stops, and the field's edge is a thin bright
// shell that bends what's seen through it as it sweeps out. Fields come from StillTimeShader.java, eight
// floats each: centre relative to the camera (xyz), current radius, edge width, grey (0..1), invert (0..1),
// ripple (an extra bent ring travelling out, 0 for none; its radius).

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

vec3 sceneAt(vec2 uv, float depth) {
    vec4 view = invProjMat * vec4(uv * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    view /= view.w;
    return (invViewMat * view).xyz;
}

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
    float grey = 0.0, invert = 0.0, rimGlow = 0.0;
    for (int i = 0; i < InstanceCount; i++) {
        int b = i * STRIDE;
        vec3 centre = vec3(fetch(b), fetch(b + 1), fetch(b + 2));
        float radius = fetch(b + 3);
        float width = max(fetch(b + 4), 0.05);
        float g = fetch(b + 5);
        float inv = fetch(b + 6);
        float ripple = fetch(b + 7);
        if (radius <= 0.0) continue;

        // Held: the point this pixel shows is inside the field (the sky counts when the camera is).
        bool camIn = length(centre) < radius;
        float d = sky ? (camIn ? 0.0 : 1e6) : length(scene - centre);
        float inside = 1.0 - smoothstep(radius - width * 0.5, radius + width * 0.5, d);
        grey = max(grey, inside * g);
        invert = max(invert, inside * inv);

        vec4 clip = worldToClip * vec4(centre, 1.0);
        vec2 away = clip.w > 0.05 ? texCoord - (clip.xy / clip.w * 0.5 + 0.5) : texCoord - vec2(0.5);
        away.x *= aspect;
        away = length(away) > 1e-5 ? normalize(away) : vec2(0.0, 1.0);
        away.x /= aspect;

        // The shell itself: where the line of sight grazes it in front of the scene.
        float along = dot(centre, dir);
        float graze = length(centre - dir * along);
        float front = clamp((sceneDist - along) / width + 0.5, 0.0, 1.0) * step(0.0, along);
        float x = (graze - radius) / width;
        offset += away * lens(x) * front * clamp(4.0 / max(along, 1.0), 0.15, 1.0) * 0.03 * max(g, inv);
        rimGlow += exp(-x * x) * front * 0.12 * max(g, inv);

        if (ripple > 0.0) {
            float rx = (graze - ripple) / (width * 1.5);
            offset += away * lens(rx) * front * clamp(4.0 / max(along, 1.0), 0.15, 1.0) * 0.05;
            rimGlow += exp(-rx * rx) * front * 0.08;
        }
    }

    vec2 uv = clamp(texCoord + offset, oneTexel, 1.0 - oneTexel);
    vec3 colour = texture(DiffuseSampler, uv).rgb;
    // Inverted first, then drained to a cool, faintly blue grey.
    colour = mix(colour, vec3(1.0) - colour, invert);
    float lum = dot(colour, vec3(0.299, 0.587, 0.114));
    vec3 still = vec3(lum * 0.92, lum * 0.96, lum * 1.06);
    colour = mix(colour, still, grey);
    fragColor = vec4(colour + vec3(rimGlow * 0.9, rimGlow, rimGlow * 1.1), 1.0);
}
