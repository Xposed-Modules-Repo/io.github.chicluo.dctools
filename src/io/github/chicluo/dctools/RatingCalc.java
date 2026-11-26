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
        int accInt = (int) Math.round(acc * 100);
        if (accInt < 0) {
            accInt = 0;
        } else if (accInt > 10000) {
            accInt = 10000;
        }
        if (level < 1 || level > 20) {
            return 0;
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
        if (accInt == 10000) {
            base = b[0];
            off = 0.0;
        } else if (accInt >= 9800) {
            base = b[1];
            off = (accInt - 9800) / 200.0 * 100;
        } else if (accInt >= 9500) {
            base = b[2];
            off = (accInt - 9500) / 300.0 * 100;
        } else if (accInt >= 9000) {
            base = b[3];
            off = (accInt - 9000) / 500.0 * 100;
        } else if (accInt >= 8500) {
            base = b[4];
            off = (accInt - 8500) / 500.0 * (b[3] - b[4]);
        } else if (accInt >= 8000) {
            base = b[5];
            off = (accInt - 8000) / 500.0 * (b[4] - b[5]);
        } else if (accInt >= 7500) {
            base = b[6];
            off = (accInt - 7500) / 500.0 * (b[5] - b[6]);
        } else if (accInt >= 7000) {
            base = b[7];
            off = (accInt - 7000) / 500.0 * (b[6] - b[7]);
        } else {
            base = 0.0;
            off = 0.0;
        }
        return (int) (base + off);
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
