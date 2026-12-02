package mods.flammpfeil.slashblade.client.render;

import mods.flammpfeil.slashblade.client.render.move.Move;
import mods.flammpfeil.slashblade.client.render.move.MoveStandby;
import mods.flammpfeil.slashblade.client.render.move.pose.Track;
import mods.flammpfeil.slashblade.client.render.gl.Mat4;
import mods.flammpfeil.slashblade.item.ItemSlashBlade;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.RenderPlayer;
import net.minecraft.client.renderer.entity.layers.LayerRenderer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumHand;

/**
 * 第三人称层：画<b>玩家身上</b>的拔刀剑。
 *
 * <p>为什么必须是层，而不是 TEISR：TEISR 的 {@code renderByItem(ItemStack)} 只有物品，
 * <b>没有实体、没有世界空间</b>，画不出"握在手里"和"挂在背后"这种东西。
 * 层由 {@code RenderLivingBase} 在实体模型空间里调用，正是原版 {@code LayerSlashBlade} 的坐标系。
 *
 * <h3>它画什么</h3>
 * 主手播的是<b>当前招式</b>（{@link MoveState#held}），和第一人称是同一个招式、同一个进度：
 * <ul>
 *   <li><b>挂机招式</b> → 按 NBT 的 {@code Standby} 挑一个挂机状态，挂在身上；</li>
 *   <li><b>攻击招式</b> → 握在手里，用 {@link SlashBladeRenderer#renderHeld}。</li>
 * </ul>
 * 两种锚点不同（背上 / 手里），所以切换招式时刀会换位置 —— 这是招式自己的决定，
 * 层只负责把当前招式画出来。
 *
 * <p><b>副手</b>只画挂机位（{@link MoveState#wornTracks}），挂哪儿同样由它自己 NBT 的
 * {@code Standby} 决定 —— 没有"副手专用位"，也没有强制忍者位。它不参与连招，
 * 所以主手挥刀时它待在原地。
 */
public class SlashBladeLayer implements LayerRenderer<AbstractClientPlayer> {

    public SlashBladeLayer(RenderPlayer renderer) {
    }

    @Override
    public void doRenderLayer(AbstractClientPlayer entity,
                              float limbSwing, float limbSwingAmount, float partialTicks,
                              float ageInTicks, float netHeadYaw, float headPitch, float scale) {
        final SlashBladeRenderer renderer = SlashBladeRenderer.getInstance();

        // 副手：<b>不特判、不钉死</b>。挂哪个位置、带不带鞘、蹲姿，全部由它自己的 NBT 决定，
        // 和主手走同一套挂机状态。它不参与连招，所以主手挥刀时它待在原地不动。
        final ItemStack off = entity.getHeldItemOffhand();
        if (isBlade(off)) {
            final ItemSlashBlade offBlade = (ItemSlashBlade) off.getItem();
            renderer.render(off, IDENTITY_POSE, true,
                    MoveState.wornTracks(entity, offBlade, off, true), 0.0f);
        }

        final ItemStack held = entity.getHeldItemMainhand();
        if (!isBlade(held)) return;

        final ItemSlashBlade blade = (ItemSlashBlade) held.getItem();

        // 先推进状态机（held 会清理播完的招式）—— 这一步无论如何都不能跳过，
        // 否则"副手在打"时主手直接 return，ACTIVE 永远清不掉，之后就再也没有动画了。
        final Move move = MoveState.held(entity, blade, held);

        // 这一招是副手在打 → 主手这把挂回身上，不跟着挥
        if (MoveState.handOf(entity) == EnumHand.OFF_HAND) {
            renderer.render(held, IDENTITY_POSE, true,
                    MoveState.wornTracks(entity, blade, held, false), 0.0f);
            return;
        }

        final Track[] tracks = MoveState.bodyTracks(entity, blade, held, true);

        if (move == MoveStandby.INSTANCE) {
            // 挂机招式：姿态是绝对的（就摆在挂机状态那个位置），入口姿态用单位阵
            renderer.render(held, IDENTITY_POSE, true, tracks, 0.0f);
        } else {
            // 其它招式：姿态相对手部，进度和第一人称一模一样
            renderer.renderHeld(held, tracks, MoveState.progress(entity, partialTicks));
        }
    }

    /** 姿态已经烘焙进招式里，所以入口姿态用单位阵。 */
    private static final Mat4 IDENTITY_POSE = new Mat4();

    private static boolean isBlade(ItemStack stack) {
        return !stack.isEmpty() && stack.getItem() instanceof ItemSlashBlade;
    }

    @Override
    public boolean shouldCombineTextures() {
        return false;
    }
}
