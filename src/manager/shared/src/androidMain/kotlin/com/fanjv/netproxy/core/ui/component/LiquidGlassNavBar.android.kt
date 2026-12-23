package com.fanjv.netproxy.core.ui.component

import android.graphics.Color as AndroidColor
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected as semanticSelected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fanjv.netproxy.feature.theme.presentation.GlassBlurStyle
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.NavigationItem
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * 基于 QWEA0/Liquid-Glass-Android 透镜光学模型实现的 Apple 风格液态玻璃底栏（Android 13+ / API 33+）。
 * 使用单个 AGSL RuntimeShader 完成圆角胶囊 SDF、双形状液态融合（sminPoly）、
 * 引力透镜式边缘折射、三通道物理色散、非线性 Vibrancy 饱和度、逐像素自适应亮度染色与双瓣菲涅尔镜面高光。
 */
internal actual fun platformSupportsLiquidGlassLens(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

@Composable
internal actual fun PlatformLiquidGlassNavBar(
    items: List<NavigationItem>,
    selected: Int,
    onSelect: (Int) -> Unit,
    backdrop: LayerBackdrop?,
    glassConfig: GlassNavConfig,
    modifier: Modifier,
) {
    val backdropState = LocalLiquidGlassBackdrop.current
    if (
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        glassConfig.style == GlassBlurStyle.OFF ||
        backdropState == null ||
        items.isEmpty()
    ) {
        val activeBackdrop = if (glassConfig.style == GlassBlurStyle.OFF) null else backdrop
        GlassNavigationBar(
            items = items.map { GlassNavigationItem(it.icon, it.label, it.label) },
            selectedIndex = selected,
            onSelect = onSelect,
            backdrop = activeBackdrop,
            modifier = modifier,
        )
        return
    }
    AppleLiquidGlassNavBarApi33(
        items = items,
        selected = selected,
        onSelect = onSelect,
        backdropState = backdropState,
        glassConfig = glassConfig,
        modifier = modifier,
    )
}

private const val APPLE_LIQUID_GLASS_AGSL = """
    uniform shader content;
    uniform float  margin;
    uniform float2 viewSize;
    uniform float4 shape1;
    uniform float4 radii1;
    uniform float4 shape2;
    uniform float  radius2;
    uniform float  blendK;
    uniform float  bevel;
    uniform float  refractPx;
    uniform float  falloff;
    uniform float  rimSoft;
    uniform float2 sampleLo;
    uniform float2 sampleHi;
    uniform float  dispersion;
    uniform float2 lightDir;
    uniform float  specStrength;
    uniform float  rimBandMax;
    uniform float4 tintColor;
    uniform float  adaptiveTint;
    uniform float4 glassTint;
    uniform float  dimAmount;
    uniform float  satFactor;
    uniform float  press;
    uniform float2 touchPos;
    uniform float  touchAmp;

    float sdRoundedBox(float2 p, float2 b, float r) {
        float2 q = abs(p) - b + r;
        return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - r;
    }

    float sdRoundedBox4(float2 p, float2 b, float4 r) {
        float rx = (p.x > 0.0) ? ((p.y > 0.0) ? r.z : r.y) : ((p.y > 0.0) ? r.w : r.x);
        float2 q = abs(p) - b + rx;
        return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - rx;
    }

    float sminPoly(float a, float b, float k) {
        float h = clamp(0.5 + 0.5 * (b - a) / k, 0.0, 1.0);
        return mix(b, a, h) - k * h * (1.0 - h);
    }

    float lensSDF(float2 p) {
        float d = sdRoundedBox4(p - shape1.xy, shape1.zw, radii1);
        if (shape2.z > 0.5) {
            float d2 = sdRoundedBox(p - shape2.xy, shape2.zw, radius2);
            if (blendK > 0.5) {
                d = sminPoly(d, d2, blendK);
            } else {
                d = min(d, d2);
            }
        }
        return d;
    }

    half4 main(float2 coord) {
        float2 p = coord - float2(margin, margin);
        if (p.x < 0.0 || p.y < 0.0 || p.x > viewSize.x || p.y > viewSize.y) {
            return half4(0.0);
        }
        float d = lensSDF(p);
        float cov = clamp(0.5 - d / 1.5, 0.0, 1.0);
        if (cov <= 0.004) {
            return half4(0.0);
        }

        float2 n = float2(
            lensSDF(p + float2(1.0, 0.0)) - lensSDF(p - float2(1.0, 0.0)),
            lensSDF(p + float2(0.0, 1.0)) - lensSDF(p - float2(0.0, 1.0))
        );
        float nLen = length(n);
        if (nLen > 0.0001) {
            n = n / nLen;
        } else {
            n = float2(0.0, -1.0);
        }

        float t = clamp(-d / max(bevel, 1.0), 0.0, 1.0);
        float edge = 1.0 - t;
        float slope;
        if (falloff > 0.001) {
            float gB = pow(5.0, -falloff);
            slope = (pow(1.0 + 4.0 * t, -falloff) - gB) / (1.0 - gB);
        } else {
            slope = edge * edge;
        }

        float refr = refractPx * (1.0 + 0.55 * press);
        float2 offset = n * (-slope * refr);

        if (touchAmp > 0.001) {
            float2 tp = p - touchPos;
            float tr = length(tp);
            float sigma = max(shape1.w, 1.0) * 1.4;
            float bump = touchAmp * exp(-(tr * tr) / (sigma * sigma * 0.45));
            if (tr > 1.0) {
                offset -= (tp / tr) * (bump * refr * 0.45);
            }
        }

        float2 cR = clamp(coord + offset * (1.0 - dispersion * slope), sampleLo, sampleHi);
        float2 cG = clamp(coord + offset, sampleLo, sampleHi);
        float2 cB = clamp(coord + offset * (1.0 + dispersion * slope), sampleLo, sampleHi);

        float3 col;
        if (rimSoft > 0.01 && slope > 0.001) {
            float2 sm = n * (rimSoft * slope);
            float2 cR1 = clamp(cR - sm, sampleLo, sampleHi);
            float2 cR2 = clamp(cR + sm, sampleLo, sampleHi);
            float2 cG1 = clamp(cG - sm, sampleLo, sampleHi);
            float2 cG2 = clamp(cG + sm, sampleLo, sampleHi);
            float2 cB1 = clamp(cB - sm, sampleLo, sampleHi);
            float2 cB2 = clamp(cB + sm, sampleLo, sampleHi);
            col = float3(
                (content.eval(cR).r + content.eval(cR1).r + content.eval(cR2).r) / 3.0,
                (content.eval(cG).g + content.eval(cG1).g + content.eval(cG2).g) / 3.0,
                (content.eval(cB).b + content.eval(cB1).b + content.eval(cB2).b) / 3.0
            );
        } else {
            col = float3(content.eval(cR).r, content.eval(cG).g, content.eval(cB).b);
        }

        float lum = dot(col, float3(0.2126, 0.7152, 0.0722));
        if (satFactor <= 1.0) {
            col = mix(float3(lum), col, satFactor);
        } else {
            float satNow = max(col.r, max(col.g, col.b)) - min(col.r, min(col.g, col.b));
            float room = 1.0 - smoothstep(0.2, 0.85, satNow);
            float hl = 1.0 - smoothstep(0.75, 0.98, lum);
            float amount = 1.0 + (satFactor - 1.0) * mix(0.3, 1.0, room * hl);
            col = clamp(mix(float3(lum), col, amount), float3(0.0), float3(1.0));
        }

        if (adaptiveTint > 0.5) {
            float lumT = dot(col, float3(0.2126, 0.7152, 0.0722));
            float e = smoothstep(0.35, 0.75, lumT);
            col = mix(col, float3(1.0 - e), 0.14 + 0.08 * e);
        } else {
            col = mix(col, tintColor.rgb, tintColor.a);
        }
        col = col * (1.0 - dimAmount);

        if (glassTint.a > 0.002) {
            float lumTint = dot(col, float3(0.2126, 0.7152, 0.0722));
            float3 absorbed = col * mix(float3(1.0), glassTint.rgb, 0.85);
            float3 scattered = glassTint.rgb * (0.38 * (1.0 - lumTint));
            col = mix(col, clamp(absorbed + scattered, float3(0.0), float3(1.0)), glassTint.a);
        }

        float facing = dot(n, -lightDir);
        float lobeF = pow(max(facing, 0.0), 4.5);
        float lobeB = pow(max(-facing, 0.0), 4.5);

        float bandW = clamp(bevel * 0.3, 2.0, rimBandMax);
        float glowIn = clamp((-d - 1.0) / 2.0, 0.0, 1.0);
        float glow = glowIn * pow(clamp(1.0 - (-d - 3.0) / bandW, 0.0, 1.0), 1.5) * cov;
        float hair = clamp(1.0 - abs(d + 1.0) / 2.0, 0.0, 1.0) * cov;
        float spec = (hair * 0.72 * (lobeF + lobeB) + glow * 0.12 * lobeF)
                     * specStrength * (1.0 - 0.35 * press);
        col += float3(spec);

        col = clamp(col, float3(0.0), float3(1.0));
        return half4(half3(col * cov), half(cov));
    }
"""

private data class LiquidGlassPreset(
    val blurDp: Float,
    val refractDp: Float,
    val bevelDp: Float,
    val falloff: Float,
    val rimSoftDp: Float,
    val dispersion: Float,
    val specStrength: Float,
    val saturation: Float,
    val adaptiveTint: Boolean,
    val tintAlpha: Float,
    val dimAmount: Float,
    val glassTintAlpha: Float,
)

private fun presetFor(style: GlassBlurStyle, intensity: Float): LiquidGlassPreset {
    val k = intensity.coerceIn(0.2f, 1.5f)
    return when (style) {
        GlassBlurStyle.LIQUID -> LiquidGlassPreset(
            blurDp = 2.4f * k,
            refractDp = 26f * k,
            bevelDp = 20f,
            falloff = 2.0f,
            rimSoftDp = 0.8f,
            dispersion = 0.30f * k.coerceAtMost(1.25f),
            specStrength = 1.18f,
            saturation = 135f,
            adaptiveTint = false,
            tintAlpha = 0.08f,
            dimAmount = 0f,
            glassTintAlpha = 0f,
        )
        GlassBlurStyle.CRYSTAL -> LiquidGlassPreset(
            blurDp = 1.0f * k,
            refractDp = 20f * k,
            bevelDp = 16f,
            falloff = 2.2f,
            rimSoftDp = 0.5f,
            dispersion = 0.22f * k.coerceAtMost(1.2f),
            specStrength = 1.12f,
            saturation = 125f,
            adaptiveTint = false,
            tintAlpha = 0.04f,
            dimAmount = 0f,
            glassTintAlpha = 0f,
        )
        GlassBlurStyle.FROSTED -> LiquidGlassPreset(
            blurDp = 16f * k,
            refractDp = 10f * k,
            bevelDp = 12f,
            falloff = 1.4f,
            rimSoftDp = 1.4f,
            dispersion = 0.08f,
            specStrength = 0.72f,
            saturation = 112f,
            adaptiveTint = false,
            tintAlpha = 0.22f,
            dimAmount = 0f,
            glassTintAlpha = 0f,
        )
        GlassBlurStyle.TINTED -> LiquidGlassPreset(
            blurDp = 3.5f * k,
            refractDp = 24f * k,
            bevelDp = 18f,
            falloff = 2.0f,
            rimSoftDp = 0.8f,
            dispersion = 0.24f * k.coerceAtMost(1.2f),
            specStrength = 1.08f,
            saturation = 126f,
            adaptiveTint = false,
            tintAlpha = 0.06f,
            dimAmount = 0f,
            glassTintAlpha = 0.20f,
        )
        GlassBlurStyle.OFF -> LiquidGlassPreset(
            blurDp = 0f,
            refractDp = 0f,
            bevelDp = 1f,
            falloff = 0f,
            rimSoftDp = 0f,
            dispersion = 0f,
            specStrength = 0f,
            saturation = 100f,
            adaptiveTint = false,
            tintAlpha = 0f,
            dimAmount = 0f,
            glassTintAlpha = 0f,
        )
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class ComposeLiquidLensHolder {
    val renderNode = RenderNode("AppleLiquidGlassNavBar")
    val drawScope = CanvasDrawScope()
    var shader: RuntimeShader? = null
    var broken = false

    fun ensureShader(): RuntimeShader? {
        if (broken) return null
        shader?.let { return it }
        return try {
            RuntimeShader(APPLE_LIQUID_GLASS_AGSL).also { shader = it }
        } catch (_: Throwable) {
            broken = true
            null
        }
    }

    fun release() {
        renderNode.discardDisplayList()
        shader = null
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun AppleLiquidGlassNavBarApi33(
    items: List<NavigationItem>,
    selected: Int,
    onSelect: (Int) -> Unit,
    backdropState: LiquidGlassBackdropState,
    glassConfig: GlassNavConfig,
    modifier: Modifier,
) {
    val density = LocalDensity.current
    val holder = remember { ComposeLiquidLensHolder() }
    DisposableEffect(holder) { onDispose { holder.release() } }

    var barRootOffset by remember { mutableStateOf(Offset.Zero) }
    var barWidthPx by remember { mutableFloatStateOf(0f) }
    var isPressed by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(-1f) }
    var touchPos by remember { mutableStateOf(Offset.Zero) }

    val safeSelected = selected.coerceIn(0, (items.size - 1).coerceAtLeast(0))
    val targetIndex = if (dragFraction >= 0f) dragFraction else safeSelected.toFloat()
    val animatedIndex by animateFloatAsState(
        targetValue = targetIndex,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
        label = "liquid_glass_tab_index",
    )
    val pressAmount by animateFloatAsState(
        targetValue = if (isPressed) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 500f),
        label = "liquid_glass_press",
    )

    val preset = remember(glassConfig.style, glassConfig.intensity) {
        presetFor(glassConfig.style, glassConfig.intensity)
    }
    val primaryColor = colorScheme.primary
    val surfaceColor = colorScheme.surface
    val onSurfaceColor = colorScheme.onSurface
    val isDark = surfaceColor.luminance() < 0.5f
    val fallbackBg = surfaceColor.copy(alpha = 0.86f)
    val pillHighlight = if (isDark) {
        Color.White.copy(alpha = if (isPressed) 0.20f else 0.14f)
    } else {
        Color.White.copy(alpha = if (isPressed) 0.52f else 0.38f)
    }
    val rimBorderColor = if (isDark) {
        Color.White.copy(alpha = 0.22f)
    } else {
        Color.White.copy(alpha = 0.65f)
    }

    Box(
        modifier = modifier
            .navigationBarsPadding()
            .padding(bottom = 10.dp)
            .fillMaxWidth()
            .height(64.dp)
            .clip(CircleShape)
            .onGloballyPositioned { coords ->
                barRootOffset = coords.positionInRoot()
                barWidthPx = coords.size.width.toFloat()
            }
            .pointerInput(items.size, onSelect) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    isPressed = true
                    touchPos = down.position
                    val count = items.size.coerceAtLeast(1)
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    var currentIdx = ((down.position.x / w) * count).toInt().coerceIn(0, count - 1)
                    dragFraction = currentIdx.toFloat()
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        touchPos = change.position
                        val continuous = ((change.position.x / w) * count - 0.5f).coerceIn(0f, (count - 1).toFloat())
                        dragFraction = continuous
                        val snapped = ((change.position.x / w) * count).toInt().coerceIn(0, count - 1)
                        if (snapped != currentIdx) {
                            currentIdx = snapped
                            onSelect(snapped)
                        }
                        if (!change.pressed) {
                            onSelect(currentIdx)
                            break
                        }
                    }
                    isPressed = false
                    dragFraction = -1f
                }
            }
            .drawBehind {
                val width = size.width.toInt()
                val height = size.height.toInt()
                if (width <= 0 || height <= 0) return@drawBehind

                val nativeCanvas = drawContext.canvas.nativeCanvas
                val shader = if (nativeCanvas.isHardwareAccelerated) holder.ensureShader() else null
                if (shader == null) {
                    drawRoundRect(
                        color = fallbackBg,
                        cornerRadius = CornerRadius(size.height / 2f, size.height / 2f),
                    )
                    return@drawBehind
                }

                val blurPx = with(density) { preset.blurDp.dp.toPx() }
                val refractPx = with(density) { preset.refractDp.dp.toPx() }
                val bevelPx = with(density) { preset.bevelDp.dp.toPx() }
                val rimSoftPx = with(density) { preset.rimSoftDp.dp.toPx() }
                val rimBandMaxPx = with(density) { 6.dp.toPx() }
                val margin = ceil(max(blurPx * 2f, refractPx * 1.4f)).toInt().coerceIn(8, 72)
                val recW = width + 2 * margin
                val recH = height + 2 * margin

                val contentRoot = backdropState.rootOffset()
                val offsetX = barRootOffset.x - contentRoot.x
                val offsetY = barRootOffset.y - contentRoot.y

                val halfW = size.width / 2f
                val halfH = size.height / 2f
                val cornerR = halfH

                // 副形状：随选中项滑动的液态胶囊气泡（触摸按压时略微膨胀并触发液态融合）
                val padPx = with(density) { 5.dp.toPx() }
                val slotW = (size.width - padPx * 2f) / items.size.coerceAtLeast(1)
                val pillCX = padPx + (animatedIndex + 0.5f) * slotW
                val pillCY = halfH
                val pillHW = (slotW * 0.48f) * (1f + 0.05f * pressAmount)
                val pillHH = (halfH - padPx) * (1f + 0.06f * pressAmount)
                val blendK = with(density) { (10f + 6f * pressAmount).dp.toPx() }

                val tintArgb = if (preset.glassTintAlpha > 0.002f) {
                    primaryColor.copy(alpha = preset.glassTintAlpha).toArgb()
                } else {
                    0
                }
                val glassVeilColor = if (isDark) {
                    Color.White.copy(alpha = preset.tintAlpha * 0.7f)
                } else {
                    Color.White.copy(alpha = preset.tintAlpha)
                }
                val fallbackTintArgb = glassVeilColor.toArgb()

                shader.setFloatUniform("margin", margin.toFloat())
                shader.setFloatUniform("viewSize", size.width, size.height)
                shader.setFloatUniform("shape1", halfW, halfH, halfW, halfH)
                shader.setFloatUniform("radii1", cornerR, cornerR, cornerR, cornerR)
                shader.setFloatUniform("shape2", pillCX, pillCY, pillHW, pillHH)
                shader.setFloatUniform("radius2", min(pillHW, pillHH))
                shader.setFloatUniform("blendK", blendK)
                shader.setFloatUniform("bevel", bevelPx)
                shader.setFloatUniform("refractPx", refractPx)
                shader.setFloatUniform("falloff", preset.falloff)
                shader.setFloatUniform("rimSoft", rimSoftPx)
                shader.setFloatUniform("sampleLo", margin + 1f, margin + 1f)
                shader.setFloatUniform("sampleHi", margin + size.width - 1f, margin + size.height - 1f)
                shader.setFloatUniform("dispersion", preset.dispersion)
                shader.setFloatUniform("lightDir", -0.64f, -0.77f)
                shader.setFloatUniform("specStrength", preset.specStrength)
                shader.setFloatUniform("rimBandMax", rimBandMaxPx)
                shader.setFloatUniform(
                    "tintColor",
                    AndroidColor.red(fallbackTintArgb) / 255f,
                    AndroidColor.green(fallbackTintArgb) / 255f,
                    AndroidColor.blue(fallbackTintArgb) / 255f,
                    AndroidColor.alpha(fallbackTintArgb) / 255f,
                )
                shader.setFloatUniform("adaptiveTint", if (preset.adaptiveTint) 1f else 0f)
                shader.setFloatUniform(
                    "glassTint",
                    AndroidColor.red(tintArgb) / 255f,
                    AndroidColor.green(tintArgb) / 255f,
                    AndroidColor.blue(tintArgb) / 255f,
                    AndroidColor.alpha(tintArgb) / 255f,
                )
                shader.setFloatUniform("dimAmount", preset.dimAmount)
                shader.setFloatUniform("satFactor", preset.saturation / 100f)
                shader.setFloatUniform("press", pressAmount)
                shader.setFloatUniform("touchPos", touchPos.x, touchPos.y)
                shader.setFloatUniform("touchAmp", pressAmount * 0.85f)

                val lensEffect = RenderEffect.createRuntimeShaderEffect(shader, "content")
                val chainEffect = if (blurPx > 0.5f) {
                    RenderEffect.createChainEffect(
                        lensEffect,
                        RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP),
                    )
                } else {
                    lensEffect
                }

                val node = holder.renderNode
                node.setRenderEffect(chainEffect)
                node.setPosition(-margin, -margin, width + margin, height + margin)
                val recCanvas = node.beginRecording(recW, recH)
                try {
                    holder.drawScope.draw(
                        density = this,
                        layoutDirection = layoutDirection,
                        canvas = Canvas(recCanvas),
                        size = Size(recW.toFloat(), recH.toFloat()),
                    ) {
                        translate(left = margin - offsetX, top = margin - offsetY) {
                            drawLayer(backdropState.layer)
                        }
                    }
                } finally {
                    node.endRecording()
                }
                nativeCanvas.drawRenderNode(node)

                // 选中项内嵌微光液态胶囊指示器（随手指平滑滑动）
                val indLeft = padPx + animatedIndex * slotW + 2f
                val indWidth = (slotW - 4f).coerceAtLeast(0f)
                val indHeight = size.height - padPx * 2f
                drawRoundRect(
                    color = pillHighlight,
                    topLeft = Offset(indLeft, padPx),
                    size = Size(indWidth, indHeight),
                    cornerRadius = CornerRadius(indHeight / 2f, indHeight / 2f),
                )
                // 外圈极细苹果玻璃亮边
                val strokeW = with(density) { 0.75.dp.toPx() }
                drawRoundRect(
                    color = rimBorderColor,
                    topLeft = Offset(strokeW / 2f, strokeW / 2f),
                    size = Size(size.width - strokeW, size.height - strokeW),
                    cornerRadius = CornerRadius(size.height / 2f, size.height / 2f),
                    style = Stroke(width = strokeW),
                )
            },
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEachIndexed { index, item ->
                val isSelected = index == safeSelected
                val itemColor = if (isSelected) primaryColor else onSurfaceColor.copy(alpha = 0.76f)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .semantics {
                            role = Role.Tab
                            semanticSelected = isSelected
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = item.label,
                        modifier = Modifier.size(22.dp),
                        tint = itemColor,
                    )
                    Text(
                        text = item.label,
                        color = itemColor,
                        fontSize = 10.sp,
                        lineHeight = 12.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * 通用通透苹果液态玻璃表面修饰符（Android 13+ / API 33+ 使用同一套 AGSL 光学透镜实时折射，绝不加灰底）。
 */
@Composable
actual fun Modifier.liquidGlassSurface(
    cornerRadius: Dp,
    backdropState: LiquidGlassBackdropState?,
): Modifier {
    val glassConfig = LocalGlassNavConfig.current
    val activeBackdrop = backdropState ?: LocalBarLiquidGlassBackdrop.current
    val surfaceColor = colorScheme.surface
    val primaryColor = colorScheme.primary
    val isDark = surfaceColor.luminance() < 0.5f
    val density = LocalDensity.current

    if (glassConfig.style == GlassBlurStyle.OFF) {
        val plainBg = surfaceColor.copy(alpha = 0.92f)
        val borderColor = if (isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.08f)
        return this.drawBehind {
            val r = min(with(density) { cornerRadius.toPx() }, min(size.width, size.height) / 2f)
            drawRoundRect(color = plainBg, cornerRadius = CornerRadius(r, r))
            val strokeW = with(density) { 0.75.dp.toPx() }
            drawRoundRect(
                color = borderColor,
                topLeft = Offset(strokeW / 2f, strokeW / 2f),
                size = Size(size.width - strokeW, size.height - strokeW),
                cornerRadius = CornerRadius(r, r),
                style = Stroke(width = strokeW),
            )
        }
    }

    val rimBorderColor = if (isDark) Color.White.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.65f)

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && activeBackdrop != null) {
        return this.liquidGlassSurfaceApi33(
            cornerRadius = cornerRadius,
            activeBackdrop = activeBackdrop,
            glassConfig = glassConfig,
            primaryColor = primaryColor,
            isDark = isDark,
            rimBorderColor = rimBorderColor,
        )
    }

    // 无独立背景捕获层或 Android 13 以下：仅保留通透微光与 0.75dp 玻璃亮边，不叠加灰底。
    val veilColor = when (glassConfig.style) {
        GlassBlurStyle.TINTED -> primaryColor.copy(alpha = if (isDark) 0.14f else 0.10f)
        GlassBlurStyle.FROSTED -> Color.White.copy(alpha = if (isDark) 0.14f else 0.44f)
        GlassBlurStyle.CRYSTAL -> Color.White.copy(alpha = if (isDark) 0.06f else 0.24f)
        else -> Color.White.copy(alpha = if (isDark) 0.10f else 0.34f)
    }
    return this.drawBehind {
        val r = min(with(density) { cornerRadius.toPx() }, min(size.width, size.height) / 2f)
        drawRoundRect(color = veilColor, cornerRadius = CornerRadius(r, r))
        val strokeW = with(density) { 0.75.dp.toPx() }
        drawRoundRect(
            color = rimBorderColor,
            topLeft = Offset(strokeW / 2f, strokeW / 2f),
            size = Size(size.width - strokeW, size.height - strokeW),
            cornerRadius = CornerRadius(r, r),
            style = Stroke(width = strokeW),
        )
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun Modifier.liquidGlassSurfaceApi33(
    cornerRadius: Dp,
    activeBackdrop: LiquidGlassBackdropState,
    glassConfig: GlassNavConfig,
    primaryColor: Color,
    isDark: Boolean,
    rimBorderColor: Color,
): Modifier {
    val density = LocalDensity.current
    val holder = remember { ComposeLiquidLensHolder() }
    DisposableEffect(holder) { onDispose { holder.release() } }
    var surfaceRootOffset by remember { mutableStateOf(Offset.Zero) }
    val preset = remember(glassConfig.style, glassConfig.intensity) {
        presetFor(glassConfig.style, glassConfig.intensity)
    }

    return this
        .onGloballyPositioned { coords -> surfaceRootOffset = coords.positionInRoot() }
        .drawBehind {
            val width = size.width.toInt()
            val height = size.height.toInt()
            if (width <= 0 || height <= 0) return@drawBehind
            val r = min(with(density) { cornerRadius.toPx() }, min(size.width, size.height) / 2f)
            val nativeCanvas = drawContext.canvas.nativeCanvas
            val shader = if (nativeCanvas.isHardwareAccelerated) holder.ensureShader() else null
            if (shader == null) {
                val veil = Color.White.copy(alpha = if (isDark) 0.10f else 0.34f)
                drawRoundRect(color = veil, cornerRadius = CornerRadius(r, r))
                val strokeW = with(density) { 0.75.dp.toPx() }
                drawRoundRect(
                    color = rimBorderColor,
                    topLeft = Offset(strokeW / 2f, strokeW / 2f),
                    size = Size(size.width - strokeW, size.height - strokeW),
                    cornerRadius = CornerRadius(r, r),
                    style = Stroke(width = strokeW),
                )
                return@drawBehind
            }

            val blurPx = with(density) { preset.blurDp.dp.toPx() }
            val refractPx = with(density) { (preset.refractDp * 0.78f).dp.toPx() }
            val bevelPx = with(density) { min(preset.bevelDp, min(size.width, size.height) / density.density * 0.45f).dp.toPx() }
            val rimSoftPx = with(density) { preset.rimSoftDp.dp.toPx() }
            val rimBandMaxPx = with(density) { 5.dp.toPx() }
            val margin = ceil(max(blurPx * 2f, refractPx * 1.4f)).toInt().coerceIn(8, 56)
            val recW = width + 2 * margin
            val recH = height + 2 * margin

            val contentRoot = activeBackdrop.rootOffset()
            val offsetX = surfaceRootOffset.x - contentRoot.x
            val offsetY = surfaceRootOffset.y - contentRoot.y
            val halfW = size.width / 2f
            val halfH = size.height / 2f

            val tintArgb = if (preset.glassTintAlpha > 0.002f) {
                primaryColor.copy(alpha = preset.glassTintAlpha).toArgb()
            } else {
                0
            }
            val glassVeilColor = if (isDark) {
                Color.White.copy(alpha = preset.tintAlpha * 0.7f)
            } else {
                Color.White.copy(alpha = preset.tintAlpha)
            }
            val fallbackTintArgb = glassVeilColor.toArgb()

            shader.setFloatUniform("margin", margin.toFloat())
            shader.setFloatUniform("viewSize", size.width, size.height)
            shader.setFloatUniform("shape1", halfW, halfH, halfW, halfH)
            shader.setFloatUniform("radii1", r, r, r, r)
            shader.setFloatUniform("shape2", 0f, 0f, 0f, 0f)
            shader.setFloatUniform("radius2", 0f)
            shader.setFloatUniform("blendK", 0f)
            shader.setFloatUniform("bevel", bevelPx.coerceAtLeast(1f))
            shader.setFloatUniform("refractPx", refractPx)
            shader.setFloatUniform("falloff", preset.falloff)
            shader.setFloatUniform("rimSoft", rimSoftPx)
            shader.setFloatUniform("sampleLo", margin + 1f, margin + 1f)
            shader.setFloatUniform("sampleHi", margin + size.width - 1f, margin + size.height - 1f)
            shader.setFloatUniform("dispersion", preset.dispersion)
            shader.setFloatUniform("lightDir", -0.64f, -0.77f)
            shader.setFloatUniform("specStrength", preset.specStrength)
            shader.setFloatUniform("rimBandMax", rimBandMaxPx)
            shader.setFloatUniform(
                "tintColor",
                AndroidColor.red(fallbackTintArgb) / 255f,
                AndroidColor.green(fallbackTintArgb) / 255f,
                AndroidColor.blue(fallbackTintArgb) / 255f,
                AndroidColor.alpha(fallbackTintArgb) / 255f,
            )
            shader.setFloatUniform("adaptiveTint", 0f)
            shader.setFloatUniform(
                "glassTint",
                AndroidColor.red(tintArgb) / 255f,
                AndroidColor.green(tintArgb) / 255f,
                AndroidColor.blue(tintArgb) / 255f,
                AndroidColor.alpha(tintArgb) / 255f,
            )
            shader.setFloatUniform("dimAmount", 0f)
            shader.setFloatUniform("satFactor", preset.saturation / 100f)
            shader.setFloatUniform("press", 0f)
            shader.setFloatUniform("touchPos", halfW, halfH)
            shader.setFloatUniform("touchAmp", 0f)

            val lensEffect = RenderEffect.createRuntimeShaderEffect(shader, "content")
            val chainEffect = if (blurPx > 0.5f) {
                RenderEffect.createChainEffect(
                    lensEffect,
                    RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP),
                )
            } else {
                lensEffect
            }

            val node = holder.renderNode
            node.setRenderEffect(chainEffect)
            node.setPosition(-margin, -margin, width + margin, height + margin)
            val recCanvas = node.beginRecording(recW, recH)
            try {
                holder.drawScope.draw(
                    density = this,
                    layoutDirection = layoutDirection,
                    canvas = Canvas(recCanvas),
                    size = Size(recW.toFloat(), recH.toFloat()),
                ) {
                    translate(left = margin - offsetX, top = margin - offsetY) {
                        drawLayer(activeBackdrop.layer)
                    }
                }
            } finally {
                node.endRecording()
            }
            nativeCanvas.drawRenderNode(node)

            val strokeW = with(density) { 0.75.dp.toPx() }
            drawRoundRect(
                color = rimBorderColor,
                topLeft = Offset(strokeW / 2f, strokeW / 2f),
                size = Size(size.width - strokeW, size.height - strokeW),
                cornerRadius = CornerRadius(r, r),
                style = Stroke(width = strokeW),
            )
        }
}
