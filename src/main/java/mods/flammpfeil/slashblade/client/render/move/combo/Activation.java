package mods.flammpfeil.slashblade.client.render.move.combo;

import mods.flammpfeil.slashblade.client.render.BladeState;
import mods.flammpfeil.slashblade.client.render.move.Move;

/**
 * <b>激活判定的上下文</b>：这一次按了什么 + 这把刀是什么 + 上一招是什么。
 *
 * <p>清单里的每一行都拿它做判断，只读、不改，所以判定是纯函数。
 *
 * @param input              这一次的键鼠输入
 * @param state              这一刻的刀与持握状态（有鞘 / cursed / 附魔 / 副手有刀…）
 * @param previous           <b>还在窗口内的</b>上一招；过期就是 {@code null}
 * @param ticksSincePrevious 距上一招多少 tick
 */
public record Activation(BladeInput input, BladeState state, Move previous, int ticksSincePrevious) {

    /**
     * 连段条件：<b>上一招是它，并且还在它的窗口内</b>。
     *
     * <p>窗口属于上一招自己（{@link Move#comboWindow}），所以"打完多久之内还能接"由那一招决定；
     * 过期后 {@code previous} 已经是 {@code null}，这里自然返回 {@code false}。
     */
    public boolean chainFrom(Move previous) {
        return this.previous == previous && ticksSincePrevious <= previous.comboWindow;
    }
}