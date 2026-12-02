package mods.flammpfeil.slashblade.specialattack;

/**
 * <b>所有 SA 的清单</b>：id → 定义。
 *
 * <p>一把刀用 NBT 的 {@code SA} 指向其中一个；没写就是没有 SA（右键长按什么都不放）。
 * 加一个 SA = 在这里加一行，别的代码不用动。
 */
public final class SpecialAttacks {

    /** 斩击维度：原版 {@code saMap.put(0, defaultSA)} 那一招。 */
    public static final SpecialAttack SLASH_DIMENSION =
            new SpecialAttack("slashdim", 10, 8.0f, 3.0, 1.5);

    private static final SpecialAttack[] ALL = {
            SLASH_DIMENSION
    };

    private SpecialAttacks() {}

    /** 按 id 找；找不到返回 {@code null}（就当这把刀没有 SA）。 */
    public static SpecialAttack byId(String id) {
        if (id == null || id.isEmpty()) return null;
        for (SpecialAttack sa : ALL) {
            if (sa.id().equals(id)) return sa;
        }
        return null;
    }

    /** 默认给第一个（新刀不写 NBT 时用它）。 */
    public static SpecialAttack first() {
        return ALL[0];
    }
}
