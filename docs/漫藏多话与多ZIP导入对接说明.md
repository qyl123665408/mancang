# 漫藏多话与多 ZIP 导入对接说明

适用版本为漫藏 Android 3.1.0 及以上（当前 v3.54，versionCode 16，包名 `com.mancang.shelf`）。供提供漫画图片、ZIP 或 CBZ 的软件开发者使用。

**一次只选一本漫画，章节可以多选。** 漫藏应用内支持一批导入多话。给已有漫画追加时，可以一次选择多个 ZIP / CBZ。外部分享和 [漫藏 V1 单话接口](./漫藏V1接口对接说明.md) 每次只接收一话；从 **v3.2.0** 起，其他软件可调用 [批量追加章节接口 V2](./漫藏批量追加章节接口V2对接说明.md)，一次提交 1～200 个 ZIP/CBZ 追加到同一本已有作品（可用 `CHAPTER_NUMBERS` 逐包指定第几话并按原协议顺延，V3 则按包名话号找空位插入、不覆盖不顺延）；**v3.51** 起 V2 / V3 共用统一 `SELECT_BOOK` 规则，并支持在外部预览页「更换目标作品」；**v3.52** 起 V1 新书可带书架封面 + 详情图，另有独立的 [V4 设置封面 / 详情图 / 章节缩略图接口](./漫藏设置封面详情图与章节缩略图接口V4对接说明.md) 给已入库作品补设图片（不删书、不重导章节）。

## 1. 按使用场景选择入口

| 需求 | 发送端提供什么 | 用户在漫藏中怎么操作 | 每次写入的目标 |
|---|---|---|---|
| 新建一本书，导入多话 | 一个按章节分目录的 ZIP / CBZ | 全部漫画 → 新建 / 导入 → 从 ZIP / CBZ 压缩包导入 | 新建一本，或在同名提示中单选一本已有漫画 |
| 应用内给同一本书批量追加多个单话 ZIP / CBZ | 多个单话 ZIP / CBZ（包名带话号） | 目标漫画详情 → 右上角「⋮」→ 批量追加章节 → 从 ZIP / CBZ 追加章节 | 按每个单话包文件名自动填入话号位置（可逐话修改）；目标位置已存在或批内重复阻止导入，**已有章节不顺延、不改号**；未识别位置或分章合集默认追加末尾 |
| 已经有解压好的图片 | 一本书的根文件夹，每话一个子文件夹 | 新建时选「从文件夹导入」，追加时选「从文件夹追加」 | 一本 |
| 其他软件直接唤起漫藏，需接收结果 | **V1**：单个单话包或同一话的多张图片，v3.52 起可加 `COVER_INDEX` / `DETAIL_INDEX` 随新书带封面 + 详情图；**V2**（v3.2.0+）：1～200 个 ZIP/CBZ，可传 `CHAPTER_TITLES` / `CHAPTER_NUMBERS`（顺延），v3.51 支持 `SELECT_BOOK` 与换目标；**V3**（v3.5.0+）：1～200 个 ZIP/CBZ，按包名话号找空位插入、不覆盖不顺延，v3.51 支持 `SELECT_BOOK` 与换目标；**V4**（v3.52+）：给已有作品设置封面 / 详情图 / 章节缩略图，不动正文 | V1 每次确认一话并可新建 / 插入；V2 只操作所选已有作品、可按指定位置顺延；V3 只操作所选已有作品、只填空位；V4 只更新传入的封面 / 详情图 / 缩略图 | 每次独立选书，跨请求不锁定 |

