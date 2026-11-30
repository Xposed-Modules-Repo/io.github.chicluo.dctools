package io.github.chicluo.dctools;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * 在 App 界面上叠一个悬浮入口。
 *
 * 纯 Java 层实现：uni-app 的页面是 Vue 渲染的，从 Java 侧改不进去，
 * 但可以在 Activity 的 DecorView 上叠自己的 View。
 */
final class FloatingEntry {

    private static final String ENTRY_TAG = "dc_tools_entry";

    /** 战力分析的四种口径。 */
    // 取值必须和 showModePicker 里的菜单顺序一一对应：
    //   0 B15+R15 / 1 B30 / 2 B50 / 3 AP30
    // 之前 AP30 和 B50 写反了（AP30=2、B50=3），菜单选 B50 出来的是 AP30。
    private static final int MODE_B15 = 0;
    private static final int MODE_B30 = 1;
    private static final int MODE_B50 = 2;
    private static final int MODE_AP30 = 3;

    private FloatingEntry() {
    }

    static void attach(final Activity activity) {
        if (activity == null) {
            return;
        }
        try {
            final ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
            if (decor == null) {
                return;
            }
            if (decor.findViewWithTag(ENTRY_TAG) != null) {
                return;
            }
            // onResume 时布局可能还没完成，post 一下更稳
            decor.post(new Runnable() {
                @Override
                public void run() {
                    try {
                        addButton(activity, decor);
                    } catch (Throwable ignored) {
                        // 加不上就算了，别影响 App
                    }
                }
            });
        } catch (Throwable ignored) {
            // DecorView 不是 ViewGroup 之类，直接放弃
        }
    }

