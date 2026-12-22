# 漫藏（Mancang）

一款**本地优先**的 Android 离线漫画书架与阅读器：把本机图片整理成「漫画 → 章节 → 图片」，在书架里分类阅读，支持阅读位置精确恢复、阅读状态、长图阅读、备份恢复、读者/作者双模式。所有漫画、图片、进度都保存在应用私有目录，不联网也能完整使用；唯一的联网行为是「检查更新」访问 GitHub Releases 公开接口。

> 当前版本 **v2.0.1**（versionCode 3）· 包名 `com.mancang.shelf` · 与原 v1.0.0 使用同一签名证书，可直接覆盖升级，数据自动迁移。

---

## 下载

| 版本 | 文件 | 大小 | SHA-256 |
|---|---|---|---|
| **v2.0.1（最新）** | [`release/mancang-v2.0.1.apk`](release/mancang-v2.0.1.apk) | 2,106,106 字节 | `0505ca44f71f13ffed79b9c92587539cde18c8d8a5ee855febb0e42877a5114c` |
| v2.0.0 | [`release/mancang-v2.0.0.apk`](release/mancang-v2.0.0.apk) | 2,106,030 字节 | `4d836e58227bb288e7261d5bd021b84dd44bc21b42c8dfccbaf08b29f5c9dd19` |
| v1.0.0 | [`release/mancang-v1.0.0.apk`](release/mancang-v1.0.0.apk) | 2,032,450 字节 | `165239255a3fd78704c868ecb8b2503986601d07061c9055ba6abfa4c6517e5a` |

- 校验文件：[`release/SHA256SUMS.txt`](release/SHA256SUMS.txt)（`sha256sum -c SHA256SUMS.txt`）。
- 每个正式版本也会发布在 GitHub Releases 页面（附 APK 与 `SHA256SUMS.txt`）。
- 系统要求：Android 8.0（API 26）及以上；已在 Android 16（API 36）平板联想 TB321FU 上实测。
- 签名证书 SHA-256 指纹：`603992deaa338b9583c5cfcf4481d075206601c264af8203bcd87aadcd6ff90b`（v1、v2 相同）。

---

## v2.0.1 更新内容

- **章节列表缩略图改为取该话「倒数第二张」图片**：详情页章节目录与编辑页「预览详情页（草稿）」里的章节缩略图，由原来固定显示该话第一张图，改为自动取该话**倒数第二张有效图片**并裁切（Crop）成一个竖版小片段显示。
  - 规则：按该话图片顺序（阅读顺序）数，≥2 张取倒数第二张；只有 1 张取这唯一一张；空章节仍显示占位图标与「暂无内容」。
  - 实现：`ChapterDao.observeActiveWithInfo` 的一条 SQL 按 `sortOrder DESC, id DESC LIMIT 1 OFFSET 1` 取倒数第二张（取不到时退回倒序第 1 张）投影为 `thumbPageFile`；`Common.kt` 的 `chapterThumbFile` 优先用导入时生成的 480px 缩略图，缺失时退回原图；`ChapterWithInfo.firstPageFile` 相应更名为 `thumbPageFile`。
  - 不影响漫画书架封面、详情大图与「第一话首图」回退（这些仍按原规则）；无需数据库迁移，覆盖安装后已有章节即按新规则显示。

---

## v2.0.0 更新内容（按 `ProjectPlan/projectplan2.0.txt` 落地）

**界面与导航**
- 底部三栏导航：**全部漫画 / 我的书架 / 我的**；从详情、阅读、设置返回时仍停留在原来的栏。
- 全新「全部漫画」：三列封面网格、书名/简介搜索、作者模式下的「＋ 新建」与长按封面拖动排序。
- 全新「我的书架」：顶部「继续阅读」卡片、三种排序（最近阅读 / 书名 / 作者设定顺序）、「管理」模式移出书架（只取消关联，作品与记录保留）。
- 全新「我的」：读者/作者模式卡片、阅读设置、数据管理、关于与更新、阅读记录列表。

