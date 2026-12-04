package com.recaitelab.app.ui.prism

import android.os.Build
import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.emptyBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.shadow.InnerShadow
import com.recaitelab.app.domain.model.GlassQuality
import dev.chrisbanes.haze.HazeState
import kotlin.math.roundToInt

/** Dock 单个 Tab 的图标与文案，由调用方从路由表映射而来。 */
data class PrismDockItem(
    val icon: ImageVector,
    @StringRes val labelRes: Int,
)

/**
 * Prism 玻璃底栏：与内容共用 [HazeState]；选中指示器默认只做 tint。
 *
 * 纯展示组件——不读 NavController / ViewModel，选中态与点击都由调用方决定。
 * 调用方负责外层的对齐与外边距（`align(BottomCenter)` + 左右 20dp + 底部导航栏间距），
 * 本组件只补宽度与固定高度。
 *
 * 层次：64dp 玻璃胶囊（底部对齐）→ 隐藏的 Tab 采样层 → 内容层 → 指示器层
 * （仅 ULTRA 用 zIndex(2f) 压在内容之上；STANDARD/OFF 留在内容之下，避免底色盖住文字）。
 * 指示器的布局始终是 56dp，morph 只通过 graphicsLayer 的等比缩放（1.18×）完成，
 * 保持常态胶囊的宽高比，并以 64dp 玻璃中心为轴放大。
 *
 * P4 的 morph 跟 [dockPressed] 走：按下即可见，不需要拖动；STANDARD/OFF 永远不 morph。
 * 指示器采样三段合成的背景：页面（NavHost）、玻璃胶囊、隐藏的 Tab 行，
 * 因此透明后仍能看到 Tab 图标/文字，并叠加 API 33+ 的 lens 折射。
 */
