package mods.flammpfeil.slashblade.client.render;

import mods.flammpfeil.slashblade.item.ItemSlashBlade;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumHand;

/**
 * <b>这一把刀 + 这一刻的持握状态</b> —— 激活判定和渲染判定都读它，<b>但它不是输入</b>。
 *
 * <p>输入只有键鼠（{@link mods.flammpfeil.slashblade.client.render.move.combo.BladeInput}）。
 * "副手也拿着刀""有没有鞘""是不是 cursed""有没有附魔"全都是<b>刀这边的事实</b>，
 * 所以放在这里，由清单里的条件去读、由渲染规则去读。
 *
 * <p>解码只发生一次（{@link #of}），之后是纯值。附魔等级按需查（只在激活判定那一刻问）。
 */
public record BladeState(ItemStack stack, boolean hasScabbard, boolean cursed, boolean enchanted,
                         boolean offhandBlade, String standbyKey, EnumHand hand, boolean dualWield) {

    /** 换一只手（渲染副手时用）：其它字段不变。 */
    public BladeState withHand(EnumHand hand, boolean dualWield) {
        return new BladeState(stack, hasScabbard, cursed, enchanted, offhandBlade, standbyKey,
                hand, dualWield);
    }

    /** 从物品和持有者解出这一刻的状态。{@code entity} 可为 {@code null}（没有持握者时）。 */
    public static BladeState of(ItemSlashBlade blade, ItemStack stack, EntityLivingBase entity) {
        return new BladeState(stack,
                blade.hasScabbard(stack),
                blade.isCursed(stack),
                stack.isItemEnchanted(),
                // 只有"另一只手"也是刀才算双持；这把刀本身就在副手时不算
                entity != null && offhandBlade(entity) && entity.getHeldItemOffhand() != stack,
                blade.getStandby(stack),
                EnumHand.MAIN_HAND,
                false);
    }

    private static boolean offhandBlade(EntityLivingBase entity) {
        final ItemStack off = entity.getHeldItemOffhand();
        return !off.isEmpty() && off.getItem() instanceof ItemSlashBlade;
    }
}
