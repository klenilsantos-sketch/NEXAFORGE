package com.nexaforge.studio.feature.vehicles

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.io.File

/**
 * Renderiza a galeria visual de cada veículo da loja comercial de forma totalmente offline e isolada:
 * - Se houver foto anexada pelo operador em `nexaforge_vehicles_showcase/photos`, exibe a foto real decodificada com limite de memória.
 * - Caso contrário, renderiza a vista técnica/comercial do veículo por categoria e cor no showroom.
 */
@Composable
fun VehicleShowroomArtwork(
    vehicle: VehicleListing,
    angleLabel: String = vehicle.photoGalleryLabels.firstOrNull() ?: "Showroom",
    localPhotoPath: String? = vehicle.localPhotoPaths.firstOrNull(),
    height: Dp = 156.dp,
    modifier: Modifier = Modifier
) {
    val decodedBitmap = remember(localPhotoPath) {
        if (localPhotoPath.isNullOrBlank()) {
            null
        } else {
            val file = File(localPhotoPath)
            if (file.exists()) {
                runCatching {
                    val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                    BitmapFactory.decodeFile(file.absolutePath, opts)?.asImageBitmap()
                }.getOrNull()
            } else {
                null
            }
        }
    }

    val bodyTint = remember(vehicle.colorName) { resolveVehicleBodyColor(vehicle.colorName) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.surfaceVariant,
                        MaterialTheme.colorScheme.surfaceContainerHighest
                    )
                )
            )
    ) {
        if (decodedBitmap != null) {
            Image(
                bitmap = decodedBitmap,
                contentDescription = "${vehicle.headline} — $angleLabel",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height

                // Iluminação de estúdio automotivo no fundo
                drawOval(
                    color = Color.White.copy(alpha = 0.20f),
                    topLeft = Offset(w * 0.14f, h * 0.14f),
                    size = Size(w * 0.72f, h * 0.42f)
                )

                // Sombra no piso do showroom
                drawOval(
                    color = Color.Black.copy(alpha = 0.24f),
                    topLeft = Offset(w * 0.14f, h * 0.74f),
                    size = Size(w * 0.72f, h * 0.13f)
                )

                // Silhueta adaptada à categoria
                val bodyPath = Path().apply {
                    when (vehicle.category) {
                        VehicleCategory.PICAPE -> {
                            moveTo(w * 0.15f, h * 0.68f)
                            lineTo(w * 0.16f, h * 0.48f)
                            lineTo(w * 0.34f, h * 0.44f)
                            lineTo(w * 0.44f, h * 0.30f)
                            lineTo(w * 0.63f, h * 0.30f)
                            lineTo(w * 0.65f, h * 0.46f)
                            lineTo(w * 0.85f, h * 0.46f)
                            lineTo(w * 0.86f, h * 0.68f)
                            close()
                        }
                        VehicleCategory.SUV, VehicleCategory.ALL -> {
                            moveTo(w * 0.16f, h * 0.69f)
                            lineTo(w * 0.18f, h * 0.50f)
                            lineTo(w * 0.32f, h * 0.44f)
                            lineTo(w * 0.43f, h * 0.28f)
                            lineTo(w * 0.72f, h * 0.29f)
                            lineTo(w * 0.83f, h * 0.47f)
                            lineTo(w * 0.85f, h * 0.69f)
                            close()
                        }
                        VehicleCategory.SEDAN -> {
                            moveTo(w * 0.15f, h * 0.70f)
                            lineTo(w * 0.17f, h * 0.53f)
                            lineTo(w * 0.33f, h * 0.47f)
                            lineTo(w * 0.45f, h * 0.33f)
                            lineTo(w * 0.67f, h * 0.33f)
                            lineTo(w * 0.79f, h * 0.48f)
                            lineTo(w * 0.86f, h * 0.52f)
                            lineTo(w * 0.86f, h * 0.70f)
                            close()
                        }
                        VehicleCategory.HATCH -> {
                            moveTo(w * 0.18f, h * 0.70f)
                            lineTo(w * 0.20f, h * 0.52f)
                            lineTo(w * 0.34f, h * 0.46f)
                            lineTo(w * 0.45f, h * 0.31f)
                            lineTo(w * 0.72f, h * 0.32f)
                            lineTo(w * 0.81f, h * 0.50f)
                            lineTo(w * 0.82f, h * 0.70f)
                            close()
                        }
                    }
                }
                drawPath(path = bodyPath, color = bodyTint)

                // Vidros da cabine
                val windowPath = Path().apply {
                    moveTo(w * 0.37f, h * 0.46f)
                    lineTo(w * 0.46f, h * 0.34f)
                    lineTo(w * 0.68f, h * 0.34f)
                    lineTo(w * 0.76f, h * 0.47f)
                    close()
                }
                drawPath(path = windowPath, color = Color(0xFF1F2A38).copy(alpha = 0.82f))

                // Farol dianteiro e lanterna traseira
                drawRoundRect(
                    color = Color(0xFFFFF3B0),
                    topLeft = Offset(w * 0.17f, h * 0.53f),
                    size = Size(w * 0.06f, h * 0.055f),
                    cornerRadius = CornerRadius(6f, 6f)
                )
                drawRoundRect(
                    color = Color(0xFFE04848),
                    topLeft = Offset(w * 0.79f, h * 0.53f),
                    size = Size(w * 0.05f, h * 0.055f),
                    cornerRadius = CornerRadius(6f, 6f)
                )

                // Rodas e aros
                val wheelRadius = h * 0.11f
                listOf(w * 0.30f, w * 0.70f).forEach { cx ->
                    val cy = h * 0.70f
                    drawCircle(color = Color(0xFF1A1D21), radius = wheelRadius, center = Offset(cx, cy))
                    drawCircle(color = Color(0xFFB8C0CC), radius = wheelRadius * 0.56f, center = Offset(cx, cy))
                    drawCircle(color = Color(0xFF424A54), radius = wheelRadius * 0.22f, center = Offset(cx, cy))
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopStart)
                .padding(8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                shape = MaterialTheme.shapes.small
            ) {
                Text(
                    text = "${vehicle.category.label} • ${vehicle.colorName}",
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                shape = MaterialTheme.shapes.small
            ) {
                Text(
                    text = if (decodedBitmap != null) "Foto real da loja" else angleLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}

private fun resolveVehicleBodyColor(colorName: String): Color {
    val lower = colorName.lowercase()
    return when {
        "preto" in lower -> Color(0xFF2B2F36)
        "branco" in lower -> Color(0xFFE7ECF2)
        "cinza" in lower -> Color(0xFF6B7380)
        "azul" in lower -> Color(0xFF2B5C8F)
        "vermelho" in lower -> Color(0xFFA82C2C)
        "verde" in lower -> Color(0xFF2E6B53)
        else -> Color(0xFF9BA5B2) // Prata padrão
    }
}
