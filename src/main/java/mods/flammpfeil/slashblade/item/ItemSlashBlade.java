package mods.flammpfeil.slashblade.item;

import com.google.common.collect.Multimap;
import mods.flammpfeil.slashblade.Reference;
import mods.flammpfeil.slashblade.client.render.move.combo.BladeInputs;
import mods.flammpfeil.slashblade.client.render.move.combo.Activation;
import mods.flammpfeil.slashblade.client.render.move.combo.BladeInput;
import mods.flammpfeil.slashblade.client.render.move.combo.Entry;
import mods.flammpfeil.slashblade.client.render.move.Move;
import mods.flammpfeil.slashblade.client.render.move.MoveStandby;
import mods.flammpfeil.slashblade.client.render.move.MoveForce1;
import mods.flammpfeil.slashblade.client.render.move.MoveForce2;
import mods.flammpfeil.slashblade.client.render.move.MoveForce3;
import mods.flammpfeil.slashblade.client.render.move.MoveForce4;
import mods.flammpfeil.slashblade.client.render.move.MoveForce5;
import mods.flammpfeil.slashblade.client.render.move.MoveForce6;
import mods.flammpfeil.slashblade.client.render.move.MoveKiriage;
import mods.flammpfeil.slashblade.client.render.move.MoveKiriorosi;
import mods.flammpfeil.slashblade.client.render.MoveState;
import mods.flammpfeil.slashblade.specialattack.SpecialAttack;
import mods.flammpfeil.slashblade.specialattack.SpecialAttacks;
import mods.flammpfeil.slashblade.client.render.move.MoveSIai;
import mods.flammpfeil.slashblade.client.render.move.MoveSReturnEdge;
import mods.flammpfeil.slashblade.client.render.move.MoveSSlashBlade;
import mods.flammpfeil.slashblade.client.render.move.MoveSSlashEdge;
import mods.flammpfeil.slashblade.client.render.move.MoveSaya1;
import mods.flammpfeil.slashblade.client.render.move.MoveSaya2;
import net.minecraft.enchantment.EnchantmentDurability;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.ai.attributes.AttributeModifier;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Enchantments;
import net.minecraft.inventory.EntityEquipmentSlot;
import net.minecraft.item.Item;
import net.minecraft.item.EnumAction;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ActionResult;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumHand;
import net.minecraft.world.World;
import net.minecraft.nbt.NBTTagCompound;

import java.util.Random;

import static net.minecraftforge.fml.common.registry.ForgeRegistries.ITEMS;

/**
 * 拔刀剑物品：负责「身份」与「属性」。
 * 一把刀 = 同一个 Item 实例 + 一组 NBT，键<b>直接平铺在根 tag</b> 上：
 * {@code SlashBladeID / Model / Texture / AttackDamage / MaxDamage}。
 *
 * <h3>耐久</h3>
 * <ul>
 *   <li><b>最大耐久</b>：NBT 里的 {@code MaxDamage}，每把刀可以不同（{@link #getMaxDamage(ItemStack)}）。</li>
 *   <li><b>实时耐久</b>：就是原版的 {@code Damage} 字段，我们不另存一份。
 *       剩余耐久 = {@code getMaxDamage(stack) - getItemDamage()}。</li>
 *   <li><b>拔刀剑这个物品的属性</b>：耐久耗尽时<b>只折断、不消失</b>。
 *       所以 {@link #damageBlade} 把数值停在上限（= 剩余耐久 0），从不进入原版的销毁流程。</li>
 *   <li><b>折断状态</b>：不存任何标志位 ——「剩余耐久 == 0」这件事本身就是折断，
 *       见 {@link #isBroken(ItemStack)}。耐久被修回 0 以上，它自动就不再是折断。</li>
 * </ul>
 */
public class ItemSlashBlade extends Item {

    public static final String SlashBladeID   = "SlashBladeID";
    public static final String Model          = "Model";
    public static final String Texture        = "Texture";
    public static final String AttackDamage   = "AttackDamage";
    public static final String MaxDamage      = "MaxDamage";
    /**
     * 待机（挂在身上）时用哪个姿态 —— <b>字符串 id</b>，不是数字。
     *
     * <p>值就是 {@code MoveStandby.state(...)} 里 {@code switch} 的 case 标签：
     * {@code "pso2"} = 渲染 2、{@code "ninja"} = 渲染 3，
     * <b>其他一切（含根本没写这个键）= 渲染 1</b>。
     *
     * <p>所以这个键<b>可写可不写</b>：不写的刀照样挂在背后，写错的刀也不会变成空气，
     * 没人需要为了"渲染 1"特意写一个字符串。加一种挂法只是给那个 switch 加一个 case。
     */
    public static final String Standby = "Standby";

