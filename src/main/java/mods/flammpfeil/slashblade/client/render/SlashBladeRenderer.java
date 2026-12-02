package mods.flammpfeil.slashblade.client.render;

import mods.flammpfeil.slashblade.client.SlashBladeMeshes;
import mods.flammpfeil.slashblade.client.SlashBladeModels;
import mods.flammpfeil.slashblade.client.SlashBladeTextureManager;
import mods.flammpfeil.slashblade.client.render.move.MoveStandby;
import mods.flammpfeil.slashblade.client.render.move.pose.BladeParts;
import mods.flammpfeil.slashblade.client.render.move.pose.Track;
import mods.flammpfeil.slashblade.client.SlashBladeAppearance;
import mods.flammpfeil.slashblade.client.render.gl.BladeShader;
import mods.flammpfeil.slashblade.client.render.gl.GlDebug;
import mods.flammpfeil.slashblade.client.render.gl.Mat4;
import mods.flammpfeil.slashblade.client.render.gl.SlashBladeDrawBuffers;
import mods.flammpfeil.slashblade.item.ItemSlashBlade;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.renderer.block.model.ItemCameraTransforms;
import net.minecraft.client.renderer.tileentity.TileEntityItemStackRenderer;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fml.common.FMLLog;
import org.lwjgl.BufferUtils;

import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static mods.flammpfeil.slashblade.client.SlashBladeModels.BuiltIn.CURRENT;
import static org.lwjgl.opengl.GL11.GL_MODELVIEW_MATRIX;
import static org.lwjgl.opengl.GL11.GL_PROJECTION_MATRIX;
import static org.lwjgl.opengl.GL11C.GL_TRIANGLES;
import static org.lwjgl.opengl.GL11C.GL_UNSIGNED_INT;
import static org.lwjgl.opengl.GL11C.glGetFloatv;
import static org.lwjgl.opengl.GL30C.glBindVertexArray;
import static org.lwjgl.opengl.GL42C.glDrawElementsInstancedBaseVertexBaseInstance;
import static org.lwjgl.opengl.GL43C.glMultiDrawElementsIndirect;

/**
 * 拔刀剑的绘制入口（TEISR）。
 *
 * <h3>职责边界</h3>
 * 这里<b>只做三件事</b>：取姿态基座、按轨道采样、下发间接绘制。
 * 它<b>不判断</b>「能不能用这招」（那是战斗逻辑的事），也<b>不决定</b>「要画哪些部件」
 * （那是 {@link SlashBladeAppearance} 的纯派生）。所以一条轨道想要什么，就画什么。
 *
 * <h3>为什么撤掉了延迟合批</h3>
 * 之前为了把 GUI 里 36 个格子合成 1 次 drawcall，把 GUI/快捷栏的绘制推迟到
 * {@code GuiContainerEvent.DrawForeground} / {@code RenderGameOverlayEvent.Post} 再统一画。
 * 收益是省下约 35 次 drawcall（几次微秒），代价却很大：
 * <ul>
 *   <li>必须在 GUI 绘制中途插入一个完整渲染阶段，于是要临时改 depth / depthMask /
 *       cull / blend —— 这些状态没法原样还原，会泄漏给同一帧后续的 tooltip、
 *       拖拽物品、文字，表现就是界面<b>闪一下</b>；</li>
 *   <li>三个刷新点（Post(ALL) / DrawScreenEvent.Post / DrawForeground）语义重叠，
 *       谁先触发取决于当前屏幕类型；</li>
 *   <li>实例表与命令表是环形缓冲，被推迟的批在下一次 flush 前可能被后续提交覆盖。</li>
 * </ul>
 * 现在恢复成「提交即绘制」：世界、手持、GUI 全部走同一条路径，状态只由 MC 的
 * {@code GlStateManager} 掌管，我们只负责绑定 VAO / 用着色器 / 发一条
 * {@code glMultiDrawElementsIndirect}。
 */
public class SlashBladeRenderer extends TileEntityItemStackRenderer {

    private static final FloatBuffer PROJ_BUF = BufferUtils.createFloatBuffer(16);
    private static final FloatBuffer MV_BUF = BufferUtils.createFloatBuffer(16);
    private static final IntBuffer STATE_BUF = BufferUtils.createIntBuffer(1);

    /** 每把刀每帧复用的最终 MV：set(基座) → mul(姿态) → mul(轨道) → 写实例。不额外占一块缓冲。 */
    /** 绝对姿态的轨道用它当入口姿态（等于不乘）。 */
    private static final Mat4 TRACK_IDENTITY = new Mat4();
    private static final Mat4 MV_FINAL = new Mat4();

    /** 相机空间绘制时的基座：单位阵，对应原版的 {@code glLoadIdentity()}。 */
    private static final Mat4 IDENTITY_BASE = new Mat4();

    /** 非相机空间时，从 {@code GL_MODELVIEW_MATRIX} 读回来的基座（Mat4 形式，便于和上面一起选）。 */
    private static final Mat4 VIEW_BASE = new Mat4();

