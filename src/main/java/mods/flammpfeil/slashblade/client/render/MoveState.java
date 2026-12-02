package mods.flammpfeil.slashblade.client.render;

import mods.flammpfeil.slashblade.client.render.move.combo.BladeInputs;
import mods.flammpfeil.slashblade.client.render.move.combo.BladeInput;
import mods.flammpfeil.slashblade.client.render.move.combo.Activation;
import mods.flammpfeil.slashblade.client.render.move.combo.Entry;
import mods.flammpfeil.slashblade.client.render.move.Move;

import mods.flammpfeil.slashblade.client.render.move.MoveNoutou;
import mods.flammpfeil.slashblade.client.render.move.MoveStandby;
import net.minecraft.util.EnumHand;
import mods.flammpfeil.slashblade.client.render.move.pose.Track;
import mods.flammpfeil.slashblade.item.ItemSlashBlade;
import mods.flammpfeil.slashblade.specialattack.SpecialAttack;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

public final class MoveState {

    /**
     * <b>连段记忆</b>：上一次真正出了哪一招、是什么时候。
     *
     * <p>没有它的话，每次判定都从链的第一格开始 —— 连按两下永远打同一招
     * （上挑 → 上挑 → 上挑，走不到下劈）。超过 {@link #COMBO_RESET_TICKS} 就从头开始，
     * 对应原版每招的 {@code comboResetTicks}。
     */
    private static final Map<EntityLivingBase, Move> LAST = new WeakHashMap<>();
    private static final Map<EntityLivingBase, Long> LAST_TICK = new WeakHashMap<>();

    /**
     * 上一帧的 {@code swingProgress}，用来判断"是不是又挥了一次"。
     *
     * <p>不能只看它是否归零：快速连点时原版会<b>重新触发挥臂</b>，
     * 数值从 0.5 直接跳回 0.16，从不经过 0。所以判据是"0 → 正数"或"数值回落"。
     */
    private static final Map<EntityLivingBase, Float> LAST_SWING = new WeakHashMap<>();

    /**
     * 连段窗口（tick）。
     *
     * <p>原版每招自带 {@code comboResetTicks}（{@code SlashEdge}=12、{@code Saya1}=20、
     * {@code SSlashEdge}=25…）。这里先取最大的那档，让右键链稳定连续；
     * 以后要精确，就把这个值搬进 {@code Move} 让每招自报。
     */
    private static final int COMBO_RESET_TICKS = 25;

    /**
     * <b>右键招式</b>：按下那一刻写一次（招式 + 起始 tick），播完自动失效。
     *
     * <p>为什么不用每帧轮询按键：右键由 {@code onItemRightClick} 触发，那是原版本来就会调用的钩子；
     * 播放期间我们只在这张表里查一次，<b>没有每帧输入检测</b>。
     */
    /**
     * <b>正在播的那一招</b>：招式 + 从哪一 tick 开始。
     *
     * <p>这是渲染每帧唯一的"时钟状态"。以前是每帧拿 {@code swingProgress} 反推招式，
     * 于是"没有挥砍"就等于"待机"—— 收刀这种<b>在无输入时播的招式</b>就没地方站。
     * 现在招式是显式记下来的：播完清掉，没记就是真待机。
     */
    /** 招式的时钟：tick 驱动的（右键招式、收刀）还是挥手动画驱动的（左键挥砍）。 */
    private enum Clock { TICK, SWING }

    /**
     * @param hand 这一招<b>由哪只手执行</b>：姿态数据与它无关，渲染挂哪、效果归谁才看它
     */
    private record Playing(Move move, long startTick, Clock clock, EnumHand hand) {
        float elapsed(EntityLivingBase entity, float partialTicks) {
            return entity.getEntityWorld().getTotalWorldTime() - startTick + partialTicks;
        }
    }

    /** 招式播完时的回调。收刀的结算（激怒 + 回耐久）以后作为一个监听器挂上来，招式和 MC 保持解耦。 */
    public interface EndListener {
        void onEnd(Move move, EntityLivingBase entity);
    }

    private static final List<EndListener> END_LISTENERS = new ArrayList<>();

