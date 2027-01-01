#include "flywheel:internal/diffuse.glsl"

void flw_materialFragment() {
    flw_fragColor.rgb *= diffuseFromLightDirections(gl_FrontFacing ? flw_vertexNormal : -flw_vertexNormal);
}
