package com.nexaforge.studio.engine.segmentation

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class BrushStrokePoint(
    val xNormalized: Float,
    val yNormalized: Float
)

data class MaskRefinementMetrics(
    val refinedAlpha: IntArray,
    val coverageBefore: Float,
    val coverageAfter: Float,
    val changedPixelsCount: Int,
    val holesClosedCount: Int
)

data class MaskRefinementOptions(
    val edgeFeatherRadius: Int = 1,
    val closeHoles: Boolean = true,
    val cleanIsolatedNoise: Boolean = true,
    val suppressLockedBleed: Boolean = true
)

/**
 * Operações puras e determinísticas sobre buffers alfa [0..255] de máscaras.
 * Testável em JVM sem dependência de android.graphics.Bitmap.
 */
object MaskOperations {

    fun applyBrushStrokes(
        alpha: IntArray,
        width: Int,
        height: Int,
        strokes: List<BrushStrokePoint>,
        radiusPx: Float,
        isAdd: Boolean
    ): IntArray {
        require(alpha.size == width * height) { "Tamanho do buffer alfa incompatível com ${width}x${height}." }
        val out = alpha.copyOf()
        if (strokes.isEmpty() || width <= 0 || height <= 0) return out

        val r = radiusPx.coerceIn(2f, max(width, height).toFloat()).roundToInt()
        val r2 = r * r
        val targetValue = if (isAdd) 255 else 0

        for (pt in strokes) {
            val cx = (pt.xNormalized.coerceIn(0f, 1f) * (width - 1)).roundToInt()
            val cy = (pt.yNormalized.coerceIn(0f, 1f) * (height - 1)).roundToInt()
            val minY = max(0, cy - r)
            val maxY = min(height - 1, cy + r)
            val minX = max(0, cx - r)
            val maxX = min(width - 1, cx + r)

            for (y in minY..maxY) {
                val dy = y - cy
                val rowOffset = y * width
                for (x in minX..maxX) {
                    val dx = x - cx
                    val d2 = dx * dx + dy * dy
                    if (d2 <= r2) {
                        // Borda suave nos 25% externos do raio
                        val distRatio = d2.toFloat() / r2.coerceAtLeast(1)
                        if (distRatio <= 0.65f) {
                            out[rowOffset + x] = targetValue
                        } else {
                            val blend = ((1f - distRatio) / 0.35f).coerceIn(0f, 1f)
                            val prev = out[rowOffset + x]
                            val next = (prev * (1f - blend) + targetValue * blend).roundToInt().coerceIn(0, 255)
                            out[rowOffset + x] = if (isAdd) max(prev, next) else min(prev, next)
                        }
                    }
                }
            }
        }
        return out
    }

