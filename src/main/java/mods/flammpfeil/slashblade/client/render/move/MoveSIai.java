package mods.flammpfeil.slashblade.client.render.move;

import mods.flammpfeil.slashblade.client.render.gl.Mat4;
import mods.flammpfeil.slashblade.client.render.BladeState;
import mods.flammpfeil.slashblade.client.render.move.pose.BladeParts;
import mods.flammpfeil.slashblade.client.render.move.pose.Track;

/**
 * <b>居合</b>：原版 {@code ComboSequence.SIai}（摆幅 240 / 方向 0 / 窗口 12 tick）。
 *
 * <p><b>这一招的变换链</b>：与 {@link MoveSlashEdge} 同一套顺序，但<b>时间是三角形</b> ——
 * 0 → 1 → 0，刀先挥出去再顺着原路收回来（原版靠"取反索引"达到这个效果）。
 * 收刀时不是原路倒放，而是继续沿同一条曲线回来，所以动作是连贯的一进一出。
 *
 * <p>三角形时间现在<b>烘进表里</b>：表里前半段是出去的那一遍、后半段是回来的那一遍。
 * 于是运行期依旧只是查表，不需要在采样时再做一次绝对值运算。
 *
 * <p>表由 {@link Move} 在构造期烘好（{@link #SAMPLES} 帧）。
 */
public final class MoveSIai extends Move {

    public static final float AMPLITUDE = 240.0f;
    public static final float DIRECTION = 0.0f;

    private static final float X_OFFSET = 10.0f;
    private static final float Y_OFFSET = 8.0f;

    private static final int SAMPLES = 64;

    public static final MoveSIai INSTANCE = new MoveSIai();

    private MoveSIai() {
        super("SIai", 6, 12, SAMPLES, MoveSIai::pose, BladeParts.BLADE);
    }

    private static Mat4 pose(float raw, Mat4 m) {
        // 三角形时间：0 → 1 → 0（原来在运行期按 tri 取索引，现在烘进表）
        final float tri = 1.0f - Math.abs(raw * 2.0f - 1.0f);
        final float p = ease(tri);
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