**要求整批只能选一次目标书且需要外部软件回执时**：需要指定位置并顺延已有章节用 [V2 批量追加接口](./漫藏批量追加章节接口V2对接说明.md)，需要按包名话号找空位且不移动已有章节用 [V3 一键定位导入接口](./漫藏一键定位导入接口V3对接说明.md)；v3.51 起两者都支持 `SELECT_BOOK=true` 与预览页更换目标作品。章节导入完成后如需替换封面 / 详情图 / 章节缩略图，用 [V4 接口](./漫藏设置封面详情图与章节缩略图接口V4对接说明.md)。仍使用应用内前三种批量入口时，发送端先将文件保存到用户能找到的位置，再引导用户进入漫藏选择文件；文件导出成功只表示文件已保存，发送端收不到这次批量导入的成功回执。

## 2. 漫画单选，章节多选

例如用户要把《星空之下》的第 3、4、6 话导入漫藏，发送端的选择页可以这样设计。

```text
选择漫画（单选）
  ● 星空之下        ○ 夏日回忆

选择章节（可多选）
  ☑ 第03话 初雪     ☑ 第04话 重逢
  ☐ 第05话 来信     ☑ 第06话 约定

本次导出《星空之下》 · 共 3 话
                  [导出到一个 ZIP]
```

**发送端应执行以下规则。**

1. 漫画列表用单选按钮或单选下拉框，不提供漫画全选。未选漫画或未勾选任何章节时，禁用导出。
2. 章节列表只显示当前漫画的章节。「全选」只作用于当前漫画。换书时清空之前勾选的章节和待导出的 ZIP，重新加载章节列表。
3. 用来源软件自己的作品 ID 核对每一话的归属。同名作品也要分开。发现跨书混选时，停止整批导出并提示「一次只能导入同一本漫画，请重新选择章节」。没有归属信息的散包，先让用户核对并确认归属。
4. 确认页显示唯一的目标书名、选中话数和章节清单。开始导出后固定本批选择，不允许逐话改选目标书。要处理第二本书，另开一批。

**漫藏侧的限制**

从详情页发起追加后，预览顶部显示「追加章节到《书名》」。所有勾选章节共用这一个目标。选错书时取消预览，打开正确的漫画后重新选择。新建时若出现同名或相近作品，只能选一个候选作品追加，或另建一本新作品。

漫藏无法仅凭 ZIP 文件名判断原作归属。手动混选了两本书的 ZIP，仍可能一起追加到当前漫画。因此，发送端需要校验来源，用户需要在预览中核对目标。来源作品 ID 仅供发送端校验，不作为漫藏内部漫画 ID 传递。

## 3. 已有漫画，多个 ZIP 一次追加

假设《星空之下》已有第 1、2 话，来源软件已生成以下文件。每个包直接存放一话的图片。

```text
第03话 初雪.zip
├── 001.jpg
└── 002.jpg

第04话 重逢.zip
├── 001.png
└── 002.png
```

1. 来源软件把同一本漫画的单话包保存到同一个可见目录。建议每本书使用独立目录，保留原始章节编号。
2. 在漫藏「我的」切到作者模式，进入「全部漫画」，点《星空之下》的封面。
3. 点详情页右上角「⋮」→「批量追加章节（从文件夹 / ZIP / CBZ）」→「从 ZIP / CBZ 追加章节（可多选，每个单话包以包名为话名）」。
4. 在系统文件选择器中长按或勾选这两个 ZIP，确认选择。漫藏会按每个只解析出一话的 ZIP 文件名识别话号并自动填入位置（如「第03话」「Chapter 3」；纯数字文件名会标为推断），预览中核对书名、话名、位置、页数及重复提示；可逐话「改位置」或改回末尾追加，未指定位置的章节仍可用 ↑ / ↓ 调整顺序。
5. 确认两话都已勾选后点「开始导入」。若图片均有效且位置不冲突，结果应为《星空之下》按目录顺序新增 2 话、4 张图，其他漫画不变。

单话包只含根目录正文图片时，默认以去掉扩展名的包名作为话名。一个包内若有多个章节目录，会拆成多话。跨包按文件选择器返回的顺序合并，请以预览为准。包内图片按自然顺序排列，例如 `1.jpg`、`2.jpg`、`10.jpg`。

