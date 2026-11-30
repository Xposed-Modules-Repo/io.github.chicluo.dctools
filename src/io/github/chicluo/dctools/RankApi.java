package io.github.chicluo.dctools;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 成绩数据层：只调官方接口 dancedemo.shenghuayule.com，不碰任何第三方服务。
 *
 * GetMyRankNew 的 musicIndex 是曲风分类（不是分页）：0/2/4/5/6 各有一批，
 * 3 和 7 是空的，合并去重后才是全量。实测 780 首左右。
 *
 * 只要 OwnerType == 1 的是官谱，战力分析只用官谱。
 */
final class RankApi {

    private static final String BASE = "https://dancedemo.shenghuayule.com/Dance";
    private static final int[] CLASSES = new int[]{0, 2, 4, 5, 6};

    private RankApi() {
    }

    static final class Song {
        int id;
        String name = "";
        /** 难度标签（11-15 经典 / 101-105 show+），来自 GetMyRankNew 的 MusicLev */
        int levTag;
        /** 真实定数（1-20），从曲库查出来的 */
        int level;
        /** 难度档位 0/1/2 = 初/中/高级，-1 表示没标 */
        int oldLev = -1;
        double acc;
        int score;
        int miss;
        /** 显示用，去尾取整 */
        int rating;
        /** 排序用，未取整 */
        double ratingExact;
        int rank;
        /** 游玩时间原文，AP30 的同定数排序要用 */
        String time = "";
        String grade = "";
        /** 显示用的难度名，如 [高]大师 */
        String typeName = "";
    }

