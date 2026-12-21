package io.legado.app.ui.book.read

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.legado.app.R
import io.legado.app.data.entities.Book
import io.legado.app.feature.reader.core.random.RandomRoamFadeEffect
import io.legado.app.feature.reader.core.random.RandomRoamPadAction
import io.legado.app.feature.reader.core.random.RandomRoamPadAppearance
import io.legado.app.feature.reader.core.random.RandomRoamPadLayout
import io.legado.app.feature.reader.core.random.RandomRoamStop
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.math.roundToInt
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 浮窗左上角在安全区可用空间里的归一化位置，`0..1`。 */
internal data class RandomRoamPadPosition(val x: Float, val y: Float)

internal object RandomRoamPadDefaults {
    val Cell = 48.dp
    val InfoHeight = 48.dp
    val Handle = 16.dp
    const val Columns = 3
    const val ActionRows = 3
    val Margin = 12.dp
    val Corner = 20.dp
    val Width: Dp = Handle + Cell * Columns
    val Height: Dp = InfoHeight + Cell * ActionRows

    /** 半透明深色底：在浅色正文和深色正文上都能保证白色图标/文字的对比度。 */
    val Background = Color(0xB8000000)
}

/**
 * 随机漫游浮窗。
 *
 * 第一行是固定信息行（书名/进度/页数/章节），下面 3×3 是用户可编辑的动作格。
 * 左侧拖动把手贯穿整块浮窗；整块浮窗都是拖动面，按钮点击与拖动由 Compose 的触摸溢出
 * （touch slop）自然区分。
 */