「＋ 添加话」和「从 ZIP 导入本章」只处理单话。批量追加中，单话 ZIP 会按包名话号自动定位；无法识别、包含多话或目标书没有可识别序号时，按未定位顺序追加到末尾。**位置已存在或同批重复时只会阻止该项，不会自动顺延或改写已有章节号**；修改目标话号即可解决。若按包名无法定位但想精确插入，仍可在预览中逐话设置位置；外部 V2 的 `CHAPTER_NUMBERS` 仍沿用原协议顺延已有章节号。

## 4. 新建漫画，一个 ZIP 导入多话

新建入口一次只能选择一个压缩包。建议发送端把一本书的全部选中章节写进一个 ZIP，每话一个目录，目录名就是话名。

```text
星空之下.zip
├── 第01话 初遇/
│   ├── 001.jpg
│   └── 002.jpg
└── 第02话 雨后/
    ├── 001.png
    └── 002.png
```

在作者模式进入「全部漫画 → 新建 / 导入 → 从 ZIP / CBZ 压缩包导入」，选择 `星空之下.zip`。核对书名与两话预览，解决同名提示后开始导入。若只拿到多个单话包，可以先用「新建漫画」填写书名并保存目标书，再按第 3 节一次追加。

- 合集内直接放章节目录和图片。已有单话 ZIP 时，可保留原包走第 3 节。制作合集时应读取每包的正文图片，按话分别写入目录。不要把多个 ZIP 原样塞进另一个 ZIP。
- 全部图片平铺在 ZIP 根目录会归为一话。根目录同时有章节目录和普通散图时，散图会单列为「根目录散图（待确认）」，默认不勾选。
- 使用文件夹导入时，选择包含各话图片子目录的作品根目录。仅存放多个 ZIP 的文件夹应走第 3 节的文件多选入口。
- 用 JPG / JPEG、PNG 或静态 WebP。单包最多 20,000 个非目录文件，单个包内文件最大 512 MiB。避免加密、分卷、嵌套压缩、重复路径、绝对路径及 `..` 路径。
- 检查预览中的有效图片数，空话或坏图可能被跳过。多包中出现损坏、嵌套等致命错误时，先处理提示指出的文件，再重新选择。
- 批内及目标书已有的可识别章节序号不能重复。已有「第03话 初雪」时，改成「第03话 新标题」仍会重号。内容重复的章节默认跳过，同名不同内容时请改名或取消勾选。

## 5. 发送端 Kotlin 示例

以下函数把一本书的多话图片写进一个 ZIP，适合第 4 节的新建，也可用于第 3 节的追加。它会在写入前检查作品 ID、重复序号、空章节和文件。示例只处理本地 `File`，使用正整数话号生成目录名，允许跳号。调用方应提前检查图片可解码、WebP 为静态图，并按阅读顺序传入页面。