    /** 采样轨道姿态的落点。一条轨道用完立刻被消费，所以一条就够。 */
    private static final Mat4 TRACK_MAT = new Mat4();

    /**
     * 刀光的<b>包络矩阵</b>：{@code rotate(10°·(1-alpha), Z) × scale(1, 2·alpha, 1)}。
     *
     * <p>它原来活在顶点着色器里（{@code local.y *= a*2; local.xy = rot(...)}），
     * 靠 {@code uTime} 自己算进度。现在进度由 CPU 给，包络就在 CPU 上乘进 MV 里，
     * 着色器只剩一条 {@code uProj * mv * pos} —— 连"刀光"这个概念都不需要知道。
     */
    private static final Mat4 TRAIL_ENV = new Mat4();

    /** 刀光的最终 MV（刀身 MV × 包络）。单独一块，避免把 MV_FINAL 改掉。 */
    private static final Mat4 TRAIL_MV = new Mat4();

    // ─────────────────────────── 姿态矩阵（自己算，不再碰固定管线矩阵栈）───────────────────────────
    //
    // 下面这几串调用顺序与原来 glTranslatef / glRotatef / glScalef 的顺序逐行对应：
    // 固定管线是「后乘」（glTranslatef 等价于 current = current * T），Mat4 的
    // translate / rotate / scale 同样是后乘，所以搬过来不需要调换任何顺序。
    //
    // RenderItem:140 在调 renderByItem 之前固定做了 translate(-0.5, -0.5, -0.5)，
    // 所以每个姿态开头都要 +0.5 抵消一次。

    // ── 手持链 ─────────────────────────────────────────────────────────────
    //
    // 逐行对应 LayerSlashBlade.render():631-650 与 :842-843 —— 这是<b>手持刀</b>的真实链，
    // 第一人称和第三人称用的是同一段（原版第一人称也是调 layer 的这个方法）。
    //
    //     glTranslatef(ax, ay, az);              // NBT adjustX/Y/Z ÷ 10，默认 0
    //     glTranslatef(0.25f, 0.4f, -0.5f);
    //     glScalef(0.075f, 0.075f, 0.075f);
    //     glRotatef(60.0f, 1, 0, 0);
    //     glRotatef(-20.0f, 0, 0, 1);
    //     glRotatef(90.0f, 0, 1.0f, 0);
    //   ...
    //     glScalef(0.095f, 0.095f, 0.095f);
    //     glRotatef(-90.0f, 0, 0, 1);
    //
    // 净缩放 0.075 × 0.095 = 0.007125。之前把两级合并成 0.0095、并漏掉中间三个旋转，
    // 结果就是刀"立在中屏"——那三个旋转才是决定它斜过来的东西。

    /** 手持时相对手掌的偏移（对应原版 NBT 的 adjustX/Y/Z ÷ 10）。平时保持 0。 */
    private static final float HAND_OFFSET_X = 0.0f;
    private static final float HAND_OFFSET_Y = 0.0f;
    private static final float HAND_OFFSET_Z = 0.0f;

    /**
     * <b>手持基座</b> —— 原版命中链的前半段，不含 {@code RenderItem:140} 的 -0.5 抵消。
     *
     * <p>它只负责"刀放在哪、朝哪"，<b>不</b>含刀自身那一段（见 {@link #BLADE_LOCAL}）：
     * 招式姿态必须夹在两者之间，否则招式里的轴心偏移会落在错误的缩放空间里。
     */
    private static final Mat4 HAND_BASE = new Mat4()
            .translate(HAND_OFFSET_X, HAND_OFFSET_Y, HAND_OFFSET_Z)
            .translate(0.25f, 0.4f, -0.5f)
            .scale(0.075f, 0.075f, 0.075f)
            .rotate(60.0f, 1.0f, 0.0f, 0.0f)             // 刀身朝前倾
            .rotate(-20.0f, 0.0f, 0.0f, 1.0f)            // 刃口外翻
            .rotate(90.0f, 0.0f, 1.0f, 0.0f);            // 横向朝向

    /**
     * <b>刀自身</b>那一段：{@code scale(0.095)} + {@code rotate(-90, Z)}。
     *
     * <p><b>必须乘在招式姿态之后</b>。原版就是这种嵌套（{@code LayerSlashBlade:842-844}）：
     * 招式里的 {@code ±10 / ±8} 是<b>旋转轴心偏移</b>，它在 {@code 0.075} 那个空间里；
     * 放到 {@code 0.095} 之后会被缩到近乎 0，刀就变成"自己绕柄打转"而不是"甩出去"。
     */
    private static final Mat4 BLADE_LOCAL = new Mat4()
            .scale(0.095f, 0.095f, 0.095f)
            .rotate(-90.0f, 0.0f, 0.0f, 1.0f);           // 模型自身朝向

