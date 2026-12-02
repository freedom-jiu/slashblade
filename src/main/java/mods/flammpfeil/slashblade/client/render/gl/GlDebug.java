package mods.flammpfeil.slashblade.client.render.gl;

import net.minecraftforge.fml.common.FMLLog;
import org.lwjgl.opengl.GL11C;

/**
 * 临时 GL 错误定位工具。
 *
 * <p>MC 只在帧末统一查一次错误（{@code Post render}），拿不到是哪一步出的。
 * 这里在关键点主动把错误取走并按标签报告：谁先报，谁就是罪魁。
 *
 * <p>定位完把 {@link #ENABLED} 改成 false，或者直接删掉这个类。
 */
public final class GlDebug {

    /**
     * 定位完了，关掉。
     *
     * <p>保留这个开关而不是删掉调用点：GL 错误调试是长期需求，
     * 平时是「一次 boolean 判断」，需要时改一个字就能重新打开。
     *
     * <p>关掉之后 {@code @ Post render} 那种帧末汇总仍会由 MC 自己打出来，
     * 所以不会完全失去可见性。
     */
    public static final boolean ENABLED = false;

    private GlDebug() {}

    /** 把当前挂起的 GL 错误全部取走并打印。干净时什么都不做（不刷屏）。 */
    public static void check(String label) {
        if (!ENABLED) return;
        int err;
        while ((err = GL11C.glGetError()) != GL11C.GL_NO_ERROR) {
            FMLLog.log.warn("GL 错误 0x{} @ {}", Integer.toHexString(err), label);
        }
    }
}