package io.github.chicluo.dctools;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * 个人资料数据层：只调官方接口。
 *
 * 三个来源拼起来才是图上有用的那些字段：
 *   GetInfo           -> 昵称 / 头像 / 积分 / 全国排名 / 全连率 / LvRatio / 城市 / 战队
 *   GetAccountInfo    -> 金币（Gold）
 *   ReplyTextItem     -> 游玩次数（固定 ID=5，接口只给 ID + 数值，只能按约定取）
 */
final class ProfileApi {

    private static final String BASE = "https://dancedemo.shenghuayule.com/Dance";

    private ProfileApi() {
    }

    static final class Profile {
        String name = "";
        String avatarUrl = "";
        String city = "";
        String team = "";
        int userId;
        int musicScore;
        int rankNation;
        /** ComboPercent 原值，1724 表示 17.24% */
        int comboTenth;
        int lvRatio;
        int coins;
        String playCount = "-";
    }

    /** 拉个人资料；拉不到的字段留空，不影响出图。 */
    static Profile fetch(String token, int userId) {
        Profile p = new Profile();
        p.userId = userId;

        JSONObject info = getObject(token, "/api/User/GetInfo?userId=" + userId);
        if (info != null) {
            p.name = info.optString("UserName", "");
            p.avatarUrl = info.optString("HeadimgURL", "");
            p.city = info.optString("CityName", "");
            p.team = info.optString("TeamName", "");
            p.musicScore = info.optInt("MusicScore", 0);
            p.rankNation = info.optInt("RankNation", 0);
            p.comboTenth = info.optInt("ComboPercent", 0);
            p.lvRatio = info.optInt("LvRatio", 0);
        }

        JSONObject acc = getObject(token, "/api/User/GetAccountInfo");
        if (acc != null) {
            p.coins = acc.optInt("Gold", 0);
            if (p.userId <= 0) {
                p.userId = acc.optInt("UserID", 0);
            }
        }

        JSONArray items = getArray(token, "/api/ReplyTextItem/GetAllList?machineId=0");
        if (items != null) {
            for (int i = 0; i < items.length(); i++) {
                JSONObject it = items.optJSONObject(i);
                if (it == null) {
                    continue;
                }
                if (it.optInt("ReplyTextItemID", -1) == 5) {
                    String c = it.optString("Content", "").trim();
                    if (!c.isEmpty()) {
                        p.playCount = c;
                    }
                    break;
                }
            }
        }

        if (p.name.isEmpty()) {
            p.name = "舞立方 " + userId;
        }
        return p;
    }

    /** 一条战力变动记录。 */
    static final class RatioPoint {
        /** yyyy-MM-dd */
        final String day;
        final int ratio;

        RatioPoint(String day, int ratio) {
            this.day = day;
            this.ratio = ratio;
        }
    }

    /**
     * 战力变化历史（GetLvRatioHistory）。按天取最后一次的值，
     * 和 bot 的 draw_history 一致——同一天多次变动只留最后一条。
     *
     * @return 按日期升序；拉不到返回空列表
     */
    static java.util.List<RatioPoint> fetchHistory(String token, int userId) {
        java.util.List<RatioPoint> out = new java.util.ArrayList<>();
        JSONArray arr = getArray(token, "/api/User/GetLvRatioHistory?userId=" + userId);
        if (arr == null) {
            return out;
        }
        java.util.LinkedHashMap<String, Integer> byDay = new java.util.LinkedHashMap<>();
        try {
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) {
                    continue;
                }
                String t = o.optString("LogTime", "");
                if (t.length() < 10) {
                    continue;
                }
                byDay.put(t.substring(0, 10), o.optInt("LvRatio", 0));
            }
        } catch (Throwable ignored) {
            return out;
        }
        java.util.List<String> days = new java.util.ArrayList<>(byDay.keySet());
        java.util.Collections.sort(days);
        for (String d : days) {
            out.add(new RatioPoint(d, byDay.get(d)));
        }
        return out;
    }

    /* ------------------------------------------------------------ HTTP */

    private static JSONObject getObject(String token, String path) {
        String body = get(token, path);
        if (body == null) {
            return null;
        }
        try {
            String t = body.trim();
            return t.startsWith("{") ? new JSONObject(t) : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static JSONArray getArray(String token, String path) {
        String body = get(token, path);
        if (body == null) {
            return null;
        }
        try {
            String t = body.trim();
            return t.startsWith("[") ? new JSONArray(t) : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String get(String token, String pathWithQuery) {
        HttpURLConnection conn = null;
        InputStream in = null;
        try {
            URL url = new URL(BASE + pathWithQuery);
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(12000);
            conn.setRequestProperty("Authorization", "bearer " + token);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0");
            if (conn.getResponseCode() != 200) {
                return null;
            }
            in = conn.getInputStream();
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                bos.write(buf, 0, n);
            }
            return new String(bos.toByteArray(), "UTF-8");
        } catch (Throwable ignored) {
            return null;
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
