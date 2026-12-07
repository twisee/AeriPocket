package com.controleco.app.ui.transactions

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import com.controleco.app.ui.eco.LocalAnimationsEnabled
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.controleco.app.data.CardTransform
import com.controleco.app.data.PeriodMode
import com.controleco.app.data.budget.BudgetShare
import com.controleco.app.data.budget.MonthPeriod
import com.controleco.app.data.importCardImage
import com.controleco.app.data.LedgerViewModel
import com.controleco.app.data.db.RefundMark
import com.controleco.app.data.db.TransactionRow
import com.controleco.app.data.db.TxType
import com.controleco.app.ui.common.EcoIcons
import com.controleco.app.ui.common.PeriodPickerSheet
import com.controleco.app.ui.common.PeriodDateDialog
import com.controleco.app.ui.common.dayOfWeekZh
import com.controleco.app.ui.common.periodScopeLabel
import com.controleco.app.ui.eco.EcoCategoryTile
import com.controleco.app.ui.eco.EcoConfirm
import com.controleco.app.ui.eco.EcoFilterStrip
import com.controleco.app.ui.eco.EcoGhostButton
import com.controleco.app.ui.eco.EcoSettingsPill
import com.controleco.app.ui.eco.EcoPane
import com.controleco.app.ui.eco.EcoPillTone
import com.controleco.app.ui.eco.EcoSheet
import com.controleco.app.ui.eco.EcoTextAction
import com.controleco.app.ui.eco.EcoToast
import com.controleco.app.ui.eco.EcoTopBar
import com.controleco.app.ui.eco.EcoTopBarIcon
import com.controleco.app.ui.eco.ecoBottomContentPadding
import com.controleco.app.ui.theme.EcoType
import com.controleco.app.ui.theme.accBook
import com.controleco.app.ui.theme.eco
import com.controleco.app.util.Money
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 范围/多选删除的二次确认（标题 + 说明 + 执行动作） */
private data class DeleteConfirm(val title: String, val body: String, val onConfirm: () -> Unit)

internal const val FIRST_PAGE_ROWS = 30
internal const val PAGE_ROWS = 30
private const val MIN_THUMB_FRACTION = 0.12f
private const val MAX_THUMB_FRACTION = 0.9f

private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm")

/** 账单行文案：标题 + 小行第一行 + 备注行（备注为空时不占位） */
internal data class BillRowText(val title: String, val subLine1: String, val note: String)

/**
 * @param datePrefix 平铺列表（金额排序）时补的日期，如「10月28日」；按天分组时传 null（日期头已经写了）
 */
internal fun billRowText(
    counterparty: String,
    categoryName: String,
    time: String,
    note: String,
    datePrefix: String? = null,
): BillRowText {
    val merchant = counterparty.trim()
    val whenText = if (datePrefix.isNullOrBlank()) time else "$datePrefix $time"
    val platform = listOf("淘宝闪购", "淘宝", "天猫", "京东", "拼多多", "美团", "饿了么", "抖音", "唯品会")
        .firstOrNull { merchant.contains(it) }
    return if (merchant.isNotEmpty()) {
        BillRowText(title = platform ?: merchant, subLine1 = "$whenText  $categoryName",
            note = if (platform != null && merchant != platform) listOf(merchant, note).filter { it.isNotBlank() }.joinToString(" · ") else note)
    } else {
        BillRowText(title = categoryName, subLine1 = whenText, note = note)
    }
}

internal fun pageDays(
    days: List<LocalDate>,
    grouped: Map<LocalDate, List<TransactionRow>>,
    limit: Int,
): Pair<List<LocalDate>, Int> {
    if (days.isEmpty()) return emptyList<LocalDate>() to 0
    val out = ArrayList<LocalDate>(minOf(days.size, 16))
    var rows = 0
    for (d in days) {
        out += d
        rows += grouped[d]?.size ?: 0
        if (rows >= limit) break
    }
    return out to rows
}

internal fun rowsUpToDay(
    days: List<LocalDate>,
    grouped: Map<LocalDate, List<TransactionRow>>,
    day: LocalDate,
): Int {
    var acc = 0
    for (d in days) {
        acc += grouped[d]?.size ?: 0
        if (d == day) return acc
    }
    return acc
}

internal fun headerIndexForDay(
    days: List<LocalDate>,
    grouped: Map<LocalDate, List<TransactionRow>>,
    index: Int,
): Int {
    var acc = 0
    for (i in 0 until index) acc += 1 + (grouped[days[i]]?.size ?: 0).coerceAtLeast(1)
    return acc
}

