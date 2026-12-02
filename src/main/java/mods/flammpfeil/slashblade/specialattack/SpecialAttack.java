package mods.flammpfeil.slashblade.specialattack;

/**
 * <b>一个奥义（SA）的定义</b> —— 纯数据，两侧（客户端/服务端）都能安全加载。
 *
 * <p>这里<b>不持有</b> {@code Move}：招式是客户端资源（一张烘好的表），
 * 服务端不需要它。所以 SA 只描述"叫什么、蓄多少、打多疼、打多远"，
 * 由客户端按 {@link #id} 去查对应的招式。
 *
 * @param id          存档里写的名字（NBT 键 {@code SA} 的值），改了会破坏旧存档
 * @param chargeTicks 释放它至少要蓄多少 tick
 * @param damage      单次伤害
 * @param reach       前方判定距离（格）
 * @param width       前方判定宽度（格）
 */
public record SpecialAttack(String id, int chargeTicks, float damage, double reach, double width) {

    public SpecialAttack {
        if (id == null || id.isEmpty()) throw new IllegalArgumentException("SA 必须有名字");
        if (chargeTicks < 0) throw new IllegalArgumentException("蓄力阈值不能为负");
    }
}
