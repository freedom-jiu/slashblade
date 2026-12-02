package mods.flammpfeil.slashblade.client.render.move;

import mods.flammpfeil.slashblade.client.render.BladeState;
import net.minecraft.util.EnumHand;
import mods.flammpfeil.slashblade.client.render.gl.Mat4;
import mods.flammpfeil.slashblade.client.render.move.pose.BladeParts;
import mods.flammpfeil.slashblade.client.render.move.pose.Track;
import mods.flammpfeil.slashblade.client.render.move.standby.StandbyNinja;
import mods.flammpfeil.slashblade.client.render.move.standby.StandbyPso2;
import mods.flammpfeil.slashblade.client.render.move.standby.StandbySlant;

/**
 * <b>挂机招式</b>：什么都不做时就是它 —— 也就是待机。和其它招式<b>完全同级</b>：
 * 同样继承 {@link Move}，同样只重写一个 {@link #tracksFor}，没有任何特例分支。
 *
 * <p>第一人称画"握在手里"的刀（单位阵 + 有鞘时多一条起手处的鞘）；
 * 第三人称画这把刀自己的挂机状态（{@code StandbySlant/Pso2/Ninja} 三选一）。
 *
 * <p>它额外提供两个<b>给别的招式用</b>的查询：挂机状态姿态（{@link #state}）
 * 和只要鞘的姿态（{@link #sheathOnly}）。挥砍时"鞘留在背上"就是调后者 ——
 * 位置只有这一个来源，抄到别处以后改角度就会两边不一致。
 */
public final class MoveStandby extends Move {

    public static final MoveStandby INSTANCE = new MoveStandby();

    private MoveStandby() {
        // 手持视角只有一把裸刀身，姿态是"相对手"的（绝对的那一份在挂机状态里）
        super("standby", 0, new Track(new String[]{BladeParts.BLADE}, new Mat4(), true));
    }

    /** 挂机状态 → 该状态自己的轨道（有鞘时刀与鞘同姿态，本来就只有一条）。 */
    /** 挂机状态 → 该状态自己的轨道（{@code offHand} 选左手那份常量）。 */
    public Track[] state(String key, boolean hasScabbard, boolean sneaking, boolean offHand) {
        return switch (key == null ? "" : key) {
            case "pso2"  -> StandbyPso2.tracks(hasScabbard, sneaking, offHand);
            case "ninja" -> StandbyNinja.tracks(hasScabbard, sneaking, offHand);
            default      -> StandbySlant.tracks(hasScabbard, sneaking, offHand);
        };
    }

    /** 只画鞘，位置就是<b>这个挂机状态</b>的位置（挥砍时鞘留在原地用它）。 */
    public Track[] sheathOnly(String key, boolean sneaking) {
        return switch (key == null ? "" : key) {
            case "pso2"  -> StandbyPso2.sheathOnly(sneaking, false);
            case "ninja" -> StandbyNinja.sheathOnly(sneaking, false);
            default      -> StandbySlant.sheathOnly(sneaking, false);
        };
    }

    /** 副手的挂法只有一种：忍者位（原版行为）。 */
    public Track[] sheathWornOffHand(boolean sneaking) {
        return StandbyNinja.sheathOnly(sneaking, false);
    }

    /**
     * 挂机这一招要画什么。
     *
     * <ul>
     *   <li><b>第一人称</b>：刀握在手里。无鞘 → 只有刀；cursed → 刀鞘合一；
     *       有鞘 → 刀 + 停在起手处的鞘（看画面就是"收在鞘里"）。</li>
     *   <li><b>第三人称</b>：这把刀自己的挂机状态。有鞘时刀与鞘同姿态，
     *       所以本来就只有一条轨道。</li>
     * </ul>
     */
    @Override
    public Track[] tracksFor(boolean thirdPerson, BladeState state, boolean sneaking) {
        if (thirdPerson) {
            // 副手也用这把刀自己的 standby，只是取左手版（镜像常量）
            return state(state.standbyKey(), state.hasScabbard(), sneaking,
                    state.hand() == EnumHand.OFF_HAND);
        }
        if (!state.hasScabbard()) return tracks();
        if (state.cursed()) return fusedBladeSheath();
        return plusSheath(firstPersonSheath());
    }
}
