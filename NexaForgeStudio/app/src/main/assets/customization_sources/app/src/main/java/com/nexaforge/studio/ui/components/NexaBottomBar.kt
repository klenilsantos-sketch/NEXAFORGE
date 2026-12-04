package com.nexaforge.studio.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.SupportAgent
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import com.nexaforge.studio.navigation.Routes

data class BottomDestination(
    val route: String,
    val label: String,
    val icon: ImageVector
)

val StoreBottomDestinations: List<BottomDestination> = listOf(
    BottomDestination(Routes.VEHICLE_HOME, "Loja", Icons.Outlined.Storefront),
    BottomDestination(Routes.VEHICLE_CATALOG, "Catálogo", Icons.Outlined.DirectionsCar),
    BottomDestination(Routes.VEHICLE_CONTACT, "Atendimento", Icons.Outlined.SupportAgent),
    BottomDestination(Routes.VEHICLE_SETTINGS, "Config. Loja", Icons.Outlined.Settings)
)

val PrimaryBottomDestinations: List<BottomDestination> = listOf(
    BottomDestination(Routes.HOME, "Estúdio", Icons.Outlined.Home),
    BottomDestination(Routes.IMAGE_EDITOR, "Editor", Icons.Outlined.Image),
    BottomDestination(Routes.GENERATION, "Geração", Icons.Outlined.AutoAwesome),
    BottomDestination(Routes.SETTINGS, "Config.", Icons.Outlined.Settings)
)

@Composable
fun StoreBottomBar(
    currentRoute: String?,
    onNavigate: (String) -> Unit
) {
    NavigationBar {
        StoreBottomDestinations.forEach { destination ->
            NavigationBarItem(
                selected = currentRoute == destination.route,
                onClick = { onNavigate(destination.route) },
                icon = {
                    Icon(
                        imageVector = destination.icon,
                        contentDescription = destination.label
                    )
                },
                label = { Text(destination.label) }
            )
        }
    }
}

@Composable
fun NexaBottomBar(
    currentRoute: String?,
    onNavigate: (String) -> Unit
) {
    NavigationBar {
        PrimaryBottomDestinations.forEach { destination ->
            NavigationBarItem(
                selected = currentRoute == destination.route,
                onClick = { onNavigate(destination.route) },
                icon = {
                    Icon(
                        imageVector = destination.icon,
                        contentDescription = destination.label
                    )
                },
                label = { Text(destination.label) }
            )
        }
    }
}
