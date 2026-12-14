package com.framebound.client;

import com.framebound.world.PortraitLens;
import java.util.Arrays;
import static org.lwjgl.opengl.GL33C.*;

/** Isolated, render-thread-only viewfinder pass. Never writes to scene depth or shader-pack targets. */
final class LensPreview {
    private static final String VERTEX = """
            #version 150
            void main() {
                vec2 p = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
                gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
            }
            """;
    private static final String FRAGMENT = """
            #version 150
            uniform sampler2D scene;
            uniform sampler2D depthMap;
            uniform float farPlane, focus, tolerance, scale, pixelRatio;
            out vec4 outputColor;

            float radius(ivec2 p) {
                float d = 1.0 - texelFetch(depthMap, p, 0).r;
                float z = .05 * farPlane / (farPlane * (1.0-d) + .05*d);
                float blur = scale * max(0.0, abs(z-focus)-tolerance) / z;
                return sign(z-focus) * min(42.0, floor(blur+.5)) * pixelRatio;
            }

            void main() {
                ivec2 p = ivec2(gl_FragCoord.xy);
                vec3 original = texelFetch(scene, p, 0).rgb;
                float r = radius(p);
                if (abs(r) < .5) {
                    outputColor = vec4(original, 1.);
                    return;
                }
                // Stable equal-area disc samples. Keep foreground and background separate.
                int n = abs(r) < 3.0 ? 12 : (abs(r) < 10.0 ? 28 : 52);
                vec2 dir = vec2(1., 0.);
                mat2 golden = mat2(-.73736888, .67549029, -.67549029, -.73736888);
                ivec2 hi = textureSize(scene, 0) - 1;
                float band = step(3.5,abs(r)/pixelRatio) + step(11.5,abs(r)/pixelRatio);
                vec3 sum = vec3(0.);
                float weights = 0.;
                for (int i=0; i<n; ++i) {
                    float distancePx = abs(r) * sqrt((float(i)+.25)/float(n));
                    ivec2 q = clamp(p + ivec2(round(dir*distancePx)), ivec2(0), hi);
                    dir = golden*dir;
                    float other = radius(q);
                    if (r*other <= 0. || abs(other)+.5 < distancePx) continue;
                    if (band != step(3.5,abs(other)/pixelRatio) + step(11.5,abs(other)/pixelRatio)) continue;
                    vec3 c = texelFetch(scene, q, 0).rgb;
                    float light = max(0., (dot(c, vec3(255.))-570.)/195.);
                    float weight = 1. + 2.*light*light;
                    sum += c*c*weight;
                    weights += weight;
                }
                outputColor = vec4(weights > 0. ? sqrt(sum/weights) : original, 1.);
            }
            """;

    private int program, vao, buffer, texture, width, height;
    private boolean ready;
    private int sampler;
    private long nextSample;
    private long nextCheck;
    private boolean blank;
    private final int[] strip = new int[256];
    private float measured;
    private final float[] center = new float[25];

    private static int compile(int type, String source) {
        int shader = glCreateShader(type);
        glShaderSource(shader, source);
        glCompileShader(shader);
        if (glGetShaderi(shader, GL_COMPILE_STATUS) == GL_TRUE) return shader;
        String message = glGetShaderInfoLog(shader);
        glDeleteShader(shader);
        throw new IllegalStateException(message);
    }

