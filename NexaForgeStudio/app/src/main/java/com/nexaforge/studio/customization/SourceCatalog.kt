package com.nexaforge.studio.customization

import java.io.File

enum class SourceModule(val label: String) {
    KOTLIN_UI("Kotlin/UI"),
    CPP_JNI("C++/JNI"),
    PYTHON_COMPAT("Python compatível"),
    CONFIG_MANIFESTS("JSON/TOML/XML"),
    RULES("Regras"),
    DOCS("Docs")
}

enum class SourceLanguage(val label: String, val extension: String) {
    KOTLIN("Kotlin", "kt"),
    CPP("C++ / CMake", "cpp"),
    PYTHON("Python", "py"),
    JSON("JSON", "json"),
    XML("XML", "xml"),
    TOML("TOML", "toml"),
    RULES("Regras JSON", "json"),
    MARKDOWN("Markdown", "md")
}

enum class ReloadNature(val label: String, val requiresApkRebuild: Boolean) {
    REQUIRES_APK_REBUILD("Requer rebuild do APK", true),
    HOT_EDITABLE_ASSET("Aplicável no workspace sem rebuild", false),
    REFERENCE_ONLY("Referência / documentação", false)
}

enum class ChangeLifecycleStatus(val label: String) {
    SALVO("Salvo"),
    VALIDADO("Validado"),
    COMPILADO("Compilado"),
    APLICADO("Aplicado")
}

data class CatalogFileEntry(
    val relativePath: String,
    val displayName: String,
    val module: SourceModule,
    val language: SourceLanguage,
    val purpose: String,
    val reloadNature: ReloadNature,
    val dependencies: List<String>,
    val callers: List<String>,
    val isProtectedCore: Boolean,
    val defaultContent: String,
    val isUserCreated: Boolean = false
)

object SourceCatalog {

    private val allowedCreatePrefixes = listOf(
        "plugins/",
        "rules/",
        "configs/",
        "docs/",
        "custom/"
    )

    private val blockedPhotoTokens = listOf(
        "nexaforge_projects/",
        "nexaforge_projects\\",
        "content://",
        "file:///sdcard",
        "/dcim/",
        "/pictures/"
    )