/**
 * 账单页：结余封面 + 周期工具条 + 筛选 + 日期分组列表。
 * 月/年周期、月首日、退款显示、分页、跳日期、多选批删、封面图裁剪全部沿用 ViewModel 契约。
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun TransactionListScreen(
    vm: LedgerViewModel,
    onEditTransaction: (Long) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSearch: () -> Unit,
    entryToken: Int = 0,
    entryDay: LocalDate? = null,
) {
    val month by vm.month.collectAsStateWithLifecycle()
    val mode by vm.periodMode.collectAsStateWithLifecycle()
    val currentAccountingMonth by vm.currentAccountingMonth.collectAsStateWithLifecycle()
    val monthStartDay by vm.monthStartDay.collectAsStateWithLifecycle()
    var anchorText by rememberSaveable { mutableStateOf(month.toString()) }
    var loadedMonths by rememberSaveable { mutableIntStateOf(1) }
    var automaticMonthChange by remember { mutableStateOf<YearMonth?>(null) }
    var manualMonthLoading by remember { mutableStateOf(false) }
    val anchorMonth = YearMonth.parse(anchorText)
    val windowFlow = remember(anchorMonth, loadedMonths, mode, monthStartDay) { vm.ledgerWindow(anchorMonth, loadedMonths, mode, monthStartDay) }
    val window by windowFlow.collectAsStateWithLifecycle()
    val earliest by vm.earliestLedgerTimestamp.collectAsStateWithLifecycle()

    val categories by vm.categories.collectAsStateWithLifecycle()
    val cardImageUri by vm.cardImageUri.collectAsStateWithLifecycle()
    val cardTransform by vm.cardTransform.collectAsStateWithLifecycle()
    val cardImage by vm.cardImage.collectAsStateWithLifecycle()
    val cardImageColor by vm.cardImageColor.collectAsStateWithLifecycle()
    val cardImageLuminance by vm.cardImageLuminance.collectAsStateWithLifecycle()

    val rowsReady = window?.rows.orEmpty()
    val headerRange = if (mode == PeriodMode.MONTH) MonthPeriod.of(month, monthStartDay).toMillisRange()
        else MonthPeriod.year(month.year, monthStartDay).toMillisRange()
    val headerRows = rowsReady.filter { it.timestamp >= headerRange.first && it.timestamp < headerRange.second }
    val expense = headerRows.filter { it.type == TxType.EXPENSE }.sumOf { (it.amountCents - it.refundedCents).coerceAtLeast(0) }
    val income = headerRows.filter { it.type == TxType.INCOME }.sumOf { it.amountCents }
    val requestedStart = if (mode == PeriodMode.MONTH) MonthPeriod.of(anchorMonth.minusMonths((loadedMonths - 1).toLong()), monthStartDay).toMillisRange().first
        else MonthPeriod.year(anchorMonth.year, monthStartDay).toMillisRange().first
    val requestedEnd = if (mode == PeriodMode.MONTH) MonthPeriod.of(anchorMonth, monthStartDay).toMillisRange().second
        else MonthPeriod.year(anchorMonth.year, monthStartDay).toMillisRange().second
    val loadingOlder = window?.startMillis != requestedStart || window?.endMillis != requestedEnd
    // Keep an explicitly selected empty future month from auto-appending today's rows and switching back.
    val emptyFutureMonth = mode == PeriodMode.MONTH && anchorMonth > currentAccountingMonth && rowsReady.isEmpty()
    val canLoadOlder = mode == PeriodMode.MONTH && !emptyFutureMonth && earliest?.let { it < requestedStart } == true


    // 筛选与分页深度都要跨「进详情页再返回」保留：分页深度若回到首页，
    // rememberLazyListState 恢复出来的 index 会被只排了首页的那点内容夹到页尾。
    var filter by rememberSaveable { mutableStateOf(TxFilter.ALL) }
    // 分类多选筛选（空 = 不筛），与上面的类型筛选是 AND；同样要跨「进详情页再返回」「切 tab」保留
    var categoryIds by rememberSaveable(stateSaver = CategoryIdSetSaver) { mutableStateOf(emptySet<Long>()) }
    // 排序方式；金额排序会取消按天分组（平铺 + 行内补日期）
    var sort by rememberSaveable { mutableStateOf(BillSort.TIME_DESC) }
    var loadedLimit by rememberSaveable { mutableIntStateOf(FIRST_PAGE_ROWS) }
    var jumpTarget by remember { mutableStateOf<LocalDate?>(null) }
    var pendingJump by remember { mutableStateOf<LocalDate?>(null) }
    var focusedDayText by rememberSaveable { mutableStateOf<String?>(null) }
    val focusedDay = focusedDayText?.let(LocalDate::parse)
    var showPicker by remember { mutableStateOf(false) }
    var showFilterSheet by remember { mutableStateOf(false) }
    var showSortSheet by remember { mutableStateOf(false) }
    var showCoverSheet by remember { mutableStateOf(false) }
    var showImageEditor by remember { mutableStateOf(false) }
    var showBatchSheet by remember { mutableStateOf(false) }
    var pendingImage by remember { mutableStateOf<String?>(null) }
    var imageSnapshot by remember { mutableStateOf<CardImageSnapshot?>(null) }
    var selecting by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(emptySet<Long>()) }
    var confirm by remember { mutableStateOf<DeleteConfirm?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val animationsEnabled = LocalAnimationsEnabled.current

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                val saved = withContext(Dispatchers.IO) { importCardImage(context, uri) }
                if (saved != null) {
                    imageSnapshot = CardImageSnapshot(cardImageUri, cardImageColor, cardImageLuminance, cardTransform)
                    pendingImage = saved.path
                    vm.setCardImage(saved.path)
                    vm.setCardImageStats(saved.colorArgb, saved.luminance)
                    vm.setCardTransform(CardTransform.DEFAULT)
                    showCoverSheet = false
                    showImageEditor = true
                } else {
                    EcoToast.show("这张图片读取失败，换一张试试", EcoPillTone.Bad)
                }
            }
        }
    }

    // Only an explicit navigation request resets the list; returning from an edit preserves its position.
    var lastEntryToken by rememberSaveable { mutableIntStateOf(-1) }
    LaunchedEffect(entryToken) {
        if (lastEntryToken == entryToken) return@LaunchedEffect
        lastEntryToken = entryToken
        manualMonthLoading = true
        automaticMonthChange = null
        anchorText = month.toString()
        loadedMonths = 1
        loadedLimit = FIRST_PAGE_ROWS
        filter = TxFilter.ALL
        categoryIds = emptySet()
        sort = BillSort.TIME_DESC
        selecting = false
        selected = emptySet()
        focusedDayText = entryDay?.toString()
        pendingJump = entryDay
        if (entryDay == null) listState.scrollToItem(0)
    }
    // 周期/筛选变了才回顶：LaunchedEffect 每次重新进入组合（从编辑页返回、切 tab 回来）
    // 都会重跑一遍，无条件 scrollToItem(0) 会把刚恢复好的滚动位置抹掉。
    var lastPeriodKey by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(month, mode) {
        val key = billPeriodKey(month, mode)
        if (automaticMonthChange == month && mode == PeriodMode.MONTH) {
            automaticMonthChange = null
            lastPeriodKey = key
            return@LaunchedEffect
        }
        val previous = lastPeriodKey
        lastPeriodKey = key
        if (!shouldResetBillList(previous, key)) return@LaunchedEffect
        manualMonthLoading = true
        anchorText = month.toString()
        loadedMonths = 1
        if (pendingJump == null) focusedDayText = null
        selecting = false
        selected = emptySet()
        loadedLimit = FIRST_PAGE_ROWS
        if (pendingJump == null) listState.scrollToItem(0)
    }
    var lastFilterKey by rememberSaveable { mutableStateOf<String?>(null) }
    // 类型筛选或排序变了才回顶/重置分页（分类筛选刻意不进键，见 BillFilters.billListKey）
    LaunchedEffect(filter, sort) {
        val key = billListKey(filter, sort)
        val previous = lastFilterKey
        lastFilterKey = key
        if (!shouldResetBillList(previous, key)) return@LaunchedEffect
        loadedLimit = FIRST_PAGE_ROWS
        listState.scrollToItem(0)
    }

    val report: (String?) -> Unit = { err -> if (err != null) EcoToast.show(err, EcoPillTone.Bad) }

    fun monthRange(m: YearMonth): Pair<Long, Long> = MonthPeriod.of(m, monthStartDay).toMillisRange()

    fun yearRange(m: YearMonth): Pair<Long, Long> = MonthPeriod.year(m.year, monthStartDay).toMillisRange()

    fun confirmRange(title: String, range: Pair<Long, Long>) {
        scope.launch {
            val n = vm.countTransactionsInRange(range.first, range.second)
            confirm = DeleteConfirm(title, "将删除所选月/年范围内的全部 $n 条记录，不受当前收支或分类筛选影响。删除后不可恢复。") {
                vm.deleteTransactionsInRange(range.first, range.second, report)
            }
        }
    }

    fun confirmDeleteAll() {
        scope.launch {
            val n = vm.countAllTransactions()
            confirm = DeleteConfirm("删除全部记录", "将删除全部 $n 条记录（所有月份），删除后不可恢复。") {
                vm.deleteAllTransactions(report)
            }
        }
    }

    val filtered = remember(rowsReady, filter, categoryIds, categories) {
        applyBillFilters(rowsReady, filter, categoryIds, categories.filter { com.controleco.app.data.db.CategoryRules.isRefundIncome(it.type, it.name) }.map { it.id }.toSet())
    }
    val selectableIds = remember(filtered) { filtered.mapTo(mutableSetOf()) { it.id }.toSet() }
    val selectedInScope = selected.intersect(selectableIds)
    LaunchedEffect(selectableIds) {
        // Background updates may remove records or move them out of the active filters.
        selected = selected.intersect(selectableIds)
    }
    val sorted = remember(filtered, sort) { sortBills(filtered, sort) }
    // 时间排序：按天分组（吸顶日期头）；金额排序：平铺（行内补日期），要的是整个周期的金额排名
    val byDay = sort.groupedByDay
    val grouped: Map<LocalDate, List<TransactionRow>> = remember(sorted, byDay, focusedDay, requestedStart, window?.endMillis) {
        if (!byDay) emptyMap() else {
            val groups = groupRowsByDay(sorted)
            val dateMillis = focusedDay?.atStartOfDay(ZoneId.systemDefault())?.toInstant()?.toEpochMilli()
            if (focusedDay != null && dateMillis != null && dateMillis >= requestedStart && dateMillis < (window?.endMillis ?: requestedStart) && focusedDay !in groups) {
                val withEmptyDay = groups + (focusedDay to emptyList())
                if (sort == BillSort.TIME_DESC) withEmptyDay.toSortedMap(compareByDescending { it }) else withEmptyDay.toSortedMap()
            } else groups
        }
    }
    val allDays = grouped.keys.toList()
    val (shownDays, _) = remember(allDays, grouped, loadedLimit) {
        pageDays(allDays, grouped, loadedLimit)
    }
    val shownRows = remember(sorted, loadedLimit, byDay) {
        if (byDay) emptyList() else sorted.take(loadedLimit)
    }
    val hasMore = if (byDay) shownDays.size < allDays.size else shownRows.size < sorted.size

    // 两种列表形态（按天分组 / 金额平铺）共用同一套点击语义，避免两边改歪
    val onRowClick: (TransactionRow) -> Unit = { row ->
        if (selecting) {
            selected = if (row.id in selected) selected - row.id else selected + row.id
        } else {
            onEditTransaction(row.id)
        }
    }
    val onRowLongClick: (TransactionRow) -> Unit = { row ->
        if (!selecting) {
            selecting = true
            selected = setOf(row.id)
        }
    }

    val loadMore by rememberUpdatedState(hasMore)
    LaunchedEffect(listState, sorted) {
        snapshotFlow {
            val info = listState.layoutInfo
            (info.visibleItemsInfo.lastOrNull()?.index ?: -1) to info.totalItemsCount
        }
            .distinctUntilChanged()
            .collect { (lastVisible, totalItems) ->
                if (loadMore && totalItems > 0 && lastVisible >= totalItems - 3) {
                    loadedLimit += PAGE_ROWS
                }
            }
    }

    LaunchedEffect(loadingOlder, manualMonthLoading) {
        // An explicit jump can target the window that is already loaded.
        if (!loadingOlder && manualMonthLoading) manualMonthLoading = false
    }
    LaunchedEffect(listState, rowsReady, mode, monthStartDay, manualMonthLoading, loadingOlder, sort, anchorMonth, loadedMonths) {
        if (mode != PeriodMode.MONTH || sort != BillSort.TIME_DESC) return@LaunchedEffect
        val firstLoadedMonth = anchorMonth.minusMonths((loadedMonths - 1).toLong())
        val rowDates = rowsReady.associate { it.id to Instant.ofEpochMilli(it.timestamp).atZone(ZoneId.systemDefault()).toLocalDate() }
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.firstOrNull()?.key }
            .distinctUntilChanged().collect { key ->
                if (manualMonthLoading || loadingOlder || pendingJump != null || vm.month.value !in firstLoadedMonth..anchorMonth) return@collect
                val date = when (key) {
                    is Long -> rowDates[key]
                    is String -> key.takeIf { it.startsWith("d") }?.drop(1)?.toLongOrNull()?.let { LocalDate.ofEpochDay(it) }
                    else -> null
                }
                val visibleMonth = date?.let { YearMonth.from(MonthPeriod.of(it, monthStartDay).start) }
                if (visibleMonth != null && visibleMonth in firstLoadedMonth..anchorMonth && visibleMonth != vm.month.value) {
                    automaticMonthChange = visibleMonth
                    vm.setMonth(visibleMonth)
                }
            }
    }
    LaunchedEffect(listState, loadedMonths, loadingOlder, canLoadOlder, hasMore, selecting, sort, mode, rowsReady.isEmpty(), pendingJump) {
        if (mode != PeriodMode.MONTH || sort != BillSort.TIME_DESC || selecting) return@LaunchedEffect
        snapshotFlow {
            val info = listState.layoutInfo
            (listState.isScrollInProgress || !listState.canScrollForward) && pendingJump == null && info.totalItemsCount > 0 &&
                (info.visibleItemsInfo.lastOrNull()?.index ?: -1) >= info.totalItemsCount - 3
        }.distinctUntilChanged().collect { atEnd ->
            if (atEnd && !hasMore && !loadingOlder && canLoadOlder) loadedMonths++
        }
    }

    LaunchedEffect(pendingJump, focusedDay, shownDays, manualMonthLoading, loadingOlder) {
        val target = pendingJump ?: return@LaunchedEffect
        // Navigation state and the queried window may settle in different frames.
        // Wait for the requested day's marker instead of jumping using the old month's groups.
        if (manualMonthLoading || loadingOlder || focusedDay != target || target !in grouped) return@LaunchedEffect
        val day = target
        val index = shownDays.indexOf(day)
        if (index < 0) {
            loadedLimit = maxOf(loadedLimit, rowsUpToDay(allDays, grouped, day))
            return@LaunchedEffect
        }
        val headerIndex = headerIndexForDay(shownDays, grouped, index)
        snapshotFlow { listState.layoutInfo.totalItemsCount }.first { it > headerIndex }
        listState.requestScrollToItem(headerIndex)
        pendingJump = null
    }

    Column(Modifier.fillMaxSize()) {
        EcoTopBar(
            micro = "LEDGER / ${month.year}",
            title = "流水",
            action = {
                EcoTopBarIcon(
                    icon = EcoIcons.Search,
                    contentDescription = "搜索账单",
                    onClick = onOpenSearch,
                )
                EcoSettingsPill(onClick = onOpenSettings)
            },
        )
        BalanceCard(
            showSpending = true,
            mode = mode,
            balanceCents = income - expense,
            incomeCents = income,
            expenseCents = expense,
            imagePath = cardImageUri,
            image = cardImage,
            transform = cardTransform,
            placeholderColor = cardImageColor,
            placeholderLuminance = cardImageLuminance,
            style = CoverStyleStore.current,
            onModeChange = { vm.setPeriodMode(it) },
            onOpenImageSettings = { showCoverSheet = true },
        )
        BillToolbar(
            month = month,
            mode = mode,
            filter = filter,
            count = filtered.size,
            filterActive = categoryIds.isNotEmpty(),
            sortActive = sort != BillSort.TIME_DESC,
            canAdvance = mode.canAdvanceFrom(month, currentAccountingMonth),
            onPrev = { manualMonthLoading = true; vm.prevPeriod() },
            onNext = { manualMonthLoading = true; vm.nextPeriod() },
            onOpenPicker = { showPicker = true },
            onFilter = {
                if (filter != it) selected = emptySet()
                filter = it
            },
            onOpenFilter = { showFilterSheet = true },
            onOpenSort = { showSortSheet = true },
            onMore = { showBatchSheet = true },
        )
        if (selecting) {
            BatchBar(
                selectedCount = selectedInScope.size,
                onSelectAll = { selected = selectableIds.toSet() },
                onDelete = {
                    val idsToDelete = selectedInScope.toSet()
                    if (idsToDelete.isNotEmpty()) {
                        val categoryLabel = if (categoryIds.isEmpty()) "全部分类" else categories.filter { it.id in categoryIds }.joinToString("、") { it.name }
                        confirm = DeleteConfirm("删除已选记录", "仅删除当前筛选结果中已勾选的 ${idsToDelete.size} 条记录（${filter.label} · $categoryLabel）。\n其他流水会保留。删除后不可恢复。") {
                            vm.deleteTransactionsByIds(idsToDelete) { err ->
                                report(err)
                                if (err == null) {
                                    selecting = false
                                    selected = emptySet()
                                }
                            }
                        }
                    }
                },
                onCancel = { selecting = false; selected = emptySet() },
            )
        }
        Text(
            if (mode == PeriodMode.MONTH && loadedMonths > 1) "已加载 $loadedMonths 个月  ${filtered.size} 笔" else "${filtered.size} 笔",
            style = EcoType.PageNote.copy(fontSize = 9.sp),
            color = MaterialTheme.eco.quiet,
            textAlign = TextAlign.End,
            modifier = Modifier.fillMaxWidth().padding(end = 22.dp, top = 2.dp, bottom = 4.dp),
        )

        val ledgerColors = MaterialTheme.eco
        val listBackground = ledgerColors.paper.takeIf { ledgerColors.isDark }
        Box(Modifier.weight(1f).then(listBackground?.let { Modifier.background(it) } ?: Modifier)) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().testTag("ledgerList"),
                contentPadding = PaddingValues(bottom = 96.dp, end = 10.dp),
            ) {
                if (filtered.isEmpty() && focusedDay == null) item(key = "emptyMonth") {
                    Text(if (loadingOlder) "正在读取流水…" else if (canLoadOlder && mode == PeriodMode.MONTH && sort == BillSort.TIME_DESC) "没有符合条件的流水，继续上滑查看历史" else "所选范围没有符合条件的流水",
                        style = EcoType.PageNote, color = MaterialTheme.eco.muted,
                        modifier = Modifier.fillMaxWidth().padding(24.dp))
                }
                if (byDay) {
                    shownDays.forEach { day ->
                        val dayRows = grouped[day].orEmpty()
                        stickyHeader(key = "d${day.toEpochDay()}") {
                            DayHeader(day = day, dayRows = dayRows, backgroundColor = listBackground) { jumpTarget = day }
                        }
                        if (dayRows.isEmpty()) {
                            item(key = "emptyDay-$day") {
                                Text("当天没有流水", color = MaterialTheme.eco.muted, style = EcoType.PageNote,
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 24.dp))
                            }
                        }
                        items(dayRows, key = { it.id }) { row ->
                            BillListItem(
                                row = row,
                                selecting = selecting,
                                selected = row.id in selected,
                                showDate = false,
                                onClick = { onRowClick(row) },
                                onLongClick = { onRowLongClick(row) },
                            )
                        }
                    }
                } else {
                    // 金额排序：平铺，行内补日期（没有日期头，看不出是哪天就没法比金额）
                    items(shownRows, key = { it.id }) { row ->
                        BillListItem(
                            row = row,
                            selecting = selecting,
                            selected = row.id in selected,
                            showDate = true,
                            onClick = { onRowClick(row) },
                            onLongClick = { onRowLongClick(row) },
                        )
                    }
                }
                if (mode == PeriodMode.MONTH && sort == BillSort.TIME_DESC && !emptyFutureMonth) {
                    item(key = "previousMonthLoader") {
                        Box(Modifier.fillMaxWidth().padding(vertical = 15.dp), contentAlignment = Alignment.Center) {
                            if (loadingOlder) Text("正在衔接上个月…", style = EcoType.PageNote, color = MaterialTheme.eco.muted)
                            else if (canLoadOlder) Text("继续向下查看更早流水", style = EcoType.PageNote, color = MaterialTheme.eco.quiet)
                            else Text("已显示全部历史流水", style = EcoType.PageNote, color = MaterialTheme.eco.quiet)
                        }
                    }
                }
            }
            ListScrollbar(
                state = listState,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .width(14.dp)
                    .padding(vertical = 4.dp),
            )
        }
        Spacer(Modifier.height(ecoBottomContentPadding(extra = 0.dp)))
    }

    if (showPicker) {
        PeriodPickerSheet(
            mode = mode,
            current = month,
            onSelectMonth = { manualMonthLoading = true; vm.setMonth(it) },
            onSelectYear = { manualMonthLoading = true; vm.setYear(it) },
            onDismiss = { showPicker = false },
            currentMonth = currentAccountingMonth,
        )
    }

    if (showCoverSheet) {
        CoverSheet(
            hasImage = !cardImageUri.isNullOrBlank(),
            onPickPreset = { CoverStyleStore.set(context, it) },
            onPickImage = {
                showCoverSheet = false
                imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            onAdjust = { showCoverSheet = false; showImageEditor = true },
            onRemove = { vm.setCardImage(null); showCoverSheet = false },
            onDismiss = { showCoverSheet = false },
        )
    }

    if (showImageEditor && !cardImageUri.isNullOrBlank()) {
        CardImageEditorDialog(
            image = cardImage?.drawable,
            initial = cardTransform,
            onApply = {
                vm.setCardTransform(it)
                vm.pruneCardImages()
                pendingImage = null
                imageSnapshot = null
                showImageEditor = false
            },
            onDismiss = {
                val snapshot = imageSnapshot
                if (pendingImage != null && snapshot != null) {
                    vm.setCardImage(snapshot.path)
                    if (snapshot.path != null && snapshot.colorArgb != null && snapshot.luminance != null) {
                        vm.setCardImageStats(snapshot.colorArgb, snapshot.luminance)
                    }
                    vm.setCardTransform(snapshot.transform)
                    vm.pruneCardImages()
                }
                pendingImage = null
                imageSnapshot = null
                showImageEditor = false
            },
        )
    }

    if (showBatchSheet) {
        BatchSheet(
            onBatch = { showBatchSheet = false; selecting = true; selected = emptySet() },
            onDeletePeriod = {
                showBatchSheet = false
                confirmRange(
                    if (mode == PeriodMode.MONTH) "删除本月记录" else "删除本年记录",
                    if (mode == PeriodMode.MONTH) monthRange(month) else yearRange(month),
                )
            },
            onDeleteYear = {
                showBatchSheet = false
                confirmRange("删除本年记录", yearRange(month))
            },
            onDeleteAll = { showBatchSheet = false; confirmDeleteAll() },
            onDismiss = { showBatchSheet = false },
        )
    }

    if (showFilterSheet) {
        CategoryFilterSheet(
            categories = categories,
            selected = categoryIds,
            onApply = {
                if (categoryIds != it) selected = emptySet()
                categoryIds = it
                showFilterSheet = false
            },
            onDismiss = { showFilterSheet = false },
        )
    }

    if (showSortSheet) {
        BillSortSheet(
            current = sort,
            onSelect = {
                sort = it
                showSortSheet = false
            },
            onDismiss = { showSortSheet = false },
        )
    }

    jumpTarget?.let { day ->
        PeriodDateDialog(
            current = day,
            latest = MonthPeriod.of(currentAccountingMonth, monthStartDay).endExclusive.minusDays(1),
            confirmLabel = "跳转",
            onPick = { picked ->
                val targetMonth = MonthPeriod.monthOf(picked, monthStartDay)
                when {
                    mode == PeriodMode.MONTH && targetMonth != month -> vm.setMonth(targetMonth)
                    mode == PeriodMode.YEAR && targetMonth.year != month.year -> vm.setYear(targetMonth.year)
                }
                focusedDayText = picked.toString()
                pendingJump = picked
                jumpTarget = null
            },
            onDismiss = { jumpTarget = null },
        )
    }

    confirm?.let { c ->
        EcoConfirm(
            title = c.title,
            body = c.body,
            confirmText = "删除",
            onConfirm = { confirm = null; c.onConfirm() },
            onDismiss = { confirm = null },
            danger = true,
        )
    }

}

@Composable
private fun BillToolbar(
    month: YearMonth,
    mode: PeriodMode,
    filter: TxFilter,
    count: Int,
    filterActive: Boolean,
    sortActive: Boolean,
    canAdvance: Boolean,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onOpenPicker: () -> Unit,
    onFilter: (TxFilter) -> Unit,
    onOpenFilter: () -> Unit,
    onOpenSort: () -> Unit,
    onMore: () -> Unit,
) {
    val c = MaterialTheme.eco
    Row(
        Modifier
            .fillMaxWidth()
            .height(45.dp)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ToolbarArrow(EcoIcons.Back, "上一周期", onPrev)
        Column(
            // 78dp：1.25 字体下「2026.10」约 61dp，留 17dp 余量；再宽就挤掉右侧的排序/筛选/更多
            Modifier
                .width(78.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onOpenPicker)
                .padding(vertical = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            com.controleco.app.ui.common.AnimatedPeriodLabel(
                month = month, mode = mode,
                label = { value, periodMode -> if (periodMode == PeriodMode.MONTH) "${value.year}.${value.monthValue.toString().padStart(2, '0')}" else "${value.year}" },
                modifier = Modifier.testTag("ledgerPeriod"),
                style = EcoType.RowTitle.copy(fontSize = 13.5.sp, fontWeight = FontWeight.Bold),
                color = c.ink,
            )
            Text(
                if (mode == PeriodMode.MONTH) "MONTH" else "YEAR",
                style = EcoType.Micro.copy(fontSize = 7.5.sp, letterSpacing = 0.8.sp),
                color = c.quiet,
            )
        }
        ToolbarArrow(EcoIcons.Next, "下一周期", onNext, enabled = canAdvance)
        Spacer(Modifier.weight(1f))
        ToolbarIconAction(
            icon = EcoIcons.Sort,
            description = if (sortActive) "排序方式（非默认）" else "排序方式",
            active = sortActive,
            onClick = onOpenSort,
        )
        Spacer(Modifier.width(6.dp))
        ToolbarIconAction(
            icon = EcoIcons.Filter,
            description = if (filterActive) "分类筛选（已启用）" else "分类筛选",
            active = filterActive,
            onClick = onOpenFilter,
        )
        Spacer(Modifier.width(6.dp))
        EcoFilterStrip(
            options = TxFilter.entries.map { it.label },
            selectedIndex = filter.ordinal,
            onSelect = { onFilter(TxFilter.entries[it]) },
            itemPadding = 8.dp,
        )
        Spacer(Modifier.width(4.dp))
        ToolbarArrow(EcoIcons.More, "批量操作", onMore)
    }
}

@Composable
private fun ToolbarArrow(
    icon: androidx.compose.ui.graphics.vector.ImageVector, desc: String, onClick: () -> Unit, enabled: Boolean = true,
) {
    val c = MaterialTheme.eco
    Box(
        Modifier
            .size(26.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = desc, tint = c.muted.copy(alpha = if (enabled) 1f else .35f), modifier = Modifier.size(14.dp))
    }
}

/**
 * 工具条图标动作（排序 / 分类筛选）：与左右箭头同为 26dp 圆形热区，排在「全部/支出/收入」左侧。
 * 生效（非默认排序 / 有分类筛选）时图标转主色并在右上角点一个小圆点——
 * 否则用户看到被收窄或重排过的列表会以为账单丢了。搜索页也用它。
 */