    /**
     * 全量官谱成绩，已算好 rating。
     *
     * @param lib 曲库索引（musicId -> levTag -> 谱面信息），由 MusicLibrary 提供。
     *            查不到定数的歌会被跳过——宁可不显示，也不能拿难度标签当定数。
     * @return 网络失败返回空列表
     */
    static List<Song> fetchOfficial(String token,
                                    Map<Integer, Map<Integer, MusicLibrary.ChartInfo>> lib) {
        Map<String, Song> map = new LinkedHashMap<>();
        for (int cls : CLASSES) {
            try {
                JSONArray arr = request(token,
                        "/api/User/GetMyRankNew?musicIndex=" + cls);
                if (arr == null) {
                    continue;
                }
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) {
                        continue;
                    }
                    // 只保留官谱
                    if (o.optInt("OwnerType", 0) != 1) {
                        continue;
                    }
                    JSONArray items = o.optJSONArray("ItemRankList");
                    if (items == null || items.length() == 0) {
                        continue;
                    }
                    // 一首歌可能有多个难度的成绩记录，必须逐条处理。
                    // 只取 [0] 会漏掉玩家在更高难度上的成绩（Calavera 就是这么被漏掉的）。
                    for (int j = 0; j < items.length(); j++) {
                        JSONObject it = items.optJSONObject(j);
                        if (it == null) {
                            continue;
                        }
                        Song s = new Song();
                        s.id = o.optInt("MusicID");
                        s.name = o.optString("Name", "");
                        s.levTag = it.optInt("MusicLev", 0);
                        s.acc = it.optInt("PlayerPercent", 0) / 100.0;
                        s.score = it.optInt("PlayerScore", 0);
                        s.miss = it.optInt("PlayerMiss", 0);
                        s.rank = it.optInt("MusicRanking", 0);
                        s.time = it.optString("RecordTime", "");

                        // 关键：定数要从曲库查，不能用 levTag
                        MusicLibrary.ChartInfo ci =
                                MusicLibrary.infoOf(lib, s.id, s.levTag);
                        if (ci == null || ci.level <= 0) {
                            continue;
                        }
                        s.level = ci.level;
                        s.oldLev = ci.oldLev;
                        s.typeName = DifficultyName.of(s.levTag, ci.oldLev);
                        s.ratingExact = RatingCalc.computeExact(s.level, s.acc);
                        s.rating = (int) s.ratingExact;
                        s.grade = RatingCalc.grade(s.acc, s.miss);
                        // 同一首歌的不同难度是不同谱面，键要带上难度标签
                        map.put(s.id + ":" + s.levTag, s);
                    }
                }
            } catch (Throwable ignored) {
                // 某个分类挂了不影响其他分类
            }
        }
        return new ArrayList<>(map.values());
    }

    /**
     * 最近游玩（R 系列）。GetLastPlay 直接带 MusicLevel（真实定数），不用查曲库。
     * 但它没有 OwnerType，所以要用全量官谱的 id 集合反查，只留官谱。
     *
     * @param officialIds 全量官谱的 MusicID 集合，用来过滤自制谱
     * @param lib         曲库索引，只用来补难度档位（取不到就退化成无档位）
     * @param n           取前 n 条（接口按时间倒序，第一条最新）
     */
    static List<Song> fetchRecent(String token, java.util.Set<Integer> officialIds,
                                  Map<Integer, Map<Integer, MusicLibrary.ChartInfo>> lib,
                                  int n) {
        List<Song> out = new ArrayList<>();
        try {
            JSONArray arr = request(token, "/api/User/GetLastPlay");
            if (arr == null) {
                return out;
            }
            for (int i = 0; i < arr.length() && out.size() < n; i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) {
                    continue;
                }
                Song s = new Song();
                s.id = o.optInt("MusicID");
                // 只要官谱
                if (officialIds != null && !officialIds.contains(s.id)) {
                    continue;
                }
                s.name = o.optString("MusicName", "");
                s.levTag = o.optInt("MusicLev", 0);
                s.level = o.optInt("MusicLevel", 0);
                s.acc = o.optInt("PlayerPercent", 0) / 100.0;
                s.score = o.optInt("PlayerScore", 0);
                s.miss = o.optInt("PlayerMiss", 0);
                s.time = o.optString("RecordTime", "");
                if (s.level <= 0) {
                    continue;
                }
                MusicLibrary.ChartInfo ci = MusicLibrary.infoOf(lib, s.id, s.levTag);
                s.oldLev = ci == null ? -1 : ci.oldLev;
                s.typeName = DifficultyName.of(s.levTag, s.oldLev);
                s.ratingExact = RatingCalc.computeExact(s.level, s.acc);
                s.rating = (int) s.ratingExact;
                s.grade = RatingCalc.grade(s.acc, s.miss);
                out.add(s);
            }
        } catch (Throwable ignored) {
            // 拉不到就返回已收集的
        }
        return out;
    }

    /**
     * 战力前 n 首（B 系列）。
     *
     * 排序口径与 bot 一致：浮点战力倒序 → ACC 倒序 → 定数倒序 → 游玩时间倒序。
     * 主键用未取整的战力——显示同为 2000 的「19 级 98.001%」和「18 级 AP」
     * 靠整数战力分不出来。时间放最后且倒序，保证同分时最近打的排前面。
     */
    static List<Song> best(List<Song> all, int n) {
        List<Song> copy = new ArrayList<>(all);
        Collections.sort(copy, new Comparator<Song>() {
            @Override
            public int compare(Song a, Song b) {
                int c = Double.compare(b.ratingExact, a.ratingExact);
                if (c != 0) return c;
                c = Double.compare(b.acc, a.acc);
                if (c != 0) return c;
                c = Integer.compare(b.level, a.level);
                if (c != 0) return c;
                // 时间是倒序：越晚越靠前
                return compareTimeDesc(a.time, b.time);
            }
        });
        return copy.size() > n ? copy.subList(0, n) : copy;
    }

    /**
     * AP 成绩里前 n 首。
     *
     * 与 bot 一致：定数倒序 → 游玩时间倒序（同定数下最近 AP 的排第一），
     * 这是官方单曲排行的口径。不再按战力排。
     */
    static List<Song> apTop(List<Song> all, int n) {
        List<Song> aps = new ArrayList<>();
        for (Song s : all) {
            if ("AP".equals(s.grade)) {
                aps.add(s);
            }
        }
        Collections.sort(aps, new Comparator<Song>() {
            @Override
            public int compare(Song a, Song b) {
                int c = Integer.compare(b.level, a.level);
                if (c != 0) return c;
                return compareTimeDesc(a.time, b.time);
            }
        });
        return aps.size() > n ? aps.subList(0, n) : aps;
    }

    /**
     * 按游玩时间倒序比较：晚的排前面。
     *
     * 接口给的是 "YYYY-MM-DD HH:MM:SS"，同格式下字符串比较等价于时间比较；
     * 空串排最后。
     */
    private static int compareTimeDesc(String a, String b) {
        String ta = a == null ? "" : a;
        String tb = b == null ? "" : b;
        if (ta.isEmpty() && tb.isEmpty()) return 0;
        if (ta.isEmpty()) return 1;
        if (tb.isEmpty()) return -1;
        return tb.compareTo(ta);
    }

    /** 合计 / 平均。 */
    static double average(List<Song> songs) {
        if (songs == null || songs.isEmpty()) {
            return 0;
        }
        long sum = 0;
        for (Song s : songs) {
            sum += s.rating;
        }
        return sum / (double) songs.size();
    }

    static int total(List<Song> songs) {
        if (songs == null) {
            return 0;
        }
        int sum = 0;
        for (Song s : songs) {
            sum += s.rating;
        }
        return sum;
    }

    /* ------------------------------------------------------------ HTTP */

    private static JSONArray request(String token, String pathWithQuery) throws Exception {
        HttpURLConnection conn = null;
        InputStream in = null;
        try {
            URL url = new URL(BASE + pathWithQuery);
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(15000);
            conn.setRequestMethod("GET");
            conn.setRequestProperty("Authorization", "bearer " + token);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0");
            int code = conn.getResponseCode();
            if (code != 200) {
                return null;
            }
            in = conn.getInputStream();
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                bos.write(buf, 0, n);
            }
            String body = new String(bos.toByteArray(), "UTF-8");
            // 接口有时候返回对象而不是数组，不是数组就当没数据
            String trimmed = body.trim();
            if (!trimmed.startsWith("[")) {
                return null;
            }
            return new JSONArray(trimmed);
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (Throwable ignored) {
                    // 忽略
                }
            }
            if (conn != null) {
                conn.disconnect();
            }
        }
    }
}
