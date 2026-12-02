package mods.flammpfeil.slashblade.client.render.gl;

import java.nio.FloatBuffer;

public final class Mat4 {

    final float[] m = new float[16];

    /** {@link #mulArray} 的落点。源和目标是同一块 m，必须另有暂存，否则边读边写会算错。 */
    private final float[] scratch = new float[16];

    public Mat4() {
        m[0] = 1.0f;
        m[5] = 1.0f;
        m[10] = 1.0f;
        m[15] = 1.0f;
    }

    /** 重置成单位阵。采样每帧都要用，必须能在不新建对象的前提下清干净。 */
    public Mat4 identity() {
        for (int i = 0; i < 16; i++) m[i] = 0.0f;
        m[0] = 1.0f;
        m[5] = 1.0f;
        m[10] = 1.0f;
        m[15] = 1.0f;
        return this;
    }

    /** 整块拷入另一个矩阵。 */
    public Mat4 set(Mat4 other) {
        System.arraycopy(other.m, 0, this.m, 0, 16);
        return this;
    }

    /** 从 {@code glGetFloatv} 读回来的矩阵整块拷入（不改变 src 的 position）。 */
    public Mat4 set(FloatBuffer src) {
        final int base = src.position();
        for (int i = 0; i < 16; i++) m[i] = src.get(base + i);
        return this;
    }

    /** this = this * T，等价于 glTranslatef：新原点 = 旧原点 + X轴·tx + Y轴·ty + Z轴·tz。 */
    public Mat4 translate(float tx, float ty, float tz) {
        for (int r = 0; r < 4; r++) {
            m[12 + r] = m[r] * tx + m[4 + r] * ty + m[8 + r] * tz + m[12 + r];
        }
        return this;
    }

    /** this = this * S，等价于 glScalef：只拉长三个基向量，不动原点。 */
    public Mat4 scale(float sx, float sy, float sz) {
        for (int r = 0; r < 4; r++) {
            m[r] *= sx;
            m[4 + r] *= sy;
            m[8 + r] *= sz;
        }
        return this;
    }

    /**
     * this = this * R，等价于 glRotatef(degrees, ax, ay, az)：
     * 角度制，轴自动归一化，按 OpenGL 规范里的旋转矩阵构造。
     *
     * <p><b>轴不会替你取反</b>：{@code glRotatef(θ, -1,0,0)} 要写成 {@code rotate(-θ, 1,0,0)}。
     * 照抄原版时最容易在这里翻车 —— 原版大量使用负轴（{@code rotatef(20, -1,0,0)}、
     * {@code rotatef(-30, 0,0,-1)}），把轴写成正的却不改角度，整条姿态链就会镜像。
     */
    public Mat4 rotate(float degrees, float ax, float ay, float az) {
        final double len = Math.sqrt((double) ax * ax + (double) ay * ay + (double) az * az);
        if (len == 0.0) return this;
        final float x = (float) (ax / len);
        final float y = (float) (ay / len);
        final float z = (float) (az / len);

        final double rad = Math.toRadians(degrees);
        final float c = (float) Math.cos(rad);
        final float s = (float) Math.sin(rad);
        final float t = 1.0f - c;

        final float[] rot = new float[16];
        rot[0]  = x * x * t + c;
        rot[1]  = y * x * t + z * s;
        rot[2]  = z * x * t - y * s;
        rot[4]  = x * y * t - z * s;
        rot[5]  = y * y * t + c;
        rot[6]  = z * y * t + x * s;
        rot[8]  = x * z * t + y * s;
        rot[9]  = y * z * t - x * s;
        rot[10] = z * z * t + c;
        rot[15] = 1.0f;
        return mulArray(rot);
    }

    /** this = this * right。 */
    public Mat4 mul(Mat4 right) {
        return mulArray(right.m);
    }

    private Mat4 mulArray(float[] b) {
        final float[] a = m;
        final float[] out = scratch;
        for (int c = 0; c < 4; c++) {
            final int bc = c << 2;
            for (int r = 0; r < 4; r++) {
                out[bc + r] = a[r] * b[bc]
                        + a[4 + r] * b[bc + 1]
                        + a[8 + r] * b[bc + 2]
                        + a[12 + r] * b[bc + 3];
            }
        }
        System.arraycopy(out, 0, a, 0, 16);
        return this;
    }

    /** {@code this = a·(1-t) + b·t}，逐元素插值。两帧姿态之间补间用。 */
    public Mat4 lerp(Mat4 a, Mat4 b, float t) {
        for (int i = 0; i < 16; i++) {
            m[i] = a.m[i] + (b.m[i] - a.m[i]) * t;
        }
        return this;
    }
}
