package com.recaitelab.app.ui.prism

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.DefaultShadowColor
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.recaitelab.app.domain.model.GlassQuality
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

/** 当前玻璃质量档位；由 RecAIteLABTheme 统一提供。 */
val LocalGlassQuality = staticCompositionLocalOf { GlassQuality.STANDARD }

/**
 * 玻璃表面：
 * - STANDARD：背景模糊 + 半透明 tint + 1dp 高光 + 阴影，低版本由 Haze 自动 scrim 降级；
 * - ULTRA：默认仍是历史的不透明 surfaceHigh，只有显式传 `glassInUltra = true` 的表面
 *   （Prism Dock、对话顶栏/输入区、知识库搜索胶囊）才走玻璃分支；
 *   传入 `refractionBackdrop` 时改用 Backdrop 采样，并在模糊之上叠加一层很弱的 lens 折射
 *   （仅 API 33+；低版本或无 backdrop 时回落到 Haze）；
 * - OFF：不透明 surfaceHigh + 1dp 描边 + 轻阴影。
 *
 * 所有材质参数都带有与历史行为一致的默认值；只有显式传参的调用点（如 ULTRA Dock）
 * 才会偏离 [GlassStyle]。调用方负责把 `hazeSource` 放在该表面背后的内容上；
 * 本 Modifier 不创建模糊层缓存，HazeState 由页面 `remember`，滚动时不会重建。
 *
 * ULTRA 在浅色主题下不加投影：透明胶囊叠在白底上时 8dp 阴影会形成一圈脏灰边。
 */
@Composable
fun Modifier.prismGlassSurface(
    quality: GlassQuality,
    hazeState: HazeState,
    shape: Shape,
    shadowElevation: Dp = GlassStyle.ShadowElevation,
    hazeBackground: Color = Color.Transparent,
    showBorder: Boolean = true,
    shadowAmbientColor: Color = DefaultShadowColor,
    shadowSpotColor: Color = DefaultShadowColor,
    blurRadius: Dp = GlassStyle.BlurRadius,
    tintAlphaLight: Float = GlassStyle.LightTintAlpha,
    tintAlphaDark: Float = GlassStyle.DarkTintAlpha,
    borderWidth: Dp = GlassStyle.BorderWidth,
    glassInUltra: Boolean = false,
    refractionBackdrop: Backdrop? = null,
): Modifier {
    val colors = PrismTheme.colors
    val useGlass = quality == GlassQuality.STANDARD ||
        (quality == GlassQuality.ULTRA && glassInUltra)
    val highlight = Color.White.copy(alpha = if (colors.isDark) 0.20f else 0.60f)

    return if (useGlass) {
        val tintAlpha = if (colors.isDark) tintAlphaDark else tintAlphaLight
        // ULTRA 浅色主题：白底上 8dp 黑影会形成一圈脏灰边；改用更大模糊 + 低透明度，
        // 只向胶囊外侧扩散一层柔和阴影，不压暗内部。
        val ultraLight = quality == GlassQuality.ULTRA && !colors.isDark
        val surfaceElevation = if (ultraLight) GlassStyle.UltraLightShadowElevation else shadowElevation
        val ambient = if (ultraLight) {
            Color.Black.copy(alpha = GlassStyle.UltraLightShadowAmbientAlpha)
        } else {
            shadowAmbientColor
        }
        val spot = if (ultraLight) {
            Color.Black.copy(alpha = GlassStyle.UltraLightShadowSpotAlpha)
        } else {
            shadowSpotColor
        }
        // 只有 ULTRA 的显式玻璃表面才做折射；STANDARD 仍走 Haze，避免改变既有观感。
        val useRefraction = quality == GlassQuality.ULTRA &&
            glassInUltra &&
            refractionBackdrop != null &&
            isRuntimeShaderSupported()
        val style = remember(colors, hazeBackground, blurRadius, tintAlphaLight, tintAlphaDark) {
            HazeStyle(
                // 顶栏/输入区默认不加 surface 白底；Sheet 显式传承托色。
                backgroundColor = hazeBackground,
                // tint 跟随页面底色而不是 surface（surface 更白，会在空内容区形成白色底板）。
                tints = listOf(HazeTint(colors.background.copy(alpha = tintAlpha))),
                blurRadius = blurRadius,
                noiseFactor = GlassStyle.NoiseFactor,
                fallbackTint = HazeTint(colors.background.copy(alpha = GlassStyle.FallbackAlpha)),
            )
        }
        this
            .then(
                if (surfaceElevation > 0.dp) {
                    Modifier.shadow(
                        elevation = surfaceElevation,
                        shape = shape,
                        clip = false,
                        ambientColor = ambient,
                        spotColor = spot,
                    )
                } else {
                    Modifier
                },
            )
            .clip(shape)
            .then(
                if (useRefraction) {
                    Modifier.drawBackdrop(
                        backdrop = refractionBackdrop!!,
                        shape = { shape },
                        effects = {
                            blur(radius = blurRadius.toPx())
                            // 很弱的折射：只让边缘微微扭曲，并带一点色散。
                            lens(
                                refractionHeight = 8.dp.toPx(),
                                refractionAmount = 12.dp.toPx(),
                                depthEffect = true,
                                chromaticAberration = true,
                            )
                        },
                        highlight = null,
                        shadow = null,
                        innerShadow = null,
                        onDrawSurface = {
                            drawRect(colors.background.copy(alpha = tintAlpha))
                        },
                    )
                } else {
                    Modifier.hazeEffect(state = hazeState, style = style)
                },
            )
            .then(
                if (showBorder) {
                    Modifier.border(borderWidth, highlight, shape)
                } else {
                    Modifier
                },
            )
    } else {
        this
            .shadow(elevation = 2.dp, shape = shape, clip = false)
            .clip(shape)
            .background(colors.surfaceHigh)
            .border(GlassStyle.BorderWidth, colors.outlineVariant, shape)
    }
}

/** API 33 起才有可稳定使用的 RuntimeShader；低版本回落 Haze。 */
private fun isRuntimeShaderSupported(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
