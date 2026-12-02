package mods.flammpfeil.slashblade.client;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import mods.flammpfeil.slashblade.client.render.gl.GlDebug;
import net.minecraft.client.Minecraft;
import net.minecraftforge.fml.common.FMLLog;
import org.lwjgl.BufferUtils;
import org.lwjgl.stb.STBImage;
import org.lwjgl.system.MemoryStack;

import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.lwjgl.opengl.GL11C.GL_NEAREST;
import static org.lwjgl.opengl.GL11C.GL_RGBA;
import static org.lwjgl.opengl.GL11C.GL_RGBA8;
import static org.lwjgl.opengl.GL11C.GL_TEXTURE_MAG_FILTER;
import static org.lwjgl.opengl.GL11C.GL_TEXTURE_MIN_FILTER;
import static org.lwjgl.opengl.GL11C.GL_TEXTURE_WRAP_S;
import static org.lwjgl.opengl.GL11C.GL_TEXTURE_WRAP_T;
import static org.lwjgl.opengl.GL11C.GL_UNSIGNED_BYTE;
import static org.lwjgl.opengl.GL11C.glDeleteTextures;
import static org.lwjgl.opengl.GL12C.GL_CLAMP_TO_EDGE;
import static org.lwjgl.opengl.GL30C.GL_TEXTURE_2D_ARRAY;
import static org.lwjgl.opengl.GL43C.glCopyImageSubData;
import static org.lwjgl.opengl.GL44C.glClearTexImage;
import static org.lwjgl.opengl.GL45C.glBindTextureUnit;
import static org.lwjgl.opengl.GL45C.glCreateTextures;
import static org.lwjgl.opengl.GL45C.glTextureParameteri;
import static org.lwjgl.opengl.GL45C.glTextureStorage3D;
import static org.lwjgl.opengl.GL45C.glTextureSubImage3D;

public class SlashBladeTextureManager {

    public static final String TEXTURE_RESOURCE_BASE = "assets/flammpfeil.slashblade/textures/items/";
    private static final int MAX_CACHE_SIZE = 200;
    private static final long CACHE_EXPIRE_MINUTES = 10;

    /** 层尺寸 / 层数的增长下限，避免第一张小贴图把数组定得太死、后面每来一张就重建。 */
    private static final int MIN_LAYER_SIZE = 64;
    private static final int MIN_LAYER_CAPACITY = 8;

    /**
     * 一张贴图在纹理数组里的位置。
     *
     * <p>只存「层号 + 原始尺寸」，<b>不存 uv 缩放</b>：数组变大时层尺寸会变，
     * 缩放在每次写实例时按「原始尺寸 / 当前层尺寸」现算，永远正确。
     */
    public static final class TextureId {
        public final int layer;
        public final int width;
        public final int height;
        TextureId(int layer, int width, int height) {
            this.layer = layer;
            this.width = width;
            this.height = height;
        }
    }

    private static final SlashBladeTextureManager INSTANCE = new SlashBladeTextureManager();
    public static SlashBladeTextureManager getInstance() { return INSTANCE; }

    public final Cache<String, TextureId> textureIdCache;
    public final Cache<String, CompletableFuture<TextureId>> loadingTextureCache;

    private int arrayTexture;
    private int layerCapacity;
    private int layerWidth;
    private int layerHeight;
    private int nextLayer;

    private SlashBladeTextureManager() {
        this.textureIdCache = CacheBuilder.newBuilder()
                .maximumSize(MAX_CACHE_SIZE)
                .expireAfterAccess(CACHE_EXPIRE_MINUTES, TimeUnit.MINUTES)
                .build();
        this.loadingTextureCache = CacheBuilder.newBuilder()
                .maximumSize(MAX_CACHE_SIZE)
                .expireAfterAccess(CACHE_EXPIRE_MINUTES, TimeUnit.MINUTES)
                .build();
    }

    public int layerWidth() { return layerWidth; }
    public int layerHeight() { return layerHeight; }

    /** 把像素传进纹理数组的下一层。必须在渲染线程调用。 */
    private TextureId upload(int width, int height, ByteBuffer pixels) {
        ensureArray(width, height);
        final int layer = nextLayer++;
        glTextureSubImage3D(arrayTexture, 0,
                0, 0, layer,                // xoffset / yoffset / zoffset(= 层号)
                width, height, 1,
                GL_RGBA, GL_UNSIGNED_BYTE, pixels);
        GlDebug.check("texture.upload layer=" + layer);
        return new TextureId(layer, width, height);
    }

