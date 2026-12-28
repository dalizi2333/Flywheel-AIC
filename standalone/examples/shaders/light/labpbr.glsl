// Stage's Marigold profile: normal RG (V grows down), AO B, perceptual smoothness R,
// dielectric F0 G or coded gold. The original texture remains an sRGB cutout.
layout(binding=1) uniform sampler2D normalAtlas;
layout(binding=2) uniform sampler2D specularAtlas;
uniform bool hasMaterialMaps, pbrEnabled;
uniform vec3 lightDirection, lightRadiance;
uniform float ambientIntensity;
in vec3 litPosition;
in vec3 litNormal;
const float PI = 3.14159265;

vec3 mappedNormal(vec2 uv, vec2 xy) {
    vec3 n = normalize(litNormal);
    vec3 dx = dFdx(litPosition), dy = dFdy(litPosition);
    vec2 du = dFdx(uv), dv = dFdy(uv);
    float signUV = sign(du.x * dv.y - du.y * dv.x);
    vec3 t = (dx * dv.y - dy * du.y) * signUV;
    vec3 b = (dy * du.x - dx * dv.x) * signUV;
    if (dot(t,t) < 1e-20 || dot(b,b) < 1e-20) return n;
    float z = sqrt(max(0.0,1.0-dot(xy,xy)));
    return normalize(normalize(t)*xy.x + normalize(b)*xy.y + n*z);
}

vec3 litMarigold(vec3 rgb, vec2 uv) {
    vec3 packedNormal = texture(normalAtlas,uv).rgb;
    vec2 spec = texture(specularAtlas,uv).rg;
    vec3 n = mappedNormal(uv, (packedNormal.rg*255.0 - 128.0)/128.0);
    vec3 base = mix(rgb/12.92,pow((rgb+.055)/1.055,vec3(2.4)),step(.04045,rgb));
    vec3 l = lightDirection, v = vec3(0,0,1), h = normalize(l+v+vec3(0,0,.00001));
    float nl = max(dot(n,l),0.0), nv = max(dot(n,v),.001), nh = max(dot(n,h),0.0);
    float code = round(spec.g * 255.0), metal = step(230.0,code);
    vec3 f0 = metal == 0.0 ? vec3(spec.g) : (code == 231.0 ? vec3(1.0,.766,.336) : base);
    float rough = clamp(1.0-spec.r,.14,1.0);
    float a2 = pow(rough,4.0);
    float d = nh*nh*(a2-1.0)+1.0;
    float D = a2/(PI*d*d);
    float vis = .5 / max(.00001, nl*sqrt(nv*nv*(1.0-a2)+a2) + nv*sqrt(nl*nl*(1.0-a2)+a2));
    vec3 F = f0 + (1.0-f0)*pow(1.0-clamp(h.z,0.0,1.0),5.0);
    vec3 diffuse = base * (1.0-metal) * (1.0-F);
    vec3 direct = (diffuse/PI + D*vis*F)*lightRadiance*nl;
    // Soft studio reflection, with the pixel-art pigment retained in the gold.
    vec3 reflected = reflect(-v,n);
    float sky = .70 + .98*smoothstep(-.85,.85,reflected.y)
        + 1.36*pow(max(0.0,1.0-abs(reflected.x+.4)),6.0);
    vec3 indirect = diffuse + f0*sky*mix(vec3(.28),.54+1.12*base,metal)*(1.0-.7*rough);
    vec3 linear = direct + ambientIntensity*packedNormal.b*indirect;
    // Compress the shoulder only, preserving shadows and diffuse midtones.
    linear = min(linear,vec3(.76)) + .24 * (1.0-exp(-max(linear-.76,vec3(0.0))/.24));
    return mix(12.92*linear,1.055*pow(linear,vec3(1.0/2.4))-.055,step(.0031308,linear));
}
