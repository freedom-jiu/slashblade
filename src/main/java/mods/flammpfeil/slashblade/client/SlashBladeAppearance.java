package mods.flammpfeil.slashblade.client;

import mods.flammpfeil.slashblade.client.render.move.pose.BladeParts;

import java.util.Arrays;

/**
 * <b>外观派生</b>：把轨道声明的组名翻译成「这个视角下真正要画的组名」。
 *
 * <p>这里不判断任何玩法条件（有没有解锁、能不能用这招），只处理<b>视角差异</b>：
 * 8 个模型里，手持用的是分开的几何（{@code blade} / {@code sheath} / {@code handle}），
 * 而物品视角用的是一整把合并好的刀（{@code item_blade} / {@code item_damaged}）。
 *
 * <p>所以规则只有两条：
 * <ul>
 *   <li>物品视角：只有 {@code blade} 有意义，会被换成 {@code item_blade}
 *       （破损则 {@code item_damaged}）；其余组名一律跳过，因为合并组里已经包含它们，
 *       再画一遍就是画两把；</li>
 *   <li>手持视角：组名原样使用，唯一例外是破损时 {@code blade} 换 {@code blade_damaged}。</li>
 * </ul>
 * 未知组名在手持视角会原样传下去——模型里没有这个组时，几何查找会返回空，自然不画。
 *
 * <p>单部件的常见情况返回<b>常量数组</b>，不分配。
 */
public final class SlashBladeAppearance {

    private static final String[] EMPTY = new String[0];

    private static final String[] ITEM_BLADE   = {"item_blade"};
    private static final String[] ITEM_DAMAGED = {"item_damaged"};
    private static final String[] HAND_BLADE   = {"blade"};
    private static final String[] HAND_DAMAGED = {"blade_damaged"};
    private static final String[] HAND_SHEATH  = {"sheath"};
    private static final String[] HAND_HANDLE  = {"handle"};
    private static final String[] HAND_EFFECT  = {"effect"};

    private SlashBladeAppearance() {}

    public static String[] groups(String[] parts, boolean hand, boolean broken) {
        if (parts == null || parts.length == 0) return EMPTY;

        // 物品视角：整把刀是一个合并好的组（item_blade 自带鞘），
        // 所以<b>任何</b>部件都落到同一个组上 —— 入鞘的待机在物品栏里也该显示整把刀。
        // 调用方只在第一条轨道上画一次，避免多轨道时同组画多遍。
        if (!hand) return broken ? ITEM_DAMAGED : ITEM_BLADE;

        if (parts.length == 1) return single(parts[0], broken);

        String[] resolved = new String[parts.length];
        int count = 0;
        for (String part : parts) {
            String group = resolve(part, broken);
            if (group != null) resolved[count++] = group;
        }
        if (count == 0) return EMPTY;
        return count == parts.length ? resolved : Arrays.copyOf(resolved, count);
    }

    /** 手持视角下的单部件解析（物品视角在上层已经短路，不会走到这）。 */
    private static String[] single(String part, boolean broken) {
        if (BladeParts.BLADE.equals(part)) return broken ? HAND_DAMAGED : HAND_BLADE;
        if (BladeParts.SHEATH.equals(part)) return HAND_SHEATH;
        if (BladeParts.HANDLE.equals(part)) return HAND_HANDLE;
        if (BladeParts.EFFECT.equals(part)) return HAND_EFFECT;
        return new String[]{part};        // 自定义部件：原样交给几何查找
    }

    private static String resolve(String part, boolean broken) {
        if (BladeParts.BLADE.equals(part)) return broken ? "blade_damaged" : "blade";
        return part;
    }
}
