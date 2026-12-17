#version 120
uniform sampler2D borderTexture;
uniform sampler2D opaqueDepth;
uniform vec4 depthViewport;
uniform int useDhDepth;
uniform int reverseDepth;
uniform int zeroToOne;
uniform vec2 dhDepthBias;
varying vec4 dhClip;
varying vec4 viewPosition;
void main() {
    if (useDhDepth != 0) {
        vec2 uv = (gl_FragCoord.xy - depthViewport.xy) / depthViewport.zw;
        float terrain = texture2D(opaqueDepth, uv).r;
        float border = dhClip.z / dhClip.w;
        // Move the comparison five centimetres away in view space. DH offsets LOD
        // faces by centimetres, so a fixed depth-buffer epsilon alone cannot keep
        // coincident block/water boundaries stable as distance and altitude change.
        float biasedBorder = (dhClip.z + dhDepthBias.x) / (dhClip.w + dhDepthBias.y);
        if (zeroToOne == 0) {
            border = border * 0.5 + 0.5;
            biasedBorder = biasedBorder * 0.5 + 0.5;
        }
        float tolerance = max(0.00000012, 0.5 * fwidth(border));
        // Clear depth is sky; only compare inside DH's original clip volume.
        if (dhClip.w > 0.0 && border >= 0.0 && border <= 1.0) {
            if (reverseDepth == 0 && terrain < 1.0 && biasedBorder + tolerance >= terrain) discard;
            if (reverseDepth != 0 && terrain > 0.0 && biasedBorder - tolerance <= terrain) discard;
        }
    }
    // Explicit native depth bias also stabilizes water/block contact. A strict LESS
    // test can now be used everywhere: far-clamped fragments stay just below clear
    // depth, rather than needing LEQUAL (which reintroduces coplanar competition).
    vec4 nativeClip = gl_ProjectionMatrix * (viewPosition + vec4(0.0, 0.0, -0.05, 0.0));
    float nativeDepth = nativeClip.z / nativeClip.w * 0.5 + 0.5;
    gl_FragDepth = clamp(nativeDepth + 0.00000006, 0.0, 0.99999994);
    gl_FragColor = texture2D(borderTexture, gl_TexCoord[0].st) * gl_Color;
}
