# 漫藏 · Mancang

私人离线漫画书架 App（Android 原生）。导入本机图片，按 **漫画 → 章节 → 图片** 三级整理，自由拖动排序、条漫沉浸式阅读、整库备份恢复。

- **完全离线**：Manifest 不申请 `INTERNET` 权限，没有账号、没有服务器，所有数据只保存在本机应用存储。
- **技术栈**：Kotlin + Jetpack Compose (Material 3) + Room + Coil + Reorderable + kotlinx.serialization。
- **系统要求**：Android 8.0+（minSdk 26，targetSdk 34）。

## 下载安装

| 文件 | 说明 |
|---|---|
| [`release/mancang-v1.0.0.apk`](release/mancang-v1.0.0.apk) | 已用发布密钥签名的正式安装包（约 1.94 MB，2,032,450 字节） |

- 包名 `com.mancang.shelf`，版本 1.0.0，SHA-256 见 [`release/SHA256SUMS.txt`](release/SHA256SUMS.txt)（`165239255a3fd78704c868ecb8b2503986601d07061c9055ba6abfa4c6517e5a`）。
- 把 APK 传到手机，允许「安装未知来源应用」后安装即可；首次启动书架为空，点右下角「新建」创建第一本漫画。

![应用图标](docs/icon.png)

## 功能

### 1. 首页 · 我的书架
- 「继续阅读」卡片：显示最近阅读的漫画、章节与进度百分比，一点续读。
- 3 列漫画封面网格：**长按拖动**调整漫画顺序（保存到数据库）；点右上角「管理」进入管理模式。
- 搜索（书名 / 简介）、新建漫画（书名、简介、封面可留空）。
- 管理：重命名 / 编辑简介、更换封面、删除漫画（进回收站）。

### 2. 漫画详情 · 章节管理
- 展示封面、书名、共 N 话、更新至第几话、简介与「继续阅读 / 开始阅读」。
- 「＋ 添加话」自动生成中文默认标题（第一话、第二话…），允许重命名。
- 章节行点击：有图片的章节进入阅读页；还没有图片的章节直接进入图片管理。整行点击阅读，左侧 **☰ 长按拖动**调整顺序；支持正序 / 倒序查看（倒序时保留原始阅读顺序，不触发拖动）。
- 每话 ⋮ 菜单：编辑图片与标题（进入图片管理）、重命名、删除（进回收站）。
- 「编辑」菜单：编辑信息、更换封面、导出本漫画（ZIP 备份）、删除漫画。

### 3. 图片管理 · 核心编辑
- 批量导入：系统多选选择器一次选多张图片，按顺序追加；导入时显示进度。
- **长按拖动**调整顺序（靠边自动滚动）；显示序号、封面标记、「新」标记。
- 单击图片：预览 / 在前面插入 / 在后面插入 / 替换（保留位置）/ 设为漫画封面 / 删除。
- 多选批量删除；「文件名排序」按自然顺序（2 排在 10 前面）；「反转顺序」；「预览」按草稿顺序整话条漫预览。
- **保存才生效**：标题、顺序、新增、删除、封面在点「保存」后一次写入；返回时有未保存修改会确认，放弃会清理本次新导入的文件。

### 4. 阅读页 · 沉浸式条漫
- 图片按屏幕宽度自适应、保持原始比例，根据记录的宽高提前占位避免跳动；同一话内连续滚动。
- 点击屏幕显示 / 隐藏操作栏（同时切换系统状态栏）；支持**双指缩放（1–4x）、放大后拖动、双击放大/还原**。
- 顶部显示章节名与页码，底部进度条可拖动快速定位；顶部目录按钮可跳转任意话。
- 滑到话末显示「本话阅读结束 · 上一话 / 目录 / 下一话」，**停留等待手动点击**，不会自动跳转。
- 自动记忆阅读位置（图片 ID + 位置提示）：前面插入图片后仍定位到原来那张；那张被删除则落到相邻图片。

