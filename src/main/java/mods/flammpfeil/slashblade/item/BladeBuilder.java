package mods.flammpfeil.slashblade.item;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import static mods.flammpfeil.slashblade.item.ItemSlashBlade.AttackDamage;
import static mods.flammpfeil.slashblade.item.ItemSlashBlade.Cursed;
import static mods.flammpfeil.slashblade.item.ItemSlashBlade.DEFAULT_ATTACK;
import static mods.flammpfeil.slashblade.item.ItemSlashBlade.DEFAULT_CURSED;
import static mods.flammpfeil.slashblade.item.ItemSlashBlade.DEFAULT_MAX_DAMAGE;
import static mods.flammpfeil.slashblade.item.ItemSlashBlade.DEFAULT_MODEL;
import static mods.flammpfeil.slashblade.item.ItemSlashBlade.DEFAULT_SCABBARD;
import static mods.flammpfeil.slashblade.item.ItemSlashBlade.DEFAULT_TEXTURE;
import static mods.flammpfeil.slashblade.item.ItemSlashBlade.MaxDamage;
import static mods.flammpfeil.slashblade.item.ItemSlashBlade.Model;
import static mods.flammpfeil.slashblade.item.ItemSlashBlade.Scabbard;
import static mods.flammpfeil.slashblade.item.ItemSlashBlade.SlashBladeID;
import static mods.flammpfeil.slashblade.item.ItemSlashBlade.Standby;
import static mods.flammpfeil.slashblade.item.ItemSlashBlade.Texture;

/**
 * <b>刀定义 builder</b>：一路写下来，最后 {@link #build()} 出一份 NBT。
 *
 * <p>它只记录<b>你写过什么</b>；等于默认值的字段<b>不写进 NBT</b>。
 * 默认值只有一份，在 {@link ItemSlashBlade} 的 {@code DEFAULT_*} 常量和读取方法里 ——
 * builder 和读取端引用同一批常量，所以不存在"两处默认值对不上"。
 *
 * <p>为什么不是一堆位置参数：Java 没有默认参数，7 个参数的
 * {@code registry(id, model, texture, attack, maxDamage, true, false)} 谁也读不懂，
 * 而且以后加字段会让所有调用点错位。
 */
public final class BladeBuilder {

    /** 造出这份定义的那个物品 —— 链尾的 {@link #registry()} 用它把刀注册进去。 */
    private final ItemSlashBlade owner;

    BladeBuilder(ItemSlashBlade owner) {
        this.owner = owner;
    }

    private String id;
    private String model;
    private String texture;
    private float attack = DEFAULT_ATTACK;
    private int maxDamage = DEFAULT_MAX_DAMAGE;
    private boolean hasScabbard = DEFAULT_SCABBARD;
    private boolean cursed = DEFAULT_CURSED;
    private String standby;

    /** 给配方识别用的字符串，<b>可以没有</b>。 */
    public BladeBuilder id(String value) {
        this.id = value;
        return this;
    }

    /** 模型路径，相对 {@code models/item/}。不写就是 {@link ItemSlashBlade#DEFAULT_MODEL}。 */
    public BladeBuilder model(String value) {
        this.model = value;
        return this;
    }

    /** 贴图路径，相对 {@code textures/item/}。不写就是 {@link ItemSlashBlade#DEFAULT_TEXTURE}。 */
    public BladeBuilder texture(String value) {
        this.texture = value;
        return this;
    }

    public BladeBuilder attack(float value) {
        this.attack = value;
        return this;
    }

    public BladeBuilder maxDamage(int value) {
        this.maxDamage = value;
        return this;
    }

    /** 有没有鞘。不写 = 有鞘。 */
    public BladeBuilder hasScabbard(boolean value) {
        this.hasScabbard = value;
        return this;
    }

    /** 刀和鞘是不是连在一起（分不开）。不写 = 分得开。 */
    public BladeBuilder cursed(boolean value) {
        this.cursed = value;
        return this;
    }

    /** 挂机状态：{@code "pso2"} / {@code "ninja"}。不写 = 渲染 1。 */
    public BladeBuilder standby(String value) {
        this.standby = value;
        return this;
    }

    /**
     * 链尾：把写到这里的定义注册成一把刀。
     *
     * <p>什么都不写也能调 —— 所有字段都有默认值，等于注册一把"默认刀"。
     */
    public ItemStack registry() {
        return owner.registry(build());
    }

    /** 只写"和默认不一样"的那些键。需要原始 NBT 时（比如交给脚本或调试）单独用。 */
    public NBTTagCompound build() {
        final NBTTagCompound tag = new NBTTagCompound();
        if (id != null && !id.isEmpty()) {
            tag.setString(SlashBladeID, id);
        }
        if (model != null && !model.equals(DEFAULT_MODEL)) {
            tag.setString(Model, model);
        }
        if (texture != null && !texture.equals(DEFAULT_TEXTURE)) {
            tag.setString(Texture, texture);
        }
        if (attack != DEFAULT_ATTACK) {
            tag.setFloat(AttackDamage, attack);
        }
        if (maxDamage != DEFAULT_MAX_DAMAGE) {
            tag.setInteger(MaxDamage, maxDamage);
        }
        if (hasScabbard != DEFAULT_SCABBARD) {
            tag.setBoolean(Scabbard, hasScabbard);
        }
        if (cursed != DEFAULT_CURSED) {
            tag.setBoolean(Cursed, cursed);
        }
        if (standby != null && !standby.isEmpty()) {
            tag.setString(Standby, standby);
        }
        return tag;
    }
}
