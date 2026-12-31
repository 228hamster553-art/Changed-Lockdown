#version 150

uniform sampler2D DiffuseSampler;
uniform vec2 Resolution;
uniform vec2 BlurDir;
out vec4 fragColor;

vec3 scene(vec2 uv) {
    vec2 inset = 0.5 / Resolution;
    return texture(DiffuseSampler, clamp(uv, inset, 1.0 - inset)).rgb;
}

void main() {
    vec2 uv = gl_FragCoord.xy / Resolution;
    vec2 stepSize = BlurDir / Resolution;
    vec3 rgb = scene(uv) * 0.227027;
    rgb += (scene(uv - stepSize) + scene(uv + stepSize)) * 0.1945946;
    rgb += (scene(uv - 2.0 * stepSize) + scene(uv + 2.0 * stepSize)) * 0.1216216;
    rgb += (scene(uv - 3.0 * stepSize) + scene(uv + 3.0 * stepSize)) * 0.054054;
    rgb += (scene(uv - 4.0 * stepSize) + scene(uv + 4.0 * stepSize)) * 0.016216;
    fragColor = vec4(rgb, 1.0);
}
