#version 120
uniform mat4 dhMvp;
varying vec4 dhClip;
varying vec4 viewPosition;
void main() {
    viewPosition = gl_ModelViewMatrix * gl_Vertex;
    gl_Position = gl_ModelViewProjectionMatrix * gl_Vertex;
    gl_TexCoord[0] = gl_MultiTexCoord0;
    gl_FrontColor = gl_Color;
    dhClip = dhMvp * gl_Vertex;
}
