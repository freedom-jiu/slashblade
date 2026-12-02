package mods.flammpfeil.slashblade.client.render.move.pose;

import mods.flammpfeil.slashblade.client.render.gl.Mat4;

/**
 * <b>一条轨道的姿态来源</b>：给定进度，把相对姿态写进 {@code out}。
 *
 * <p>为什么需要它：原版的挥砍是「旋转 → 平移 → 旋转 → 平移 → 旋转」这样
 * <b>交替</b>的一条链，用任何"固定顺序的数据结构"都装不下。招式就实现这个接口 ——
 * 和原版写 {@code glRotatef/glTranslatef} 的顺序逐行对应，不会失真。
 * 它同时也是 {@code Move} 的烘表输入（构造期按 N 个进度点采样一次）。
 *
 * <p>它不是"每帧都调用"的：攻击招式把它交给
 * {@link mods.flammpfeil.slashblade.client.render.move.Move} 的构造函数，
 * 在开局按 64 个进度点烘成一张表，之后运行期只查表。所以实现里可以放心写
 * 三角函数和矩阵乘法 —— 它们只跑 64 次。
 */
@FunctionalInterface
public interface Pose {
    Mat4 sample(float progress, Mat4 out);
}
