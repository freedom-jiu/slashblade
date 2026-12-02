package mods.flammpfeil.slashblade.client;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import java.io.InputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.BiFunction;
import java.util.List;
import java.util.Map;
import javax.vecmath.Matrix4f;
import mods.flammpfeil.slashblade.item.ItemSlashBlade;
import mods.flammpfeil.slashblade.Reference;
import net.minecraft.client.renderer.block.model.BuiltInModel;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.block.model.ItemCameraTransforms;
import net.minecraft.client.renderer.block.model.ItemOverrideList;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.item.Item;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.model.ICustomModelLoader;
import net.minecraftforge.client.model.IModel;
import org.apache.commons.lang3.tuple.Pair;
import static net.minecraftforge.fml.common.registry.ForgeRegistries.ITEMS;

/**
 * <b>模型加载与解析</b>：OBJ 解析、异步加载、缓存，
 * 外加两个 Forge 接入用的壳（{@link Loader} / {@link BuiltIn}）。
 *
 * <p>把它们收在一个文件里，是因为它们只服务同一件事：让 Forge 把物品交给我们的渲染器。
 * 拆成三个类时，"加载"这件事散在三个文件里，读起来要先跳三次。
 */
public final class SlashBladeModels {
    private static final int MAX_CACHE_SIZE = 100;
    private static final long CACHE_EXPIRE_MINUTES = 30;
    private static final float NORMAL_EXPAND_FACTOR = -1.05f;
    // ⭐ 模型文件基础路径（统一管理）
    /** classpath 上的模型目录：NBT 里只写 "blade/sange.obj"，这里补全成 assets 路径。 */
    public static final String MODEL_RESOURCE_BASE = "assets/flammpfeil.slashblade/models/item/";
    private static final Executor MODEL_LOADER_EXECUTOR =
        Executors.newVirtualThreadPerTaskExecutor();
    public static final SlashBladeModels INSTANCE = new SlashBladeModels();
    
    public final Cache<String, ModelData> loadedCache;
    public final Cache<String, CompletableFuture<ModelData>> loadingCache;

    private SlashBladeModels() {
        this.loadedCache = CacheBuilder.newBuilder()
                .maximumSize(MAX_CACHE_SIZE)
                .expireAfterAccess(CACHE_EXPIRE_MINUTES, TimeUnit.MINUTES)
                .build();
        this.loadingCache = CacheBuilder.newBuilder()
                .maximumSize(MAX_CACHE_SIZE)
                .expireAfterAccess(CACHE_EXPIRE_MINUTES, TimeUnit.MINUTES)
                .build();
    }


