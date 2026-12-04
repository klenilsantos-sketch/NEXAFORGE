package com.nexaforge.studio.engine.orchestration

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Garante execução sequencial e exclusiva de um motor pesado de IA por vez (perfil 4 GB RAM).
 * Regra estrita: carregar um motor -> executar -> descarregar da RAM antes de carregar o próximo.
 */
class EngineResourceManager {

    private val lock = Mutex()
    private var activeEngineId: String? = null
    private var activeUnloadCallback: (suspend () -> Unit)? = null

    suspend fun <T> withHeavyEngine(
        engineId: String,
        releaseAfterUse: Boolean = true,
        onUnload: suspend () -> Unit = {},
        block: suspend () -> T
    ): T = lock.withLock {
        if (activeEngineId != null && activeEngineId != engineId) {
            runCatching { activeUnloadCallback?.invoke() }
            activeEngineId = null
            activeUnloadCallback = null
        }
        activeEngineId = engineId
        activeUnloadCallback = onUnload
        try {
            block()
        } finally {
            if (releaseAfterUse) {
                runCatching { onUnload.invoke() }
                if (activeEngineId == engineId) {
                    activeEngineId = null
                    activeUnloadCallback = null
                }
            }
        }
    }

    suspend fun releaseEngine(engineId: String) = lock.withLock {
        if (activeEngineId == engineId) {
            runCatching { activeUnloadCallback?.invoke() }
            activeEngineId = null
            activeUnloadCallback = null
        }
    }

    suspend fun releaseAll() = lock.withLock {
        runCatching { activeUnloadCallback?.invoke() }
        activeEngineId = null
        activeUnloadCallback = null
    }
}
