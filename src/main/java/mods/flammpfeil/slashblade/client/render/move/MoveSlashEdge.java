package mods.flammpfeil.slashblade.client.render.move;

import mods.flammpfeil.slashblade.client.render.gl.Mat4;
import mods.flammpfeil.slashblade.client.render.BladeState;
import mods.flammpfeil.slashblade.client.render.move.pose.BladeParts;
import mods.flammpfeil.slashblade.client.render.move.pose.Track;

/**
 * <b>普通攻击</b>：一刀横斩（原版 {@code ComboSequence.SlashEdge}，摆幅 240 / 方向 20 / 窗口 12 tick）。
 *
 * <p><b>这一招的变换链</b>，五步，逐行对应原版 {@code LayerSlashBlade:785-807}：
 * <pre>
 * rotate(p · -20°,       X)    刀身下压
 * rotate(p ·  30°,       Z)    刃口外翻
 * rotate(p · -(90-dir),  Y)    整体转向
 * translate(-x, -y, 0)         ┐ 支点挪到握柄末端，
 * rotate(p · -amp,       Z)    │ 于是刀是"甩"出去而不是绕中心转
 * translate( x,  y, 0)         ┘
 * </pre>
 *
 * <h3>它的时钟现在是谁</h3>
 * 原版的挥手动画（{@code EntityLivingBase.swingProgress}），并且照原版
 * {@code :577-584} 先乘 1.2 再夹到 0..1 —— 所以挥砍比手臂动作稍快一点。
 * 这个字段每 tick 更新、还会同步给其它客户端，因此不需要自己的状态机和网络包。
 *
 * <p>姿态只依赖进度一个标量，所以是纯函数：{@link Move} 在构造期把它烘成
 * {@link #SAMPLES} 帧，运行期只查表。
 */
public final class MoveSlashEdge extends Move {

    private static final float AMPLITUDE = 240.0f;
    private static final float DIRECTION = 20.0f;

    private static final float X_OFFSET = 10.0f;
    private static final float Y_OFFSET = 8.0f;

    /** 64 段远高于挥手动画本身的分辨率（原版每 tick 才更新一次），看不出台阶。 */
    private static final int SAMPLES = 64;

    public static final MoveSlashEdge INSTANCE = new MoveSlashEdge();

    private MoveSlashEdge() {
        super("SlashEdge", 6, 12, SAMPLES, MoveSlashEdge::pose, BladeParts.BLADE);
    }

    /** 原版 {@code render():785-806} 逐条对应。只在构造期被调用 {@link #SAMPLES} 次。 */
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

    /** 原版 {@code render():582-603}：乘 1.2 夹到 1，再走 {@code 1-(1-p)²} 的缓出。 */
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
