package mods.flammpfeil.slashblade.client.render.move;

import mods.flammpfeil.slashblade.client.render.gl.Mat4;
import mods.flammpfeil.slashblade.client.render.BladeState;
import mods.flammpfeil.slashblade.client.render.move.pose.BladeParts;
import mods.flammpfeil.slashblade.client.render.move.pose.Track;

/**
 * <b>斩下</b>：原版 {@code ComboSequence.Kiriorosi}（摆幅 -260 / 方向 90 / 窗口 12 tick）。
 *
 * <p>它在原版里是<b>被单独点名的一条链</b>（{@code combo.equals(Kiriorosi)} 那支），
 * 不是"反向链改个参数"，所以这里也照它自己的顺序写：
 * <pre>
 * rotate(-20°,       X)        先摆正
 * rotate( 30°,       Z)
 * translate(0, 0, -8)          比同类招式近 4 格
 * rotate(-(90-dir),  Y)        转到刃口朝下
 * rotate(e ·  90°,   Z)        往下压
 * translate(0, e·-5, 0)        ┐ 沿刃口滑出去，
 * translate(e·10, 0, 0)        ┘ 同时把刀往回收
 * translate(-x, -y, 0)         ┐ 绕握柄末端
 * rotate(-|amp|,     Z)        │ 一刀砸到底（不随时间推进，到腰就到底）
 * translate( x,  y, 0)         ┘
 * rotate(180°,       Y)        翻面（这一招独有的收尾）
 * </pre>
 *
 * <p>这里 {@code e} 是缓出后的进度；{@code e} 越小刀越"在上面"，越大越到底。
 * 因为末段的 {@code rotate(-|amp|)} 不带 {@code e}，这一招是"瞬间到底 + 手臂跟着压"，
 * 和 {@link MoveKiriage} 那种从头甩到尾完全不同 —— 参数相近、观感相反，正是链的功劳。
 *
 * <p>表由 {@link Move} 在构造期烘好（{@link #SAMPLES} 帧），运行期只查表。
 */
public final class MoveKiriorosi extends Move {

    public static final float AMPLITUDE = -260.0f;
    public static final float DIRECTION = 90.0f;

    private static final float X_OFFSET = 10.0f;
    private static final float Y_OFFSET = 8.0f;

    private static final int SAMPLES = 64;

    public static final MoveKiriorosi INSTANCE = new MoveKiriorosi();

    private MoveKiriorosi() {
        super("Kiriorosi", 6, 12, SAMPLES, MoveKiriorosi::pose, BladeParts.BLADE);
    }

    /** 原版 {@code render():725-755} 逐条对应。 */
    private static Mat4 pose(float raw, Mat4 m) {
        final float e = ease(raw);
        return m.identity()
                .rotate(-20.0f, 1.0f, 0.0f, 0.0f)
                .rotate(30.0f, 0.0f, 0.0f, 1.0f)
                .translate(0.0f, 0.0f, -8.0f)
                .rotate(-(90.0f - DIRECTION), 0.0f, 1.0f, 0.0f)
                .rotate(e * 90.0f, 0.0f, 0.0f, 1.0f)
                .translate(0.0f, e * -5.0f, 0.0f)
                .translate(e * 10.0f, 0.0f, 0.0f)
                .translate(-X_OFFSET, -Y_OFFSET, 0.0f)
                .rotate(-Math.abs(AMPLITUDE), 0.0f, 0.0f, 1.0f)
                .translate(X_OFFSET, Y_OFFSET, 0.0f)
                .rotate(180.0f, 0.0f, 1.0f, 0.0f);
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