@Composable
internal fun ToolbarIconAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val c = MaterialTheme.eco
    Box(
        Modifier
            .size(26.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = description,
            tint = if (active) c.blueDeep else c.muted,
            modifier = Modifier.size(14.dp),
        )
        if (active) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(c.blue),
            )
        }
    }
}

@Composable
private fun BatchBar(
    selectedCount: Int,
    onSelectAll: () -> Unit,
    onDelete: () -> Unit,
    onCancel: () -> Unit,
) {
    val c = MaterialTheme.eco
    Row(
        Modifier
            .fillMaxWidth()
            .drawBehind {
                drawLine(
                    color = c.rule,
                    start = Offset(0f, 0f),
                    end = Offset(size.width, 0f),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(5f, 4f)),
                )
            }
            .padding(horizontal = 22.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("已选 $selectedCount", style = EcoType.Pill.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold), color = c.ink)
        Spacer(Modifier.weight(1f))
        EcoTextAction("全选", onSelectAll)
        Spacer(Modifier.width(4.dp))
        EcoTextAction("删除", onDelete, color = c.clay, enabled = selectedCount > 0)
        Spacer(Modifier.width(4.dp))
        EcoTextAction("取消", onCancel, color = c.muted)
    }
}

/** 账单/搜索共用的空态：标题 + 一句「下一步做什么」 */
@Composable
internal fun BillEmpty(title: String, body: String, modifier: Modifier = Modifier) {
    val c = MaterialTheme.eco
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 40.dp)) {
            Text(title, style = EcoType.EmptyTitle, color = c.muted, textAlign = TextAlign.Center)
            Spacer(Modifier.height(6.dp))
            Text(body, style = EcoType.PageLead, color = c.quiet, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun CoverSheet(
    hasImage: Boolean,
    onPickPreset: (String) -> Unit,
    onPickImage: () -> Unit,
    onAdjust: () -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = MaterialTheme.eco
    EcoSheet(
        onDismiss = onDismiss,
        title = "更换结余卡背景",
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                Triple(CoverStyleStore.NIGHT, "phi", listOf(c.heroC, c.heroA)),
                Triple(CoverStyleStore.MIST, "薄雾", listOf(Color(0xFFE7ECE5), Color(0xFFF1F0E7))),
                Triple(CoverStyleStore.CLAY, "陶土", listOf(Color(0xFF5E2F2A), Color(0xFF8E5241))),
            ).forEach { (id, label, colors) ->
                val on = CoverStyleStore.current == id && !hasImage
                Column(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onPickPreset(id) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(66.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Brush.linearGradient(colors))
                            .then(if (on) Modifier.border(1.5.dp, c.blue, RoundedCornerShape(12.dp)) else Modifier),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (id == CoverStyleStore.NIGHT) com.controleco.app.ui.common.AliceFloralBackground(Modifier.matchParentSize())
                        if (on) Text("当前", style = EcoType.Pill.copy(fontSize = 9.sp), color = Color.White)
                    }
                    Spacer(Modifier.height(5.dp))
                    Text(label, style = EcoType.PageNote, color = if (on) c.blueDeep else c.muted)
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        EcoGhostButton(text = "从相册选择图片…", onClick = onPickImage)
        if (hasImage) {
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f)) {
                    EcoGhostButton(text = "调整图片…", onClick = onAdjust)
                }
                Box(Modifier.weight(1f)) {
                    EcoGhostButton(text = "移除图片", onClick = onRemove)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "有图片时优先用图片；移除后回到当前底色。调整可平移、缩放、旋转。",
            style = EcoType.PageNote,
            color = c.quiet,
        )
    }
}

@Composable
private fun BatchSheet(
    onBatch: () -> Unit,
    onDeletePeriod: () -> Unit,
    onDeleteYear: () -> Unit,
    onDeleteAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = MaterialTheme.eco
    EcoSheet(
        onDismiss = onDismiss,
        title = "批量操作",
        subtitle = "删除后不可恢复",
    ) {
        BatchChoice(EcoIcons.Check, "批量管理", "逐笔勾选后删除", c.blue, onBatch)
        BatchChoice(EcoIcons.Calendar, "删除本周期全部记录…", "忽略筛选，只删当前月/年", c.amber, onDeletePeriod)
        BatchChoice(EcoIcons.Trash, "删除本年全部记录…", "忽略筛选，按会计年删除", c.amber, onDeleteYear)
        BatchChoice(EcoIcons.Warning, "删除全部记录…", "所有月份，含导入的账单", c.clay, onDeleteAll)
    }
}

@Composable
private fun BatchChoice(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    sub: String,
    tint: Color,
    onClick: () -> Unit,
) {
    val c = MaterialTheme.eco
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(tint.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = EcoType.RowTitle, color = if (tint == c.clay) c.clay else c.ink)
            Text(sub, style = EcoType.PageNote.copy(fontSize = 9.sp), color = c.quiet)
        }
    }
}

