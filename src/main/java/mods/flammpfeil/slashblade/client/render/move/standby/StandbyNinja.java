package mods.flammpfeil.slashblade.client.render.move.standby;

import mods.flammpfeil.slashblade.client.render.gl.Mat4;
import mods.flammpfeil.slashblade.client.render.move.pose.BladeParts;
import mods.flammpfeil.slashblade.client.render.move.pose.Track;

/**
 * 挂机状态 · <b>反手挂</b>（忍者位）：原版 {@code case 3}，也是副手唯一的挂法。
 *
 * <p>主手/副手各一套常量：副手用<b>原版的忍者位</b>（{@code LayerSlashBlade} 的 {@code case 3}），
 * 数值写死在本类里，和其它状态互不相干 —— 想单独调哪一个，只改这个文件。
 */
public final class StandbyNinja {

    private StandbyNinja() {}

    private static final String[] BOTH = {BladeParts.BLADE, BladeParts.SHEATH};
    private static final String[] BLADE = {BladeParts.BLADE};
    private static final String[] SHEATH = {BladeParts.SHEATH};

    private static final Mat4 STAND = new Mat4()
            .translate(0.0f, 0.4f, 0.25f)
            .scale(0.075f, 0.075f, 0.075f)
            .rotate(-30.0f, 0.0f, 0.0f, 1.0f)
            .rotate(-180.0f, 0.0f, 1.0f, 0.0f)
            .translate(0.0f, -12.5f, 0.0f)
            .scale(0.095f, 0.095f, 0.095f)
            .rotate(-90.0f, 0.0f, 0.0f, 1.0f);

    private static final Mat4 SNEAK = new Mat4()
            .translate(0.0f, 0.203125f, 0.0f)
            .rotate(30.0f, 1.0f, 0.0f, 0.0f)
            .mul(STAND);

    // ── 副手：原版渲染（固定忍者位）──────────────────────────────

    private static final Mat4 STAND_OFF = new Mat4()
            .translate(0.0f, 0.4f, 0.25f)
            .scale(0.075f, 0.075f, 0.075f)
            .rotate(-30.0f, 0.0f, 0.0f, 1.0f)
            .rotate(-180.0f, 0.0f, 1.0f, 0.0f)
            .translate(0.0f, -12.5f, 0.0f)
            .scale(0.095f, 0.095f, 0.095f)
            .rotate(-90.0f, 0.0f, 0.0f, 1.0f);

    private static final Mat4 SNEAK_OFF = new Mat4()
            .translate(0.0f, 0.203125f, 0.0f)
            .rotate(30.0f, 1.0f, 0.0f, 0.0f)
            .mul(STAND_OFF);

    /** 站姿：只在这里复制成表，其余变体全部共享它。 */
    private static final Track STAND_TRACK = new Track(BLADE, STAND);
    private static final Track SNEAK_TRACK = new Track(BLADE, SNEAK);
    private static final Track STAND_TRACK_OFF = new Track(BLADE, STAND_OFF);
    private static final Track SNEAK_TRACK_OFF = new Track(BLADE, SNEAK_OFF);

    private static final Track[] BOTH_STAND = {STAND_TRACK.withParts(BOTH)};
    private static final Track[] BOTH_SNEAK = {SNEAK_TRACK.withParts(BOTH)};
    private static final Track[] BLADE_STAND = {STAND_TRACK};
    private static final Track[] BLADE_SNEAK = {SNEAK_TRACK};
    private static final Track[] SHEATH_STAND = {STAND_TRACK.withParts(SHEATH)};
    private static final Track[] SHEATH_SNEAK = {SNEAK_TRACK.withParts(SHEATH)};

    private static final Track[] BOTH_STAND_OFF = {STAND_TRACK_OFF.withParts(BOTH)};
    private static final Track[] BOTH_SNEAK_OFF = {SNEAK_TRACK_OFF.withParts(BOTH)};
    private static final Track[] BLADE_STAND_OFF = {STAND_TRACK_OFF};
    private static final Track[] BLADE_SNEAK_OFF = {SNEAK_TRACK_OFF};
    private static final Track[] SHEATH_STAND_OFF = {STAND_TRACK_OFF.withParts(SHEATH)};
    private static final Track[] SHEATH_SNEAK_OFF = {SNEAK_TRACK_OFF.withParts(SHEATH)};

    /** 这个状态的轨道。{@code offHand} 选副手那一套（原版忍者位）。 */
    public static Track[] tracks(boolean hasScabbard, boolean sneaking, boolean offHand) {
        if (offHand) {
            return hasScabbard ? (sneaking ? BOTH_SNEAK_OFF : BOTH_STAND_OFF)
                    : (sneaking ? BLADE_SNEAK_OFF : BLADE_STAND_OFF);
        }
        return hasScabbard ? (sneaking ? BOTH_SNEAK : BOTH_STAND)
                : (sneaking ? BLADE_SNEAK : BLADE_STAND);
    }

    /** 只要鞘（挥砍时鞘留在挂机位用）。 */
    public static Track[] sheathOnly(boolean sneaking, boolean offHand) {
        if (offHand) return sneaking ? SHEATH_SNEAK_OFF : SHEATH_STAND_OFF;
        return sneaking ? SHEATH_SNEAK : SHEATH_STAND;
    }
}
