package com.nexaforge.studio.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.nexaforge.studio.MainActivity
import com.nexaforge.studio.core.diagnostics.AppDiagnosticsCenter
import com.nexaforge.studio.domain.model.BackendRuntimeState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

data class BackendProcessStatus(
    val state: BackendRuntimeState = BackendRuntimeState.STOPPED,
    val activeModelId: String? = null,
    val message: String = "Backend MNN parado",
    val recentLogs: List<String> = emptyList()
)

object BackendRuntimeBus {
    private val _status = MutableStateFlow(BackendProcessStatus())
    val status: StateFlow<BackendProcessStatus> = _status.asStateFlow()

    private val logRing = ArrayDeque<String>()

    fun update(state: BackendRuntimeState, modelId: String?, message: String) {
        appendLog("[${state.name}] $message")
        _status.value = BackendProcessStatus(
            state = state,
            activeModelId = modelId,
            message = message,
            recentLogs = logRing.toList()
        )
    }

    fun appendLog(line: String) {
        if (logRing.size >= 40) logRing.removeFirst()
        logRing.addLast(line)
        _status.value = _status.value.copy(recentLogs = logRing.toList())
    }
}

/**
 * Serviço isolado que inicia, monitora e encerra o processo nativo `libstable_diffusion_core.so`
 * em perfil CPU (sd15cpu), seguindo a separação de responsabilidades do Manual 2 Seção 9.
 *
 * Baseado em arquitetura de serviço observada em MagicWX / Local Dream (licença não comercial).
 */