**详情页重构**
- 顶部约 40% 屏高的大图：同一张图「裁切模糊背景 + 完整前景」两层显示并底部渐隐，点击全屏查看；回退顺序 **详情大图 → 书架封面 → 第一话首图 → 占位**。
- 双等宽按钮：「加入书架 / ✓ 已加入书架」（再次点击需确认移出）与「立即阅读 / 继续阅读」（无可读章节置灰）。
- 简介 5 行折叠/展开（保留换行）、最新章节行、带缩略图的章节目录：正倒序、章节名搜索、阅读状态徽标（未读 / 阅读中 / 已读）、定位上次阅读；空章节提示「该话暂无内容」不跳转。
- 作者模式：拖柄 ☰ 拖动章节排序、行尾 ⋮（编辑章节与图片 / 重命名 / 删除）、「＋ 添加话」、顶栏 ⋮（编辑漫画 / 导出这本书 ZIP / 删除漫画进回收站）。

**双封面与作者编辑页**
- 漫画新增「详情大图」字段，与「书架封面」互不影响：编辑页分别预览/更换/移除；不设置详情大图时自动回退到书架封面等。
- 「编辑漫画」页（新建/编辑共用）：封面草稿状态（保留 / 移除 / 已选新图）、名称必填校验、简介、**预览详情页（草稿）**、未保存返回二次确认、保存后详情页自动刷新而书架封面不变。

**读者模式 / 作者模式**
- 默认读者模式：只有搜索、书架、阅读与个人设置，所有编辑入口隐藏。
- 切到作者模式后出现新建、拖动排序、编辑、回收站等入口；切回读者模式时自动退出仅作者可用的页面。
- 权限三层守卫：界面隐藏、导航拦截（`push` 只放行 `authorOnly` 页面）、业务层 `LibraryRepository.requireAuthor()`（含备份导出/恢复）。

**阅读页升级**
- **精确阅读位置恢复**：进度记录到「第几张 + 页内比例」，重进章节回到上次停住的位置（长图分区也能定位）。
- **阅读状态**：打开章节标「阅读中」，读到最后一页或滚到底且最后一页可见时自动标「已读」。
- **长图分区解码**：高度超过宽度 2.5 倍的长图按约 1.5 倍宽高的分段用 `BitmapRegionDecoder` 只解码可见区域，分段之间无缝衔接。
- 按屏幕尺寸加载普通页（不再整张原图解码）；保留 1.0 的双击放大/双指缩放/进度条/目录 Sheet/话末卡片。
- 页与页之间留 4dp 缝隙，露出「阅读背景色」（纯黑背景下不可见；同一张长图的分区之间无缝）。

**我的 · 阅读设置 · 数据管理 · 关于与更新**
- 阅读设置：阅读背景（纯黑 / 深灰 / 暖白）、进入阅读页默认全屏、外观主题（跟随系统 / 浅色 / 深色），即时生效并持久化。
- 数据管理（作者模式，读者模式下显示 🔒 锁定说明）：备份整个书架、从备份恢复、存储统计（原图 / 缩略图 / 封面详情大图 / 合计 / 设备可用空间）、清理孤立文件、回收站（恢复 / 彻底删除 / 清空）。
- 关于与更新：动态读取版本号、自动检查更新开关（默认关，开启后最多每 24 小时检查一次）、立即检查更新（已是最新 / 发现新版本→打开 GitHub 发布页 / 失败原因提示）、隐私说明、开源致谢。
- 更新检查只读访问 `api.github.com/repos/qyl123665408/mancang/releases/latest`；8 秒超时；404 视为「还没有正式版本」；403/429 提示限流；应用内不下载、不安装 APK。

**数据与备份**
- 数据库升级到 version 2，自动迁移 1→2：现有漫画全部加入书架，原有阅读进度映射为「阅读中」；新增 `shelf_members`、`chapter_read_state` 两张表，`comics` 加 `detailCoverFileName`，`progress` 加 `pageOffsetRatio`。
- 备份格式 schema = 2：新增书架/已读状态/详情大图/页内比例等字段；导出前检查每个引用的文件是否存在（缺文件直接失败，不再误报成功）；恢复前先校验 ZIP 内全部清单与引用文件再写入；**兼容导入 v1（schema 1）备份**。

