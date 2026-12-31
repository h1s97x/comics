# 漫画

一个原生 Android 漫画阅读器（Kotlin + Jetpack Compose），中文界面，本地优先：本地漫画完全离线可读，不联网、没有账号、广告和统计；另提供可选的在线图源机制，由用户自行导入 JSON 规则访问自己有权访问的来源，应用不内置任何图源。

## 主要功能

### 导入

- 通过系统文件选择器（SAF）导入，不需要任何存储权限：
  - 文件夹：一本漫画一个目录（含子目录），只复制图片与 `ComicInfo.xml`
  - 压缩包：ZIP / CBZ / RAR / CBR / 7Z / CB7 / EPUB
- 页面按自然顺序排序（`page2` 排在 `page10` 之前），自动忽略隐藏文件与 macOS 的 `__MACOSX` 元数据。
- 支持 JPG / JPEG / PNG / WebP / GIF / BMP 图片。
- EPUB 按 OPF 的 spine 顺序排列页面（与书籍阅读顺序一致）并读取 OPF 元数据；RAR / 7Z 为顺序解压，页面按自然顺序排列。
- 三种新格式都兼容 `ComicInfo.xml`；加密、损坏或不支持的压缩方式会给出明确的中文提示。
- 导入时把漫画复制到应用私有目录，之后完全离线可读，删除应用内漫画不影响原始文件。

### 书架

- 封面：目录 / 压缩包的第一张图，或 `ComicInfo.xml` 指定的封面；在线漫画使用远程封面（磁盘缓存）。
- 标题、作者（来自 `ComicInfo.xml`，没有则不显示）、页数、阅读进度条。
- 排序：最近阅读 / 最近导入 / 标题 / 作者。
- 搜索：按标题 / 作者实时过滤，列表头显示「匹配数 / 总数」。
- 删除（二次确认，同时清理进度与书签；在线漫画同时清理离线缓存）。
- 顶部「继续阅读」入口，直达最近读过的一本。
- 在线漫画与本地漫画区分显示：封面角标「在线」、副标题标明在线 / 本地数量、在线无本地进度百分比。

### 阅读

- 阅读模式：单页、双页拼合（宽图独占整行，可选「封面单独显示」）、纵向卷轴（Webtoon 连续加载，可选页间间隙）。
- 阅读方向：从左到右（LTR）与从右到左（RTL，日漫 / 港漫）。
- 手势：点击左 / 右区域翻页，点击中间呼出工具栏，双击缩放（以点击位置为锚点，放大后可拖动平移且不越界）。
- 预加载相邻页，并按屏幕尺寸降采样解码，避免大图占满内存。
- 设置：背景色（黑 / 深灰 / 白）、屏幕常亮、亮度压暗（20%~100%，不影响系统亮度）、音量键翻页、底部显示页数与百分比进度。
- 底部跳页滑块：拖动时预览目标页，松手后跳转。
- 页面索引与尺寸落盘缓存：第二次打开同一本漫画直接复用页面顺序与宽高；RAR / 7Z 打开时不预解全本，尺寸在首次解码时补记。

### 在线图源

- 图源管理（书架右上角「在线图源」）：从文件导入 JSON、粘贴 JSON 文本导入并校验；启用 / 禁用、删除、编辑后重新校验保存；可查看只读的示例模板（仅演示格式，地址为占位域名 `example.org`，应用不会自动导入）。
- 在线搜索：按关键词分页搜索，可「加载更多」；点击结果查看详情（标题、作者、标签、简介、章节列表）。
- 加入书架：详情页可「加入书架」并「开始阅读」；同一地址不会重复入架。
- 在线阅读：远程图片走磁盘缓存（按漫画分目录、共享封面缓存），同屏预加载相邻页（最多 3 路并发），加载中显示占位、失败显示错误与「重试」，支持单页重试与整章重新加载；章节列表可随时切换章节。
- 整章下载：阅读页底部或目录弹窗、详情页章节行都可下载当前章到本地离线；显示进度（已下载 / 总数），失败可重试（只补下缺失页）；已离线章节可离线打开阅读，也可在目录里删除离线缓存。
- 离线优先：已下载的章节直接读缓存；章节列表与详情在离线时回退到上次的快照。
- 权限说明：图源页面与搜索页均说明联网仅用于访问用户自行添加的图源，本地漫画阅读全程离线，请只导入自己有权访问的规则并遵守当地法律与站点条款。

### 界面与设计

