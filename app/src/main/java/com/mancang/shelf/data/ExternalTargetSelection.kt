package com.mancang.shelf.data

/** 外部批量导入 V2 / V3 共用的目标作品选择方式。 */
enum class ExternalTargetSelectionMode {
    /** 不按书名匹配，直接由用户在漫藏内选择已有作品。 */
    PICK_ONLY,

    /** 保留旧协议：按 BOOK_TITLE 尝试唯一完全同名自动选中，否则进入预填搜索词的选择页。 */
    BY_TITLE,
}

data class ExternalTargetSelectionDecision(
    val mode: ExternalTargetSelectionMode? = null,
    /** 仅在 BY_TITLE 时非空；清洗后的搜索词，最多 200 字符。 */
    val bookTitle: String = "",
    val error: String? = null,
)

/** 当前已确定的外部导入目标（只在漫藏内使用，不会写入回执）。 */
data class ExternalTargetRef(
    val comicId: Long,
    val title: String,
)

/** 预览页更换目标时等待用户确认的一对目标作品。 */
data class ExternalRetargetConfirmation(
    val current: ExternalTargetRef,
    val target: ExternalTargetRef,
)

/**
 * 外部 V2 / V3 共用的 SELECT_BOOK × BOOK_TITLE 判定规则。
 *
 * | SELECT_BOOK | BOOK_TITLE | 结果 |
 * | true        | 空/未传     | PICK_ONLY |
 * | true        | 非空        | 错误 |
 * | false       | 非空        | BY_TITLE |
 * | false       | 空/未传     | 错误 |
 * | 未传        | 非空        | BY_TITLE |
 * | 未传        | 空/未传     | PICK_ONLY（相对旧版放宽） |
 */
object ExternalTargetSelectionRule {
    fun resolve(
        selectBookPresent: Boolean,
        selectBookValue: Any?,
        bookTitleValue: Any?,
    ): ExternalTargetSelectionDecision {
        if (selectBookPresent && selectBookValue !is Boolean) {
            return ExternalTargetSelectionDecision(
                error = "SELECT_BOOK 必须是 Boolean（true 表示由用户在漫藏内选择已有目标作品）",
            )
        }
        if (bookTitleValue != null && bookTitleValue !is String) {
            return ExternalTargetSelectionDecision(error = "BOOK_TITLE 必须是字符串")
        }
        val selectBook = if (selectBookPresent) selectBookValue as Boolean else null
        val title = ExternalImportContract.sanitizeSuggestion(bookTitleValue as? String)
        return when (selectBook) {
            true -> if (title != null) {
                ExternalTargetSelectionDecision(
                    error = "SELECT_BOOK=true 时不能同时提供非空的 BOOK_TITLE；由用户在漫藏内选择已有目标作品",
                )
            } else {
                ExternalTargetSelectionDecision(mode = ExternalTargetSelectionMode.PICK_ONLY)
            }

            false -> if (title == null) {
                ExternalTargetSelectionDecision(
                    error = "SELECT_BOOK=false 时必须提供非空的 BOOK_TITLE 作为目标作品搜索词（只能导入到已有作品）",
                )
            } else {
                ExternalTargetSelectionDecision(
                    mode = ExternalTargetSelectionMode.BY_TITLE,
                    bookTitle = title,
                )
            }

            null -> if (title == null) {
                ExternalTargetSelectionDecision(mode = ExternalTargetSelectionMode.PICK_ONLY)
            } else {
                ExternalTargetSelectionDecision(
                    mode = ExternalTargetSelectionMode.BY_TITLE,
                    bookTitle = title,
                )
            }
        }
    }
}