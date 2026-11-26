# 舞立方助手 v1.0.0

在舞立方官方 App 里加一个悬浮入口，直接看战力分析、保存成图。

## 装之前要有的

| 依赖 | 说明 |
|---|---|
| Root | KernelSU / Magisk 任一 |
| Zygisk | Zygisk Next（模块名 `zygisksu`） |
| Xposed 框架 | **Vector**（`zygisk_vector`，LSPosed 分支，需 2.1+ / libxposed API 102） |

三个都有了再往下走。LSPosed 老版本不行，它没有 libxposed API 102。

## 安装

```bash
adb install -r 舞立方助手-v1.0.0.apk

# 用 Vector 的 CLI 启用（也可以在其管理器里点）
adb shell "su -c 'sh /data/adb/modules/zygisk_vector/cli modules enable io.github.chicluo.dctools'"
adb shell "su -c 'sh /data/adb/modules/zygisk_vector/cli scope set io.github.chicluo.dctools com.shenghuayule.dcbase/0'"

# 重启舞立方 App
adb shell am force-stop com.shenghuayule.dcbase
```

打开 App，右下角会出现一个圆形 **DC** 按钮。

## 能干什么

点 DC：

| 项 | 说明 |
|---|---|
| 登录状态 | 显示用户 ID、token 过期时间 |
| 导出 Token | 写到 `Android/data/com.shenghuayule.dcbase/files/dc_token.json`，给 bot 用就免扫码 |
| 战力分析 | 三种口径：**B15 + R15** / **B30** / **AP30** |

生成的图可以直接**保存到相册**（`Pictures/DanceCube/`）。

## 数据从哪来

只调舞立方官方接口 `dancedemo.shenghuayule.com`，不碰任何第三方。

- `GetMyRankNew` × 5 个曲风分类 → 全量成绩
- `GetValidMusicList` → 曲库定数（931 首，本地缓存 24 小时）
- `GetLastPlay` → 最近游玩（R15）

战力公式和 bot 侧一致（`core/client.py` 的 `compute_rating`）。

## 两个容易踩的坑（开发向备注）

1. `GetMyRankNew` 返回的 `MusicLev` 是**难度标签**（11-14），不是定数。
   真实定数只在曲库的 `MusicItemList[].MusicLevel` 里。
2. `ItemRankList` 是数组，一首歌可能有多个难度的成绩记录，必须**遍历**，
   只取 `[0]` 会漏掉玩家在更高难度上的成绩。

## 已知限制

- 只测过舞立方 App **1.9.51**（Android 15）
- 图的视觉效果比 bot 版简化（没有头像、渐变背景、战力曲线、难度徽章）
- R15 用 `GetLastPlay`，它不带 `OwnerType`，靠全量官谱的 id 集合反查过滤

## 卸载

```bash
adb shell "su -c 'sh /data/adb/modules/zygisk_vector/cli modules disable io.github.chicluo.dctools'"
adb uninstall io.github.chicluo.dctools
```

## 文件信息

| | |
|---|---|
| 包名 | `io.github.chicluo.dctools` |
| 版本 | 1.0.0 (versionCode 100) |
| minSdk / targetSdk | 26 / 34 |
| 大小 | 25,252 字节 |
| SHA256 | `1A7B1628C4030BF482373CF6625DF69D6401F3CBAC30541AF524B54D174C175E` |

签名密钥在 `build/dc.p12`（口令 `dctools123`），重装同签名才能覆盖升级。