    /**
     * 挂机时<b>有没有鞘</b>（boolean）。
     *
     * <p>有鞘 = 挂「刀身 + 鞘」，无鞘 = 只挂刀身本身。
     * 缺键当作<b>有鞘</b>（大多数刀都有鞘）。
     *
     * <p>它只决定挂机时画哪些部件，<b>不决定挂不挂</b> —— 没鞘的刀照样挂，挂的是刀自己。
     */
    public static final String Scabbard = "Scabbard";

    /**
     * <b>刀和鞘连在一起、分不开</b>（cursed，boolean）。缺键 = 分得开。
     *
     * <p>它<b>不是</b>"有没有鞘"的另一种说法，和 {@link #Scabbard} 是两件事。
     * 它的真正用途是<b>招式门控</b>：需要"刀鞘分离"的招式（拔刀、收刀、居合这类）
     * 在它成立时用不了，也就不渲染 —— 哪个招式需要，由那个招式自己声明。
     *
     * <p>附带一条：挂机状态下它算<b>有鞘</b>（既然分不开，挂着自然是连鞘的样子），
     * 见 {@code MoveState.bodyTracks}。
     */
    public static final String Cursed = "Cursed";

    /** <b>这把刀的奥义</b>：{@code SpecialAttacks} 里的 id；缺键 = 没有 SA。 */
    public static final String SA = "SA";



    // ------------------------------------------------------------------
    // 默认值 —— <b>唯一的一份</b>。builder 写 NBT 时用它判"要不要写这个键"，
    // 读取方法在缺键时也返回它。两边引用同一批常量，不会各自跑偏。
    // ------------------------------------------------------------------

    /** 不给模型时用哪个（相对 {@code models/item/}）。 */
    public static final String DEFAULT_MODEL = "blade/blade.obj";
    /** 不给贴图时用哪个（相对 {@code textures/item/}）。 */
    public static final String DEFAULT_TEXTURE = "blade/blade.png";
    public static final float DEFAULT_ATTACK = 0.0F;
    public static final int DEFAULT_MAX_DAMAGE = 50;
    public static final boolean DEFAULT_SCABBARD = true;
    public static final boolean DEFAULT_CURSED = false;
    /** 默认刀光模型（空 = 默认没有刀光，由各刀自己写 NBT）。 */
    public static final String DEFAULT_TRAIL_MODEL = "trail/trail.obj";
    private static final double ATTACK_SPEED = -2.4;
    public static final ItemSlashBlade itemslashblade = new ItemSlashBlade();

    public ItemSlashBlade() {
        setRegistryName(Reference.MOD_ID, "slashblade");
        setTranslationKey(Reference.MOD_ID + ".slashblade");
        setMaxStackSize(1);
        setMaxDamage(DEFAULT_MAX_DAMAGE);
        ITEMS.register(this);
    }

    /**
     * <b>待机招式</b> —— 什么都不做、以及一招打完，都回到它。
     *
     * <p>它和其它招式同级：谁想换一个"默认站姿"，覆盖这个方法就行。
     * 判定器不再把它当特例，只是"没有输入时表里给的那一招"。
     */
    public Move idleMove() {
        return MoveStandby.INSTANCE;
    }

    /**
     * <b>按键 → 候选 → 激活判定 → 招式</b>。
     *
     * <p>清单按按键分组，组内先匹配到的生效；一条都不成立返回 null（这个键暂时没招）。
     */
    public Entry pick(Activation activation) {
        final Entry[] entries = slot(activation.input().button());
        if (entries == null) return null;
        for (Entry entry : entries) {
            if (entry.matches(activation.input(), activation)) return entry;
        }
        return null;
    }

    /** 这个按键的候选招式，按优先级排列 —— 换一套招式就是覆盖这个方法。 */
    protected Entry[] slot(int button) {
        return switch (button) {
            case BladeInput.ATTACK -> ATTACK_SLOT;
            case BladeInput.USE -> USE_SLOT;
            default -> null;
        };
    }

    /** 地面左键：先接续，再兜底。 */
    private static final Entry[] ATTACK_SLOT = {
            Entry.of(MoveKiriorosi.INSTANCE, a -> a.chainFrom(MoveKiriage.INSTANCE)),
            Entry.of(MoveKiriage.INSTANCE, a -> true)
    };