**修复的 v1 遗留缺陷（计划书 P0）**
- 图片管理：替换后的已有图片再被删除时，原图不再被误删，回收站可正常恢复；放弃/退出后仍在跑的异步导入不再改写草稿。
- 恢复备份前先校验，失败不落库；正式发布包禁止回退到调试签名（缺签名直接构建失败）。
- 详情页不再有固定 600ms 等待；单本详情独立查询、章节列表一条 SQL 带出封面与阅读状态；空章节不再错误跳转。
- 设置/关于页版本号动态读取 `BuildConfig.VERSION_NAME`，不再写死。
- 真机测试中额外发现并修复：手动检查更新在主线程发起网络请求会失败（已改到 IO 线程并区分 HTTP 403/429 限流提示）；长图分支下章节「已读」判定、页间背景色不可见、底部栏返回被重置、读者点击数据管理无反应等。

完整变更、代码位置与验证记录见 [`代码说明与功能文档.md`](代码说明与功能文档.md)。

---

## 功能总览（按页面）

| 页面 | 能做什么 |
|---|---|
| 全部漫画 | 浏览所有漫画；搜索书名/简介；作者可新建漫画、长按封面拖动调整原始顺序 |
| 我的书架 | 继续阅读卡片；按最近阅读/书名/作者设定顺序排序；管理模式移出书架 |
| 漫画详情 | 详情大图（点击全屏）、加入/移出书架、立即阅读/继续阅读、简介折叠、最新章节、章节目录（搜索/正倒序/状态/定位上次阅读/拖拽排序/重命名/删除/添加话；章节缩略图自动取该话倒数第二张图的裁剪片段）、导出单本 ZIP、删除漫画 |
| 阅读页 | 竖屏连续滚动阅读、双击放大、双指缩放、进度条、目录跳转、上一话/下一话、精确恢复、长图分区、自动标已读 |
| 编辑漫画（作者） | 设置书架封面与详情大图、名称、简介；保存前可预览详情页草稿 |
| 图片管理（作者） | 批量导入图片、追加/插入/替换/删除/排序（拖动、按文件名自然排序、反转）、设为封面、整话预览；保存前不落库，取消自动清理新导入文件 |
| 我的 | 切换读者/作者模式、进入阅读设置/数据管理/关于与更新、查看阅读记录并继续阅读 |
| 阅读设置 | 阅读背景色、默认全屏、外观主题 |
| 数据管理 | 存储统计、清理孤立文件、备份/恢复、回收站入口（读者模式锁定） |
| 关于与更新 | 版本信息、自动/手动检查更新、发布页链接、隐私说明、开源致谢 |
| 回收站 | 已删除漫画/章节/图片保留 30 天：恢复、彻底删除、清空；启动时自动清理过期项 |

---

## 数据与隐私

- 数据全部在本机应用私有目录：`databases/mancang.db` + `files/library`（原图）、`files/thumbs`（缩略图）、`files/covers`（书架封面 `cover_*` 与详情大图 `detail_*`）。
- 不申请存储权限（图片通过系统文档选择器导入），不参与系统云备份；除「检查更新」外没有任何联网行为，也不会上传任何漫画或阅读数据。
- AndroidManifest 只声明 `INTERNET` 一个权限，用于访问 GitHub Releases 公开接口。

## 备份文件（ZIP）格式

```
manifest.json         schema=2：导出时间、漫画（含 inShelf/detailCoverFileName）、章节（含 readState）、图片、进度（含 chapterIndex/pageIndex/pageOffsetRatio）
files/<文件名>        被引用的原图
covers/<文件名>       书架封面与详情大图
```

- 导出：`BackupManager.export(comicIds: List<Long>?, out)`；`comicIds = null` 表示整个书架，传入 ID 列表表示单本导出。任一引用文件缺失即失败并列出缺失文件名。
- 恢复：`BackupManager.restore(input)` 先把清单与所有引用文件完整校验通过，再在单个事务中写入；文末列出失败原因，不产生半成品数据。恢复进来的漫画默认加入书架。
- v1（schema 1）备份可直接导入：缺少的 `inShelf` 按加入书架处理，`readState` 按未读、`pageOffsetRatio` 按 0、`detailCoverFileName` 为空。

