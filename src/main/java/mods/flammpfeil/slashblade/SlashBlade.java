package mods.flammpfeil.slashblade;

import mods.flammpfeil.slashblade.core.CommonProxy;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.Mod.EventHandler;
import net.minecraftforge.fml.common.SidedProxy;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;

import static mods.flammpfeil.slashblade.item.ItemSlashBlade.itemslashblade;

@Mod(modid = Reference.MOD_ID, name = Reference.MOD_NAME, version = Reference.VERSION)
public class SlashBlade {

    /** 客户端注入 ClientProxy，服务端注入 CommonProxy；客户端类名只以字符串形式出现。 */
    @SidedProxy(clientSide = "mods.flammpfeil.slashblade.core.ClientProxy",
                serverSide = "mods.flammpfeil.slashblade.core.CommonProxy")
    public static CommonProxy proxy;

    @EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        // 每把刀 = 一份 NBT。等于默认值的字段不会写进去，所以短的和长的是同一套。
        // attack = 攻击力加成（最终伤害 = 1.0 + 此值）；maxDamage 不给就是 50。
        //
        // 这 8 把故意把 hasScabbard / cursed / standby 错开，方便一进游戏就逐个验证组合：
        //   有鞘 / 无鞘 × cursed / 非 cursed × 渲染 1 / pso2 / ninja（外加一把全默认）
        // 缺键 = 有鞘、非 cursed、渲染 1 —— 所以"默认"那两个字段不用写。
        // 有鞘 + 默认 cursed + 默认渲染 1
        itemslashblade.id("sange")
                .model("blade/sange.obj").texture("blade/sange.png")
                .attack(7.0F).maxDamage(800).registry();
        // 无鞘 + cursed（cursed 时挂机仍算有鞘）+ 渲染 2
        itemslashblade.id("agito")
                .model("blade/agito.obj").texture("blade/agito_false.png")
                .attack(7.0F).maxDamage(900)
                .hasScabbard(false).cursed(true).standby("pso2").registry();
        // 有鞘 + 渲染 3
        itemslashblade.id("dios")
                .model("blade/dios.obj").texture("blade/a_tukumo.png")
                .attack(6.5F).maxDamage(700).standby("ninja").registry();
        // 无鞘 + 渲染 2
        itemslashblade.id("muramasa")
                .model("blade/muramasa.obj").texture("blade/muramasa.png")
                .attack(7.5F).maxDamage(850).hasScabbard(false).standby("pso2").registry();
        // 有鞘 + cursed + 渲染 3
        itemslashblade.id("yamato")
                .model("blade/yamato.obj").texture("blade/yamato.png")
                .attack(8.0F).maxDamage(1000).cursed(true).standby("ninja").registry();
        // 无鞘 + 默认 cursed + 默认渲染 1
        itemslashblade.id("yasha")
                .model("blade/yasha.obj").texture("blade/yasha.png")
                .attack(8.0F).maxDamage(1000).hasScabbard(false).registry();
        // 无鞘 + cursed + 渲染 2
        itemslashblade.id("yashaTrue")
                .model("blade/yashaTrue.obj").texture("blade/yasha.png")
                .attack(9.0F).maxDamage(1200)
                .hasScabbard(false).cursed(true).standby("pso2").registry();
        // 全部默认的一把刀：model / texture / hasScabbard / cursed / standby 都不写，
        // 不写 = blade/blade.obj、blade/blade.png、有鞘、非 cursed、渲染 1
        itemslashblade.id("blade").attack(5.0F).maxDamage(250).registry();

        // 客户端：模型 + 渲染器（服务端这些方法都是空实现）
        proxy.setupModelLoader();
        proxy.registerItemModel(itemslashblade);
        // proxy.registerItemModel(ItemSlashBladeFE.itemslashbladeFE);   ← 以后加物品就一行
    }
}
