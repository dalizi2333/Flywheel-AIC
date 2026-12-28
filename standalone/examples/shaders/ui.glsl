// The stage supplies rgb and samples in straight sRGB. It restores original pixel coverage.
float luma(vec3 c) { return dot(c, vec3(.2126, .7152, .0722)); }

float grain(vec2 cell) {
    // A stable paper texture with a faint 12 Hz film component.
    vec3 p = fract(cell.xyx * vec3(.1031, .11369, .13787));
    p += dot(p, p.yzx + 19.19);
    return fract((p.x + p.y) * p.z) - .5;
}

float highlight(vec2 p) {
    vec4 s = sampleUi(p);
    return s.a * smoothstep(.73, .97, luma(s.rgb));
}

vec3 filterUi(vec3 rgb, vec2 uv) {
    vec2 pixel = uv * resolution;
    float y = luma(rgb);
    float mid = smoothstep(.14, .37, y) * (1.0 - smoothstep(.8, .98, y));
    vec2 radial = uv - vec2(.48, .45);
    float edge = smoothstep(.10, .54, dot(radial, radial));
    float paper = grain(floor(pixel));
    vec3 outColor;

    if (mode == 3) {
        // Mineral ink, screen dots aligned to the source canvas, and warm paper.
        vec2 screen = mat2(.866, -.5, .5, .866) * pixel / 4.0;
        vec2 d = fract(screen) - .5;
        float dots = 1.0 - smoothstep(.18, .39, length(d));
        float tone = smoothstep(.1, .98, y) + (.24 - dots) * .27 * mid;
        vec3 ink = mix(vec3(.092,.116,.213), vec3(.82,.218,.125), smoothstep(.12,.51,tone));
        vec3 printColor = mix(ink, vec3(1.0,.949,.792), smoothstep(.46,.98,tone));
        outColor = mix(printColor, rgb, .11) + paper * .032;
    } else {
        // Adjacent samples contribute only to a warm fringe. No glyphs are displaced.
        vec2 dx = vec2(2.3/resolution.x, 0);
        vec2 dy = vec2(0, 2.3/resolution.y);
        float glow = (highlight(uv-dx) + highlight(uv+dx) + highlight(uv-dy) + highlight(uv+dy)) * .25;
        float noise = .042 * paper + .014 * grain(floor(pixel) + floor(seconds*12.0) * 19.0);
        if (mode == 2) {
            // Twilight on silver paper.
            vec3 cool = mix(vec3(.053,.075,.191), vec3(.188,.505,.674), smoothstep(.07,.62,y));
            cool = mix(cool, vec3(.866,.978,1.), smoothstep(.55,.965,y));
            outColor = mix(cool, rgb, .15) + .04 * mid * vec3(.1,.67,.9);
            outColor += vec3(.10,.18,.20) * glow * mid;
        } else {
            // Amber highlights, slightly lifted indigo blacks and a warm left-edge light leak.
            vec3 film = mix(vec3(.105,.074,.171), vec3(1.0,.426,.235), smoothstep(.06,.69,y));
            film = mix(film, vec3(1.,.945,.798), smoothstep(.57,.97,y));
            outColor = mix(rgb, film, .43) + (rgb-y) * .16;
            outColor += vec3(.19,.058,.012) * (glow + exp(-uv.x*10.0)) * mid;
        }
        outColor += noise * (.44 + mid * .6);
    }
    return outColor * (1.0 - edge * .115);
}