## 从 v1.0.0 升级

直接覆盖安装 `mancang-v2.0.1.apk`（同签名，v1.0.0 / v2.0.0 均可直接覆盖），首次启动（v1 升级时）自动执行 Room 迁移 1→2，原有漫画、章节、图片、书架封面和阅读进度全部保留；原进度会以「阅读中」出现在对应章节上，原漫画自动进入「我的书架」。v2.0.0 → v2.0.1 不涉及数据库迁移。

---

## 技术栈

Kotlin 2.0.21 · Jetpack Compose（BOM 2024.06.00，Material 3）· Navigation 用轻量自研返回栈 · Room 2.6.1（KSP）· Coil 2.7.0 · Reorderable 2.3.3 · kotlinx-serialization-json 1.7.3 · Coroutines 1.8.1 · Lifecycle 2.7.0 · AGP 8.2.2 · Gradle 8.3 · JDK 17 · compileSdk/targetSdk 34 · minSdk 26。

## 工程结构

```
app/src/main/java/com/mancang/shelf/
├─ MainActivity.kt            单 Activity，setContent { ManCangRoot() }
├─ AppContainer.kt            手动依赖容器（db / imageStore / prefs / repo / backup / updateManager）
├─ data/
│  ├─ Entities.kt             Room 实体 + 查询投影（ComicCard、ShelfCard、ContinueInfo、HistoryItem、ChapterWithInfo…）
│  ├─ Daos.kt                 ComicDao / ChapterDao / PageDao / ProgressDao / ReadStateDao
│  ├─ AppDatabase.kt          数据库 version 2 + MIGRATION_1_2
│  ├─ ImageStore.kt           图片导入、缩略图、封面/详情大图保存、存储统计、孤立文件清理
│  ├─ LibraryRepository.kt    全部业务规则（作者守卫、书架、阅读状态、双封面、编辑保存、回收站、进度）
│  ├─ BackupManager.kt        备份导出/恢复（schema 2，兼容 schema 1）
│  ├─ UpdateManager.kt        版本比较、GitHub Releases 检查、UpdateState 状态机
│  └─ UserPreferences.kt      SharedPreferences 封装（主题/模式/阅读背景/全屏/自动更新/上次检查时间）
├─ util/
│  ├─ ReaderLayout.kt         阅读页布局纯函数：长图分区、初始位置、进度换算、读到末尾判定
│  ├─ NaturalOrder.kt / ChapterNaming.kt / ProgressResolver.kt / Format.kt   v1 已有工具
└─ ui/
   ├─ AppRoot.kt              Screen 返回栈、authorOnly 拦截、模式切换弹栈、编辑保存后的页面衔接
   ├─ MainScreen.kt           底部三栏导航
   ├─ AllComicsScreen.kt      全部漫画（搜索 / 拖动排序 / 新建 FAB）
   ├─ MyShelfScreen.kt        我的书架（继续阅读 / 排序 / 管理移出）
   ├─ DetailScreen.kt         详情页（2.0 重构）
   ├─ ReaderScreen.kt         阅读页（精确恢复 / 长图分区 / 阅读状态 / 背景色）
   ├─ ProfileScreen.kt        我的
   ├─ ReadingSettingsScreen.kt / DataManageScreen.kt / AboutUpdateScreen.kt
   ├─ ComicEditorScreen.kt    编辑/新建漫画 + 详情页草稿预览
   ├─ PageEditScreen.kt + EditorViewModel.kt   图片管理与整话预览（v1，含 2.0 一致性修复）
   ├─ TrashScreen.kt          回收站
   ├─ Common.kt / Widgets.kt  公共弹窗、封面回退、chapterThumbFile（章节缩略图）、ContinueCard、detailHeroFileFor、readerBgColor、ProgressBadge
   └─ theme/Theme.kt          Material 3 浅色/深色主题
app/src/test/java/com/mancang/shelf/   34 个 JVM 单元测试（见下）
release/                     APK 与 SHA256SUMS.txt
ProjectPlan/                 计划书（projectplan2.0.txt）
```

