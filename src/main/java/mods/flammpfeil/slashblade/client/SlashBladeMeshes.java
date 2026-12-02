package mods.flammpfeil.slashblade.client;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.Arrays;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.HashMap;
import java.util.Map;
import java.util.Queue;
import mods.flammpfeil.slashblade.client.render.gl.GlDebug;
import net.minecraftforge.fml.common.FMLLog;
import static java.util.concurrent.TimeUnit.MINUTES;
import static org.lwjgl.opengl.GL11C.GL_FLOAT;
import static org.lwjgl.opengl.GL30C.GL_MAP_WRITE_BIT;
import static org.lwjgl.opengl.GL44C.GL_MAP_COHERENT_BIT;
import static org.lwjgl.opengl.GL44C.GL_MAP_PERSISTENT_BIT;
import static org.lwjgl.opengl.GL45C.glCreateBuffers;
import static org.lwjgl.opengl.GL45C.glCreateVertexArrays;
import static org.lwjgl.opengl.GL45C.glEnableVertexArrayAttrib;
import static org.lwjgl.opengl.GL45C.glMapNamedBufferRange;
import static org.lwjgl.opengl.GL45C.glNamedBufferStorage;
import static org.lwjgl.opengl.GL45C.glVertexArrayAttribBinding;
import static org.lwjgl.opengl.GL45C.glVertexArrayAttribFormat;
import static org.lwjgl.opengl.GL45C.glVertexArrayElementBuffer;
import static org.lwjgl.opengl.GL45C.glVertexArrayVertexBuffer;

/**
 * <b>全局网格池 + 几何上传</b>：整个模组只用 1 个 VAO / 1 个 VBO / 1 个 EBO，
 * 并且负责把 OBJ 的组焊接后写进去、把 {@code modelPath#group -> Range} 缓存下来。
 *
 * <p>这两件事合成一个类，是因为它们共享同一份游标状态：uploadGroup 读焊接池的 SoA 数组，
 * append 把结果写进映射区并产出 Range，缓存再拿 Range 存起来。拆成两个类只会互相暴露内部字段。
 */
public final class SlashBladeMeshes {

    /**
     * 顶点容量 64 MB ≈ 200 万顶点（焊接后一个模型约 1900 顶点，够 1000 个模型）。
     *
     * <p>一次开够，而不是"满了再重建"：重建会让所有 {@link Range} 的偏移全部失效，
     * 得把已缓存的区间整体作废重来，那一帧会明显卡一下。
     */
    private static final int VERTEX_CAPACITY = 64 * 1024 * 1024;
    /** 索引容量 32 MB ≈ 800 万索引。 */
    private static final int INDEX_CAPACITY = 32 * 1024 * 1024;

    private static final int PERSISTENT_FLAGS =
            GL_MAP_WRITE_BIT | GL_MAP_PERSISTENT_BIT | GL_MAP_COHERENT_BIT;

    /** 顶点步长：8 个 float。 */
    private static final int STRIDE = 32;
    private static final int FLOATS_PER_VERTEX = 8;

    private static final SlashBladeMeshes INSTANCE = new SlashBladeMeshes();
    public static SlashBladeMeshes getInstance() { return INSTANCE; }

    private int vao = 0;
    private int vbo = 0;
    private int ebo = 0;

    private FloatBuffer vertexWriter;   // 持久映射，永久保留
    private IntBuffer indexWriter;

    private int vertexCount;            // 已用顶点数（全局）
    private int indexCount;             // 已用索引数（全局）
    private boolean failed = false;

    private SlashBladeMeshes() {}

    public int vao() { return vao; }
    public int usedVertexCount() { return vertexCount; }
    public int usedIndexCount() { return indexCount; }