    /**
     * 第一人称 —— <b>相机空间</b>。
     *
     * <p>原版 {@code BladeFirstPersonRender:53} 先 {@code loadIdentity()} 把手部矩阵整个丢掉，
     * 再在相机空间（单位是<b>米</b>）里摆。我们在 TEISR 里拿不到"干净的"相机矩阵，
     * 但有等价手段：绘制时基座用单位阵（{@code cameraSpace = true}），
     * 物品立方体那段矩阵就完全不参与运算。
     *
     * <p>外链照抄 {@code BladeFirstPersonRender:58-88} 的 old-style <b>普通站立</b>分支
     * （{@code translate(-0.35, -0.1, -0.8)} + {@code rotate(-3, X)}），末尾再接手持链核心
     * —— 原版 {@code BladeFirstPersonRender:93} 就是这么调 {@code layer.doRenderLayer} 的。
     */
    private static final Mat4 POSE_FIRST_PERSON = new Mat4();
    /** 第一人称<b>左手</b>的入口：右手入口的 X 镜像（S·M·S，det 仍 +1，模型不翻面）。 */
    private static final Mat4 POSE_FIRST_PERSON_LEFT = new Mat4();

    /** 镜像矩阵 S = diag(-1,1,1)：{@code out = S · src · S}。 */
    private static final Mat4 MIRROR_X = new Mat4().scale(-1.0f, 1.0f, 1.0f);

    private static void mirrorX(Mat4 src, Mat4 out) {
        out.set(MIRROR_X).mul(src).mul(MIRROR_X);
    }

    /**
     * 第一人称跟随视角俯仰的<b>系数</b>。
     *
     * <ul>
     *   <li>{@code 0.0} —— 完全粘在屏幕上，抬头低头都不跑（<b>vanilla 手持物品的行为</b>）。</li>
     *   <li>{@code 1.0} —— 原版 {@code BladeFirstPersonRender:60} 的写法：整把刀绕相机原点转，
     *       抬头时会沉到视野外（实测约 50° 以上就看不见了）。</li>
     * </ul>
     *
     * <p>原版写的是 1.0，但那样抬头刀就消失了 —— 先用 0，想要"刀跟着脑袋抬"再往上调。
     */
    private static final float FPV_PITCH_FOLLOW = 0.0f;

    /**
     * <b>相机空间里的「玩家模型空间」入口</b> —— 第一人称的外链。
     *
     * <p>原版的做法就是 {@code loadIdentity()} 加这一段偏移，然后<b>照常调用同一个 layer</b>
     * （{@code BladeFirstPersonRender:43-58}）。所以第一人称和第三人称看到的是
     * <b>同一套挂机姿态</b>，区别只有这个入口矩阵。
     */
    private static final Mat4 FPV_BODY = new Mat4();

    /** 每帧重建：{@link #FPV_BODY} 与它乘上手持基座后的那一份（攻击招式用）。 */
    private static void buildFirstPersonPose() {
        final Minecraft mc = Minecraft.getMinecraft();
        final EntityPlayerSP player = mc.player;
        final float partial = mc.getRenderPartialTicks();
        final float pitch = player == null
                ? 0.0f
                : interpolateRotation(player.prevRotationPitch, player.rotationPitch, partial);

        FPV_BODY.identity()
                .rotate(pitch * FPV_PITCH_FOLLOW, 1.0f, 0.0f, 0.0f)   // 跟随俯仰（系数见下）
                .translate(-0.35f, -0.1f, -0.8f)              // 原版：左下、略微下压
                .rotate(-3.0f, 1.0f, 0.0f, 0.0f)
                .rotate(180.0f, 0.0f, 0.0f, 1.0f)             // 翻正
                .translate(0.0f, 0.25f, 0.0f)
                .rotate(-25.0f, 0.9f, 0.1f, 0.0f)             // 斜握
                .scale(1.2f, 1.0f, 1.0f);                     // 原版：横向压扁一点
        // 攻击招式是"相对手"的姿态，要再乘手持基座；挂机姿态是绝对的，只乘 FPV_BODY
        POSE_FIRST_PERSON.set(FPV_BODY).mul(HAND_BASE);
        // 左手：同一套入口镜像到另一侧（位置、朝向都对称，模型本身不翻）
        mirrorX(POSE_FIRST_PERSON, POSE_FIRST_PERSON_LEFT);
    }

    /** 角度插值，与 {@code EntityLivingBase.applyRotations} 同式。 */
    private static float interpolateRotation(float prev, float current, float partial) {
        float delta = current - prev;
        while (delta < -180.0f) delta += 360.0f;
        while (delta >= 180.0f) delta -= 360.0f;
        return prev + partial * delta;
    }

    /** 物品栏：原版用 0.008（BladeSpecialRender:207-208），比其它视角略小一圈。 */
    private static final Mat4 POSE_GUI = new Mat4()
            .translate(0.5f, 0.5f, 0.5f)                 // 抵消 RenderItem:140
            .scale(0.008f, 0.008f, 0.008f);