    /**
     * ⭐ 从JAR包资源文件夹加载模型（支持模组内嵌资源）
     * @param modelPath 相对 models/item/ 的路径（例如："blade/sange.obj"）
     * @return CompletableFuture<ModelData> 异步加载结果
     */
    public CompletableFuture<ModelData> loadModelFromResource(String modelPath) {
        // 部分路径，相对 models/item/ 无条件拼接（不接受第二种写法）
        final String resourcePath = MODEL_RESOURCE_BASE + modelPath;
        CompletableFuture<ModelData> newTask = CompletableFuture
            .supplyAsync(() -> {
                // 从类路径加载资源流
                try (InputStream inputStream = SlashBladeModels.class.getClassLoader().getResourceAsStream(resourcePath)) {
                    if (inputStream == null) {
                        throw new IOException("Resource not found: " + resourcePath);
                    }
                    
                    // 读取所有字节到内存
                    byte[] allBytes = inputStream.readAllBytes();
                    long fileSize = allBytes.length;
                    
                    if (fileSize > Integer.MAX_VALUE) {
                        throw new IOException("Model file too large: " + fileSize + " bytes");
                    }
                    
                    // 将字节数组包装为ByteBuffer（模拟MappedByteBuffer的行为）
                    ByteBuffer buffer = ByteBuffer.wrap(allBytes);
                    
                    int length = (int) fileSize;
                    float[] vertexData = new float[1024 * 3];
                    int vertexCount = 0;
                    int vertexCapacity = 1024;
                    float[] texCoordData = new float[1024 * 3];
                    int texCoordCount = 0;
                    int texCoordCapacity = 1024;
                    float[] normalData = new float[1024 * 3];
                    int normalCount = 0;
                    int normalCapacity = 1024;
                    Map<String, FaceGroup> groups = new ConcurrentHashMap<>();
                    // 组的<b>声明顺序</b>（ConcurrentHashMap 的迭代顺序是哈希序，不是 OBJ 顺序）。
                    // 上传时按这个顺序写，相邻的组在缓冲里才连续 —— 这是"刀身 + 鞘"能合并成
                    // 一条绘制命令的前提。
                    List<String> groupOrder = new ArrayList<>();
                    FaceGroup defaultGroup = new FaceGroup("default");
                    groups.put("default", defaultGroup);
                    groupOrder.add("default");
                    FaceGroup currentGroup = defaultGroup;

                    BiFunction<ByteBuffer, int[], String> extractString = (buf, range) -> {
                        int start = range[0];
                        int len = range[1];
                        byte[] bytes = new byte[len];
                        buf.position(start);
                        buf.get(bytes, 0, len);
                        return new String(bytes, StandardCharsets.UTF_8);
                    };
                    
                    for (int i = 0; i < length; ) {
                        while (i < length && buffer.get(i) <= ' ') i++;
                        if (i >= length) break;
                        byte firstChar = buffer.get(i);
                        if (firstChar == '#') {
                            while (i < length && buffer.get(i) != '\n') i++;
                            if (i < length) i++;
                            continue;
                        }
                        int lineStart = i;
                        while (i < length && buffer.get(i) != '\n') i++;
                        int lineEnd = i;
                        if (i < length) i++;
                        if (firstChar == 'v') {
                            if (lineEnd - lineStart > 1) {
                                byte secondChar = buffer.get(lineStart + 1);
                                int pos = lineStart + 2;
                                if (secondChar == 't') {
                                    pos++;
                                    while (pos < lineEnd && buffer.get(pos) == ' ') pos++;
                                    int endU = pos;
                                    while (endU < lineEnd && buffer.get(endU) != ' ') endU++;
                                    float u = Float.parseFloat(extractString.apply(buffer, new int[]{pos, endU - pos}));
                                    pos = endU + 1;
                                    float v = 0F;
                                    if (pos < lineEnd) {
                                        while (pos < lineEnd && buffer.get(pos) == ' ') pos++;
                                        if (pos < lineEnd) {
                                            int endV = pos;
                                            while (endV < lineEnd && buffer.get(endV) != ' ') endV++;
                                            v = Float.parseFloat(extractString.apply(buffer, new int[]{pos, endV - pos}));
                                        }
                                    }
                                    if (texCoordCapacity <= texCoordCount) {
                                        int newCapacity = Math.max(texCoordCapacity << 1, texCoordCount + 1);
                                        float[] newArray = new float[newCapacity * 3];
                                        System.arraycopy(texCoordData, 0, newArray, 0, texCoordData.length);
                                        texCoordData = newArray;
                                        texCoordCapacity = newCapacity;
                                    }
                                    int tcBaseIdx = texCoordCount * 3;
                                    texCoordData[tcBaseIdx] = u;
                                    texCoordData[tcBaseIdx + 1] = v;
                                    texCoordData[tcBaseIdx + 2] = 1F - v;
                                    texCoordCount++;
                                } else if (secondChar == 'n') {
                                    pos++;
                                    while (pos < lineEnd && buffer.get(pos) == ' ') pos++;
                                    int endX = pos;
                                    while (endX < lineEnd && buffer.get(endX) != ' ') endX++;
                                    float x = Float.parseFloat(extractString.apply(buffer, new int[]{pos, endX - pos}));
                                    pos = endX + 1;
                                    while (pos < lineEnd && buffer.get(pos) == ' ') pos++;
                                    int endY = pos;
                                    while (endY < lineEnd && buffer.get(endY) != ' ') endY++;
                                    float y = Float.parseFloat(extractString.apply(buffer, new int[]{pos, endY - pos}));
                                    pos = endY + 1;
                                    while (pos < lineEnd && buffer.get(pos) == ' ') pos++;
                                    float z = Float.parseFloat(extractString.apply(buffer, new int[]{pos, lineEnd - pos}));
                                    if (normalCapacity <= normalCount) {
                                        int newCapacity = Math.max(normalCapacity << 1, normalCount + 1);
                                        float[] newArray = new float[newCapacity * 3];
                                        System.arraycopy(normalData, 0, newArray, 0, normalData.length);
                                        normalData = newArray;
                                        normalCapacity = newCapacity;
                                    }
                                    int nBaseIdx = normalCount * 3;
                                    normalData[nBaseIdx] = x * NORMAL_EXPAND_FACTOR;
                                    normalData[nBaseIdx + 1] = y * NORMAL_EXPAND_FACTOR;
                                    normalData[nBaseIdx + 2] = z * NORMAL_EXPAND_FACTOR;
                                    normalCount++;
                                } else {
                                    while (pos < lineEnd && buffer.get(pos) == ' ') pos++;
                                    int endX = pos;
                                    while (endX < lineEnd && buffer.get(endX) != ' ') endX++;
                                    float x = Float.parseFloat(extractString.apply(buffer, new int[]{pos, endX - pos}));
                                    pos = endX + 1;
                                    while (pos < lineEnd && buffer.get(pos) == ' ') pos++;
                                    int endY = pos;
                                    while (endY < lineEnd && buffer.get(endY) != ' ') endY++;
                                    float y = Float.parseFloat(extractString.apply(buffer, new int[]{pos, endY - pos}));
                                    pos = endY + 1;
                                    while (pos < lineEnd && buffer.get(pos) == ' ') pos++;
                                    float z = Float.parseFloat(extractString.apply(buffer, new int[]{pos, lineEnd - pos}));
                                    if (vertexCapacity <= vertexCount) {
                                        int newCapacity = Math.max(vertexCapacity << 1, vertexCount + 1);
                                        float[] newArray = new float[newCapacity * 3];
                                        System.arraycopy(vertexData, 0, newArray, 0, vertexData.length);
                                        vertexData = newArray;
                                        vertexCapacity = newCapacity;
                                    }
                                    int vBaseIdx = vertexCount * 3;
                                    vertexData[vBaseIdx] = x;
                                    vertexData[vBaseIdx + 1] = y;
                                    vertexData[vBaseIdx + 2] = z;
                                    vertexCount++;
                                }
                            }
                        } else if (firstChar == 'f') {
                            int[] vertexIndices = new int[3];
                            int[] texCoordIndices = new int[3];
                            int[] normalIndices = new int[3];
                            int faceVertexCount = 0;
                            int pos = lineStart + 1;
                            while (pos < lineEnd && faceVertexCount < 3) {
                                while (pos < lineEnd && buffer.get(pos) == ' ') pos++;
                                if (pos >= lineEnd) break;
                                int endToken = pos;
                                while (endToken < lineEnd && buffer.get(endToken) != ' ' && buffer.get(endToken) != '\n') endToken++;
                                String token = extractString.apply(buffer, new int[]{pos, endToken - pos});
                                String[] parts = token.split("/");
                                vertexIndices[faceVertexCount] = Integer.parseInt(parts[0]) - 1;
                                if (parts.length > 1 && !parts[1].isEmpty()) {
                                    texCoordIndices[faceVertexCount] = Integer.parseInt(parts[1]) - 1;
                                } else {
                                    texCoordIndices[faceVertexCount] = -1;
                                }
                                if (parts.length > 2 && !parts[2].isEmpty()) {
                                    normalIndices[faceVertexCount] = Integer.parseInt(parts[2]) - 1;
                                } else {
                                    normalIndices[faceVertexCount] = -1;
                                }
                                faceVertexCount++;
                                pos = endToken;
                            }
                            if (faceVertexCount == 3) {
                                Face face = new Face(vertexIndices, texCoordIndices, normalIndices);
                                currentGroup.faces.add(face);
                            }
                        } else if (firstChar == 'g' || firstChar == 'o') {
                            int pos = lineStart + 1;
                            while (pos < lineEnd && buffer.get(pos) == ' ') pos++;
                            if (pos < lineEnd) {
                                String groupName = extractString.apply(buffer, new int[]{pos, lineEnd - pos}).trim();
                                FaceGroup group = groups.get(groupName);
                                if (group == null) {
                                    group = new FaceGroup(groupName);
                                    groups.put(groupName, group);
                                    groupOrder.add(groupName);      // 只记第一次出现的位置
                                }
                                currentGroup = group;
                            }
                        }
                    }
                    return new ModelData(
                        modelPath,
                        Arrays.copyOf(vertexData, vertexCount * 3),
                        Arrays.copyOf(texCoordData, texCoordCount * 3),
                        Arrays.copyOf(normalData, normalCount * 3),
                        groups,
                        groupOrder
                    );
                } catch (IOException e) {
                    throw new CompletionException("Failed to load model from resource: " + modelPath, e);
                }
            }, MODEL_LOADER_EXECUTOR)
            .whenComplete((model, throwable) -> {
                if (throwable == null && model != null && model.vertices().length > 0) {
                    for (FaceGroup g : model.groups().values()) {
                        if (!g.faces.isEmpty()) {
                            loadedCache.put(modelPath, model);
                            break;
                        }
                    }
                }
                loadingCache.invalidate(modelPath);
            });
        loadingCache.put(modelPath, newTask);
        return newTask;
    }