/**
 * 列表滑动条（自绘）：拇指长度 = 视口/内容比例，位置 = 已滚像素比例；
 * 拖动把位移换算成滚动像素直接交给列表（`dispatchRawDelta`），拖多少内容走多少。
 */
@Composable
private fun ListScrollbar(state: LazyListState, modifier: Modifier = Modifier) {
    val c = MaterialTheme.eco
    val idleColor = c.quiet.copy(alpha = 0.24f)
    val activeColor = c.quiet.copy(alpha = 0.55f)
    var dragging by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val thumbWidthPx = with(density) { 4.dp.toPx() }

    var metrics by remember(state) { mutableStateOf<ScrollMetrics?>(null) }
    LaunchedEffect(state) {
        var heights = HashMap<Int, Int>()
        var knownTotal = -1
        snapshotFlow { state.layoutInfo }.collect { info ->
            if (info.totalItemsCount != knownTotal) {
                heights = HashMap()
                knownTotal = info.totalItemsCount
            }
            var changed = false
            info.visibleItemsInfo.forEach { item ->
                if (heights[item.index] != item.size) {
                    heights[item.index] = item.size
                    changed = true
                }
            }
            if (changed || metrics == null) metrics = buildScrollMetrics(heights, knownTotal)
        }
    }

    Box(
        modifier
            .pointerInput(state) {
                var dragRatio = 1f
                var active = false
                detectVerticalDragGestures(
                    onDragStart = {
                        active = metrics != null && (state.canScrollForward || state.canScrollBackward)
                        dragging = active
                        val m = metrics
                        if (active && m != null) {
                            val ratio = scrollbarGeometry(state.layoutInfo, m, size.height.toFloat())
                            dragRatio = (ratio.scrollablePx / ratio.travelPx).coerceAtLeast(0.2f)
                        }
                    },
                    onDragEnd = { dragging = false },
                    onDragCancel = { dragging = false },
                ) { change, dragAmount ->
                    if (active) {
                        change.consume()
                        state.dispatchRawDelta(dragAmount * dragRatio)
                    }
                }
            }
            .drawBehind {
                val m = metrics ?: return@drawBehind
                val info = state.layoutInfo
                val last = info.visibleItemsInfo.lastOrNull() ?: return@drawBehind
                val geo = scrollbarGeometry(info, m, size.height)
                if (geo.scrollablePx <= 0f) return@drawBehind
                val scrolled = (m.offsetOf(last.index) - last.offset).coerceIn(0f, geo.scrollablePx)
                val thumbHeight = size.height * geo.thumbFraction
                val top = (scrolled / geo.scrollablePx) * (size.height - thumbHeight)
                drawRoundRect(
                    color = if (dragging) activeColor else idleColor,
                    topLeft = Offset((size.width - thumbWidthPx) / 2f, top),
                    size = Size(thumbWidthPx, thumbHeight),
                    cornerRadius = CornerRadius(thumbWidthPx / 2f),
                )
            },
    )
}

