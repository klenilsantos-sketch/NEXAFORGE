# Checklist de Validação — Etapa 1 (Projeto Android Vazio)

Status geral da etapa: **Salvo e validado estaticamente (XML/TOML)**; **Compilação APK e teste no aparelho bloqueados neste container por ausência de JDK, Gradle, Android SDK/NDK e adb.**

| Arquivo | Classe / Função | Responsabilidade única | Quem chama | O que chama | Dependências | Tratamento de erro | Testes | Status | Origem / Licença |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| `settings.gradle.kts` | Configuração raiz Gradle | Define repositórios e módulo `:app` | Gradle | `:app` | Gradle 8.11.1 | `FAIL_ON_PROJECT_REPOS` | — | Salvo | Novo / Próprio |
| `build.gradle.kts` | Build raiz | Declara plugins AGP/Kotlin/Compose | Gradle | `libs.versions.toml` | AGP 8.7.3, Kotlin 2.1.20 | — | — | Salvo | Novo / Próprio |
| `gradle/libs.versions.toml` | Catálogo de versões | Centraliza versões e dependências | `build.gradle.kts`, `app/build.gradle.kts` | — | Compose BOM 2025.05.00 | — | Validado via `tomllib` | Salvo / Validado TOML | Novo / Próprio |
| `gradle/wrapper/gradle-wrapper.properties` | Wrapper Gradle | Fixa distribuição Gradle 8.11.1 | `gradlew` | — | Gradle 8.11.1 | Timeout de rede configurado | — | Salvo | Novo / Próprio |
| `gradle.properties` | Propriedades JVM/Android | Flags de memória, AndroidX e R class | Gradle | — | JVM | — | — | Salvo | Novo / Próprio |
| `app/build.gradle.kts` | Config módulo `:app` | Package ID `com.nexaforge.studio`, SDK/NDK, debug signing, Compose | Gradle | `src/main/cpp/CMakeLists.txt` | AndroidX, Compose, Navigation | `proguard-rules.pro` | — | Salvo | Novo / Próprio |
| `app/proguard-rules.pro` | Regras ProGuard | Preserva métodos `native` JNI | R8/ProGuard | — | — | — | — | Salvo | Novo / Próprio |
| `app/src/main/AndroidManifest.xml` | Manifesto Android | Declara `NexaForgeApp` e `MainActivity` | Sistema Android | `NexaForgeApp`, `MainActivity` | Android SDK 35 | `allowBackup="false"` | Validado via XML parser | Salvo / Validado XML | Novo / Próprio |
| `app/src/main/res/values/strings.xml` | Recursos de texto | Define `app_name` | `AndroidManifest.xml` | — | — | — | Validado via XML parser | Salvo / Validado XML | Novo / Próprio |
| `app/src/main/res/values/themes.xml` | Tema base XML | Herda `Material.Light.NoActionBar` | `AndroidManifest.xml` | — | Android SDK | — | Validado via XML parser | Salvo / Validado XML | Novo / Próprio |
| `app/src/main/cpp/CMakeLists.txt` | Build nativo CMake | Compila `libnexaforge_native.so` C++17 | `app/build.gradle.kts` | `nexaforge_jni.cpp` | Android NDK / CMake 3.22.1 | — | — | Salvo | Novo / Próprio |
| `app/src/main/cpp/nexaforge_jni.cpp` | Ponte JNI inicial | Retorna ABI compilada (`arm64-v8a`) | `NexaForgeApp.kt` | JNI `env` | NDK JNI headers | Verifica `#if defined(__aarch64__)` | — | Salvo | Novo / Próprio |
| `app/src/main/java/com/nexaforge/studio/NexaForgeApp.kt` | `NexaForgeApp` | Inicializa app e carrega `nexaforge_native` com segurança | Sistema Android | `nativeAbiInfo()` | Android Application | `try/catch(UnsatisfiedLinkError)` | — | Salvo | Novo / Próprio |
| `app/src/main/java/com/nexaforge/studio/ui/theme/Theme.kt` | `NexaForgeTheme` | Tema minimalista Material 3 claro/escuro | `MainActivity.kt` | `MaterialTheme` | Compose Material 3 | Fallback claro/escuro | — | Salvo | Novo / Próprio |
| `app/src/main/java/com/nexaforge/studio/navigation/Routes.kt` | `Routes` | Constantes de rotas da Etapa 1 | `AppNavHost.kt`, `RoutesTest.kt` | — | Kotlin stdlib | — | `RoutesTest.kt` (não compilado aqui) | Salvo | Novo / Próprio |
| `app/src/main/java/com/nexaforge/studio/navigation/AppNavHost.kt` | `AppNavHost`, `StageOneShellScreen` | `NavHost` e tela base Etapa 1 | `MainActivity.kt` | `Routes`, `BuildConfig` | Compose Navigation, Material 3 | Exibe status nativo real | `MainActivityLaunchTest.kt` | Salvo | Novo / Próprio |
| `app/src/main/java/com/nexaforge/studio/MainActivity.kt` | `MainActivity` | Entry point UI edge-to-edge | Sistema Android | `NexaForgeTheme`, `AppNavHost` | Activity Compose | Null-safe `NexaForgeApp` cast | `MainActivityLaunchTest.kt` | Salvo | Novo / Próprio |
| `app/src/test/java/com/nexaforge/studio/RoutesTest.kt` | `RoutesTest` | Testa unicidade e nome das rotas Etapa 1 | Runner JUnit4 | `Routes` | JUnit4 | Asserções explícitas | Unit test (pendente JDK/Gradle) | Salvo | Novo / Próprio |
| `app/src/androidTest/java/com/nexaforge/studio/MainActivityLaunchTest.kt` | `MainActivityLaunchTest` | Smoke test de abertura da `MainActivity` | Runner AndroidJUnit4 | `MainActivity` | Compose UI Test, AndroidX JUnit | — | Instrumented test (pendente SDK/device) | Salvo | Novo / Próprio |
