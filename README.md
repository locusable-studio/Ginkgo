# Ginkgo

[![Android 构建状态](https://github.com/locusable-studio/Ginkgo/actions/workflows/android-main-release.yml/badge.svg)](https://github.com/locusable-studio/Ginkgo/actions/workflows/android-main-release.yml)
![应用版本](assets/badges/version.svg)
![Android 8.1](assets/badges/android.svg)

Ginkgo 是为初代小米多看电纸书（Android 8.1）设计的墨水屏桌面。

[**下载最新版 APK**](https://github.com/locusable-studio/Ginkgo/releases/latest)

## 界面预览

截图中的书籍为虚构作品，封面为原创插画，阅读记录为示例数据。

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/home.png" width="200" alt="首页"><br>首页</td>
    <td align="center"><img src="docs/screenshots/apps.png" width="200" alt="应用"><br>应用</td>
    <td align="center"><img src="docs/screenshots/shelf.png" width="200" alt="书架"><br>书架</td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/settings.png" width="200" alt="设置"><br>设置</td>
    <td align="center"><img src="docs/screenshots/about.png" width="200" alt="关于"><br>关于</td>
    <td align="center"><img src="docs/screenshots/wallpaper.png" width="200" alt="书架壁纸"><br>书架壁纸</td>
  </tr>
</table>

## 书架

本地图书和微信读书的书都在同一个书架上。点按封面即可跳转到对应的阅读应用；Ginkgo 不导入或显示书籍正文。

- **本地书架（多看）**：Ginkgo 显示 `Books/` 目录里的书，打开时只向多看传递书籍 ID。拷入新书后，请先打开「多看桌面 → 书架」刷新书目。即使 Ginkgo 已显示新书，也要等多看完成索引后才能从 Ginkgo 打开。
- **微信读书**：在 Ginkgo 的「设置 → 账号」中登录微信读书，即可同步书架。要打开书籍阅读，还需在微信读书墨水屏版中单独登录，两处登录状态不互通。

在书架顶部输入书名，按键盘上的「搜索」即可筛选已开启的来源，包括文件夹里的书。结果仍显示在原书架上，点输入框右侧的 × 可清空书名并恢复完整书架。长按书籍封面，可在同一弹框里置顶或沉底；沉底的书仍能打开，但不出现在「继续阅读」和书架壁纸中。

## 首页与阅读记录

首页始终保留「继续阅读」和「阅读记录」两栏，即使还没打开过书也会显示。「设置 → 书架来源」中的开关对这两栏同样生效：关闭某个来源后，首页不再显示该来源的书，也不把它们计入阅读记录；重新开启后，原有记录会恢复显示。

「阅读记录」日历展示最近 20 周的打开记录。数字和当天书单按同一范围显示：只计入已开启来源中仍在书架的书，同一本书一天打开多次只算一本。离开书架不会删除历史，同一本书回到书架后可恢复显示。Ginkgo 记录的是 Android 接受的打开请求，不是实际阅读时长。

## 安装与更新

在[最新发布页](https://github.com/locusable-studio/Ginkgo/releases/latest)的 **Assets**（发布文件）中下载 APK 并安装。系统提示选择桌面时，选「Ginkgo」即可。

每天第一次进入 Ginkgo 桌面时，会在后台检查正式版更新。没有新版或网络不可用时不会弹窗；发现新版时，在当前页面显示更新日志，由你选择是否下载或安装。也可以随时在「设置 → 工具 → 检查更新」中手动检查。

## 维护者发布规则

**禁止从功能分支发 Release。** 先通过 PR 合入 `main`，再到 GitHub Actions 的 **Android Build → Run workflow** 选择 `main`。不要在功能分支打发布标签，也不要手动创建 Release。非 `main` 的运行以及直接推送 `v*` 标签都会被新版工作流明确拒绝，不构建、不签名、不发布。

版本号、徽章和该版本的中文日志必须先进入 `main`。工作流验证并签名 APK 后，才在此次构建的 `main` 提交上创建版本标签，发布 APK 与 `update.json`；已存在的标签不会被覆盖。

## 许可证

版权所有 © 2026 Locusable Studio。Ginkgo 源代码采用 [MIT 许可证](LICENSE)。

截图中出现的第三方美术作品和商标不在此许可证的授权范围内。
