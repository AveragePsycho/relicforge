#version 150

// Behind the glass (the Looking-Glass cornerstone). The world seen from a mirror's side: flipped left to right,
// drained to a cool silver, the rim of the view frosted like a mirror's edge, a slow sheen crossing it. Stepping in
// and out ripples the picture. Strength (0..1) fades it in and out; Flip 0 keeps it the right way round (a client
// setting); GlassTime is seconds. Driven by client/glass/GlassShader.java.

uniform sampler2D DiffuseSampler;
uniform float Strength;
uniform float Flip;
uniform float GlassTime;

in vec2 texCoord;
in vec2 oneTexel;

out vec4 fragColor;

void main() {
    float s = clamp(Strength, 0.0, 1.0);
    vec2 uv = texCoord;
    // The flip lands once the glass is mostly closed round you, hidden in the ripple.
    if (Flip > 0.5 && s > 0.5) uv.x = 1.0 - uv.x;
    float ripple = s * (1.0 - s) * 4.0;
    uv += vec2(sin(uv.y * 38.0 + GlassTime * 7.0), cos(uv.x * 31.0 + GlassTime * 6.0)) * 0.006 * ripple;
    uv = clamp(uv, oneTexel, 1.0 - oneTexel);

    vec3 colour = texture(DiffuseSampler, uv).rgb;
    float lum = dot(colour, vec3(0.299, 0.587, 0.114));
    vec3 silver = vec3(lum * 0.93, lum * 0.98, lum * 1.07) * 1.04 + vec3(0.015, 0.02, 0.03);
    colour = mix(colour, silver, s * 0.94);

    // The mirror's frosted rim, whiter towards the corners.
    vec2 d = (texCoord - 0.5) * vec2(oneTexel.y / oneTexel.x, 1.0);
    float rim = smoothstep(0.42, 0.95, length(d) * 1.25);
    colour = mix(colour, vec3(0.86, 0.90, 0.95), rim * 0.32 * s);
    // A slow sheen across the glass.
    float band = abs(fract((texCoord.x * 0.6 + texCoord.y * 0.4) * 0.8 - GlassTime * 0.04) - 0.5);
    colour += vec3(0.05, 0.055, 0.06) * smoothstep(0.035, 0.0, band) * s;

    fragColor = vec4(colour, 1.0);
}
