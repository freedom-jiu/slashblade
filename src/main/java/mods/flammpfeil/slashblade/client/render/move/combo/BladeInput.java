package mods.flammpfeil.slashblade.client.render.move.combo;

/**
 * <b>键鼠输入</b> —— 只有键盘和鼠标，别无其他。
 *
 * <p>"有没有鞘""是不是 cursed""有没有附魔""副手有没有刀"都不是输入，
 * 它们是<b>刀这边的事实</b>，见 {@link mods.flammpfeil.slashblade.client.render.BladeState}。
 * 这条边界必须守住：输入只回答"你按了什么"，不回答"你的刀长什么样"。
 *
 * <p>两个数字就够了：
 * <ul>
 *   <li>{@link #keys()}：那一刻<b>还按着</b>哪些键（位或）；</li>
 *   <li>{@link #button()}：是<b>哪个键</b>触发的。</li>
 * </ul>
 */
public record BladeInput(int keys, int button) {

    /** 蹲下。 */
    public static final int SNEAK = 1;
    /** 前进（W）。 */
    public static final int FORWARD = 1 << 1;
    /** 后退（S）。 */
    public static final int BACK = 1 << 2;
    /** 左平移（A）。 */
    public static final int LEFT = 1 << 3;
    /** 右平移（D）。 */
    public static final int RIGHT = 1 << 4;

    /** 鼠标左键（GLFW button 0）。 */
    public static final int ATTACK = 0;
    /** 鼠标右键（GLFW button 1）。 */
    public static final int USE = 1;
    /** 鼠标侧键 4（GLFW button 3）。 */
    public static final int SIDE1 = 3;
    /** 鼠标侧键 5（GLFW button 4）。 */
    public static final int SIDE2 = 4;

    /** 这些位是不是<b>全都</b>按着（{@code mask == 0} 恒真，用不着写特例）。 */
    public boolean has(int mask) {
        return (keys & mask) == mask;
    }

    /** 是不是这个键触发的。 */
    public boolean isButton(int value) {
        return button == value;
    }
}