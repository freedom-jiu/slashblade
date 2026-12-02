package mods.flammpfeil.slashblade.client.render.move.pose;

/**
 * 常用部件名 —— <b>只是字符串常量，不是枚举、不是位掩码</b>。
 *
 * <p>「部件」的身份就是 OBJ 里的组名，{@link Track#parts} 直接拿组名当标识。
 * 所以：
 * <ul>
 *   <li>新模型有 {@code tassel}（刀穗）这种我们没想过的组，<b>不需要改任何代码</b>，
 *       写 {@code new Track(new String[]{"tassel"}, ...)} 就能动它；</li>
 *   <li>这些常量只是让最常见的那几个组名有名字可写，拼错会编译不过；</li>
 *   <li>用组名而不是自己造一套 ID，是因为 OBJ 作者本来就在命名，
 *       再映射一层只会多一处对不上的风险。</li>
 * </ul>
 *
 * <p>注意：{@code item_blade} 这类「合并好的整把刀」是一个组，拆不出部件 ——
 * 所以部件概念只对<b>手持/世界</b>那套几何有意义，见
 * {@code mods.flammpfeil.slashblade.client.BladeAppearance}。
 */
public final class BladeParts {

    /** 刀身。物品视角下会被换成 {@code item_blade} / {@code item_damaged}。 */
    public static final String BLADE  = "blade";

    /** 鞘。部分模型的组名（8 个模型都有）。 */
    public static final String SHEATH = "sheath";

    /** 刀柄 / 刀镡。模型里存在才画得出来。 */
    public static final String HANDLE = "handle";

    /** 附加特效几何。只有部分模型有（{@code effect} 组）。 */
    public static final String EFFECT = "effect";

    private BladeParts() {}
}
