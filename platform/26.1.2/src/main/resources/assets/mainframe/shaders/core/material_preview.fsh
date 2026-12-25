#version 330
uniform sampler2D Sampler0;
in vec2 texCoord0;
in vec4 vertexColor;
out vec4 fragColor;

void main() {
    vec4 pixel = texture(Sampler0, texCoord0);
    if (pixel.a == 0.0) discard;
    // The red vertex channel carries the fraction already printed, measured from the bottom.
    if (texCoord0.y > vertexColor.r) {
        pixel.rgb = vec3(dot(pixel.rgb, vec3(0.299, 0.587, 0.114)));
    }
    // Product grid only. Lift shaded faces while preserving bright accents.
    if (vertexColor.g < 0.5) {
        float shadow = 1.0 - max(pixel.r, max(pixel.g, pixel.b));
        pixel.rgb *= 1.0 + 1.15 * shadow * shadow;
    } else if (vertexColor.b < 0.5) {
        pixel.rgb *= 0.88;
    }
    fragColor = pixel;
}
