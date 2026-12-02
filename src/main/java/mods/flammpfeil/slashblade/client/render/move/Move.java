package mods.flammpfeil.slashblade.client.render.move;

import mods.flammpfeil.slashblade.client.render.BladeState;
import mods.flammpfeil.slashblade.client.render.gl.Mat4;
import net.minecraft.util.EnumHand;
import mods.flammpfeil.slashblade.client.render.move.pose.BladeParts;
import mods.flammpfeil.slashblade.client.render.move.pose.Pose;
import mods.flammpfeil.slashblade.client.render.move.pose.Track;

import java.util.IdentityHashMap;
import java.util.Map;

public class Move {

    public final String id;
    public final int duration;
    public final int samples;
    private final Mat4[] baked;
    private final Track[] tracks;
    public final int comboWindow;

    /** 直接给轨道；默认窗口 20 tick。 */
    public Move(String id, int duration, Track... tracks) {
        this(id, duration, 20, tracks);
    }

    /** 直接给轨道，并指定连段窗口。 */
    public Move(String id, int duration, int comboWindow, Track... tracks) {
        this.id = id;
        this.duration = duration;
        this.comboWindow = comboWindow;
        this.samples = 0;
        this.baked = null;
        this.tracks = tracks;
    }

    /** 动画招式，默认窗口 20 tick。 */
    protected Move(String id, int duration, int samples, Pose sampler, String... parts) {
        this(id, duration, 20, samples, sampler, parts);
    }

    /**
     * 动画招式：<b>构造期先烘表，再建轨道</b>。
     *
     * @param samples 把 0..1 切成多少帧来烘（&gt;= 2）
     * @param sampler 进度 → 姿态的纯函数；只在这里被调用 {@code samples} 次
     * @param parts   这条轨道作用在哪些组上（OBJ 的组名）
     */
    protected Move(String id, int duration, int comboWindow, int samples, Pose sampler, String... parts) {
        this.id = id;
        this.duration = duration;
        this.comboWindow = comboWindow;
        // 采样密度跟着时长走：每 tick 至少 4 帧，且不少于招式自己声明的下限。
        this.samples = Math.max(samples, duration * 4);
        this.baked = bake(this.samples, sampler);
        // 表在手上了，轨道只是引用它 —— 同一张表也可以被 withParts 派生出去共享
        this.tracks = new Track[]{new Track(parts, this.baked, true)};
    }

    /**
     * 把 0..1 上的 {@code samples} 个姿态一次算完。
     *
     * <p>取样函数只被调用这么多次，之后运行期<b>一次都不会</b>再调 —— 这是这张表存在的
     * 全部意义。矩阵逐帧复制成新对象，避免所有帧共用一块可变内存。
     */
    private static Mat4[] bake(int samples, Pose sampler) {
        if (sampler == null) throw new IllegalArgumentException("动画招式必须给取样函数");
        if (samples < 2) throw new IllegalArgumentException("至少要烘 2 帧（收到 " + samples + "）");

        final Mat4[] table = new Mat4[samples];
        final Mat4 cursor = new Mat4();
        for (int i = 0; i < samples; i++) {
            cursor.identity();
            final Mat4 frame = sampler.sample(i / (float) (samples - 1), cursor);
            table[i] = new Mat4().set(frame == null ? cursor : frame);
        }
        return table;
    }


    /** 这个招式的轨道（不带上下文的那一份：物品视角 / 默认用）。 */
    public Track[] tracks() {
        return tracks;
    }

    public Track[] tracksFor(boolean thirdPerson, BladeState state, boolean sneaking) {
        // 默认：这一招只画刀身。要不要鞘、cursed 怎么合、附魔怎么表现，
        // 全部由招式自己重写这个方法决定 —— 基类不替任何招式做判断。
        return tracks;
    }

    /** 刀 + 鞘两条轨道（按鞘对象缓存数组，每帧不新建）。 */
    protected Track[] plusSheath(Track sheath) {
        Track[] merged = sheathCombos.get(sheath);
        if (merged != null) return merged;
        merged = new Track[tracks.length + 1];
        System.arraycopy(tracks, 0, merged, 0, tracks.length);
        merged[tracks.length] = sheath;
        sheathCombos.put(sheath, merged);
        return merged;
    }

    /** 起手处那条鞘（单位阵、手部空间）：第一人称"鞘留在原地"用它。 */
    protected Track firstPersonSheath() {
        return FIRSTPERSON_SHEATH;
    }

    private static final Track FIRSTPERSON_SHEATH =
            new Track(new String[]{BladeParts.SHEATH}, new Mat4(), true);

    /** ② 的结果：每个招式只算一次。 */
    private Track[] fusedBladeSheath;
    /**刀鞘一体 */
    protected Track[] fusedBladeSheath() {
        if (fusedBladeSheath == null) {
            final Track[] built = new Track[tracks.length];
            for (int i = 0; i < tracks.length; i++) {
                built[i] = tracks[i].withParts(BladeParts.BLADE, BladeParts.SHEATH);
            }
            fusedBladeSheath = built;
        }
        return fusedBladeSheath;
    }

    /** ③ 的结果：按"鞘停在哪"分几种（挂机状态 × 蹲），每种只建一次。 */
    private final Map<Track, Track[]> sheathCombos = new IdentityHashMap<>();
}
