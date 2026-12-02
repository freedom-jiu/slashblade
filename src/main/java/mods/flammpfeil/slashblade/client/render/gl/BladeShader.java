package mods.flammpfeil.slashblade.client.render.gl;

import net.minecraftforge.fml.common.FMLLog;

import java.nio.FloatBuffer;

import static org.lwjgl.opengl.GL11C.GL_FALSE;
import static org.lwjgl.opengl.GL20C.GL_COMPILE_STATUS;
import static org.lwjgl.opengl.GL20C.GL_FRAGMENT_SHADER;
import static org.lwjgl.opengl.GL20C.GL_LINK_STATUS;
import static org.lwjgl.opengl.GL20C.GL_VERTEX_SHADER;
import static org.lwjgl.opengl.GL20C.glAttachShader;
import static org.lwjgl.opengl.GL20C.glCompileShader;
import static org.lwjgl.opengl.GL20C.glCreateProgram;
import static org.lwjgl.opengl.GL20C.glCreateShader;
import static org.lwjgl.opengl.GL20C.glDeleteProgram;
import static org.lwjgl.opengl.GL20C.glDeleteShader;
import static org.lwjgl.opengl.GL20C.glGetAttribLocation;
import static org.lwjgl.opengl.GL20C.glGetProgramInfoLog;
import static org.lwjgl.opengl.GL20C.glGetProgrami;
import static org.lwjgl.opengl.GL20C.glGetShaderInfoLog;
import static org.lwjgl.opengl.GL20C.glGetShaderi;
import static org.lwjgl.opengl.GL20C.glGetUniformLocation;
import static org.lwjgl.opengl.GL20C.glLinkProgram;
import static org.lwjgl.opengl.GL20C.glShaderSource;
import static org.lwjgl.opengl.GL20C.glUniformMatrix4fv;
import static org.lwjgl.opengl.GL20C.glUseProgram;
import static org.lwjgl.opengl.GL41C.glProgramUniform1i;

/**
 * 拔刀剑专用着色器（GLSL 4.60 + {@code sampler2DArray}）。
 *
 * <h3>为什么是 460</h3>
 * 顶点着色器用 {@code gl_BaseInstance} 从 SSBO 里取"这条绘制命令对应哪个实例"，
 * 它是 OpenGL 4.6（GLSL 4.60）才进核心的。
 *
 * <h3>为什么不 bindless</h3>
 * 本机 Intel 驱动<b>没有 {@code GL_ARB_gpu_shader_int64}</b>，而 bindless 必须用
 * {@code sampler2D(uint64_t)} 把句柄变成采样器 —— 缺 64 位整型就直接编译失败
 * （{@code '#extension' : 'GL_ARB_gpu_shader_int64' is not supported}）。
 * 所以改成<b>纹理数组 + 每实例层号 + UV 缩放</b>：整帧零纹理绑定，
 * 效果和 bindless 一样，唯一约束是所有层必须同尺寸。
 *
 * <h3>数据从哪来</h3>
 * <ul>
 *   <li>{@code uProj}：每帧一个（窗口大小变了才会变）。</li>
 *   <li>SSBO binding 0：每实例 96 字节，见 {@link SlashBladeDrawBuffers}。</li>
 *   <li>{@code uTex}：binding 0 的 {@code sampler2DArray}，建数组时绑一次，之后不动。</li>
 * </ul>
 *
 * <h3>为什么顶点里存 uv 上限</h3>
 * 贴图只占层的左下角 {@code (w/layerW, h/layerH)}。UV 正好等于 1.0 时坐标会落到
 * 这块之外（数组只对<b>整层</b>做 CLAMP_TO_EDGE，管不到子矩形），于是采样到
 * 清成透明的填充区、被 {@code discard} —— 表现为贴图边缘缺一丝。
 * 所以实例里多存一个「最后一个像素中心」坐标，顶点着色器 {@code min()} 一下即可。
 * 这个上限在 CPU 端算好，顶点着色器<b>不需要采样器</b>，也就不会额外占顶点纹理单元。
 */
public final class BladeShader {

