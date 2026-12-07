package com.controleco.app.personal

import androidx.compose.foundation.layout.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.controleco.app.ui.eco.EcoBottomNav
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.runtime.CompositionLocalProvider
import com.controleco.app.AccBookApp
import com.controleco.app.R
import com.controleco.app.data.LedgerViewModel
import com.controleco.app.data.db.*
import com.controleco.app.ui.AccBookNav
import com.controleco.app.ui.eco.LocalAnimationsEnabled
import com.controleco.app.ui.personal.PersonalHome
import com.controleco.app.ui.theme.AccBookTheme
import com.controleco.app.ui.theme.EcoAccent
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.*
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35], application=AccBookApp::class, qualifiers="w390dp-h844dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class PersonalVisualTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private fun shot(name: String) {
        val directory = File("build/personal-visual-qa");directory.mkdirs()
        ui.runOnIdle {
            val view=ui.activity.window.decorView
            val bitmap=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            File(directory,"$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
        }
    }
    private fun waitText(text: String) {
        try { ui.waitUntil(15000) { ui.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() } }
        catch(e:Throwable) { println(ui.onRoot(useUnmergedTree=true).printToString());throw e }
    }
    private fun awaitPose(pose: Int) {
        ui.waitUntil(15000) {
            ui.onAllNodesWithContentDescription("phi，预算使用阶段 $pose%").fetchSemanticsNodes().isNotEmpty()
        }
        ui.waitForIdle()
    }
    @Test fun phiLauncherRendersItsForegroundAndSupportsThemedIcons() {
        val app = ui.activity.application
        Assert.assertEquals("PhiPocket", app.applicationInfo.loadLabel(app.packageManager).toString())
        val size = 192
        val icon = ui.activity.getDrawable(R.mipmap.ic_launcher) as AdaptiveIconDrawable
        val roundIcon = ui.activity.getDrawable(R.mipmap.ic_launcher_round) as AdaptiveIconDrawable
        Assert.assertNotNull(icon.monochrome)
        Assert.assertNotNull(roundIcon.monochrome)
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        icon.setBounds(0, 0, size, size)
        icon.draw(Canvas(bitmap))
        val pixels = IntArray(size * size)
        bitmap.getPixels(pixels, 0, size, 0, 0, size, size)
        val background = ui.activity.getColor(R.color.ic_launcher_background)
        Assert.assertTrue(pixels.count { it == background } > 1000)
        Assert.assertTrue(pixels.count { pixel ->
            Color.alpha(pixel) == 255 && Color.red(pixel) > 215 &&
                Color.green(pixel) in 135..211 && Color.blue(pixel) in 100..190
        } > 1000)
        val preview = File("build/personal-visual-qa/phi-launcher.png")
        preview.parentFile?.mkdirs()
        preview.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    @Test
    @Config(qualifiers = "w320dp-h568dp")
    fun smallScreenWithLargeTextFitsTheInstrument() {
        ui.setContent {
            val density = androidx.compose.ui.platform.LocalDensity.current
            AccBookTheme(darkTheme = false, accent = EcoAccent.Sunshine) {
                CompositionLocalProvider(LocalAnimationsEnabled provides false,
                    androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density, 1.3f)) {
                    Box(Modifier.fillMaxSize()) {
                        PersonalHome(86000, 160000, 5692, 11) {}
                        EcoBottomNav(0, {}, Modifier.align(Alignment.BottomCenter))
                    }
                }
            }
        }
        waitText("53%")
        ui.onNodeWithContentDescription("记一笔").assertIsDisplayed()
        for (text in listOf("¥740", "已用 ¥860 / ¥1,600", "剩余日均 ¥56.92")) {
            ui.onNodeWithText(text).assertIsDisplayed().performSemanticsAction(
                androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult
            ) { action ->
                val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                Assert.assertTrue(action(layouts))
                Assert.assertEquals(1, layouts.single().lineCount)
                Assert.assertFalse(layouts.single().hasVisualOverflow)
            }
        }
        awaitPose(50)
        shot("home_small_130")
    }
    @Test fun renderHomeAndNativeBookkeepingPages() {
        val app=(RuntimeEnvironment.getApplication() as AccBookApp)
        // Wait for the native application's one-time seed before inserting synthetic UI examples.
        ui.waitUntil(10000) { runBlocking { app.db.categoryDao().countAll() > 0 } }
        val vm=LedgerViewModel(app)
        var budget by mutableLongStateOf(160000L)
        var homeOnly by mutableStateOf(true)
        var stage by mutableStateOf<Long?>(null)
        ui.setContent {
            AccBookTheme(darkTheme=false,accent=EcoAccent.Sunshine) {
                CompositionLocalProvider(LocalAnimationsEnabled provides false) {
                    if(homeOnly) Box(Modifier.fillMaxSize()) {
                        PersonalHome(stage, budget, when(stage) { 0L -> 5333L; 40000L -> 5000L; 86000L -> 5692L; 120000L -> 4000L; else -> 0L }, 11) {}
                        EcoBottomNav(0, {}, Modifier.align(Alignment.BottomCenter))
                    } else AccBookNav(vm=vm)
                }
            }
        }
        // Initial loading has no 0%-stage character. The first loaded pose is 75%.
        ui.onNodeWithTag("homeCharacter").assertIsNotEnabled()
        ui.runOnIdle { stage=120000 }
        ui.waitUntil(15000) { ui.onAllNodesWithContentDescription("phi，预算使用阶段 75%").fetchSemanticsNodes().isNotEmpty() }
        ui.waitUntil(15000) { ui.onNodeWithTag("homeCharacter").fetchSemanticsNode().config.contains(androidx.compose.ui.semantics.SemanticsActions.OnClick) }
        for((n, cents) in listOf(0 to 0L, 25 to 40000L, 50 to 86000L, 75 to 120000L, 100 to 160000L)) {
            ui.runOnIdle { stage=cents }
            waitText(if (n == 50) "53%" else "$n%")
            // Let the asynchronous atlas load complete before capturing.
            awaitPose(n)
            shot("home_$n")
        }
        ui.runOnIdle { budget = 0 }
        waitText("未设置")
        waitText("—")
        awaitPose(0)
        shot("home_unset")
        ui.runOnIdle { budget = 160000; stage = 188800 }
        waitText("118%")
        waitText("本月已超支")
        waitText("¥288")
        awaitPose(100)
        shot("home_over")
        runBlocking {
            val db=app.db
            // The screenshot's fixed 75% budget assumes only these two synthetic rows.
            db.transactionDao().deleteAll()
            val account=db.accountDao().getAll().first().id
            val category=db.categoryDao().getAll().first { it.name=="购物" }.id
            val now=System.currentTimeMillis()
            db.transactionDao().insert(TransactionEntity(type=TxType.EXPENSE,amountCents=2500,categoryId=category,
                accountId=account,timestamp=now-1000,counterparty="淘宝",note="合成演示：全额退款",refundMark=RefundMark.REFUNDED_EXPENSE,refundedCents=2500))
            db.transactionDao().insert(TransactionEntity(type=TxType.EXPENSE,amountCents=8000,categoryId=category,
                accountId=account,timestamp=now,counterparty="京东",note="合成演示：部分退款",refundedCents=2000))
        }
        ui.runOnIdle { homeOnly=false; vm.setMonthlyBudget(8000) }
        waitText("首页")
        waitText("75%")
        ui.waitUntil(15000) { ui.onAllNodesWithContentDescription("phi，预算使用阶段 75%").fetchSemanticsNodes().isNotEmpty() }
        shot("app_home")
        ui.onNodeWithContentDescription("记一笔").performClick()
        waitText("记一笔")
        ui.activity.onBackPressedDispatcher.onBackPressed()
        waitText("75%")
        ui.onAllNodesWithText("流水").onLast().performClick();waitText("合成演示：部分退款");shot("ledger")
        ui.onNodeWithText("合成演示：部分退款").performClick();waitText("编辑记录");shot("detail")
        ui.activity.onBackPressedDispatcher.onBackPressed();waitText("流水")
        ui.onNodeWithContentDescription("记一笔").performClick();waitText("记一笔");shot("manual_entry")
        ui.activity.onBackPressedDispatcher.onBackPressed();waitText("流水")
        ui.onAllNodesWithText("概览").onLast().performClick();ui.waitForIdle();shot("overview")
        ui.onAllNodesWithText("个人").onLast().performClick();ui.waitForIdle();shot("settings")
    }
}
