#version 330

// Premultiplied texture times premultiplied tint. Unlike Minecraft's own shaders this never discards
// low-alpha pixels: glow is light with little or no alpha, and discarding it would remove the bloom.

uniform sampler2D Sampler0;

in vec2 texCoord0;
in vec4 vertexColor;

out vec4 fragColor;

void main() {
    fragColor = texture(Sampler0, texCoord0) * vertexColor;
}
