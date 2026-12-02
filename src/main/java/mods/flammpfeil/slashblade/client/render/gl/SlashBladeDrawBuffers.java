package mods.flammpfeil.slashblade.client.render.gl;

import mods.flammpfeil.slashblade.client.SlashBladeMeshes;
import mods.flammpfeil.slashblade.client.SlashBladeTextureManager;
import net.minecraftforge.fml.common.FMLLog;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;

import static org.lwjgl.opengl.GL15C.glBindBuffer;
import static org.lwjgl.opengl.GL30C.GL_MAP_WRITE_BIT;
import static org.lwjgl.opengl.GL30C.glBindBufferBase;
import static org.lwjgl.opengl.GL40C.GL_DRAW_INDIRECT_BUFFER;
import static org.lwjgl.opengl.GL43C.GL_SHADER_STORAGE_BUFFER;
import static org.lwjgl.opengl.GL44C.GL_MAP_COHERENT_BIT;
import static org.lwjgl.opengl.GL44C.GL_MAP_PERSISTENT_BIT;
import static org.lwjgl.opengl.GL45C.glCreateBuffers;
import static org.lwjgl.opengl.GL45C.glMapNamedBufferRange;
import static org.lwjgl.opengl.GL45C.glNamedBufferStorage;

/**
 * 每帧的「实例表」和「绘制命令表」，都放在持久映射的缓冲区里。
 *
 * <p>写一条实例 / 一条命令 = 一次纯 {@code memcpy}，零 GL 调用、零对象分配。
 *
 * <h3>实例表（SSBO，binding = 0，每实例 96 字节）</h3>
 * 持久映射，永不解除。着色器<b>读</b>映射中的缓冲是合法的。
 */
public final class SlashBladeDrawBuffers {

    private static final int MAX_INSTANCES = 4096;
    /** 每个实例：MV 4 列 + uv + layerAlpha = 6 个 vec4。 */
    private static final int INSTANCE_BYTES = 96;
    private static final int INSTANCE_FLOATS = INSTANCE_BYTES / 4;   // 24

    private static final int MAX_COMMANDS = 8192;
    private static final int COMMAND_BYTES = 20;
    private static final int COMMAND_INTS = COMMAND_BYTES / 4;       // 5

    private static final int PERSISTENT_FLAGS =
            GL_MAP_WRITE_BIT | GL_MAP_PERSISTENT_BIT | GL_MAP_COHERENT_BIT;

    private static final SlashBladeDrawBuffers INSTANCE = new SlashBladeDrawBuffers();
    public static SlashBladeDrawBuffers getInstance() { return INSTANCE; }

    private int ssbo = 0;
    private int commandBuffer = 0;

    private FloatBuffer ssboFloats;
    private IntBuffer commandWriter;

    private int instanceCursor;
    private int commandCursor;
    private boolean failed;

    private SlashBladeDrawBuffers() {}

    /** 第一次用到时创建；之后直接返回。这两个缓冲区永不释放、永不重新绑定。 */
    public boolean ensure() {
        if (ssbo != 0) return true;
        if (failed) return false;

        ssbo = glCreateBuffers();
        commandBuffer = glCreateBuffers();

        final int ssboBytes = MAX_INSTANCES * INSTANCE_BYTES;
        final int cmdBytes = MAX_COMMANDS * COMMAND_BYTES;

        glNamedBufferStorage(ssbo, ssboBytes, PERSISTENT_FLAGS);
        glNamedBufferStorage(commandBuffer, cmdBytes, PERSISTENT_FLAGS);

        ByteBuffer ssboMap = glMapNamedBufferRange(ssbo, 0L, ssboBytes, PERSISTENT_FLAGS, null);
        ByteBuffer cmdMap = glMapNamedBufferRange(commandBuffer, 0L, cmdBytes, PERSISTENT_FLAGS, null);
        if (ssboMap == null || cmdMap == null) {
            FMLLog.log.error("❌ 绘制缓冲映射失败（实例 {} / 命令 {}）", ssboMap != null, cmdMap != null);
            ssbo = 0;
            failed = true;
            return false;
        }

        ssboFloats = ssboMap.order(ByteOrder.nativeOrder()).asFloatBuffer();
        commandWriter = cmdMap.order(ByteOrder.nativeOrder()).asIntBuffer();

        // 注意：SSBO 是 indexed binding target（用 glBindBufferBase），
        // 而 GL_DRAW_INDIRECT_BUFFER **不是** indexed target，必须用普通 glBindBuffer。
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, ssbo);
        glBindBuffer(GL_DRAW_INDIRECT_BUFFER, commandBuffer);

        GlDebug.check("drawBuffers.ensure");
        FMLLog.log.info("🎯 绘制缓冲就绪：实例 {} / 命令 {}（持久映射，绑定一次）",
                MAX_INSTANCES, MAX_COMMANDS);
        return true;
    }

    public int writeInstance(Mat4 mv, SlashBladeTextureManager.TextureId texture) {
        return writeInstance(mv, texture, 1.0f);
    }

    public int writeInstance(Mat4 mv, SlashBladeTextureManager.TextureId texture, float alpha) {
        if (!ensure()) return -1;
        if (instanceCursor >= MAX_INSTANCES) instanceCursor = 0;

        final int index = instanceCursor++;
        final SlashBladeTextureManager textures = SlashBladeTextureManager.getInstance();

        final float layerW = Math.max(textures.layerWidth(), 1.0f);
        final float layerH = Math.max(textures.layerHeight(), 1.0f);

        ssboFloats.position(index * INSTANCE_FLOATS);
        ssboFloats.put(mv.m, 0, 16);                       // c0..c3：完整 MV
        ssboFloats.put(texture.width / layerW);            // u 缩放
        ssboFloats.put(texture.height / layerH);           // v 缩放
        ssboFloats.put((texture.width - 0.5f) / layerW);   // u 上限
        ssboFloats.put((texture.height - 0.5f) / layerH);  // v 上限
        ssboFloats.put(texture.layer);                     // layerAlpha.x = 层号
        ssboFloats.put(0.0f);                              // layerAlpha.y 保留
        ssboFloats.put(alpha);                             // layerAlpha.z = 透明度
        ssboFloats.put(0.0f);                              // layerAlpha.w 保留
        return index;
    }

    /** 为一组几何各写一条命令（映射区 memcpy），返回第一条命令的字节偏移。 */
    public int writeCommands(SlashBladeMeshes.Range[] ranges, int instanceIndex) {
        if (ranges == null || ranges.length == 0) return -1;
        if (commandCursor + ranges.length > MAX_COMMANDS) commandCursor = 0;

        final int start = commandCursor;
        commandWriter.position(start * COMMAND_INTS);
        for (SlashBladeMeshes.Range range : ranges) {
            commandWriter.put(range.indexCount());
            commandWriter.put(1);
            commandWriter.put(range.firstIndex());
            commandWriter.put(range.baseVertex());
            commandWriter.put(instanceIndex);
        }
        commandCursor += ranges.length;
        return start * COMMAND_BYTES;
    }

}