package mods.flammpfeil.slashblade.client.render.move;

import mods.flammpfeil.slashblade.client.render.gl.Mat4;
import mods.flammpfeil.slashblade.client.render.BladeState;
import mods.flammpfeil.slashblade.client.render.move.pose.BladeParts;
import mods.flammpfeil.slashblade.client.render.move.pose.Track;

/**
 * <b>强斩</b>：原版 {@code ComboSequence.SSlashEdge}（摆幅 240 / 方向 20 / 窗口 25 tick）。
 *
 * <p><b>这一招的变换链</b>：与 {@link MoveSlashEdge} 完全同一套顺序、同样的摆幅与方向，
 * 差别只在时长后的连段窗口（25 tick，够接下一段）。原版也确实是同一个
 * {@code ComboSequence} 参数落到同一支链上 —— 招式的手感来自"什么时候能接下一刀"，
 * 而不只是姿态。
 *
 * <p>表由 {@link Move} 在构造期烘好（{@link #SAMPLES} 帧），运行期只查表。
 */
public final class MoveSSlashEdge extends Move {

    public static final float AMPLITUDE = 240.0f;
    public static final float DIRECTION = 20.0f;

    private static final float X_OFFSET = 10.0f;
    private static final float Y_OFFSET = 8.0f;

    private static final int SAMPLES = 64;

    public static final MoveSSlashEdge INSTANCE = new MoveSSlashEdge();

    private MoveSSlashEdge() {
        super("SSlashEdge", 6, 25, SAMPLES, MoveSSlashEdge::pose, BladeParts.BLADE);
    }

    private static Mat4 pose(float raw, Mat4 m) {
        final float p = ease(raw);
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
