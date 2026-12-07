package com.controleco.app.ui.transactions

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.controleco.app.data.LedgerViewModel
import com.controleco.app.data.db.TransactionRow
import com.controleco.app.ui.common.EcoIcons
import com.controleco.app.ui.eco.EcoFilterStrip
import com.controleco.app.ui.eco.EcoGhostButton
import com.controleco.app.ui.eco.EcoSegmented
import com.controleco.app.ui.eco.EcoTextAction
import com.controleco.app.ui.eco.EcoTopBar
import com.controleco.app.ui.theme.EcoType
import com.controleco.app.ui.theme.eco
import com.controleco.app.util.Money
import java.time.LocalDate
import kotlinx.coroutines.flow.distinctUntilChanged

private enum class SearchFieldGroup { AMOUNT, DATE }

/**
 * 搜索页（`search` 路由，从账单页右上角放大镜进入）。
 *
 * 可在全部历史中叠加商户、金额、日期、收支和分类条件，或临时排除记录后汇总。
 *
 * 结果按天分组，行样式与账单页完全一致（共用 [DayHeader] / [BillRow]），点行进编辑页。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TransactionSearchScreen(
    vm: LedgerViewModel,
    onBack: () -> Unit,
    onEditTransaction: (Long) -> Unit,
) {
    val rows by vm.searchRows.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()

    // 数据未就绪先不画（与账单页同一约定：避免先空后跳）
    val rowsReady = rows ?: return

    var keyword by rememberSaveable { mutableStateOf("") }
    var fieldGroup by rememberSaveable { mutableStateOf(SearchFieldGroup.AMOUNT) }
    var amountMode by rememberSaveable { mutableStateOf(AmountMode.EXACT) }
    var exactText by rememberSaveable { mutableStateOf("") }
    var minText by rememberSaveable { mutableStateOf("") }
    var maxText by rememberSaveable { mutableStateOf("") }
    var firstDay by rememberSaveable { mutableStateOf<Long?>(null) }
    var lastDay by rememberSaveable { mutableStateOf<Long?>(null) }
    var typeFilter by rememberSaveable { mutableStateOf(TxFilter.ALL) }
    // 分类多选与分页深度都要跨「进编辑页再返回」保留
    var categoryIds by rememberSaveable(stateSaver = CategoryIdSetSaver) { mutableStateOf(emptySet<Long>()) }
    var sort by rememberSaveable { mutableStateOf(BillSort.TIME_DESC) }
    var loadedLimit by rememberSaveable { mutableIntStateOf(FIRST_PAGE_ROWS) }
    var showFilterSheet by remember { mutableStateOf(false) }
    var showSortSheet by remember { mutableStateOf(false) }
    var excludedIds by rememberSaveable(stateSaver = CategoryIdSetSaver) { mutableStateOf(emptySet<Long>()) }
    var adjustingTotals by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val focusManager = LocalFocusManager.current
    val fromDate = firstDay?.let(LocalDate::ofEpochDay)
    val throughDate = lastDay?.let(LocalDate::ofEpochDay)

    val query = remember(keyword, amountMode, exactText, minText, maxText, typeFilter, categoryIds, fromDate, throughDate) {
        BillSearchQuery(
            keyword = keyword,
            amount = amountQueryOf(amountMode, exactText, minText, maxText),
            type = typeFilter,
            categoryIds = categoryIds,
            fromDate = fromDate,
            throughDate = throughDate,
        )
    }
    val results = remember(rowsReady, query, categories) { searchBills(rowsReady, query, categories.filter { com.controleco.app.data.db.CategoryRules.isRefundIncome(it.type, it.name) }.map { it.id }.toSet()) }
    val included = remember(results, excludedIds) {
        if (excludedIds.isEmpty()) results else results.filterNot { it.id in excludedIds }
    }
    val excludedCount = results.size - included.size
    val totals = remember(included) { billTotals(included) }
    val listed = if (adjustingTotals) results else included
    val sorted = remember(listed, sort) { sortBills(listed, sort) }
    // 时间排序：按天分组；金额排序：平铺 + 行内补日期（与账单页同一口径）
    val byDay = sort.groupedByDay
    val grouped: Map<LocalDate, List<TransactionRow>> = remember(sorted, byDay) {
        if (byDay) groupRowsByDay(sorted) else emptyMap()
    }
    val allDays = grouped.keys.toList()
    val (shownDays, _) = remember(allDays, grouped, loadedLimit) {
        pageDays(allDays, grouped, loadedLimit)
    }
    val shownRows = remember(sorted, loadedLimit, byDay) {
        if (byDay) emptyList() else sorted.take(loadedLimit)
    }
    val hasMore = if (byDay) shownDays.size < allDays.size else shownRows.size < sorted.size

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

    // 条件或排序真的变了才回顶并重置分页：本 effect 在「从编辑页返回」时也会重跑，
    // 无条件 scrollToItem(0) 会把刚恢复好的滚动位置抹掉（同账单页，见 BillListMemory.kt）。
    val queryKey = remember(query, sort) { billSearchKey(query, sort) }
    var lastQueryKey by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(queryKey) {
        val previous = lastQueryKey
        lastQueryKey = queryKey
        if (!shouldResetBillList(previous, queryKey)) return@LaunchedEffect
        loadedLimit = FIRST_PAGE_ROWS
        listState.scrollToItem(0)
    }

    val focusRequester = remember { FocusRequester() }
    // 只在首次进入本页时自动聚焦（进编辑页再返回会重新进入组合，不能每次都弹键盘）
    var autoFocused by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!autoFocused) {
            autoFocused = true
            focusRequester.requestFocus()
        }
    }

    val density = LocalDensity.current
    val imeVisible = WindowInsets.ime.getBottom(density) > 0
    val dateActive = fromDate != null || throughDate != null
    val closeSearch: () -> Unit = {
        if (adjustingTotals) adjustingTotals = false else onBack()
    }
    BackHandler(enabled = adjustingTotals, onBack = closeSearch)

    fun openResult(id: Long) {
        if (adjustingTotals) {
            excludedIds = if (id in excludedIds) excludedIds - id else excludedIds + id
        } else {
            onEditTransaction(id)
        }
    }

    val criteriaFields: @Composable RowScope.() -> Unit = {
        if (fieldGroup == SearchFieldGroup.AMOUNT) {
            EcoGhostButton(
                text = amountMode.label,
                onClick = { amountMode = if (amountMode == AmountMode.EXACT) AmountMode.RANGE else AmountMode.EXACT },
                modifier = Modifier.width(52.dp),
                height = 40.dp,
            )
            when (amountMode) {
                AmountMode.EXACT -> SearchField(
                    value = exactText,
                    onValueChange = { exactText = it },
                    placeholder = "输入金额",
                    keyboardType = KeyboardType.Decimal,
                    modifier = Modifier.weight(1f),
                )
                AmountMode.RANGE -> {
                    SearchField(
                        value = minText,
                        onValueChange = { minText = it },
                        placeholder = "最小",
                        keyboardType = KeyboardType.Decimal,
                        modifier = Modifier.weight(1f),
                        horizontalPadding = 7.dp,
                    )
                    SearchField(
                        value = maxText,
                        onValueChange = { maxText = it },
                        placeholder = "最大",
                        keyboardType = KeyboardType.Decimal,
                        modifier = Modifier.weight(1f),
                        horizontalPadding = 7.dp,
                    )
                }
            }
        } else {
            TxDateField(
                date = fromDate,
                onPick = { firstDay = it.toEpochDay() },
                modifier = Modifier.weight(1f),
                height = 40.dp,
                icon = null,
                placeholder = "开始日期",
                maxDate = throughDate,
                onClear = { firstDay = null },
            )
            TxDateField(
                date = throughDate,
                onPick = { lastDay = it.toEpochDay() },
                modifier = Modifier.weight(1f),
                height = 40.dp,
                icon = null,
                placeholder = "结束日期",
                minDate = fromDate,
                onClear = { lastDay = null },
            )
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .imePadding()
            // 键盘可见时 imePadding 已经把底部让出来了，再叠 navigationBarsPadding 会多出一截（同快速记账/编辑页）
            .then(if (imeVisible) Modifier else Modifier.navigationBarsPadding()),
    ) {
        EcoTopBar(micro = if (dateActive) "SEARCH / 日期已筛选" else "SEARCH / 全部历史", title = "搜索", onBack = closeSearch)

        Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp)) {
            Spacer(Modifier.height(4.dp))
            SearchField(
                value = keyword,
                onValueChange = {
                    if (keyword.trim() != it.trim()) {
                        excludedIds = emptySet()
                        adjustingTotals = false
                    }
                    keyword = it
                },
                placeholder = "搜索商户名",
                leadingIcon = EcoIcons.Search,
                focusRequester = focusRequester,
            )
            Spacer(Modifier.height(8.dp))
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val stack = maxWidth < 302.dp || density.fontScale > 1.2f
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        EcoSegmented(
                            options = listOf(
                                if (fieldGroup != SearchFieldGroup.AMOUNT && query.amount.isActive) "金额 ·" else "金额",
                                if (fieldGroup != SearchFieldGroup.DATE && dateActive) "时间 ·" else "时间",
                            ),
                            selectedIndex = fieldGroup.ordinal,
                            onSelect = { index ->
                                if (index != fieldGroup.ordinal) focusManager.clearFocus()
                                fieldGroup = SearchFieldGroup.entries[index]
                            },
                            modifier = Modifier.width(100.dp),
                            height = 40.dp,
                            small = true,
                        )
                        if (!stack) criteriaFields()
                    }
                    if (stack) Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        content = criteriaFields,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                EcoFilterStrip(
                    options = TxFilter.entries.map { it.label },
                    selectedIndex = typeFilter.ordinal,
                    onSelect = { typeFilter = TxFilter.entries[it] },
                )
                Spacer(Modifier.weight(1f))
                ToolbarIconAction(
                    icon = EcoIcons.Sort,
                    description = if (sort != BillSort.TIME_DESC) "排序方式（非默认）" else "排序方式",
                    active = sort != BillSort.TIME_DESC,
                    onClick = { showSortSheet = true },
                )
                Spacer(Modifier.width(6.dp))
                CategoryFilterButton(
                    active = categoryIds.isNotEmpty(),
                    count = categoryIds.size,
                    onClick = { showFilterSheet = true },
                )
            }
            if (query.isActive) {
                val amount = when {
                    totals.expenseCents != null && totals.incomeCents != null ->
                        "净支出 ${Money.formatYuan(totals.expenseCents)} · 收入 ${Money.formatYuan(totals.incomeCents)}"
                    totals.expenseCents != null -> "净支出 ${Money.formatYuan(totals.expenseCents)}"
                    totals.incomeCents != null -> "收入合计 ${Money.formatYuan(totals.incomeCents)}"
                    else -> "合计 ${Money.formatYuan(0L)}"
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${included.size} 笔 · $amount",
                        style = EcoType.PageNote.copy(fontSize = 11.sp),
                        color = MaterialTheme.eco.muted,
                        modifier = Modifier.weight(1f).padding(vertical = 5.dp),
                    )
                    if (results.isNotEmpty()) EcoTextAction(
                        text = if (adjustingTotals) "完成" else "调整统计",
                        onClick = {
                            focusManager.clearFocus()
                            adjustingTotals = !adjustingTotals
                        },
                    )
                }
                if (excludedCount > 0 || (adjustingTotals && results.isNotEmpty())) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (excludedCount > 0) "已排除 $excludedCount 笔" else "勾选计入统计",
                            style = EcoType.PageNote,
                            color = MaterialTheme.eco.muted,
                            modifier = Modifier.weight(1f),
                        )
                        if (excludedCount > 0) EcoTextAction("恢复全部", onClick = { excludedIds = emptySet() })
                    }
                }
            } else {
                Spacer(Modifier.height(6.dp))
            }
        }

        when {
            rowsReady.isEmpty() -> BillEmpty(
                title = "账本还没有记录",
                body = "回账单页点右下角「记账」补一笔，或到「个人」页导入账单。",
                modifier = Modifier.weight(1f),
            )
            !query.isActive -> BillEmpty(
                title = "输入商户名或添加筛选条件",
                body = "可按金额、日期、收支类型或分类搜索。",
                modifier = Modifier.weight(1f),
            )
            results.isEmpty() -> BillEmpty(
                title = "没有符合条件的记录",
                body = "换个商户名、金额或筛选条件试试。",
                modifier = Modifier.weight(1f),
            )
            listed.isEmpty() -> BillEmpty(
                title = "这次统计未计入记录",
                body = "点「调整统计」重新勾选，或点「恢复全部」。",
                modifier = Modifier.weight(1f),
            )
            else -> {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    if (byDay) {
                        shownDays.forEach { day ->
                            val dayRows = grouped[day].orEmpty()
                            val countedRows = if (adjustingTotals) dayRows.filterNot { it.id in excludedIds } else dayRows
                            stickyHeader(key = "d${day.toEpochDay()}") {
                                DayHeader(day = day, dayRows = countedRows, showYear = true)
                            }
                            items(dayRows, key = { it.id }) { row ->
                                BillListItem(
                                    row = row,
                                    selecting = adjustingTotals,
                                    selected = adjustingTotals && row.id !in excludedIds,
                                    showDate = false,
                                    onClick = { openResult(row.id) },
                                    onLongClick = {},
                                )
                            }
                        }
                    } else {
                        // 金额排序：平铺，行内补日期
                        items(shownRows, key = { it.id }) { row ->
                            BillListItem(
                                row = row,
                                selecting = adjustingTotals,
                                selected = adjustingTotals && row.id !in excludedIds,
                                showDate = true,
                                showYear = true,
                                onClick = { openResult(row.id) },
                                onLongClick = {},
                            )
                        }
                    }
                }
            }
        }
    }

    if (showFilterSheet) {
        CategoryFilterSheet(
            categories = categories,
            selected = categoryIds,
            onApply = {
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
}

/**
 * 搜索/金额输入框：40dp 高、surface2 底、发丝描边；聚焦描边转主色；
 * 有内容时右侧出现清除按钮（与「监听的 App」页搜索框同一外观）。
 */
