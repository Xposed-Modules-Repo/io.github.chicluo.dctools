package io.github.chicluo.dctools;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * 曲库定数表。
 *
 * GetMyRankNew 返回的 MusicLev 是「难度标签」（MusicLevNew，11-14），不是定数；
 * 真实定数在 GetValidMusicList 的 MusicItemList[].MusicLevel 里。
 * 所以要先拿到「musicId + 难度标签 -> 真实定数」这张表。
 *
 * 曲库 931 条、约 480KB，拉一次缓存 24 小时。
 */
final class MusicLibrary {

    private static final String CACHE_NAME = "dc_musiclib.json";
    private static final long TTL_MS = 24L * 3600 * 1000;

    /** 单个谱面的信息：定数 + 难度档位。 */
    static final class ChartInfo {
        /** 真实定数（MusicItemList[].MusicLevel） */
        final int level;
        /** 难度档位 0/1/2，对应 初/中/高级；-1 表示官方没标 */
        final int oldLev;

        ChartInfo(int level, int oldLev) {
            this.level = level;
            this.oldLev = oldLev;
        }
    }

    /** musicId -> (MusicLevNew -> 谱面信息) */
    private static Map<Integer, Map<Integer, ChartInfo>> sIndex;
    private static long sLoadedAt;

    private MusicLibrary() {
    }

    /** 取索引，必要时从缓存文件或接口加载。失败返回上次的或空表。 */
    static synchronized Map<Integer, Map<Integer, ChartInfo>> get(File cacheDir, String token) {
        long now = System.currentTimeMillis();
        if (sIndex != null && now - sLoadedAt < TTL_MS) {
            return sIndex;
        }

        // 1) 先看缓存文件
        File cache = new File(cacheDir, CACHE_NAME);
        if (cache.isFile() && now - cache.lastModified() < TTL_MS) {
            try {
                String body = readAll(new FileInputStream(cache));
                Map<Integer, Map<Integer, ChartInfo>> idx = buildIndex(body);
                if (!idx.isEmpty()) {
                    sIndex = idx;
                    sLoadedAt = now;
                    return sIndex;
                }
            } catch (Throwable ignored) {
                // 缓存坏了就重新拉
            }
        }

        // 2) 从接口拉
        try {
            String body = fetch(token);
            if (body != null) {
                Map<Integer, Map<Integer, ChartInfo>> idx = buildIndex(body);
                if (!idx.isEmpty()) {
                    sIndex = idx;
                    sLoadedAt = now;
                    writeCache(cache, body);
                    return sIndex;
                }
            }
        } catch (Throwable ignored) {
            // 拉不到就用旧的
        }

        return sIndex != null ? sIndex : new HashMap<Integer, Map<Integer, ChartInfo>>();
    }

    /** 查谱面信息，查不到返回 null。 */
    static ChartInfo infoOf(Map<Integer, Map<Integer, ChartInfo>> index, int musicId, int levTag) {
        if (index == null) {
            return null;
        }
        Map<Integer, ChartInfo> m = index.get(musicId);
        return m == null ? null : m.get(levTag);
    }

    /* ------------------------------------------------------------ 内部 */

    private static Map<Integer, Map<Integer, ChartInfo>> buildIndex(String json) {
        Map<Integer, Map<Integer, ChartInfo>> out = new HashMap<>();
        JSONArray arr;
        try {
            arr = new JSONArray(json);
        } catch (Throwable t) {
            // 返回不是合法 JSON 数组（接口报错页之类），当没数据
            return out;
        }
        for (int i = 0; i < arr.length(); i++) {
            JSONObject m = arr.optJSONObject(i);
            if (m == null) {
                continue;
            }
            int id;
            try {
                id = Integer.parseInt(m.optString("MusicID", "0"));
            } catch (NumberFormatException e) {
                continue;
            }
            JSONArray items = m.optJSONArray("MusicItemList");
            if (items == null) {
                continue;
            }
            Map<Integer, ChartInfo> charts = new HashMap<>();
            for (int j = 0; j < items.length(); j++) {
                JSONObject it = items.optJSONObject(j);
                if (it == null) {
                    continue;
                }
                int levNew = it.optInt("MusicLevNew", -999);
                int real = it.optInt("MusicLevel", 0);
                // MusicLev = 0/1/2 是经典谱的三档；-1 表示官方没标
                int old = it.optInt("MusicLev", -1);
                if (levNew != -999) {
                    charts.put(levNew, new ChartInfo(real, old));
                }
            }
            out.put(id, charts);
        }
        return out;
    }

    private static String fetch(String token) throws Exception {
        HttpURLConnection conn = null;
        InputStream in = null;
        try {
            // 注意：曲库接口不带 /api/ 前缀
            URL url = new URL("https://dancedemo.shenghuayule.com/Dance/MusicData/GetValidMusicList");
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(20000);
            conn.setRequestProperty("Authorization", "bearer " + token);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0");
            if (conn.getResponseCode() != 200) {
                return null;
            }
            in = conn.getInputStream();
            return readAll(in);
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

    private static String readAll(InputStream in) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) {
            bos.write(buf, 0, n);
        }
        return new String(bos.toByteArray(), StandardCharsets.UTF_8);
    }

    private static void writeCache(File cache, String body) {
        FileOutputStream fos = null;
        try {
            fos = new FileOutputStream(cache);
            fos.write(body.getBytes(StandardCharsets.UTF_8));
        } catch (Throwable ignored) {
            // 写不进就算了
        } finally {
            if (fos != null) {
                try {
                    fos.close();
                } catch (Throwable ignored) {
                    // 忽略
                }
            }
        }
    }
}
