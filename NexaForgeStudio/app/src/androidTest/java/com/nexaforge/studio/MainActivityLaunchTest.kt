package com.nexaforge.studio

import androidx.compose.ui.test.assertDoesNotExist
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test

class MainActivityLaunchTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun fullDualInterfaceSeparation_opensStoreFirst_andUnlocksInternalStudioOnlyViaBackup() {
        // 1. Abrir aplicativo e visualizar a loja de veículos (sem ferramentas técnicas visíveis)
        composeTestRule.onNodeWithText("Destaques da loja").assertIsDisplayed()
        composeTestRule.onNodeWithText("Editor de imagem").assertDoesNotExist()
        composeTestRule.onNodeWithText("Prompt Studio e pesos").assertDoesNotExist()
        composeTestRule.onNodeWithText("Central de Personalização e Restrições").assertDoesNotExist()

        // 2. Navegar pelo catálogo e abrir os detalhes de um veículo
        composeTestRule.onNodeWithText("Catálogo").performClick()
        composeTestRule.onAllNodesWithText("Ver detalhes")[0].performClick()
        composeTestRule.onNodeWithText("Informações e características").assertIsDisplayed()
        composeTestRule.onNodeWithText("Falar com um de nossos atendentes").assertIsDisplayed()
        composeTestRule.onNodeWithText("Solicitar avaliação do veículo").assertIsDisplayed()
        composeTestRule.onNodeWithText("Agendar visita").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Voltar").performClick()

        // 3. Entrar nas configurações da loja
        composeTestRule.onNodeWithText("Config. Loja").performClick()
        composeTestRule.onNodeWithText("Cópia de segurança da loja").assertIsDisplayed()

        // 4. Acessar Backup -> validar tela intermediária -> clicar em Excluir aplicativo -> 5. Chegar ao Editor de imagem
        composeTestRule.onNodeWithText("Backup").performClick()
        composeTestRule.onNodeWithText("Backup concluído").assertIsDisplayed()
        composeTestRule.onNodeWithText("Editor de imagem").assertDoesNotExist()
        composeTestRule.onNodeWithText("Excluir aplicativo").performClick()
        composeTestRule.onNodeWithText("Editor de imagem").assertIsDisplayed()

        // 6. Ir para Início interno e confirmar que todas as ferramentas técnicas continuam disponíveis
        composeTestRule.onNodeWithText("Início").performClick()
        composeTestRule.onNodeWithText("NexaForge Studio — Área Interna").assertIsDisplayed()
        composeTestRule.onNodeWithText("Editor de imagem").assertIsDisplayed()
        composeTestRule.onNodeWithText("IA 1 — Análise e criação de máscaras").assertIsDisplayed()
        composeTestRule.onNodeWithText("IA 2 — Refinamento e aprovação de máscaras").assertIsDisplayed()
        composeTestRule.onNodeWithText("Geração local, Inpainting e Img2Img").assertIsDisplayed()
        composeTestRule.onNodeWithText("Prompt Studio e pesos").assertIsDisplayed()
        composeTestRule.onNodeWithText("Central de Personalização e Restrições").assertIsDisplayed()
        composeTestRule.onNodeWithText("Histórico de gerações").assertIsDisplayed()
        composeTestRule.onNodeWithText("Backups e restauração").assertIsDisplayed()

        // Recriação preserva o estado da área interna; saída explícita retorna para a loja
        composeTestRule.activityRule.scenario.recreate()
        composeTestRule.onNodeWithText("NexaForge Studio — Área Interna").assertIsDisplayed()
        composeTestRule.onNodeWithText("Voltar para Loja de Veículos").performClick()
        composeTestRule.onNodeWithText("Destaques da loja").assertIsDisplayed()
    }
}
