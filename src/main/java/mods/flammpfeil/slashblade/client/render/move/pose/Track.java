package mods.flammpfeil.slashblade.client.render.move.pose;

import mods.flammpfeil.slashblade.client.render.gl.Mat4;

/**
 * <b>一条轨道</b>：一组部件在一段时间上的姿态。
 * <p>姿态只有<b>一种</b>表示 —— 一段矩阵序列 {@code table}：
 *   <li>挂机 / 固定姿态：长度 1 的表（永远返回同一个矩阵）；</li>
 *   <li>关键帧：构造期插值成表，运行期不留插值代码。</li>
 * <p>所以采样没有分支：一次乘、一次转 int、一次 16 float 拷贝
 */
public final class Track {

    /** 这条轨道作用在哪些组上（OBJ 的组名，不是枚举）。 */
    public final String[] parts;

    /** 这条轨道的组属于哪个模型；{@code null} = 用这把刀自己的模型（刀光来自另一个 OBJ）。 */
    public String modelOverride;

    /** 姿态数据，长度 >= 1，只读。{@code table[i]} 对应进度 {@code i / (n-1)}。 */
    private final Mat4[] table;

    /** 姿态是相对手部（"怎么挥"）还是绝对（"摆在哪"）。 */
    public final boolean handRelative;

    /** 姿态是否已经写在相机空间（第一人称的固定物）。渲染器据此不再乘入口矩阵。 */
    public final boolean cameraSpace;

    private Track(String[] parts, Mat4[] table, boolean handRelative, boolean cameraSpace) {
        if (table == null || table.length == 0) {
            throw new IllegalArgumentException("轨道至少要有一帧姿态");
        }
        this.parts = parts;
        this.table = table;
        this.handRelative = handRelative;
        this.cameraSpace = cameraSpace;
    }

    /** 烘好的表（招式用）。表只读，多条轨道可以共享同一张。 */
    public Track(String[] parts, Mat4[] table, boolean handRelative) {
        this(parts, table, handRelative, false);
    }

    /** 固定姿态：长度 1 的表（挂机状态用）。 */
    public Track(String[] parts, Mat4 pose) {
        this(parts, pose, false);
    }

    /** 固定姿态，并声明相对/绝对。 */
    public Track(String[] parts, Mat4 pose, boolean handRelative) {
        this(parts, new Mat4[]{new Mat4().set(pose)}, handRelative, false);
    }

    /** 相机空间的固定姿态（第一人称里固定不动的鞘）。 */
    public Track(String[] parts, Mat4 pose, boolean handRelative, boolean cameraSpace) {
        this(parts, new Mat4[]{new Mat4().set(pose)}, handRelative, cameraSpace);
    }

    /** 链式设置模型。 */
    public Track withModel(String modelPath) {
        this.modelOverride = modelPath;
        return this;
    }

    /** 同一段姿态，换成另一组部件（cursed 的刀鞘合一、鞘跟刀走都用它）；表共享不复制。 */
    public Track withParts(String... newParts) {
        final Track copy = new Track(newParts, this.table, this.handRelative, this.cameraSpace);
        copy.modelOverride = this.modelOverride;
        return copy;
    }

    /** 一共有几帧。 */
    public int size() {
        return table.length;
    }

    /** 采样到 {@code out}：进度夹到 0..1，取最近的一帧。 */
    public Mat4 sample(float progress, Mat4 out) {
        final int last = table.length - 1;
        if (last == 0) return out.set(table[0]);
        final float p = progress < 0.0f ? 0.0f : (progress > 1.0f ? 1.0f : progress);

        // 两点插值：只取最近一帧在高刷下会"卡格"（1000 fps 时每帧该转 0.05°，
        // 而一格是 3.7°）。插值后每帧仍是连续角度，代价只是多读一帧 + 16 次 lerp。
        final float f = p * last;
        int i = (int) f;
        if (i >= last) return out.set(table[last]);
        final float t = f - i;
        if (t <= 0.0f) return out.set(table[i]);
        return out.lerp(table[i], table[i + 1], t);
    }
}