    /** 右键：双持走 Force 链，否则走拔刀链。 */
    private static final Entry[] USE_SLOT = {
            Entry.of(MoveForce2.INSTANCE, net.minecraft.util.EnumHand.OFF_HAND, a -> a.state().offhandBlade() && a.chainFrom(MoveForce1.INSTANCE)),
            Entry.of(MoveForce3.INSTANCE, a -> a.state().offhandBlade() && a.chainFrom(MoveForce2.INSTANCE)),
            Entry.of(MoveForce4.INSTANCE, a -> a.state().offhandBlade() && a.chainFrom(MoveForce3.INSTANCE)),
            Entry.of(MoveForce5.INSTANCE, a -> a.state().offhandBlade() && a.chainFrom(MoveForce4.INSTANCE)),
            Entry.of(MoveForce6.INSTANCE, net.minecraft.util.EnumHand.OFF_HAND, a -> a.state().offhandBlade() && a.chainFrom(MoveForce5.INSTANCE)),
            Entry.of(MoveForce1.INSTANCE, net.minecraft.util.EnumHand.OFF_HAND, a -> a.state().offhandBlade()),
            Entry.of(MoveSaya2.INSTANCE, a -> !a.state().offhandBlade() && a.chainFrom(MoveSaya1.INSTANCE)),
            Entry.of(MoveSIai.INSTANCE, a -> !a.state().offhandBlade() && a.chainFrom(MoveSaya2.INSTANCE)),
            Entry.of(MoveSSlashEdge.INSTANCE, a -> !a.state().offhandBlade() && a.chainFrom(MoveSIai.INSTANCE)),
            Entry.of(MoveSReturnEdge.INSTANCE, a -> !a.state().offhandBlade() && a.chainFrom(MoveSSlashEdge.INSTANCE)),
            Entry.of(MoveSSlashBlade.INSTANCE, a -> !a.state().offhandBlade() && a.chainFrom(MoveSReturnEdge.INSTANCE)),
            Entry.of(MoveSaya1.INSTANCE, a -> !a.state().offhandBlade())
    };

    /**
     * <b>右键 = 出一招</b>。按下瞬间查链、记下"这一招 + 起始 tick"，之后每帧只读这条记录。
     *
     * <p>没有每帧输入检测：这个钩子只有玩家真的右键时才会被调用。
     *
     * <p><b>只在客户端推进</b>：这个钩子在客户端和集成服务端各被调用一次，
     * 两边各推一格的话，一次点击会跳过一招 —— 画面里就只剩隔一招的几格。
     * 而且连段记忆是渲染用的状态，服务端那份除了占内存没有别的作用。
     */
    @Override
    public ActionResult<ItemStack> onItemRightClick(World world, EntityPlayer player, EnumHand hand) {
        final ItemStack stack = player.getHeldItem(hand);
        // 进入"使用中"：按住右键不再每 tick 重发，松手时才判定（见 onPlayerStoppedUsing）
        player.setActiveHand(hand);
        return new ActionResult<>(EnumActionResult.SUCCESS, stack);
    }

    /** 按住多少 tick 算蓄力（短按仍走普通连段）。 */
    private static final int CHARGE_TICKS = 10;

    /**
     * <b>松开右键</b>：短按 = 出普通招式（和以前一样），长按 = 蓄力放 SA。
     *
     * <p>为什么改成"松手才判定"：{@code onItemRightClick} 在没进入使用状态时会被
     * 每 tick 重发，按住右键就会连发招式。现在按下只是 {@code setActiveHand}，
     * 按住期间只有 {@code onUsingTick}，松手走这里<b>一次</b> ——
     * 输入从"每帧轮询"变成"一次事件"，顺带空出了蓄力。
     */
    @Override
    public void onPlayerStoppedUsing(ItemStack stack, World world, EntityLivingBase entity, int timeLeft) {
        if (!(entity instanceof EntityPlayer)) return;
        if (!world.isRemote) return;                     // 只在客户端推进连段
        final EntityPlayer player = (EntityPlayer) entity;

        final int charge = getMaxItemUseDuration(stack) - timeLeft;
        final SpecialAttack sa = getSpecialAttack(stack);
        if (sa != null && charge >= sa.chargeTicks()) {
            MoveState.playSpecial(player, sa);      // 招式在客户端播；伤害以后在服务端算
            return;
        }
        if (charge >= CHARGE_TICKS) return;         // 蓄了但没配 SA：什么都不放

        MoveState.press(player, this, stack, BladeInputs.sample(player, BladeInput.USE));
    }

    /** 蓄力上限（tick）。现在只用于"能否开始蓄力"，SA 招式做好再接。 */
    @Override
    public int getMaxItemUseDuration(ItemStack stack) {
        return 72000;
    }