    /**
     * 展示框：vanilla 在 RenderItemFrame:128 已经做了 scale(0.5)，所以这里的数值是它的 2 倍。
     * 180° 绕 Y 轴 —— 与原来 MixinRenderItemFrame 的 glRotatef(180, 0, 1, 0) 一致，作用是翻转正反面。
     */
    private static final Mat4 POSE_FIXED = new Mat4()
            .translate(0.5f, 0.5f, 0.5f)                 // 抵消 RenderItem:140
            .rotate(180.0f, 0.0f, 1.0f, 0.0f)            // 翻正反面（X 镜像）
            .scale(0.008f, 0.008f, 0.008f);

    /** GROUND / HEAD / NONE 统一走这里。 */
    private static final Mat4 POSE_DEFAULT = new Mat4()
            .translate(0.5f, 0.5f, 0.5f)                 // 抵消 RenderItem:140
            .scale(0.0095f, 0.0095f, 0.0095f);

    /** 读固定管线当前的矩阵到 out，作为我们自己矩阵运算的基座。 */
    private static void readMatrix(int pname, FloatBuffer out) {
        out.clear();
        glGetFloatv(pname, out);
        // 这两行不是多余的：LWJGL 目前不移动 position，但把它钉死在这里，
        // Mat4.set() 依赖「position 就是第 0 个元素」这个前提，将来换版本也不会静默出错。
        out.position(0);
        out.limit(16);
    }

    /**
     * 一帧要画的内容：若干段已有几何 + 一张贴图。
     *
     * <p>几何区间直接指向全局网格池，所以这里<b>不持有 GL 资源</b>；同一个组无论被多少种
     * 状态组合用到，池子里都只有一份。
     */
    public record RenderBatch(SlashBladeMeshes.Range[] ranges, int drawCount,
                              SlashBladeTextureManager.TextureId texture) {}

    /** 模型路径#组名+贴图路径 → 可直接下发的批记录。 */
    private final Map<String, RenderBatch> batchCache = new ConcurrentHashMap<>();

    private static final ThreadLocal<StringBuilder> KEY_BUILDER =
        ThreadLocal.withInitial(() -> new StringBuilder(128));

    /**
     * 绘制路径开关。
     *
     * <ul>
     *   <li>{@code true}：{@code glMultiDrawElementsIndirect}，一次调用画完一整批 —— 本来的设计；</li>
     *   <li>{@code false}：逐段 {@code glDrawElementsInstancedBaseVertexBaseInstance}，不碰间接缓冲。</li>
     * </ul>
     *
     * <p>如果 {@code renderer.multiDraw} 那一行还在报 {@code GL_INVALID_OPERATION (0x502)}，
     * 把它改成 {@code false} 即可 —— 两条路写的是同一份实例数据和同一份几何，
     * 唯一差别就是要不要经过「间接命令」这一层。
     */
    private static final boolean USE_INDIRECT_DRAW = true;


    private static final SlashBladeRenderer INSTANCE = new SlashBladeRenderer();
    public static SlashBladeRenderer getInstance() {return INSTANCE;}


    /**
     * 第三人称「握在手里」的刀 —— 攻击招式用它。
     *
     * <p>入口姿态是 {@link #HAND_BASE}：实体模型空间和相机空间是同一个尺度（1 单位 = 1 格），
     * 所以不需要任何换算；刀自身那一段由 {@link #render} 在招式姿态之后补上。
     */
    public void renderHeld(ItemStack stack, Track[] tracks, float progress) {
        renderHand(stack, HAND_BASE, tracks, progress, false);
    }

