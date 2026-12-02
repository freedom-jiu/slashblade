package mods.flammpfeil.slashblade.client.render.move;

import mods.flammpfeil.slashblade.client.render.gl.Mat4;
import mods.flammpfeil.slashblade.client.render.BladeState;
import net.minecraft.util.EnumHand;
import mods.flammpfeil.slashblade.client.render.move.pose.BladeParts;
import mods.flammpfeil.slashblade.client.render.move.pose.Track;

/**
 * <b>双持右键链第六刀</b>：原版 {@code ComboSequence.Force6}（摆幅 200 / 方向 -270 / 窗口 25 tick）。
 *
 * <p><b>这一招的变换链</b>：与 {@link MoveForce1} 同一支（先甩到位、再随进度收回），
 * 方向 -270° 把身体拧到背侧，于是同一套链看起来像<b>从背后绕一整圈抡回来</b> ——
 * 这套连段的收尾。
 *
 * <p>表由 {@link Move} 在构造期烘好（{@link #SAMPLES} 帧），运行期只查表。
 */
public final class MoveForce6 extends Move {

    public static final float AMPLITUDE = 200.0f;
    public static final float DIRECTION = -270.0f;

    private static final float X_OFFSET = 10.0f;
    private static final float Y_OFFSET = 8.0f;

    private static final int SAMPLES = 64;

    public static final MoveForce6 INSTANCE = new MoveForce6();

    private MoveForce6() {
        super("Force6", 6, 25, SAMPLES, MoveForce6::pose, BladeParts.BLADE);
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
