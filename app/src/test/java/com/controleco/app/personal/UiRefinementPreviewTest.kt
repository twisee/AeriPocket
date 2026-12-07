package com.controleco.app.personal

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import com.controleco.app.ui.theme.accBook
import com.controleco.app.ui.theme.categoryColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.controleco.app.ui.common.AliceFloralBackground
import com.controleco.app.ui.common.EcoIcons
import com.controleco.app.ui.eco.*
import com.controleco.app.ui.theme.AccBookTheme
import com.controleco.app.ui.theme.EcoAccent
import com.controleco.app.ui.theme.eco
import androidx.compose.material3.MaterialTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*
import java.io.File

/** Preview-only layouts; production UI is unchanged until the user approves. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w390dp-h844dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UiRefinementPreviewTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    @OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
    @Test fun renderRequestedLayout() {
        var categories by mutableStateOf(false)
        val manrope = FontFamily(Font(com.controleco.app.R.font.manrope, weight = FontWeight.Medium, variationSettings = androidx.compose.ui.text.font.FontVariation.Settings(androidx.compose.ui.text.font.FontVariation.weight(500))))
        ui.setContent {
            AccBookTheme(darkTheme = false, accent = EcoAccent.White) {
                val c = MaterialTheme.eco
                Column(Modifier.fillMaxSize().background(c.paper).padding(horizontal = 22.dp, vertical = 20.dp)) {
                    if (!categories) {
                        Text("卡片与选项预览", fontSize = 23.sp, fontWeight = FontWeight.Bold, color = c.ink)
                        Spacer(Modifier.height(16.dp))
                        Text("我的 · 日常预算", fontSize = 11.sp, color = c.muted)
                        Spacer(Modifier.height(8.dp))
                        Box(Modifier.fillMaxWidth().height(197.dp).clip(RoundedCornerShape(28.dp))) {
                            AliceFloralBackground(Modifier.matchParentSize())
                            Column(Modifier.fillMaxSize().padding(17.dp)) {
                                Text("日常预算", fontSize = 11.sp, color = Color(0xFF39283B))
                                Box(Modifier.weight(1f).fillMaxWidth(.54f), contentAlignment = Alignment.Center) {
                                    EcoAutoMoney("¥2,000.00", TextStyle(fontFamily = manrope, fontWeight = FontWeight.Medium,
                                        fontSize = 31.sp), Color(0xFF39283B), Modifier.fillMaxWidth(), minSize = 19.sp,
                                        textAlign = TextAlign.Center)
                                }
                                Row(Modifier.fillMaxWidth()) {
                                    Text("已花 ¥830", fontSize = 11.sp, color = Color(0xFF39283B))
                                    Spacer(Modifier.weight(1f))
                                    Text("剩余 ¥1,170", fontSize = 11.sp, color = Color(0xFF39283B))
                                }
                            }
                            Icon(EcoIcons.Edit, "编辑预算", Modifier.padding(start = 169.dp, top = 16.dp).size(13.dp), tint = Color(0xFF39283B))
                        }
                        Spacer(Modifier.height(18.dp))
                        Text("流水 · 花费卡片", fontSize = 11.sp, color = c.muted)
                        Spacer(Modifier.height(8.dp))
                        Box(Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(22.dp))) {
                            AliceFloralBackground(Modifier.matchParentSize())
                            Column(Modifier.fillMaxSize().padding(16.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("月   年", fontSize = 11.sp, color = Color(0xFF39283B))
                                    Spacer(Modifier.width(18.dp))
                                    Text("本月花费", fontSize = 11.sp, color = Color(0xFF39283B))
                                }
                                Box(Modifier.weight(1f).fillMaxWidth(.64f), contentAlignment = Alignment.CenterStart) {
                                    Text("¥830.00", fontSize = 30.sp, fontWeight = FontWeight.Medium, color = Color(0xFF39283B))
                                }
                            }
                        }
                        Spacer(Modifier.height(18.dp))
                        Text("记账 · 预算选项", fontSize = 11.sp, color = c.muted)
                        Spacer(Modifier.height(8.dp))
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.surface)
                            .border(1.dp, c.rule, RoundedCornerShape(16.dp)).padding(horizontal = 13.dp)) {
                            listOf("不计入预算" to false, "计入体验预算" to true, "AA 支出" to false).forEachIndexed { index, (label, selected) ->
                                Row(Modifier.fillMaxWidth().height(42.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(label, fontSize = 12.sp, color = c.ink)
                                    Spacer(Modifier.weight(1f))
                                    Box(Modifier.size(21.dp).clip(CircleShape).background(if (selected) c.blue else Color.Transparent)
                                        .border(1.5.dp, if (selected) c.blue else c.quiet, CircleShape))
                                }
                                if (index != 2) EcoHairline()
                            }
                        }
                    } else {
                        Text("更多分类", fontSize = 23.sp, fontWeight = FontWeight.Bold, color = c.ink)
                        Spacer(Modifier.height(20.dp))
                        EcoField("", "", {}, placeholder = "搜索分类", minHeight = 42.dp)
                        Spacer(Modifier.height(18.dp))
                        val names = supplementalIconPaths.keys.toList()
                        names.chunked(4).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                                row.forEach { label ->
                                    Column(Modifier.weight(1f).height(72.dp).clip(RoundedCornerShape(12.dp))
                                        .background(c.surface).border(1.dp, c.rule, RoundedCornerShape(12.dp)),
                                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                        Icon(remember(label) { supplementalIcon(label, supplementalIconPaths.getValue(label)) }, label,
                                            modifier = Modifier.size(25.dp), tint = categoryColor(MaterialTheme.accBook.categoryPalette, label))
                                        Spacer(Modifier.height(6.dp))
                                        Text(label, fontSize = 12.sp, color = c.ink)
                                    }
                                }
                            }
                            Spacer(Modifier.height(9.dp))
                        }
                    }
                }
            }
        }
        ui.waitUntil(15000) { ui.onAllNodesWithContentDescription("phi 花卉卡片").fetchSemanticsNodes().size == 2 }
        ui.waitForIdle(); shot("cards-and-circles")
        ui.runOnIdle { categories = true }
        ui.waitForIdle(); shot("category-presets-v2")
    }

    private fun shot(name: String) = ui.runOnIdle {
        val view = ui.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val file = File("build/refinement-preview/$name.png")
        file.parentFile!!.mkdirs()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}


private val supplementalIconPaths = com.controleco.app.data.CategoryPresets.all.associate { it.name to it.path }

private fun supplementalIcon(name: String, path: String): ImageVector = ImageVector.Builder(
    name = "category-$name", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
).addPath(pathData = PathParser().parsePathString(path).toNodes(), fill = null,
    stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round,
    strokeLineJoin = StrokeJoin.Round).build()