    @Override
    public void renderByItem(ItemStack stack) {
        if (!(stack.getItem() instanceof ItemSlashBlade)) return;

        ItemCameraTransforms.TransformType type = CURRENT;
        if (type == null) type = ItemCameraTransforms.TransformType.NONE;

        // 同一帧里主手、副手各画一次，CURRENT 可能还留着主手那次的类型 ——
        // 用"这个栈是不是主手"来纠正，否则副手会走右手分支。
        final EntityPlayerSP owner = Minecraft.getMinecraft().player;
        if (owner != null && stack != owner.getHeldItemMainhand()) {
            if (type == ItemCameraTransforms.TransformType.FIRST_PERSON_RIGHT_HAND) {
                type = ItemCameraTransforms.TransformType.FIRST_PERSON_LEFT_HAND;
            } else if (type == ItemCameraTransforms.TransformType.THIRD_PERSON_RIGHT_HAND) {
                type = ItemCameraTransforms.TransformType.THIRD_PERSON_LEFT_HAND;
            }
        }

        switch (type) {
            // 原版第一人称<b>不画副手</b>（{@code BladeFirstPersonRender:57-59} 的
            // {@code disableOffhandRendering}）：左手那把只存在于第三人称的挂机位。
            case FIRST_PERSON_LEFT_HAND -> {
                buildFirstPersonPose();
                final EntityPlayerSP player = Minecraft.getMinecraft().player;
                final ItemSlashBlade blade = (ItemSlashBlade) stack.getItem();
                // 副手和主手同一套规则：待机 = 握在手里，出招 = 播招式，只是入口镜像到左侧
                if (MoveState.held(player, blade, stack) == MoveStandby.INSTANCE) {
                    renderHand(stack, POSE_FIRST_PERSON_LEFT,
                            MoveState.wornTracks(player, blade, stack, true), 0.0f, true);
                } else {
                    renderHand(stack, POSE_FIRST_PERSON_LEFT,
                            MoveState.bodyTracks(player, blade, stack, false),
                            MoveState.progress(player, Minecraft.getMinecraft().getRenderPartialTicks()),
                            true);
                }
            }
            case FIRST_PERSON_RIGHT_HAND -> {
                buildFirstPersonPose();
                final EntityPlayerSP player = Minecraft.getMinecraft().player;
                final ItemSlashBlade blade = (ItemSlashBlade) stack.getItem();
                // 挂机：第一人称画的是"握在手里"的刀，<b>不是</b>背上/腰上的挂机位。
                // 挂机位是实体模型空间的绝对姿态，硬塞进相机空间会变成贴在镜头前的一大坨；
                // 所以这里用和攻击招式相同的入口（POSE_FIRST_PERSON）+ 刀自身，
                // 姿态用待机那条单位阵 —— 等价于"静止地握着"。
                if (MoveState.held(player, blade, stack) == MoveStandby.INSTANCE) {
                    // 待机同样按三态画：无鞘只有刀；有鞘（非 cursed）刀+鞘都停在单位阵，
                    // 视觉上就是"收在鞘里"；cursed 合成一件。位置与 standby 无关。
                    final BladeState idleState = BladeState.of(blade, stack, player);
                    renderHand(stack, POSE_FIRST_PERSON,
                            MoveStandby.INSTANCE.tracksFor(false, idleState, player.isSneaking()),
                            0.0f, true);
                } else {
                    // 攻击招式：播哪个招式、播到哪，全交给 MoveState —— 渲染器自己不判断。
                    renderHand(stack, POSE_FIRST_PERSON,
                            MoveState.bodyTracks(player, blade, stack, false),
                            MoveState.progress(player, Minecraft.getMinecraft().getRenderPartialTicks()),
                            true);
                }
            }
            // 第三人称<b>不画</b>：原版在这里也是空的（{@code BladeSpecialRender} 只负责转派，
            // {@code BladeFirstPersonRender.render()} 首行判断不是第一人称就 return）。
            // 第三人称的刀由 {@link SlashBladeLayer} 在实体模型空间里画 —— 那是唯一能拿到
            // 「相机 × 实体模型」而没有「手持物品链」的地方。
            case THIRD_PERSON_LEFT_HAND, THIRD_PERSON_RIGHT_HAND -> { }
            case GUI -> render(stack, POSE_GUI, false, MoveStandby.INSTANCE.tracks(), 0.0f);
            case FIXED -> render(stack, POSE_FIXED, false, MoveStandby.INSTANCE.tracks(), 0.0f);
            default -> render(stack, POSE_DEFAULT, false, MoveStandby.INSTANCE.tracks(), 0.0f);
        }
    }

    /**
     * @param hand     手持视角（{@code true}）还是物品视角（{@code false}）——
     *                 OBJ 里这是两套不同的几何（{@code blade} 对 {@code item_blade}）
     * @param tracks   要画的轨道（一条轨道 = 一段部件 + 一个姿态）
     * @param progress 归一化进度 0..1；待机 / 固定姿态用 0
     */
    public void render(ItemStack stack, Mat4 pose, boolean hand, Track[] tracks, float progress) {
        render(stack, pose, hand, tracks, progress, false, null);
    }

    /**
     * <b>手持空间</b>的一条路径：{@code MV = 基座 × 入口姿态 × 招式姿态 × 刀自身}。
     *
     * <p>多出来的最后一段（{@link #BLADE_LOCAL}）只有这里才乘 —— 挂机状态是把
     * "刀自身"写在自己姿态里的，如果统一再乘一次，刀会缩小 10 倍。
     */
    public void renderHand(ItemStack stack, Mat4 entryPose, Track[] tracks, float progress, boolean cameraSpace) {
        render(stack, entryPose, true, tracks, progress, cameraSpace, BLADE_LOCAL);
    }

    /**
     * @param cameraSpace {@code true} = 姿态在<b>相机空间</b>里（第一人称）。
     *                    此时基座用单位阵，不乘物品立方体的矩阵 —— 等价原版的 {@code loadIdentity()}。
     */
    public void render(ItemStack stack, Mat4 pose, boolean hand, Track[] tracks, float progress,
                       boolean cameraSpace) {
        render(stack, pose, hand, tracks, progress, cameraSpace, null);
    }

