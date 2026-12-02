package mods.flammpfeil.slashblade.client.render.move;

import mods.flammpfeil.slashblade.client.render.gl.Mat4;
import mods.flammpfeil.slashblade.client.render.BladeState;
import mods.flammpfeil.slashblade.client.render.move.pose.BladeParts;
import mods.flammpfeil.slashblade.client.render.move.pose.Track;

/**
 * <b>斩维</b>：原版 {@code ComboSequence.SlashDim}（摆幅 -220 / 方向 10 / 蓄力刀 / 窗口 8 tick）。
 *
 * <p><b>这一招的变换链</b>完全用自己的数据写，不从别的招式借模板：
 * <pre>
 * rotate(p · -20°,       X)    刀身下压
 * rotate(p ·  30°,       Z)    刃口外翻
 * rotate(p · -(90-dir),  Y)    方向 +10°，所以实际只转 -80°（刀身朝前）
 * translate(-x, -y, 0)         ┐ 绕握柄末端
 * rotate(p · -|amp|,     Z)    │ 甩出去（220°，比横斩短）
 * translate( x,  y, 0)         ┘
 * </pre>
 *
 * <p>两个容易看错的地方，这里都按原版数据写清楚：
 * <ul>
 *   <li><b>方向是正的</b>（+10°）：所以走的是"从零推出去"的这支链，
 *       <b>不是</b> {@link MoveSReturnEdge} 那种 {@code (1-p)·240} 的回甩链。
 *       摆幅的负号不等于链的负号 —— 负号只表示<b>时间取反</b>；</li>
 *   <li><b>时间确实是反的</b>（摆幅 -220）：所以 {@code p = 1 - ease(raw)}，
 *       起手在挥出去的半路，随进度收回来。这一招是"拔刀即斩、斩完归位"，
 *       不是"先摆姿势再挥"。</li>
 * </ul>
 *
 * <p>原版把它标记为蓄力刀（{@code isCharged = true}）、连段窗口只有 8 tick：
 * 出手就是一段独立的斩击，几乎不给接招的余地。
 *
 * <p>表由 {@link Move} 在构造期烘好（{@link #SAMPLES} 帧），运行期只查表。
 */
public final class MoveSlashDim extends Move {

    public static final float AMPLITUDE = -220.0f;
    public static final float DIRECTION = 10.0f;

    private static final float X_OFFSET = 10.0f;
    private static final float Y_OFFSET = 8.0f;

    private static final int SAMPLES = 64;

    public static final MoveSlashDim INSTANCE = new MoveSlashDim();

    private MoveSlashDim() {
        super("SlashDim", 6, 8, SAMPLES, MoveSlashDim::pose, BladeParts.BLADE);
    }

    private static Mat4 pose(float raw, Mat4 m) {
        // 摆幅为负 = 原版先把进度取反，之后整条链都在这条反向时间轴上行进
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