- 统一设计语言（0.0.4 起）：色板、圆角、间距、字阶、图标、动效时长集中在 `ComicsTheme.kt`，共用组件在 `ui/components/ComicsUi.kt`，同时适配浅色与深色；完整约定与视觉验收步骤见 [`docs/design.md`](docs/design.md)。
- 书架：两列封面网格（0.72 封面比例、在线 / 本地角标、底部进度条）、顶部圆形图标按钮（在线图源 / 排序 / 外观）、继续阅读卡片、骨架屏与空态。
- 阅读页：沉浸式全屏（隐藏状态栏与导航栏，边缘滑动可临时呼出），点击中间呼出上下渐变控制层（240ms 滑入），目录改为右侧抽屉，阅读设置改为可滚动底部面板（分组卡片、统一开关与滑块）。
- 图源管理、在线搜索与详情：卡片化列表、骨架加载、状态胶囊（已启用 / 已禁用 / 已离线 / 已在书架）、校验失败红色提示块、统一的圆角弹层。

### 在线图源规则格式

自研 JSON 格式（顶层 `format: 1`），字段全部为 UTF-8 JSON，未知字段会被拒绝以免拼写错误：

- 基本信息：`id`（唯一标识）、`name`、`version`、`description`、`baseUrl`、`charset`（默认 `UTF-8`）、`headers`、`referer`。
- `search`：`url`（含 `{keyword}`、`{page}` 占位符）、`method`（GET / POST）、`body`（POST 时必填，支持占位符）、`headers`、`maxResults`（默认 50，上限 200）；`items` 为列表抽取规则。
- 列表抽取规则（`search.items` 与 `chapters.list`）：`regex` 匹配 HTML 片段，`url` / `title` / `cover` / `author` / `group` 为捕获组编号（从 1 开始）；`urlTemplate` 拼接地址；`limit`；章节另支持 `reverse` 反转顺序。
- `detail`：`url` 模板（为空时用条目地址）、`titleRegex`、`authorRegex`、`coverRegex`、`descriptionRegex`、`tagsRegex`、`headers`。
- `pages`：`images` 正则抽取图片地址；`urlTemplate` 拼接图片地址；`split` 把懒加载的单属性拆成多张图；`downloadHeaders` 与 `downloadReferer`（`chapter` / `detail` / `none`）控制图片请求头与 Referer；`pagination` 支持 URL 模板分页（`url` 含 `{page}`）或下一页链接（`nextRegex`），`maxPages` 默认 10、上限 50；`maxImages` 默认 300、上限 1000。
- 地址模板占位符：`{base}`、`{url}`、`{keyword}`、`{page}`、`{value}`（抽取到的原始地址）。

### 进度与书签

- 退出阅读或重启应用后，自动回到上次读到的页；在线漫画同时记住章节。
- 页级书签：为当前页添加 / 取消书签，书签列表可跳转、可删除。

## 系统要求

- Android 8.0（API 26）及以上

## 安装与构建

- 当前版本：`0.0.5`（`versionName`），版本记录见 `CHANGELOG.md`。
- 直接安装：使用构建好的 debug APK，路径 `app/build/outputs/apk/debug/app-debug.apk`。
- 从源码构建：需要 JDK 17 与 Android SDK 36。

```bash
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
./gradlew :app:ktlintCheck
```

项目依赖共享设计库 `zenkit-common`（JitPack 坐标 `com.github.h1s97x:common:v0.1.0`，仓库 `https://jitpack.io`，首次解析需要联网）。如果本地有 zenkit-common 源码，可加 `-PzenkitCommonPath=<zenkit-common 目录>` 以源码方式一起构建。

## CI 与覆盖率

- **持续集成**：CNB 通过 `.cnb.yml` 与 `ci/android.Dockerfile`（JDK 17 + Android SDK 36）运行流水线，并挂载 `gradle:/root/.gradle:copy-on-write` 缓存：
  - 推送 `main`：`build-and-test` 运行 `:app:testDebugUnitTest`、`:app:assembleDebug`、`:app:ktlintCheck`、`:app:koverXmlReportDebug`、`:app:koverVerifyDebug`；同一推送还会由 `sync-to-github` 同步到 GitHub 同名仓库。
  - Pull Request 到 `main`：`pull-request-check` 运行同样的测试、构建、ktlint 与覆盖率检查；不引用密钥、不同步 GitHub。
