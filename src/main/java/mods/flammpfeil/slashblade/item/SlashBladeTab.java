package mods.flammpfeil.slashblade.item;

import mods.flammpfeil.slashblade.Reference;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.item.ItemStack;
import net.minecraft.util.NonNullList;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.ArrayList;
import java.util.List;

/**
 * 拔刀剑创造标签页。
 * 原生 displayAllRelevantItems 遍历的是 Item.REGISTRY，一个 Item 实例只会产生一个裸 stack，
 * 所以这里自己维护「已注册的刀」列表并整表输出。
 */
public class SlashBladeTab extends CreativeTabs {

    public static final SlashBladeTab INSTANCE = new SlashBladeTab();

    private final List<ItemStack> blades = new ArrayList<>();

    private SlashBladeTab() {
        super(Reference.MOD_ID);          // → itemGroup.flammpfeil.slashblade
    }

    public void add(ItemStack stack) {
        blades.add(stack);
    }

    /** 图标就是第一把注册的刀。CreativeTabs.getIcon() 会缓存，只调一次。 */
    @Override
    @SideOnly(Side.CLIENT)
    public ItemStack createIcon() {
        return blades.isEmpty() ? ItemStack.EMPTY : blades.get(0);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void displayAllRelevantItems(NonNullList<ItemStack> items) {
        items.addAll(blades);
    }
}