    /**
     * @param groups     组名 → 面（用 {@code ConcurrentHashMap} 是为了并行构建）
     * @param groupOrder 组在 OBJ 里<b>声明的顺序</b>；上传按它来，保证相邻组在缓冲里连续
     */
    public record ModelData(
        String path,
        float[] vertices,
        float[] texCoords,
        float[] normals,
        Map<String, FaceGroup> groups,
        List<String> groupOrder
    ) {}

    public record Face(
        int[] vertexIndices,
        int[] textureCoordIndices,
        int[] normalIndices
    ) {}

    public static class FaceGroup {
        public final String name;
        public final List<Face> faces = new ArrayList<>();
        public FaceGroup(String name) { 
            this.name = name; 
        }
    }

    // ================= Forge 接入（原 ModelLoader / BuiltInModel） =================

    public static final class Loader implements ICustomModelLoader {
    
        public static final Loader INSTANCE = new Loader();
    
        /** 单例：构造器私有，外面只能拿 INSTANCE。 */
        private Loader() {}
    
        @Override
        public boolean accepts(ResourceLocation modelLocation) {
            // 只认本模组命名空间，免得抢走别人的同名物品
            if (!Reference.MOD_ID.equals(modelLocation.getNamespace())) {
                return false;
            }
            // 拿去物品注册表反查
            Item item = ITEMS.getValue(new ResourceLocation(Reference.MOD_ID, modelLocation.getPath()));
            // 查不到返回 null，instanceof 对 null 恒为 false；是拔刀剑物品就接管
            return item instanceof ItemSlashBlade;
        }
    
        @Override
        public IModel loadModel(ResourceLocation modelLocation) {
            // IModel 只有 bake 一个抽象方法，直接给个 lambda
            return (state, format, getter) -> new BuiltIn();
        }
    
        @Override
        public void onResourceManagerReload(IResourceManager resourceManager) {
            // 没有需要失效的缓存
        }
    }

    public static final class BuiltIn extends BuiltInModel {
    
        /** 最近一次渲染的视角。由 handlePerspective 写入，紧接着被 renderByItem 读取。 */
        public static ItemCameraTransforms.TransformType CURRENT = ItemCameraTransforms.TransformType.GUI;
    
        public BuiltIn() {
            super(ItemCameraTransforms.DEFAULT, ItemOverrideList.NONE);
        }
    
        @Override
        public Pair<? extends IBakedModel, Matrix4f> handlePerspective(ItemCameraTransforms.TransformType type) {
            CURRENT = type;
            return super.handlePerspective(type);
        }

        @Override
        public boolean isGui3d() {
            return false;
        }
    }
}