@Composable
private fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    leadingIcon: ImageVector? = null,
    focusRequester: FocusRequester? = null,
    horizontalPadding: Dp = 12.dp,
) {
    val c = MaterialTheme.eco
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier
            .height(40.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(c.surface2)
            .border(1.dp, if (focused) c.blue.copy(alpha = 0.65f) else c.rule, RoundedCornerShape(11.dp))
            .padding(horizontal = horizontalPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingIcon != null) {
            Icon(leadingIcon, contentDescription = null, tint = c.quiet, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(8.dp))
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = EcoType.Input.copy(color = c.ink),
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            cursorBrush = SolidColor(c.blue),
            modifier = Modifier
                .weight(1f)
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                .onFocusChanged { focused = it.isFocused },
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty()) {
                        Text(placeholder, style = EcoType.Input, color = c.quiet, maxLines = 1)
                    }
                    inner()
                }
            },
        )
        if (value.isNotEmpty()) {
            Spacer(Modifier.width(6.dp))
            Icon(
                EcoIcons.Close,
                contentDescription = "清除",
                tint = c.quiet,
                modifier = Modifier
                    .size(14.dp)
                    .clickable { onValueChange("") },
            )
        }
    }
}

/** 分类筛选入口：未选时与筛选条同高的浅底胶囊，选中后转主色浅底并显示个数 */
@Composable
private fun CategoryFilterButton(active: Boolean, count: Int, onClick: () -> Unit) {
    val c = MaterialTheme.eco
    Row(
        Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) c.blueWash else c.surface2)
            .border(1.dp, if (active) c.blue.copy(alpha = 0.4f) else c.rule, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            EcoIcons.Filter,
            contentDescription = null,
            tint = if (active) c.blueDeep else c.muted,
            modifier = Modifier.size(13.dp),
        )
        Spacer(Modifier.width(5.dp))
        Text(
            if (active) "分类 $count" else "分类",
            style = EcoType.Pill,
            color = if (active) c.blueDeep else c.muted,
            maxLines = 1,
        )
    }
}