    /** 上一帧刚播完的那一招 —— 收刀要看"刚结束的是谁"。 */
    private static final Map<EntityLivingBase, Move> JUST_ENDED = new WeakHashMap<>();

    /** 收刀的目标判定半径（格）。 */
    private static final double NOUTOU_RADIUS = 6.0;

    public static void addEndListener(EndListener listener) {
        if (listener != null) END_LISTENERS.add(listener);
    }

    /** 正在播的招式（右键招式、挥砍招式、收刀都走这里）。 */
    private static final Map<EntityLivingBase, Playing> ACTIVE = new WeakHashMap<>();

    /** 右键连段记忆：上一次按右键出的是哪一招。 */
    private static final Map<EntityLivingBase, Move> PRESS_LAST = new WeakHashMap<>();
    private static final Map<EntityLivingBase, Long> PRESS_LAST_TICK = new WeakHashMap<>();

    /**
     * 由物品的 {@code onItemRightClick}、或者侧键的采样器调用：查清单、记下这一招。
     *
     * <p>上一招只在<b>它自己的窗口内</b>才算数；过期就当没有上一招 —— 于是二段条件不成立，
     * 落到清单最后的兜底行，自然回到第一招。
     */
    public static void press(EntityLivingBase entity, ItemSlashBlade blade, ItemStack stack,
                             BladeInput input) {
        if (entity == null || blade == null || stack == null || input == null) return;

        final long now = entity.getEntityWorld().getTotalWorldTime();
        final Long lastTick = PRESS_LAST_TICK.get(entity);

        // 同一 tick 内被重复触发时只算一次，否则一次点击会推进两格。
        if (lastTick != null && lastTick == now) return;

        final Move last = PRESS_LAST.get(entity);
        final int since = lastTick == null ? Integer.MAX_VALUE : (int) (now - lastTick);
        final Move previous = inWindow(last, since) ? last : null;

        final Entry nextEntry = blade.pick(new Activation(input,
                BladeState.of(blade, stack, entity), previous, since));
        if (nextEntry == null) return;         // 这个键没有可用招式 → 什么都不出
        final Move next = nextEntry.move();

        ACTIVE.put(entity, new Playing(next, now, Clock.TICK, nextEntry.hand()));
        PRESS_LAST.put(entity, next);
        PRESS_LAST_TICK.put(entity, now);
    }

    /** 上一招还在它自己的窗口内吗。 */
    private static boolean inWindow(Move last, int since) {
        return last != null && since <= last.comboWindow;
    }

    /** 正在播的右键招式；没有或已播完返回 {@code null}（顺手清掉过期记录）。 */
    /**
     * 正在播的那一招；播完（{@code duration > 0} 且已过时长）就清掉并返回 {@code null}。
     *
     * <p>清掉这一下就是"招式结束"的唯一时机 —— 以后收刀的结算（激怒 + 回耐久）
     * 挂在这里，而不是散在渲染层。
     */
    private static Move playing(EntityLivingBase entity) {
        final Playing active = ACTIVE.get(entity);
        if (active == null) return null;
        if (!finished(active, entity)) return active.move();
        ACTIVE.remove(entity);
        JUST_ENDED.put(entity, active.move());
        for (EndListener listener : END_LISTENERS) listener.onEnd(active.move(), entity);
        return null;
    }

    /**
     * 收刀触发：上一条是攻击招式、有鞘且非 cursed、附近有可攻击目标。
     * 成立就写进 ACTIVE（tick 时钟），之后它就是个普通招式，会被新输入顶掉。
     */
    private static Move startNoutou(EntityLivingBase entity, ItemSlashBlade blade,
                                    ItemStack stack, Move ended) {
        if (ended == MoveStandby.INSTANCE || ended == MoveNoutou.INSTANCE) return null;
        if (blade == null || stack == null) return null;
        if (!blade.hasScabbard(stack) || blade.isCursed(stack)) return null;
        if (!hasTargetNearby(entity)) return null;

        ACTIVE.put(entity, new Playing(MoveNoutou.INSTANCE,
                entity.getEntityWorld().getTotalWorldTime(), Clock.TICK, EnumHand.MAIN_HAND));
        return MoveNoutou.INSTANCE;
    }