    fun expandMask(alpha: IntArray, width: Int, height: Int, radiusPx: Int = 3): IntArray {
        require(alpha.size == width * height)
        if (radiusPx <= 0 || width <= 0 || height <= 0) return alpha.copyOf()
        val r = radiusPx.coerceIn(1, 16)
        val temp = IntArray(alpha.size)
        val out = IntArray(alpha.size)

        // Dilatação separável (máximo horizontal, depois vertical) para manter baixo custo em CPU
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) {
                var maxVal = 0
                val x0 = max(0, x - r)
                val x1 = min(width - 1, x + r)
                for (kx in x0..x1) {
                    val v = alpha[row + kx]
                    if (v > maxVal) maxVal = v
                }
                temp[row + x] = maxVal
            }
        }
        for (y in 0 until height) {
            val row = y * width
            val y0 = max(0, y - r)
            val y1 = min(height - 1, y + r)
            for (x in 0 until width) {
                var maxVal = 0
                for (ky in y0..y1) {
                    val v = temp[ky * width + x]
                    if (v > maxVal) maxVal = v
                }
                out[row + x] = maxVal
            }
        }
        return out
    }

    fun contractMask(alpha: IntArray, width: Int, height: Int, radiusPx: Int = 3): IntArray {
        require(alpha.size == width * height)
        if (radiusPx <= 0 || width <= 0 || height <= 0) return alpha.copyOf()
        val r = radiusPx.coerceIn(1, 16)
        val temp = IntArray(alpha.size)
        val out = IntArray(alpha.size)

        // Erosão separável (mínimo horizontal, depois vertical)
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) {
                var minVal = 255
                val x0 = max(0, x - r)
                val x1 = min(width - 1, x + r)
                for (kx in x0..x1) {
                    val v = alpha[row + kx]
                    if (v < minVal) minVal = v
                }
                temp[row + x] = minVal
            }
        }
        for (y in 0 until height) {
            val row = y * width
            val y0 = max(0, y - r)
            val y1 = min(height - 1, y + r)
            for (x in 0 until width) {
                var minVal = 255
                for (ky in y0..y1) {
                    val v = temp[ky * width + x]
                    if (v < minVal) minVal = v
                }
                out[row + x] = minVal
            }
        }
        return out
    }

    fun smoothMask(alpha: IntArray, width: Int, height: Int, radiusPx: Int = 2): IntArray {
        require(alpha.size == width * height)
        if (radiusPx <= 0 || width <= 0 || height <= 0) return alpha.copyOf()
        val r = radiusPx.coerceIn(1, 8)
        val out = IntArray(alpha.size)

        for (y in 0 until height) {
            val row = y * width
            val y0 = max(0, y - r)
            val y1 = min(height - 1, y + r)
            for (x in 0 until width) {
                val x0 = max(0, x - r)
                val x1 = min(width - 1, x + r)
                var sum = 0
                var count = 0
                for (ky in y0..y1) {
                    val kRow = ky * width
                    for (kx in x0..x1) {
                        sum += alpha[kRow + kx]
                        count++
                    }
                }
                out[row + x] = (sum / count.coerceAtLeast(1)).coerceIn(0, 255)
            }
        }
        return out
    }

    fun invertMask(alpha: IntArray): IntArray {
        return IntArray(alpha.size) { i -> (255 - alpha[i]).coerceIn(0, 255) }
    }

    fun computeCoverageFraction(alpha: IntArray): Float {
        if (alpha.isEmpty()) return 0f
        var active = 0
        for (a in alpha) {
            if (a >= 128) active++
        }
        return active.toFloat() / alpha.size.toFloat()
    }

    /**
     * Subtrai obrigatoriamente qualquer pixel pertencente a regiões bloqueadas/não-editáveis,
     * aplicando margem opcional de segurança (`safetyMarginPx`) para evitar vazamento nas bordas.
     * Retorna Pair(alfaLimpo, quantidadeDePixelsProtegidos).
     */
    fun subtractLockedMasks(
        alpha: IntArray,
        lockedAlphas: List<IntArray>,
        safetyMarginPx: Int = 1,
        width: Int,
        height: Int
    ): Pair<IntArray, Int> {
        require(alpha.size == width * height) {
            "Tamanho do buffer alfa incompatível com ${width}x${height}."
        }
        if (lockedAlphas.isEmpty() || width <= 0 || height <= 0) {
            return alpha.copyOf() to 0
        }
        val total = width * height
        val baseLocked = BooleanArray(total)
        for (locked in lockedAlphas) {
            require(locked.size == total) {
                "Máscara bloqueada (${locked.size}) incompatível com ${width}x${height}."
            }
            for (i in 0 until total) {
                if (locked[i] >= 128) {
                    baseLocked[i] = true
                }
            }
        }

        val effectiveLocked = if (safetyMarginPx > 0) {
            val r = safetyMarginPx.coerceIn(1, 6)
            val expanded = BooleanArray(total)
            for (y in 0 until height) {
                val y0 = max(0, y - r)
                val y1 = min(height - 1, y + r)
                val row = y * width
                for (x in 0 until width) {
                    if (baseLocked[row + x]) {
                        expanded[row + x] = true
                        continue
                    }
                    val x0 = max(0, x - r)
                    val x1 = min(width - 1, x + r)
                    var hit = false
                    outer@ for (ky in y0..y1) {
                        val kRow = ky * width
                        for (kx in x0..x1) {
                            if (baseLocked[kRow + kx]) {
                                hit = true
                                break@outer
                            }
                        }
                    }
                    expanded[row + x] = hit
                }
            }
            expanded
        } else {
            baseLocked
        }

        val out = alpha.copyOf()
        var preventedCount = 0
        for (i in 0 until total) {
            if (effectiveLocked[i] && out[i] > 0) {
                if (out[i] >= 12) preventedCount++
                out[i] = 0
            }
        }
        return out to preventedCount
    }

    /**
     * Refinador local de bordas e buracos (IA 2 matting leve):
     * 1. Fechamento morfológico de pequenos buracos internos e eliminação de ruído isolado.
     * 2. Filtro bilateral guiado pela luminância da imagem original nas bordas incertas.
     */
    fun refineEdgesGuidedByLuminance(
        alpha: IntArray,
        luminance: IntArray,
        width: Int,
        height: Int,
        options: MaskRefinementOptions = MaskRefinementOptions()
    ): MaskRefinementMetrics {
        require(alpha.size == width * height && luminance.size == width * height) {
            "Dimensões incompatíveis entre máscara e luminância."
        }
        if (width < 3 || height < 3) {
            val cov = computeCoverageFraction(alpha)
            return MaskRefinementMetrics(alpha.copyOf(), cov, cov, 0, 0)
        }

        val coverageBefore = computeCoverageFraction(alpha)

        // Etapa 1: fechamento de buracos pontuais e limpeza de pixels isolados em janela 3x3
        val cleaned = alpha.copyOf()
        var holesClosed = 0
        if (options.closeHoles || options.cleanIsolatedNoise) {
            for (y in 1 until height - 1) {
                val row = y * width
                for (x in 1 until width - 1) {
                    val center = alpha[row + x]
                    var fgNeighbors = 0
                    var neighborSum = 0
                    for (dy in -1..1) {
                        val kRow = (y + dy) * width
                        for (dx in -1..1) {
                            if (dx == 0 && dy == 0) continue
                            val n = alpha[kRow + x + dx]
                            neighborSum += n
                            if (n >= 160) fgNeighbors++
                        }
                    }
                    if (options.closeHoles && center < 96 && fgNeighbors >= 6) {
                        // Buraco interno cercado por primeiro plano
                        cleaned[row + x] = (neighborSum / 8).coerceIn(180, 255)
                        holesClosed++
                    } else if (options.cleanIsolatedNoise && center >= 160 && fgNeighbors <= 1) {
                        // Ilha isolada no fundo
                        cleaned[row + x] = (neighborSum / 8).coerceIn(0, 48)
                    }
                }
            }
        }

        // Etapa 2: suavização bilateral guiada por luminância somente na faixa de borda ou variação
        val passes = options.edgeFeatherRadius.coerceIn(0, 4)
        var current = cleaned.copyOf()
        if (passes > 0) {
            val sigmaColor = 32.0
            val twoSigma2 = 2.0 * sigmaColor * sigmaColor
            repeat(passes) {
                val nextPass = current.copyOf()
                for (y in 1 until height - 1) {
                    val row = y * width
                    for (x in 1 until width - 1) {
                        val cAlpha = current[row + x]
                        val isBorder = cAlpha in 12..243 || hasAlphaTransition(current, width, x, y)
                        if (!isBorder) continue

                        val cLum = luminance[row + x]
                        var weightedSum = 0.0
                        var weightTotal = 0.0
                        for (dy in -1..1) {
                            val kRow = (y + dy) * width
                            for (dx in -1..1) {
                                val lumDiff = abs(luminance[kRow + x + dx] - cLum).toDouble()
                                val w = exp(-(lumDiff * lumDiff) / twoSigma2)
                                weightedSum += current[kRow + x + dx] * w
                                weightTotal += w
                            }
                        }
                        nextPass[row + x] = (weightedSum / max(1e-5, weightTotal)).roundToInt().coerceIn(0, 255)
                    }
                }
                current = nextPass
            }
        }

        var changedPixels = 0
        for (i in alpha.indices) {
            if (abs(current[i] - alpha[i]) >= 8) changedPixels++
        }

        return MaskRefinementMetrics(
            refinedAlpha = current,
            coverageBefore = coverageBefore,
            coverageAfter = computeCoverageFraction(current),
            changedPixelsCount = changedPixels,
            holesClosedCount = holesClosed
        )
    }

    private fun hasAlphaTransition(alpha: IntArray, width: Int, x: Int, y: Int): Boolean {
        val c = alpha[y * width + x] >= 128
        for (dy in -1..1) {
            val row = (y + dy) * width
            for (dx in -1..1) {
                if ((alpha[row + x + dx] >= 128) != c) return true
            }
        }
        return false
    }
}