    private static void addButton(final Activity activity, ViewGroup decor) {
        if (decor.findViewWithTag(ENTRY_TAG) != null) {
            return;
        }

        TextView btn = new TextView(activity);
        btn.setTag(ENTRY_TAG);
        btn.setText("DC");
        btn.setTextColor(Color.WHITE);
        btn.setTextSize(11);
        btn.setGravity(Gravity.CENTER);
        btn.setAlpha(0.85f);

        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(0xFF2E3A4A);
        bg.setStroke(2, 0xFF4FC3F7);
        btn.setBackground(bg);

        int size = dp(activity, 42);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(size, size);
        // 放右下角、底部导航栏上方：右上角和 App 的「扫码登录」重叠，中间会挡内容
        lp.gravity = Gravity.BOTTOM | Gravity.END;
        lp.bottomMargin = dp(activity, 110);
        lp.rightMargin = dp(activity, 14);

        btn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showPanel(activity);
            }
        });

        decor.addView(btn, lp);
    }

    /** 入口点开后的面板。 */
    private static void showPanel(final Activity activity) {
        try {
            final String status = TokenStore.summary(activity);

            new AlertDialog.Builder(activity)
                    .setTitle("舞立方助手")
                    .setMessage(status)
                    .setPositiveButton("导出 Token", new android.content.DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(android.content.DialogInterface dialog, int which) {
                            String msg = TokenStore.exportNow(activity);
                            toast(activity, msg);
                        }
                    })
                    .setNeutralButton("战力分析", new android.content.DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(android.content.DialogInterface dialog, int which) {
                            showModePicker(activity);
                        }
                    })
                    .setNegativeButton("关闭", null)
                    .show();
        } catch (Throwable ignored) {
            // 弹窗失败不影响 App
        }
    }

    /** 选口径：B15+R15 / B30 / B50 / AP30。 */
    private static void showModePicker(final Activity activity) {
        try {
            final String[] items = new String[]{
                    "B15 + R15 战力分析",
                    "B30 战力分析（战力前 30 首）",
                    "B50 战力分析（战力前 50 首）",
                    "AP30 满分成绩（AP 前 30 首）",
            };
            new AlertDialog.Builder(activity)
                    .setTitle("选一个")
                    .setItems(items, new android.content.DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(android.content.DialogInterface dialog, int which) {
                            showRank(activity, which);
                        }
                    })
                    .setNegativeButton("取消", null)
                    .show();
        } catch (Throwable ignored) {
            // 忽略
        }
    }

    /** 拉数据 + 画图，全程后台线程，结果回主线程显示。 */
    private static void showRank(final Activity activity, final int mode) {
        final String token = TokenStore.accessToken(activity);
        if (token == null) {
            toast(activity, "还没有登录，先在 App 里扫码登录");
            return;
        }
        final int userId = TokenStore.userId(activity);
        toast(activity, "正在拉取成绩…");

        new Thread(new Runnable() {
            @Override
            public void run() {
                final Bitmap bmp;
                final String error;
                final String name;

                java.util.Map<Integer, java.util.Map<Integer, MusicLibrary.ChartInfo>> lib =
                        MusicLibrary.get(activity.getFilesDir(), token);
                java.util.List<RankApi.Song> all = RankApi.fetchOfficial(token, lib);

                if (all.isEmpty()) {
                    bmp = null;
                    error = "没拉到成绩，检查网络或登录是否过期";
                    name = "empty.png";
                } else {
                    // 个人资料、头像、战力曲线：任何一项拉不到都不影响出图
                    ProfileApi.Profile prof = ProfileApi.fetch(token, userId);
                    Bitmap avatar = AvatarLoader.circle(
                            AvatarLoader.load(prof.avatarUrl), 96);
                    java.util.List<ProfileApi.RatioPoint> history =
                            ProfileApi.fetchHistory(token, userId);

                    java.util.List<RankImage.Section> sections = new java.util.ArrayList<>();

                    if (mode == MODE_B15) {
                        // B15 和 R15 是同一张图的两段，和 bot 一致
                        java.util.List<RankApi.Song> b15 = RankApi.best(all, 15);
                        java.util.Set<Integer> officialIds = new java.util.HashSet<>();
                        for (RankApi.Song s : all) {
                            officialIds.add(s.id);
                        }
                        java.util.List<RankApi.Song> r15 =
                                RankApi.fetchRecent(token, officialIds, lib, 15);

                        sections.add(new RankImage.Section(
                                "B15 战力分析",
                                String.format("最佳 15 首 · 合计 %d · 平均 %.1f",
                                        RankApi.total(b15), RankApi.average(b15)),
                                b15));
                        sections.add(new RankImage.Section(
                                "R15 最近游玩",
                                String.format("最近 15 局 · 01 为最新 · 合计 %d · 平均 %.1f",
                                        RankApi.total(r15), RankApi.average(r15)),
                                r15));
                        name = "B15_R15.png";
                    } else if (mode == MODE_AP30) {
                        java.util.List<RankApi.Song> top = RankApi.apTop(all, 30);
                        sections.add(new RankImage.Section(
                                "AP30 满分成绩",
                                String.format("ALL PERFECT · 前 30 首 · 共 %d 首", top.size()),
                                top));
                        name = "AP30.png";
                    } else if (mode == MODE_B50) {
                        java.util.List<RankApi.Song> top = RankApi.best(all, 50);
                        sections.add(new RankImage.Section(
                                "B50 战力分析",
                                String.format("战力前 50 首 · 仅官谱 · 共 %d 首", top.size()),
                                top));
                        name = "B50.png";
                    } else {
                        java.util.List<RankApi.Song> top = RankApi.best(all, 30);
                        sections.add(new RankImage.Section(
                                "B30 战力分析",
                                String.format("战力前 30 首 · 仅官谱 · 共 %d 首", top.size()),
                                top));
                        name = "B30.png";
                    }

                    int count = 0;
                    for (RankImage.Section s : sections) {
                        count += s.songs.size();
                    }
                    if (count == 0) {
                        bmp = null;
                        error = "没有符合条件的成绩";
                    } else {
                        bmp = RankImage.render(prof, sections, avatar, history);
                        error = null;
                    }
                }

                final String fName = name;
                activity.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (bmp == null) {
                            toast(activity, error == null ? "生成失败" : error);
                        } else {
                            showBitmap(activity, bmp, fName);
                        }
                    }
                });
            }
        }, "dc-rank").start();
    }

    /** 显示生成的图，带保存按钮。 */
    private static void showBitmap(final Activity activity, final Bitmap bmp, final String fileName) {
        try {
            ImageView iv = new ImageView(activity);
            iv.setImageBitmap(bmp);
            iv.setAdjustViewBounds(true);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);

            ScrollView sv = new ScrollView(activity);
            sv.addView(iv);

            new AlertDialog.Builder(activity)
                    .setTitle("战力分析")
                    .setView(sv)
                    .setPositiveButton("保存到相册", new android.content.DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(android.content.DialogInterface dialog, int which) {
                            String msg = ImageSaver.saveToGallery(activity, bmp, fileName);
                            toast(activity, msg);
                        }
                    })
                    .setNegativeButton("关闭", null)
                    .show();
        } catch (Throwable t) {
            toast(activity, "显示失败：" + t);
        }
    }

    private static void toast(Context ctx, String msg) {
        try {
            android.widget.Toast.makeText(ctx, msg, android.widget.Toast.LENGTH_SHORT).show();
        } catch (Throwable ignored) {
            // 忽略
        }
    }

    private static int dp(Context ctx, int value) {
        return (int) (value * ctx.getResources().getDisplayMetrics().density + 0.5f);
    }
}