    /** 附近有没有活着的、非玩家的目标。 */
    private static boolean hasTargetNearby(EntityLivingBase entity) {
        return !entity.getEntityWorld().getEntitiesWithinAABB(EntityLivingBase.class,
                entity.getEntityBoundingBox().grow(NOUTOU_RADIUS),
                target -> target != entity && target.isEntityAlive() && !(target instanceof EntityPlayer))
                .isEmpty();
    }

    /** 播完了吗：挥砍看挥手动画归零，其它招式看 tick 是否走完。 */
    private static boolean finished(Playing active, EntityLivingBase entity) {
        if (active.clock() == Clock.SWING) return entity.swingProgress <= 0.0f;
        return active.move().duration > 0 && active.elapsed(entity, 0.0f) >= active.move().duration;
    }

    private MoveState() {}

    /** 手里的刀这一刻播哪个招式。{@code stack} 用来解出刀的状态。 */
    public static Move held(EntityLivingBase entity, ItemSlashBlade blade, ItemStack stack) {
        if (entity == null || blade == null) return MoveStandby.INSTANCE;
        // 正在播的招式优先：它有自己的时钟，和挥手动画无关
        final Move playing = playing(entity);
        if (playing != null) {
            // 收刀期间又挥了一刀 = 取消收刀，让位给新的挥砍
            if (playing != MoveNoutou.INSTANCE || entity.swingProgress <= 0.0f) return playing;
            ACTIVE.remove(entity);
            JUST_ENDED.remove(entity);
        }

        // 上一招刚播完：满足条件就接着收刀（无输入也要播的招式）
        final Move ended = JUST_ENDED.remove(entity);
        if (ended != null) {
            final Move noutou = startNoutou(entity, blade, stack, ended);
            if (noutou != null) return noutou;
        }

        final float swing = entity.swingProgress;

        // 没有挥砍、也没有正在播的招式 → 真待机。这条路径不写任何表，是最短的一帧。
        if (swing <= 0.0f) {
            LAST_SWING.remove(entity);
            return blade.idleMove();
        }

        // 新的一挥 = "0 → 正数"，或者"挥到一半又从头开始"（数值回落）。
        final Float prevSwing = LAST_SWING.put(entity, swing);
        final boolean newSwing = prevSwing == null || prevSwing <= 0.0f || swing < prevSwing;

        // 同一挥砍的后续帧：招式已经在 ACTIVE 里（上一帧写进去的），直接返回。
        if (!newSwing) {
            final Playing active = ACTIVE.get(entity);
            return active == null ? blade.idleMove() : active.move();
        }

        // 只在挥砍的<b>第一帧</b>判定一次，然后把结果锁进 ACTIVE。
        final BladeInput input = BladeInputs.sample(entity, BladeInput.ATTACK);
        final long now = entity.getEntityWorld().getTotalWorldTime();
        final Long lastTick = LAST_TICK.get(entity);
        final int since = lastTick == null ? Integer.MAX_VALUE : (int) (now - lastTick);
        final Move last = LAST.get(entity);
        final Move previous = inWindow(last, since) ? last : null;

        final Entry pickedEntry = blade.pick(new Activation(input,
                BladeState.of(blade, stack, entity), previous, since));
        final Move picked = pickedEntry == null ? null : pickedEntry.move();
        if (picked == null) {
            ACTIVE.put(entity, new Playing(blade.idleMove(), now, Clock.SWING, pickedEntry.hand()));
            return blade.idleMove();          // 没有招式可用 → 待机，不写连段记忆
        }

        ACTIVE.put(entity, new Playing(picked, now, Clock.SWING, EnumHand.MAIN_HAND));
        LAST.put(entity, picked);
        LAST_TICK.put(entity, now);
        return picked;
    }

    /**
     * 这一刻<b>是哪只手在出招</b>：读 {@code ACTIVE} 里记的手；没有正在播的招式就是主手。
     *
     * <p>渲染层只读这一处，不再靠"主手是不是刀"去猜谁是双持里挥刀的那只。
     */
    public static EnumHand handOf(EntityLivingBase entity) {
        if (entity == null) return EnumHand.MAIN_HAND;
        final Playing active = ACTIVE.get(entity);
        return active == null ? EnumHand.MAIN_HAND : active.hand();
    }

