package com.quicknote.app;

/**
 * GLSL ES 3.00 shaders for SmokeView, generated from prototype/smoke.html by
 * prototype/gen_shaders.py. Tune the look there, then run the script; do not edit by hand.
 */
final class SmokeShaders {
    private SmokeShaders() { }

    static final String VERTEX = "#version 300 es\n"
            + "in vec2 aPos; out vec2 vUv; out vec2 vL; out vec2 vR; out vec2 vT; out vec2 vB; uniform vec2 texel;\n"
            + "void main(){ vUv = aPos*0.5+0.5; vL = vUv-vec2(texel.x,0.); vR = vUv+vec2(texel.x,0.); vT = vUv+vec2(0.,texel.y); vB = vUv-vec2(0.,texel.y); gl_Position = vec4(aPos,0.,1.); }";

    static final String[][] FRAGMENTS = {
        {"splat", "#version 300 es\n"
            + "precision highp float; precision highp sampler2D; in vec2 vUv; in vec2 vL; in vec2 vR; in vec2 vT; in vec2 vB; out vec4 o;uniform sampler2D src; uniform vec2 point; uniform float radius; uniform vec4 value; uniform float aspect;\n"
            + "    void main(){ vec2 d = vUv - point; d.x *= aspect; float g = exp(-dot(d,d)/(radius*radius));\n"
            + "      o = texture(src, vUv) + value*g; }"},
        {"advect", "#version 300 es\n"
            + "precision highp float; precision highp sampler2D; in vec2 vUv; in vec2 vL; in vec2 vR; in vec2 vT; in vec2 vB; out vec4 o;uniform sampler2D vel; uniform sampler2D src; uniform vec2 simTexel; uniform float dt; uniform float fade; uniform float edge; uniform float edgeStart; uniform float open;\n"
            + "    void main(){ vec2 p = vUv - dt*texture(vel, vUv).xy*simTexel;\n"
            + "      if (open > 0.5 && (p.y < 0. || p.y > 1.)) { o = vec4(0.); return; } // clean air flows in through open ends\n"
            + "      float f = fade + edge*smoothstep(edgeStart, 1.0, vUv.y);\n"
            + "      o = texture(src, p) / (1.0 + f*dt); }"},
        {"curl", "#version 300 es\n"
            + "precision highp float; precision highp sampler2D; in vec2 vUv; in vec2 vL; in vec2 vR; in vec2 vT; in vec2 vB; out vec4 o;uniform sampler2D vel;\n"
            + "    void main(){ float L=texture(vel,vL).y, R=texture(vel,vR).y, T=texture(vel,vT).x, B=texture(vel,vB).x; o = vec4(0.5*(R-L-T+B),0.,0.,1.); }"},
        {"force", "#version 300 es\n"
            + "precision highp float; precision highp sampler2D; in vec2 vUv; in vec2 vL; in vec2 vR; in vec2 vT; in vec2 vB; out vec4 o;uniform sampler2D vel; uniform sampler2D curl; uniform sampler2D dye; uniform float strength; uniform float buoy; uniform float dt;\n"
            + "    void main(){ float L=texture(curl,vL).x, R=texture(curl,vR).x, T=texture(curl,vT).x, B=texture(curl,vB).x, C=texture(curl,vUv).x;\n"
            + "      vec2 f = 0.5*vec2(abs(T)-abs(B), abs(R)-abs(L)); f /= length(f)+1e-4; f *= strength*C; f.y *= -1.;\n"
            + "      vec2 v = texture(vel,vUv).xy + f*dt; v.y += buoy*texture(dye,vUv).a*dt*8.; o = vec4(clamp(v,-1000.,1000.),0.,1.); }"},
        {"divergence", "#version 300 es\n"
            + "precision highp float; precision highp sampler2D; in vec2 vUv; in vec2 vL; in vec2 vR; in vec2 vT; in vec2 vB; out vec4 o;uniform sampler2D vel; uniform float open;\n"
            + "    void main(){ float L=texture(vel,vL).x, R=texture(vel,vR).x, T=texture(vel,vT).y, B=texture(vel,vB).y;\n"
            + "      vec2 C=texture(vel,vUv).xy; float e = open > 0.5 ? 1. : -1.;\n"
            + "      if(vL.x<0.)L=-C.x; if(vR.x>1.)R=-C.x; if(vT.y>1.)T=e*C.y; if(vB.y<0.)B=e*C.y; o=vec4(0.5*(R-L+T-B),0.,0.,1.); }"},
        {"scale", "#version 300 es\n"
            + "precision highp float; precision highp sampler2D; in vec2 vUv; in vec2 vL; in vec2 vR; in vec2 vT; in vec2 vB; out vec4 o;uniform sampler2D src; uniform float k; void main(){ o = k*texture(src,vUv); }"},
        {"pressure", "#version 300 es\n"
            + "precision highp float; precision highp sampler2D; in vec2 vUv; in vec2 vL; in vec2 vR; in vec2 vT; in vec2 vB; out vec4 o;uniform sampler2D p; uniform sampler2D div; uniform float open;\n"
            + "    void main(){ float L=texture(p,vL).x, R=texture(p,vR).x, T=texture(p,vT).x, B=texture(p,vB).x;\n"
            + "      if (open > 0.5) { if (vT.y > 1.) T = 0.; if (vB.y < 0.) B = 0.; } o=vec4((L+R+B+T-texture(div,vUv).x)*0.25,0.,0.,1.); }"},
        {"gradient", "#version 300 es\n"
            + "precision highp float; precision highp sampler2D; in vec2 vUv; in vec2 vL; in vec2 vR; in vec2 vT; in vec2 vB; out vec4 o;uniform sampler2D p; uniform sampler2D vel; uniform float open;\n"
            + "    void main(){ float L=texture(p,vL).x, R=texture(p,vR).x, T=texture(p,vT).x, B=texture(p,vB).x;\n"
            + "      if (open > 0.5) { if (vT.y > 1.) T = 0.; if (vB.y < 0.) B = 0.; } vec2 v=texture(vel,vUv).xy-vec2(R-L,T-B); o=vec4(v,0.,1.); }"},
        {"display", "#version 300 es\n"
            + "precision highp float; precision highp sampler2D; in vec2 vUv; in vec2 vL; in vec2 vR; in vec2 vT; in vec2 vB; out vec4 o;uniform sampler2D dye; uniform vec2 dyeTexel; uniform float viewH; uniform float viewY0; uniform vec2 band; uniform float dir; uniform float density; uniform float light; uniform float fade;\n"
            + "    void main(){ float ly = (vUv.y - band.x)/band.y; if (ly < 0. || ly > 1.) { o = vec4(0.); return; }\n"
            + "      vec2 s = dir < 0.5 ? vec2(vUv.x, ly) : dir < 1.5 ? vec2(ly, vUv.x) : vec2(ly, 1. - vUv.x);\n"
            + "      vec2 q = vec2(s.x, viewY0 + s.y*viewH); vec4 d = texture(dye, q); float a = 1. - exp(-d.a*density);\n"
            + "      vec3 c = d.rgb / max(d.a, 1e-4);\n"
            + "      float dx = texture(dye, q+vec2(dyeTexel.x,0.)).a - texture(dye, q-vec2(dyeTexel.x,0.)).a;\n"
            + "      float dy = texture(dye, q+vec2(0.,dyeTexel.y)).a - texture(dye, q-vec2(0.,dyeTexel.y)).a;\n"
            + "      vec3 n = normalize(vec3(-dx*6., -dy*6., 1.));\n"
            + "      float shade = mix(1., 0.72 + 0.45*dot(n, normalize(vec3(-0.3, 0.8, 0.6))), light);\n"
            + "      a *= fade; o = vec4(clamp(c*shade, 0., 1.)*a, a); }"},
    };
}
