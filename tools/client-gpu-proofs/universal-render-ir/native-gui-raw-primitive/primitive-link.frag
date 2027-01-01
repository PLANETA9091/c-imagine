#version 330
in vec4 c;
in vec2 uv0;
out vec4 fragColor;
uniform sampler2D SourceResource;
uniform uint Mode;
void main(){fragColor=Mode==3u?texture(SourceResource,uv0)*c:c;}
