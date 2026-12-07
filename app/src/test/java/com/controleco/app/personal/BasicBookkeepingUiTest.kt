package com.controleco.app.personal

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextRange
import com.controleco.app.AccBookApp
import com.controleco.app.data.LedgerViewModel
import com.controleco.app.data.db.*
import com.controleco.app.ui.AccBookNav
import com.controleco.app.ui.eco.LocalAnimationsEnabled
import com.controleco.app.ui.theme.*
import com.controleco.app.ui.transactions.TransactionSearchScreen
import com.controleco.app.util.Money
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
import java.time.YearMonth
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],application=AccBookApp::class,qualifiers="w390dp-h844dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class BasicBookkeepingUiTest {
    @get:Rule val ui=createAndroidComposeRule<ComponentActivity>()
    private fun waitFor(condition:()->Boolean) {
        ui.waitUntil(15000) { Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();condition() }
    }
    private fun waitText(text:String) {
        try { waitFor { ui.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() } }
        catch(e:Throwable) { println(ui.onRoot(useUnmergedTree=true).printToString());throw e }
    }
    @OptIn(ExperimentalTestApi::class)
    @Test fun manualExpenseIncomeEditDeleteAndRecurringBudget() {
        val app=RuntimeEnvironment.getApplication() as AccBookApp
        waitFor { runBlocking { app.db.categoryDao().countAll()>0 } }
        val dao=app.db.transactionDao()
        runBlocking { dao.deleteAll() }
        val vm=LedgerViewModel(app)
        ui.runOnIdle { vm.setMonthlyBudget(100000) }
        ui.setContent { AccBookTheme(accent=AccentThemeStore.current) {
            CompositionLocalProvider(LocalAnimationsEnabled provides false) { AccBookNav(vm=vm) }
        } }
        waitText("首页")
        ui.onNodeWithContentDescription("记一笔").assertIsDisplayed()
        ui.onNodeWithText("流水").performClick()
        ui.onNodeWithContentDescription("记一笔").performClick()
        waitText("记一笔")
        for(key in listOf("1","2",".","5")) ui.onNodeWithText(key).performClick()
        ui.onAllNodesWithText("记一笔").onLast().performClick()
        waitFor { runBlocking { dao.countAll()==1 } }
        waitText("流水")
        val expense=runBlocking { dao.getAll().single() }
        assertEquals(TxType.EXPENSE,expense.type);assertEquals(1250L,expense.amountCents)
        // Open the native editor from the real list and change amount + merchant.
        ui.onNodeWithText("餐饮").performClick();waitText("编辑记录")
        waitText(Money.formatYuan(1250L))
        ui.onNodeWithContentDescription("修改金额").performClick()
        waitText("金额计算")
        for (key in listOf("1", "7", ".", "8")) ui.onNodeWithText(key).performScrollTo().assertIsDisplayed().performClick()
        ui.onNodeWithText(Money.symbol + "17.8").assertExists()
        val amount = ui.onNodeWithContentDescription("金额数字")
        amount.performTouchInput { click(center) }
        amount.performTextInputSelection(TextRange(1, 2))
        ui.onNodeWithText("9").performClick()
        ui.onNodeWithText(Money.symbol + "19.8").assertExists()
        amount.performTextInputSelection(TextRange(2))
        ui.onNodeWithText("3").performClick()
        ui.onNodeWithText(Money.symbol + "193.8").assertExists()
        ui.onNodeWithContentDescription("退格").performClick()
        ui.onNodeWithText(Money.symbol + "19.8").assertExists()
        ui.onNodeWithText("确认金额").performScrollTo().assertIsDisplayed().performClick()
        waitText(Money.formatYuan(1980L))
        ui.onAllNodes(hasSetTextAction()).onFirst().performTextReplacement("手动演示午餐")
        ui.onNodeWithText("保存修改").assertIsDisplayed().assertIsEnabled().performClick()
        waitFor { runBlocking { dao.getById(expense.id)?.amountCents==1980L } }
        waitText("手动演示午餐")
        ui.onNodeWithContentDescription("记一笔").performClick();waitText("记一笔")
        ui.onNodeWithText("收入").performClick()
        for(key in listOf("2","5")) ui.onNodeWithText(key).performClick()
        ui.onAllNodesWithText("记一笔").onLast().performClick()
        waitFor { runBlocking { dao.getAll().any { it.type==TxType.INCOME && it.amountCents==2500L } } }
        waitText("手动演示午餐")
        ui.onNodeWithText("手动演示午餐").performClick();waitText("编辑记录")
        ui.onNodeWithText("删除").performClick();waitText("删除记录")
        ui.onAllNodesWithText("删除").onLast().performClick()
        waitFor { runBlocking { dao.getById(expense.id)==null } }
        waitText("流水")
        assertEquals(TxType.INCOME,runBlocking { dao.getAll().single().type })
        // Changing the viewed month and recreating the VM must not reset the fixed monthly allowance.
        ui.runOnIdle { vm.setMonth(YearMonth.now().minusMonths(1)) }
        assertEquals(100000L,runBlocking { vm.monthlyBudgetCents.first() })
        val reopened=LedgerViewModel(app)
        assertEquals(100000L,runBlocking { reopened.monthlyBudgetCents.first() })
        ui.onNodeWithText("个人").performClick();waitText("我的")
        ui.onNodeWithText("设置").performClick();waitText("自动记账")
    }

    @Test fun searchCombinesDateAndAmountAndExcludesRowsOnlyFromItsTotals() {
        val app = RuntimeEnvironment.getApplication() as AccBookApp
        waitFor { runBlocking { app.db.categoryDao().countAll() > 0 && app.db.accountDao().getAll().isNotEmpty() } }
        val merchant = "跨年测试商户"
        val date = LocalDate.now()
        val zone = ZoneId.systemDefault()
        val today = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val old = date.minusYears(2).atStartOfDay(zone).toInstant().toEpochMilli()
        runBlocking {
            val dao = app.db.transactionDao()
            dao.deleteAll()
            val categories = app.db.categoryDao().getAll()
            val food = categories.first { it.type == TxType.EXPENSE }.id
            val income = categories.first { it.type == TxType.INCOME && it.name != RefundCategory.NAME }.id
            val account = app.db.accountDao().getAll().first().id
            val expense = TransactionEntity(
                type = TxType.EXPENSE, amountCents = 100L, categoryId = food, accountId = account,
                timestamp = today, counterparty = merchant,
            )
            dao.insertAllIgnore(List(65) { expense.copy(timestamp = today + it) })
            dao.insert(expense.copy(timestamp = old, amountCents = 1250, refundedCents = 250))
            dao.insert(expense.copy(type = TxType.INCOME, categoryId = income, amountCents = 300))
            dao.insert(expense.copy(counterparty = "$merchant 代买", amountCents = 9000, timestamp = today + 90))
            dao.insert(expense.copy(counterparty = "无关商户", amountCents = 12000))
        }
        val vm = LedgerViewModel(app)
        ui.setContent {
            AccBookTheme(accent = AccentThemeStore.current) {
                TransactionSearchScreen(vm, onBack = {}, onEditTransaction = {})
            }
        }
        waitText("搜索商户名")
        ui.onAllNodes(hasSetTextAction()).onFirst().performTextInput(merchant)
        waitText("68 笔 · 净支出 ${Money.formatYuan(16500)} · 收入 ${Money.formatYuan(300)}")
        ui.onNodeWithText("调整统计").performClick()
        ui.onNodeWithText("$merchant 代买").performClick()
        waitText("67 笔 · 净支出 ${Money.formatYuan(7500)} · 收入 ${Money.formatYuan(300)}")
        waitText("已排除 1 笔")
        ui.onNodeWithText("完成").performClick()
        ui.onNodeWithText("$merchant 代买").assertDoesNotExist()
        ui.onNodeWithText("支出").performClick()
        waitText("66 笔 · 净支出 ${Money.formatYuan(7500)}")
        ui.onNodeWithText("恢复全部").performClick()
        waitText("67 笔 · 净支出 ${Money.formatYuan(16500)}")
        assertEquals(69, runBlocking { app.db.transactionDao().countAll() })

        ui.onNodeWithText("精确").performClick()
        ui.onNodeWithText("最小").assertIsDisplayed()
        ui.onNodeWithText("最大").assertIsDisplayed()
        ui.onNodeWithText("范围").performClick()
        ui.onAllNodes(hasSetTextAction())[1].performTextInput("12.50")
        waitText("1 笔 · 净支出 ${Money.formatYuan(1000)}")
        ui.onNodeWithText("时间").performClick()
        ui.onNodeWithText("结束日期").assertIsDisplayed()
        ui.onNodeWithText("开始日期").performClick()
        waitText("确定")
        val dayLabel = date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL))
        ui.onNodeWithText(dayLabel, substring = true, useUnmergedTree = true).performClick()
        ui.onNodeWithText("确定").performClick()
        waitText("0 笔 · 合计 ${Money.formatYuan(0)}")
        ui.onNodeWithText(date.format(DateTimeFormatter.ofPattern("yyyy/MM/dd"))).performClick()
        ui.onNodeWithText("清除日期").performClick()
        waitText("1 笔 · 净支出 ${Money.formatYuan(1000)}")
    }
}