    private void prepare(int w, int h) {
        if (program == 0) {
            program = glCreateProgram();
            for (int type : new int[]{GL_VERTEX_SHADER, GL_FRAGMENT_SHADER}) {
                int shader = compile(type, type == GL_VERTEX_SHADER ? VERTEX : FRAGMENT);
                glAttachShader(program, shader);
                glDeleteShader(shader);
            }
            glLinkProgram(program);
            if (glGetProgrami(program, GL_LINK_STATUS) != GL_TRUE)
                throw new IllegalStateException(glGetProgramInfoLog(program));
            vao = glGenVertexArrays();
            buffer = glGenFramebuffers();
            texture = glGenTextures();
        }
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, buffer);
        if (w == width && h == height) return;
        glBindTexture(GL_TEXTURE_2D, texture);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, 0L);
        glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, texture, 0);
        if (glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE)
            throw new IllegalStateException("Incomplete preview framebuffer");
        width = w;
        height = h;
        nextSample = nextCheck = 0;
    }

    private float autofocus(int source, int w, int h, float far) {
        long now = System.nanoTime();
        if (nextSample != 0 && now < nextSample) return measured;
        glBindFramebuffer(GL_READ_FRAMEBUFFER, source);
        int[] keys = {GL_PACK_ALIGNMENT, GL_PACK_ROW_LENGTH, GL_PACK_SKIP_ROWS, GL_PACK_SKIP_PIXELS, GL_PACK_SWAP_BYTES};
        int[] saved = new int[keys.length];
        for (int i = 0; i < keys.length; i++) {
            saved[i] = glGetInteger(keys[i]);
            glPixelStorei(keys[i], i == 0 ? 1 : 0);
        }
        try {
            glReadPixels(w/2-2, h/2-2, 5, 5, GL_DEPTH_COMPONENT, GL_FLOAT, center);
        } finally {
            for (int i = 0; i < keys.length; i++) glPixelStorei(keys[i], saved[i]);
        }
        Arrays.sort(center);
        measured = PortraitLens.depth(1f-center[12], far);
        nextSample = now + 50_000_000L;
        return measured;
    }

    float render(int source, int color, int depth, int w, int h, float far, PortraitLens lens,
                 float focus, float tolerance) {
        ready = false;
        if (color <= 0 || depth <= 0 || w < 16 || h < 9 || !(far > 1)
                || glGetInteger(GL_PIXEL_PACK_BUFFER_BINDING) != 0
                || glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING) != 0) return 0;
        int draw = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING), read = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
        int oldProgram = glGetInteger(GL_CURRENT_PROGRAM), oldVao = glGetInteger(GL_VERTEX_ARRAY_BINDING);
        int unit = glGetInteger(GL_ACTIVE_TEXTURE);
        int[] viewport = new int[4];
        glGetIntegerv(GL_VIEWPORT, viewport);
        int[] caps = {GL_BLEND, GL_DEPTH_TEST, GL_CULL_FACE, GL_SCISSOR_TEST, GL_FRAMEBUFFER_SRGB};
        boolean[] states = new boolean[caps.length];
        for (int i = 0; i < caps.length; i++) {
            states[i] = glIsEnabled(caps[i]);
            if (states[i]) glDisable(caps[i]);
        }
        glActiveTexture(GL_TEXTURE1);
        int sampler1 = glGetInteger(GL_SAMPLER_BINDING);
        int tex1 = glGetInteger(GL_TEXTURE_BINDING_2D);
        glActiveTexture(GL_TEXTURE0);
        int sampler0 = glGetInteger(GL_SAMPLER_BINDING);
        int tex0 = glGetInteger(GL_TEXTURE_BINDING_2D);
        try {
            // Shader packs may leave comparison or mipmap samplers on either unit.
            if (sampler == 0) {
                sampler = glGenSamplers();
                glSamplerParameteri(sampler, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
                glSamplerParameteri(sampler, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
            }
            glBindSampler(0, sampler);
            glBindSampler(1, sampler);
            prepare(w, h);
            if (focus == 0) focus = autofocus(source, w, h, far);
            else nextSample = 0;
            glViewport(0, 0, w, h);
            glUseProgram(program);
            glBindVertexArray(vao);
            glBindTexture(GL_TEXTURE_2D, color);
            glActiveTexture(GL_TEXTURE1);
            glBindTexture(GL_TEXTURE_2D, depth);
            if (glGetTexLevelParameteri(GL_TEXTURE_2D, 0, GL_TEXTURE_WIDTH) != w
                    || glGetTexLevelParameteri(GL_TEXTURE_2D, 0, GL_TEXTURE_HEIGHT) != h) return 0;
            glUniform1i(glGetUniformLocation(program, "scene"), 0);
            glUniform1i(glGetUniformLocation(program, "depthMap"), 1);
            glUniform1f(glGetUniformLocation(program, "farPlane"), far);
            glUniform1f(glGetUniformLocation(program, "focus"), focus);
            glUniform1f(glGetUniformLocation(program, "tolerance"), tolerance);
            int photoHeight = com.framebound.network.PhotoTransfer.frameUnits(w, h) * 9;
            glUniform1f(glGetUniformLocation(program, "scale"), lens.scale(focus, photoHeight));
            glUniform1f(glGetUniformLocation(program, "pixelRatio"), Math.min(h, w * 9f / 16) / photoHeight);
            glDrawArrays(GL_TRIANGLES, 0, 3);
            ready = true;
            return focus;
        } finally {
            glActiveTexture(GL_TEXTURE1);
            glBindSampler(1, sampler1);
            glBindSampler(0, sampler0);
            glBindTexture(GL_TEXTURE_2D, tex1);
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, tex0);
            glActiveTexture(unit);
            glBindVertexArray(oldVao);
            glUseProgram(oldProgram);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, draw);
            glBindFramebuffer(GL_READ_FRAMEBUFFER, read);
            glViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
            for (int i = 0; i < caps.length; i++) if (states[i]) glEnable(caps[i]);
        }
    }

    // Check the preview before overwriting the world, never the HUD or the original FBO.
    private boolean blankPreview(int w, int h) {
        long now = System.nanoTime();
        if (now < nextCheck) return blank;
        nextCheck = now + 250_000_000L;
        int n = Math.min(w, strip.length);
        if (glGetInteger(GL_PACK_SKIP_PIXELS) != 0 || glGetInteger(GL_PACK_SKIP_ROWS) != 0) return true;
        glReadPixels((w-n)/2, h/2, n, 1, GL_RGBA, GL_UNSIGNED_BYTE, strip);
        for (int i = 1; i < n; ++i) {
            if (strip[i] != strip[0]) return blank = false;
        }
        return blank = true;
    }

    boolean present(int target, int w, int h, boolean checkBlank) {
        if (!ready || w != width || h != height) return false;
        ready = false;
        int read = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
        int draw = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        if (draw != target) return false;
        try {
            glBindFramebuffer(GL_READ_FRAMEBUFFER, buffer);
            if (checkBlank && blankPreview(w, h)) return false;
            glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, GL_COLOR_BUFFER_BIT, GL_NEAREST);
            return true;
        } finally {
            glBindFramebuffer(GL_READ_FRAMEBUFFER, read);
        }
    }

    void reset() {
        ready = false;
        nextSample = nextCheck = 0;
    }

    void close() {
        reset();
        if (sampler != 0) glDeleteSamplers(sampler);
        sampler = 0;
        if (texture != 0) glDeleteTextures(texture);
        if (buffer != 0) glDeleteFramebuffers(buffer);
        if (vao != 0) glDeleteVertexArrays(vao);
        if (program != 0) glDeleteProgram(program);
        texture = buffer = vao = program = width = height = 0;
    }
}
