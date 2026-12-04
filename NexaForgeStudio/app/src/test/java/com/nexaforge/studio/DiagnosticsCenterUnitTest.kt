package com.nexaforge.studio

import com.nexaforge.studio.core.diagnostics.AppDiagnosticsCenter
import com.nexaforge.studio.core.diagnostics.DiagnosticCauseExplainer
import com.nexaforge.studio.core.diagnostics.DiagnosticSeverity
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class DiagnosticsCenterUnitTest {

    private lateinit var tempDir: File

    @Before
    fun setup() {
        tempDir = Files.createTempDirectory("nexaforge_diag_test").toFile()
        AppDiagnosticsCenter.initForTest(tempDir)
        AppDiagnosticsCenter.resetForTest()
    }

    @Test
    fun `reportError preenche os 5 campos obrigatorios e gera relatorio copiavel`() {
        val report = AppDiagnosticsCenter.reportError(
            title = "Falha no backend SD 1.5",
            whereHappened = "MnnGenerationAdapter.loadModel",
            moment = "Carregamento do modelo sd15-mnn",
            whatCaused = "Executável nativo libstable_diffusion_core.so não encontrado no APK.",
            triggeringCall = "GenerationViewModel.loadSelectedBackend() -> MnnGenerationAdapter.loadModel()"
        )

        assertNotNull(report)
        val nonNull = report!!
        assertEquals("MnnGenerationAdapter.loadModel", nonNull.whereHappened)
        assertTrue(nonNull.whenHappened.contains("Carregamento do modelo sd15-mnn"))
        assertTrue(nonNull.whyHappened.contains("libstable_diffusion_core.so"))
        assertTrue(nonNull.whatCaused.contains("libstable_diffusion_core.so"))
        assertTrue(nonNull.triggeringCall.contains("GenerationViewModel.loadSelectedBackend"))

        val copyable = nonNull.toCopyableReportText()
        assertTrue(copyable.contains("1. AONDE FOI QUE ACONTECEU AQUELE ERRO"))
        assertTrue(copyable.contains("2. EM QUE MOMENTO FOI QUE ACONTECEU"))
        assertTrue(copyable.contains("3. POR QUE QUE ELE ACONTECEU"))
        assertTrue(copyable.contains("4. O QUE FOI QUE CAUSOU AQUELE ERRO"))
        assertTrue(copyable.contains("5. QUAL O CHAMADO QUE CAUSOU AQUELE ERRO"))
        assertEquals(nonNull.id, AppDiagnosticsCenter.uiState.value.activeReport?.id)
    }

    @Test
    fun `reportExecutionMismatch detecta execucao que nao entregou resultado`() {
        val report = AppDiagnosticsCenter.reportExecutionMismatch(
            title = "Geração sem imagem",
            whereHappened = "MotorCentralGeracaoEdicao.executeGeneration",
            moment = "Pós-inferência TXT2IMG",
            expectedOutcome = "Arquivo PNG não vazio",
            actualOutcome = "outputImagePath nulo",
            triggeringCall = "MotorCentralGeracaoEdicao.executeGeneration()"
        )

        assertNotNull(report)
        assertEquals(DiagnosticSeverity.EXECUTION_MISMATCH, report!!.severity)
        assertTrue(report.whatCaused.contains("outputImagePath nulo"))
        assertTrue(report.whyHappened.contains("não executou o que deveria entregar"))
    }

    @Test
    fun `causeExplainer reconhece erro conhecido e admite honestamente quando desconhecido`() {
        val vaeWhy = DiagnosticCauseExplainer.explainCause(
            whatCaused = "Modo img2img exige vae_encoder.mnn instalado",
            whereHappened = "MnnGenerationAdapter",
            moment = "Validação"
        )
        assertTrue(vaeWhy.contains("vae_encoder.mnn"))

        val unknownWhy = DiagnosticCauseExplainer.explainCause(
            whatCaused = "Erro arbitrário xyz_9981",
            whereHappened = "Módulo X",
            moment = "Etapa Y"
        )
        assertTrue(unknownWhy.contains("Não foi possível determinar"))
    }

    @Test
    fun `cancellation exception nao abre caixa de erro nem grava no historico`() {
        val report = AppDiagnosticsCenter.reportError(
            title = "Cancelamento",
            whereHappened = "SelectionViewModel",
            moment = "Segmentação",
            whatCaused = "Cancelado",
            triggeringCall = "cancel()",
            throwable = CancellationException("User cancelled")
        )
        assertNull(report)
        assertTrue(AppDiagnosticsCenter.uiState.value.history.isEmpty())
    }

    @Test
    fun `historico de relatorios persiste em disco entre reinicializacoes`() {
        AppDiagnosticsCenter.reportError(
            title = "Erro persistido",
            whereHappened = "SettingsBackupsScreen",
            moment = "Verificação SHA-256",
            whatCaused = "Falha de integridade SHA-256",
            triggeringCall = "verifyAllSystemBackups()"
        )
        AppDiagnosticsCenter.dismissActive()
        assertNull(AppDiagnosticsCenter.uiState.value.activeReport)

        AppDiagnosticsCenter.initForTest(tempDir)
        assertEquals(1, AppDiagnosticsCenter.uiState.value.history.size)
        assertEquals("Erro persistido", AppDiagnosticsCenter.uiState.value.history.first().title)
    }
}
