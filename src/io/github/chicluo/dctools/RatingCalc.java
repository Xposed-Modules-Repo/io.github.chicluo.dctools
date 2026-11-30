package io.github.chicluo.dctools;

/**
 * 单曲战力计算。公式从 Python 侧 core/client.py 的 compute_rating 原样搬过来，
 * 不要自己改系数——它是官方 LvRatio 的拟合口径。
 */
final class RatingCalc {

    private RatingCalc() {
    }

    /**
     * @param level 定数 1-20
     * @param acc   达成率，0-100（例如 96.56）
     * @return 单曲战力，整数
     */
    static int compute(int level, double acc) {
        return (int) computeExact(level, acc);
    }

    /**
     * 未取整的单曲战力，给排序用。
     *
     * 官方 PlayerPercent 只有 0.01% 精度，显示同为 2000 的「19 级 98.001%」
     * 和「18 级 AP」靠整数战力分不出来；用浮点才能排对。
     * 定数 0 或 ≥21 时恒为 0。
     *
     * @param level 定数 1-20
     * @param acc   达成率，0-100
     * @return 未取整的战力
     */
    static double computeExact(int level, double acc) {
        if (level < 1 || level > 20) {
            return 0.0;
        }
        double a = acc;
        if (a < 0) {
            a = 0;
        } else if (a > 100) {
            a = 100;
        }

        // 定数上限按 19 归一（30 号之后的曲目有定数 20 的谱面）
        double k = Math.max(0.0, 19.0 - level) / 19.0;
        double[] b = new double[]{
                (level + 2) * 100.0,
                (level + 1) * 100.0,
                level * 100.0,
                (level - 1) * 100.0,
                (level - 2 + k) * 100.0,
                (level - 3 + 2 * k) * 100.0,
                (level - 4 + 3 * k) * 100.0,
                (level - 5 + 4 * k) * 100.0,
        };

        double base;
        double off;
        if (a >= 100.0) {
            base = b[0];
            off = 0.0;
        } else if (a >= 98.0) {
            base = b[1];
            off = (a - 98.0) / 2.0 * 100;
        } else if (a >= 95.0) {
            base = b[2];
            off = (a - 95.0) / 3.0 * 100;
        } else if (a >= 90.0) {
            base = b[3];
            off = (a - 90.0) / 5.0 * 100;
        } else if (a >= 85.0) {
            base = b[4];
            off = (a - 85.0) / 5.0 * (b[3] - b[4]);
        } else if (a >= 80.0) {
            base = b[5];
            off = (a - 80.0) / 5.0 * (b[4] - b[5]);
        } else if (a >= 75.0) {
            base = b[6];
            off = (a - 75.0) / 5.0 * (b[5] - b[6]);
        } else if (a >= 70.0) {
            base = b[7];
            off = (a - 70.0) / 5.0 * (b[6] - b[7]);
        } else {
            base = 0.0;
            off = 0.0;
        }
        return base + off;
    }

    /** AP / FC 判定，和 bot 一致。 */
    static String grade(double acc, int miss) {
        if (acc >= 100.0 && miss == 0) {
            return "AP";
        }
        if (miss == 0) {
            return "FC";
        }
        return "";
    }
}