    /**
     * 播一个奥义（客户端）。
     *
     * <p>SA 的定义在公共侧，只有 id 和参数；"id → 哪张姿态表"是客户端资源，
     * 所以映射放在这里。加一个 SA = 这里加一行。
     */
    public static void playSpecial(EntityLivingBase entity, SpecialAttack sa) {
        if (entity == null || sa == null) return;
        final Move move = switch (sa.id()) {
            case "slashdim" -> mods.flammpfeil.slashblade.specialattack.SlashDimension.INSTANCE;
            default -> null;
        };
        if (move == null) return;
        ACTIVE.put(entity, new Playing(move,
                entity.getEntityWorld().getTotalWorldTime(), Clock.TICK, EnumHand.MAIN_HAND));
    }

    /** 手里的刀播到哪了（0..1）。带帧间插值，否则 60 FPS 下动画一跳一跳。 */
    public static float progress(EntityLivingBase entity, float partialTicks) {
        if (entity == null) return 0.0f;

        // 右键招式：进度 = 已经过多少 tick / 招式时长（和挥手无关）
        final Playing active = ACTIVE.get(entity);
        if (active != null) {
            if (active.clock() == Clock.SWING) {
                // 挥砍招式：进度就是挥手动画（带帧间插值）
                if (entity.swingProgress <= 0.0f) return 1.0f;
                return entity.prevSwingProgress
                        + (entity.swingProgress - entity.prevSwingProgress) * partialTicks;
            }
            if (active.move().duration > 0) {
                return Math.min(active.elapsed(entity, partialTicks) / active.move().duration, 1.0f);
            }
        }

        if (entity.swingProgress <= 0.0f) return 0.0f;
        return entity.prevSwingProgress
                + (entity.swingProgress - entity.prevSwingProgress) * partialTicks;
    }

    /**
     * 挂在身上的刀这一刻用哪套轨道。
     *
     * <p>判断顺序就是渲染时的顺序：
     * <ol>
     *   <li>招式是「挂机招式」，具体哪一个看 NBT 的 {@code Standby}；</li>
     *   <li>画不画鞘只看有没有鞘（cursed 不产生鞘）；</li>
     *   <li>站/蹲用该挂机状态自己那一份配对的姿态。</li>
     * </ol>
     */
    public static Track[] bodyTracks(EntityLivingBase entity, ItemSlashBlade blade, ItemStack stack,
                                     boolean thirdPerson) {
        // 刀的状态解一次，渲染规则读它（有鞘 / cursed / 挂机位）
        final BladeState state = BladeState.of(blade, stack, entity);
        return held(entity, blade, stack).tracksFor(thirdPerson, state,
                entity != null && entity.isSneaking());
    }

    /**
     * <b>挂在身上的刀用哪套轨道</b> —— 只读挂机姿态，不碰连段。
     *
     * <p>主手待机时走 {@link #bodyTracks}；副手永远走这一条：它不参与连招，
     * 挂哪个位置和主手一样<b>由它自己的 NBT 决定</b>（{@code Standby}、有无鞘、蹲没蹲）。
     */
    public static Track[] wornTracks(EntityLivingBase entity, ItemSlashBlade blade, ItemStack stack) {
        return wornTracks(entity, blade, stack, false);
    }

    /**
     * 挂在身上的刀这一刻用哪套轨道。
     *
     * @param offHand {@code true} = 画的是副手那把（位置按左手，双持时固定忍者位）
     */
    public static Track[] wornTracks(EntityLivingBase entity, ItemSlashBlade blade, ItemStack stack,
                                     boolean offHand) {
        final boolean dual = offHand && entity != null
                && entity.getHeldItemMainhand().getItem() instanceof ItemSlashBlade;
        return MoveStandby.INSTANCE.tracksFor(true,
                BladeState.of(blade, stack, entity)
                        .withHand(offHand ? EnumHand.OFF_HAND : EnumHand.MAIN_HAND, dual),
                entity != null && entity.isSneaking());
    }
}
