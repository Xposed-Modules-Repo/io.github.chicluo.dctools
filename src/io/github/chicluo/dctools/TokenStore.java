package io.github.chicluo.dctools;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * 从 App 自己的 uni-app storage 数据库里读登录 token，并导出成 JSON 文件。
 *
 * 位置：data/data/com.shenghuayule.dcbase/databases/DCStorage
 * 表：DC_&lt;数字&gt;_storage，key 形如 global.tokenInfo&lt;baseUrl&gt;
 * value 是 {"type":"object","data":{access_token, refresh_token, userId, ...}}
 */
final class TokenStore {

    private TokenStore() {
    }

    /** 读原始 value（uni-app 的 {type,data} 包装）。没有就返回 null。 */
    static String readRaw(Context ctx) {
        File dbFile = new File(ctx.getDataDir(), "databases/DCStorage");
        if (!dbFile.isFile()) {
            return null;
        }

        SQLiteDatabase db = null;
        Cursor c = null;
        try {
            db = SQLiteDatabase.openDatabase(
                    dbFile.getPath(), null, SQLiteDatabase.OPEN_READONLY);
            String table = findStorageTable(db);
            if (table == null) {
                return null;
            }
            c = db.rawQuery(
                    "SELECT value FROM " + table + " WHERE key LIKE 'global.tokenInfo%'", null);
            if (!c.moveToFirst()) {
                return null;
            }
            return c.getString(0);
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (c != null) {
                c.close();
            }
            if (db != null) {
                db.close();
            }
        }
    }

    /** 单独取 access_token，给数据层用。没有就返回 null。 */
    static String accessToken(Context ctx) {
        String raw = readRaw(ctx);
        if (raw == null) {
            return null;
        }
        return pick(raw, "access_token");
    }

    /** 取 userId（舞立方角色 ID），拿不到返回 0。 */
    static int userId(Context ctx) {
        String raw = readRaw(ctx);
        if (raw == null) {
            return 0;
        }
        String s = pick(raw, "userId");
        if (s == null) {
            s = pick(raw, "UserID");
        }
        if (s == null) {
            return 0;
        }
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** 面板上显示的一行状态。 */
    static String summary(Context ctx) {
        String raw = readRaw(ctx);
        if (raw == null || raw.isEmpty()) {
            return "当前没有登录状态。\n先在 App 里扫码登录一次，再回到这里。";
        }
        // 不做完整 JSON 解析，够显示就行
        String access = pick(raw, "access_token");
        String uid = pick(raw, "userId");
        String expires = pick(raw, "expires");
        StringBuilder sb = new StringBuilder();
        sb.append("登录状态：已登录\n");
        if (uid != null) {
            sb.append("用户 ID：").append(uid).append('\n');
        }
        if (expires != null) {
            sb.append("过期时间：").append(expires).append('\n');
        }
        if (access != null) {
            sb.append("Token：").append(access.length()).append(" 字符\n");
        }
        sb.append("\n导出的文件在：\nAndroid/data/com.shenghuayule.dcbase/files/dc_token.json");
        return sb.toString();
    }

    /** 立即导出，返回给用户看的提示。 */
    static String exportNow(Context ctx) {
        String raw = readRaw(ctx);
        if (raw == null || raw.isEmpty()) {
            return "没有可导出的登录状态，先在 App 里登录";
        }
        try {
            File out = new File(ctx.getExternalFilesDir(null), "dc_token.json");
            File parent = out.getParentFile();
            if (parent != null && !parent.exists()) {
                //noinspection ResultOfMethodCallIgnored
                parent.mkdirs();
            }
            FileOutputStream fos = new FileOutputStream(out);
            try {
                fos.write(raw.getBytes(StandardCharsets.UTF_8));
            } finally {
                fos.close();
            }
            return "已导出：" + out.getName() + "（" + raw.length() + " 字节）";
        } catch (Throwable t) {
            return "导出失败：" + t;
        }
    }

    /* ------------------------------------------------------------ 内部 */

    private static String findStorageTable(SQLiteDatabase db) {
        Cursor c = null;
        try {
            c = db.rawQuery(
                    "SELECT name FROM sqlite_master WHERE type='table' AND name LIKE '%_storage'",
                    null);
            while (c.moveToNext()) {
                String name = c.getString(0);
                if (name != null && name.startsWith("DC_")) {
                    return name;
                }
            }
        } catch (Throwable ignored) {
            // 查不到就当没有
        } finally {
            if (c != null) {
                c.close();
            }
        }
        return null;
    }

    /** 从 JSON 文本里抠一个字段值，避免引入 json 库。 */
    private static String pick(String json, String key) {
        try {
            String needle = "\"" + key + "\"";
            int i = json.indexOf(needle);
            if (i < 0) {
                return null;
            }
            int colon = json.indexOf(':', i + needle.length());
            if (colon < 0) {
                return null;
            }
            int start = colon + 1;
            while (start < json.length() && Character.isWhitespace(json.charAt(start))) {
                start++;
            }
            if (start >= json.length()) {
                return null;
            }
            char first = json.charAt(start);
            if (first == '"') {
                int end = json.indexOf('"', start + 1);
                return end < 0 ? null : json.substring(start + 1, end);
            }
            int end = start;
            while (end < json.length() && ",}\n".indexOf(json.charAt(end)) < 0) {
                end++;
            }
            return json.substring(start, end).trim();
        } catch (Throwable ignored) {
            return null;
        }
    }
}