    /** 不改变手臂姿势（避免出现举刀格挡的摆位）。 */
    @Override
    public EnumAction getItemUseAction(ItemStack stack) {
        return EnumAction.NONE;
    }

    /**
     * 新建一把刀的定义 —— 一路写下来，最后 {@link BladeBuilder#build()} 出 NBT：
     * <pre>{@code
     * itemslashblade.registry(itemslashblade.blade()
     *         .id("sange")
     *         .model("blade/sange.obj")
     *         .attack(7.0F)
     *         .maxDamage(800)
     *         .build());
     * }</pre>
     * 等于默认值的字段不会写进 NBT，所以短的和长的是同一套。
     */
    /** 开始定义一把刀（不写 id）。 */
    public BladeBuilder blade() {
        return new BladeBuilder(this);
    }

    /** 开始定义一把刀，并指定配方识别用的 id。 */
    public BladeBuilder id(String value) {
        return new BladeBuilder(this).id(value);
    }

    /**
     * <b>唯一的注册入口</b>：给一份 NBT，就得到一把刀。
     *
     * <p>两个前端都走这里：Java 用 {@link #blade()} 造 NBT，脚本（CrT）直接拼 NBT，
     * 注册逻辑只有这一份。
     */
    public ItemStack registry(NBTTagCompound tag) {
        final ItemStack stack = new ItemStack(this);
        // 没写 SA 的刀默认给第一个奥义 —— 这样任何刀都能直接试蓄力，
        // 想换/想去掉就在自己的 NBT 里写 SA（空串 = 没有 SA）。
        if (!tag.hasKey(SA)) tag.setString(SA, SpecialAttacks.first().id());
        stack.setTagCompound(tag);
        SlashBladeTab.INSTANCE.add(stack);
        return stack;
    }

    /**
     * 待机姿态键，<b>原样读</b>，不解释。
     *
     * <p>没有 tag、没有这个键、值不是字符串 —— 全都是 {@code ""}。
     * 判断"该挂成什么样"是 {@code MoveStandby.state(...)} 那个 switch 的事：
     * 它认不出来的一律落到 {@code default:}，也就是渲染 1。
     */
    public String getStandby(ItemStack stack) {
        final NBTTagCompound tag = stack.getTagCompound();
        return tag == null ? "" : tag.getString(Standby);
    }

    /**
     * 这把刀<b>自己的</b>「有没有鞘」。缺键 = 有鞘。
     *
     * <p>注意它<b>不等于</b>挂机时该不该画鞘 —— 妖刀（{@link #isCursed}）与鞘绑死，
     * 即使这里说没有鞘，画的时候也算有鞘。最终判断在 {@code MoveState.bodyTracks}。
     */
    public boolean hasScabbard(ItemStack stack) {
        final NBTTagCompound tag = stack.getTagCompound();
        return tag == null || !tag.hasKey(Scabbard) || tag.getBoolean(Scabbard);
    }

    /** 这把刀配置的奥义（NBT 键 {@code SA}）；没写 / 写错 = {@code null}。 */
    public SpecialAttack getSpecialAttack(ItemStack stack) {
        return SpecialAttacks.byId(getString(stack, SA));
    }

    /** 刀和鞘是不是连在一起。缺键 = 分得开。 */
    public boolean isCursed(ItemStack stack) {
        final NBTTagCompound tag = stack.getTagCompound();
        return tag != null && tag.hasKey(Cursed) && tag.getBoolean(Cursed);
    }

    public String getString(ItemStack stack, String key) {
        NBTTagCompound tag = stack.getTagCompound();
        return tag == null ? "" : tag.getString(key);           // getString 缺键 / 类型不符都返回 ""
    }

    public Float getFloat(ItemStack stack, String key) {
        NBTTagCompound tag = stack.getTagCompound();
        return tag == null ? 0.0F : tag.getFloat(key);
    }

    @Override
    public int getMaxDamage(ItemStack stack) {
        final NBTTagCompound tag = stack.getTagCompound();
        if (tag == null || !tag.hasKey(MaxDamage)) return DEFAULT_MAX_DAMAGE;
        return tag.getInteger(MaxDamage);
    }

    /** 模型路径（缺键 = {@link #DEFAULT_MODEL}）。 */
    public String getModel(ItemStack stack) {
        final String value = getString(stack, Model);
        return value.isEmpty() ? DEFAULT_MODEL : value;
    }

