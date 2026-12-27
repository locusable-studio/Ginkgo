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

本地图书和微信读书共用一个书架。点按封面跳转到对应的阅读应用；Ginkgo 不导入或显示正文。

- **本地书架（多看）**：把书拷到设备存储根目录的 `Books/`，并允许 Ginkgo 读取存储。新书要先到「多看桌面 → 书架」刷新，才能从 Ginkgo 打开。
- **微信读书**：在「设置 → 账号 → 微信读书」扫码同步书架；阅读时需在微信读书墨水屏版中另行登录。

> **风险提示：** 微信读书同步为非官方实现，可能失效或触发账号风控。扫码登录后，Ginkgo 会在本机保留用于同步的登录凭据。在「设置 → 账号」退出可清除 Ginkgo 中的登录凭据、缓存和打开记录。

在书架顶部输入书名，点右侧「搜索」或按键盘搜索键，可查找文件夹内外的书。分卷书名可以省略空格和连接号。点「×」清空筛选。

长按封面可置顶或沉底。沉底的书仍可打开，但不出现在「继续阅读」和书架壁纸中。导出壁纸只使用已开启的书架来源。

## 首页与阅读记录

- **继续阅读**：回到最近打开的书，并显示微信读书已同步的进度和时长。
- **阅读记录**：按天统计从 Ginkgo 打开过且仍在书架上的书。同一本书一天只算一次，不统计阅读时长；书回到书架后可恢复显示原有记录。

点按日期可查看当天的书单，再点封面即可打开对应的书；标有「暂不可打开」的记录只能查看。

没有记录时两栏也会显示。在「设置 → 书架来源」关闭某个来源，会暂时隐藏它的书和记录。微信读书登录失效后仍能查看已缓存的书架，在「设置 → 账号」重新扫码即可恢复同步。

## 安装与更新

在[最新发布页](https://github.com/locusable-studio/Ginkgo/releases/latest)的 **Assets**（发布文件）中下载并安装 APK。系统提示选择桌面时，选「Ginkgo」。

每天首次进入桌面时，Ginkgo 会在后台检查更新，发现新版才提示，由你决定是否更新。也可在「设置 → 工具 → 检查更新」中手动检查。

## 许可证

版权所有 © 2026 Locusable Studio。Ginkgo 源代码采用 [MIT 许可证](LICENSE)。

截图中出现的第三方美术作品和商标不在此许可证的授权范围内。