    val builtInEntries: List<CatalogFileEntry> = listOf(
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/NexaForgeApp.kt",
            displayName = "NexaForgeApp.kt",
            module = SourceModule.KOTLIN_UI,
            language = SourceLanguage.KOTLIN,
            purpose = "Inicialização da Application, grafos de dependência e carregamento JNI.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("NexaDatabase", "AppPreferencesStore", "AiPipelineCoordinator", "PatchRepository"),
            callers = listOf("AndroidManifest.xml", "MainActivity.kt"),
            isProtectedCore = true,
            defaultContent = """
                package com.nexaforge.studio

                // Ponto de entrada principal da aplicação NexaForge Studio.
                // Alterações em Kotlin exigem recompilação do APK via Gradle.
                class NexaForgeAppContract {
                    fun status(): String = "Core protegido — rebuild de APK obrigatório para aplicar."
                }
            """.trimIndent()
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/engine/orchestration/AiPipelineCoordinator.kt",
            displayName = "AiPipelineCoordinator.kt",
            module = SourceModule.KOTLIN_UI,
            language = SourceLanguage.KOTLIN,
            purpose = "Orquestra trava exclusiva de motor pesado e valida aprovação explícita antes da geração.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("EngineResourceManager", "SelectionPackage"),
            callers = listOf("GenerateImageUseCase.kt", "GenerationViewModel.kt"),
            isProtectedCore = true,
            defaultContent = """
                package com.nexaforge.studio.engine.orchestration

                // Garante sequência obrigatória: IA 1 -> Manual / IA 2 -> approved == true -> Geração.
                object PipelineGateSpec {
                    const val REQUIRE_EXPLICIT_APPROVAL = true
                }
            """.trimIndent()
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/feature/generation/GenerationViewModel.kt",
            displayName = "GenerationViewModel.kt",
            module = SourceModule.KOTLIN_UI,
            language = SourceLanguage.KOTLIN,
            purpose = "Controla perfis CPU mensuráveis, parâmetros validados e leitura real de RAM física.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("GenerateImageUseCase", "BackendParameterLimits", "GenerationRequestMapper"),
            callers = listOf("MainActivity.kt", "AppNavHost.kt", "GenerationScreen.kt"),
            isProtectedCore = false,
            defaultContent = """
                package com.nexaforge.studio.feature.generation

                // Controlador de geração local em CPU (Galaxy A17 4G - 4 GB RAM física).
                // Alterações exigem novo build do APK para entrar em execução.
                object GenerationProfileDefaults {
                    const val DEFAULT_PROFILE_ID = "LEVE_CPU"
                    const val DEFAULT_SIZE_PX = 256
                    const val DEFAULT_STEPS = 8
                }
            """.trimIndent()
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/java/com/nexaforge/studio/customization/PatchRepository.kt",
            displayName = "PatchRepository.kt",
            module = SourceModule.KOTLIN_UI,
            language = SourceLanguage.KOTLIN,
            purpose = "Gerencia rascunhos, backups automáticos, hashes SHA-256, rollback e export/import de patches.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("SourceCatalog", "CodeChangeValidator", "java.security.MessageDigest"),
            callers = listOf("CustomizationViewModel.kt", "NexaForgeApp.kt"),
            isProtectedCore = true,
            defaultContent = """
                package com.nexaforge.studio.customization

                // Núcleo de integridade, backup automático e rollback da Central de Personalização.
                object PatchIntegrityPolicy {
                    const val AUTO_BACKUP_BEFORE_APPLY = true
                    const val BLOCK_PATH_TRAVERSAL = true
                }
            """.trimIndent()
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/cpp/nexaforge_native.cpp",
            displayName = "nexaforge_native.cpp",
            module = SourceModule.CPP_JNI,
            language = SourceLanguage.CPP,
            purpose = "Bridge JNI nativa (arm64-v8a) com verificação de ABI e integração C++.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("jni.h", "CMakeLists.txt"),
            callers = listOf("NexaForgeApp.kt"),
            isProtectedCore = true,
            defaultContent = """
                #include <jni.h>
                #include <string>

                // Bridge JNI arm64-v8a do NexaForge Studio.
                // Toda edição em C++ requer compilação NDK e novo APK.
                extern "C" JNIEXPORT jstring JNICALL
                Java_com_nexaforge_studio_NexaForgeApp_nativeAbiInfo(JNIEnv* env, jobject) {
                    return env->NewStringUTF("arm64-v8a");
                }
            """.trimIndent()
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/cpp/CMakeLists.txt",
            displayName = "CMakeLists.txt",
            module = SourceModule.CPP_JNI,
            language = SourceLanguage.CPP,
            purpose = "Configuração de build CMake para biblioteca nativa nexaforge_native.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("nexaforge_native.cpp"),
            callers = listOf("app/build.gradle.kts"),
            isProtectedCore = true,
            defaultContent = """
                cmake_minimum_required(VERSION 3.22.1)
                project("nexaforge_native")
                add_library(nexaforge_native SHARED nexaforge_native.cpp)
            """.trimIndent()
        ),
        CatalogFileEntry(
            relativePath = "scripts/python/cpu_post_filter_reference.py",
            displayName = "cpu_post_filter_reference.py",
            module = SourceModule.PYTHON_COMPAT,
            language = SourceLanguage.PYTHON,
            purpose = "Script Python compatível de referência para validação geométrica e comparação de máscara.",
            reloadNature = ReloadNature.HOT_EDITABLE_ASSET,
            dependencies = listOf("json", "math"),
            callers = listOf("CustomizationViewModel (inspeção/patch)"),
            isProtectedCore = false,
            defaultContent = """
                # Script compatível de referência (sem runtime Python embarcado no APK principal)
                def validar_faixa_peso(peso: float) -> float:
                    return max(0.1, min(2.0, round(float(peso), 1)))
            """.trimIndent()
        ),
        CatalogFileEntry(
            relativePath = "configs/sd15_manifest.json",
            displayName = "sd15_manifest.json",
            module = SourceModule.CONFIG_MANIFESTS,
            language = SourceLanguage.JSON,
            purpose = "Manifesto de arquivos esperados do modelo SD 1.5 MNN em arm64-v8a CPU.",
            reloadNature = ReloadNature.HOT_EDITABLE_ASSET,
            dependencies = listOf("MnnModelStore.kt"),
            callers = listOf("MnnModelStore.kt", "MnnGenerationAdapter.kt"),
            isProtectedCore = false,
            defaultContent = """
                {
                  "modelId": "sd15-cpu-default",
                  "backend": "mnn_sd15_cpu",
                  "requiresVaeEncoderForImg2Img": true,
                  "recommendedCpuMaxDimension": 512
                }
            """.trimIndent()
        ),
        CatalogFileEntry(
            relativePath = "configs/gradle_libs_versions.toml",
            displayName = "gradle_libs_versions.toml",
            module = SourceModule.CONFIG_MANIFESTS,
            language = SourceLanguage.TOML,
            purpose = "Catálogo de versões Gradle (Compose, Room, DataStore, ML Kit).",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("build.gradle.kts"),
            callers = listOf("app/build.gradle.kts"),
            isProtectedCore = true,
            defaultContent = """
                [versions]
                compileSdk = "35"
                minSdk = "28"
                targetSdk = "35"
            """.trimIndent()
        ),
        CatalogFileEntry(
            relativePath = "app/src/main/res/xml/network_security_config.xml",
            displayName = "network_security_config.xml",
            module = SourceModule.CONFIG_MANIFESTS,
            language = SourceLanguage.XML,
            purpose = "Permite tráfego HTTP local restrito exclusivamente a 127.0.0.1 e localhost.",
            reloadNature = ReloadNature.REQUIRES_APK_REBUILD,
            dependencies = listOf("AndroidManifest.xml"),
            callers = listOf("MnnGenerationAdapter.kt", "ImageBackendService.kt"),
            isProtectedCore = true,
            defaultContent = """
                <?xml version="1.0" encoding="utf-8"?>
                <network-security-config>
                    <base-config cleartextTrafficPermitted="false" />
                    <domain-config cleartextTrafficPermitted="true">
                        <domain includeSubdomains="false">127.0.0.1</domain>
                        <domain includeSubdomains="false">localhost</domain>
                    </domain-config>
                </network-security-config>
            """.trimIndent()
        ),
        CatalogFileEntry(
            relativePath = "rules/nexaforge_rules.json",
            displayName = "nexaforge_rules.json",
            module = SourceModule.RULES,
            language = SourceLanguage.RULES,
            purpose = "Regras próprias configuráveis de geração e preservação (Etapas 11–12).",
            reloadNature = ReloadNature.HOT_EDITABLE_ASSET,
            dependencies = listOf("CodeChangeValidator.kt"),
            callers = listOf("CustomizationScreen.kt", "GenerateImageUseCase.kt"),
            isProtectedCore = false,
            defaultContent = """
                {
                  "activeProfile": "Familiar",
                  "version": 1,
                  "editableRules": {
                    "preserveLockedRegions": true,
                    "requireExifOrientationFix": true,
                    "excludePersonalPhotosFromCodeExports": true
                  }
                }
            """.trimIndent()
        ),
        CatalogFileEntry(
            relativePath = "rules/safeguards_core.json",
            displayName = "safeguards_core.json",
            module = SourceModule.RULES,
            language = SourceLanguage.RULES,
            purpose = "Salvaguardas legais, de integridade e bloqueio de pipeline não removíveis.",
            reloadNature = ReloadNature.HOT_EDITABLE_ASSET,
            dependencies = listOf("AiPipelineCoordinator.kt", "PatchRepository.kt"),
            callers = listOf("CustomizationScreen.kt", "AiPipelineCoordinator.kt"),
            isProtectedCore = true,
            defaultContent = """
                {
                  "immutableSafeguards": [
                    "require_explicit_selection_approval_before_generation",
                    "block_path_traversal_on_patch_and_storage",
                    "preserve_automatic_backup_before_apply",
                    "exclude_personal_photos_from_code_exports"
                  ],
                  "legalSafeguardsEditable": false
                }
            """.trimIndent()
        ),
        CatalogFileEntry(
            relativePath = "docs/ARQUITETURA_DECISOES.md",
            displayName = "ARQUITETURA_DECISOES.md",
            module = SourceModule.DOCS,
            language = SourceLanguage.MARKDOWN,
            purpose = "Documentação de arquitetura, dispositivo-alvo (A17 4G) e isolamento entre módulos.",
            reloadNature = ReloadNature.REFERENCE_ONLY,
            dependencies = emptyList(),
            callers = listOf("CustomizationScreen.kt"),
            isProtectedCore = false,
            defaultContent = """
                # Decisões de Arquitetura — NexaForge Studio

                - Dispositivo-alvo: Samsung Galaxy A17 4G (4 GB RAM física; RAM Plus excluída).
                - Pipeline obrigatório: IA 1 -> Ajuste manual / IA 2 -> Aprovação explícita -> Geração.
                - Salvo ≠ Validado ≠ Compilado ≠ Aplicado.
            """.trimIndent()
        )
    )

    fun normalizeRelativePath(rawPath: String): String {
        val cleaned = rawPath.trim().replace('\\', '/').trimStart('/')
        require(cleaned.isNotBlank()) { "Caminho relativo vazio." }
        require(!cleaned.contains('\u0000')) { "Caminho contém caractere nulo inválido." }
        val segments = cleaned.split('/')
        require(segments.none { it.isBlank() || it == "." || it == ".." }) {
            "Caminho inválido ou tentativa de travessia bloqueada: $rawPath"
        }
        return segments.joinToString("/")
    }

    fun resolveSafeWorkspaceFile(workspaceRoot: File, rawRelativePath: String): File {
        val normalized = normalizeRelativePath(rawRelativePath)
        val rootCanonical = workspaceRoot.canonicalFile
        val target = File(rootCanonical, normalized).canonicalFile
        val rootPrefix = rootCanonical.path.let { if (it.endsWith(File.separator)) it else it + File.separator }
        if (target.path != rootCanonical.path && !target.path.startsWith(rootPrefix)) {
            throw SecurityException("Tentativa de acesso fora da raiz permitida: $rawRelativePath")
        }
        return target
    }

    fun validateCreationPath(rawRelativePath: String): String {
        val normalized = normalizeRelativePath(rawRelativePath)
        require(allowedCreatePrefixes.any { normalized.startsWith(it) }) {
            "Novos arquivos/funções devem ficar em ${allowedCreatePrefixes.joinToString(", ")}."
        }
        return normalized
    }

    fun containsBlockedPersonalPhotoReference(content: String): Boolean {
        val lower = content.lowercase()
        return blockedPhotoTokens.any { lower.contains(it) }
    }

    fun canSafelyDelete(entry: CatalogFileEntry): Pair<Boolean, String> {
        if (entry.isProtectedCore) {
            return false to "Arquivo protegido do núcleo (${entry.displayName}) não pode ser excluído."
        }
        if (!entry.isUserCreated) {
            return false to "Arquivos estruturais do catálogo base não devem ser excluídos; use Edição + Rollback."
        }
        val criticalCallers = entry.callers.filter { caller ->
            caller.contains("NexaForgeApp") ||
                caller.contains("AndroidManifest") ||
                caller.contains("AiPipelineCoordinator") ||
                caller.contains("PatchRepository")
        }
        if (criticalCallers.isNotEmpty()) {
            return false to "Arquivo referenciado por componentes críticos (${criticalCallers.joinToString()})."
        }
        return true to "Exclusão segura permitida após backup automático."
    }

    fun inferLanguage(relativePath: String): SourceLanguage {
        val lower = relativePath.lowercase()
        return when {
            lower.endsWith(".kt") || lower.endsWith(".kts") -> SourceLanguage.KOTLIN
            lower.endsWith(".cpp") || lower.endsWith(".hpp") || lower.endsWith(".h") || lower.endsWith("cmakelists.txt") -> SourceLanguage.CPP
            lower.endsWith(".py") -> SourceLanguage.PYTHON
            lower.endsWith(".xml") -> SourceLanguage.XML
            lower.endsWith(".toml") -> SourceLanguage.TOML
            lower.endsWith(".md") -> SourceLanguage.MARKDOWN
            lower.startsWith("rules/") && lower.endsWith(".json") -> SourceLanguage.RULES
            lower.endsWith(".json") -> SourceLanguage.JSON
            else -> SourceLanguage.MARKDOWN
        }
    }

    fun inferModule(relativePath: String, language: SourceLanguage): SourceModule {
        val lower = relativePath.lowercase()
        return when {
            language == SourceLanguage.KOTLIN -> SourceModule.KOTLIN_UI
            language == SourceLanguage.CPP -> SourceModule.CPP_JNI
            language == SourceLanguage.PYTHON -> SourceModule.PYTHON_COMPAT
            language == SourceLanguage.RULES || lower.startsWith("rules/") -> SourceModule.RULES
            language == SourceLanguage.JSON || language == SourceLanguage.TOML || language == SourceLanguage.XML -> SourceModule.CONFIG_MANIFESTS
            else -> SourceModule.DOCS
        }
    }
}