    /** 贴图路径（缺键 = {@link #DEFAULT_TEXTURE}）。 */
    public String getTexture(ItemStack stack) {
        final String value = getString(stack, Texture);
        return value.isEmpty() ? DEFAULT_TEXTURE : value;
    }

    /** 攻击力加成（缺键 = {@link #DEFAULT_ATTACK}）。 */
    public float getAttack(ItemStack stack) {
        return getFloat(stack, AttackDamage);
    }

    /**
     * <b>刀光模型</b>（相对 {@code models/item/}）。空串 = 这把刀没有刀光。
     *
     * <p>不进 NBT：NBT 已经装了身份/模型/贴图/攻击力/耐久/待机/鞘/cursed，
     * 再加一个键就变成"什么都在 NBT 里"了。刀光是<b>刀型差异</b>，属于 Java 代码：
     * <pre>{@code
     * public final class ItemMyBlade extends ItemSlashBlade {
     *     @Override public String trailModel() { return "trail/my_wave.obj"; }
     * }
     * }</pre>
     * 想按刀逐把不同（同一类、不同 NBT），再覆盖成带 stack 的版本 —— 但那是例外，不是默认。
     */
    public String trailModel() {
        return DEFAULT_TRAIL_MODEL;
    }

    @Override
    public void setDamage(ItemStack stack, int damage) {
        super.setDamage(stack, damage <= 0 ? 0 : Math.min(damage, getMaxDamage(stack)));
    }

    public boolean damageBlade(ItemStack stack, int amount, EntityLivingBase user) {
        if (amount <= 0) return false;
        if (user instanceof EntityPlayer && ((EntityPlayer) user).capabilities.isCreativeMode) return false;

        final int current = stack.getItemDamage();
        final int max = getMaxDamage(stack);            // 全程只读这一次 NBT
        if (max - current <= 0) return false;           // 剩余耐久已经是 0（已折断）：状态不再变化

        // 耐久附魔：和原版 attemptDamageItem 里的判定同一套
        int unbreaking = EnchantmentHelper.getEnchantmentLevel(Enchantments.UNBREAKING, stack);
        if (unbreaking > 0) {
            Random rand = user.getEntityWorld().rand;
            int negated = 0;
            for (int i = 0; i < amount; i++) {
                if (EnchantmentDurability.negateDamage(stack, unbreaking, rand)) negated++;
            }
            amount -= negated;
            if (amount <= 0) return false;
        }

        // 拔刀剑的固有属性：不可销毁。
        // 所以数值停在「上限」——上限即「剩余耐久 0」，也就是折断，而不是被原版销毁。
        super.setDamage(stack, Math.min(current + amount, max));
        return true;
    }

    public boolean isBroken(ItemStack stack) {
        final int damage = stack.getItemDamage();
        if (damage <= 0) return false;                  // 完好：零 NBT
        return getMaxDamage(stack) - damage <= 0;       // 剩余耐久为 0 → 折断
    }

    /**
     * 主手时给出攻击力 / 攻击速度修正，数值读 NBT，所以每把刀不同。
     * 用的是带 stack 的 {@code getAttributeModifiers(slot, stack)}，
     * 不是已废弃的 {@code getItemAttributeModifiers(slot)}（后者拿不到具体这把刀的数据）。
     */
    @Override
    public Multimap<String, AttributeModifier> getAttributeModifiers(EntityEquipmentSlot slot, ItemStack stack) {
        Multimap<String, AttributeModifier> modifiers = super.getAttributeModifiers(slot, stack);
        if (slot != EntityEquipmentSlot.MAINHAND) return modifiers;

        float attack = getFloat(stack, AttackDamage);
        if (attack > 0.0F) {
            modifiers.put(SharedMonsterAttributes.ATTACK_DAMAGE.getName(),
                    new AttributeModifier(ATTACK_DAMAGE_MODIFIER, "SlashBlade attack", attack, 0));
        }
        modifiers.put(SharedMonsterAttributes.ATTACK_SPEED.getName(),
                new AttributeModifier(ATTACK_SPEED_MODIFIER, "SlashBlade speed", ATTACK_SPEED, 0));
        return modifiers;
    }

    /** 砍中实体扣 1 点耐久。走自己的入口，因此耐久归零只会折断、不会销毁。 */
    @Override
    public boolean hitEntity(ItemStack stack, EntityLivingBase target, EntityLivingBase attacker) {
        damageBlade(stack, 1, attacker);
        return true;
    }

    @Override
    public String getTranslationKey(ItemStack stack) {
        return super.getTranslationKey(stack) + "." + getString(stack, SlashBladeID);
    }
}