### 5. 回收站 · 备份恢复 · 设置
- **回收站**：删除的漫画 / 章节 / 图片保留 30 天，可逐项恢复或彻底删除，也可一键清空；过期内容启动时自动清理。
- **备份**：把整个书架（原图、封面、章节、顺序、阅读进度）导出为 ZIP；支持从 ZIP 追加恢复到当前书架，校验失败自动回滚。
- **设置**：跟随系统 / 浅色 / 深色主题；存储占用统计（原图、缩略图、封面、可用空间）；清理孤立文件；关于与开源致谢。

## 数据保存

- 数据库：Room（`mancang.db`），四类核心记录 `comics / chapters / pages / progress`，每本漫画、每话、每张图都有独立 ID 与 `sortOrder`，删除为软删除（`deletedAt`）。
- 文件：导入时把原图复制到应用私有目录 `files/library`，同时生成轻量缩略图 `files/thumbs`；封面 `files/covers`。删除相册原图不影响应用内阅读，应用内删除也不影响相册原图。
- 支持的图片：JPG / JPEG / PNG / 静态 WebP。导入前检查剩余空间，失败不会留下半成品。
- 应用存储会随卸载清除，**换机或卸载前请先在「设置 → 备份整个书架」导出 ZIP**。

## 备份格式

```
书架备份.zip
├── manifest.json     清单：app/schema/exportedAt/comics[chapters[pages], progress]
├── files/<fileName>  原图
└── covers/<name>     封面（缩略图不打包，恢复时由原图重建）
```

恢复流程：解压到临时目录 → 校验 `manifest.json`（`app == mancang`、`schema == 1`）→ 检查空间 → 事务写入数据库并复制文件、重建缩略图 → 任一步失败回滚并删除已复制文件。

## 从源码构建

环境：JDK 17、Android SDK（platform 34、build-tools 34.x）。

```bash
# 1) 配置 SDK 路径
echo "sdk.dir=/path/to/AndroidSdk" > local.properties

# 2) 构建 Debug
./gradlew :app:assembleDebug

# 3) 运行 JVM 单元测试
./gradlew :app:testDebugUnitTest

# 4) 构建 Release（正式签名）
#    在项目根目录创建 keystore.properties（已被 .gitignore 忽略）：
#    storeFile=keystore/mancang-release.jks
#    storePassword=******
#    keyAlias=mancang
#    keyPassword=******
./gradlew :app:assembleRelease
```

- 若项目路径包含中文/非 ASCII 字符，`gradle.properties` 已开启 `android.overridePathCheck=true`（AGP 实验选项，仅影响路径校验）。
- 没有 `keystore.properties` 时 Release 会回退到 debug 签名，仅供本地验证，不要用于分发。

## 工程结构

```
app/src/main/java/com/mancang/shelf/
├── AppContainer.kt           全局依赖容器（db / imageStore / repo / backup）
├── MainActivity.kt           入口：enableEdgeToEdge + ManCangRoot
├── data/
│   ├── Entities.kt           漫画、章节、图片、进度实体与展示模型
│   ├── Daos.kt               Room DAO（含回收站、继续阅读查询）
│   ├── AppDatabase.kt        Room 数据库 v1
│   ├── ImageStore.kt         原图/缩略图/封面存储、导入校验、空间检查、孤立文件清理
│   ├── LibraryRepository.kt  全部业务操作：三级管理、进度定位、回收站、清理
│   └── BackupManager.kt      ZIP 导出 / 校验 / 事务恢复与回滚
├── util/
│   ├── NaturalOrder.kt       自然排序（移植自 PComics，MIT）
│   ├── ChapterNaming.kt      中文话数命名与解析
│   ├── ProgressResolver.kt   阅读进度定位规则
│   └── Format.kt             大小/时间/回收站剩余天数格式化
└── ui/
    ├── AppRoot.kt            页面返回栈与主题
    ├── ShelfScreen.kt        书架
    ├── DetailScreen.kt       漫画详情 · 章节管理
    ├── PageEditScreen.kt     图片管理 + 整话预览
    ├── EditorViewModel.kt    图片管理草稿状态机（保存才生效）
    ├── ReaderScreen.kt       阅读页（缩放、进度、目录、话末）
    ├── TrashScreen.kt        回收站
    ├── SettingsScreen.kt     设置 / 备份恢复 / 存储 / 关于
    ├── Common.kt             通用对话框、底部菜单、封面加载
    └── theme/Theme.kt        暖橙色 Material 3 主题（浅色 / 深色）
app/src/test/java/com/mancang/shelf/   JVM 单元测试（20 个用例）
```

