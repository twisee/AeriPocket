package com.controleco.app.ui.personal

import androidx.compose.animation.core.*
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import kotlin.math.sin
import kotlin.math.cos
import kotlin.random.Random
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.controleco.app.R
import com.controleco.app.data.LedgerViewModel
import com.controleco.app.data.budget.Budget
import com.controleco.app.ui.eco.LocalAnimationsEnabled
import com.controleco.app.ui.eco.EcoAutoMoney
import com.controleco.app.ui.theme.eco
import com.controleco.app.util.Money
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.math.roundToLong

private class TapPetals(val origin: Offset) {
    val phase = Random.nextFloat() * 6.28f
    val progress = Animatable(0f)
}

/** 展示层只读 ECO 的预算数据；角色包与账本逻辑独立。 */
@Composable
fun PersonalHomeScreen(vm: LedgerViewModel, onQuickAdd: () -> Unit) {
    val spent by vm.homeSpent.collectAsStateWithLifecycle()
    val budget by vm.monthlyBudgetCents.collectAsStateWithLifecycle()
    val today by vm.today.collectAsStateWithLifecycle()
    val period by vm.currentPeriod.collectAsStateWithLifecycle()
    val remainingDaily = spent?.let { Budget.compute(budget, it, today, period = period)?.suggestedDailyCents }
    PersonalHome(spent, budget, remainingDaily, period.start.monthValue, onQuickAdd)
}

