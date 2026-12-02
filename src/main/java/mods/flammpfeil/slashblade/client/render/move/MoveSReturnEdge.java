package mods.flammpfeil.slashblade.client.render.move;

import mods.flammpfeil.slashblade.client.render.gl.Mat4;
import mods.flammpfeil.slashblade.client.render.BladeState;
import mods.flammpfeil.slashblade.client.render.move.pose.BladeParts;
import mods.flammpfeil.slashblade.client.render.move.pose.Track;

/**
 * <b>返身斩</b>：原版 {@code ComboSequence.SReturnEdge}（摆幅 250 / 方向 -160 / 窗口 25 tick）。
 *
 * <p><b>这一招的变换链</b>，七步，对应原版 {@code swingDirection < 0} 那支：
 * <pre>
 * rotate(-20°,      X)        先摆正
 * rotate( 30°,      Z)
 * translate(0,0,-12)          比横斩远 12 格
 * rotate(-(90+dir), Y)        方向为负，转到身侧
 * rotate((1-p)·240, Z)        起手就甩出 240°，随进度<b>收回</b>
 * translate(-x,-y) → rotate(-p·|amp|, Z) → translate(x,y)
 * </pre>
 *
 * <p>关键在 {@code (1-p)·240}：它是"先到位、再回位"，所以这一招看起来是<b>从背后抡回来</b>，
 * 而不是从零推出去。方向为负只决定转到哪一侧，不决定动作方向。
 *
 * <p>表由 {@link Move} 在构造期烘好（{@link #SAMPLES} 帧），运行期只查表。
 */
public final class MoveSReturnEdge extends Move {

    public static final float AMPLITUDE = 250.0f;
    public static final float DIRECTION = -160.0f;

    private static final float X_OFFSET = 10.0f;
    private static final float Y_OFFSET = 8.0f;

    private static final int SAMPLES = 64;

    public static final MoveSReturnEdge INSTANCE = new MoveSReturnEdge();

    private MoveSReturnEdge() {
        super("SReturnEdge", 6, 25, SAMPLES, MoveSReturnEdge::pose, BladeParts.BLADE);
    }

    private static Mat4 pose(float raw, Mat4 m) {
        final float p = ease(raw);
        final float inv = 1.0f - p;
        return m.identity()
                .rotate(-20.0f, 1.0f, 0.0f, 0.0f)
                .rotate(30.0f, 0.0f, 0.0f, 1.0f)
                .translate(0.0f, 0.0f, -12.0f)
                .rotate(-(90.0f + DIRECTION), 0.0f, 1.0f, 0.0f)
                .rotate(inv * 240.0f, 0.0f, 0.0f, 1.0f)
                .translate(-X_OFFSET, -Y_OFFSET, 0.0f)
                .rotate(-p * Math.abs(AMPLITUDE), 0.0f, 0.0f, 1.0f)
                .translate(X_OFFSET, Y_OFFSET, 0.0f);
    }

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
