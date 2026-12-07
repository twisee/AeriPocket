package com.controleco.app.ui.transactions

import com.controleco.app.data.db.TransactionRow
import com.controleco.app.data.db.TxType
import com.controleco.app.util.Money
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs

/**
 * 账单列表的筛选与搜索纯逻辑（不依赖 Compose，便于单测）。
 *
 * 两个入口共用同一套判定：
 * - 账单页工具条：类型（全部/支出/收入）+ 分类多选，两者 AND；
 * - 搜索页：商户关键字、金额、日期、收支类型、分类同时生效。
 */

/** 收支类型筛选：三段式（全部 / 支出 / 收入），账单页与搜索页共用 */
internal enum class TxFilter(val label: String) {
    ALL("全部"),
    EXPENSE("支出"),
    INCOME("收入"),
}

/** 金额条件的形式：精确一笔 / 区间 */
internal enum class AmountMode(val label: String) {
    EXACT("精确"),
    RANGE("范围"),
}

/**
 * 金额条件。两种模式互斥：
 * - [AmountMode.EXACT] 只比 [exactCents]；
 * - [AmountMode.RANGE] 比 [minCents] ~ [maxCents]，两端都可留空（只填一端 = ≥ / ≤）。
 *
 * 解析失败或留空的输入一律当「该端不限制」，不报错、不影响其它条件。
 */
internal data class AmountQuery(
    val mode: AmountMode = AmountMode.EXACT,
    val exactCents: Long? = null,
    val minCents: Long? = null,
    val maxCents: Long? = null,
) {
    /** 是否填了任何金额条件 */
    val isActive: Boolean
        get() = when (mode) {
            AmountMode.EXACT -> exactCents != null
            AmountMode.RANGE -> minCents != null || maxCents != null
        }
}

/**
 * 输入框文本 → 金额条件。金额统一取绝对值：列表里支出显示成 `-12.50`，
 * 用户照着输入 `-12.5` 也应该能搜到那笔 12.50 的支出。
 */
internal fun amountQueryOf(mode: AmountMode, exactText: String, minText: String, maxText: String): AmountQuery =
    when (mode) {
        AmountMode.EXACT -> AmountQuery(mode = mode, exactCents = parseSearchAmount(exactText))
        AmountMode.RANGE -> AmountQuery(
            mode = mode,
            minCents = parseSearchAmount(minText),
            maxCents = parseSearchAmount(maxText),
        )
    }

private fun parseSearchAmount(text: String): Long? =
    runCatching { Money.parseCents(text) }.getOrNull()?.takeUnless { it == Long.MIN_VALUE }?.let(::abs)

/** 商户匹配：忽略大小写与所有空白后做子串匹配（「瑞幸 咖啡」能命中「瑞幸咖啡」） */
internal fun merchantMatches(counterparty: String, keyword: String): Boolean {
    val key = normalizeMerchant(keyword)
    if (key.isEmpty()) return true
    return normalizeMerchant(counterparty).contains(key)
}

private fun normalizeMerchant(text: String): String =
    text.filterNot { it.isWhitespace() }.lowercase(Locale.ROOT)

/** 金额匹配；条件为空 = 全部命中 */
internal fun amountMatches(amountCents: Long, query: AmountQuery): Boolean {
    if (!query.isActive) return true
    val amount = abs(amountCents)
    return when (query.mode) {
        AmountMode.EXACT -> amount == query.exactCents
        AmountMode.RANGE -> {
            val min = query.minCents
            val max = query.maxCents
            // 上下限填反了按「两者之间」理解，不让用户对着空列表猜哪里错了
            if (min != null && max != null && min > max) {
                amount >= max && amount <= min
            } else {
                (min == null || amount >= min) && (max == null || amount <= max)
            }
        }
    }
}

/** 类型筛选 */
internal fun applyTypeFilter(rows: List<TransactionRow>, filter: TxFilter): List<TransactionRow> =
    when (filter) {
        TxFilter.ALL -> rows
        TxFilter.EXPENSE -> rows.filter { it.type == TxType.EXPENSE }
        TxFilter.INCOME -> rows.filter { it.type == TxType.INCOME }
    }

/** 分类筛选：空集合 = 不筛 */
internal fun applyCategoryFilter(rows: List<TransactionRow>, categoryIds: Set<Long>): List<TransactionRow> =
    if (categoryIds.isEmpty()) rows else rows.filter { it.categoryId in categoryIds }

/** 账单页筛选：类型 + 分类（AND） */
internal fun applyBillFilters(
    rows: List<TransactionRow>,
    filter: TxFilter,
    categoryIds: Set<Long>,
    refundCategoryIds: Set<Long> = emptySet(),
): List<TransactionRow> {
    val refundSelected = categoryIds.any { it in refundCategoryIds }
    if (!refundSelected) return applyCategoryFilter(applyTypeFilter(rows, filter), categoryIds)
    val ordinary = categoryIds - refundCategoryIds
    return rows.filter { row ->
        (row.refundedCents > 0 && row.type == TxType.EXPENSE) ||
            (row.categoryId in ordinary && (filter == TxFilter.ALL ||
                (filter == TxFilter.EXPENSE && row.type == TxType.EXPENSE) ||
                (filter == TxFilter.INCOME && row.type == TxType.INCOME)))
    }
}

/**
 * 搜索页条件。日期使用本地日历，开始日和结束日均包含在范围内。
 */