class ImageBackendService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var backendProcess: Process? = null
    private var monitorJob: Job? = null
    private var currentModelId: String? = null
    private var currentEnableImg2Img: Boolean = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val modelId = intent.getStringExtra(EXTRA_MODEL_ID).orEmpty()
                val modelDir = intent.getStringExtra(EXTRA_MODEL_DIR).orEmpty()
                val port = intent.getIntExtra(EXTRA_PORT, DEFAULT_PORT)
                val enableImg2Img = intent.getBooleanExtra(EXTRA_ENABLE_IMG2IMG, false)
                startNativeBackend(modelId, modelDir, port, enableImg2Img, startId)
            }
            ACTION_STOP -> {
                stopNativeBackend("Backend descarregado para economizar RAM")
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf(startId)
            }
            else -> stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int) {
        stopNativeBackend("Tempo limite de serviço em primeiro plano atingido")
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf(startId)
    }

    private fun startNativeBackend(
        modelId: String,
        modelDir: String,
        port: Int,
        enableImg2Img: Boolean,
        startId: Int
    ) {
        if (modelId.isBlank() || modelDir.isBlank()) {
            val errMsg = "Parâmetros de modelo inválidos para iniciar backend (modelId='$modelId', modelDir='$modelDir')."
            BackendRuntimeBus.update(
                BackendRuntimeState.ERROR,
                modelId.ifBlank { null },
                errMsg
            )
            AppDiagnosticsCenter.reportError(
                title = "Parâmetros inválidos no Serviço MNN",
                whereHappened = "ImageBackendService.startNativeBackend",
                moment = "Tentativa de iniciar processo nativo SD 1.5 CPU",
                whatCaused = errMsg,
                triggeringCall = "ImageBackendService.onStartCommand(ACTION_START) -> startNativeBackend()",
                recentLogs = BackendRuntimeBus.status.value.recentLogs
            )
            stopSelf(startId)
            return
        }

        createNotificationChannel()
        startForegroundCompat(buildNotification("Iniciando backend MNN ($modelId)..."))
        BackendRuntimeBus.update(
            BackendRuntimeState.STARTING,
            modelId,
            "Iniciando processo nativo sd15cpu (img2img=${if (enableImg2Img) "ativo" else "desativado"})..."
        )

        serviceScope.launch {
            val result = runCatching {
                val running = backendProcess
                if (running != null &&
                    currentModelId == modelId &&
                    currentEnableImg2Img == enableImg2Img &&
                    isProcessAlive(running) &&
                    checkHealth(port)
                ) {
                    BackendRuntimeBus.appendLog("Reutilizando processo MNN ativo para $modelId")
                    return@runCatching
                }

                stopNativeBackend("Reiniciando processo MNN para $modelId")

                val nativeDir = applicationInfo.nativeLibraryDir
                val executable = File(nativeDir, EXECUTABLE_NAME)
                require(executable.isFile) {
                    "Executável nativo $EXECUTABLE_NAME ausente em $nativeDir"
                }
                executable.setExecutable(true, false)

                val command = buildList {
                    add(executable.absolutePath)
                    add("--type")
                    add("sd15cpu")
                    add("--model_dir")
                    add(modelDir)
                    add("--port")
                    add(port.toString())
                    if (!enableImg2Img) {
                        add("--no_img2img")
                    }
                }
                BackendRuntimeBus.appendLog("Exec: ${command.joinToString(" ")}")

                val proc = ProcessBuilder(command)
                    .directory(filesDir)
                    .redirectErrorStream(true)
                    .apply {
                        environment()["LD_LIBRARY_PATH"] = nativeDir
                    }
                    .start()

                backendProcess = proc
                currentModelId = modelId
                currentEnableImg2Img = enableImg2Img
                startLogMonitor(proc, modelId)
                waitForHealth(proc, port)
            }

            result.fold(
                onSuccess = {
                    updateNotification("Backend MNN pronto ($modelId)")
                    BackendRuntimeBus.update(
                        BackendRuntimeState.READY,
                        modelId,
                        "Backend SD 1.5 CPU pronto na porta $port"
                    )
                },
                onFailure = { error ->
                    val msg = error.message ?: "Falha ao iniciar processo MNN"
                    BackendRuntimeBus.update(BackendRuntimeState.ERROR, modelId, msg)
                    AppDiagnosticsCenter.reportError(
                        title = "Falha ao iniciar processo nativo MNN ($modelId)",
                        whereHappened = "ImageBackendService.startNativeBackend / waitForHealth",
                        moment = "Inicialização do servidor loopback local 127.0.0.1:$port",
                        whatCaused = msg,
                        triggeringCall = "ImageBackendService.startNativeBackend(modelId=$modelId, port=$port)",
                        throwable = error,
                        recentLogs = BackendRuntimeBus.status.value.recentLogs
                    )
                    stopNativeBackend(msg, keepErrorState = true)
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf(startId)
                }
            )
        }
    }

    private fun startLogMonitor(process: Process, modelId: String) {
        monitorJob?.cancel()
        monitorJob = serviceScope.launch {
            runCatching {
                process.inputStream.bufferedReader().useLines { lines ->
                    lines.forEach { line ->
                        BackendRuntimeBus.appendLog("[$modelId] $line")
                    }
                }
                val code = process.waitFor()
                if (backendProcess === process) {
                    val exitMsg = "Processo nativo encerrou inesperadamente (código $code)."
                    BackendRuntimeBus.update(
                        BackendRuntimeState.ERROR,
                        modelId,
                        exitMsg
                    )
                    AppDiagnosticsCenter.reportError(
                        title = "Processo MNN encerrou inesperadamente",
                        whereHappened = "ImageBackendService.startLogMonitor ($EXECUTABLE_NAME)",
                        moment = "Execução em segundo plano do modelo '$modelId'",
                        whatCaused = exitMsg,
                        triggeringCall = "Processo nativo $EXECUTABLE_NAME saiu com exitCode=$code",
                        recentLogs = BackendRuntimeBus.status.value.recentLogs
                    )
                }
            }
        }
    }

    private suspend fun waitForHealth(process: Process, port: Int) {
        val deadline = SystemClock.elapsedRealtime() + 60_000L
        var delayMs = 150L
        while (SystemClock.elapsedRealtime() < deadline) {
            if (!isProcessAlive(process)) {
                error("Processo MNN encerrou durante carregamento dos pesos (verifique RAM/arquivos .mnn).")
            }
            if (checkHealth(port)) return
            delay(delayMs)
            delayMs = (delayMs * 2).coerceAtMost(500L)
        }
        error("Backend MNN não respondeu /health em 60s.")
    }

    private suspend fun checkHealth(port: Int): Boolean = withContext(Dispatchers.IO) {
        val conn = (URL("http://127.0.0.1:$port/health").openConnection() as HttpURLConnection)
        try {
            conn.connectTimeout = 500
            conn.readTimeout = 500
            conn.requestMethod = "GET"
            conn.responseCode == HttpURLConnection.HTTP_OK
        } catch (_: Exception) {
            false
        } finally {
            conn.disconnect()
        }
    }

    private fun stopNativeBackend(reason: String, keepErrorState: Boolean = false) {
        monitorJob?.cancel()
        monitorJob = null
        val proc = backendProcess
        backendProcess = null
        currentModelId = null
        currentEnableImg2Img = false

        if (proc != null) {
            runCatching {
                proc.destroy()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    if (!proc.waitFor(3, TimeUnit.SECONDS)) {
                        proc.destroyForcibly()
                    }
                } else {
                    proc.waitFor()
                }
            }
        }
        if (!keepErrorState) {
            BackendRuntimeBus.update(BackendRuntimeState.STOPPED, null, reason)
        }
    }

    private fun isProcessAlive(process: Process): Boolean {
        return try {
            process.exitValue()
            false
        } catch (_: IllegalThreadStateException) {
            true
        }
    }

    override fun onDestroy() {
        stopNativeBackend("Serviço encerrado")
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Backend de geração MNN",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Gerencia processo nativo offline Stable Diffusion"
        }
        manager.createNotificationChannel(channel)
    }

    private fun updateNotification(text: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        getSystemService(NotificationManager::class.java)?.notify(
            NOTIFICATION_ID,
            buildNotification(text)
        )
    }

    private fun buildNotification(text: String): Notification {
        val pi = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("NexaForge — Motor local")
            .setContentText(text)
            .setContentIntent(pi)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    companion object {
        const val DEFAULT_PORT = 18081
        private const val EXECUTABLE_NAME = "libstable_diffusion_core.so"
        private const val ACTION_START = "com.nexaforge.studio.action.START_IMAGE_BACKEND"
        private const val ACTION_STOP = "com.nexaforge.studio.action.STOP_IMAGE_BACKEND"
        private const val EXTRA_MODEL_ID = "extra_model_id"
        private const val EXTRA_MODEL_DIR = "extra_model_dir"
        private const val EXTRA_PORT = "extra_port"
        private const val EXTRA_ENABLE_IMG2IMG = "extra_enable_img2img"
        private const val CHANNEL_ID = "nexaforge_image_backend"
        private const val NOTIFICATION_ID = 3007

        fun createStartIntent(
            context: Context,
            modelId: String,
            modelDir: String,
            port: Int = DEFAULT_PORT,
            enableImg2Img: Boolean = false
        ): Intent = Intent(context, ImageBackendService::class.java).apply {
            action = ACTION_START
            putExtra(EXTRA_MODEL_ID, modelId)
            putExtra(EXTRA_MODEL_DIR, modelDir)
            putExtra(EXTRA_PORT, port)
            putExtra(EXTRA_ENABLE_IMG2IMG, enableImg2Img)
        }

        fun createStopIntent(context: Context): Intent =
            Intent(context, ImageBackendService::class.java).apply {
                action = ACTION_STOP
            }
    }
}
