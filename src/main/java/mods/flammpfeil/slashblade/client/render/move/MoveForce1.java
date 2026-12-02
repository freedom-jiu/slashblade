package mods.flammpfeil.slashblade.client.render.move;

import mods.flammpfeil.slashblade.client.render.gl.Mat4;
import mods.flammpfeil.slashblade.client.render.BladeState;
import net.minecraft.util.EnumHand;
import mods.flammpfeil.slashblade.client.render.move.pose.BladeParts;
import mods.flammpfeil.slashblade.client.render.move.pose.Track;

/**
 * <b>双持右键链第一刀</b>：原版 {@code ComboSequence.Force1}（摆幅 300 / 方向 -230 / 窗口 25 tick）。
 *
 * <p><b>这一招的变换链</b>：起手不是"从静止推出去"，而是<b>先反向甩到 240° 之外，再随进度收回来</b>：
 * <pre>
 * rotate(-20°, X) → rotate(30°, Z) → translate(0,0,-12) → rotate(-(90+dir), Y)
 *   → rotate((1-p)·240, Z)                      起手就已经在位
 *   → translate(-x,-y) → rotate(-p·|amp|, Z) → translate(x,y)
 * </pre>
 * 方向 -230° 是这套链里最大的一侧，所以第一刀是大开大合的开场。
 *
 * <p>表由 {@link Move} 在构造期烘好（{@link #SAMPLES} 帧），运行期只查表。
 */
public final class MoveForce1 extends Move {


    public static final float AMPLITUDE = 300.0f;
    public static final float DIRECTION = -230.0f;

    private static final float X_OFFSET = 10.0f;
    private static final float Y_OFFSET = 8.0f;

    private static final int SAMPLES = 64;

    public static final MoveForce1 INSTANCE = new MoveForce1();

    private MoveForce1() {
        super("Force1", 6, 25, SAMPLES, MoveForce1::pose, BladeParts.BLADE);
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
