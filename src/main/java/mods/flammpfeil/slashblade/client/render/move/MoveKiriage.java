package mods.flammpfeil.slashblade.client.render.move;

import mods.flammpfeil.slashblade.client.render.gl.Mat4;
import mods.flammpfeil.slashblade.client.render.BladeState;
import mods.flammpfeil.slashblade.client.render.move.pose.BladeParts;
import mods.flammpfeil.slashblade.client.render.move.pose.Track;

/**
 * <b>上挑</b>（地面左键起手）：原版 {@code ComboSequence.Kiriage}（摆幅 260 / 方向 70 / 窗口 20 tick）。
 *
 * <p><b>这一招的变换链</b>，六步，逐行对应原版 {@code LayerSlashBlade:787-807}：
 * <pre>
 * rotate(p · -20°,       X)    刀身下压
 * rotate(p ·  30°,       Z)    刃口外翻
 * rotate(p · -(90-dir),  Y)    整体转向
 * translate(-x, -y, 0)         ┐ 把旋转支点挪到握柄末端，
 * rotate(p · -amp,       Z)    │ 所以刀是"甩"出去，而不是绕自己的中心转
 * translate( x,  y, 0)         ┘
 * </pre>
 *
 * <p>它和 {@link MoveKiriorosi} 的参数看起来几乎一样（260/70 对 -260/90），但那一招的链
 * 是"已经甩到位、再随时间收回来"，顺序完全不同 —— 所以这里是起手一刀，
 * 那边是劈下。也就是说：<b>招式之间的区别在链，不在参数名</b>。
 *
 * <p>表由 {@link Move} 的构造函数烘好（{@link #SAMPLES} 帧），运行期只查表。
 */
public final class MoveKiriage extends Move {

    public static final float AMPLITUDE = 260.0f;
    public static final float DIRECTION = 70.0f;

    /** 旋转支点偏移：原版 {@code LayerSlashBlade:794-797}。 */
    private static final float X_OFFSET = 10.0f;
    private static final float Y_OFFSET = 8.0f;

    /** 烘多少帧。远高于挥手动画本身的分辨率（原版每 tick 才更新一次），看不出台阶。 */
    private static final int SAMPLES = 64;

    /**
     * 全局唯一：招式是数据，不按玩家/按刀复制。
     *
     * <p>写在哪一行都行 —— 表和轨道都在构造器里建，不依赖任何静态字段的初始化顺序。
     */
    public static final MoveKiriage INSTANCE = new MoveKiriage();

    private MoveKiriage() {
        super("Kiriage", 6, 20, SAMPLES, MoveKiriage::pose, BladeParts.BLADE);
    }

    /** 这一招的变换链本体：只在构造期被调用 {@link #SAMPLES} 次。 */
    private static Mat4 pose(float raw, Mat4 m) {
        final float p = ease(raw);
        return m.identity()
                .rotate(p * -20.0f, 1.0f, 0.0f, 0.0f)
                .rotate(p * 30.0f, 0.0f, 0.0f, 1.0f)
                .rotate(p * -(90.0f - DIRECTION), 0.0f, 1.0f, 0.0f)
                .translate(-X_OFFSET, -Y_OFFSET, 0.0f)
                .rotate(p * -AMPLITUDE, 0.0f, 0.0f, 1.0f)
                .translate(X_OFFSET, Y_OFFSET, 0.0f);
    }

    /** 原版 {@code :582-603}：乘 1.2 夹到 1，再走 {@code 1-(1-p)²} 的缓出。 */
    private static float ease(float raw) {
        float p = raw * 1.2f;
        if (p > 1.0f) p = 1.0f;
        if (p < 0.0f) p = 0.0f;
        final float inv = 1.0f - p;
        return 1.0f - inv * inv;
    }

    /** 这一招的画法：有鞘时多画一条鞘，无鞘只有刀身，cursed 合成一条。 */
    @Override
    public Track[] tracksFor(boolean thirdPerson, BladeState state, boolean sneaking) {
        if (!state.hasScabbard()) return tracks();          // 无鞘：只有刀身
        if (state.cursed()) return fusedBladeSheath();                 // cursed：刀鞘合成一条
        // 有鞘：刀照常挥，鞘另摆一处 —— 第三人称挂机位，第一人称留在起手处
        return plusSheath(thirdPerson
                ? MoveStandby.INSTANCE.sheathOnly(state.standbyKey(), sneaking)[0]
                : firstPersonSheath());
    }
}
