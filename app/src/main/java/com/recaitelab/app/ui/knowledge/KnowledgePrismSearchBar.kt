package com.recaitelab.app.ui.knowledge

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.recaitelab.app.R
import com.recaitelab.app.domain.model.GlassQuality
import com.recaitelab.app.ui.prism.GlassStyle
import com.recaitelab.app.ui.prism.PrismDockSpec
import com.recaitelab.app.ui.prism.PrismTheme
import com.recaitelab.app.ui.prism.prismGlassSurface
import dev.chrisbanes.haze.HazeState

/**
 * 知识库悬浮搜索胶囊（仅 Prism Glass）。
 *
 * 与对话页输入框同款玻璃参数：STANDARD 走 surfaceHigh 玻璃，ULTRA 走透明玻璃 + 细描边，
 * 由调用方放在 NavHost 外层，因此可以采样整页内容；ULTRA 额外传入 backdrop 叠加微弱折射。
 */
@Composable
fun PrismKnowledgeSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    quality: GlassQuality,
    hazeState: HazeState,
    backdrop: Backdrop? = null,
    modifier: Modifier = Modifier,
) {
    val colors = PrismTheme.colors
    val shapes = PrismTheme.shapes
    val isUltra = quality == GlassQuality.ULTRA

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .prismGlassSurface(
                quality = quality,
                hazeState = hazeState,
                shape = shapes.pill,
                showBorder = isUltra,
                hazeBackground = if (isUltra) Color.Transparent else colors.surfaceHigh,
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
                refractionBackdrop = backdrop,
            )
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.Search,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = colors.onSurfaceVariant,
        )
        Box(modifier = Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text(
                    text = stringResource(R.string.knowledge_search_hint),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier.fillMaxWidth(),
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                cursorBrush = SolidColor(colors.primary),
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            )
        }
        if (query.isNotEmpty()) {
            IconButton(
                onClick = { onQueryChange("") },
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Clear,
                    contentDescription = stringResource(R.string.knowledge_search_clear),
                    modifier = Modifier.size(18.dp),
                    tint = colors.onSurfaceVariant,
                )
            }
        }
    }
}