internal data class BillSearchQuery(
    val keyword: String = "",
    val amount: AmountQuery = AmountQuery(),
    val type: TxFilter = TxFilter.ALL,
    val categoryIds: Set<Long> = emptySet(),
    val fromDate: LocalDate? = null,
    val throughDate: LocalDate? = null,
) {
    val isActive: Boolean
        get() = keyword.isNotBlank() || amount.isActive || type != TxFilter.ALL || categoryIds.isNotEmpty() ||
            fromDate != null || throughDate != null
}

/** 搜索保留 DAO 的时间倒序。 */
internal fun searchBills(
    rows: List<TransactionRow>,
    query: BillSearchQuery,
    refundCategoryIds: Set<Long> = emptySet(),
    zone: ZoneId = ZoneId.systemDefault(),
): List<TransactionRow> {
    if (!query.isActive) return emptyList()
    val start = query.fromDate?.atStartOfDay(zone)?.toInstant()?.toEpochMilli()
    val end = query.throughDate?.plusDays(1)?.atStartOfDay(zone)?.toInstant()?.toEpochMilli()
    return applyBillFilters(rows, query.type, query.categoryIds, refundCategoryIds)
        .filter {
            (start == null || it.timestamp >= start) && (end == null || it.timestamp < end) &&
                merchantMatches(it.counterparty, query.keyword) && amountMatches(it.amountCents, query.amount)
        }
}

internal data class BillTotals(val expenseCents: Long?, val incomeCents: Long?)

internal fun billTotals(rows: List<TransactionRow>): BillTotals {
    val (expenses, incomes) = rows.partition { it.type == TxType.EXPENSE }
    return BillTotals(
        expenses.takeIf { it.isNotEmpty() }?.sumOf { (it.amountCents - it.refundedCents).coerceAtLeast(0) },
        incomes.takeIf { it.isNotEmpty() }?.sumOf { it.amountCents },
    )
}

/**
 * 搜索条件的稳定键：只有它真的变了才回顶并重置分页。
 *
 * 与账单页 [shouldResetBillList] 配合使用——搜索页的 `LaunchedEffect(键)` 在
 * 「从编辑页返回」时也会重跑，无条件回顶会把恢复好的滚动位置抹掉（见 BillListMemory.kt）。
 * 排序也在键里：换了顺序，旧的滚动位置就没有意义了。
 */
internal fun billSearchKey(query: BillSearchQuery, sort: BillSort): String = buildString {
    append(query.keyword.trim())
    append('|').append(query.type.name)
    append('|').append(query.amount.mode.name)
    append(':').append(query.amount.exactCents)
    append(':').append(query.amount.minCents)
    append(':').append(query.amount.maxCents)
    append('|').append(query.categoryIds.sorted().joinToString(","))
    append('|').append(query.fromDate).append(':').append(query.throughDate)
    append('|').append(sort.name)
}

// ---------- 排序 ----------

/**
 * 排序方式：时间两个方向 + 金额两个方向。
 *
 * 金额排序**不按天分组**（要的是整个周期的金额排名，分组会把排名切碎），
 * 改为平铺 + 行内补日期（见 [BillSort.groupedByDay] / `BillRow(showDate = true)`）。
 */
internal enum class BillSort(val title: String, val sub: String) {
    TIME_DESC("时间（新→旧）", "按天分组，最近的在前"),
    TIME_ASC("时间（旧→新）", "按天分组，最早的在前"),
    AMOUNT_DESC("金额（大→小）", "不分天，整个周期从大到小"),
    AMOUNT_ASC("金额（小→大）", "不分天，整个周期从小到大"),
}

/** 时间排序保留「按天分组 + 日期头」；金额排序平铺 */
internal val BillSort.groupedByDay: Boolean
    get() = this == BillSort.TIME_DESC || this == BillSort.TIME_ASC

/**
 * 排序。[TransactionRow.amountCents] 收支都存正数（支出只靠 `type` 区分方向），
 * 所以按金额排就是按「金额大小」排；这里仍取绝对值，避免历史脏数据里出现负数时排到两端。
 * 同金额按时间倒序（稳定、可预期）。
 */
internal fun sortBills(rows: List<TransactionRow>, sort: BillSort): List<TransactionRow> = when (sort) {
    // DAO 的 ORDER BY 就是 timestamp DESC, id DESC，默认排序原样返回、不做无谓重排
    BillSort.TIME_DESC -> rows
    BillSort.TIME_ASC -> rows.sortedWith(compareBy({ it.timestamp }, { it.id }))
    BillSort.AMOUNT_DESC -> rows.sortedWith(
        compareByDescending<TransactionRow> { abs(it.amountCents) }.thenByDescending { it.timestamp },
    )
    BillSort.AMOUNT_ASC -> rows.sortedWith(
        compareBy<TransactionRow> { abs(it.amountCents) }.thenByDescending { it.timestamp },
    )
}

/** 按本地日期分组；`groupBy` 保持入参顺序，所以「先排序再分组」才能决定天与天内行的顺序 */
internal fun groupRowsByDay(
    rows: List<TransactionRow>,
    zone: ZoneId = ZoneId.systemDefault(),
): Map<LocalDate, List<TransactionRow>> =
    rows.groupBy { Instant.ofEpochMilli(it.timestamp).atZone(zone).toLocalDate() }

/**
 * 账单页列表键：类型筛选或排序变了才回顶/重置分页。
 *
 * 分类筛选**刻意不进键**：它只是把列表收窄，用户在 sheet 里点选完回到列表，
 * 位置保持原样比被弹回顶部更自然（见 03-账单.md）。
 */
internal fun billListKey(filter: TxFilter, sort: BillSort): String = "${filter.name}|${sort.name}"

