# 漫画

一个原生 Android 本地漫画阅读器（Kotlin + Jetpack Compose），中文界面，完全离线：不联网、没有账号、广告和统计，漫画文件只保存在本机。

## 主要功能

### 导入

- 通过系统文件选择器（SAF）导入，不需要任何存储权限：
  - 文件夹：一本漫画一个目录（含子目录），只复制图片与 `ComicInfo.xml`
  - 压缩包：ZIP / CBZ
- 页面按自然顺序排序（`page2` 排在 `page10` 之前），自动忽略隐藏文件与 macOS 的 `__MACOSX` 元数据。
- 支持 JPG / JPEG / PNG / WebP / GIF / BMP；RAR / 7Z / EPUB 暂不支持。
- 导入时把漫画复制到应用私有目录，之后完全离线可读，删除应用内漫画不影响原始文件。

### 书架

- 封面：目录 / 压缩包的第一张图，或 `ComicInfo.xml` 指定的封面。
- 标题、作者（来自 `ComicInfo.xml`，没有则不显示）、页数、阅读进度条。
- 排序：最近阅读 / 最近导入 / 标题 / 作者。
- 删除（二次确认，同时清理进度与书签）。
- 顶部「继续阅读」入口，直达最近读过的一本。

### 阅读

- 阅读模式：单页、双页拼合（宽图独占整行）、纵向卷轴（Webtoon 连续加载，可选页间间隙）。
- 阅读方向：从左到右（LTR）与从右到左（RTL，日漫 / 港漫）。
- 手势：点击左 / 右区域翻页，点击中间呼出工具栏，双击缩放（放大后可拖动平移）。
- 预加载相邻页，并按屏幕尺寸降采样解码，避免大图占满内存。
- 设置：背景色（黑 / 深灰 / 白）、屏幕常亮、底部显示页数与百分比进度。

### 进度与书签

- 退出阅读或重启应用后，自动回到上次读到的页。
- 页级书签：为当前页添加 / 取消书签，书签列表可跳转、可删除。

## 系统要求

- Android 8.0（API 26）及以上

## 安装与构建

- 当前版本：`0.0.1`（`versionName`），版本记录见 `CHANGELOG.md`。
- 直接安装：使用构建好的 debug APK，路径 `app/build/outputs/apk/debug/app-debug.apk`。
- 从源码构建：需要 JDK 17 与 Android SDK 36。

```bash
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
./gradlew :app:ktlintCheck
```

项目依赖共享设计库 `zenkit-common`（JitPack 坐标 `com.github.h1s97x:common:v0.1.0`，仓库 `https://jitpack.io`，首次解析需要联网）。如果本地有 zenkit-common 源码，可加 `-PzenkitCommonPath=<zenkit-common 目录>` 以源码方式一起构建。

## 权限与隐私

- 不申请任何权限（包括联网），不发起任何网络请求。
- 导入的漫画文件保存在应用私有目录；阅读进度、书签保存在本机 Room 数据库；设置保存在本机 DataStore。数据不会上传。
- 应用允许系统备份（`allowBackup`），书架数据可能随系统备份或换机迁移。

## 已知限制

- 只支持文件夹与 ZIP / CBZ；RAR / 7Z / EPUB / PDF / MOBI 不支持。
- 不做在线图源、云同步与账号。
- 导入是「复制」而不是引用：大目录会占用应用存储空间，原始文件改动不会同步到应用内。
- 双页拼合按相邻页配对，除宽图外不识别其它跨页标记。
- 卷轴模式的阅读进度按首个可见页记录。
- 没有横屏 / 平板专用布局。

## 许可证

本项目基于 Apache License 2.0 发布，Copyright 2026 H1S97X。

## 致谢

界面风格沿用 ZenKit Design System；使用了 Kotlin、Jetpack Compose、AndroidX、Room 等开源项目。阅读器的通用交互思路参考了开源漫画阅读器的做法，实现为独立编写，未复制其代码。
