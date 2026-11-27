package io.github.chicluo.dctools;

/**
 * 难度显示名，口径照搬 bot 的 core/client.py:difficulty_name()。
 *
 * 舞立方有两套难度编号：
 *   MusicLevNew 11-15  -> 经典谱，标签是 基础/进阶/专家/大师/传奇
 *   MusicLevNew 101-105 -> show+ 谱，只有秀机能玩
 * 另外 MusicLev（0/1/2）是经典谱的档位：初级/中级/高级。
 *
 * 拼出来就是图上那个小标签，例如 [高]大师、[中]专家、[S+]传奇。
 */
final class DifficultyName {

    /** show+ 五档 */
    private static final String[] SHOW = {"基础", "进阶", "专家", "大师", "传奇"};
    /** 经典谱档位 0/1/2 */
    private static final String[] TIER = {"初", "中", "高"};
    /** MusicLevNew 11-15 的原始标签 */
    private static final String[] CLASSIC = {"基础", "进阶", "专家", "大师", "传奇"};

    private DifficultyName() {
    }

    /**
     * @param levNew MusicLevNew（11-15 经典 / 101-105 show+）
     * @param oldLev MusicItemList[].MusicLev（0/1/2 经典档位，-1 未标注）
     */
    static String of(int levNew, int oldLev) {
        if (levNew >= 100) {
            int idx = levNew - 101;
            String label = (idx >= 0 && idx < SHOW.length) ? SHOW[idx] : String.valueOf(levNew);
            return "[S+]" + label;
        }
        String raw = classicRaw(levNew);
        if (oldLev >= 0 && oldLev < TIER.length) {
            return "[" + TIER[oldLev] + "]" + raw;
        }
        // MusicLev = -1：舞立方秀专属谱面，二代机玩不了
        return "[秀]" + raw;
    }

    /** 档位给标签配色用：0=初 1=中 2=高 3=秀 4=S+ */
    static int tierOf(String typeName) {
        if (typeName == null) {
            return -1;
        }
        if (typeName.startsWith("[初]")) {
            return 0;
        }
        if (typeName.startsWith("[中]")) {
            return 1;
        }
        if (typeName.startsWith("[高]")) {
            return 2;
        }
        if (typeName.startsWith("[秀]")) {
            return 3;
        }
        if (typeName.startsWith("[S+]")) {
            return 4;
        }
        return -1;
    }

    private static String classicRaw(int levNew) {
        int idx = levNew - 11;
        if (idx >= 0 && idx < CLASSIC.length) {
            return CLASSIC[idx];
        }
        return "经典";
    }
}
