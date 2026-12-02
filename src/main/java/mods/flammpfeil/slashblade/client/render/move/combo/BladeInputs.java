package mods.flammpfeil.slashblade.client.render.move.combo;

import mods.flammpfeil.slashblade.client.render.MoveState;
import mods.flammpfeil.slashblade.item.ItemSlashBlade;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.ItemStack;
import org.lwjgl.glfw.GLFW;

/**
 * <b>按键采集</b> —— 全模组唯一读鼠标/键盘状态的地方。
 *
 * <h3>为什么直接用 GLFW，而不是 {@code org.lwjgl.input}</h3>
 * 那个兼容层不在编译期 classpath 上（只有运行时才有），而且它自己就是
 * "GLFW 回调 + 一个事件队列"的二次封装。探针验证过：
 * <ul>
 *   <li>{@code glfwGetCurrentContext()} 返回的是真实窗口指针，{@code glfwGetTime()} 和开窗时间一致
 *       —— 说明这份 {@code org.lwjgl.glfw} 和 MC 用的是同一个 GLFW 实例；</li>
 *   <li>鼠标按钮数 8，侧键（button 3/4）本来就在。</li>
 * </ul>
 * 所以我们只<b>读状态</b>，不注册任何回调 —— 回调会把 MC 自己的键鼠事件顶掉。
 *
 * <h3>为什么采样在"帧"、消费在"tick"</h3>
 * tick 是 20Hz，一次 40ms 的快速点击可能整段落在两个 tick 之间。所以：
 * <ul>
 *   <li>{@link #poll()} 每帧跑一次，把<b>按下沿</b>锁存起来；</li>
 *   <li>{@link #consume()} 每个 client tick 取走，推进连段。</li>
 * </ul>
 * 左键/右键不在这里处理：它们有原版钩子（左键攻击、右键 {@code onItemRightClick}）。
 */
public final class BladeInputs {

    /** GLFW 的按钮号；<b>下标就是 {@link BladeInput} 里的按钮常量</b>，两者必须一致。 */
    private static final int[] BUTTONS = {
            GLFW.GLFW_MOUSE_BUTTON_LEFT,
            GLFW.GLFW_MOUSE_BUTTON_RIGHT,
            GLFW.GLFW_MOUSE_BUTTON_MIDDLE,
            GLFW.GLFW_MOUSE_BUTTON_4,
            GLFW.GLFW_MOUSE_BUTTON_5,
    };

    /** 上一帧的按钮状态，用来判"按下沿"。 */
    private static final boolean[] DOWN = new boolean[BUTTONS.length];

    /** 这一帧检测到的按下沿（位 = 按钮下标），等下一个 tick 取走。 */
    private static int pending;

    /** 窗口句柄缓存：{@code glfwGetCurrentContext()} 是 JNI 调用，没必要每帧问十次。 */
    private static long window;

    /** 每帧调用：采样所有关心的按钮，锁存按下沿。 */
    public static void poll() {
        final long w = window();
        if (w == 0L) return;                 // 窗口还没建好（主菜单之前）
        for (int i = 0; i < BUTTONS.length; i++) {
            final boolean now = buttonDown(w, BUTTONS[i]);
            if (now && !DOWN[i]) pending |= 1 << i;
            DOWN[i] = now;
        }
    }

    /** 每个 client tick 调用：把锁存的侧键按下沿换成一次出招。 */
    public static void consume() {
        if (pending == 0) return;
        final int edges = pending;
        pending = 0;

        final EntityPlayerSP player = Minecraft.getMinecraft().player;
        if (player == null) return;
        final ItemStack held = player.getHeldItemMainhand();
        if (!(held.getItem() instanceof ItemSlashBlade blade)) return;

        if ((edges & (1 << BladeInput.SIDE1)) != 0) {
            MoveState.press(player, blade, held, sample(player, BladeInput.SIDE1));
        }
        if ((edges & (1 << BladeInput.SIDE2)) != 0) {
            MoveState.press(player, blade, held, sample(player, BladeInput.SIDE2));
        }
    }

    /**
     * 按<b>此刻</b>的真实状态组装一次输入。
     *
     * <p>按键是现场读的，不是缓存快照 —— 点击那一刻的 W/A/蹲 就是这一刻的。
     *
     * @param entity 采集对象（拿蹲姿和副手），可为 {@code null}
     * @param button 触发键，见 {@link BladeInput#ATTACK} 等常量
     */
    public static BladeInput sample(EntityLivingBase entity, int button) {
        int keys = 0;
        if (entity != null && entity.isSneaking()) keys |= BladeInput.SNEAK;
        if (keyDown(GLFW.GLFW_KEY_W)) keys |= BladeInput.FORWARD;
        if (keyDown(GLFW.GLFW_KEY_S)) keys |= BladeInput.BACK;
        if (keyDown(GLFW.GLFW_KEY_A)) keys |= BladeInput.LEFT;
        if (keyDown(GLFW.GLFW_KEY_D)) keys |= BladeInput.RIGHT;
        return new BladeInput(keys, button);
    }

    private static boolean hasOffhandBlade(EntityLivingBase entity) {
        final ItemStack off = entity.getHeldItemOffhand();
        return !off.isEmpty() && off.getItem() instanceof ItemSlashBlade;
    }

    private static boolean keyDown(int key) {
        final long w = window();
        return w != 0L && GLFW.glfwGetKey(w, key) != GLFW.GLFW_RELEASE;
    }

    private static boolean buttonDown(long w, int button) {
        return GLFW.glfwGetMouseButton(w, button) != GLFW.GLFW_RELEASE;
    }

    private static long window() {
        if (window == 0L) window = GLFW.glfwGetCurrentContext();
        return window;
    }

    private BladeInputs() {}
}