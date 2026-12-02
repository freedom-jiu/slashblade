package mods.flammpfeil.slashblade.client.render.move;

import mods.flammpfeil.slashblade.client.render.gl.Mat4;
import mods.flammpfeil.slashblade.client.render.move.pose.BladeParts;

/**
 * <b>纳刀</b>：一刀打完、玩家没接着出招时，把刀收回鞘里。
 */
public final class MoveNoutou extends Move {

    /** 收刀用多少 tick。比挥砍（6）长一点，让"收"这个动作看得见。 */
    public static final int DURATION = 8;

    private static final int SAMPLES = 32;

    public static final MoveNoutou INSTANCE = new MoveNoutou();

    private MoveNoutou() {
        // 窗口 0：收刀不接下一刀（它只负责归位，连段记忆由上一招决定）
        super("Noutou", DURATION, 0, SAMPLES, MoveNoutou::pose, BladeParts.BLADE);
    }

    /** 从"还在挥出去"的位置收回原位：角度按 1−ease 收，越到后面越慢。 */
    private static Mat4 pose(float raw, Mat4 m) {
        final float back = 1.0f - ease(raw);
        return m.identity()
                .rotate(back * -45.0f, 0.0f, 0.0f, 1.0f)
                .rotate(back * 15.0f, 1.0f, 0.0f, 0.0f);
    }

    private static float ease(float raw) {
        float p = raw * 1.2f;
        if (p > 1.0f) p = 1.0f;
        if (p < 0.0f) p = 0.0f;
        final float inv = 1.0f - p;
        return 1.0f - inv * inv;
    }
}
