package mods.flammpfeil.slashblade.core;

import mods.flammpfeil.slashblade.client.SlashBladeModels;
import mods.flammpfeil.slashblade.client.render.move.combo.BladeInputs;
import mods.flammpfeil.slashblade.client.render.SlashBladeLayer;
import mods.flammpfeil.slashblade.client.render.SlashBladeRenderer;
import net.minecraft.client.renderer.block.model.ModelResourceLocation;
import net.minecraft.client.renderer.entity.RenderPlayer;
import net.minecraft.item.Item;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.client.model.ModelLoader;
import net.minecraftforge.client.model.ModelLoaderRegistry;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/**
 * 客户端代理：只有客户端才会加载这个类（类名只出现在 @SidedProxy 的字符串里）。
 *
 * <p>这里曾经挂了四个事件钩子（{@code RenderGameOverlayEvent.Post}、
 * {@code GuiContainerEvent.DrawForeground}、{@code GuiScreenEvent.DrawScreenEvent.Post}、
 * {@code RenderWorldLastEvent}），用来把 GUI / 快捷栏的刀推迟到界面画完再统一绘制。
 *
 * <p>那套延迟合批已经撤掉，原因见 {@link SlashBladeRenderer} 的类注释。
 * 现在每把刀在 {@code renderByItem} 被调用的那一刻就直接下发绘制，
 * 渲染状态完全由 MC 的 {@code GlStateManager} 掌管，我们不在界面绘制中途改任何状态。
 */
public class ClientProxy extends CommonProxy {

    /** 已经装过待机层的渲染器。用身份集，因为每次事件拿到的都是同一个 RenderPlayer 实例。 */
    private final Set<RenderPlayer> layered =
            Collections.newSetFromMap(new IdentityHashMap<RenderPlayer, Boolean>());

    @Override
    public void setupModelLoader() {
        ModelLoaderRegistry.registerLoader(SlashBladeModels.Loader.INSTANCE);
        MinecraftForge.EVENT_BUS.register(this);
    }

    /**
     * 给玩家渲染器装一次待机层。
     *
     * <p>{@code RenderPlayerEvent.Pre} 在 {@code doRender} 的最前面触发，早于
     * {@code renderLayers} 的遍历，所以在这里 {@code addLayer} 不会触发
     * {@code ConcurrentModificationException}。
     *
     * <p>{@code addLayer} 在 1.12.2 是 <b>public</b>，不需要 AT、也不需要反射
     * （原版用反射是它自己的选择）。
     */
    @SubscribeEvent
    public void onRenderPlayer(RenderPlayerEvent.Pre event) {
        RenderPlayer renderer = event.getRenderer();
        if (layered.add(renderer)) {
            renderer.addLayer(new SlashBladeLayer(renderer));
        }
    }

    /**
     * 每帧采样鼠标按钮 —— tick 只有 20Hz，一次 40ms 的快速点击可能整段落在两个 tick 之间，
     * 所以"按下那一刻"必须在帧上抓。
     */
    @SubscribeEvent
    public void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START) BladeInputs.poll();
    }

    /** 下一个 tick 消费锁存的侧键按下沿：侧键没有原版钩子，出招在这里推进。 */
    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.START) BladeInputs.consume();
    }

    @Override
    public void registerItemModel(Item item) {
        item.setTileEntityItemStackRenderer(SlashBladeRenderer.getInstance());
        ModelLoader.setCustomModelResourceLocation(item, 0, new ModelResourceLocation(item.getRegistryName(), "inventory"));
    }
}