@Composable
internal fun PersonalHome(spent: Long?, budget: Long, remainingDaily: Long? = null, month: Int = java.time.LocalDate.now().monthValue, onQuickAdd: () -> Unit) {
    val dark = MaterialTheme.eco.isDark
    val context = LocalContext.current
    val motion = LocalAnimationsEnabled.current
    val lifecycle = LocalLifecycleOwner.current
    val progress = remember { Animatable(0f) }
    val amountProgress = remember { Animatable(0f) }
    var entryPlayed by remember { mutableStateOf(false) }
    val target = if (budget > 0 && spent != null) spent.toFloat() / budget else 0f
    val paths = remember {
        val json = context.assets.open("characters/phi/pack.json").bufferedReader().use { JSONObject(it.readText()) }
        val poses = json.getJSONArray("poses")
        (0 until poses.length()).associate { i ->
            poses.getJSONObject(i).let {
                val poseId = it.getInt("threshold")
                val photo = it.getJSONObject("photo")
                poseId to ActorPoseSpec("characters/phi/" + it.getString("atlas"),
                    it.optInt("minBudgetPercent", poseId),
                    PhotoFraming(photo.getDouble("height").toFloat(), photo.getDouble("maxWidth").toFloat(),
                        photo.getDouble("offsetX").toFloat(), photo.getDouble("offsetY").toFloat()))
            }
        }
    }
    // Pose follows actual spending, independently of the animated number and artwork ID.
    val stage = remember(target, paths) { actorStageForProgress(target, paths) }
    val cache = remember { mutableMapOf<Int, ActorAtlas>() }
    var atlas by remember { mutableStateOf<ActorAtlas?>(null) }
    var displayedStage by remember { mutableIntStateOf(0) }
    var sceneSize by remember { mutableStateOf(IntSize.Zero) }

    val enter = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var idleBlink by remember { mutableStateOf(false) }
    var responseBlink by remember { mutableStateOf(false) }
    var responding by remember { mutableStateOf(false) }
    var interactive by remember { mutableStateOf(false) }
    var pressed by remember { mutableStateOf(false) }
    var pressGeneration by remember { mutableIntStateOf(0) }
    var reactionJob by remember { mutableStateOf<Job?>(null) }
    var pressJob by remember { mutableStateOf<Job?>(null) }
    val rewards = remember { mutableStateListOf<TapPetals>() }
    val rewardJobs = remember { mutableSetOf<Job>() }
    // Unit-size outline, transformed for each falling petal.
    val petal = remember { Path().apply {
        moveTo(0f, 1f)
        cubicTo(-.9f, .35f, -.8f, -.45f, .18f, -1f)
        cubicTo(.78f, -.75f, .8f, .38f, 0f, 1f)
        close()
    } }
    val pressScale by animateFloatAsState(if (pressed && motion) .965f else 1f,
        animationSpec = tween(if (pressed) 90 else 220, easing = FastOutSlowInEasing), label = "character-press")
    val blink = idleBlink || responseBlink
    fun respond(origin: Offset, semanticClick: Boolean = false) {
        if (atlas == null || !interactive || !motion) return
        if (semanticClick) {
            pressJob?.cancel()
            val generation = ++pressGeneration
            pressed = true
            pressJob = scope.launch { try { delay(80) } finally { if (pressGeneration == generation) pressed = false } }
        }
        val reward = TapPetals(origin)
        // Decorative only: this never touches the ledger or the budget.
        if (rewards.size >= 4) rewards.removeAt(0)
        rewards.add(reward)
        val job = scope.launch {
            try { reward.progress.animateTo(1f, tween(1250, easing = LinearEasing)) }
            finally { rewards.remove(reward) }
        }
        rewardJobs.add(job)
        job.invokeOnCompletion { rewardJobs.remove(job) }
        val pose = displayedStage
        if (!responding && pose != 100) {
            val closedDuration = when (pose) {
                0 -> 155L
                25 -> 300L
                50 -> 165L
                else -> 290L
            }
            val repetitions = if (pose == 50) 2 else 1
            responding = true
            responseBlink = idleBlink
            idleBlink = false
            reactionJob = scope.launch {
                try {
                    delay(65)
                    repeat(repetitions) { index ->
                        if (index > 0) delay(115)
                        responseBlink = true
                        delay(closedDuration)
                        responseBlink = false
                    }
                    delay(130)
                } finally { responseBlink = false; responding = false }
            }
        }
    }
    LaunchedEffect(spent != null, target, motion) {
        if (spent != null) {
            if (motion) {
                if (!entryPlayed) { progress.snapTo(0f); entryPlayed = true }
                progress.animateTo(target, tween(1000, easing = FastOutSlowInEasing))
            } else progress.snapTo(target)
        }
    }
    LaunchedEffect(spent, budget, motion) {
        if (spent == null) return@LaunchedEffect
        if (motion) {
            amountProgress.snapTo(0f)
            amountProgress.animateTo(1f, tween(1000, easing = CubicBezierEasing(.25f, 1f, .5f, 1f)))
        } else amountProgress.snapTo(1f)
    }
    LaunchedEffect(stage, spent != null, motion) {
        if (spent == null) return@LaunchedEffect
        val loaded = cache[stage] ?: withContext(Dispatchers.IO) {
            val pose = paths.getValue(stage)
            ActorAtlas.load(context, pose.path)
        }.also { cache[stage] = it }
        if (atlas === loaded) { enter.snapTo(1f); return@LaunchedEffect }
        if (motion && atlas != null) enter.animateTo(0f, tween(160))
        reactionJob?.cancelAndJoin()
        idleBlink = false
        atlas = loaded
        displayedStage = stage
        if (motion) enter.animateTo(1f, tween(380)) else enter.snapTo(1f)
    }
    LaunchedEffect(lifecycle, motion) {
        lifecycle.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            interactive = true
            try {
                if (motion) while (true) {
                    delay(4300)
                    if (!responding && displayedStage != 25 && displayedStage != 100) {
                        idleBlink = true
                        delay(130)
                        idleBlink = false
                    }
                } else awaitCancellation()
            } finally {
                interactive = false
                pressGeneration++
                reactionJob?.cancel(); pressJob?.cancel()
                rewardJobs.toList().forEach { it.cancel() }
                rewards.clear()
                idleBlink = false; responseBlink = false; responding = false; pressed = false
            }
        }
    }
    val palette = palettes.getValue(stage)
    val transition = tween<Color>(if (motion) 380 else 0)
    val wellA by animateColorAsState(palette.top, transition, label = "photo-top")
    val wellB by animateColorAsState(palette.bottom, transition, label = "photo-bottom")
    val surface = if (dark) MaterialTheme.eco.surface else Color(0xFFFFFDF9)
    val ink = if (dark) MaterialTheme.eco.ink else Color(0xFF221C16)
    val muted = if (dark) MaterialTheme.eco.muted else Color(0xFF7E7366)
    val frame = RoundedCornerShape(22.dp)
    val well = RoundedCornerShape(14.dp)
    val border = Color(0xFF2B241E)
    Box(Modifier.fillMaxSize().clipToBounds().background(if (dark) MaterialTheme.eco.paper else Color(0xFFF3EFE7))) {
        Canvas(Modifier.fillMaxSize()) {
            val step = 16.dp.toPx()
            var y = step / 2
            while (y < size.height) {
                var x = step / 2
                while (x < size.width) {
                    drawCircle(Color(0xFF4A3D2E).copy(alpha = .085f), 1.dp.toPx(), Offset(x, y))
                    x += step
                }
                y += step
            }
        }
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 93.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.app_name), color = if (dark) ink else Color(0xFF261F19), fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold, letterSpacing = (-.3).sp)
                Text("${month} 月账期", modifier = Modifier.background(surface.copy(alpha = .84f), CircleShape)
                    .border(1.dp, border.copy(alpha = .10f), CircleShape).padding(horizontal = 11.dp, vertical = 4.dp),
                    color = if (dark) muted else Color(0xFF6E6153), fontWeight = FontWeight.Medium, fontSize = 11.5.sp)
            }
            Spacer(Modifier.height(14.dp))
            Box(Modifier.fillMaxWidth().weight(1f).shadow(4.dp, frame).background(surface, frame)
                .border(1.dp, border.copy(alpha = .075f), frame).padding(12.dp)) {
                Box(Modifier.fillMaxSize().clip(well).clipToBounds().border(1.dp, border.copy(alpha = .045f), well)) {
                    Canvas(Modifier.fillMaxSize().onSizeChanged { sceneSize = it }.semantics {
                            contentDescription = if (atlas == null) "正在读取角色" else "phi，预算使用阶段 $displayedStage%"
                            if (atlas == null) disabled()
                            onClick("与 phi 互动") {
                                respond(Offset(sceneSize.width * .65f, sceneSize.height * .35f), semanticClick = true)
                                atlas != null
                            }
                        }
                        .pointerInput(atlas, motion, interactive) {
                            if (atlas != null && interactive) detectTapGestures(
                                onPress = {
                                    if (motion) {
                                        pressJob?.cancel()
                                        val generation = ++pressGeneration
                                        pressed = true
                                        try {
                                            coroutineScope {
                                                val minimumHold = launch { delay(80) }
                                                if (tryAwaitRelease()) minimumHold.join() else minimumHold.cancel()
                                            }
                                        } finally { if (pressGeneration == generation) pressed = false }
                                    } else tryAwaitRelease()
                                },
                                onTap = { respond(it) })
                        }
                        .testTag("homeCharacter")) {
                        drawRect(Brush.verticalGradient(listOf(wellA, wellB)))
                        val current = atlas
                        if (current != null) {
                            val place = current.placement(size.width, size.height, paths.getValue(displayedStage).photo, blink)
                            // Both expressions share the same outline and alignment.
                            scale(pressScale.coerceIn(.965f, 1f), pivot = Offset(size.width / 2, (place.top + place.height).toFloat())) {
                                drawImage(current.image, srcOffset = IntOffset(if (blink) current.frameWidth else 0, 0),
                                    srcSize = IntSize(current.frameWidth, current.image.height), dstOffset = IntOffset(place.left, place.top),
                                    dstSize = IntSize(place.width, place.height), alpha = enter.value, filterQuality = FilterQuality.Medium)
                            }
                            for (reward in rewards) {
                                repeat(2) { index ->
                                    val t = ((reward.progress.value - index * .075f) / .925f).coerceIn(0f, 1f)
                                    val direction = if (index == 0) -1f else 1f
                                    val phase = reward.phase + index
                                    val sway = sin(phase + t * 5.2f) - sin(phase)
                                    val dx = direction * (3f + 9f * t + 10f * sway)
                                    val dy = (21f * t + 56f * t * t) * (1f - index * .22f)
                                    val radius = (6.5f - index * 1.5f).dp.toPx()
                                    val alpha = minOf(1f, t * 12f, (1f - t) * 4f)
                                    val position = reward.origin + Offset(dx.dp.toPx(), dy.dp.toPx())
                                    withTransform({
                                        translate(position.x, position.y)
                                        rotate(direction * (18f + t * 84f + 14f * sway), Offset.Zero)
                                        scale(radius * (.58f + .32f * cos(phase + 4f * t)), radius, Offset.Zero)
                                    }) {
                                        drawPath(petal, if (index == 0) Color(0xFFD58393) else Color(0xFFE8A4AB), alpha)
                                    }
                                }
                            }
                        }
                    }
                    val percent = when {
                        spent == null || budget <= 0 -> "—"
                        !motion || progress.value == target -> "${java.math.BigInteger.valueOf(spent).multiply(java.math.BigInteger.valueOf(100)).divide(java.math.BigInteger.valueOf(budget))}%"
                        else -> "${(progress.value * 100).toLong()}%"
                    }
                    Text(percent, Modifier.align(Alignment.TopEnd).padding(top = 12.dp, end = 14.dp),
                        color = palette.ink, style = TextStyle(fontSize = 13.5.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"))
                }
            }
            Spacer(Modifier.height(12.dp))
            val over = budget > 0 && spent != null && spent > budget
            val balance = if (spent == null || budget <= 0) 0L else if (over) spent - budget else budget - spent
            val balanceText = when {
                spent == null -> "—"
                budget <= 0 -> "未设置"
                else -> Money.formatYuanGrouped(balance)
            }
            val shown = if (motion && amountProgress.value < 1f && spent != null && budget > 0)
                Money.formatYuanGrouped((balance * amountProgress.value.toDouble()).roundToLong()) else balanceText
            Column(Modifier.fillMaxWidth().background(surface, frame).border(1.dp, border.copy(alpha = .075f), frame)
                .padding(horizontal = 18.dp, vertical = 15.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(if (over) "本月已超支" else "本月剩余", fontSize = 12.sp, fontWeight = FontWeight.Medium,
                            color = if (dark) muted else Color(0xFF877C6F))
                        EcoAutoMoney(shown, TextStyle(fontSize = 32.sp, fontWeight = FontWeight.Bold,
                            letterSpacing = (-.8).sp, fontFeatureSettings = "tnum"), if (over) Color(0xFFB8495C) else ink,
                            Modifier.fillMaxWidth().testTag("homeBalance"), fitText = balanceText, minSize = 10.sp, textAlign = TextAlign.Start)
                    }
                    Box(Modifier.size(46.dp).clip(RoundedCornerShape(15.dp)).background(Color(0xFFEBBF44))
                        .clickable(role = Role.Button, onClick = onQuickAdd).semantics { contentDescription = "记一笔" },
                        contentAlignment = Alignment.Center) {
                        Canvas(Modifier.size(14.dp)) {
                            drawLine(Color(0xFF271E12), Offset(0f, center.y), Offset(size.width, center.y), 2.dp.toPx())
                            drawLine(Color(0xFF271E12), Offset(center.x, 0f), Offset(center.x, size.height), 2.dp.toPx())
                        }
                    }
                }
                Spacer(Modifier.height(13.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(5) { i ->
                        val fraction = (((if (motion && budget > 0 && spent != null) progress.value else target) * 5) - i).coerceIn(0f, 1f)
                        Box(Modifier.weight(1f).height(6.5.dp).background(Color(0xFFECE6DC), CircleShape)) {
                            Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(palette.fill, CircleShape))
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                val foot = TextStyle(fontSize = 12.sp, fontFeatureSettings = "tnum")
                val strong = SpanStyle(color = ink, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    val used = spent?.let(Money::formatYuanGrouped) ?: "—"
                    val limit = if (budget > 0) Money.formatYuanGrouped(budget) else "—"
                    val left = androidx.compose.ui.text.buildAnnotatedString {
                        append("已用 ")
                        pushStyle(strong)
                        append(used)
                        pop()
                        append(" / $limit")
                    }
                    EcoAutoMoney("", foot, muted, Modifier.weight(1.15f).testTag("homeSpentAmount"),
                        minSize = 7.sp, textAlign = TextAlign.Start, richValue = left)
                    EcoAutoMoney("剩余日均 ", foot, muted, Modifier.weight(1f).testTag("homeRemainingDaily"),
                        minSize = 7.sp, textAlign = TextAlign.End, suffix = remainingDaily?.takeIf { budget > 0 }?.let(Money::formatYuanGroupedFixed) ?: "—", suffixStyle = strong)
                }
            }
        }
    }
}

private data class PhotoPalette(val top: Color, val bottom: Color, val ink: Color, val fill: Color)
private val palettes = mapOf(
    0 to PhotoPalette(Color(0xFFEFF5EB), Color(0xFFDFEBD9), Color(0xFF4E6F40), Color(0xFF6F945D)),
    25 to PhotoPalette(Color(0xFFFBF1DF), Color(0xFFF0DFC2), Color(0xFF8F5E1A), Color(0xFFD59433)),
    50 to PhotoPalette(Color(0xFFFAF2DF), Color(0xFFEFE0BE), Color(0xFF8A6216), Color(0xFFD89E28)),
    75 to PhotoPalette(Color(0xFFFAECEA), Color(0xFFEED6D4), Color(0xFF8F453E), Color(0xFFC86B61)),
    100 to PhotoPalette(Color(0xFFEBE7EF), Color(0xFFEBE7EF), Color(0xFF685771), Color(0xFFBE4C60)),
)