## GitHub 开源项目调研与复用

通过 GitHub API 调研了下列项目（星数为调研时数据）：

| 项目 | 星数 | 许可 | 本项目如何使用 |
|---|---|---|---|
| [mihonapp/mihon](https://github.com/mihonapp/mihon) | 26,402 | Apache-2.0 | 参考条漫阅读器架构（按需加载、进度定位、话末停留），**未复制代码** |
| [coil-kt/coil](https://github.com/coil-kt/coil) | 11,979 | Apache-2.0 | **直接引入** `coil-compose:2.7.0`，加载封面、缩略图与阅读页原图 |
| [KotatsuApp/Kotatsu](https://github.com/KotatsuApp/Kotatsu) | 9,012 | GPL-3.0 | 仅作阅读器交互调研（GPL 许可，未使用其代码） |
| [komikku-app/komikku](https://github.com/komikku-app/komikku) | 5,199 | Apache-2.0 | 仅作阅读器交互调研，未使用其代码 |
| [Calvin-LL/Reorderable](https://github.com/Calvin-LL/Reorderable) | 1,396 | Apache-2.0 | **直接引入** `reorderable:2.3.3`，用于书架、章节、图片三处拖动排序 |
| [jnesew/ComicReader (PComics)](https://github.com/jnesew/ComicReader) | 6 | MIT | **移植自然排序算法**为 `util/NaturalOrder.kt`，保留 MIT 版权声明 |
| [135790135790a/manga-shelf](https://github.com/135790135790a/manga-shelf) | 3 | 无许可 | 仅参考产品交互流程，未复制源码 |
| [TimMikeladze/floppy](https://github.com/TimMikeladze/floppy) | 3 | MIT | 仅作未来网页版（PWA）的备选参考 |

其余自研部分：数据模型、图片管理草稿状态机、进度定位、回收站、ZIP 备份恢复、全部界面与主题。

## 测试与验证

| 项目 | 结果 |
|---|---|
| `:app:assembleDebug` | BUILD SUCCESSFUL |
| `:app:testDebugUnitTest`（20 个 JVM 用例：自然排序、中文话数、进度定位、备份清单序列化） | 20 / 20 通过 |
| `:app:assembleRelease`（R8 压缩 + shrinkResources） | BUILD SUCCESSFUL（产物 SHA-256 `165239255a3fd78704c868ecb8b2503986601d07061c9055ba6abfa4c6517e5a`） |
| `apksigner verify` | 通过（APK Signature Scheme v2；证书 `CN=Mancang`，证书 SHA-256 `603992deaa338b9583c5cfcf4481d075206601c264af8203bcd87aadcd6ff90b`） |
| `aapt2 dump badging` | `com.mancang.shelf` v1.0.0，minSdk 26，targetSdk 34，label「漫藏」，无 INTERNET 权限 |

### 真机实测（已执行）

设备：联想平板 TB321FU（`HA2CMD94`），Android 16 / API 36，1600×2560 @400dpi。安装的是本仓库 `release/mancang-v1.0.0.apk`，用 ADB 驱动真实触控逐项操作，并用 uiautomator 与截图核对结果。

| 模块 | 实测通过的项目 |
|---|---|
| 书架 | 首次启动空书架→新建漫画、继续阅读卡片、搜索（无结果提示 / 关键字命中书名、不区分大小写）、管理模式重命名、更换封面（系统图片选择器）、删除漫画进回收站、主题切换（浅色 / 深色 / 跟随系统） |
| 详情 · 章节 | 添加话、章节 ☰ 长按拖动调整顺序、正序 / 倒序切换、⋮ 菜单重命名、删除章节（提示 1 张图片一起进回收站）、章节 0 张时点击直接进图片管理、导出本漫画 ZIP |
| 图片管理 | 多选导入（系统照片选择器）、文件名自然排序（1/2/3/10/20）、长按拖动排序、单击操作菜单（预览 / 前插 / 后插 / 替换 / 设为漫画封面 / 删除）、在前面插入（新图准确落在目标图之前并带「新」标记）、替换图片（保留原位置）、整话预览、批量选择删除、保存生效、返回时未保存确认「放弃」且原数据不变 |
| 阅读页 | 条漫连续滚动、页码、点击显隐操作栏（状态栏 / 导航栏显隐后操作栏位置不再重叠）、双击放大 / 双击还原、放大后拖动平移、进度条拖动定位、顶部目录跳转、话末停留卡片（不自动跳）、下一话 / 上一话 切换、最后一话点下一话提示「已经是最后一话了」、退出重开后的继续阅读进度 |
| 设置 · 备份 · 回收站 | 存储统计（原图 / 缩略图 / 封面 / 可用空间）、清理孤立文件（清理失败草稿残留，释放 132 KB）、整库备份导出（/sdcard/Download/漫藏备份-*.zip，manifest.json + 6 张原图 + 封面）、从备份恢复（提示「恢复完成：1 本漫画 · 2 话 · 6 张图片」）、章节进回收站→恢复→章节回到详情页、漫画彻底删除（确认框 → 文件与统计同步减少）、回收站清空后的空状态 |

真机测试中发现并修复的问题（均已包含在本版 APK 中）：

1. **启动即崩溃** `IllegalStateException: CompositionLocal LocalLifecycleOwner not present`：Compose BOM 2024.06.00 与 lifecycle 2.8.2 的 `LocalLifecycleOwner` 来源不一致，`lifecycle-runtime-ktx / lifecycle-runtime-compose / lifecycle-viewmodel-compose` 统一降到 2.7.0。
2. **图片管理长按被抢走**：`combinedClickable(onLongClick)` 让长按变成进入批量选择而无法拖动排序。`PageTile` 去掉 `onLongClick`，批量选择只通过顶部「批量选择」进入。
3. **详情页进不了已有章节的图片管理**：章节 ⋮ 菜单新增「编辑图片与标题」；0 张图片的章节点击直接进入图片管理。
4. **阅读页隐藏系统栏后操作栏与系统栏重叠**：部分 ROM 不再上报 inset。进入阅读页时用 `WindowInsets.statusBars / navigationBars` 记录上下内边距并固定使用。

测试用图书与临时文件（平板 `/sdcard/Pictures/MancangTest`、`/sdcard/Download` 中两份导出 ZIP、本机 `E:\AndroidBuild\dl`）不属于交付物，可随时删除。

> 已知限制：图片按原图解码显示（未实现分区解码），超大长图在低内存设备上可能被 Coil 降采样加载；从备份恢复为「追加」模式，同一份备份重复恢复会出现同名漫画；「替换 / 插入图片」在未保存就放弃时，本次选中的临时文件由设置页「清理孤立文件」回收；自动滚动播放、图片裁剪拼接、文件夹批量导入、CBZ 导入为后续版本计划。

## 许可

本仓库代码采用 MIT 许可，见 [LICENSE](LICENSE)。直接引入的第三方组件保留各自许可：Coil、Reorderable、Jetpack Compose、Room 为 Apache-2.0；`util/NaturalOrder.kt` 源自 PComics，MIT（文件头保留原始版权声明）。