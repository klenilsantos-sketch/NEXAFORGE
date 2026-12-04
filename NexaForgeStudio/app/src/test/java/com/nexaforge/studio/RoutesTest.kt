package com.nexaforge.studio

import com.nexaforge.studio.navigation.Routes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutesTest {

    @Test
    fun commercialStoreAndInternalStudioBottomBars_areSeparatedAndBounded() {
        assertEquals(4, Routes.storePrimaryRoutes.size)
        assertEquals(4, Routes.internalPrimaryRoutes.size)
        assertEquals(Routes.storePrimaryRoutes, Routes.primaryBottomRoutes)

        // Store bar must never leak internal NexaForge Studio routes
        assertFalse(Routes.storePrimaryRoutes.contains(Routes.HOME))
        assertFalse(Routes.storePrimaryRoutes.contains(Routes.IMAGE_EDITOR))
        assertFalse(Routes.storePrimaryRoutes.contains(Routes.GENERATION))
        assertFalse(Routes.storePrimaryRoutes.contains(Routes.CUSTOMIZATION))
        assertFalse(Routes.storePrimaryRoutes.contains(Routes.SETTINGS_BACKUPS))

        // Internal bar must never leak commercial dealership routes
        assertFalse(Routes.internalPrimaryRoutes.contains(Routes.VEHICLE_HOME))
        assertFalse(Routes.internalPrimaryRoutes.contains(Routes.VEHICLE_CATALOG))
        assertFalse(Routes.internalPrimaryRoutes.contains(Routes.VEHICLE_SETTINGS))
        assertFalse(Routes.internalPrimaryRoutes.contains(Routes.SETTINGS_BACKUPS))
    }

    @Test
    fun allRoutes_areUniqueAndNonBlank() {
        assertTrue(Routes.allRoutes.all { it.isNotBlank() })
        assertEquals(Routes.allRoutes.size, Routes.allRoutes.toSet().size)
    }
}
