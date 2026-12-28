package com.example.gl

object ManifoldShaders {

    const val LINE_VERTEX_SHADER = """
        uniform mat4 uMvpMatrix;
        attribute vec3 aPosition;
        attribute vec4 aColor;
        varying vec4 vColor;
        void main() {
            vColor = aColor;
            gl_Position = uMvpMatrix * vec4(aPosition, 1.0);
        }
    """

    const val LINE_FRAGMENT_SHADER = """
        precision mediump float;
        uniform float uGlobalAlpha;
        varying vec4 vColor;
        void main() {
            gl_FragColor = vec4(vColor.rgb, vColor.a * uGlobalAlpha);
        }
    """

    const val NODE_VERTEX_SHADER = """
        uniform mat4 uMvpMatrix;
        uniform float uPointScale;
        uniform float uSelectedIndex;
        attribute vec3 aPosition;
        attribute vec3 aColor;
        attribute float aSize;
        attribute float aIndex;
        varying vec3 vColor;
        varying float vSelected;
        void main() {
            vec4 clip = uMvpMatrix * vec4(aPosition, 1.0);
            gl_Position = clip;
            float isSel = step(abs(aIndex - uSelectedIndex), 0.25);
            vSelected = isSel;
            vColor = aColor;
            float invDist = 1.0 / max(clip.w, 0.85);
            float basePx = aSize * uPointScale * invDist;
            gl_PointSize = clamp(basePx * (1.0 + isSel * 0.65), 5.0, 96.0);
        }
    """

    const val NODE_FRAGMENT_SHADER = """
        precision mediump float;
        uniform float uPulse;
        varying vec3 vColor;
        varying float vSelected;
        void main() {
            vec2 uv = gl_PointCoord * 2.0 - 1.0;
            float d = length(uv);
            if (d > 1.0) discard;

            // Core luminous sphere with soft organic halo
            float core = smoothstep(0.46, 0.0, d);
            float body = smoothstep(0.82, 0.22, d);
            float halo = smoothstep(1.0, 0.35, d) * 0.42;

            // Outer precision reticle ring for selected node
            float ringRadius = 0.78 + 0.08 * uPulse;
            float ring = smoothstep(0.11, 0.02, abs(d - ringRadius)) * vSelected;

            vec3 warmWhite = vec3(0.95, 0.94, 0.91);
            vec3 finalRgb = mix(vColor * (0.72 + 0.55 * body), warmWhite, core * 0.65);
            finalRgb = mix(finalRgb, vec3(0.96, 0.65, 0.14), ring * 0.9);

            float alpha = clamp(body * 0.88 + halo + ring, 0.0, 1.0);
            gl_FragColor = vec4(finalRgb, alpha);
        }
    """
}