    /**
     * @param post 画完招式姿态之后还要乘的一段（手持空间用 {@link #BLADE_LOCAL}），可为 {@code null}
     */
    private void render(ItemStack stack, Mat4 pose, boolean hand, Track[] tracks, float progress,
                        boolean cameraSpace, Mat4 post) {
        if (!(stack.getItem() instanceof ItemSlashBlade blade)) return;

        // 模型/贴图路径：缺键时由读取器补默认值，这里不再自己判断
        final String modelPath = blade.getModel(stack);
        final String texturePath = blade.getTexture(stack);

        // 着色器是唯一渲染路径：首次调用编译+链接，之后只是一次 boolean 判断。
        if (!BladeShader.ensure()) return;

        // 耐久耗尽（折断）→ 换成「破损」那套几何。
        final boolean broken = blade.isBroken(stack);

        // 【矩阵】投影总是从固定管线读（相机空间和物品空间用的是同一个投影）。
        // modelview 只在非相机空间时读：物品视角 / 手部视角的变换都是 GlStateManager 做的，
        // 不读就得自己重建 MC 的相机矩阵 —— 那是更糟的方案；
        // 第一人称则相反，姿态本来就在相机空间，乘上物品立方体矩阵才是错的。
        readMatrix(GL_PROJECTION_MATRIX, PROJ_BUF);
        if (!cameraSpace) {
            readMatrix(GL_MODELVIEW_MATRIX, MV_BUF);
            VIEW_BASE.set(MV_BUF);
        }

        GlDebug.check("renderer.entry hand=" + hand);

        // 【动画采样】每条轨道一个「相对姿态」。进度由调用方给（待机恒 0）。
        if (tracks == null || tracks.length == 0) return;

        SlashBladeDrawBuffers buffers = SlashBladeDrawBuffers.getInstance();

        // 【绘制】VAO / 间接缓冲 / 纹理数组 / SSBO 都是全局唯一的，
        // 后三者在创建时就绑定好了（原版 MC 不碰这些 target），这里只需要 VAO。
        // 不查 `GL_VERTEX_ARRAY_BINDING`：那是每次绘制一次驱动往返。
        // 原版 MC 1.12.2 全程只用固定管线 + 客户端数组，<b>从不绑定 VAO</b>，
        // 所以"之前绑的"一定是 0；收尾时直接绑回 0 即可，语义完全等价。
        // （如果以后有别的 GL4 模组也用了 VAO，这里再恢复查询即可。）

        glBindVertexArray(SlashBladeMeshes.getInstance().vao());
        try {
            BladeShader.use();
            BladeShader.setProj(PROJ_BUF);

            // 物品视角只有一个合并组，多轨道会把同一组画多遍 —— 所以只走第一条轨道。
            final int trackCount = hand ? tracks.length : Math.min(tracks.length, 1);
            for (int t = 0; t < trackCount; t++) {
                final Track track = tracks[t];
                // 这条轨道作用在哪些部件 → 这个视角下真实存在的组名
                final String[] groups = SlashBladeAppearance.groups(track.parts, hand, broken);
                if (groups.length == 0) continue;

                // 轨道可以指定自己的模型（刀光来自另一个 OBJ）；没指定就用刀的模型
                final String trackModel = track.modelOverride != null ? track.modelOverride : modelPath;
                final RenderBatch batch = batchFor(trackModel, texturePath, groups);
                if (batch == null || batch.drawCount == 0) continue;

                // 【唯一的姿态路径】基座 × 入口姿态 × 这条轨道采样出来的姿态。
                // 表是招式在构造期烘好的，这里只有一次索引 + 一次 16 float 拷贝 ——
                // 渲染器不认识任何具体招式，也不需要知道"第几行"。
                //
                // 相对姿态（刀身）要乘入口姿态；绝对姿态（背后的鞘）自带位置，
                // 再乘入口姿态会被变换两遍、压成一条细线挂在挥刀的位置上。
                // 相机空间里 pose 就是"玩家模型空间"的入口，绝对姿态（挂机位）也得乘它。
                // 入口矩阵三选一：
                //   · 相机空间的轨道（第一人称左侧的鞘）→ 不乘，它自己就是终点；
                //   · 手部空间（刀身）或整个视角都在相机里 → 乘入口；
                //   · 绝对姿态（背后的鞘）→ 不乘，姿态自带位置。
                final Mat4 entry = track.cameraSpace
                        ? TRACK_IDENTITY
                        : (cameraSpace || track.handRelative ? pose : TRACK_IDENTITY);
                MV_FINAL.set(cameraSpace ? IDENTITY_BASE : VIEW_BASE)
                        .mul(entry)
                        .mul(track.sample(progress, TRACK_MAT));
                if (post != null && track.handRelative) MV_FINAL.mul(post);

                final int instance = buffers.writeInstance(MV_FINAL, batch.texture);
                if (instance < 0) break;

                if (USE_INDIRECT_DRAW) {
                    final int commandOffset = buffers.writeCommands(batch.ranges, instance);
                    if (commandOffset < 0) break;
                    glMultiDrawElementsIndirect(GL_TRIANGLES, GL_UNSIGNED_INT,
                            commandOffset, batch.drawCount, 0);
                    GlDebug.check("renderer.multiDraw cmd=" + batch.drawCount);
                } else {
                    // firstIndex 是「全局 EBO 里的索引下标」，这里要换算成字节偏移。
                    for (SlashBladeMeshes.Range range : batch.ranges) {
                        glDrawElementsInstancedBaseVertexBaseInstance(
                                GL_TRIANGLES, range.indexCount(), GL_UNSIGNED_INT,
                                (long) range.firstIndex() * 4L,
                                1, range.baseVertex(), instance);
                    }
                    GlDebug.check("renderer.draw ranges=" + batch.drawCount);
                }

                // 【刀光】紧跟在刀身之后画，复用上面刚算好的 MV_FINAL ——
                // 姿态天然和刀身一致（原版也是把刀光压在刀身变换里画的），
                // 只多乘一段包络。只在手持空间画；绝对姿态（背后的鞘）没有刀光。
                // 只有"画刀身"的轨道才有刀光：第一人称的鞘也是手部空间轨道，
                // 但它画的不是刀 —— 不判这一下，鞘会拖出一条刀光。
                if (post != null && track.handRelative && drawsBlade(track.parts)) {
                    drawTrail(blade, buffers, MV_FINAL, progress);
                }
            }
        } finally {
            // glUseProgram(0) 回到固定管线，正好是 MC 1.12.2 期望的静止状态；
            // 放在 finally 里保证任何异常都不会把着色器留在激活状态污染后续渲染。
            BladeShader.stop();
            glBindVertexArray(0);
            GlDebug.check("renderer.exit");
        }
    }