    /** 保证数组至少装得下 {@code width × height} 的一层、且还有空层可用。需要时重建并整块拷旧层。 */
    private void ensureArray(int width, int height) {
        final int needWidth = Math.max(layerWidth, width);
        final int needHeight = Math.max(layerHeight, height);
        final boolean needCapacity = nextLayer >= layerCapacity;

        if (arrayTexture != 0
                && needWidth == layerWidth && needHeight == layerHeight && !needCapacity) {
            return;
        }

        final int newWidth = Math.max(needWidth, MIN_LAYER_SIZE);
        final int newHeight = Math.max(needHeight, MIN_LAYER_SIZE);
        int newCapacity = Math.max(layerCapacity, MIN_LAYER_CAPACITY);
        while (newCapacity < nextLayer + 1) newCapacity <<= 1;

        final int texture = glCreateTextures(GL_TEXTURE_2D_ARRAY);
        // 只有 1 级 mip，过滤器必须是非 mipmap 的，否则贴图 incomplete 会采样成黑色
        glTextureParameteri(texture, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glTextureParameteri(texture, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        glTextureParameteri(texture, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTextureParameteri(texture, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        glTextureStorage3D(texture, 1, GL_RGBA8, newWidth, newHeight, newCapacity);
        // 层里超出"原始尺寸"的部分是未定义内容；清成全透明，UV 万一越界也只是被 discard
        glClearTexImage(texture, 0, GL_RGBA, GL_UNSIGNED_BYTE, (ByteBuffer) null);

        if (arrayTexture != 0) {
            final int copyLayers = Math.min(nextLayer, newCapacity);
            if (copyLayers > 0) {
                // 整块 3D 拷贝：新旧层都从 (0,0,0) 起，一次调用拷完所有层
                glCopyImageSubData(arrayTexture, GL_TEXTURE_2D_ARRAY, 0, 0, 0, 0,
                        texture, GL_TEXTURE_2D_ARRAY, 0, 0, 0, 0,
                        Math.min(layerWidth, newWidth), Math.min(layerHeight, newHeight), copyLayers);
            }
            glDeleteTextures(arrayTexture);
        }

        arrayTexture = texture;
        layerWidth = newWidth;
        layerHeight = newHeight;
        layerCapacity = newCapacity;
        // 只有这里需要绑定：整帧绘制期间采样器一直指向第 0 单元的数组绑定点
        glBindTextureUnit(0, arrayTexture);

        GlDebug.check("texture.ensureArray " + newWidth + "x" + newHeight);
        FMLLog.log.info("🧶 纹理数组就绪：{}x{} × {} 层（已用 {}）",
                newWidth, newHeight, newCapacity, nextLayer);
    }

    /** 加载失败/未找到时的占位图：纯洋红，一眼能看出是路径写错了。 */
    private TextureId createFallback() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer buffer = stack.malloc(4);
            buffer.put((byte) 0xFF).put((byte) 0x00).put((byte) 0xFF).put((byte) 0xFF);
            buffer.flip();
            return upload(1, 1, buffer);
        }
    }

    /**
     * 从 classpath 加载一张贴图：解码在线程池里做、上传在渲染线程做。
     *
     * @param texturePath 相对 textures/items/ 的路径（例如 "blade/sange.png"）
     */
    public CompletableFuture<TextureId> loadTextureFromResource(String texturePath) {
        final String resourcePath = TEXTURE_RESOURCE_BASE + texturePath;

        CompletableFuture<TextureId> task = CompletableFuture
            .supplyAsync(() -> {
                try (MemoryStack stack = MemoryStack.stackPush()) {
                    InputStream inputStream = SlashBladeTextureManager.class.getClassLoader().getResourceAsStream(resourcePath);
                    if (inputStream == null) {
                        FMLLog.log.warn("⚠️ Texture resource not found: {}", resourcePath);
                        return null;
                    }

                    byte[] imageBytes = inputStream.readAllBytes();
                    ByteBuffer imageBuffer = BufferUtils.createByteBuffer(imageBytes.length);
                    imageBuffer.put(imageBytes);
                    imageBuffer.flip();

                    IntBuffer w = stack.mallocInt(1), h = stack.mallocInt(1);
                    ByteBuffer pixels = STBImage.stbi_load_from_memory(imageBuffer, w, h, stack.mallocInt(1), 4);
                    return pixels != null ? new Object[]{pixels, w.get(0), h.get(0)} : null;
                } catch (Exception e) {
                    FMLLog.log.error("❌ Failed to load texture from resource: {}", resourcePath, e);
                    return null;
                }
            })
            .thenApplyAsync(data -> {
                if (data == null) return createFallback();

                ByteBuffer pixels = (ByteBuffer) data[0];
                try {
                    int w = (int) data[1];
                    int h = (int) data[2];
                    TextureId id = upload(w, h, pixels);
                    FMLLog.log.info("🖼️ Texture uploaded: {} ({}x{}) → layer {} (层尺寸 {}x{})",
                            resourcePath, w, h, id.layer, layerWidth, layerHeight);
                    return id;
                } catch (Exception e) {
                    FMLLog.log.error("❌ Texture upload error: {}", resourcePath, e);
                    return createFallback();
                } finally {
                    STBImage.stbi_image_free(pixels);
                }
            }, Minecraft.getMinecraft()::addScheduledTask)
            .whenComplete((result, ex) -> {
                if (ex != null) {
                    FMLLog.log.error("Texture loading error: {}", resourcePath, ex);
                }
                if (result != null) textureIdCache.put(texturePath, result);
                loadingTextureCache.invalidate(texturePath);
            });

        loadingTextureCache.put(texturePath, task);
        return task;
    }
}