private class ScrollbarGeometry(
    val scrollablePx: Float,
    val thumbFraction: Float,
    val travelPx: Float,
)

private fun scrollbarGeometry(info: LazyListLayoutInfo, m: ScrollMetrics, trackHeight: Float): ScrollbarGeometry {
    val viewport = (info.viewportEndOffset - info.viewportStartOffset).coerceAtLeast(1)
    val content = m.contentPx.coerceAtLeast(viewport.toFloat())
    val fraction = (viewport / content).coerceIn(MIN_THUMB_FRACTION, MAX_THUMB_FRACTION)
    return ScrollbarGeometry(
        scrollablePx = content - viewport,
        thumbFraction = fraction,
        travelPx = ((trackHeight * (1f - fraction)).coerceAtLeast(1f)),
    )
}

private class ScrollMetrics(val prefix: LongArray, val contentPx: Float) {
    fun offsetOf(index: Int): Float = prefix[index.coerceIn(0, prefix.lastIndex)].toFloat()
}

private fun buildScrollMetrics(heights: HashMap<Int, Int>, total: Int): ScrollMetrics {
    var measuredSum = 0L
    var measuredCount = 0
    heights.forEach { (index, h) ->
        if (index in 0 until total) {
            measuredSum += h
            measuredCount++
        }
    }
    val avg = if (measuredCount == 0) 0f else measuredSum.toFloat() / measuredCount
    val prefix = LongArray(total + 1)
    for (i in 0 until total) {
        prefix[i + 1] = prefix[i] + (heights[i] ?: avg.toInt()).toLong()
    }
    return ScrollMetrics(prefix, prefix[total].toFloat())
}

