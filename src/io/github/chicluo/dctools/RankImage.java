package io.github.chicluo.dctools;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;

import java.util.List;

/**
 * 战力分析图，纯 Canvas 绘制，不依赖任何外部素材、不联网。
 *
 * 版式对齐 bot 里的那张图：标题 + 每个分区一张表 + 合计。
 * 第一版不画头像和渐变，先保证数据正确、能看清。
 */
final class RankImage {

    private static final int W = 1080;
    private static final int ROW_H = 58;
    private static final int HEADER_H = 210;
    private static final int SECTION_H = 76;
    private static final int FOOTER_H = 120;

    private static final int C_BG = 0xFF1B222C;
    private static final int C_BG_ALT = 0xFF222B37;
    private static final int C_TEXT = 0xFFEAF2F8;
    private static final int C_DIM = 0xFF8CA0B3;
    private static final int C_ACCENT = 0xFF4FC3F7;
    private static final int C_AP = 0xFFFFD54F;
    private static final int C_LINE = 0xFF34404F;

    /** 图上的一段（B15 一段、R15 一段）。 */
    static final class Section {
        final String title;
        final String subtitle;
        final List<RankApi.Song> songs;

        Section(String title, String subtitle, List<RankApi.Song> songs) {
            this.title = title;
            this.subtitle = subtitle;
            this.songs = songs;
        }
    }

    private RankImage() {
    }

    static Bitmap render(String title, String subtitle, List<Section> sections) {
        int bodyRows = 0;
        for (Section s : sections) {
            bodyRows += Math.max(1, s.songs.size());
        }
        int h = HEADER_H + sections.size() * SECTION_H + bodyRows * ROW_H + FOOTER_H;

        Bitmap bmp = Bitmap.createBitmap(W, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        c.drawColor(C_BG);

        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setTypeface(Typeface.DEFAULT);

        // ---- 头部 ----
        p.setColor(C_ACCENT);
        p.setTextSize(52);
        p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        c.drawText(title, 48, 88, p);

        p.setColor(C_DIM);
        p.setTextSize(28);
        p.setTypeface(Typeface.DEFAULT);
        c.drawText(subtitle, 48, 136, p);

        // ---- 各分区 ----
        int y = HEADER_H;
        int grandTotal = 0;
        int grandCount = 0;

        for (Section sec : sections) {
            // 分区标题
            p.setColor(C_ACCENT);
            p.setTextSize(34);
            p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            c.drawText(sec.title, 48, y + 42, p);

            p.setColor(C_DIM);
            p.setTextSize(24);
            p.setTypeface(Typeface.DEFAULT);
            c.drawText(sec.subtitle, 48, y + 72, p);

            p.setColor(C_LINE);
            c.drawRect(40, y, W - 40, y + 2, p);
            y += SECTION_H;

            // 表头
            p.setColor(C_DIM);
            p.setTextSize(24);
            c.drawText("#", 48, y + 30, p);
            c.drawText("曲目", 120, y + 30, p);
            drawRight(c, p, "定数", 790, y + 30);
            drawRight(c, p, "达成率", 920, y + 30);
            drawRight(c, p, "战力", 1032, y + 30);
            y += 44;

            // 行
            for (int i = 0; i < sec.songs.size(); i++) {
                RankApi.Song s = sec.songs.get(i);
                if (i % 2 == 1) {
                    p.setColor(C_BG_ALT);
                    c.drawRect(0, y, W, y + ROW_H, p);
                }
                int base = y + ROW_H - 18;

                p.setColor(C_DIM);
                p.setTextSize(26);
                c.drawText(String.format("%02d", i + 1), 48, base, p);

                p.setColor(C_TEXT);
                p.setTextSize(28);
                c.drawText(ellipsis(s.name, 14), 120, base, p);

                p.setColor(C_DIM);
                p.setTextSize(26);
                drawRight(c, p, String.valueOf(s.level), 790, base);

                p.setColor(C_AP);
                drawRight(c, p, String.format("%.2f%%", s.acc), 920, base);

                p.setColor(C_ACCENT);
                p.setTextSize(28);
                p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
                drawRight(c, p, String.valueOf(s.rating), 1032, base);
                p.setTypeface(Typeface.DEFAULT);

                grandTotal += s.rating;
                grandCount++;
                y += ROW_H;
            }

            // 分区小结
            int secTotal = RankApi.total(sec.songs);
            double secAvg = RankApi.average(sec.songs);
            p.setColor(C_DIM);
            p.setTextSize(26);
            c.drawText(String.format("合计 %d · 平均 %.1f", secTotal, secAvg), 48, y + 34, p);
            y += 52;
        }

        // ---- 页脚 ----
        p.setColor(C_LINE);
        c.drawRect(40, y + 10, W - 40, y + 12, p);
        p.setColor(C_TEXT);
        p.setTextSize(32);
        p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        c.drawText(String.format("总合计 %d", grandTotal), 48, y + 68, p);
        if (grandCount > 0) {
            drawRight(c, p, String.format("平均 %.1f", grandTotal / (double) grandCount), 1032, y + 68);
        }

        return bmp;
    }

    /** 文字右对齐到 x。 */
    private static void drawRight(Canvas c, Paint p, String text, int x, int y) {
        c.drawText(text, x - p.measureText(text), y, p);
    }

    /** 曲名过长时截断，避免压到右边的数列。 */
    private static String ellipsis(String s, int maxChars) {
        if (s == null) {
            return "";
        }
        if (s.length() <= maxChars) {
            return s;
        }
        return s.substring(0, maxChars - 1) + "…";
    }
}