@Composable
internal fun RandomRoamPad(
    state: RandomRoamUiState,
    book: Book?,
    readerState: ReadBookUiState,
    seekState: ReadSeekUiState,
    eyeProtectionActive: Boolean,
    position: RandomRoamPadPosition,
    freeWidth: Dp,
    freeHeight: Dp,
    onPositionChange: (RandomRoamPadPosition) -> Unit,
    onPositionSettled: (RandomRoamPadPosition) -> Unit,
    onIntent: (ReadBookIntent) -> Unit,
    onClose: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenScope: () -> Unit,
    onResetPosition: () -> Unit,
) {
    val currentPosition by rememberUpdatedState(position)
    val currentOnPositionChange by rememberUpdatedState(onPositionChange)
    val currentOnPositionSettled by rememberUpdatedState(onPositionSettled)
    val density = LocalDensity.current
    val freeWidthPx = with(density) { freeWidth.toPx() }
    val freeHeightPx = with(density) { freeHeight.toPx() }
    val context = LocalContext.current
    val appearance = state.padAppearance
    var fadeReason by remember { mutableStateOf<PadFadeReason?>(null) }
    var interactionTick by remember { mutableIntStateOf(0) }
    // 长按拖动收缩后的图标时临时恢复不透明度，松手后按防遮挡设置淡回。
    var dragRevealed by remember { mutableStateOf(false) }
    // 拖动期间暂停防遮挡计时，避免拖久了浮窗在手指下收缩、丢失落点。
    var dragging by remember { mutableStateOf(false) }
    // 收缩动画结束后把动作格移出组合：透明但可点击的按钮不能继续拦截正文手势。
    var padContentVisible by remember { mutableStateOf(true) }

    // 自动防遮挡：浮窗显示后开始计时，任何触摸都会重置倒计时。
    LaunchedEffect(interactionTick, appearance, dragging) {
        if (!appearance.autoBlockEnabled || dragging) return@LaunchedEffect
        delay(appearance.startDelaySeconds * 1000L)
        // 直接防遮或已恢复时，不覆盖当前状态。
        if (fadeReason == null) fadeReason = PadFadeReason.Auto
    }
    // 跨书后新页面重新出现时保持正常透明度，不继承上一本书的防遮挡状态。
    // 同时重启防遮挡倒计时，否则新书可能沿用上一本已经走完的计时。
    LaunchedEffect(book?.bookUrl) {
        fadeReason = null
        padContentVisible = true
        interactionTick++
    }

    val idle = fadeReason != null
    val direct = fadeReason == PadFadeReason.Direct
    val blockTarget = appearance.resolveBlockState(manual = direct)
    val collapsed = idle && blockTarget.collapsed
    val padAlpha = remember { Animatable(1f) }
    val padScale = remember { Animatable(1f) }
    val iconAlpha = remember { Animatable(0f) }
    val iconScale = remember { Animatable(RandomRoamPadAppearance.IconRestScale) }

    // 变透明和收缩同时开始、各管各的属性：收缩独占整块浮窗的 alpha 与缩放，
    // 变透明只负责最终可见面的 alpha，避免两个动画抢同一个 Animatable。
    // 默认忽略系统「动画程序时长缩放」，否则系统关闭动画时秒数会被压成瞬时。
    LaunchedEffect(fadeReason, appearance, dragRevealed) {
        val reason = fadeReason
        val isDirect = reason == PadFadeReason.Direct
        val target = appearance.resolveBlockState(manual = isDirect)
        val fadeEnabled = if (isDirect) appearance.manualFadeEnabled else appearance.autoFadeEnabled
        val fadeEffect = if (isDirect) {
            RandomRoamFadeEffect.Instant
        } else {
            appearance.autoFadeEffect
        }
        val fadeSeconds = if (isDirect) 0 else appearance.autoFadeDurationSeconds
        val collapseEffect = if (isDirect) {
            RandomRoamFadeEffect.Instant
        } else {
            appearance.autoCollapseEffect
        }
        val collapseSeconds = if (isDirect) 0 else appearance.autoCollapseDurationSeconds
        val durationScale = if (appearance.ignoreSystemMotionScale) {
            FixedMotionDurationScale
        } else {
            EmptyCoroutineContext
        }
        withContext(durationScale) {
            if (reason == null) {
                coroutineScope {
                    launch { padAlpha.animateTo(1f, tween(RestoreMillis)) }
                    launch { padScale.animateTo(1f, tween(RestoreMillis)) }
                    launch { iconAlpha.animateTo(0f, tween(RestoreMillis)) }
                    launch {
                        iconScale.animateTo(
                            RandomRoamPadAppearance.IconRestScale,
                            tween(RestoreMillis),
                        )
                    }
                }
                // 恢复显示：动作格重新进入组合。
                padContentVisible = true
            } else if (target.collapsed) {
                // 收缩/整块淡出与图标淡入各自独立计时。等整组动画结束会多等图标
                // 淡入（默认 3 秒），这段透明时间动作格仍能点击。
                launch {
                    coroutineScope {
                        launch { padAlpha.animateBlock(0f, collapseEffect, collapseSeconds) }
                        launch {
                            padScale.animateBlock(
                                RandomRoamPadAppearance.CollapsedScale,
                                collapseEffect,
                                collapseSeconds,
                            )
                        }
                        launch { iconScale.animateBlock(1f, collapseEffect, collapseSeconds) }
                    }
                    // 浮窗已透明并缩成图标：立即移除动作格，透明热区不再拦截阅读手势。
                    padContentVisible = false
                }
                launch {
                    when {
                        dragRevealed -> iconAlpha.animateTo(1f, tween(RevealMillis))
                        fadeEnabled ->
                            iconAlpha.animateBlock(target.iconAlpha, fadeEffect, fadeSeconds)

                        else -> iconAlpha.snapTo(target.iconAlpha)
                    }
                }
            } else {
                coroutineScope {
                    launch {
                        if (fadeEnabled) {
                            padAlpha.animateBlock(target.padAlpha, fadeEffect, fadeSeconds)
                        } else {
                            padAlpha.snapTo(target.padAlpha)
                        }
                    }
                    launch { padScale.animateTo(1f, tween(RestoreMillis)) }
                    launch { iconAlpha.animateTo(0f, tween(RestoreMillis)) }
                    launch {
                        iconScale.animateTo(
                            RandomRoamPadAppearance.IconRestScale,
                            tween(RestoreMillis),
                        )
                    }
                }
                // 只淡出不收缩时动作格保持可用；若外观被外部改回展开也能恢复。
                padContentVisible = true
            }
        }
    }

    val dragLabel = stringResource(R.string.random_roam_drag_handle)
    val resetLabel = stringResource(R.string.random_roam_reset_position)
    val actionDefs = remember(
        readerState,
        eyeProtectionActive,
        state.busy,
        state.scope,
        state.entries,
        state.cursor,
        book?.bookUrl,
    ) {
        buildRandomRoamPadActionDefs(
            context = context,
            readerState = readerState,
            eyeProtectionActive = eyeProtectionActive,
            roamState = state,
            book = book,
            onIntent = onIntent,
            onClose = onClose,
            onOpenHistory = onOpenHistory,
            onOpenSettings = onOpenSettings,
            onOpenScope = onOpenScope,
            onDirectBlock = {
                fadeReason = PadFadeReason.Direct
                interactionTick++
            },
        )
    }

    val expandPad: () -> Unit = {
        fadeReason = null
        padContentVisible = true
        interactionTick++
    }

    val padTouchModifier = if (padContentVisible) {
        Modifier
            // 只观察按下事件，不消费：任何触摸都取消淡出倒计时。
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.any { it.changedToDown() }) {
                            fadeReason = null
                            interactionTick++
                        }
                    }
                }
            }
            .pointerInput(freeWidthPx, freeHeightPx) {
                // 拖动过程中用局部变量累计位置：状态更新到组合还要一帧，直接读 currentPosition
                // 会在松手时把最后一段位移丢掉。
                var dragged = currentPosition
                detectDragGestures(
                    onDragStart = {
                        dragged = currentPosition
                        dragging = true
                    },
                    onDragCancel = {
                        dragging = false
                        currentOnPositionSettled(dragged)
                        interactionTick++
                    },
                    onDragEnd = {
                        dragging = false
                        currentOnPositionSettled(dragged)
                        interactionTick++
                    },
                ) { change, dragAmount ->
                    change.consume()
                    val nextX = if (freeWidthPx > 0f) {
                        (dragged.x + dragAmount.x / freeWidthPx).coerceIn(0f, 1f)
                    } else {
                        dragged.x
                    }
                    val nextY = if (freeHeightPx > 0f) {
                        (dragged.y + dragAmount.y / freeHeightPx).coerceIn(0f, 1f)
                    } else {
                        dragged.y
                    }
                    dragged = RandomRoamPadPosition(nextX, nextY)
                    currentOnPositionChange(dragged)
                }
            }
    } else {
        Modifier
    }

    Box(
        modifier = Modifier
            .offset {
                IntOffset(
                    (position.x * freeWidthPx).roundToInt(),
                    (position.y * freeHeightPx).roundToInt(),
                )
            }
            .size(RandomRoamPadDefaults.Width, RandomRoamPadDefaults.Height),
    ) {
        Box(
            modifier = Modifier
                .size(RandomRoamPadDefaults.Width, RandomRoamPadDefaults.Height)
                .graphicsLayer {
                    alpha = padAlpha.value
                    scaleX = padScale.value
                    scaleY = padScale.value
                }
                .shadow(12.dp, RoundedCornerShape(RandomRoamPadDefaults.Corner))
                .clip(RoundedCornerShape(RandomRoamPadDefaults.Corner))
                .background(RandomRoamPadDefaults.Background)
                .semantics {
                    if (collapsed) hideFromAccessibility()
                    contentDescription = dragLabel
                    customActions = listOf(
                        CustomAccessibilityAction(resetLabel) {
                            onResetPosition()
                            true
                        },
                    )
                }
                .then(padTouchModifier),
        ) {
            // 收缩后动作格必须离开组合；仅 alpha=0 时按钮仍会拦截触摸。
            if (padContentVisible) Row(Modifier.fillMaxSize()) {
                DragHandle()
                Column(Modifier.weight(1f)) {
                    InfoRow(
                        book = book,
                        readerState = readerState,
                        seekState = seekState,
                        busy = state.busy,
                    )
                    repeat(RandomRoamPadLayout.Rows) { row ->
                        Row(Modifier.height(RandomRoamPadDefaults.Cell)) {
                            repeat(RandomRoamPadLayout.Columns) { column ->
                                val action = state.padLayout.actionAt(
                                    row * RandomRoamPadLayout.Columns + column,
                                )
                                val def = action?.let(actionDefs::get)
                                if (def == null) {
                                    Spacer(Modifier.size(RandomRoamPadDefaults.Cell))
                                } else {
                                    PadCell(
                                        def = def.copy(
                                            onClick = {
                                                if (action != RandomRoamPadAction.DirectBlock) {
                                                    fadeReason = null
                                                    interactionTick++
                                                }
                                                def.onClick()
                                            },
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        if (collapsed) {
            val iconDragModifier = Modifier.pointerInput(freeWidthPx, freeHeightPx) {
                var dragged = currentPosition
                detectDragGesturesAfterLongPress(
                    onDragStart = {
                        dragged = currentPosition
                        dragRevealed = true
                    },
                    onDragEnd = {
                        currentOnPositionSettled(dragged)
                        dragRevealed = false
                    },
                    onDragCancel = {
                        currentOnPositionSettled(dragged)
                        dragRevealed = false
                    },
                ) { change, dragAmount ->
                    change.consume()
                    val nextX = if (freeWidthPx > 0f) {
                        (dragged.x + dragAmount.x / freeWidthPx).coerceIn(0f, 1f)
                    } else {
                        dragged.x
                    }
                    val nextY = if (freeHeightPx > 0f) {
                        (dragged.y + dragAmount.y / freeHeightPx).coerceIn(0f, 1f)
                    } else {
                        dragged.y
                    }
                    dragged = RandomRoamPadPosition(nextX, nextY)
                    currentOnPositionChange(dragged)
                }
            }
            RandomRoamPadIconButton(
                modifier = Modifier
                    .align(Alignment.Center)
                    .graphicsLayer {
                        alpha = iconAlpha.value
                        scaleX = iconScale.value
                        scaleY = iconScale.value
                    },
                dragModifier = iconDragModifier,
                onClick = expandPad,
            )
        }
    }
}

private enum class PadFadeReason { Auto, Direct }

private const val RestoreMillis = 120
private const val RevealMillis = 120

/** 按效果播放：渐变走配置时长，瞬时直接落到终态。 */
private suspend fun Animatable<Float, AnimationVector1D>.animateBlock(
    target: Float,
    effect: RandomRoamFadeEffect,
    seconds: Int,
) {
    if (effect == RandomRoamFadeEffect.Instant) {
        snapTo(target)
    } else {
        animateTo(target, tween(seconds * 1000))
    }
}

/** 固定 1x 时长缩放：浮窗淡出按自身设置播放，不受系统「动画程序时长缩放」影响。 */
private object FixedMotionDurationScale : MotionDurationScale {
    override val scaleFactor: Float = 1f
}

/** 收缩态：只保留一个随机图标，点一下展开完整浮窗，长按可拖动。 */
@Composable
private fun RandomRoamPadIconButton(
    modifier: Modifier = Modifier,
    dragModifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val label = stringResource(R.string.random_roam_expand_pad)
    Box(
        modifier = modifier
            .size(48.dp)
            .shadow(8.dp, CircleShape)
            .clip(CircleShape)
            .background(RandomRoamPadDefaults.Background)
            .clickable(role = Role.Button, onClick = onClick)
            .then(dragModifier)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Default.Casino,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun DragHandle() {
    Box(
        modifier = Modifier
            .width(RandomRoamPadDefaults.Handle)
            .fillMaxHeight()
            .background(
                color = Color.White.copy(alpha = 0.08f),
                shape = RoundedCornerShape(
                    topStart = RandomRoamPadDefaults.Corner,
                    bottomStart = RandomRoamPadDefaults.Corner,
                ),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Default.DragHandle,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.6f),
            modifier = Modifier
                .rotate(90f)
                .size(16.dp),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PadCell(def: RandomRoamPadActionDef) {
    val interactionSource = remember { MutableInteractionSource() }
    Column(
        modifier = Modifier
            .size(RandomRoamPadDefaults.Cell)
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(
                enabled = def.enabled,
                role = Role.Button,
                interactionSource = interactionSource,
                indication = ripple(color = Color.White.copy(alpha = 0.24f)),
                onClick = def.onClick,
                onLongClickLabel = def.longClickLabel,
                onLongClick = def.onLongClick,
            )
            .semantics(mergeDescendants = true) {
                contentDescription = def.contentDescription
            }
            .padding(horizontal = 2.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = def.icon,
            contentDescription = null,
            tint = when {
                !def.enabled -> Color.White.copy(alpha = 0.38f)
                def.active -> Color(0xFF9BD8FF)
                else -> Color.White
            },
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = def.label,
            color = when {
                !def.enabled -> Color.White.copy(alpha = 0.38f)
                def.active -> Color(0xFF9BD8FF)
                else -> Color.White.copy(alpha = 0.92f)
            },
            fontSize = 9.sp,
            lineHeight = 10.sp,
            maxLines = 1,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun InfoRow(
    book: Book?,
    readerState: ReadBookUiState,
    seekState: ReadSeekUiState,
    busy: Boolean,
) {
    val bookName = book?.name?.takeIf { it.isNotBlank() }
        ?: readerState.bookName.takeIf { it.isNotBlank() }
        ?: stringResource(R.string.random_roam)
    val chapterIndex = readerState.durChapterIndex.coerceAtLeast(0)
    val chapterCount = readerState.chapterSize
    // 切章后 250ms 内分页快照可能还是上一章；只显示属于当前章的页码。
    val pageMatchesChapter = seekState.chapterPageChapterIndex == readerState.durChapterIndex
    val pageIndex = if (pageMatchesChapter) seekState.chapterPageIndex else 0
    val pageCount = if (pageMatchesChapter) seekState.chapterPageCount else 0
    val percent = if (chapterCount > 0) {
        val pageFraction = if (pageCount > 0) {
            (pageIndex + 1).toFloat() / pageCount
        } else {
            1f
        }
        (((chapterIndex + pageFraction) / chapterCount) * 100f)
            .roundToInt()
            .coerceIn(0, 100)
    } else {
        0
    }
    val chapterTitle = readerState.chapterName
    val chapterLabel = when {
        chapterTitle.isNotBlank() -> stringResource(
            R.string.random_roam_info_chapter,
            chapterIndex + 1,
            chapterTitle,
        )

        chapterIndex >= 0 -> stringResource(R.string.random_roam_chapter_format, chapterIndex + 1)
        else -> stringResource(R.string.random_roam_status_empty)
    }
    val pageLabel = if (pageCount > 0) {
        stringResource(R.string.random_roam_info_page, pageIndex + 1, pageCount)
    } else {
        stringResource(R.string.random_roam_status_empty)
    }
    val line2 = if (busy) {
        stringResource(R.string.random_roam_busy)
    } else {
        stringResource(R.string.random_roam_info_line, percent, pageLabel, chapterLabel)
    }
    val description = "$bookName, $line2"
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(RandomRoamPadDefaults.InfoHeight)
            .background(Color.White.copy(alpha = 0.04f))
            .padding(horizontal = 8.dp, vertical = 5.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = description
            },
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = bookName,
            color = Color.White.copy(alpha = 0.92f),
            fontSize = 9.sp,
            lineHeight = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = line2,
            color = Color.White.copy(alpha = 0.68f),
            fontSize = 8.sp,
            lineHeight = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 历史/按钮上用章名而不是仅章号；章名缺失时退回「第 N 章」。 */
@Composable
internal fun RandomRoamStop.displayTitle(): String =
    chapterTitle.ifBlank {
        stringResource(R.string.random_roam_chapter_format, chapterIndex + 1)
    }