## 构建

```powershell
$env:JAVA_HOME = "<JDK 17 路径>"
$env:ANDROID_HOME = "<Android SDK 路径>"   # platform 34 + build-tools 35.0.1
# 单元测试（34 个）
.\gradlew.bat :app:testDebugUnitTest
# 签名 Release APK → app/build/outputs/apk/release/app-release.apk
.\gradlew.bat :app:assembleRelease
```

- 签名密钥只保存在本机：根目录 `keystore.properties` 与 `keystore/mancang-release.jks` 均被 `.gitignore` 忽略，**不在仓库中**；自己构建时请用自己的 keystore 生成 `keystore.properties`（字段 `storeFile / storePassword / keyAlias / keyPassword`，`storeFile` 相对工程根目录）。
- `release` 构建若找不到签名配置会直接失败，不会回退到调试签名。

## 测试与验证

**JVM 单元测试（34 个，全部通过）**：`NaturalOrderTest`(6)、`ChapterNamingTest`(6)、`ProgressResolverTest`(6)、`BackupManifestTest`(3)、`VersionCompareTest`(4)、`ReaderLayoutTest`(9)。

**真机实测**（联想 TB321FU 平板，Android 16 / API 36，1600×2560 @400dpi）：
- v1.0.0 → v2.0.0 覆盖安装（`adb install -r`），数据保留并完成迁移：1 本漫画自动进入书架、旧进度章节显示「阅读中」。
- 逐项验证通过：三栏导航与返回栏位保持、全部漫画/我的书架/排序/管理移出、详情页（模糊大图+渐隐+全屏、双按钮、简介、最新章节、带缩略图目录、搜索/正倒序/定位上次阅读）、阅读页（精确位置恢复像素级一致、读到末尾标已读、暖白背景页间缝隙、4dp 缝隙下长图分区无缝）、阅读设置（暖白+默认全屏）、我的（模式切换、阅读记录）、作者编辑（更换详情大图→预览→保存→详情刷新而书架封面不变）、新建漫画→空章节（提示「该话暂无内容」）、长图分区解码（1000×5000 测试图自上而下连续）、数据管理（存储统计、清理孤立文件、备份导出到下载目录、从备份恢复、回收站恢复/彻底删除/清空）、关于与更新（手动检查更新的失败/限流提示）。
- v2.0.0 → v2.0.1 覆盖安装（`adb install -r`，数据保留），专门验证章节缩略图新规则：新建 4 张带编号与颜色的测试图章节「第四话」（保存顺序为 THUMB 1 / 3 / 4 / 2），缩略图由升级前的 THUMB 1（首张）变为 **THUMB 4（倒数第二张）**；原有「第一话」（5 张，顺序 page1 / page2 / page10 / page20 / page3）缩略图由 PAGE 1 变为 **PAGE 20（第 4 张）**；「第三话」（2 张）显示第 1 张长图、「Prologue」（1 张）显示唯一一张、新建空章节显示占位图标与「暂无内容」；编辑页「预览详情页（草稿）」目录缩略图与详情页一致。
- 未覆盖：检查更新成功路径（已是最新 / 发现新版本）因平板出口 IP 被 GitHub 匿名接口限流（HTTP 403）未能端到端实测（v2.0.0、v2.0.1 复测时均仍处于限流窗口），仅由单测与接口字段保证；其他见文档第 8 章。

## 开源依赖与许可

| 组件 | 用途 | 许可 |
|---|---|---|
| AndroidX / Jetpack Compose / Material 3 / Lifecycle / Room | 界面、数据库 | Apache-2.0 |
| Coil | 图片加载与缓存 | Apache-2.0 |
| Reorderable（sh.calvin.reorderable） | 书架/章节/图片拖动排序 | Apache-2.0 |
| kotlinx.coroutines / kotlinx.serialization | 协程、JSON | Apache-2.0 |
| JUnit 4 | 单元测试 | EPL-1.0 |

本项目采用 MIT 许可，见 [`LICENSE`](LICENSE)。