/** 吸顶日期头（账单页与搜索页共用）：日期胶囊 + 当日收支；[onClickDay] 为 null 时不可点（搜索页不接跳日） */
@Composable
internal fun DayHeader(
    day: LocalDate,
    dayRows: List<TransactionRow>,
    backgroundColor: Color? = null,
    showYear: Boolean = false,
    onClickDay: (() -> Unit)? = null,
) {
    val c = MaterialTheme.eco
    val today = LocalDate.now()
    val relative = when (day) {
        today -> "今天"
        today.minusDays(1) -> "昨天"
        else -> dayOfWeekZh(day.dayOfWeek)
    }
    val totals = remember(dayRows) { billTotals(dayRows) }
    val dayBalance = (totals.incomeCents ?: 0L) - (totals.expenseCents ?: 0L)
    // Keep sticky dates opaque in the dark ledger so scrolling bill text cannot show through.
    val background = if (backgroundColor != null) Modifier.background(backgroundColor) else Modifier.background(
        Brush.verticalGradient(listOf(c.paper, c.paper.copy(alpha = 0.96f), c.paper.copy(alpha = 0.72f))),
    )
    Row(
        Modifier
            .fillMaxWidth()
            .then(background)
            .heightIn(min = 33.dp)
            .padding(start = 22.dp, end = 22.dp, top = 4.dp, bottom = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier
                .height(24.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(c.blueWash)
                .border(1.dp, c.rule, RoundedCornerShape(9.dp))
                .then(if (onClickDay != null) Modifier.clickable(onClick = onClickDay) else Modifier)
                .padding(horizontal = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                (if (showYear) "${day.year}年" else "") + "${day.monthValue}月${day.dayOfMonth}日",
                style = EcoType.Pill.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Bold),
                color = c.blueDeep,
            )
            Spacer(Modifier.width(5.dp))
            Text(relative, style = EcoType.PageNote.copy(fontSize = 8.5.sp), color = c.muted)
        }
        Text(
            Money.formatSignedCurrency(dayBalance),
            style = EcoType.Micro.copy(fontSize = 10.sp, letterSpacing = 0.sp),
            color = if (dayBalance >= 0L) c.jade else c.clay,
        )
    }
}