@Composable
fun PrismDock(
    items: List<PrismDockItem>,
    selectedIndex: Int,
    quality: GlassQuality,
    hazeState: HazeState,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    pageBackdrop: LayerBackdrop? = null,
) {
    val colors = PrismTheme.colors
    val motion = PrismTheme.motion
    val density = LocalDensity.current
    val isUltra = quality == GlassQuality.ULTRA
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val haptic = LocalHapticFeedback.current
    var dockWidthPx by remember { mutableStateOf(0f) }
    var dockPressed by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    var dragOffset by remember { mutableStateOf(0f) }
    var dragMoved by remember { mutableStateOf(false) }
    var pressFollowing by remember { mutableStateOf(false) }
    var strongLanding by remember { mutableStateOf(false) }
    var lastHoveredSlot by remember { mutableStateOf(selectedIndex) }
    var dragVelocityPxPerSec by remember { mutableFloatStateOf(0f) }
    val velocityTracker = remember { VelocityTracker() }

    // 整条 Dock 的按压缩放走通用 press 弹簧；只改绘制，不影响测量与子项命中。
    val pressSpring = spring<Float>(
        dampingRatio = motion.pressSpringDamping,
        stiffness = motion.pressSpringStiffness,
    )
    // 选中图标弹簧：ULTRA 用更软的 landing 参数，切换 Tab 时图标轻微弹性；
    // 其他档位维持原来的 press 弹簧。
    val selectionSpring = if (isUltra) {
        spring<Float>(
            dampingRatio = motion.dockSelectionDamping,
            stiffness = motion.dockSelectionStiffness,
        )
    } else {
        pressSpring
    }
    // 指示器落点：ULTRA 的落点回弹交给整条 Dock（见下方 landingScale），
    // 指示器本身仍使用原来的位置弹簧。
    val dockScale by animateFloatAsState(
        targetValue = if (dockPressed) motion.dockContainerPressScale else 1f,
        animationSpec = pressSpring,
        label = "dockContainerScale",
    )

    // P4：morph 跟按下走，按下即变透明；拖动只负责位移与点击保护。
    // 轻点不额外播放脉冲：只保留按住期间的 morph，松手立刻回落。
    val morphProgress by animateFloatAsState(
        targetValue = if (isUltra && dockPressed) 1f else 0f,
        animationSpec = spring(
            dampingRatio = motion.dockMorphDamping,
            stiffness = motion.dockMorphStiffness,
        ),
        label = "dockMorphProgress",
    )
    // 弹簧过冲到 1 以上时，几何继续放大，但淡出/边框/折射在 [0,1] 内收敛，避免越界值外溢。
    val morphFade = morphProgress.coerceIn(0f, 1f)
    val morphScaleProgress = morphProgress.coerceIn(0f, 1.12f)

    // 槽位按 Dock 实际宽度等分，左右各扣除 Row 的内边距；
    // 不再依赖 Tab 内容 bounds，保证指示器始终落在槽位正中。
    val dockPaddingPx = with(density) { PrismDockSpec.InnerPadding.toPx() }
    // lens 的折射参数先在这里转成 px，避免在 BackdropEffectScope 里依赖密度。
    val refractionHeightPx = with(density) { 10.dp.toPx() }
    val refractionAmountPx = with(density) { 14.dp.toPx() }
    // 采样范围整体向左上偏移，让 lens 里的 Tab 内容跟着挪位。
    val sampleOffsetXPx = with(density) { (-7).dp.toPx() } * morphFade
    val sampleOffsetYPx = with(density) { (-6).dp.toPx() } * morphFade

    val slotWidthPx = slotWidth(dockWidthPx, items.size, dockPaddingPx)
    val baseLeft = indicatorLeftPx(dockWidthPx, items.size, dockPaddingPx, selectedIndex, isRtl)
    val dragRange = dragOffsetRange(selectedIndex, items.size, slotWidthPx, isRtl)

    val animatedSlotWidth by animateFloatAsState(
        targetValue = slotWidthPx,
        animationSpec = spring(
            dampingRatio = motion.dockIndicatorDamping,
            stiffness = motion.dockIndicatorStiffness,
        ),
        label = "dockIndicatorWidth",
    )

    // 水平位置始终是 baseLeft + dragOffset；morph 的横向放大由 graphicsLayer 以中心为轴完成。
    // 按下或拖动时都用更硬更快的跟随弹簧，让指示器贴在手指下方，而不是缓动追赶。
    val indicatorLeft by animateFloatAsState(
        targetValue = baseLeft + dragOffset,
        animationSpec = if (dragging || pressFollowing) {
            spring(
                dampingRatio = motion.dockDragFollowDamping,
                stiffness = motion.dockDragFollowStiffness,
            )
        } else {
            spring(
                dampingRatio = motion.dockIndicatorDamping,
                stiffness = motion.dockIndicatorStiffness,
            )
        },
        label = "dockIndicatorLeft",
    )

    // 选中态变化后清掉临时跟手位移，避免旧偏移残留到下一次点击。
    LaunchedEffect(selectedIndex) {
        dragOffset = 0f
    }

    // ULTRA 落点：整条 Dock 先轻微放大，再用低阻尼 landing 弹簧弹回，形成一次“落地”回弹。
    // 其他档位不触发；切换档位时复位，避免残留缩放。
    val landingScale = remember { Animatable(1f) }
    var lastSelectedIndex by remember { mutableStateOf(selectedIndex) }
    LaunchedEffect(selectedIndex, isUltra) {
        val indexChanged = selectedIndex != lastSelectedIndex
        lastSelectedIndex = selectedIndex
        if (isUltra && indexChanged) {
            // 长按/拖动切换时落点加成更明显；普通轻点维持 1.04。
            val pulseScale = if (strongLanding) 1.06f else 1.04f
            strongLanding = false
            landingScale.snapTo(pulseScale)
            landingScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = motion.dockLandingDamping,
                    stiffness = motion.dockLandingStiffness,
                ),
            )
        } else if (!isUltra) {
            landingScale.snapTo(1f)
        }
    }

    val indicatorColor = when (quality) {
        GlassQuality.STANDARD ->
            colors.primaryContainer.copy(alpha = GlassStyle.IndicatorTintAlpha)

        GlassQuality.ULTRA ->
            colors.primaryContainer.copy(alpha = PrismDockSpec.IndicatorTintAlpha)

        GlassQuality.OFF -> colors.primaryContainer
    }
    // morph 时只淡出底色与边框，不整体降 alpha，免得折射边缘一起消失。
    val morphTint = indicatorColor.copy(alpha = indicatorColor.alpha * (1f - morphFade))
    val borderAlpha = (if (colors.isDark) 0.28f else 0.55f) *
        (0.4f + 0.6f * morphFade)
    val topHighlightAlpha = if (colors.isDark) 0.12f else 0.20f
    val midHighlightAlpha = if (colors.isDark) 0.03f else 0.04f

    // 保持常态 78:56 的胶囊比例：X/Y 用同一个 1.18× 倍率等比放大，不单独拉高。
    val morphScale = 1f + (PrismDockSpec.MorphScale - 1f) * morphScaleProgress

    // 拖动果冻：仅 ULTRA 生效。速度先经弹簧平滑，再转成 X 拉伸 / Y 压扁；
    // 松手后 dragVelocityPxPerSec 归零，形变由同一弹簧回正。
    val jellyVelocity by animateFloatAsState(
        targetValue = if (isUltra && dragging) dragVelocityPxPerSec else 0f,
        animationSpec = spring(
            dampingRatio = motion.dockJellyDamping,
            stiffness = motion.dockJellyStiffness,
        ),
        label = "dockJellyVelocity",
    )
    val velocityNorm = if (slotWidthPx > 0f) {
        (jellyVelocity / slotWidthPx / 10f).coerceIn(-0.2f, 0.2f)
    } else {
        0f
    }
    val jellyScaleX = if (isUltra) {
        (morphScale / (1f - velocityNorm * motion.dockJellyStretch)).coerceIn(0.90f, 1.35f)
    } else {
        morphScale
    }
    val jellyScaleY = if (isUltra) {
        (morphScale * (1f - velocityNorm * motion.dockJellySquash)).coerceIn(0.90f, 1.35f)
    } else {
        morphScale
    }

    val indicatorShape = RoundedCornerShape(percent = 50)
    val indicatorWidthDp = with(density) { animatedSlotWidth.toDp() }

    // 三段背景：页面 + 玻璃胶囊 + 隐藏的 Tab 行；指示器透明后能透出 Tab 内容。
    val glassBackdrop = rememberLayerBackdrop()
    val tabsBackdrop = rememberLayerBackdrop()
    val pageBackdropOrEmpty = remember(pageBackdrop) {
        pageBackdrop ?: emptyBackdrop()
    }
    val combinedBackdrop = rememberCombinedBackdrop(
        pageBackdropOrEmpty,
        glassBackdrop,
        tabsBackdrop,
    )

    val showLens = isUltra &&
        pageBackdrop != null &&
        isRuntimeShaderSupported() &&
        morphFade > 0.01f

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(PrismDockSpec.Height)
            .onSizeChanged { dockWidthPx = it.width.toFloat() }
            // 只观察按下/抬起，不消费事件；放在 Initial pass 保证先于子项点击拿到手势。
            .pointerInput(baseLeft, dragRange, slotWidthPx, dockWidthPx, items.size, isRtl) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val downAt = SystemClock.elapsedRealtime()
                    // 新一轮手势先清掉上一次留下的强回弹标记。
                    strongLanding = false
                    dockPressed = true
                    pressFollowing = true
                    // 新手势开始即解除上一次拖动的点击保护。
                    dragMoved = false
                    // 按下即可跟手：不等长按、不等 slop，指示器立刻接到手指落点。
                    if (slotWidthPx > 0f) {
                        val touchLeft = down.position.x - slotWidthPx / 2f
                        dragOffset = (touchLeft - baseLeft).coerceIn(dragRange)
                    }
                    try {
                        var anyPressed = true
                        while (anyPressed) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            anyPressed = event.changes.any { it.pressed }
                        }
                    } finally {
                        // 长按（或按住超过阈值）再松手时，给落点回弹一次额外加成。
                        if (SystemClock.elapsedRealtime() - downAt >= LONG_PRESS_LANDING_MS) {
                            strongLanding = true
                        }
                        dockPressed = false
                        pressFollowing = false
                        // 松手必须回位：没有拖动时，临时跟手位移清零，指示器吸附回当前选中 Tab；
                        // 拖动路径要等 onDragEnd 先按偏移算出目标槽位，不能提前清零。
                        if (!dragging) {
                            dragOffset = 0f
                        }
                    }
                }
            }
            .pointerInput(selectedIndex, items.size, dockWidthPx, slotWidthPx, isRtl) {
                if (slotWidthPx <= 0f) return@pointerInput
                detectDragGestures(
                    onDragStart = { offset ->
                        // 按下即可跟手：越过触摸 slop 就把指示器接到手指落点，不再等长按计时。
                        val touchLeft = offset.x - slotWidthPx / 2f
                        dragOffset = (touchLeft - baseLeft).coerceIn(dragRange)
                        dragging = true
                        dragMoved = true
                        // 拖动切换一定算“长按”路径，落点回弹给加成。
                        strongLanding = true
                        lastHoveredSlot = slotIndexAt(
                            xPx = offset.x,
                            dockWidthPx = dockWidthPx,
                            count = items.size,
                            paddingPx = dockPaddingPx,
                            rtl = isRtl,
                        )
                        velocityTracker.resetTracking()
                        dragVelocityPxPerSec = 0f
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        dragMoved = true
                        dragOffset = (dragOffset + dragAmount.x).coerceIn(dragRange)
                        velocityTracker.addPosition(
                            change.uptimeMillis,
                            Offset(change.position.x, 0f),
                        )
                        dragVelocityPxPerSec = velocityTracker.calculateVelocity().x
                        val hovered = slotIndexAt(
                            xPx = baseLeft + dragOffset + slotWidthPx / 2f,
                            dockWidthPx = dockWidthPx,
                            count = items.size,
                            paddingPx = dockPaddingPx,
                            rtl = isRtl,
                        )
                        if (hovered != lastHoveredSlot) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            lastHoveredSlot = hovered
                        }
                    },
                    onDragEnd = {
                        val target = slotIndexAt(
                            xPx = baseLeft + dragOffset + slotWidthPx / 2f,
                            dockWidthPx = dockWidthPx,
                            count = items.size,
                            paddingPx = dockPaddingPx,
                            rtl = isRtl,
                        )
                        dragging = false
                        dragOffset = 0f
                        dragVelocityPxPerSec = 0f
                        velocityTracker.resetTracking()
                        // 只在松手时切一次 Tab；拖动过程不触发导航。
                        if (target != selectedIndex) onSelect(target)
                    },
                    onDragCancel = {
                        dragging = false
                        dragOffset = 0f
                        dragVelocityPxPerSec = 0f
                        velocityTracker.resetTracking()
                    },
                )
            }
            // 整条 Dock 按压放大：包住玻璃层与内容，仅视觉效果。
            .graphicsLayer {
                // 按压缩放与 ULTRA 落点回弹叠加：回弹用“增量”叠加，
                // 这样长按/拖动时 Dock 已经处于 1.04 按压态，落点仍能看到一次额外的弹起。
                val containerScale = dockScale + (landingScale.value - 1f)
                scaleX = containerScale
                scaleY = containerScale
            },
    ) {
        // 1) 玻璃胶囊：64dp；layerBackdrop 先记录玻璃绘制，再交给指示器合成。
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(PrismDockSpec.Height)
                .align(Alignment.BottomCenter)
                .layerBackdrop(glassBackdrop)
                .prismGlassSurface(
                    quality = quality,
                    hazeState = hazeState,
                    shape = RoundedCornerShape(percent = 50),
                    // 只有 ULTRA Dock 偏离默认材质；STANDARD/OFF 保持 P1 的默认参数。
                    blurRadius = if (isUltra) PrismDockSpec.BlurRadius else GlassStyle.BlurRadius,
                    tintAlphaLight = if (isUltra) {
                        PrismDockSpec.LightTintAlpha
                    } else {
                        GlassStyle.LightTintAlpha
                    },
                    tintAlphaDark = if (isUltra) {
                        PrismDockSpec.DarkTintAlpha
                    } else {
                        GlassStyle.DarkTintAlpha
                    },
                    glassInUltra = isUltra,
                    refractionBackdrop = pageBackdrop,
                ),
        ) {
            // 顶部高光：仅 ULTRA；位于玻璃层之上、内容之下，只是绘制，不参与命中测试。
            if (isUltra) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .drawWithContent {
                            drawContent()
                            drawRect(
                                brush = Brush.verticalGradient(
                                    0f to Color.White.copy(alpha = topHighlightAlpha),
                                    0.45f to Color.White.copy(alpha = midHighlightAlpha),
                                    1f to Color.Transparent,
                                ),
                            )
                        },
                )
            }
        }

        // 2) 隐藏的 Tab 采样层：与真实内容同布局，alpha=0 不显示、无交互，
        //    只把图标/文字录进 tabsBackdrop，供指示器 lens 采样。
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(PrismDockSpec.Height)
                .align(Alignment.BottomCenter)
                .padding(PrismDockSpec.InnerPadding)
                .clearAndSetSemantics { }
                // 诊断用 0.01f：确认隐藏行到底有没有被 lens 采样；验证后应恢复 0f。
                .alpha(0.01f)
                .layerBackdrop(tabsBackdrop),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEachIndexed { index, item ->
                val selected = index == selectedIndex
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Box(
                            modifier = Modifier.height(32.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = null,
                                modifier = Modifier
                                    .size(PrismDockSpec.IconSize)
                                    .graphicsLayer {
                                        val scale = if (selected) {
                                            motion.dockSelectedIconScale
                                        } else {
                                            1f
                                        }
                                        scaleX = scale
                                        scaleY = scale
                                    },
                                tint = if (selected) colors.primary else colors.onSurfaceVariant,
                            )
                        }
                        Text(
                            text = stringResource(item.labelRes),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) colors.onSurface else colors.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        // 3) 指示器层：布局始终 56dp，morph 只走 graphicsLayer 的等比中心缩放。
        // 64dp 胶囊中心 = 32dp；56dp 指示器顶边 = (64-56)/2 = 4dp；
        // CenterStart 让中心恒为 32dp，1.18× 放大后约 92×66dp，上下各溢出约 1dp。
        if (animatedSlotWidth > 0f && dockWidthPx > 0f) {
            if (showLens) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .offset {
                            IntOffset(
                                x = indicatorLeft.roundToInt(),
                                y = 0,
                            )
                        }
                        .width(indicatorWidthDp)
                        .height(PrismDockSpec.IndicatorHeight)
                        // 指示器画在真实内容之上，避免 lens 采样与真实 Tab 叠成双重影像。
                        .zIndex(2f)
                        .graphicsLayer {
                            transformOrigin = TransformOrigin.Center
                            // 果冻形变只在 ULTRA 叠加；STANDARD/OFF 仍是纯 morphScale（=1）。
                            scaleX = jellyScaleX
                            scaleY = jellyScaleY
                        }
                        // 不透明底：盖住下面的真实 Tab，lens 只显示自己采到的副本，避免重影。
                        .clip(indicatorShape)
                        .background(colors.background)
                        .drawBackdrop(
                            backdrop = combinedBackdrop,
                            shape = { indicatorShape },
                            effects = {
                                lens(
                                    refractionHeight = refractionHeightPx * morphFade,
                                    refractionAmount = refractionAmountPx * morphFade,
                                    depthEffect = true,
                                    chromaticAberration = true,
                                )
                            },
                            highlight = null,
                            shadow = null,
                            innerShadow = {
                                InnerShadow(
                                    radius = 8.dp * morphFade,
                                    color = Color.Black,
                                    alpha = 0.25f * morphFade,
                                )
                            },
                            onDrawSurface = {
                                drawRect(morphTint)
                                drawRect(Color.Black.copy(alpha = 0.03f * morphFade))
                            },
                            // 采样内容整体向左上平移；底色与边框不跟着动。
                            onDrawBackdrop = { drawBackdropContent ->
                                translate(
                                    left = sampleOffsetXPx,
                                    top = sampleOffsetYPx,
                                ) {
                                    drawBackdropContent()
                                }
                            },
                            onDrawFront = {
                                drawRoundRect(
                                    color = Color.White.copy(alpha = borderAlpha),
                                    style = Stroke(width = 1.dp.toPx()),
                                    cornerRadius = CornerRadius(size.height / 2f),
                                )
                            },
                        ),
                )
            } else {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .offset {
                            IntOffset(
                                x = indicatorLeft.roundToInt(),
                                y = 0,
                            )
                        }
                        .width(indicatorWidthDp)
                        .height(PrismDockSpec.IndicatorHeight)
                        // ULTRA 的指示器盖住真实 Tab（lens 自行采样，避免重影）；
                        // STANDARD/OFF 只有一层底色，必须留在内容层下面，否则会盖住 Tab 文字。
                        .then(
                            if (isUltra) {
                                Modifier.zIndex(2f)
                            } else {
                                Modifier
                            },
                        )
                        .graphicsLayer {
                            transformOrigin = TransformOrigin.Center
                            // 果冻形变只在 ULTRA 叠加；STANDARD/OFF 仍是纯 morphScale（=1）。
                            scaleX = jellyScaleX
                            scaleY = jellyScaleY
                        }
                        .clip(indicatorShape)
                        .background(morphTint)
                        .then(
                            if (isUltra) {
                                Modifier.border(
                                    width = 1.dp,
                                    color = Color.White.copy(alpha = borderAlpha),
                                    shape = indicatorShape,
                                )
                            } else {
                                Modifier
                            },
                        )
                        // API < 33：没有 lens，但保留几何 morph、底色淡出与近似的内阴影。
                        .drawWithContent {
                            drawContent()
                            if (isUltra && morphFade > 0.01f) {
                                drawRoundRect(
                                    brush = Brush.verticalGradient(
                                        0f to Color.Black.copy(alpha = 0.10f * morphFade),
                                        0.5f to Color.Transparent,
                                        1f to Color.Black.copy(alpha = 0.06f * morphFade),
                                    ),
                                    style = Stroke(width = 8.dp.toPx() * morphFade),
                                    cornerRadius = CornerRadius(size.height / 2f),
                                )
                            }
                        },
                )
            }
        }

        // 4) 内容层：声明在最后；ULTRA 的指示器有 zIndex(2f) 会压在上面，STANDARD/OFF 则保持在下面。
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(PrismDockSpec.Height)
                .align(Alignment.BottomCenter)
                .padding(PrismDockSpec.InnerPadding),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEachIndexed { index, item ->
                val selected = index == selectedIndex
                val iconScale by animateFloatAsState(
                    targetValue = if (selected) motion.dockSelectedIconScale else 1f,
                    animationSpec = selectionSpring,
                    label = "dockIconScale$index",
                )
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .prismPressFeedback(
                            emphasized = true,
                            // 拖动中与拖动刚结束都不触发点击，避免松手后多切一次。
                            onClick = { if (!selected && !dragging && !dragMoved) onSelect(index) },
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Box(
                            modifier = Modifier.height(32.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = null,
                                modifier = Modifier
                                    .size(PrismDockSpec.IconSize)
                                    // 只缩放绘制，24dp 尺寸与 32dp 图标盒保持不变。
                                    .graphicsLayer {
                                        scaleX = iconScale
                                        scaleY = iconScale
                                    },
                                tint = if (selected) colors.primary else colors.onSurfaceVariant,
                            )
                        }
                        Text(
                            text = stringResource(item.labelRes),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) colors.onSurface else colors.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

/** API 33 起才有可稳定使用的 RuntimeShader；低版本只走几何/淡出降级。 */
private fun isRuntimeShaderSupported(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

/** 按住超过该时长（毫秒）再松手，落点回弹按“长按/拖动”路径处理，幅度更大。 */
private const val LONG_PRESS_LANDING_MS = 250L
