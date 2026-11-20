package com.recaitelab.app.ui.prism

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Prism 动效 token。
 *
 * T1 只定义参数；T2 的预览页转场与按压反馈从这里取参数，
 * 避免把 300ms、30% 位移、10% 暗化等魔法数字散落到页面里。
 */
@Immutable
data class PrismMotion(
    /** 名义转场时长，仅用于文档与降级判断；实际运动由下面的弹簧参数驱动。 */
    val pageTransitionMillis: Int = 300,
    /** 页面转场弹簧：临界阻尼，无回弹。 */
    val pageSpringDamping: Float = 1f,
    val pageSpringStiffness: Float = 400f,
    /** 前页联动后退比例（屏宽 30%）与黑色暗化透明度（10%）。 */
    val pageRecedeFraction: Float = 0.30f,
    val pageScrimAlpha: Float = 0.10f,
    /** 统一按压反馈：轻微缩放 + 透明度变化，弹簧过渡；阻尼略高，避免果冻感。 */
    val pressScale: Float = 0.975f,
    val pressAlpha: Float = 0.96f,
    val pressSpringDamping: Float = 0.90f,
    val pressSpringStiffness: Float = 650f,
    /** Dock Tab 专用按压：更深缩小 + 更明显的一次回弹过冲。 */
    val dockPressScale: Float = 0.96f,
    val dockPressSpringDamping: Float = 0.35f,
    val dockPressSpringStiffness: Float = 420f,
    /** Dock 整条按压：轻微放大；与 Tab 自身的缩小叠加，只改绘制不改布局。 */
    val dockContainerPressScale: Float = 1.04f,
    /** Dock 选中图标：轻微放大，避免布局跳动。 */
    val dockSelectedIconScale: Float = 1.12f,
    /** Dock 选中图标弹簧：ULTRA 用更软的参数，切换 Tab 时图标有一次轻微弹性。 */
    val dockSelectionDamping: Float = 0.50f,
    val dockSelectionStiffness: Float = 500f,
    /** Dock 指示器落点弹簧：ULTRA 专用，低阻尼让整条栏落位时有明显的回弹过冲。 */
    val dockLandingDamping: Float = 0.50f,
    val dockLandingStiffness: Float = 400f,
    /** Dock 选中指示器：位置/宽度弹簧；低阻尼产生可见但克制的过冲。 */
    val dockIndicatorDamping: Float = 0.64f,
    val dockIndicatorStiffness: Float = 420f,
    /** Dock 按下 morph：中刚度、低阻尼，让透明 morph 有回弹而不是贴住临界阻尼。 */
    val dockMorphDamping: Float = 0.55f,
    val dockMorphStiffness: Float = 480f,
    /** Dock 长按接管：指示器贴手跟随，临界阻尼 + 高刚度，几乎不拖尾。 */
    val dockDragFollowDamping: Float = 1f,
    val dockDragFollowStiffness: Float = 1000f,
    /** Dock 拖动果冻：速度平滑弹簧，以及 X 拉伸 / Y 压扁的强度系数。 */
    val dockJellyDamping: Float = 0.75f,
    val dockJellyStiffness: Float = 500f,
    val dockJellyStretch: Float = 0.75f,
    val dockJellySquash: Float = 0.25f,
)

val LocalPrismMotion = staticCompositionLocalOf { PrismMotion() }