    private static final String VERT = String.join("\n",
            "#version 460",
            "",
            "layout(location = 0) in vec3 aPos;",
            "layout(location = 8) in vec2 aUV;",
            "",
            "uniform mat4 uProj;",
            "",
            "struct Instance {",
            "    vec4 c0, c1, c2, c3;",   // 这一条命令的完整 MV（基座×入口×招式姿态） 64 B
            "    vec4 uv;",               // xy = uv 缩放，zw = uv 上限               16 B
            "    vec4 layerAlpha;",       // x = 层号，y 保留，z = 透明度，w 保留      16 B
            "};",
            "layout(std430, binding = 0) readonly buffer InstanceTable { Instance instances[]; };",
            "",
            "out vec2 vUV;",
            "flat out float vLayer;",
            "out float vAlpha;",          // 刀光包络用；刀身恒为 1
            "",
            "void main() {",
            "    Instance inst = instances[gl_BaseInstance];",
            // 顶点着色器现在只做一件事：把顶点乘上已经算好的 MV。
            // 姿态采样、刀光包络、时间推进全在 CPU 上 —— 没有 uTime，也没有姿态表。
            "    gl_Position = uProj * mat4(inst.c0, inst.c1, inst.c2, inst.c3) * vec4(aPos, 1.0);",
            "    vAlpha = inst.layerAlpha.z;",
            "    vUV = min(clamp(aUV, 0.0, 1.0) * inst.uv.xy, inst.uv.zw);",
            "    vLayer = inst.layerAlpha.x;",
            "}");

    private static final String FRAG = String.join("\n",
            "#version 460",
            "",
            "layout(binding = 0) uniform sampler2DArray uTex;",
            "",
            "in vec2 vUV;",
            "flat in float vLayer;",
            "in float vAlpha;",
            "",
            "out vec4 fragColor;",
            "",
            "void main() {",
            "    vec4 c = texture(uTex, vec3(vUV, vLayer));",
            "    if (c.a < 0.05) discard;",     // 替代固定管线的 glAlphaFunc(GL_GEQUAL, 0.05)
            "    fragColor = vec4(c.rgb, c.a * vAlpha);",
            "}");

    private static int program = 0;
    private static boolean attempted = false;
    private static int uProj = -1;

    private BladeShader() {}

    /** 第一次调用时编译链接；之后只返回是否可用。失败只尝试一次，不会每帧刷屏。 */
    public static boolean ensure() {
        if (program != 0) return true;
        if (attempted) return false;
        attempted = true;

        int vs = compile(GL_VERTEX_SHADER, VERT, "顶点");
        if (vs == 0) return false;
        int fs = compile(GL_FRAGMENT_SHADER, FRAG, "片段");
        if (fs == 0) { glDeleteShader(vs); return false; }

        int p = glCreateProgram();
        glAttachShader(p, vs);
        glAttachShader(p, fs);
        glLinkProgram(p);
        glDeleteShader(vs);
        glDeleteShader(fs);

        if (glGetProgrami(p, GL_LINK_STATUS) == GL_FALSE) {
            FMLLog.log.error("❌ 着色器链接失败:\n{}", glGetProgramInfoLog(p));
            glDeleteProgram(p);
            return false;
        }

        uProj = glGetUniformLocation(p, "uProj");
        int uTex = glGetUniformLocation(p, "uTex");

        int aPos = glGetAttribLocation(p, "aPos");
        int aUV = glGetAttribLocation(p, "aUV");

        boolean attribsOk = aPos == 0 && aUV == 8;
        boolean uniformsOk = uProj >= 0 && uTex >= 0;

        if (uniformsOk) {
            // 显式钉死采样器单元：layout(binding=0) 已经说明了，这里再写一次做双保险
            glProgramUniform1i(p, uTex, 0);
        }

        FMLLog.log.info("🔧 着色器就绪(#version 460 + sampler2DArray): aPos={} aUV={} | uProj={} uTex={} → {}",
                aPos, aUV, uProj, uTex, (attribsOk && uniformsOk) ? "OK" : "!! 与声明不一致");

        if (!attribsOk || !uniformsOk) {
            glDeleteProgram(p);
            return false;
        }

        program = p;
        return true;
    }

    private static int compile(int type, String source, String label) {
        int id = glCreateShader(type);
        glShaderSource(id, source);
        glCompileShader(id);
        if (glGetShaderi(id, GL_COMPILE_STATUS) == GL_FALSE) {
            FMLLog.log.error("❌ {}着色器编译失败:\n{}", label, glGetShaderInfoLog(id));
            glDeleteShader(id);
            return 0;
        }
        return id;
    }

    public static void use() { glUseProgram(program); }

    public static void stop() { glUseProgram(0); }

    public static void setProj(FloatBuffer m) { glUniformMatrix4fv(uProj, false, m); }
}
