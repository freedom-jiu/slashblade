package mods.flammpfeil.slashblade.client.render.move.combo;

import mods.flammpfeil.slashblade.client.render.move.Move;

import net.minecraft.util.EnumHand;

import java.util.function.Predicate;

/**
 * <b>招式清单的一行</b>：还必须按着哪些键 + 什么条件 + 哪一招。
 *
 * <p>清单按按键分组（{@code ItemSlashBlade#slot}），组内<b>先匹配到的生效</b>，
 * 所以具体的写在前面、兜底的写在后面。
 *
 * @param requiredKeys 除了触发键之外，还必须同时按着哪些键（{@code 0} = 没有额外要求）
 * @param active       激活条件：上一招、窗口、附魔、有鞘、cursed、双持…… 只写这一招需要的
 * @param move         招式本身（早就写好的姿态，不含任何条件）
 */
public record Entry(int requiredKeys, Predicate<Activation> active, Move move, EnumHand hand) {

    /** 不要求额外按键（左键 / 右键 / 侧键本身就是触发键）。 */
    public static Entry of(Move move, Predicate<Activation> active) {
        return new Entry(0, active, move, EnumHand.MAIN_HAND);
    }

    /** 这一行由指定的手执行（双持连段里副手刀打的那些）。 */
    public static Entry of(Move move, EnumHand hand, Predicate<Activation> active) {
        return new Entry(0, active, move, hand);
    }

    public static Entry of(int requiredKeys, Move move, Predicate<Activation> active) {
        return new Entry(requiredKeys, active, move, EnumHand.MAIN_HAND);
    }

    /** 组合键：例如侧键 + W + A。 */
    public boolean matches(BladeInput input, Activation activation) {
        return input.has(requiredKeys) && active.test(activation);
    }
}