    /** 第一次用到时创建；之后直接返回。失败只记一次日志、不再重试。 */
    public boolean ensure() {
        if (vao != 0) return true;
        if (failed) return false;

        vao = glCreateVertexArrays();
        vbo = glCreateBuffers();
        ebo = glCreateBuffers();

        glNamedBufferStorage(vbo, VERTEX_CAPACITY, PERSISTENT_FLAGS);
        glNamedBufferStorage(ebo, INDEX_CAPACITY, PERSISTENT_FLAGS);

        var vertexMap = glMapNamedBufferRange(vbo, 0L, VERTEX_CAPACITY, PERSISTENT_FLAGS, null);
        var indexMap = glMapNamedBufferRange(ebo, 0L, INDEX_CAPACITY, PERSISTENT_FLAGS, null);
        if (vertexMap == null || indexMap == null) {
            FMLLog.log.error("❌ 网格池映射失败（顶点映射 {} / 索引映射 {}）",
                    vertexMap != null, indexMap != null);
            // 必须把 vao 归零：否则下次 ensure() 会以为已经就绪，直接返回 true 而映射是 null
            vao = 0;
            failed = true;
            return false;
        }
        vertexWriter = vertexMap.order(ByteOrder.nativeOrder()).asFloatBuffer();
        indexWriter = indexMap.order(ByteOrder.nativeOrder()).asIntBuffer();

        // 属性布局只在这里定义一次：0 = pos(3f@0) / 8 = uv(2f@12) / 2 = normal(3f@20)，步长 32
        glVertexArrayVertexBuffer(vao, 0, vbo, 0L, STRIDE);
        glVertexArrayElementBuffer(vao, ebo);

        glEnableVertexArrayAttrib(vao, 0);
        glVertexArrayAttribFormat(vao, 0, 3, GL_FLOAT, false, 0);
        glVertexArrayAttribBinding(vao, 0, 0);

        glEnableVertexArrayAttrib(vao, 8);
        glVertexArrayAttribFormat(vao, 8, 2, GL_FLOAT, false, 12);
        glVertexArrayAttribBinding(vao, 8, 0);

        glEnableVertexArrayAttrib(vao, 2);
        glVertexArrayAttribFormat(vao, 2, 3, GL_FLOAT, false, 20);
        glVertexArrayAttribBinding(vao, 2, 0);

        GlDebug.check("arena.ensure");
        logCapabilities();
        return true;
    }