    /**
     * 刀光：和刀身<b>同一个实例矩阵</b>（{@code mv} 是刚算好的那个），只换模型/贴图/混合。
     *
     * <p>包络（{@code alpha = sin(p·π)} 的压扁 + 10° 旋转）也在这里算进矩阵。
     * 它原来在顶点着色器里靠 {@code uTime} 自己推，现在跟着招式一起在 CPU 上走 ——
     * 着色器只有一条 {@code uProj × mv × pos}，没有时间、没有查表。
     *
     * <p>为什么放在这里而不是"帧末统一画"：帧末挂点要跨模块收集请求，很容易出问题；
     * 这里只是紧跟刀身多一条命令 + 一次状态切换，代价可控。
     */
    private void drawTrail(ItemSlashBlade blade, SlashBladeDrawBuffers buffers,
                           Mat4 mv, float progress) {
        final String trail = blade.trailModel();
        if (trail.isEmpty()) return;

        final RenderBatch trailBatch = batchFor(trail, "trail/trail.png", TRAIL_PARTS);
        if (trailBatch == null || trailBatch.drawCount == 0) return;

        // 包络：alpha = sin(p·π)，两端 0、中间 1。
        // 刀光和刀身共用同一个 MV（所以姿态天然一致），只多乘一段包络。
        final float alpha = (float) Math.sin(clamp01(progress) * Math.PI);
        // 两端包络为 0：几何被压成一条线，画了也看不见 —— 直接不发命令。
        if (alpha < 0.001f) return;
        TRAIL_ENV.identity()
                .rotate(10.0f * (1.0f - alpha), 0.0f, 0.0f, 1.0f)
                .scale(1.0f, alpha * 2.0f, 1.0f);
        TRAIL_MV.set(mv).mul(TRAIL_ENV);

        final int trailInstance = buffers.writeInstance(TRAIL_MV, trailBatch.texture, alpha);
        if (trailInstance < 0) return;
        final int commandOffset = buffers.writeCommands(trailBatch.ranges, trailInstance);
        if (commandOffset < 0) return;

        // 相加混合 + 不写深度：发光带的标准画法
        org.lwjgl.opengl.GL11C.glEnable(org.lwjgl.opengl.GL11C.GL_BLEND);
        org.lwjgl.opengl.GL11C.glBlendFunc(org.lwjgl.opengl.GL11C.GL_SRC_ALPHA,
                org.lwjgl.opengl.GL11C.GL_ONE);
        org.lwjgl.opengl.GL11C.glDepthMask(false);
        glMultiDrawElementsIndirect(GL_TRIANGLES, GL_UNSIGNED_INT,
                commandOffset, trailBatch.drawCount, 0);
        org.lwjgl.opengl.GL11C.glDepthMask(true);
        org.lwjgl.opengl.GL11C.glDisable(org.lwjgl.opengl.GL11C.GL_BLEND);
    }

    /** 刀光模型的组名（trail.obj 里只有一个组）。 */
    private static final String[] TRAIL_PARTS = {"obj1"};