/** 流水行 + 行间分隔线（账单页与搜索页共用）；[showDate] = 平铺列表里行内补日期 */
@Composable
internal fun BillListItem(
    row: TransactionRow,
    selecting: Boolean,
    selected: Boolean,
    showDate: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    showYear: Boolean = false,
) {
    BillRow(
        row = row,
        selecting = selecting,
        selected = selected,
        showDate = showDate,
        showYear = showYear,
        onClick = onClick,
        onLongClick = onLongClick,
    )
    HorizontalDivider(
        color = MaterialTheme.eco.rule,
        thickness = 1.dp,
        modifier = Modifier.padding(start = 55.dp),
    )
}

/**
 * 单笔流水行（账单页与搜索页共用）：勾选框 + 分类图标 + 商户/时间/备注 + 金额。
 * [showDate] = true 时小行补上日期（金额排序平铺时没有日期头，必须靠行内日期才看得出是哪天）。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun BillRow(
    row: TransactionRow,
    selecting: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    showDate: Boolean = false,
    showYear: Boolean = false,
) {
    val c = MaterialTheme.eco
    val isExpense = row.type == TxType.EXPENSE
    val dateTime = remember(row.timestamp) {
        Instant.ofEpochMilli(row.timestamp).atZone(ZoneId.systemDefault())
    }
    val time = remember(dateTime) { dateTime.toLocalTime().format(timeFormatter) }
    val datePrefix = if (showDate) {
        (if (showYear) "${dateTime.year}年" else "") + "${dateTime.monthValue}月${dateTime.dayOfMonth}日"
    } else null
    val texts = billRowText(row.counterparty, row.categoryName, time, row.note, datePrefix)
    Row(
        Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .then(if (selecting) Modifier.semantics {
                stateDescription = if (selected) "已勾选" else "未勾选"
            } else Modifier)
            .heightIn(min = 56.dp)
            .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selecting) {
            Box(
                Modifier
                    .size(20.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (selected) c.blue else Color.Transparent)
                    .border(1.5.dp, if (selected) c.blue else c.ruleStrong, RoundedCornerShape(6.dp)),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) Icon(EcoIcons.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
            }
            Spacer(Modifier.width(9.dp))
        }
        EcoCategoryTile(
            categoryName = row.categoryName,
            icon = row.categoryIcon,
            size = 30.dp,
            radius = 10.dp,
            bare = true,
        )
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    texts.title,
                    style = EcoType.RowTitle.copy(fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold),
                    color = c.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (row.refundMark != RefundMark.NONE || row.refundedCents > 0) {
                    Spacer(Modifier.width(5.dp))
                    Text(
                        if (row.refundMark == RefundMark.REFUND_INCOME) "退款" else if (row.refundedCents >= row.amountCents) "已退款" else "部分退款",
                        style = EcoType.Pill.copy(fontSize = 8.sp, fontWeight = FontWeight.Bold),
                        color = if (row.refundMark == RefundMark.REFUND_INCOME) c.jade else c.amber,
                    )
                }
                // 预算口径小标（只对支出）：不计入预算 / AA n。与「已退」同一位置与字号
                if (isExpense) {
                    val budgetTag = if (row.experienceBudget) "体验预算" else BudgetShare.tag(row.budgetExcluded, row.aaShares)
                    if (budgetTag != null) {
                        Spacer(Modifier.width(5.dp))
                        Text(
                            budgetTag,
                            style = EcoType.Pill.copy(fontSize = 8.sp, fontWeight = FontWeight.Bold),
                            color = if (row.budgetExcluded) c.muted else c.blueDeep,
                        )
                    }
                }
            }
            Text(
                texts.subLine1,
                style = EcoType.PageNote.copy(fontSize = 9.5.sp),
                color = c.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (texts.note.isNotBlank()) {
                Text(
                    texts.note,
                    style = EcoType.PageNote.copy(fontSize = 9.5.sp),
                    color = c.quiet,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                Money.formatSignedCurrency(if (isExpense) -row.amountCents else row.amountCents),
                style = EcoType.RowTitle.copy(fontSize = 13.5.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp,
                    textDecoration = if (isExpense && (row.refundedCents > 0 || row.refundMark == RefundMark.REFUNDED_EXPENSE)) androidx.compose.ui.text.style.TextDecoration.LineThrough else null),
                color = if (row.refundedCents > 0) c.quiet else if (isExpense) c.ink else c.jade, maxLines = 1,
            )
            if (isExpense && row.refundedCents > 0) Text("实付 ${Money.formatYuan((row.amountCents - row.refundedCents).coerceAtLeast(0))}",
                fontSize = 10.sp, color = c.muted)
        }
    }
}

/** 选图前的卡面状态：编辑器点「取消」时按这份快照恢复 */
private data class CardImageSnapshot(
    val path: String?,
    val colorArgb: Int?,
    val luminance: Float?,
    val transform: CardTransform,
)