    /**
     * 只打一次的能力清单：判断哪些"先进技术"在这台机器上真的能用。
     *
     * <p>注意 {@code ARB_bindless_texture} 单看是<b>骗人</b>的：本机驱动报了它，
     * 却没有 {@code ARB_gpu_shader_int64}，而 GLSL 里把句柄变成采样器必须用
     * {@code sampler2D(uint64_t)} —— 缺 64 位整型，句柄拿到了也用不了。
     * 所以要两个一起看，{@code bindless} 才真正可用。
     */
    private static void logCapabilities() {
        var caps = org.lwjgl.opengl.GL.getCapabilities();
        int maxTex = org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL11C.GL_MAX_TEXTURE_SIZE);
        int maxLayers = org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL30C.GL_MAX_ARRAY_TEXTURE_LAYERS);

        FMLLog.log.info("🧱 网格池就绪：单 VAO，顶点 {} MB / 索引 {} MB", VERTEX_CAPACITY >> 20, INDEX_CAPACITY >> 20);
        FMLLog.log.info("🔎 GL 能力：bindless={}+int64={} | spirv={} | drawID/baseInstance={} | maxTex={} | maxArrayLayers={}",
                caps.GL_ARB_bindless_texture,
                caps.GL_ARB_gpu_shader_int64,
                caps.GL_ARB_gl_spirv,
                caps.GL_ARB_shader_draw_parameters,
                maxTex, maxLayers);
    }

    /**
     * 一段几何在全局缓冲里的位置。
     *
     * @param firstIndex 在全局 EBO 里的起始<b>索引下标</b>（不是字节；GL 会对它乘 size-of-type）
     * @param indexCount 索引数量
     * @param baseVertex <b>恒为 0</b>（索引里已经是全局绝对下标）；保留这个字段只为不动绘制调用
     */
    public record Range(int firstIndex, int indexCount, int baseVertex) {}

    /**
     * 把一批几何追加到全局缓冲，返回每个组的<b>全局</b>区间。
     * 只在上传时调用一次（之后靠缓存），不在渲染热路径上。
     *
     * @param localRanges 每组在<b>本批</b>里的区间（firstIndex 是批内下标，baseVertex 固定 0）
     */
    public Map<String, Range> append(SlashBladeMeshes.PooledVertexHashMap verts,
                                     SlashBladeMeshes.PooledIntList indices,
                                     Map<String, Range> localRanges) {
        if (!ensure()) return null;

        final int newVertices = verts.size();
        final int newIndices = indices.size;
        final long needVertices = (long) vertexCount + newVertices;
        final long needIndices = (long) indexCount + newIndices;

        if (needVertices * STRIDE > VERTEX_CAPACITY || needIndices * 4L > INDEX_CAPACITY) {
            FMLLog.log.error("❌ 网格池容量不足：顶点 {}/{}，索引 {}/{}",
                    needVertices, VERTEX_CAPACITY / STRIDE, needIndices, INDEX_CAPACITY / 4);
            return null;
        }

        final int baseVertex = vertexCount;
        final int firstIndexBase = indexCount;

        // 顶点：SoA → 交错写入映射区，每顶点一次 put
        final float[] v = new float[FLOATS_PER_VERTEX];
        int cursor = vertexCount * FLOATS_PER_VERTEX;
        for (int i = 0; i < newVertices; i++) {
            v[0] = verts.x[i];
            v[1] = verts.y[i];
            v[2] = verts.z[i];
            v[3] = verts.u[i];
            v[4] = verts.v[i];
            v[5] = verts.nx[i];
            v[6] = verts.ny[i];
            v[7] = verts.nz[i];
            vertexWriter.position(cursor);
            vertexWriter.put(v, 0, FLOATS_PER_VERTEX);
            cursor += FLOATS_PER_VERTEX;
        }

        // 索引：直接写成<b>全局绝对下标</b>，baseVertex 恒为 0。
        //
        // 为什么不再用「局部下标 + baseVertex」：那样每段区间都绑定自己的 baseVertex，
        // 相邻两段（比如 blade 和 sheath）永远合不成一段，画"刀身 + 鞘"就得多一条命令。
        // 写成绝对下标之后，只要两段在缓冲区里相邻，就是一段更长的连续区间 —— 零复制。
        final int[] localIndices = indices.data;
        for (int i = 0; i < newIndices; i++) {
            indexWriter.put(indexCount + i, localIndices[i] + baseVertex);
        }

        vertexCount += newVertices;
        indexCount += newIndices;

        Map<String, Range> result = new HashMap<>(localRanges.size());
        for (Map.Entry<String, Range> entry : localRanges.entrySet()) {
            Range local = entry.getValue();
            // baseVertex 恒为 0：索引里已经是绝对下标了
            result.put(entry.getKey(),
                    new Range(firstIndexBase + local.firstIndex(), local.indexCount(), 0));
        }
        return result;
    }

    // ================= 几何上传与缓存（原 VBO 管理器） =================

    private static final int MAX_POOL_SIZE = 50;
    private static final int DEFAULT_INITIAL_CAPACITY = 2048;
    private static final ThreadLocal<VertexDataPool> THREAD_LOCAL_POOL =
        ThreadLocal.withInitial(VertexDataPool::new);

    /**
     * 缓存：{@code 模型路径#组名} → 这个组在全局网格池里的区间。
     *
     * <p><b>一个组只上传一次。</b>以前缓存键是「模型路径#组名1,组名2」，于是「只要刀身」和
     * 「刀身 + 鞘」会各自把刀身顶点往池子里再传一遍 —— 状态组合越多，同一份几何的副本越多。
     * 现在按单个组缓存，几何与「这一帧要画哪些部件」彻底解耦：要画什么，
     * 只是把已有的区间挑出来组合成命令，不再复制顶点。
     *
     * <p>区间指向全局网格池（{@link SlashBladeMeshes}），所以<b>本缓存不持有任何 GL 资源</b>，
     * 淘汰时什么都不用删。
     */
    public final Cache<String, PartGeometry> geometryCache = CacheBuilder.newBuilder()
        .maximumSize(500)
        .expireAfterAccess(10, MINUTES)
        .build();

    /**
     * 取某个组（= 某个部件）。
     *
     * <p>第一次碰到一个模型时，会把它的<b>所有组按 OBJ 声明顺序</b>一次性传完。
     * 顺序决定它们在全局缓冲里的位置 —— 相邻的组（比如 {@code blade} 和 {@code sheath}）
     * 因此是一段连续区间，画"刀身 + 鞘"可以用<b>一条</b>绘制命令，不用复制任何数据。
     * 之后取任何组都只是查缓存。
     *
     * @return {@code null} 表示网格池还没就绪或容量不足，下一帧再试；
     *         非 {@code null} 但 {@code range == null} 表示这个模型压根没有这个组
     *         （已经记住，不会每帧重传）
     */
    public PartGeometry part(SlashBladeModels.ModelData model, String modelPath, String group) {
        final String key = modelPath + '#' + group;
        PartGeometry cached = geometryCache.getIfPresent(key);
        if (cached != null) return cached;

        if (!uploadModel(model, modelPath)) return null;      // 池子没就绪，下一帧再试

        cached = geometryCache.getIfPresent(key);
        if (cached != null) return cached;

        final PartGeometry missing = new PartGeometry(null);
        geometryCache.put(key, missing);
        return missing;
    }

    /** 按 OBJ 声明顺序把这个模型的所有组传完；返回 {@code false} 表示池子没就绪。 */
    private boolean uploadModel(SlashBladeModels.ModelData model, String modelPath) {
        for (String name : model.groupOrder()) {
            if (!uploadGroup(model, modelPath, name)) return false;
        }
        return true;
    }

    /** 传一个组。幂等：已经缓存过直接返回 {@code true}。 */
    private boolean uploadGroup(SlashBladeModels.ModelData model, String modelPath, String group) {
        final String key = modelPath + '#' + group;
        if (geometryCache.getIfPresent(key) != null) return true;

        SlashBladeModels.FaceGroup faceGroup = model.groups().get(group);
        if (faceGroup == null || faceGroup.faces.isEmpty()) {
            geometryCache.put(key, new PartGeometry(null));
            return true;
        }

        final int estimatedVertices = faceGroup.faces.size() * 3;
        VertexDataPool pool = THREAD_LOCAL_POOL.get();
        PooledVertexHashMap vertexHashMap = pool.borrowMap(estimatedVertices);
        PooledIntList indices = pool.borrowList(estimatedVertices);

        try {
            int indexPointer = 0;
            for (SlashBladeModels.Face face : faceGroup.faces) {
                final int[] vi = face.vertexIndices();
                final int[] ti = face.textureCoordIndices();
                final int[] ni = face.normalIndices();
                for (int i = 0; i < vi.length; i++) {
                    indices.add(vertexHashMap.getOrAdd(vi[i], ti[i], ni[i],
                            model.vertices(), model.texCoords(), model.normals()));
                    indexPointer++;
                }
            }

            if (indexPointer == 0) {
                geometryCache.put(key, new PartGeometry(null));
                return true;
            }

            Map<String, SlashBladeMeshes.Range> localRanges = new HashMap<>(1);
            localRanges.put(group, new SlashBladeMeshes.Range(0, indexPointer, 0));

            Map<String, SlashBladeMeshes.Range> global =
                    SlashBladeMeshes.getInstance().append(vertexHashMap, indices, localRanges);
            if (global == null) return false;     // 池子没就绪或容量不足，下一帧再试

            geometryCache.put(key, new PartGeometry(global.get(group)));
            return true;
        } finally {
            if (vertexHashMap != null) {
                vertexHashMap.reset();
                if (pool.availableMaps.size() < MAX_POOL_SIZE) {
                    pool.availableMaps.offer(vertexHashMap);
                }
            }
            if (indices != null) {
                indices.reset();
                if (pool.availableLists.size() < MAX_POOL_SIZE) {
                    pool.availableLists.offer(indices);
                }
            }
        }
    }

    /**
     * 一个组在全局网格池里的位置。**不持有任何 GL 资源** —— 几何在池里，
     * 绘制命令每帧由 {@link mods.flammpfeil.slashblade.client.render.gl.SlashBladeDrawBuffers} 现写。
     */
    public static final class PartGeometry {
        /** {@code null} = 这个模型没有这个组。 */
        public final SlashBladeMeshes.Range range;

        PartGeometry(SlashBladeMeshes.Range range) {
            this.range = range;
        }
    }

    public static class VertexDataPool {
        private final Queue<PooledVertexHashMap> availableMaps = new ConcurrentLinkedQueue<>();
        private final Queue<PooledIntList> availableLists = new ConcurrentLinkedQueue<>();
        
        public PooledVertexHashMap borrowMap(int expectedSize) {
            PooledVertexHashMap map = availableMaps.poll();
            if (map != null) {
                map.ensureCapacity(expectedSize);
                map.reset();
                return map;
            }
            return new PooledVertexHashMap(Math.max(expectedSize, DEFAULT_INITIAL_CAPACITY));
        }

        public PooledIntList borrowList(int expectedSize) {
            PooledIntList list = availableLists.poll();
            if (list != null) {
                list.ensureCapacity(expectedSize);
                list.reset();
                return list;
            }
            return new PooledIntList(Math.max(expectedSize, DEFAULT_INITIAL_CAPACITY));
        }
    }

    public static class PooledVertexHashMap {
        int mask;
        float[] x, y, z, u, v, nx, ny, nz;
        int[] hashToIndex;
        int size;
        private static final float VERTEX_EPSILON = 0.0001f;
        
        public PooledVertexHashMap(int expectedSize) {
            int cap = Integer.highestOneBit(expectedSize - 1) << 1;
            if (cap < 1024) cap = 1024;
            if (cap > 524288) cap = 524288;
            this.mask = cap - 1;
            this.x = new float[cap];
            this.y = new float[cap];
            this.z = new float[cap];
            this.u = new float[cap];
            this.v = new float[cap];
            this.nx = new float[cap];
            this.ny = new float[cap];
            this.nz = new float[cap];
            this.hashToIndex = new int[cap];
            Arrays.fill(hashToIndex, -1);
            this.size = 0;
        }
        
        void ensureCapacity(int expectedSize) {
            if (expectedSize <= hashToIndex.length) return;
            int newCap = Math.min(Integer.highestOneBit(expectedSize - 1) << 1, 524288);
            if (newCap <= hashToIndex.length) return;
            this.x = Arrays.copyOf(x, newCap);
            this.y = Arrays.copyOf(y, newCap);
            this.z = Arrays.copyOf(z, newCap);
            this.u = Arrays.copyOf(u, newCap);
            this.v = Arrays.copyOf(v, newCap);
            this.nx = Arrays.copyOf(nx, newCap);
            this.ny = Arrays.copyOf(ny, newCap);
            this.nz = Arrays.copyOf(nz, newCap);
            this.hashToIndex = new int[newCap];
            Arrays.fill(hashToIndex, -1);
        }
        
        void reset() {
            Arrays.fill(hashToIndex, -1);
            this.size = 0;
        }

        public int getOrAdd(int vIdx, int tcIdx, int nIdx, float[] vertexData, float[] texCoordData, float[] normalData) {
            float x = vertexData[vIdx * 3];
            float y = vertexData[vIdx * 3 + 1];
            float z = vertexData[vIdx * 3 + 2];
            float u = 0, v = 0;
            if (tcIdx >= 0 && tcIdx < texCoordData.length / 3) {
                u = texCoordData[tcIdx * 3];
                v = texCoordData[tcIdx * 3 + 2];
            }
            float nx = 0, ny = 0, nz = 0;
            if (nIdx >= 0 && nIdx < normalData.length / 3) {
                nx = normalData[nIdx * 3];
                ny = normalData[nIdx * 3 + 1];
                nz = normalData[nIdx * 3 + 2];
            }
            int hash = Float.floatToIntBits(x);
            hash = 31 * hash + Float.floatToIntBits(y);
            hash = 31 * hash + Float.floatToIntBits(z);
            hash = 31 * hash + Float.floatToIntBits(u);
            hash = 31 * hash + Float.floatToIntBits(v);
            hash = 31 * hash + Float.floatToIntBits(nx);
            hash = 31 * hash + Float.floatToIntBits(ny);
            hash = 31 * hash + Float.floatToIntBits(nz);
            hash = hash ^ (hash >>> 16);
            int slot = hash & mask;
            while (hashToIndex[slot] != -1) {
                int existingIdx = hashToIndex[slot];
                if (Math.abs(this.x[existingIdx] - x) < VERTEX_EPSILON &&
                    Math.abs(this.y[existingIdx] - y) < VERTEX_EPSILON &&
                    Math.abs(this.z[existingIdx] - z) < VERTEX_EPSILON &&
                    Math.abs(this.u[existingIdx] - u) < VERTEX_EPSILON &&
                    Math.abs(this.v[existingIdx] - v) < VERTEX_EPSILON &&
                    Math.abs(this.nx[existingIdx] - nx) < VERTEX_EPSILON &&
                    Math.abs(this.ny[existingIdx] - ny) < VERTEX_EPSILON &&
                    Math.abs(this.nz[existingIdx] - nz) < VERTEX_EPSILON) {
                    return existingIdx;
                }
                slot = (slot + 1) & mask;
            }
            hashToIndex[slot] = size;
            this.x[size] = x;
            this.y[size] = y;
            this.z[size] = z;
            this.u[size] = u;
            this.v[size] = v;
            this.nx[size] = nx;
            this.ny[size] = ny;
            this.nz[size] = nz;
            return size++;
        }
        
        public int size() {
            return size;
        }
    }

    public static class PooledIntList {
        int[] data;
        int size;

        public PooledIntList(int capacity) {
            this.data = new int[Math.max(capacity, 64)];
            this.size = 0;
        }
        
        void ensureCapacity(int expectedSize) {
            if (expectedSize <= data.length) return;
            int newCap = Math.max(Integer.highestOneBit(expectedSize - 1) << 1, 64);
            int[] newData = new int[newCap];
            System.arraycopy(data, 0, newData, 0, size);
            data = newData;
        }
        
        void reset() {
            this.size = 0;
        }
        
        void add(int value) {
            if (size >= data.length) {
                int[] newData = new int[data.length * 2];
                System.arraycopy(data, 0, newData, 0, data.length);
                data = newData;
            }
            data[size++] = value;
        }
    }
}