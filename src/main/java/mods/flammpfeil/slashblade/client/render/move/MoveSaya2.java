package mods.flammpfeil.slashblade.client.render.move;

import mods.flammpfeil.slashblade.client.render.gl.Mat4;
import mods.flammpfeil.slashblade.client.render.BladeState;
import mods.flammpfeil.slashblade.client.render.move.pose.BladeParts;
import mods.flammpfeil.slashblade.client.render.move.pose.Track;

/**
 * <b>鞘走 2</b>：原版 {@code ComboSequence.Saya2}（摆幅 -200 / 方向 5 / 窗口 20 tick）。
 *
 * <p><b>这一招的变换链</b>：顺序与 {@link MoveSaya1} 相同，但<b>时间取反</b>
 * （原版对负摆幅先做 {@code progress = 1 - progress}）：
 * 起手已经在挥出去的半路，随进度<b>收回到位</b>。所以两招参数只差一个负号，
 * 观感却是一进一出 —— 这就是"链相同、时间方向不同"的用法。
 *
 * <p>表由 {@link Move} 在构造期烘好（{@link #SAMPLES} 帧），运行期只查表。
 */
public final class MoveSaya2 extends Move {

    public static final float AMPLITUDE = -200.0f;
    public static final float DIRECTION = 5.0f;

    private static final float X_OFFSET = 10.0f;
    private static final float Y_OFFSET = 8.0f;

    private static final int SAMPLES = 64;

    public static final MoveSaya2 INSTANCE = new MoveSaya2();

    private MoveSaya2() {
        super("Saya2", 6, 20, SAMPLES, MoveSaya2::pose, BladeParts.BLADE);
    }

    private static Mat4 pose(float raw, Mat4 m) {
        final float p = 1.0f - ease(raw);
        return m.identity()
                .rotate(p * -20.0f, 1.0f, 0.0f, 0.0f)
                .rotate(p * 30.0f, 0.0f, 0.0f, 1.0f)
                .rotate(p * -(90.0f - DIRECTION), 0.0f, 1.0f, 0.0f)
                .translate(-X_OFFSET, -Y_OFFSET, 0.0f)
                .rotate(p * -Math.abs(AMPLITUDE), 0.0f, 0.0f, 1.0f)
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
