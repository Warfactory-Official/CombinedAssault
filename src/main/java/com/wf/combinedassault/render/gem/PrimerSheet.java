package com.wf.combinedassault.render.gem;

import com.wf.combinedassault.CombinedAssault;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

import static org.lwjgl.opengl.GL33C.*;

/** A model sheet as grey primer: colour / its neighbourhood mean, so seams stay and camo goes. Other bands as they are. */
@OnlyIn(Dist.CLIENT)
final class PrimerSheet extends AbstractTexture {

    /** Longest side of the copy, texels. */
    private static final int MAX = 4096;
    private static final String VERTEX = """
            #version 330 core
            out vec2 uv;
            void main() {
                uv = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
                gl_Position = vec4(uv * 2.0 - 1.0, 0.0, 1.0);
            }""";
    private static final String FRAGMENT = """
            #version 330 core
            uniform sampler2D sheet;
            uniform float base;
            in vec2 uv;
            out vec4 colour;
            const vec3 PRIMER = vec3(0.47, 0.485, 0.49);
            void main() {
                colour = textureLod(sheet, uv, 0.0);
                if (uv.y >= base) return;
                vec2 texel = 1.0 / vec2(textureSize(sheet, 0));
                float own = dot(colour.rgb, vec3(0.3, 0.59, 0.11));
                float sum = 0.0;
                for (int i = 0; i < 24; i++) {
                    float a = 2.4 * float(i), r = 3.0 + 1.6 * float(i);
                    sum += dot(textureLod(sheet, uv + texel * r * vec2(cos(a), sin(a)), 0.0).rgb, vec3(0.3, 0.59, 0.11));
                }
                float relief = clamp((own + 0.04) / (sum / 24.0 + 0.04), 0.55, 1.25);
                colour.rgb = PRIMER * mix(1.0, relief, 0.8);
            }""";
    private static int serial;

    final ResourceLocation id = Ids.of(CombinedAssault.MOD_ID, "primer/" + serial++);

    private PrimerSheet() {
    }

    /** Render thread. @param bands stacked in the sheet, base colour first */
    static PrimerSheet of(ResourceLocation sheet, int bands) {
        AbstractTexture source = Minecraft.getInstance().getTextureManager().getTexture(sheet);
        PrimerSheet out = new PrimerSheet();
        int boundTexture = glGetInteger(GL_TEXTURE_BINDING_2D), program = glGetInteger(GL_CURRENT_PROGRAM);
        int draw = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING), vertexArray = glGetInteger(GL_VERTEX_ARRAY_BINDING);
        int unit = glGetInteger(GL_ACTIVE_TEXTURE), sampler = glGetInteger(GL_SAMPLER_BINDING);
        int[] viewport = new int[4];
        glGetIntegerv(GL_VIEWPORT, viewport);
        boolean blend = glIsEnabled(GL_BLEND), depth = glIsEnabled(GL_DEPTH_TEST), cull = glIsEnabled(GL_CULL_FACE),
                scissor = glIsEnabled(GL_SCISSOR_TEST);
        glDisable(GL_BLEND);
        glDisable(GL_DEPTH_TEST);
        glDisable(GL_CULL_FACE);
        glDisable(GL_SCISSOR_TEST);
        glBindTexture(GL_TEXTURE_2D, source.getId());
        int width = glGetTexLevelParameteri(GL_TEXTURE_2D, 0, GL_TEXTURE_WIDTH);
        int height = glGetTexLevelParameteri(GL_TEXTURE_2D, 0, GL_TEXTURE_HEIGHT);
        int min = glGetTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER);
        int mag = glGetTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER);
        int divide = 1;
        while (Math.max(width, height) / divide > MAX) {
            divide *= 2;
        }
        width = Math.max(1, width / divide);
        height = Math.max(1, height / divide);
        glBindTexture(GL_TEXTURE_2D, out.getId());
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, width, height, 0, GL_RGBA, GL_UNSIGNED_BYTE, 0L);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAX_LEVEL, 0);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, min == GL_NEAREST || min == GL_NEAREST_MIPMAP_NEAREST
                || min == GL_NEAREST_MIPMAP_LINEAR ? GL_NEAREST : GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, mag);
        int target = glGenFramebuffers(), empty = glGenVertexArrays(), shader = link();
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, target);
        glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, out.getId(), 0);
        glViewport(0, 0, width, height);
        glUseProgram(shader);
        glUniform1i(glGetUniformLocation(shader, "sheet"), unit - GL_TEXTURE0);
        glUniform1f(glGetUniformLocation(shader, "base"), 1.0f / Math.max(1, bands));
        glBindTexture(GL_TEXTURE_2D, source.getId());
        glBindSampler(unit - GL_TEXTURE0, 0);
        glBindVertexArray(empty);
        glDrawArrays(GL_TRIANGLES, 0, 3);

        glBindVertexArray(vertexArray);
        glBindSampler(unit - GL_TEXTURE0, sampler);
        glUseProgram(program);
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, draw);
        glViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
        glBindTexture(GL_TEXTURE_2D, boundTexture);
        glDeleteProgram(shader);
        glDeleteVertexArrays(empty);
        glDeleteFramebuffers(target);
        enable(GL_BLEND, blend);
        enable(GL_DEPTH_TEST, depth);
        enable(GL_CULL_FACE, cull);
        enable(GL_SCISSOR_TEST, scissor);
        Minecraft.getInstance().getTextureManager().register(out.id, out);
        return out;
    }

    void release() {
        Minecraft.getInstance().getTextureManager().release(id);
    }

    @Override
    public void load(ResourceManager resources) {
    }

    private static void enable(int capability, boolean on) {
        if (on) {
            glEnable(capability);
        }
    }

    private static int link() {
        int program = glCreateProgram();
        for (int kind : new int[]{GL_VERTEX_SHADER, GL_FRAGMENT_SHADER}) {
            int shader = glCreateShader(kind);
            glShaderSource(shader, kind == GL_VERTEX_SHADER ? VERTEX : FRAGMENT);
            glCompileShader(shader);
            glAttachShader(program, shader);
            glDeleteShader(shader);
        }
        glLinkProgram(program);
        if (glGetProgrami(program, GL_LINK_STATUS) == 0) {
            throw new IllegalStateException("primer shader: " + glGetProgramInfoLog(program));
        }
        return program;
    }
}
