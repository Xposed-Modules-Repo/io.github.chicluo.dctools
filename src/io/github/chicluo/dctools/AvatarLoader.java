package io.github.chicluo.dctools;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.BitmapShader;
import android.graphics.Paint;
import android.graphics.Shader;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * 头像加载与圆形裁剪。
 *
 * 只在后台线程调用（出图本身就跑在线程里）。任何失败都返回 null，
 * 由调用方退回文字占位——头像缺失不能让整张图失败。
 */
final class AvatarLoader {

    private static final int MAX_BYTES = 3 << 20;  // 3 MB 上限
    private static final int TIMEOUT_MS = 8000;

    private AvatarLoader() {
    }

    /** 下载并解码，失败返回 null。 */
    static Bitmap load(String url) {
        if (url == null || url.isEmpty()) {
            return null;
        }
        HttpURLConnection conn = null;
        InputStream in = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(TIMEOUT_MS);
            conn.setReadTimeout(TIMEOUT_MS);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0");
            if (conn.getResponseCode() != 200) {
                return null;
            }
            in = conn.getInputStream();
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            int total = 0;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > MAX_BYTES) {
                    return null;
                }
                bos.write(buf, 0, n);
            }
            byte[] data = bos.toByteArray();
            return BitmapFactory.decodeByteArray(data, 0, data.length);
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

    /** 把任意位图裁成圆形（按 size 缩放居中裁剪）。 */
    static Bitmap circle(Bitmap src, int size) {
        if (src == null || size <= 0) {
            return null;
        }
        try {
            Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(out);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

            // 居中裁剪成正方形再缩放
            int side = Math.min(src.getWidth(), src.getHeight());
            int left = (src.getWidth() - side) / 2;
            int top = (src.getHeight() - side) / 2;
            Bitmap square = Bitmap.createBitmap(src, left, top, side, side);
            Bitmap scaled = Bitmap.createScaledBitmap(square, size, size, true);

            p.setShader(new BitmapShader(scaled, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
            c.drawCircle(size / 2f, size / 2f, size / 2f, p);

            if (square != src && !square.isRecycled()) {
                square.recycle();
            }
            if (scaled != square && !scaled.isRecycled()) {
                scaled.recycle();
            }
            return out;
        } catch (Throwable ignored) {
            return null;
        }
    }
}