- **覆盖率**：使用 Kover Gradle 插件 `0.9.11`（Apache-2.0），仅统计 `:app` debug 变体的本地 JVM 单元测试（21 个测试类 / 175 项测试），不包含 `androidTest` / 真机插桩测试；统计范围包含 Compose UI、依赖 `Context` / `ContentResolver` 的实现与 `BuildConfig` 等。
- **最低门槛**：`app/build.gradle.kts` 的 Kover 验证规则要求 debug 变体行覆盖率（LINE）不低于 **19%**（`minBound(19)`），低于门槛时 `koverVerifyDebug` 失败并阻断流水线。
- **当前基线（2027-01-01）**：行 23.12%（1617 / 6995）、指令 20.57%（13826 / 67229）、分支 32.20%（1396 / 4336）、方法 28.31%（246 / 869）、类 29.09%（80 / 275）。门槛按当前行覆盖率留出约 4.1 个百分点波动余量。
- **本地执行**：

  ```bash
  # 单测、构建、ktlint 与覆盖率门槛一次跑完
  ./gradlew :app:testDebugUnitTest :app:assembleDebug :app:ktlintCheck \
    :app:koverXmlReportDebug :app:koverVerifyDebug

  # 单独生成 HTML / XML 覆盖率报告（会自动运行 debug 单测）
  ./gradlew :app:koverHtmlReportDebug :app:koverXmlReportDebug
  ```

  本地如需改用 zenkit-common 源码联调，可在命令后追加 `-PzenkitCommonPath=<zenkit-common 源码目录>`。覆盖率报告位于 `app/build/reports/kover/htmlDebug/index.html` 与 `app/build/reports/kover/reportDebug.xml`，详细基线见 [docs/ENGINEERING.md](docs/ENGINEERING.md)。

## 权限与隐私

- 仅申请 `INTERNET` 权限，且只用于访问你自行添加的在线图源（搜索、加载封面与漫画图片）。不导入图源时不会发起任何网络请求；本地漫画阅读全程离线。
- 图源、在线漫画、图源规则与离线缓存均保存在本机：图源与书架在应用私有目录的 Room 数据库，远程图片缓存在应用私有目录 `files/online/`。
- 应用不内置任何图源，不提供任何内容，不上传你的数据，也没有账号、广告与统计。
- 应用允许系统备份（`allowBackup`），书架数据可能随系统备份或换机迁移。

## 已知限制

- 支持文件夹与 ZIP / CBZ / RAR / CBR / 7Z / CB7 / EPUB（图片型）；PDF / MOBI 不支持。
- EPUB 只支持图片型：文字排版型 EPUB 没有可显示页面，会提示「没有可显示的页面」。
- RAR / 7Z 为顺序解压：封面必须是包内页面，页面尺寸在首次解码时才记录。
- RAR / 7Z 不支持带密码的压缩包；7Z 字典超过 64MB 或使用 PPMd 等压缩方式时会明确提示不支持。
- RAR5 由 junrar 支持，但本轮只用单元测试构造的 RAR4 样本验证，未用真实 RAR5 样本实测。
- 在线图源只做正则抽取 HTML / JSON 文本：不执行 JavaScript、不支持登录、验证码、Cookie 交互与加密接口；登录后可用的站点无法直接使用。
- 应用不内置任何图源，规则需自行编写或导入；示例模板仅演示格式，不可直接用于真实站点。
- 整章离线需整章下载完成才能在离线时阅读；未下载的章节依赖联网。
- 不做云同步与账号。
- 导入是「复制」而不是引用：大目录会占用应用存储空间，原始文件改动不会同步到应用内。
- 双页拼合按相邻页配对，除宽图外不识别其它跨页标记。
- 卷轴模式的阅读进度按首个可见页记录。
- 没有横屏 / 平板专用布局。
- 0.0.4 的界面视觉改版、沉浸式全屏与各底部面板 / 抽屉动效仅通过编译、单测与 ktlint 验证，未在真机或模拟器上实测，验收步骤见 `docs/design.md` 第 5 节与 `TODO.md`。

## 许可证

本项目基于 Apache License 2.0 发布，Copyright 2026 H1S97X。

第三方依赖均为宽松许可，未引入 GPL / AGPL 代码：

- junrar 8.1.2 — UnRar License（只用于解压 RAR，不提供压缩 / 归档功能）
- Apache Commons Compress 1.28.0 — Apache-2.0（7Z 读取）
- XZ for Java 1.13 — 0BSD（7Z 的 LZMA / LZMA2 解压）
- slf4j-nop 2.0.17 — MIT（屏蔽第三方库日志输出）
- kotlinx-serialization-json 1.13.0 — Apache-2.0（图源规则与离线清单的 JSON 读写）
- OkHttp 4.12.0 — Apache-2.0（HTTP 抓取，含 Okio Apache-2.0）

## 致谢

界面风格沿用 ZenKit Design System，视觉规范见 `docs/design.md`；使用了 Kotlin、Jetpack Compose、AndroidX、Room 等开源项目。界面布局与交互思路参考了开源漫画阅读器 PicaComic（MIT）与 Venera（GPL-3.0）的公开设计，仅借鉴布局与交互思路，未复制其代码，也未使用其素材与名称；在线图源规则为自研格式，未照搬其它项目的扩展格式。
