package mods.flammpfeil.slashblade.specialattack;

import mods.flammpfeil.slashblade.client.render.gl.Mat4;
import mods.flammpfeil.slashblade.client.render.move.Move;
import mods.flammpfeil.slashblade.client.render.move.pose.BladeParts;

/**
 * <b>斩击维度的招式</b>：蓄力松手时播的这一刀。
 *
 * <p>它和普通招式没有任何区别 —— 同样继承 {@link Move}、同样在构造期烘表、
 * 同样由 {@code tracksFor} 决定画什么。唯一的差别是<b>谁来播它</b>：
 * 不是连段表，而是 SA 的释放（{@code MoveState.playSpecial}）。
 *
 * <p>姿态：摆幅 -220、方向 +10 —— 时间取反（从挥出去的位置收回原位），
 * 观感像"一刀斩完把刀收回"。
 */
public final class SlashDimension extends Move {

    public static final SlashDimension INSTANCE = new SlashDimension();

    private static final int SAMPLES = 64;

    private static final float AMPLITUDE = 220.0f;
    private static final float DIRECTION = 10.0f;
    private static final float X_OFFSET = 10.0f;
    private static final float Y_OFFSET = 8.0f;

    private SlashDimension() {
        super("slashdim", 6, 0, SAMPLES, SlashDimension::pose, BladeParts.BLADE);
    }

    /** 这一招的变换链：标准链，时间取反。 */
    private static Mat4 pose(float raw, Mat4 m) {
        final float p = 1.0f - ease(raw);
        return m.identity()
                .rotate(p * -20.0f, 1.0f, 0.0f, 0.0f)
                .rotate(p * 30.0f, 0.0f, 0.0f, 1.0f)
                .rotate(p * -(90.0f - DIRECTION), 0.0f, 1.0f, 0.0f)
                .translate(-X_OFFSET, -Y_OFFSET, 0.0f)
                .rotate(p * -AMPLITUDE, 0.0f, 0.0f, 1.0f)
                .translate(X_OFFSET, Y_OFFSET, 0.0f);
    }

    private static float ease(float raw) {
        float p = raw * 1.2f;
        if (p > 1.0f) p = 1.0f;
        if (p < 0.0f) p = 0.0f;
        final float inv = 1.0f - p;
        return 1.0f - inv * inv;
    }
}