    /** 批记录没命中就算一次键、查一次表；命中路径不碰任何 GL。 */
    private RenderBatch batchFor(String modelPath, String texturePath, String[] groups) {
        StringBuilder sb = KEY_BUILDER.get();
        sb.setLength(0);
        sb.append(modelPath).append('#');
        appendGroups(sb, groups);
        sb.append('+').append(texturePath);
        final String batchKey = sb.toString();

        RenderBatch batch = batchCache.get(batchKey);
        if (batch == null) {
            batch = buildBatch(modelPath, texturePath, groups);
            if (batch == null) return null;      // 资源还在异步加载，这一帧不画
            batchCache.put(batchKey, batch);
        }
        return batch;
    }

    /**
     * 批记录没命中时走这里。三种资源（贴图 / 模型 / 几何）各自按需加载，
     * 只要有一项还没到就直接返回 null（这一帧不画），并保证加载任务已经排上。
     */
    private RenderBatch buildBatch(String modelPath, String texturePath, String[] groups) {
        SlashBladeTextureManager textures = SlashBladeTextureManager.getInstance();
        SlashBladeModels models = SlashBladeModels.INSTANCE;
        SlashBladeMeshes vbos = SlashBladeMeshes.getInstance();

        SlashBladeTextureManager.TextureId texture = textures.textureIdCache.getIfPresent(texturePath);
        if (texture == null && textures.loadingTextureCache.getIfPresent(texturePath) == null) {
            FMLLog.log.info("🖼️ Loading texture: {}", texturePath);
            textures.loadTextureFromResource(texturePath);
        }

        SlashBladeModels.ModelData model = models.loadedCache.getIfPresent(modelPath);
        if (model == null && models.loadingCache.getIfPresent(modelPath) == null) {
            models.loadModelFromResource(modelPath);
        }

        if (texture == null || model == null) return null;

        // 逐个组取几何：每个组只上传一次，取到的都是池子里的既有区间
        SlashBladeMeshes.Range[] ranges = new SlashBladeMeshes.Range[groups.length];
        int count = 0;
        for (String group : groups) {
            SlashBladeMeshes.PartGeometry part = vbos.part(model, modelPath, group);
            if (part == null) return null;            // 网格池还没就绪，下一帧再试
            if (part.range != null && part.range.indexCount() > 0) {
                ranges[count++] = part.range;
            }
        }

        // 组是按 OBJ 顺序连续上传的，所以相邻组在缓冲里首尾相连 —— 合并成一段之后，
        // "刀身 + 鞘"只需要<b>一条</b>绘制命令。索引是绝对下标，合并零复制。
        final SlashBladeMeshes.Range[] merged = mergeAdjacent(ranges, count);
        return new RenderBatch(merged, merged.length, texture);
    }

    /**
     * 把在缓冲区里<b>首尾相连</b>的区间合并成一段。
     *
     * <p>{@code a.firstIndex + a.indexCount == b.firstIndex} 时两段就是连续的，
     * 拼成一段后索引范围不变、绘制结果完全相同，但命令数少一条。
     * 不连续（中间夹了别的组）就保持分开 —— 那说明它们在缓冲里本来就不挨着。
     */
    private static SlashBladeMeshes.Range[] mergeAdjacent(SlashBladeMeshes.Range[] ranges, int count) {
        if (count <= 1) return Arrays.copyOf(ranges, count);

        final SlashBladeMeshes.Range[] sorted = Arrays.copyOf(ranges, count);
        Arrays.sort(sorted, (a, b) -> Integer.compare(a.firstIndex(), b.firstIndex()));

        int out = 0;
        SlashBladeMeshes.Range current = sorted[0];
        for (int i = 1; i < sorted.length; i++) {
            final SlashBladeMeshes.Range next = sorted[i];
            if (current.firstIndex() + current.indexCount() == next.firstIndex()) {
                current = new SlashBladeMeshes.Range(current.firstIndex(),
                        current.indexCount() + next.indexCount(), 0);
            } else {
                sorted[out++] = current;
                current = next;
            }
        }
        sorted[out++] = current;
        return Arrays.copyOf(sorted, out);
    }

    /** 这条轨道的部件里有没有刀身（部件名就是 OBJ 组名）。 */
    private static boolean drawsBlade(String[] parts) {
        if (parts != null) {
            for (String part : parts) {
                if (BladeParts.BLADE.equals(part)) return true;
            }
        }
        return false;
    }

    /** 进度夹到 0..1。采样本就会夹一次，这里给刀光包络用。 */
    private static float clamp01(float p) {
        return p < 0.0f ? 0.0f : (p > 1.0f ? 1.0f : p);
    }

    /** groups 是少数几个固定组合；手写拼接，省掉 String.join 每次的 StringJoiner + 数组分配。 */
    private static void appendGroups(StringBuilder sb, String[] groups) {
        for (int i = 0; i < groups.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(groups[i]);
        }
    }
}