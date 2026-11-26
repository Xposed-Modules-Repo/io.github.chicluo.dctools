package io.github.chicluo.dctools;

import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;

import java.io.OutputStream;

/** 把生成的图存进相册。 */
final class ImageSaver {

    private ImageSaver() {
    }

    /** @return 成功返回提示文案，失败返回错误文案 */
    static String saveToGallery(Context ctx, Bitmap bmp, String displayName) {
        OutputStream os = null;
        try {
            ContentValues values = new ContentValues();
            values.put(MediaStore.Images.Media.DISPLAY_NAME, displayName);
            values.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                // Android 10+ 用相对路径归档，不需要存储权限
                values.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/DanceCube");
            }

            Uri uri = ctx.getContentResolver()
                    .insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
            if (uri == null) {
                return "保存失败：系统没给 MediaStore 记录";
            }
            os = ctx.getContentResolver().openOutputStream(uri);
            if (os == null) {
                return "保存失败：拿不到输出流";
            }
            if (!bmp.compress(Bitmap.CompressFormat.PNG, 100, os)) {
                return "保存失败：编码 PNG 出错";
            }
            os.flush();
            return "已保存到相册 Pictures/DanceCube/" + displayName;
        } catch (Throwable t) {
            return "保存失败：" + t;
        } finally {
            if (os != null) {
                try {
                    os.close();
                } catch (Throwable ignored) {
                    // 忽略
                }
            }
        }
    }
}
