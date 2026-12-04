package com.nexaforge.studio.navigation

/**
 * Rotas oficiais do aplicativo, divididas em duas interfaces isoladas:
 * 1) Interface Comercial Inicial (Loja de Veículos): [VEHICLE_HOME], [VEHICLE_CATALOG],
 *    [VEHICLE_DETAILS], [VEHICLE_CONTACT], [VEHICLE_SETTINGS].
 * 2) Área Interna do NexaForge Studio (acessada exclusivamente via Configurações da loja > Fazer Backup):
 *    [HOME], [IMAGE_EDITOR], [SELECTION], [REFINEMENT], [GENERATION], [PROMPT_STUDIO],
 *    [HISTORY], [SETTINGS], [SETTINGS_BACKUPS], [CUSTOMIZATION].
 */
object Routes {
    // Interface Comercial Inicial (Loja de Veículos)
    const val VEHICLE_HOME = "vehicle_home"
    const val VEHICLE_CATALOG = "vehicle_catalog"
    const val VEHICLE_DETAILS = "vehicle_details"
    const val VEHICLE_CONTACT = "vehicle_contact"
    const val VEHICLE_SETTINGS = "vehicle_settings"

    // Área Interna Técnica (NexaForge Studio)
    const val HOME = "home"
    const val IMAGE_EDITOR = "image_editor"
    const val SELECTION = "selection"
    const val REFINEMENT = "refinement"
    const val GENERATION = "generation"
    const val PROMPT_STUDIO = "prompt_studio"
    const val HISTORY = "history"
    const val SETTINGS = "settings"
    const val SETTINGS_BACKUPS = "settings_backups"
    const val CUSTOMIZATION = "customization"

    val storePrimaryRoutes: List<String> = listOf(
        VEHICLE_HOME,
        VEHICLE_CATALOG,
        VEHICLE_CONTACT,
        VEHICLE_SETTINGS
    )

    val internalPrimaryRoutes: List<String> = listOf(
        HOME,
        IMAGE_EDITOR,
        GENERATION,
        SETTINGS
    )

    val primaryBottomRoutes: List<String> = storePrimaryRoutes

    val allRoutes: List<String> = listOf(
        VEHICLE_HOME,
        VEHICLE_CATALOG,
        VEHICLE_DETAILS,
        VEHICLE_CONTACT,
        VEHICLE_SETTINGS,
        HOME,
        IMAGE_EDITOR,
        SELECTION,
        REFINEMENT,
        GENERATION,
        PROMPT_STUDIO,
        HISTORY,
        SETTINGS,
        SETTINGS_BACKUPS,
        CUSTOMIZATION
    )
}