Android 发送端可用 [CreateDocument("application/zip")](https://developer.android.com/reference/androidx/activity/result/contract/ActivityResultContracts.CreateDocument) 让用户选择保存位置，建议文件名为 `星空之下.zip`。用户取消时停止。拿到 Uri 后，在后台打开输出流并调用下方函数。文件保存流程可参考 [Android 共享存储指南](https://developer.android.com/training/data-storage/shared/documents-files)，压缩条目写法可参考 [ZipOutputStream](https://developer.android.com/reference/java/util/zip/ZipOutputStream)。

```kotlin
import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class SourceChapter(
    val sourceBookId: String,
    val number: Int,
    val pages: List<File> // 已按阅读顺序排列
)

// 在后台线程调用。导出成功时会随 ZIP 一起关闭 output，调用方也应使用 use 保证失败时关闭。
fun writeOneBookZip(bookId: String, chapters: List<SourceChapter>, output: OutputStream) {
    require(bookId.isNotBlank() && chapters.isNotEmpty()) { "请选择一本漫画和至少一话" }
    require(chapters.all { it.sourceBookId == bookId }) { "一次只能导入同一本漫画" }
    require(chapters.map { it.number }.distinct().size == chapters.size) { "章节序号重复" }
    require(chapters.sumOf { it.pages.size.toLong() } <= 20_000L) { "请分批导出" }
    val formats = setOf("jpg", "jpeg", "png", "webp")
    for (ch in chapters) {
        require(ch.number > 0 && ch.pages.isNotEmpty()) { "请检查章节序号和页数" }
        require(ch.pages.all {
            it.isFile && it.canRead() && it.length() in 1L..(512L * 1024 * 1024) &&
                it.extension.lowercase() in formats
        }) { "存在不可读或不支持的图片" }
    }
    ZipOutputStream(output).use { zip ->
        for (ch in chapters.sortedBy { it.number }) {
            val dir = "第" + ch.number.toString().padStart(2, '0') + "话"
            ch.pages.forEachIndexed { i, file ->
                val page = (i + 1).toString().padStart(3, '0')
                zip.putNextEntry(ZipEntry("$dir/$page.${file.extension.lowercase()}"))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }
}
```

例如在后台拿到用户选定的 `uri` 后，可这样调用。`selectedBookId` 是来源软件中唯一选中的漫画 ID，`checkedChapters` 是此次勾选的章节快照。

```kotlin
val output = requireNotNull(contentResolver.openOutputStream(uri))
output.use { writeOneBookZip(selectedBookId, checkedChapters, it) }
```

导出失败时提示原因并保留来源文件，不引导导入残缺的 ZIP。成功时提示「已保存《星空之下》共 2 话，请在漫藏中选择此 ZIP 导入」。实际话数、页数以漫藏导入结果为准。

## 6. 直接唤起漫藏的限制（v3.52 现状）

漫藏当前（v3.52 / versionCode 14）向外部软件提供四套显式 Intent 接口，均需用户在漫藏内确认后才会写入：

- **V1 单章接口** `com.mancang.shelf.action.IMPORT_CHAPTER_V1`（组件 `com.mancang.shelf.ExternalImportActivity`）：每次一话（多张有序图片或单个单话 ZIP/CBZ），可新建作品或给已有作品插入一话；回执 `STATUS / IMAGE_COUNT / REQUEST_ID`。v3.52 新增可选 `COVER_INDEX` / `DETAIL_INDEX`（仅新建作品时把对应项保存为书架封面 / 详情图）。系统分享、用漫藏打开方式和 V1 仍按单话处理。详见 [漫藏 V1 接口对接说明](./漫藏V1接口对接说明.md)。
- **V2 批量追加接口** `com.mancang.shelf.action.APPEND_CHAPTERS_V2`（组件 `com.mancang.shelf.ExternalBatchAppendActivity`）：一次 1～200 个 ZIP/CBZ，只操作已有作品、不新建。目标可传 `BOOK_TITLE` 或 `SELECT_BOOK=true`（v3.51 统一规则；未传标志且书名为空也进入选择页）；可用 `CHAPTER_TITLES` 覆盖话名，用 `CHAPTER_NUMBERS` 逐包指定插入第几话（**按原协议顺延已有带编号章节**，`0` 或未传追加末尾）；v3.51 预览页可「更换目标作品」并按原请求重算；通过 Activity Result 回传 `STATUS / CHAPTER_COUNT / IMAGE_COUNT / SKIPPED_CHAPTERS / MESSAGE / REQUEST_ID`。详见 [漫藏批量追加章节接口 V2 对接说明](./漫藏批量追加章节接口V2对接说明.md)。
- **V3 一键定位导入接口** `com.mancang.shelf.action.ONE_CLICK_IMPORT_V3`（组件 `com.mancang.shelf.ExternalOneClickImportActivity`）：一次 1～200 个 ZIP/CBZ，只操作已有作品、不新建、不接收话名/位置覆盖；按每个压缩包文件名里的话号在空位插入，已有章节不移动、不改名、不顺延，冲突 / 多话包 / 无法定位项不写入。目标可传 `BOOK_TITLE` 或 `SELECT_BOOK=true`（v3.51），预览页可更换目标作品；回执字段与 V2 相同。详见 [漫藏一键定位导入接口 V3 对接说明](./漫藏一键定位导入接口V3对接说明.md)。
- **V4 设置封面 / 详情图 / 章节缩略图接口**（v3.52 新增，v3.54 新增 `CROP_MODE`）`com.mancang.shelf.action.SET_BOOK_ART_V4`（组件 `com.mancang.shelf.ExternalBookArtActivity`）：只操作已有作品，不新建、不删除、不重导章节、不改正文与顺序。ClipData 顺序 `[可选封面][可选详情图][章节缩略图]`，`HAS_COVER` / `HAS_DETAIL` 标记前两项，`BOOK_TITLE` 或 `SELECT_BOOK=true` 选书，`CHAPTER_NUMBERS` 可显式指定每张缩略图的话号，不传则按文件名自动匹配；v3.54 起 `CROP_MODE=ORIGINAL`（默认，原图比例不裁不放大）或 `COVER`（3:4 居中裁剪 480×640），封面 / 详情图始终按原图比例保存（上限 1200 / 2000）；回执 `STATUS / COVER_UPDATED / DETAIL_UPDATED / CHAPTER_COVER_COUNT / REQUEST_ID / MESSAGE`。与 V1~V3 共用外部导入互斥锁。详见 [漫藏设置封面详情图与章节缩略图接口 V4 对接说明](./漫藏设置封面详情图与章节缩略图接口V4对接说明.md)。

| 外部发送内容 | 普通分享 / 打开方式 / V1 的行为 | V2（v3.2.0+，v3.51 统一选书与换目标） | V3（v3.5.0+，v3.51 统一选书与换目标） |
|---|---|---|---|
| 多张有序图片 | 合为同一话，不按文件名拆话 | 不适用（只接收 ZIP/CBZ，不接收散图） | 不适用（只接收 ZIP/CBZ） |
| 一个单话 ZIP / CBZ | 通过格式校验后进入单话确认流程 | 作为一话追加到已有作品，可用 `CHAPTER_TITLES` 覆盖话名、`CHAPTER_NUMBERS` 指定位置并顺延 | 按包名话号找空位插入，不改话名、不移动已有章节 |
| 两个 ZIP，或 ZIP 与散图混发 | 预检拒绝 | 两个 ZIP 可一起提交（每个一话，除非包内多话）；不接受散图混发 | 两个 ZIP 可一起提交；无法定位或有冲突的项不写入，由用户在预览中移除 |
| 一个包含多个章节图片目录的 ZIP | 预检拒绝，需改从漫藏应用内导入 | 可追加，按包内目录拆成多话并保留包内章节名（`CHAPTER_TITLES` 对该包不生效并提示） | 多话合集无法按包名定位，不写入并提示 |

普通分享 / V1 在上述预检拒绝时返回 `invalid_input`，`IMAGE_COUNT` 为 0；V2 / V3 的批量回执与错误页回传机制见各自文档第 4 节。普通分享没有可靠的业务回执。即使系统分享面板列出漫藏，也不代表可以接收多包。

**需要逐话回执时**，可参考 [V1 对接说明](./漫藏V1接口对接说明.md) 和 [V1 发送端示例代码](./漫藏V1发送端示例.zip)；一次追加多包到同一本已有作品时，需要指定位置并顺延用 [V2 批量追加接口](./漫藏批量追加章节接口V2对接说明.md)，按包名话号找空位且不动已有章节用 [V3 一键定位导入接口](./漫藏一键定位导入接口V3对接说明.md)。使用 V1 时每次只发一个单话包，每话使用独立的 `REQUEST_ID`。收到匹配的 `RESULT_OK`、`STATUS=imported` 且 `IMAGE_COUNT>0` 后，再由用户继续下一话。取消、重复、失败或回执不明时暂停，不并发发送，不自动重发。

`BOOK_TITLE` 只能预填书名或搜索词，回执也不包含目标书 ID；v3.51 的 `SELECT_BOOK=true` 可让用户直接在漫藏已有作品列表中点选，预览页还可更换目标作品。逐话调用 V1 需要用户多次确认，无法保证每次写入同一本漫画。**要求严格单选目标书且需要回执时请使用 V2 或 V3；旧版本或只能使用应用内批量导入时，不要用连续调用 V1 代替。**

## 7. 联调验收

| 操作 | 预期结果 |
|---|---|
| 选 A 书的两话，再切到 B 书 | A 书勾选清空，漫画只选中 B，未重新勾选前不能导出 |
| 选中 A，强行传入 A、B 各一话，即使两书同名 | 发送端在写入前拒绝整批，提示只能选择同一本漫画 |
| 新建时选择单个分章 ZIP | 书库中无同名作品时仅新建一本，预览和导入结果均为两话 |
| 在 A 书详情选择两个有效的单话 ZIP | 一个预览、一个目标，确认后只给 A 追加两话，B 不变 |
| 应用内批量追加两个同名话号的单话 ZIP（如两个 `第02话`） | 预览提示重复话号/位置冲突并阻止导入，已有章节不改号、不顺延 |
| 外部 V2/V3 传 `SELECT_BOOK=true` 且同时传非空 `BOOK_TITLE` | 立即返回 `invalid_input`，不弹确认页、不写库；正确用法是只传 `SELECT_BOOK=true` 进入已有作品选择页 |
| 外部 V2/V3 预览页点「更换目标作品」并选新目标 | 取消确认保留原预览；确认后按原请求重新扫描和查重；不写库、不提前回传，返回原预览保留未提交调整 |
| 外部 V4 给已有作品设置封面 / 详情图 / 缩略图 | 预览显示目标、封面 / 详情图与逐张缩略图匹配结果；未匹配 / 冲突 / 坏图禁用保存；确认后回执 `updated` + 各 `*_UPDATED` / `CHAPTER_COVER_COUNT`，未传入项保持原样，不删书、不重导 |
| 调整话序，取消勾选一话，或取消整个预览 | 只导入剩余勾选章节并保持预览顺序，取消预览不写入 |
| 用 V1 发送两个 ZIP 或分章合集 | 在预检阶段拒绝，不写入章节，提示改用应用内批量入口 |

核对依据为 v3.52 的 `AppRoot.kt`、`ImportViewModel.kt`、`ImportPreviewScreen.kt`、`ComicImporter.kt`、`ExternalImporter.kt`、`ExternalBatchAppendContract.kt`、`ExternalOneClickImportContract.kt`、`ExternalBookArtContract.kt`、`ExternalBookArtScanner.kt`、`ExternalBookArtMatcher.kt`、`ExternalTargetSelection.kt`、`BatchPlacement.kt`、`BatchArchiveAutoPlacement.kt`、`ChapterArchiveName.kt`、`VacantChapterPlacement.kt` 与 `ChapterNumbering.kt`。应用内多话/多 ZIP 的界面验收与外部 V2/V3/V4 真机记录分别见 [《代码说明与功能文档》](../代码说明与功能文档.md) 第 19、20 章、[《漫藏批量追加章节接口 V2 对接说明》](./漫藏批量追加章节接口V2对接说明.md) 第 8 节、[《漫藏一键定位导入接口 V3 对接说明》](./漫藏一键定位导入接口V3对接说明.md) 第 6 节和 [《漫藏设置封面详情图与章节缩略图接口 V4 对接说明》](./漫藏设置封面详情图与章节缩略图接口V4对接说明.md) 第 11 节。
