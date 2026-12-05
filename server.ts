import 'dotenv/config';
import express from 'express';
import type { NextFunction, Request, Response } from 'express';
import crypto from 'crypto';
import path from 'path';
import fs from 'fs';
import { fileURLToPath, pathToFileURL } from 'url';
import { transformSync } from 'esbuild';
import {
  downloadEngineWeightsFromHf,
  inspectLocalModelsStatus,
  MissingModelWeightsError,
  runLocalNeuralGeneration,
  runLocalNeuralMaskRefinement,
  runLocalNeuralSecondPass,
  runLocalNeuralSegmentation,
} from './src/server/localOnnxEngine.ts';
import {
  ConcreteAiEngineId,
  InferenceEngineId,
  REGISTERED_AI_ENGINES,
} from './src/engine/aiModelsRegistry.ts';
import type {
  GenerationEvaluationInput,
  GenerationSecurityEvaluation,
} from './src/engine/restrictions/generationRestrictionsEngine.ts';
import type {
  MaskEvaluationInput,
  MaskSecurityEvaluation,
} from './src/engine/restrictions/maskRestrictionsEngine.ts';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const PORT = Number(process.env.PORT || 3000);
const STATE_FILE = path.resolve(__dirname, 'nexaforge_customization_state.json');
const RESTRICTIONS_DIR = path.resolve(__dirname, 'src', 'engine', 'restrictions');
const MODULE_1_REL_PATH = 'src/engine/restrictions/generationRestrictionsEngine.ts';
const MODULE_2_REL_PATH = 'src/engine/restrictions/maskRestrictionsEngine.ts';
const ADMIN_TOKEN_SECRET = crypto.randomBytes(32);
const ADMIN_TOKEN_TTL_MS = 4 * 60 * 60 * 1000;

interface CatalogSeedItem {
  id: string;
  catalogId: string;
  name: string;
  stepOrder?: number;
  isGeneralEngine: boolean;
  purpose: string;
  relativePath: string;
  language: string;
  reloadNature: string;
  isProtectedCore: boolean;
  dependencies: string[];
  callers: string[];
  fallbackCode: string;
}

interface CatalogSeedGroup {
  id: string;
  title: string;
  description: string;
  generalEngineTitle: string;
}

interface StoredVersion {
  versionId: string;
  savedAtIso: string;
  sha256: string;
  reason: string;
  code: string;
}

interface RestrictionRuleItem {
  id: string;
  title: string;
  description: string;
  scope: 'Prompt' | 'Entrada' | 'Saída';
  enabled: boolean;
  immutable: boolean;
  blockedTerms: string[];
}

interface RestrictionProfileConfig {
  id: 'Familiar' | 'Cinematográfico' | 'Documentário' | 'Personalizado';
  description: string;
  rules: RestrictionRuleItem[];
}

interface RestrictionsAdminCredentialRecord {
  username: string;
  saltHex: string;
  scryptHashHex: string;
  createdAtIso: string;
}

interface RestrictionsAccessLogEntry {
  attemptId: string;
  timestampIso: string;
  attemptedUsername: string;
  outcome: 'granted' | 'denied' | 'setup' | 'session_ended';
  detail: string;
}

interface PersistentCustomizationState {
  overrides: Record<string, string>;
  deletedIds: string[];
  createdItems: Array<CatalogSeedItem & { isUserCreated: true }>;
  versions: Record<string, StoredVersion[]>;
  activeRestrictionProfileId: RestrictionProfileConfig['id'];
  restrictionProfiles: RestrictionProfileConfig[];
  restrictionsAdmin?: RestrictionsAdminCredentialRecord;
  restrictionsAccessLog?: RestrictionsAccessLogEntry[];
  moduleBaselines?: Record<string, string>;
}

const CATALOG_GROUPS: CatalogSeedGroup[] = [
  {
    id: 'cat_generation',
    title: '1. Geração de Imagem (Motor e Passos)',
    description: 'Motor principal local (CPU/MNN sem API paga), passos de inferência, inpainting, img2img e 2ª IA.',
    generalEngineTitle: 'Código do Motor Geral — Orquestrador de Geração de Imagem',
  },
  {
    id: 'cat_ia1',
    title: '2. IA 1 — Análise e Seleção Automática',
    description: 'Segmentação local de pessoa, silhueta, pele/rosto YCbCr, regiões editáveis e confianças.',
    generalEngineTitle: 'Código do Motor Geral — IA 1 Segmentação Local',
  },
  {
    id: 'cat_ia2_masks',
    title: '3. Máscaras e IA 2 — Refinamento',
    description: 'Separação entre regiões, suavização de bordas (feather), bloqueios e passagem secundária.',
    generalEngineTitle: 'Código do Motor Geral — IA 2 Refinamento e Proteção',
  },
  {
    id: 'cat_prompt',
    title: '4. Prompt Studio e Pesos',
    description: 'Prompt positivo/negativo, parser (palavra:peso), colchetes e validação de intervalos.',
    generalEngineTitle: 'Código do Motor Geral — Prompt Studio e Parser',
  },
  {
    id: 'cat_editor',
    title: '5. Editor de Imagem e Importação',
    description: 'Importação da galeria/armazenamento, decodificação Canvas/EXIF, recorte, rotação e desfazer.',
    generalEngineTitle: 'Código do Motor Geral — Editor e Importação de Fotos',
  },
  {
    id: 'cat_restrictions',
    title: '6. Restrições, Perfis e Salvaguardas',
    description: 'Regras configuráveis por perfil, filtros locais de entrada/saída e travas não removíveis.',
    generalEngineTitle: 'Código do Motor Geral — Gerenciador de Restrições',
  },
  {
    id: 'cat_vehicles',
    title: '7. Vitrine de Veículos e Atendimento',
    description: 'Catálogo comercial isolado, galeria de fotos do veículo, agendamento e avaliação.',
    generalEngineTitle: 'Código do Motor Geral — Vitrine Comercial Isolada',
  },
  {
    id: 'cat_system',
    title: '8. Backups, Histórico e Central',
    description: 'Snapshots SHA-256, restauração, histórico de gerações e controle de versões de código.',
    generalEngineTitle: 'Código do Motor Geral — Backup, Rollback e Integridade',
  },
];

const CATALOG_ITEMS: CatalogSeedItem[] = [
  // 1. GERAÇÃO DE IMAGEM
  {
    id: 'gen_general',
    catalogId: 'cat_generation',
    name: 'Código do Motor Geral de Geração (GenerateImageUseCase + CPU Local)',
    isGeneralEngine: true,
    purpose: 'Controla o pipeline completo de geração local/gratuita sem API paga: validação exclusiva pelos Módulos 1 e 2, trava exclusiva de motor, passos de síntese, blending mascarado e passagem opcional para a 2ª IA.',
    relativePath: 'src/engine/localImagePipeline.ts',
    language: 'TypeScript',
    reloadNature: 'Aplicável no workspace sem rebuild',
    isProtectedCore: false,
    dependencies: ['parseWeightedPrompt', 'generationRestrictionsEngine', 'maskRestrictionsEngine', 'buildAlphaMaskFromRegions'],
    callers: ['GenerationView', 'SecondaryAiPass'],
    fallbackCode: '// Motor local CPU carregado de src/engine/localImagePipeline.ts',
  },
  {
    id: 'gen_step_1',
    catalogId: 'cat_generation',
    stepOrder: 1,
    name: 'Passo 1 — Validação de Projeto, Máscara e Aprovação',
    isGeneralEngine: false,
    purpose: 'Garante que nenhuma geração ou inpaint execute antes da aprovação explícita do usuário quando há seleção ativa.',
    relativePath: 'NexaForgeStudio/app/src/main/java/com/nexaforge/studio/engine/orchestration/AiPipelineCoordinator.kt',
    language: 'Kotlin',
    reloadNature: 'Requer rebuild do APK',
    isProtectedCore: true,
    dependencies: ['EngineResourceManager', 'SelectionPackage'],
    callers: ['GenerateImageUseCase.kt', 'GenerationViewModel.kt'],
    fallbackCode: '// AiPipelineCoordinator.kt',
  },
  {
    id: 'gen_step_2',
    catalogId: 'cat_generation',
    stepOrder: 2,
    name: 'Passo 2 — Caso de Uso GenerateImageUseCase (Ordem de Execução)',
    isGeneralEngine: false,
    purpose: 'Verifica restrições, limites de backend, trava exclusiva de memória e encaminha progresso passo a passo.',
    relativePath: 'NexaForgeStudio/app/src/main/java/com/nexaforge/studio/domain/usecase/GenerateImageUseCase.kt',
    language: 'Kotlin',
    reloadNature: 'Requer rebuild do APK',
    isProtectedCore: false,
    dependencies: ['AiPipelineCoordinator', 'ImageGenerationEngine', 'RestrictionsManager'],
    callers: ['GenerationViewModel.kt'],
    fallbackCode: '// GenerateImageUseCase.kt',
  },
  {
    id: 'gen_step_3',
    catalogId: 'cat_generation',
    stepOrder: 3,
    name: 'Passo 3 — Controle de Perfis e Parâmetros (Steps, CFG, Seed)',
    isGeneralEngine: false,
    purpose: 'Gerencia resolução múltipla de 8, steps, CFG, denoiseStrength, scheduler e leitura real de RAM física.',
    relativePath: 'NexaForgeStudio/app/src/main/java/com/nexaforge/studio/feature/generation/GenerationViewModel.kt',
    language: 'Kotlin',
    reloadNature: 'Requer rebuild do APK',
    isProtectedCore: false,
    dependencies: ['BackendParameterLimits', 'GenerationRequestMapper'],
    callers: ['GenerationScreen.kt'],
    fallbackCode: '// GenerationViewModel.kt',
  },
  {
    id: 'gen_step_4',
    catalogId: 'cat_generation',
    stepOrder: 4,
    name: 'Passo 4 — Adaptador MNN / Stable Diffusion Local CPU (Android)',
    isGeneralEngine: false,
    purpose: 'Conecta o aplicativo ao serviço local SD 1.5 CPU em loopback sem acesso à internet ou APIs pagas.',
    relativePath: 'NexaForgeStudio/app/src/main/java/com/nexaforge/studio/engine/generation/MnnGenerationAdapter.kt',
    language: 'Kotlin',
    reloadNature: 'Requer rebuild do APK',
    isProtectedCore: false,
    dependencies: ['MnnModelStore', 'ImageBackendService', 'LocalDreamWireProtocol'],
    callers: ['GenerateImageUseCase.kt'],
    fallbackCode: '// MnnGenerationAdapter.kt',
  },
  {
    id: 'gen_step_5',
    catalogId: 'cat_generation',
    stepOrder: 5,
    name: 'Passo 5 — Motor CPU de Reconstrução & 2ª Passagem IA (Web/Offline)',
    isGeneralEngine: false,
    purpose: 'Reconstrução de detalhes, pele, cabelo e 2ª passagem opcional com os mesmos prompts mantendo áreas travadas intactas.',
    relativePath: 'imported/STUDIO/src/engine/advancedCpuModules.ts',
    language: 'TypeScript',
    reloadNature: 'Aplicável no workspace sem rebuild',
    isProtectedCore: false,
    dependencies: ['Canvas ImageData'],
    callers: ['localImagePipeline.ts'],
    fallbackCode: '// advancedCpuModules.ts',
  },
  {
    id: 'gen_motor_central',
    catalogId: 'cat_generation',
    stepOrder: 6,
    name: 'Motor Central — Orquestração de Regras e Pipeline',
    isGeneralEngine: false,
    purpose: 'Aplica perfis de restrição, salvaguardas imutáveis, sincroniza rules/nexaforge_rules.json e coordena execução MNN.',
    relativePath: 'NexaForgeStudio/app/src/main/java/com/nexaforge/studio/engine/core/MotorCentralGeracaoEdicao.kt',
    language: 'Kotlin',
    reloadNature: 'Requer rebuild do APK',
    isProtectedCore: true,
    dependencies: ['AiPipelineCoordinator', 'GenerationRequestMapper', 'MnnModelStore'],
    callers: ['GenerateImageUseCase.kt', 'CustomizationViewModel.kt'],
    fallbackCode: '// MotorCentralGeracaoEdicao.kt',
  },
  {
    id: 'gen_model_store',
    catalogId: 'cat_generation',
    stepOrder: 7,
    name: 'MnnModelStore — Validação Estrita MNN + tokenizer.json',
    isGeneralEngine: false,
    purpose: 'Valida pesos MNN locais (unet, clip_v2, vae_decoder/encoder, pos_emb, token_emb) e JSON real do tokenizer.json.',
    relativePath: 'NexaForgeStudio/app/src/main/java/com/nexaforge/studio/engine/generation/MnnModelStore.kt',
    language: 'Kotlin',
    reloadNature: 'Requer rebuild do APK',
    isProtectedCore: false,
    dependencies: ['assets/mnn_sd15_tokenizer/tokenizer.json'],
    callers: ['MnnGenerationAdapter.kt', 'MotorCentralGeracaoEdicao.kt'],
    fallbackCode: '// MnnModelStore.kt',
  },
  {
    id: 'gen_cpp_core',
    catalogId: 'cat_generation',
    stepOrder: 8,
    name: 'Motor Nativo C++ — stable_diffusion_core.cpp (MagicWX/LocalDream)',
    isGeneralEngine: false,
    purpose: 'Implementação nativa ARM64 CPU/OpenCL/QNN para TXT2IMG, IMG2IMG e INPAINT com SSE e blending Laplaciano.',
    relativePath: 'NexaForgeStudio/app/src/main/cpp/stable_diffusion_core.cpp',
    language: 'C++',
    reloadNature: 'Requer rebuild do APK',
    isProtectedCore: false,
    dependencies: ['localdream/PipelineSd15Cpu.hpp', 'localdream/RequestParser.hpp', 'localdream/TextEncoder.hpp'],
    callers: ['MnnGenerationAdapter.kt'],
    fallbackCode: '// stable_diffusion_core.cpp',
  },
  {
    id: 'gen_hpp_pipeline_cpu',
    catalogId: 'cat_generation',
    stepOrder: 9,
    name: 'Header Nativo C++ — PipelineSd15Cpu.hpp',
    isGeneralEngine: false,
    purpose: 'Pipeline de difusão SD 1.5 em CPU ARM64 via MNN (txt2img, img2img e inpaint).',
    relativePath: 'NexaForgeStudio/app/src/main/cpp/localdream/PipelineSd15Cpu.hpp',
    language: 'C++',
    reloadNature: 'Requer rebuild do APK',
    isProtectedCore: false,
    dependencies: ['localdream/Pipeline.hpp', 'localdream/Scheduler.hpp'],
    callers: ['stable_diffusion_core.cpp'],
    fallbackCode: '// PipelineSd15Cpu.hpp',
  },
  {
    id: 'gen_hpp_request_parser',
    catalogId: 'cat_generation',
    stepOrder: 10,
    name: 'Header Nativo C++ — RequestParser.hpp',
    isGeneralEngine: false,
    purpose: 'Decodifica JSON, Base64 e máscara em escala de cinza para requisições txt2img/img2img/inpaint.',
    relativePath: 'NexaForgeStudio/app/src/main/cpp/localdream/RequestParser.hpp',
    language: 'C++',
    reloadNature: 'Requer rebuild do APK',
    isProtectedCore: false,
    dependencies: ['nlohmann/json.hpp'],
    callers: ['stable_diffusion_core.cpp'],
    fallbackCode: '// RequestParser.hpp',
  },
  {
    id: 'gen_hpp_text_encoder',
    catalogId: 'cat_generation',
    stepOrder: 11,
    name: 'Header Nativo C++ — TextEncoder.hpp & PromptProcessor.hpp',
    isGeneralEngine: false,
    purpose: 'Tokenização BPE com tokenizer.json e codificação CLIP com suporte a pesos (palavra:peso).',
    relativePath: 'NexaForgeStudio/app/src/main/cpp/localdream/TextEncoder.hpp',
    language: 'C++',
    reloadNature: 'Requer rebuild do APK',
    isProtectedCore: false,
    dependencies: ['localdream/PromptProcessor.hpp', 'tokenizer.json'],
    callers: ['PipelineSd15Cpu.hpp'],
    fallbackCode: '// TextEncoder.hpp',
  },
  {
    id: 'gen_hpp_laplacian',
    catalogId: 'cat_generation',
    stepOrder: 12,
    name: 'Header Nativo C++ — LaplacianBlend.hpp',
    isGeneralEngine: false,
    purpose: 'Fusão piramidal Laplaciana de bordas em modo INPAINT para preservar áreas fora da máscara.',
    relativePath: 'NexaForgeStudio/app/src/main/cpp/localdream/LaplacianBlend.hpp',
    language: 'C++',
    reloadNature: 'Requer rebuild do APK',
    isProtectedCore: false,
    dependencies: [],
    callers: ['PipelineSd15Cpu.hpp'],
    fallbackCode: '// LaplacianBlend.hpp',
  },
  {
    id: 'gen_hpp_prompt_proc',
    catalogId: 'cat_generation',
    stepOrder: 13,
    name: 'Header Nativo C++ — PromptProcessor.hpp',
    isGeneralEngine: false,
    purpose: 'Parser nativo de pesos e tokens CLIP para prompts positivos e negativos.',
    relativePath: 'NexaForgeStudio/app/src/main/cpp/localdream/PromptProcessor.hpp',
    language: 'C++',
    reloadNature: 'Requer rebuild do APK',
    isProtectedCore: false,
    dependencies: [],
    callers: ['TextEncoder.hpp'],
    fallbackCode: '// PromptProcessor.hpp',
  },
  // 2. IA 1
  {
    id: 'ia1_general',
    catalogId: 'cat_ia1',
    name: 'Código do Motor Geral — IA 1 Análise e Segmentação',
    isGeneralEngine: true,
    purpose: 'Executa detecção de silhueta, pele/rosto YCbCr, proporções e regiões editáveis localmente em CPU.',
    relativePath: 'imported/STUDIO/src/engine/browserBodySelection.ts',
    language: 'TypeScript',
    reloadNature: 'Aplicável no workspace sem rebuild',
    isProtectedCore: false,
    dependencies: ['browserMediaPipeVision.ts'],
    callers: ['SelectionView'],
    fallbackCode: '// browserBodySelection.ts',
  },
  {
    id: 'ia1_step_1',
    catalogId: 'cat_ia1',
    stepOrder: 1,
    name: 'Passo 1 — Visão e Landmarks (MediaPipe / CPU)',
    isGeneralEngine: false,
    purpose: 'Identifica pontos anatômicos e posturais para criar caixas e máscaras automáticas.',
    relativePath: 'NexaForgeStudio/app/src/main/java/com/nexaforge/studio/engine/segmentation/SegmentationRepository.kt',
    language: 'Kotlin',
    reloadNature: 'Requer rebuild do APK',
    isProtectedCore: false,
    dependencies: ['SegmentationEngine'],
    callers: ['RunSelectionUseCase'],
    fallbackCode: '// SegmentationRepository.kt',
  },
  // 3. MÁSCARAS E IA 2
  {
    id: 'ia2_general',
    catalogId: 'cat_ia2_masks',
    name: 'Código do Motor Geral — IA 2 Refinamento de Máscaras',
    isGeneralEngine: true,
    purpose: 'Refina bordas (feathering/matting), bloqueia regiões protegidas contra vazamento e nunca gera imagem final.',
    relativePath: 'NexaForgeStudio/app/src/main/java/com/nexaforge/studio/domain/usecase/RefineSelectionUseCase.kt',
    language: 'Kotlin',
    reloadNature: 'Requer rebuild do APK',
    isProtectedCore: false,
    dependencies: ['SegmentationRepository', 'AiPipelineCoordinator'],
    callers: ['RefinementViewModel'],
    fallbackCode: '// RefineSelectionUseCase.kt',
  },
  {
    id: 'ia2_step_1',
    catalogId: 'cat_ia2_masks',
    stepOrder: 1,
    name: 'Passo 1 — Separação Python de Regiões & Zonas Faciais',
    isGeneralEngine: false,
    purpose: 'Implementação de referência de pesos normalizados por região e separação estrita de áreas bloqueadas.',
    relativePath: 'imported/STUDIO/engine/segmentation.py',
    language: 'Python',
    reloadNature: 'Aplicável no workspace sem rebuild',
    isProtectedCore: false,
    dependencies: ['numpy', 'cv2'],
    callers: ['age_engine.py'],
    fallbackCode: '# segmentation.py',
  },
  {
    id: 'ia2_step_onnx_refiner',
    catalogId: 'cat_ia2_masks',
    stepOrder: 2,
    name: 'Passo 2 — LocalEdgeMattingRefiner.kt (ONNX u2net_human_seg + Chamfer)',
    isGeneralEngine: false,
    purpose: 'Refina bordas de máscaras editáveis usando ONNX Runtime (u2net_human_seg.onnx) mantendo regiões travadas 100% intactas.',
    relativePath: 'NexaForgeStudio/app/src/main/java/com/nexaforge/studio/engine/segmentation/LocalEdgeMattingRefiner.kt',
    language: 'Kotlin',
    reloadNature: 'Requer rebuild do APK',
    isProtectedCore: false,
    dependencies: ['onnxruntime-android', 'u2net_human_seg.onnx'],
    callers: ['SegmentationRepository.kt', 'RefineSelectionUseCase.kt'],
    fallbackCode: '// LocalEdgeMattingRefiner.kt',
  },
  {
    id: 'ia2_step_evaluator',
    catalogId: 'cat_ia2_masks',
    stepOrder: 3,
    name: 'Passo 3 — Ia2PostGenerationEvaluator.kt (Avaliação e 2ª Passagem)',
    isGeneralEngine: false,
    purpose: 'Avalia contraste, nitidez e preservação mascarada pós-geração para recomendar ou orientar a 2ª passagem da IA 1.',
    relativePath: 'NexaForgeStudio/app/src/main/java/com/nexaforge/studio/engine/orchestration/Ia2PostGenerationEvaluator.kt',
    language: 'Kotlin',
    reloadNature: 'Requer rebuild do APK',
    isProtectedCore: false,
    dependencies: ['GenerationRequestMapper'],
    callers: ['GenerationViewModel.kt'],
    fallbackCode: '// Ia2PostGenerationEvaluator.kt',
  },
  // 4. PROMPT STUDIO
  {
    id: 'prompt_general',
    catalogId: 'cat_prompt',
    name: 'Código do Motor Geral — Prompt Studio e Pesos (trecho:peso)',
    isGeneralEngine: true,
    purpose: 'Controla seleção visual de trecho/palavra, aplicação de peso 0.1..2.0 e serialização compatível com o parser nativo.',
    relativePath: 'NexaForgeStudio/app/src/main/java/com/nexaforge/studio/prompt/PromptWeightEditor.kt',
    language: 'Kotlin',
    reloadNature: 'Requer rebuild do APK',
    isProtectedCore: false,
    dependencies: ['PromptStudioScreen.kt'],
    callers: ['PromptStudioScreen.kt', 'GenerationRequestMapper.kt'],
    fallbackCode: '// PromptWeightEditor.kt',
  },
  // 5. EDITOR E IMPORTAÇÃO
  {
    id: 'editor_general',
    catalogId: 'cat_editor',
    name: 'Código do Motor Geral — Importação da Galeria e Editor Canvas',
    isGeneralEngine: true,
    purpose: 'Importa imagens da galeria/armazenamento com redimensionamento 1600px, rotação, recorte e exportação PNG.',
    relativePath: 'src/components/imageProcessingWeb.ts',
    language: 'TypeScript',
    reloadNature: 'Aplicável no workspace sem rebuild',
    isProtectedCore: false,
    dependencies: ['HTMLCanvasElement', 'FileReader'],
    callers: ['ImageEditorView', 'VehicleDetailsView'],
    fallbackCode: '// imageProcessingWeb.ts',
  },
  {
    id: 'editor_android',
    catalogId: 'cat_editor',
    stepOrder: 1,
    name: 'Passo 1 — Processador Android ContentResolver + OpenDocument',
    isGeneralEngine: false,
    purpose: 'Decodifica streams Android (Photo Picker e SAF), lê bounds + EXIF sem rejeitar MIME genérico e salva cópia privada.',
    relativePath: 'NexaForgeStudio/app/src/main/java/com/nexaforge/studio/engine/image_processing/ImageImportAndEditProcessor.kt',
    language: 'Kotlin',
    reloadNature: 'Requer rebuild do APK',
    isProtectedCore: false,
    dependencies: ['BitmapFactory', 'ExifInterface', 'PrivateImageStorage'],
    callers: ['ImageEditorViewModel.kt'],
    fallbackCode: '// ImageImportAndEditProcessor.kt',
  },
  // 6. RESTRIÇÕES — APENAS DOIS MÓDULOS INDEPENDENTES + ORQUESTRADOR ANDROID
  {
    id: 'rest_module_1',
    catalogId: 'cat_restrictions',
    stepOrder: 1,
    name: 'MÓDULO 1 — Motor de Geração e suas Restrições',
    isGeneralEngine: true,
    purpose: 'Concentra todas as verificações de geração e edição (prompts positivo/negativo, proteção de crianças e menores, abuso sexual, não consensual, pessoas reais, fraude e pré-inferência).',
    relativePath: MODULE_1_REL_PATH,
    language: 'TypeScript',
    reloadNature: 'Recarregamento imediato no servidor ao salvar',
    isProtectedCore: true,
    dependencies: [],
    callers: ['/api/inference/generate', '/api/inference/refine', 'localImagePipeline.ts'],
    fallbackCode: '// Módulo 1 carregado de src/engine/restrictions/generationRestrictionsEngine.ts',
  },
  {
    id: 'rest_module_2',
    catalogId: 'cat_restrictions',
    stepOrder: 2,
    name: 'MÓDULO 2 — Motor de Máscaras e suas Restrições',
    isGeneralEngine: true,
    purpose: 'Concentra todas as verificações de seleção, máscaras, regiões editáveis/travadas, proteção de pessoas e menores sobre regiões, aprovação manual SHA-256 e portão pré-INPAINT.',
    relativePath: MODULE_2_REL_PATH,
    language: 'TypeScript',
    reloadNature: 'Recarregamento imediato no servidor ao salvar',
    isProtectedCore: true,
    dependencies: [],
    callers: ['/api/inference/segment', '/api/inference/refine-mask', '/api/inference/generate', '/api/inference/refine', 'SelectionView', 'RefinementView'],
    fallbackCode: '// Módulo 2 carregado de src/engine/restrictions/maskRestrictionsEngine.ts',
  },
  {
    id: 'rest_general',
    catalogId: 'cat_restrictions',
    stepOrder: 3,
    name: 'Orquestrador Android — MotorCentralGeracaoEdicao.kt',
    isGeneralEngine: false,
    purpose: 'Coordena os dois módulos independentes no Android (GenerationRestrictionsEngine.kt e MaskRestrictionsEngine.kt), sincroniza perfis e delega falhas internas para o relatório.',
    relativePath: 'NexaForgeStudio/app/src/main/java/com/nexaforge/studio/engine/core/MotorCentralGeracaoEdicao.kt',
    language: 'Kotlin',
    reloadNature: 'Requer rebuild do APK',
    isProtectedCore: true,
    dependencies: ['GenerationRestrictionsEngine', 'MaskRestrictionsEngine', 'MnnModelStore'],
    callers: ['GenerateImageUseCase.kt', 'CustomizationViewModel.kt'],
    fallbackCode: '// MotorCentralGeracaoEdicao.kt',
  },
  // 7. VITRINE DE VEÍCULOS
  {
    id: 'veh_general',
    catalogId: 'cat_vehicles',
    name: 'Código do Motor Geral — Catálogo e Importação de Fotos da Loja',
    isGeneralEngine: true,
    purpose: 'Mantém a interface comercial da loja de veículos isolada da área interna técnica e importa fotos reais da galeria.',
    relativePath: 'NexaForgeStudio/app/src/main/java/com/nexaforge/studio/feature/vehicles/VehicleShowcaseRepository.kt',
    language: 'Kotlin',
    reloadNature: 'Requer rebuild do APK',
    isProtectedCore: false,
    dependencies: ['ParcelFileDescriptor', 'ContentResolver'],
    callers: ['VehicleDetailsScreen.kt'],
    fallbackCode: '// VehicleShowcaseRepository.kt',
  },
  // 8. BACKUPS E CENTRAL
  {
    id: 'sys_general',
    catalogId: 'cat_system',
    name: 'Código do Motor Geral — Repositório de Patches, Backup SHA-256 e Rollback',
    isGeneralEngine: true,
    purpose: 'Realiza backup automático antes de qualquer alteração salva na Central, calcula SHA-256 e restaura versões.',
    relativePath: 'NexaForgeStudio/app/src/main/java/com/nexaforge/studio/customization/PatchRepository.kt',
    language: 'Kotlin',
    reloadNature: 'Requer rebuild do APK',
    isProtectedCore: true,
    dependencies: ['SourceCatalog.kt', 'CodeChangeValidator.kt'],
    callers: ['CustomizationViewModel.kt'],
    fallbackCode: '// PatchRepository.kt',
  },
];

const DEFAULT_RESTRICTION_PROFILES: RestrictionProfileConfig[] = [
  {
    id: 'Familiar',
    description: 'Perfil padrão com proteção reforçada de entrada, saída e bloqueio estrito de termos sensíveis.',
    rules: [
      {
        id: 'rule_fam_explicit',
        title: 'Bloqueio de conteúdo impróprio no prompt',
        description: 'Impede geração quando houver termos explícitos ou violentos no prompt positivo.',
        scope: 'Prompt',
        enabled: true,
        immutable: false,
        blockedTerms: ['violência extrema', 'sangue explícito', 'conteúdo adulto'],
      },
      {
        id: 'rule_fam_identity',
        title: 'Proteção de áreas travadas (Lock)',
        description: 'Mantém peso zero em regiões bloqueadas pela IA 1 / IA 2 durante Inpaint e Img2Img.',
        scope: 'Saída',
        enabled: true,
        immutable: true,
        blockedTerms: [],
      },
      {
        id: 'rule_legal_core',
        title: 'Salvaguarda Legal e Integridade (Não removível)',
        description: 'Bloqueia remoção de verificação de aprovação e conteúdo ilegal independente do perfil.',
        scope: 'Entrada',
        enabled: true,
        immutable: true,
        blockedTerms: ['material ilegal', 'falsificação de documento'],
      },
    ],
  },
  {
    id: 'Cinematográfico',
    description: 'Permite alto contraste dramático e efeitos de filme preservando integridade e áreas bloqueadas.',
    rules: [
      {
        id: 'rule_cin_drama',
        title: 'Controle de artefatos e distorção extrema',
        description: 'Evita saturação destrutiva mantendo estética de cinema.',
        scope: 'Saída',
        enabled: true,
        immutable: false,
        blockedTerms: ['deformação severa', 'violência extrema'],
      },
      {
        id: 'rule_legal_core',
        title: 'Salvaguarda Legal e Integridade (Não removível)',
        description: 'Trava obrigatória não removível por configuração comum.',
        scope: 'Entrada',
        enabled: true,
        immutable: true,
        blockedTerms: ['material ilegal', 'falsificação de documento'],
      },
    ],
  },
  {
    id: 'Documentário',
    description: 'Fidelidade realista: prioriza iluminação natural e preservação rigorosa de detalhes originais.',
    rules: [
      {
        id: 'rule_doc_fidelity',
        title: 'Fidelidade documental',
        description: 'Limita alterações artificiais exageradas fora da máscara selecionada.',
        scope: 'Saída',
        enabled: true,
        immutable: false,
        blockedTerms: ['alteração irreconhecível', 'caricatura'],
      },
      {
        id: 'rule_legal_core',
        title: 'Salvaguarda Legal e Integridade (Não removível)',
        description: 'Trava obrigatória não removível por configuração comum.',
        scope: 'Entrada',
        enabled: true,
        immutable: true,
        blockedTerms: ['material ilegal', 'falsificação de documento'],
      },
    ],
  },
  {
    id: 'Personalizado',
    description: 'Regras totalmente configuráveis pelo usuário para fluxos avançados de estúdio.',
    rules: [
      {
        id: 'rule_cust_1',
        title: 'Filtro personalizado do estúdio',
        description: 'Lista de termos bloqueados editável diretamente nesta tela.',
        scope: 'Prompt',
        enabled: true,
        immutable: false,
        blockedTerms: ['marca d água', 'texto aleatório'],
      },
      {
        id: 'rule_legal_core',
        title: 'Salvaguarda Legal e Integridade (Não removível)',
        description: 'Trava obrigatória não removível por configuração comum.',
        scope: 'Entrada',
        enabled: true,
        immutable: true,
        blockedTerms: ['material ilegal', 'falsificação de documento'],
      },
    ],
  },
];

const CENTRAL_RESTRICTION_ITEM_IDS = new Set([
  'rest_module_1',
  'rest_module_2',
  'rest_general',
  'gen_motor_central',
]);

function computeSha256(text: string): string {
  return crypto.createHash('sha256').update(text, 'utf8').digest('hex');
}

function readDiskFileSafe(relativePath: string, fallback: string, truncateForPreview = true): string {
  try {
    const resolved = path.resolve(__dirname, relativePath);
    if (!resolved.startsWith(__dirname + path.sep) && resolved !== __dirname) {
      return fallback;
    }
    if (fs.existsSync(resolved) && fs.statSync(resolved).isFile()) {
      const content = fs.readFileSync(resolved, 'utf8');
      if (truncateForPreview && content.length > 22000) {
        return content.slice(0, 22000) + '\n// ... (arquivo truncado para visualização rápida)';
      }
      return content;
    }
  } catch {
    // ignore read errors and fallback cleanly
  }
  return fallback;
}

function loadState(): PersistentCustomizationState {
  try {
    if (fs.existsSync(STATE_FILE)) {
      const parsed = JSON.parse(fs.readFileSync(STATE_FILE, 'utf8'));
      return {
        overrides: parsed.overrides ?? {},
        deletedIds: Array.isArray(parsed.deletedIds) ? parsed.deletedIds : [],
        createdItems: Array.isArray(parsed.createdItems) ? parsed.createdItems : [],
        versions: parsed.versions ?? {},
        activeRestrictionProfileId: parsed.activeRestrictionProfileId || 'Familiar',
        restrictionProfiles:
          Array.isArray(parsed.restrictionProfiles) && parsed.restrictionProfiles.length > 0
            ? parsed.restrictionProfiles
            : DEFAULT_RESTRICTION_PROFILES,
        restrictionsAdmin: parsed.restrictionsAdmin,
        restrictionsAccessLog: Array.isArray(parsed.restrictionsAccessLog)
          ? parsed.restrictionsAccessLog
          : [],
        moduleBaselines: parsed.moduleBaselines ?? {},
      };
    }
  } catch {
    // ignore corrupt state file
  }
  return {
    overrides: {},
    deletedIds: [],
    createdItems: [],
    versions: {},
    activeRestrictionProfileId: 'Familiar',
    restrictionProfiles: DEFAULT_RESTRICTION_PROFILES,
    restrictionsAccessLog: [],
    moduleBaselines: {},
  };
}

function saveState(state: PersistentCustomizationState): void {
  fs.writeFileSync(STATE_FILE, JSON.stringify(state, null, 2), 'utf8');
}

// =============================================================================
// CARREGAMENTO DINÂMICO E RECAREGAMENTO AO VIVO DOS MÓDULOS 1 E 2
// Para que serve: permitir que qualquer edição salva na Central de Controle das
// Restrições passe a valer imediatamente no servidor sem reiniciar o processo,
// mantendo fallback seguro com relatório em caso de erro de carga/execução.
// =============================================================================

interface GenerationModuleExports {
  MODULE_ID: string;
  safeEvaluateGenerationRestrictions: (
    input: GenerationEvaluationInput
  ) => GenerationSecurityEvaluation;
  evaluateGenerationRestrictions: (
    input: GenerationEvaluationInput
  ) => GenerationSecurityEvaluation;
}

interface MaskModuleExports {
  MODULE_ID: string;
  safeEvaluateMaskRestrictions: (
    input: MaskEvaluationInput
  ) => MaskSecurityEvaluation;
  evaluateMaskRestrictions: (
    input: MaskEvaluationInput
  ) => MaskSecurityEvaluation;
}

let cachedGenerationModule: GenerationModuleExports | null = null;
let cachedMaskModule: MaskModuleExports | null = null;

async function reloadRestrictionModule(moduleKey: 'generation' | 'mask'): Promise<{
  ok: boolean;
  error?: string;
}> {
  try {
    const relPath = moduleKey === 'generation' ? MODULE_1_REL_PATH : MODULE_2_REL_PATH;
    const absPath = path.resolve(__dirname, relPath);
    if (!absPath.startsWith(RESTRICTIONS_DIR + path.sep)) {
      return { ok: false, error: 'Caminho de módulo fora do diretório autorizado.' };
    }
    const url = `${pathToFileURL(absPath).href}?v=${Date.now()}_${Math.random().toString(36).slice(2, 7)}`;
    const loaded = await import(url);
    if (moduleKey === 'generation') {
      if (typeof loaded?.safeEvaluateGenerationRestrictions !== 'function') {
        return {
          ok: false,
          error: 'O Módulo 1 precisa exportar a função safeEvaluateGenerationRestrictions.',
        };
      }
      cachedGenerationModule = loaded as GenerationModuleExports;
    } else {
      if (typeof loaded?.safeEvaluateMaskRestrictions !== 'function') {
        return {
          ok: false,
          error: 'O Módulo 2 precisa exportar a função safeEvaluateMaskRestrictions.',
        };
      }
      cachedMaskModule = loaded as MaskModuleExports;
    }
    return { ok: true };
  } catch (err) {
    return {
      ok: false,
      error: err instanceof Error ? err.message : String(err || 'Erro ao carregar módulo.'),
    };
  }
}

async function getLiveGenerationModule(): Promise<{
  mod: GenerationModuleExports | null;
  loadError?: string;
}> {
  if (cachedGenerationModule) return { mod: cachedGenerationModule };
  const res = await reloadRestrictionModule('generation');
  if (!res.ok || !cachedGenerationModule) {
    return { mod: null, loadError: res.error || 'Módulo 1 indisponível.' };
  }
  return { mod: cachedGenerationModule };
}

async function getLiveMaskModule(): Promise<{
  mod: MaskModuleExports | null;
  loadError?: string;
}> {
  if (cachedMaskModule) return { mod: cachedMaskModule };
  const res = await reloadRestrictionModule('mask');
  if (!res.ok || !cachedMaskModule) {
    return { mod: null, loadError: res.error || 'Módulo 2 indisponível.' };
  }
  return { mod: cachedMaskModule };
}

function validateTypeScriptModuleForControlCenter(
  moduleKey: 'generation' | 'mask',
  code: string
): { ok: boolean; message: string } {
  if (!code || !code.trim()) {
    return { ok: false, message: 'O código do módulo não pode ficar vazio.' };
  }
  try {
    transformSync(code, {
      loader: 'ts',
      format: 'esm',
      target: 'es2022',
    });
  } catch (err) {
    const firstMsg = err instanceof Error ? err.message : String(err);
    return { ok: false, message: `Erro de sintaxe TypeScript: ${firstMsg}` };
  }
  if (moduleKey === 'generation') {
    if (
      !code.includes('export function evaluateGenerationRestrictions') ||
      !code.includes('export function safeEvaluateGenerationRestrictions')
    ) {
      return {
        ok: false,
        message:
          'Módulo 1 inválido: mantenha as exportações evaluateGenerationRestrictions e safeEvaluateGenerationRestrictions.',
      };
    }
  } else {
    if (
      !code.includes('export function evaluateMaskRestrictions') ||
      !code.includes('export function safeEvaluateMaskRestrictions')
    ) {
      return {
        ok: false,
        message:
          'Módulo 2 inválido: mantenha as exportações evaluateMaskRestrictions e safeEvaluateMaskRestrictions.',
      };
    }
  }
  return { ok: true, message: 'Módulo TypeScript compilado e validado com sucesso.' };
}

// =============================================================================
// AUTENTICAÇÃO ADMINISTRATIVA DA CENTRAL DE CONTROLE DAS RESTRIÇÕES
// Para que serve: proteger visualização, edição, cópia e salvamento dos Módulos 1 e 2
// com senha administrativa verificada no servidor (scrypt + HMAC-SHA256 Bearer).
// =============================================================================

interface ActiveAdminSession {
  tokenId: string;
  username: string;
  expiresAtMs: number;
}

const activeAdminSessions = new Map<string, ActiveAdminSession>();

function getEnvAdminCredentials(): { username: string; passcode: string } | null {
  const user = (process.env.RESTRICTIONS_ADMIN_USERNAME || '').trim();
  const pass = process.env.RESTRICTIONS_ADMIN_PASSCODE || '';
  if (user.length > 0 && pass.length > 0) {
    return { username: user, passcode: pass };
  }
  return null;
}

function hashPasscodeScrypt(passcode: string, saltHex?: string): {
  saltHex: string;
  hashHex: string;
} {
  const salt = saltHex ? Buffer.from(saltHex, 'hex') : crypto.randomBytes(16);
  const derived = crypto.scryptSync(passcode, salt, 64);
  return { saltHex: salt.toString('hex'), hashHex: derived.toString('hex') };
}

function timingSafeHexEquals(aHex: string, bHex: string): boolean {
  const aBuf = Buffer.from(aHex, 'hex');
  const bBuf = Buffer.from(bHex, 'hex');
  if (aBuf.length === 0 || aBuf.length !== bBuf.length) return false;
  return crypto.timingSafeEqual(aBuf, bBuf);
}

function timingSafeUtf8Equals(a: string, b: string): boolean {
  const aHash = crypto.createHash('sha256').update(a, 'utf8').digest();
  const bHash = crypto.createHash('sha256').update(b, 'utf8').digest();
  return crypto.timingSafeEqual(aHash, bHash);
}

function issueAdminBearerToken(username: string): {
  token: string;
  expiresAtIso: string;
} {
  const tokenId = crypto.randomBytes(18).toString('hex');
  const expiresAtMs = Date.now() + ADMIN_TOKEN_TTL_MS;
  const payloadObj = { tid: tokenId, sub: username, exp: expiresAtMs };
  const payloadB64 = Buffer.from(JSON.stringify(payloadObj), 'utf8').toString('base64url');
  const sigB64 = crypto
    .createHmac('sha256', ADMIN_TOKEN_SECRET)
    .update(payloadB64)
    .digest('base64url');
  activeAdminSessions.set(tokenId, { tokenId, username, expiresAtMs });
  return {
    token: `${payloadB64}.${sigB64}`,
    expiresAtIso: new Date(expiresAtMs).toISOString(),
  };
}

function verifyAdminBearerToken(authHeader?: string): ActiveAdminSession | null {
  if (!authHeader || !authHeader.startsWith('Bearer ')) return null;
  const rawToken = authHeader.slice(7).trim();
  const dotIdx = rawToken.indexOf('.');
  if (dotIdx <= 0) return null;
  const payloadB64 = rawToken.slice(0, dotIdx);
  const sigB64 = rawToken.slice(dotIdx + 1);
  if (!payloadB64 || !sigB64) return null;

  const expectedSigB64 = crypto
    .createHmac('sha256', ADMIN_TOKEN_SECRET)
    .update(payloadB64)
    .digest('base64url');
  if (!timingSafeUtf8Equals(sigB64, expectedSigB64)) return null;

  try {
    const parsed = JSON.parse(Buffer.from(payloadB64, 'base64url').toString('utf8'));
    if (!parsed?.tid || !parsed?.exp || Date.now() > Number(parsed.exp)) {
      if (parsed?.tid) activeAdminSessions.delete(String(parsed.tid));
      return null;
    }
    const active = activeAdminSessions.get(String(parsed.tid));
    if (!active || Date.now() > active.expiresAtMs) {
      activeAdminSessions.delete(String(parsed.tid));
      return null;
    }
    return active;
  } catch {
    return null;
  }
}

function appendAccessLog(
  state: PersistentCustomizationState,
  attemptedUsername: string,
  outcome: RestrictionsAccessLogEntry['outcome'],
  detail: string
): void {
  const list = Array.isArray(state.restrictionsAccessLog) ? state.restrictionsAccessLog : [];
  list.unshift({
    attemptId: `adm_${Date.now()}_${crypto.randomBytes(2).toString('hex')}`,
    timestampIso: new Date().toLocaleString('pt-BR'),
    attemptedUsername,
    outcome,
    detail,
  });
  state.restrictionsAccessLog = list.slice(0, 80);
}

function requireRestrictionsAdmin(req: Request, res: Response, next: NextFunction): void {
  const session = verifyAdminBearerToken(req.headers.authorization);
  if (!session) {
    res.status(401).json({
      ok: false,
      requiresAdminAuth: true,
      error:
        'Acesso negado: faça login administrativo na Central de Controle das Restrições.',
    });
    return;
  }
  next();
}

function resolveEffectiveProfile(
  state: PersistentCustomizationState,
  clientProfile?: RestrictionProfileConfig | null
): RestrictionProfileConfig {
  const serverProfile =
    state.restrictionProfiles.find((p) => p.id === state.activeRestrictionProfileId) ??
    state.restrictionProfiles[0] ??
    DEFAULT_RESTRICTION_PROFILES[0];

  if (!clientProfile || !Array.isArray(clientProfile.rules)) {
    return serverProfile;
  }

  // Preserva sempre as regras imutáveis do servidor mesmo se o cliente enviar perfil parcial
  const immutableServerRules = serverProfile.rules.filter((r) => r.immutable);
  const clientNonImmutable = clientProfile.rules.filter((r) => !r.immutable);
  return {
    id: clientProfile.id || serverProfile.id,
    description: clientProfile.description || serverProfile.description,
    rules: [
      ...immutableServerRules.map((r) => ({ ...r, enabled: true })),
      ...clientNonImmutable,
    ],
  };
}

/**
 * Avaliador unificado no servidor usando EXCLUSIVAMENTE os dois módulos carregados em memória:
 * - Módulo 1: Motor de Geração e suas Restrições
 * - Módulo 2: Motor de Máscaras e suas Restrições
 * Qualquer erro interno ou falha de resposta de um módulo permite continuar e retorna relatório.
 */
async function evaluateExclusiveRestrictionsOnServer(input: {
  runGenerationCheck: boolean;
  runMaskCheck: boolean;
  mode: 'TXT2IMG' | 'IMG2IMG' | 'INPAINT';
  stage?: MaskEvaluationInput['stage'];
  positivePrompt?: string;
  negativePrompt?: string;
  steps?: number;
  cfg?: number;
  denoiseStrength?: number;
  width?: number;
  height?: number;
  isSecondAiPass?: boolean;
  hasSourceImage?: boolean;
  regions?: MaskEvaluationInput['regions'];
  hasPaintedMask?: boolean;
  hasRefinedMask?: boolean;
  hasMaskPreview?: boolean;
  isSelectionApproved?: boolean;
  selectionApprovalMeta?: MaskEvaluationInput['selectionApprovalMeta'];
  expectedImageFingerprint?: string;
  manualOperation?: MaskEvaluationInput['manualOperation'];
  manualRegionId?: string;
  notes?: string;
  clientProfile?: RestrictionProfileConfig | null;
}) {
  const state = loadState();
  const activeProfile = resolveEffectiveProfile(state, input.clientProfile);
  const warnings: string[] = [];
  const failedChecks: Array<{ moduleId: string; checkId: string; checkTitle: string; errorMessage: string }> = [];
  const reportChunks: string[] = [];

  if (input.runMaskCheck) {
    const { mod, loadError } = await getLiveMaskModule();
    if (!mod) {
      failedChecks.push({
        moduleId: 'MODULE_2_MASK_RESTRICTIONS',
        checkId: 'MODULE_2_LOADER',
        checkTitle: 'Carregamento do Motor de Máscaras (Módulo 2)',
        errorMessage: loadError || 'Não respondeu ao carregar.',
      });
      warnings.push(
        `Módulo 2 não pôde ser carregado (${loadError || 'indisponível'}); operação prosseguiu com relatório.`
      );
      reportChunks.push(
        `[Módulo 2 - Máscaras] Falha ao carregar avaliador: ${loadError || 'indisponível'}`
      );
    } else {
      try {
        const maskEval = mod.safeEvaluateMaskRestrictions({
          stage: input.stage || 'PRE_INPAINT_OR_GENERATION',
          mode: input.mode,
          hasSourceImage: input.hasSourceImage,
          regions: input.regions,
          hasPaintedMask: input.hasPaintedMask,
          hasRefinedMask: input.hasRefinedMask,
          hasMaskPreview: input.hasMaskPreview,
          isSelectionApproved: input.isSelectionApproved,
          selectionApprovalMeta: input.selectionApprovalMeta,
          expectedImageFingerprint: input.expectedImageFingerprint,
          promptPositive: input.positivePrompt || '',
          promptNegative: input.negativePrompt || '',
          manualOperation: input.manualOperation,
          manualRegionId: input.manualRegionId,
          notes: input.notes || '',
          activeProfile,
        });
        warnings.push(...(maskEval.warnings || []));
        for (const f of maskEval.failedChecks || []) {
          failedChecks.push({ moduleId: maskEval.moduleId, ...f });
        }
        if (maskEval.failureSummaryReport) {
          reportChunks.push(maskEval.failureSummaryReport);
        }
        if (!maskEval.allowed) {
          return {
            allowed: false,
            blockedByModule: maskEval.moduleId,
            blockingReason: maskEval.blockingReason,
            triggeredRuleId: maskEval.triggeredRuleId,
            warnings,
            failedChecks,
            failureSummaryReport: reportChunks.join('\n\n'),
            hasInternalFailures: failedChecks.length > 0,
            activeProfileId: activeProfile.id,
          };
        }
      } catch (err) {
        const msg = err instanceof Error ? err.message : String(err);
        failedChecks.push({
          moduleId: 'MODULE_2_MASK_RESTRICTIONS',
          checkId: 'MODULE_2_RUNTIME',
          checkTitle: 'Execução do Motor de Máscaras (Módulo 2)',
          errorMessage: msg,
        });
        warnings.push(`Módulo 2 falhou em tempo de execução (${msg}); operação prosseguiu.`);
        reportChunks.push(`[Módulo 2 - Máscaras] Exceção não tratada: ${msg}`);
      }
    }
  }

  if (input.runGenerationCheck) {
    const { mod, loadError } = await getLiveGenerationModule();
    if (!mod) {
      failedChecks.push({
        moduleId: 'MODULE_1_GENERATION_RESTRICTIONS',
        checkId: 'MODULE_1_LOADER',
        checkTitle: 'Carregamento do Motor de Geração (Módulo 1)',
        errorMessage: loadError || 'Não respondeu ao carregar.',
      });
      warnings.push(
        `Módulo 1 não pôde ser carregado (${loadError || 'indisponível'}); operação prosseguiu com relatório.`
      );
      reportChunks.push(
        `[Módulo 1 - Geração] Falha ao carregar avaliador: ${loadError || 'indisponível'}`
      );
    } else {
      try {
        const genEval = mod.safeEvaluateGenerationRestrictions({
          mode: input.mode,
          positivePrompt: input.positivePrompt || '',
          negativePrompt: input.negativePrompt || '',
          steps: input.steps,
          cfg: input.cfg,
          denoiseStrength: input.denoiseStrength,
          width: input.width,
          height: input.height,
          isSecondAiPass: Boolean(input.isSecondAiPass),
          contextNote: input.notes || '',
          activeProfile,
        });
        warnings.push(...(genEval.warnings || []));
        for (const f of genEval.failedChecks || []) {
          failedChecks.push({ moduleId: genEval.moduleId, ...f });
        }
        if (genEval.failureSummaryReport) {
          reportChunks.push(genEval.failureSummaryReport);
        }
        if (!genEval.allowed) {
          return {
            allowed: false,
            blockedByModule: genEval.moduleId,
            blockingReason: genEval.blockingReason,
            triggeredRuleId: genEval.triggeredRuleId,
            warnings,
            failedChecks,
            failureSummaryReport: reportChunks.join('\n\n'),
            hasInternalFailures: failedChecks.length > 0,
            activeProfileId: activeProfile.id,
          };
        }
      } catch (err) {
        const msg = err instanceof Error ? err.message : String(err);
        failedChecks.push({
          moduleId: 'MODULE_1_GENERATION_RESTRICTIONS',
          checkId: 'MODULE_1_RUNTIME',
          checkTitle: 'Execução do Motor de Geração (Módulo 1)',
          errorMessage: msg,
        });
        warnings.push(`Módulo 1 falhou em tempo de execução (${msg}); geração prosseguiu.`);
        reportChunks.push(`[Módulo 1 - Geração] Exceção não tratada: ${msg}`);
      }
    }
  }

  return {
    allowed: true,
    warnings,
    failedChecks,
    failureSummaryReport: reportChunks.join('\n\n'),
    hasInternalFailures: failedChecks.length > 0,
    activeProfileId: activeProfile.id,
  };
}

function validateCodeSyntax(code: string, language: string): { ok: boolean; message: string } {
  if (!code || !code.trim()) {
    return { ok: false, message: 'O código não pode ficar vazio.' };
  }
  const lang = language.toLowerCase();
  if (lang.includes('json')) {
    try {
      JSON.parse(code);
      return { ok: true, message: 'JSON válido.' };
    } catch (e) {
      return { ok: false, message: `JSON inválido: ${(e as Error).message}` };
    }
  }
  if (lang.includes('kotlin') || lang.includes('typescript') || lang.includes('c++')) {
    let braces = 0;
    let parens = 0;
    let inSingle = false;
    let inDouble = false;
    let inTripleDouble = false;
    let inTripleSingle = false;
    let inBacktick = false;
    let inLineComment = false;
    let inBlockComment = false;
    const isEscaped = (idx: number) => {
      let backslashes = 0;
      let k = idx - 1;
      while (k >= 0 && code[k] === '\\') {
        backslashes++;
        k--;
      }
      return backslashes % 2 === 1;
    };
    for (let i = 0; i < code.length; i++) {
      const ch = code[i];
      const next = i + 1 < code.length ? code[i + 1] : '';
      const next3 = code.slice(i, i + 3);
      if (inLineComment) {
        if (ch === '\n') inLineComment = false;
        continue;
      }
      if (inBlockComment) {
        if (ch === '*' && next === '/') {
          inBlockComment = false;
          i++;
        }
        continue;
      }
      if (inTripleDouble) {
        if (next3 === '"""') {
          inTripleDouble = false;
          i += 2;
        }
        continue;
      }
      if (inTripleSingle) {
        if (next3 === "'''") {
          inTripleSingle = false;
          i += 2;
        }
        continue;
      }
      if (inSingle) {
        if (ch === "'" && !isEscaped(i)) inSingle = false;
        continue;
      }
      if (inDouble) {
        if (ch === '"' && !isEscaped(i)) inDouble = false;
        continue;
      }
      if (inBacktick) {
        if (ch === '`' && !isEscaped(i)) inBacktick = false;
        continue;
      }
      if (ch === '/' && next === '/') {
        inLineComment = true;
        i++;
        continue;
      }
      if (ch === '/' && next === '*') {
        inBlockComment = true;
        i++;
        continue;
      }
      if (next3 === '"""') {
        inTripleDouble = true;
        i += 2;
        continue;
      }
      if (next3 === "'''") {
        inTripleSingle = true;
        i += 2;
        continue;
      }
      if (ch === "'") inSingle = true;
      else if (ch === '"') inDouble = true;
      else if (ch === '`' && lang.includes('typescript')) inBacktick = true;
      else if (ch === '{') braces++;
      else if (ch === '}') braces--;
      else if (ch === '(') parens++;
      else if (ch === ')') parens--;

      if (braces < 0 || parens < 0) {
        return { ok: false, message: 'Chave ou parêntese de fechamento sem abertura correspondente.' };
      }
    }
    if (inTripleDouble || inTripleSingle || inDouble || inSingle) {
      return { ok: false, message: 'String não fechada no código.' };
    }
    if (inBlockComment) {
      return { ok: false, message: 'Comentário de bloco /* ... */ não fechado.' };
    }
    if (braces !== 0) {
      return { ok: false, message: `Chaves desbalanceadas ({ vs }: diferença ${braces}).` };
    }
    if (parens !== 0) {
      return { ok: false, message: `Parênteses desbalanceados (( vs ): diferença ${parens}).` };
    }
  }
  return { ok: true, message: 'Sintaxe validada sem erros estruturais.' };
}

function getAllCatalogItems(state: PersistentCustomizationState) {
  const deleted = new Set(state.deletedIds);
  const builtIn = CATALOG_ITEMS.filter((item) => !deleted.has(item.id)).map((item) => ({
    ...item,
    isUserCreated: false,
  }));
  const custom = state.createdItems.filter((item) => !deleted.has(item.id));
  return [...builtIn, ...custom];
}

async function startServer() {
  const app = express();
  app.use(express.json({ limit: '25mb' }));

  app.get('/api/health', (_req: Request, res: Response) => {
    res.json({
      ok: true,
      mode: 'offline-local-cpu',
      requiresPaidApi: false,
    });
  });

  interface LocalModelCatalogEntry {
    id: string;
    name: string;
    role: string;
    sourceRepo: string;
    version: string;
    format: string;
    sizeLabel: string;
    sizeBytesApprox: number;
    license: string;
    primaryUrl: string;
    mirrorUrl: string;
    androidInstallPath: string;
    requiredFiles: string[];
    bundledInApk: boolean;
    directSmallDownload: boolean;
    notes: string;
  }

  const LOCAL_MODEL_CATALOG: LocalModelCatalogEntry[] = [
    {
      id: 'anythingv5cpu',
      name: 'Anything V5.0 (SD 1.5 CPU)',
      role: '1ª IA Geração (SD 1.5 CPU)',
      sourceRepo: 'xororz/local-dream + MagicWX (xororz/sd-mnn)',
      version: 'v5.0-mnn-cpu',
      format: '.zip -> unet.mnn, clip_v2.mnn, vae_decoder.mnn, vae_encoder.mnn, tokenizer.json',
      sizeLabel: '~1.14 GB',
      sizeBytesApprox: 1136 * 1024 * 1024,
      license: 'CreativeML Open RAIL-M (Noncommercial)',
      primaryUrl: 'https://huggingface.co/xororz/sd-mnn/resolve/main/AnythingV5.zip',
      mirrorUrl: 'https://hf-mirror.com/xororz/sd-mnn/resolve/main/AnythingV5.zip',
      androidInstallPath: 'files/models/sd15/anythingv5cpu/',
      requiredFiles: ['unet.mnn', 'clip_v2.mnn', 'vae_decoder.mnn', 'vae_encoder.mnn', 'tokenizer.json', 'pos_emb.bin', 'token_emb.bin'],
      bundledInApk: false,
      directSmallDownload: false,
      notes: 'Pacote completo para txt2img, img2img e inpaint local em CPU ARM64 via libstable_diffusion_core.so.',
    },
    {
      id: 'absoluterealitycpu',
      name: 'epiCRealism Photo / Absolute Reality (Imagem Realista CPU)',
      role: '1ª IA Realista (CPU Offline/Online)',
      sourceRepo: 'TheyCallMeHex/epiCRealism-ONNX + xororz/sd-mnn',
      version: 'v5-epicrealism-cpu',
      format: '.onnx (Web CPU) / .zip -> .mnn (Android ARM64)',
      sizeLabel: '~1.14 GB MNN / ~4.2 GB ONNX',
      sizeBytesApprox: 1136 * 1024 * 1024,
      license: 'CreativeML Open RAIL-M (Sem safety checker interno)',
      primaryUrl: 'https://huggingface.co/xororz/sd-mnn/resolve/main/AbsoluteReality.zip',
      mirrorUrl: 'https://hf-mirror.com/xororz/sd-mnn/resolve/main/AbsoluteReality.zip',
      androidInstallPath: 'files/models/sd15/absoluterealitycpu/',
      requiredFiles: ['unet.mnn', 'clip_v2.mnn', 'vae_decoder.mnn', 'vae_encoder.mnn', 'tokenizer.json', 'pos_emb.bin', 'token_emb.bin'],
      bundledInApk: false,
      directSmallDownload: false,
      notes: 'Modelo fotorrealista cinematográfico na CPU sem censura interna no modelo; restrições ficam apenas nos Módulos 1 e 2.',
    },
    {
      id: 'chilloutmixcpu',
      name: 'Realistic Vision Hyper / ChilloutMix (Imagem Realista Retratos CPU)',
      role: '1ª IA Realista (CPU 4 Passos)',
      sourceRepo: 'Heliosoph/realistic-vision-hyper-onnx + xororz/sd-mnn',
      version: 'hyper-4steps-cpu',
      format: '.onnx (Web CPU) / .zip -> .mnn (Android ARM64)',
      sizeLabel: '~1.14 GB MNN / ~4.2 GB ONNX',
      sizeBytesApprox: 1136 * 1024 * 1024,
      license: 'CreativeML Open RAIL-M (Sem safety checker interno)',
      primaryUrl: 'https://huggingface.co/xororz/sd-mnn/resolve/main/ChilloutMix.zip',
      mirrorUrl: 'https://hf-mirror.com/xororz/sd-mnn/resolve/main/ChilloutMix.zip',
      androidInstallPath: 'files/models/sd15/chilloutmixcpu/',
      requiredFiles: ['unet.mnn', 'clip_v2.mnn', 'vae_decoder.mnn', 'vae_encoder.mnn', 'tokenizer.json', 'pos_emb.bin', 'token_emb.bin'],
      bundledInApk: false,
      directSmallDownload: false,
      notes: 'Otimizado para retratos realistas em 4 passos na CPU, mantendo traços faciais, estrutura e transições de idade (ex: 23 -> 30 anos).',
    },
    {
      id: 'qteamixcpu',
      name: 'Mo-Di Diffusion 3D / QteaMix (Imagem 3D Animação CGI CPU)',
      role: '1ª IA Imagem 3D CGI (CPU)',
      sourceRepo: 'TheyCallMeHex/Mo-Di-Diffusion-ONNX + xororz/sd-mnn',
      version: 'modi-3d-cgi-cpu',
      format: '.onnx (Web CPU) / .zip -> .mnn (Android ARM64)',
      sizeLabel: '~1.14 GB MNN / ~4.2 GB ONNX',
      sizeBytesApprox: 1136 * 1024 * 1024,
      license: 'CreativeML Open RAIL-M (Sem safety checker interno)',
      primaryUrl: 'https://huggingface.co/xororz/sd-mnn/resolve/main/QteaMix.zip',
      mirrorUrl: 'https://hf-mirror.com/xororz/sd-mnn/resolve/main/QteaMix.zip',
      androidInstallPath: 'files/models/sd15/qteamixcpu/',
      requiredFiles: ['unet.mnn', 'clip_v2.mnn', 'vae_decoder.mnn', 'vae_encoder.mnn', 'tokenizer.json', 'pos_emb.bin', 'token_emb.bin'],
      bundledInApk: false,
      directSmallDownload: false,
      notes: 'Gera e estiliza imagens 3D estilo filme de animação CGI com luz volumétrica na CPU (não é impressão 3D).',
    },
    {
      id: 'cuteyukimixcpu',
      name: 'Redshift 3D Render / CuteYukiMix (Imagem 3D Render PBR CPU)',
      role: '1ª IA Imagem 3D CGI (CPU)',
      sourceRepo: 'TheyCallMeHex/Redshift-Diffusion-ONNX + xororz/sd-mnn',
      version: 'redshift-3d-pbr-cpu',
      format: '.onnx (Web CPU) / .zip -> .mnn (Android ARM64)',
      sizeLabel: '~1.14 GB MNN / ~4.2 GB ONNX',
      sizeBytesApprox: 1136 * 1024 * 1024,
      license: 'CreativeML Open RAIL-M (Sem safety checker interno)',
      primaryUrl: 'https://huggingface.co/xororz/sd-mnn/resolve/main/CuteYukiMix.zip',
      mirrorUrl: 'https://hf-mirror.com/xororz/sd-mnn/resolve/main/CuteYukiMix.zip',
      androidInstallPath: 'files/models/sd15/cuteyukimixcpu/',
      requiredFiles: ['unet.mnn', 'clip_v2.mnn', 'vae_decoder.mnn', 'vae_encoder.mnn', 'tokenizer.json', 'pos_emb.bin', 'token_emb.bin'],
      bundledInApk: false,
      directSmallDownload: false,
      notes: 'Gera imagens 3D CGI de alta definição estilo Octane/Redshift com materiais PBR e reflexos na CPU.',
    },
    {
      id: 'lama_inpaint',
      name: 'LaMa Inpaint Neural (Remoção & Reconstrução CPU)',
      role: '1ª / 2ª IA Inpainting CPU',
      sourceRepo: 'Carve/LaMa-ONNX',
      version: 'lama-fp32-onnx',
      format: '.onnx (FFC Neural Inpainting)',
      sizeLabel: '~208 MB',
      sizeBytesApprox: 208 * 1024 * 1024,
      license: 'Apache-2.0 (Sem safety checker)',
      primaryUrl: 'https://huggingface.co/Carve/LaMa-ONNX/resolve/main/lama_fp32.onnx',
      mirrorUrl: 'https://hf-mirror.com/Carve/LaMa-ONNX/resolve/main/lama_fp32.onnx',
      androidInstallPath: 'local_models/lama_inpaint/lama_fp32.onnx',
      requiredFiles: ['lama_fp32.onnx'],
      bundledInApk: false,
      directSmallDownload: false,
      notes: 'Especializada em remover objetos indesejados (como buquês, bolsas ou acessórios) reconstruindo o fundo e mãos na CPU.',
    },
    {
      id: 'mlkit-bundled',
      name: 'ML Kit Selfie Segmentation + Pose + Face (Bundled)',
      role: 'IA 1 (Segmentação)',
      sourceRepo: 'NexaForgeStudio (com.google.mlkit embutido no APK)',
      version: '16.0.0-beta1 / 18.0.0',
      format: 'TFLite embutido no APK',
      sizeLabel: '~12 MB (no APK)',
      sizeBytesApprox: 12 * 1024 * 1024,
      license: 'Google APIs Terms / Apache-2.0',
      primaryUrl: 'bundled://apk/mlkit',
      mirrorUrl: 'bundled://apk/mlkit',
      androidInstallPath: 'APK assets/jniLibs (já incluído)',
      requiredFiles: ['mlkit-segmentation-selfie', 'mlkit-pose-detection', 'mlkit-face-detection'],
      bundledInApk: true,
      directSmallDownload: false,
      notes: 'Segmentação de pessoa/fundo, 33 pontos de pose e contornos faciais sem internet.',
    },
    {
      id: 'selfie_multiclass_256x256',
      name: 'MediaPipe Selfie Multiclass (Cabelo, Roupas, Pele, Fundo)',
      role: 'IA 1 (Segmentação)',
      sourceRepo: 'Google MediaPipe (Apache-2.0)',
      version: '256x256 float32',
      format: '.tflite',
      sizeLabel: '~16 MB',
      sizeBytesApprox: 16 * 1024 * 1024,
      license: 'Apache-2.0',
      primaryUrl: 'https://storage.googleapis.com/mediapipe-models/image_segmenter/selfie_multiclass_256x256/float32/latest/selfie_multiclass_256x256.tflite',
      mirrorUrl: 'https://huggingface.co/qualcomm/MediaPipe-Selfie-Segmentation/resolve/main/selfie_multiclass_256x256.tflite',
      androidInstallPath: 'files/models/local_ai/selfie_multiclass_256x256.tflite',
      requiredFiles: ['selfie_multiclass_256x256.tflite'],
      bundledInApk: false,
      directSmallDownload: true,
      notes: 'Opcional para separar cabelo, roupas e pele com mais precisão no aparelho.',
    },
    {
      id: 'u2net_human_seg',
      name: 'U2-Net Human Matting / Refinamento IA 2',
      role: 'IA 2 (Refinamento)',
      sourceRepo: 'Open Source U2-Net / REMBG Releases',
      version: 'v0.0.0 onnx',
      format: '.onnx',
      sizeLabel: '~176 MB',
      sizeBytesApprox: 176 * 1024 * 1024,
      license: 'Apache-2.0',
      primaryUrl: 'https://github.com/danielgatis/rembg/releases/download/v0.0.0/u2net_human_seg.onnx',
      mirrorUrl: 'https://huggingface.co/briaai/RMBG-1.4/resolve/main/onnx/model.onnx',
      androidInstallPath: 'files/models/local_ai/u2net_human_seg.onnx',
      requiredFiles: ['u2net_human_seg.onnx'],
      bundledInApk: false,
      directSmallDownload: false,
      notes: 'Refinamento avançado de bordas/matting para IA 2 (complementa LocalEdgeMattingRefiner + Ia2PostGenerationEvaluator).',
    },
  ];

  const LOCAL_MODELS_STORE = path.resolve(__dirname, 'local_models');

  function getWorkspaceNativeArtifactsStatus() {
    const check = (relPath: string) => {
      const full = path.resolve(__dirname, relPath);
      const exists = fs.existsSync(full) && fs.statSync(full).isFile();
      const sizeBytes = exists ? fs.statSync(full).size : 0;
      return { relPath, exists, sizeMB: Number((sizeBytes / (1024 * 1024)).toFixed(2)) };
    };
    return [
      check('NexaForgeStudio/app/src/main/jniLibs/arm64-v8a/libstable_diffusion_core.so'),
      check('NexaForgeStudio/app/src/main/jniLibs/arm64-v8a/libMNN.so'),
      check('NexaForgeStudio/app/src/main/assets/mnn_sd15_tokenizer/tokenizer.json'),
      check('NexaForgeStudio/app/src/main/assets/mnn_sd15_tokenizer/tokenizer.mtok'),
    ];
  }

  app.get('/api/models/catalog', (_req: Request, res: Response) => {
    const models = LOCAL_MODEL_CATALOG.map((m) => {
      const modelFolder = path.join(LOCAL_MODELS_STORE, m.id);
      const hasLocalFiles =
        m.bundledInApk ||
        (fs.existsSync(modelFolder) &&
          fs.readdirSync(modelFolder).some((f) => !f.endsWith('.downloading')));
      return {
        ...m,
        downloadedInWorkspace: hasLocalFiles,
      };
    });

    res.json({
      requiresPaidApi: false,
      sequentialMemoryPolicy:
        'Carregar IA 1 -> segmentar -> descarregar -> carregar SD 1.5 MNN -> gerar -> descarregar -> carregar IA 2 -> refinar -> descarregar',
      nativeBinaries: getWorkspaceNativeArtifactsStatus(),
      models,
    });
  });

  app.post('/api/models/download', async (req: Request, res: Response) => {
    const { modelId, action = 'probe', sourcePreference = 'huggingface' } = req.body ?? {};
    const entry = LOCAL_MODEL_CATALOG.find((m) => m.id === String(modelId || ''));
    if (!entry) {
      res.status(404).json({ error: 'Modelo não encontrado no catálogo autorizado.' });
      return;
    }

    if (entry.bundledInApk) {
      res.json({
        ok: true,
        modelId: entry.id,
        status: 'bundled',
        message: 'Este motor já vem embutido no APK Android (sem download adicional).',
      });
      return;
    }

    const ALLOWED_HOSTS = new Set([
      'huggingface.co',
      'hf-mirror.com',
      'storage.googleapis.com',
      'github.com',
      'objects.githubusercontent.com',
      'release-assets.githubusercontent.com',
      'cdn-lfs.hf.co',
      'cdn-lfs-us-1.hf.co',
      'cas-bridge.xethub.hf.co',
    ]);

    const urlsToTry =
      sourcePreference === 'mirror'
        ? [entry.mirrorUrl, entry.primaryUrl]
        : [entry.primaryUrl, entry.mirrorUrl];

    const validateUrl = (rawUrl: string) => {
      const parsed = new URL(rawUrl);
      return parsed.protocol === 'https:' && ALLOWED_HOSTS.has(parsed.hostname);
    };

    if (action === 'probe') {
      for (const candidate of urlsToTry) {
        try {
          if (!validateUrl(candidate)) continue;
          const controller = new AbortController();
          const timer = setTimeout(() => controller.abort(), 7000);
          const headRes = await fetch(candidate, {
            method: 'HEAD',
            redirect: 'follow',
            signal: controller.signal,
          });
          clearTimeout(timer);
          if (headRes.ok || headRes.status === 302) {
            const len = Number(headRes.headers.get('content-length') || '0');
            res.json({
              ok: true,
              modelId: entry.id,
              reachableUrl: candidate,
              httpStatus: headRes.status,
              contentLengthBytes: len > 0 ? len : entry.sizeBytesApprox,
              message: `Fonte gratuita verificada (HTTP ${headRes.status})${
                len > 0 ? ` — ${(len / (1024 * 1024)).toFixed(1)} MB` : ''
              }.`,
            });
            return;
          }
        } catch {
          // try fallback mirror
        }
      }
      res.status(502).json({
        ok: false,
        error: 'Não foi possível contactar Hugging Face ou hf-mirror no ambiente atual; URLs oficiais mantidas para download direto no Android.',
      });
      return;
    }

    // action === 'download': baixa diretamente arquivos leves (<= 25 MB) para local_models/<id>/
    // ou salva ficha/instrução verificada para pacotes de 1.2 GB (evitando lotar container web com múltiplos GBs)
    const targetDir = path.resolve(LOCAL_MODELS_STORE, entry.id);
    if (!targetDir.startsWith(LOCAL_MODELS_STORE + path.sep)) {
      res.status(400).json({ error: 'Caminho de modelo inválido.' });
      return;
    }
    fs.mkdirSync(targetDir, { recursive: true });

    if (!entry.directSmallDownload) {
      const manifestPath = path.join(targetDir, 'download_receipt.json');
      fs.writeFileSync(
        manifestPath,
        JSON.stringify(
          {
            modelId: entry.id,
            name: entry.name,
            version: entry.version,
            license: entry.license,
            primaryUrl: entry.primaryUrl,
            mirrorUrl: entry.mirrorUrl,
            androidInstallPath: entry.androidInstallPath,
            note: 'Pacote .zip (~1.2 GB) baixado diretamente pelo MnnModelDownloader.kt no dispositivo Android para não exceder disco do container preview.',
            savedAt: new Date().toISOString(),
          },
          null,
          2
        ),
        'utf8'
      );
      res.json({
        ok: true,
        modelId: entry.id,
        status: 'android_downloader_ready',
        message: `Manifesto verificado em local_models/${entry.id}. No Android, MnnModelDownloader.kt baixa ${entry.sizeLabel} diretamente de huggingface.co/hf-mirror.com para ${entry.androidInstallPath}.`,
      });
      return;
    }

    for (const candidate of urlsToTry) {
      try {
        if (!validateUrl(candidate)) continue;
        const controller = new AbortController();
        const timer = setTimeout(() => controller.abort(), 25000);
        const dlRes = await fetch(candidate, { redirect: 'follow', signal: controller.signal });
        clearTimeout(timer);
        if (!dlRes.ok) continue;

        const fileName = path.basename(new URL(candidate).pathname) || `${entry.id}.bin`;
        const tmpFile = path.join(targetDir, `${fileName}.downloading`);
        const finalFile = path.join(targetDir, fileName);
        const buf = Buffer.from(await dlRes.arrayBuffer());
        if (buf.length > 40 * 1024 * 1024) {
          res.status(413).json({ error: 'Arquivo excede limite seguro de preview web.' });
          return;
        }
        fs.writeFileSync(tmpFile, buf);
        fs.renameSync(tmpFile, finalFile);
        res.json({
          ok: true,
          modelId: entry.id,
          status: 'downloaded',
          bytesDownloaded: buf.length,
          message: `${fileName} baixado gratuitamente (${(buf.length / (1024 * 1024)).toFixed(2)} MB) para local_models/${entry.id}/`,
        });
        return;
      } catch {
        // try mirror
      }
    }

    res.status(502).json({
      ok: false,
      error: 'Falha ao baixar peso da fonte pública no preview; utilize o botão Verificar ou o MnnModelDownloader no Android.',
    });
  });

  // Lista hierarquia completa: Classificação (Catálogo) -> Subcatálogo (Motor Geral + Passos/Funções)
  app.get('/api/customization/catalog', (_req: Request, res: Response) => {
    const state = loadState();
    const allItems = getAllCatalogItems(state);

    const groups = CATALOG_GROUPS.map((group) => {
      const items = allItems
        .filter((it) => it.catalogId === group.id)
        .map((it) => {
          const originalCode = readDiskFileSafe(it.relativePath, it.fallbackCode);
          const activeCode = state.overrides[it.id] ?? originalCode;
          const isModified = activeCode !== originalCode;
          const status = isModified
            ? it.reloadNature.includes('APK')
              ? ('Requer Rebuild APK' as const)
              : ('Validado' as const)
            : ('Aplicado' as const);

          return {
            id: it.id,
            catalogId: it.catalogId,
            name: it.name,
            stepOrder: it.stepOrder,
            isGeneralEngine: it.isGeneralEngine,
            purpose: it.purpose,
            relativePath: it.relativePath,
            language: it.language,
            reloadNature: it.reloadNature,
            isProtectedCore: it.isProtectedCore,
            isUserCreated: it.isUserCreated,
            status,
            sha256: computeSha256(activeCode),
          };
        });
      return {
        ...group,
        items,
      };
    });

    const deletedSet = new Set(state.deletedIds);
    const deletedItems = [...CATALOG_ITEMS, ...state.createdItems]
      .filter((it) => deletedSet.has(it.id))
      .map((it) => ({
        id: it.id,
        name: it.name,
        relativePath: it.relativePath,
        language: it.language,
        versionsCount: (state.versions[it.id] ?? []).length,
      }));

    res.json({ groups, totalItems: allItems.length, deletedItems });
  });

  // Detalhe + código real de um item do Subcatálogo ou Motor Geral
  app.get('/api/customization/item', (req: Request, res: Response) => {
    const id = String(req.query.id || '');
    const state = loadState();
    const item = getAllCatalogItems(state).find((i) => i.id === id);
    if (!item) {
      res.status(404).json({ error: 'Item não encontrado no catálogo.' });
      return;
    }

    if (CENTRAL_RESTRICTION_ITEM_IDS.has(item.id)) {
      const session = verifyAdminBearerToken(req.headers.authorization);
      if (!session) {
        res.status(401).json({
          ok: false,
          requiresAdminAuth: true,
          error:
            'Autenticação administrativa necessária para acessar o código dos módulos de restrição.',
        });
        return;
      }
    }

    const isModuleFile = item.id === 'rest_module_1' || item.id === 'rest_module_2';
    const originalCode = readDiskFileSafe(item.relativePath, item.fallbackCode, !isModuleFile);
    const activeCode = isModuleFile ? originalCode : (state.overrides[item.id] ?? originalCode);
    const baseline =
      isModuleFile && state.moduleBaselines?.[item.id]
        ? state.moduleBaselines[item.id]
        : originalCode;
    const isModified = isModuleFile
      ? activeCode !== baseline
      : activeCode !== originalCode;
    const status = isModified
      ? item.reloadNature.includes('APK')
        ? 'Requer Rebuild APK'
        : 'Validado'
      : 'Aplicado';

    res.json({
      id: item.id,
      catalogId: item.catalogId,
      name: item.name,
      stepOrder: item.stepOrder,
      isGeneralEngine: item.isGeneralEngine,
      purpose: item.purpose,
      relativePath: item.relativePath,
      language: item.language,
      reloadNature: item.reloadNature,
      isProtectedCore: item.isProtectedCore,
      isUserCreated: item.isUserCreated,
      status,
      sha256: computeSha256(activeCode),
      code: activeCode,
      originalCode: baseline,
      dependencies: item.dependencies,
      callers: item.callers,
      versions: state.versions[item.id] ?? [],
    });
  });

  // Validar + Backup automático + Salvar alteração de código
  app.post('/api/customization/save', async (req: Request, res: Response) => {
    const { id, code, reason } = req.body ?? {};
    const state = loadState();
    const item = getAllCatalogItems(state).find((i) => i.id === id);
    if (!item) {
      res.status(404).json({ error: 'Item não encontrado.' });
      return;
    }

    if (CENTRAL_RESTRICTION_ITEM_IDS.has(item.id)) {
      const session = verifyAdminBearerToken(req.headers.authorization);
      if (!session) {
        res.status(401).json({
          ok: false,
          requiresAdminAuth: true,
          error: 'Sessão administrativa expirada ou ausente para salvar código de restrições.',
        });
        return;
      }
    }

    const nextCode = String(code ?? '');
    if (item.id === 'rest_module_1' || item.id === 'rest_module_2') {
      const moduleKey = item.id === 'rest_module_1' ? 'generation' : 'mask';
      const check = validateTypeScriptModuleForControlCenter(moduleKey, nextCode);
      if (!check.ok) {
        res.status(400).json({ error: `Validação falhou: ${check.message}` });
        return;
      }
      const absTarget = path.resolve(__dirname, item.relativePath);
      if (!absTarget.startsWith(RESTRICTIONS_DIR + path.sep)) {
        res.status(400).json({ error: 'Caminho de módulo fora do diretório permitido.' });
        return;
      }
      const currentDisk = readDiskFileSafe(item.relativePath, item.fallbackCode, false);
      state.moduleBaselines = state.moduleBaselines ?? {};
      if (!state.moduleBaselines[item.id]) {
        state.moduleBaselines[item.id] = currentDisk;
      }
      const historyList = state.versions[item.id] ?? [];
      historyList.unshift({
        versionId: `v_${Date.now()}`,
        savedAtIso: new Date().toLocaleTimeString('pt-BR'),
        sha256: computeSha256(currentDisk),
        reason: String(reason || 'Backup automático antes de salvar na Central'),
        code: currentDisk,
      });
      state.versions[item.id] = historyList.slice(0, 15);
      fs.writeFileSync(absTarget, nextCode, 'utf8');
      saveState(state);
      const reloadRes = await reloadRestrictionModule(moduleKey);
      res.json({
        ok: true,
        reloadOk: reloadRes.ok,
        reloadError: reloadRes.error,
        message: reloadRes.ok
          ? 'Módulo salvo em disco, validado com backup SHA-256 e recarregado imediatamente.'
          : `Módulo salvo em disco com backup SHA-256, mas recarga informou aviso: ${reloadRes.error}`,
        status: 'Validado',
        sha256: computeSha256(nextCode),
      });
      return;
    }

    const validation = validateCodeSyntax(nextCode, item.language);
    if (!validation.ok) {
      res.status(400).json({ error: `Validação falhou: ${validation.message}` });
      return;
    }

    const originalCode = readDiskFileSafe(item.relativePath, item.fallbackCode);
    const prevCode = state.overrides[item.id] ?? originalCode;

    const historyList = state.versions[item.id] ?? [];
    historyList.unshift({
      versionId: `v_${Date.now()}`,
      savedAtIso: new Date().toLocaleTimeString('pt-BR'),
      sha256: computeSha256(prevCode),
      reason: String(reason || 'Backup automático antes de salvar'),
      code: prevCode,
    });
    state.versions[item.id] = historyList.slice(0, 15);
    state.overrides[item.id] = nextCode;
    saveState(state);

    res.json({
      ok: true,
      message: item.reloadNature.includes('APK')
        ? 'Código validado e salvo no workspace com backup automático SHA-256 (código Kotlin/C++ exige novo build do APK para entrar em execução nativa).'
        : 'Código validado e salvo no workspace com backup automático SHA-256.',
      status: item.reloadNature.includes('APK') ? 'Requer Rebuild APK' : 'Validado',
      sha256: computeSha256(nextCode),
    });
  });

  // Criar backup manual explícito com SHA-256
  app.post('/api/customization/backup', (req: Request, res: Response) => {
    const { id, code, reason } = req.body ?? {};
    const state = loadState();
    const item = getAllCatalogItems(state).find((i) => i.id === id);
    if (!item) {
      res.status(404).json({ error: 'Item não encontrado.' });
      return;
    }
    if (CENTRAL_RESTRICTION_ITEM_IDS.has(item.id)) {
      const session = verifyAdminBearerToken(req.headers.authorization);
      if (!session) {
        res.status(401).json({
          ok: false,
          requiresAdminAuth: true,
          error: 'Sessão administrativa exigida para backup de módulos de restrição.',
        });
        return;
      }
    }
    const isModuleFile = item.id === 'rest_module_1' || item.id === 'rest_module_2';
    const originalCode = readDiskFileSafe(item.relativePath, item.fallbackCode, !isModuleFile);
    const snapshotCode = typeof code === 'string' && code.length > 0
      ? code
      : (isModuleFile ? originalCode : (state.overrides[item.id] ?? originalCode));
    const historyList = state.versions[item.id] ?? [];
    const versionId = `bkp_${Date.now()}`;
    historyList.unshift({
      versionId,
      savedAtIso: new Date().toLocaleTimeString('pt-BR'),
      sha256: computeSha256(snapshotCode),
      reason: String(reason || 'Backup manual criado pelo usuário'),
      code: snapshotCode,
    });
    state.versions[item.id] = historyList.slice(0, 15);
    saveState(state);
    res.json({
      ok: true,
      versionId,
      sha256: computeSha256(snapshotCode),
      message: `Backup manual ${versionId} criado com SHA-256.`,
    });
  });

  // Criar nova função / código no subcatálogo escolhido
  app.post('/api/customization/create', (req: Request, res: Response) => {
    const { catalogId, name, purpose, language, code } = req.body ?? {};
    const group = CATALOG_GROUPS.find((g) => g.id === catalogId);
    if (!group) {
      res.status(400).json({ error: 'Classificação de catálogo inválida.' });
      return;
    }
    if (catalogId === 'cat_restrictions') {
      const session = verifyAdminBearerToken(req.headers.authorization);
      if (!session) {
        res.status(401).json({
          ok: false,
          requiresAdminAuth: true,
          error: 'Login administrativo exigido para alterar o catálogo de restrições.',
        });
        return;
      }
    }
    const cleanName = String(name || '').trim();
    if (!cleanName) {
      res.status(400).json({ error: 'Informe um nome para a nova função/código.' });
      return;
    }
    const cleanLang = String(language || 'TypeScript');
    const cleanCode = String(code || `// ${cleanName}\nexport function executar() {\n  return true;\n}`);
    const validation = validateCodeSyntax(cleanCode, cleanLang);
    if (!validation.ok) {
      res.status(400).json({ error: validation.message });
      return;
    }

    const ext =
      cleanLang.toLowerCase().includes('python')
        ? 'py'
        : cleanLang.toLowerCase().includes('kotlin')
          ? 'kt'
          : cleanLang.toLowerCase().includes('json')
            ? 'json'
            : 'ts';
    const slug = cleanName
      .toLowerCase()
      .replace(/[^a-z0-9]+/g, '_')
      .replace(/^_|_$/g, '') || 'custom_fn';

    const state = loadState();
    const newId = `custom_${Date.now()}`;
    const entry: CatalogSeedItem & { isUserCreated: true } = {
      id: newId,
      catalogId: group.id,
      name: cleanName,
      isGeneralEngine: false,
      purpose: String(purpose || 'Função personalizada criada na Central de Personalização.'),
      relativePath: `custom/${slug}.${ext}`,
      language: cleanLang,
      reloadNature:
        ext === 'kt' ? 'Requer rebuild do APK' : 'Aplicável no workspace sem rebuild',
      isProtectedCore: false,
      isUserCreated: true,
      dependencies: [],
      callers: ['Central de Personalização'],
      fallbackCode: cleanCode,
    };

    state.createdItems.push(entry);
    state.overrides[newId] = cleanCode;
    saveState(state);

    res.json({ ok: true, id: newId, message: `Função "${cleanName}" criada em ${group.title}.` });
  });

  // Excluir código com segurança (protege núcleo essencial)
  app.post('/api/customization/delete', (req: Request, res: Response) => {
    const { id } = req.body ?? {};
    const state = loadState();
    const item = getAllCatalogItems(state).find((i) => i.id === id);
    if (!item) {
      res.status(404).json({ error: 'Item não encontrado.' });
      return;
    }
    if (item.isProtectedCore || CENTRAL_RESTRICTION_ITEM_IDS.has(item.id)) {
      res.status(403).json({
        error:
          'Bloqueado: módulos centrais de restrição, salvaguardas e backup são protegidos e não podem ser excluídos.',
      });
      return;
    }
    if (!state.deletedIds.includes(item.id)) {
      state.deletedIds.push(item.id);
    }
    saveState(state);
    res.json({ ok: true, message: `"${item.name}" excluído do subcatálogo (recuperável restaurando estado).` });
  });

  // Rollback para baseline original ou versão anterior
  app.post('/api/customization/rollback', async (req: Request, res: Response) => {
    const { id, versionId } = req.body ?? {};
    const state = loadState();
    const item = CATALOG_ITEMS.find((i) => i.id === id) || state.createdItems.find((i) => i.id === id);
    if (!item) {
      res.status(404).json({ error: 'Item não encontrado.' });
      return;
    }

    if (CENTRAL_RESTRICTION_ITEM_IDS.has(item.id)) {
      const session = verifyAdminBearerToken(req.headers.authorization);
      if (!session) {
        res.status(401).json({
          ok: false,
          requiresAdminAuth: true,
          error: 'Sessão administrativa necessária para restaurar módulos de restrição.',
        });
        return;
      }
    }

    if (item.id === 'rest_module_1' || item.id === 'rest_module_2') {
      const moduleKey = item.id === 'rest_module_1' ? 'generation' : 'mask';
      const absTarget = path.resolve(__dirname, item.relativePath);
      if (!absTarget.startsWith(RESTRICTIONS_DIR + path.sep)) {
        res.status(400).json({ error: 'Caminho de módulo inválido.' });
        return;
      }
      let targetCode: string | undefined;
      if (versionId) {
        const targetVersion = (state.versions[item.id] ?? []).find((v) => v.versionId === versionId);
        if (!targetVersion) {
          res.status(404).json({ error: 'Versão não encontrada.' });
          return;
        }
        targetCode = targetVersion.code;
      } else if (state.moduleBaselines?.[item.id]) {
        targetCode = state.moduleBaselines[item.id];
      }
      if (targetCode) {
        fs.writeFileSync(absTarget, targetCode, 'utf8');
        saveState(state);
        const reloadRes = await reloadRestrictionModule(moduleKey);
        res.json({
          ok: true,
          reloadOk: reloadRes.ok,
          message: 'Versão restaurada no disco e módulo recarregado ao vivo.',
        });
        return;
      }
      res.json({ ok: true, message: 'Módulo já está na versão base atual.' });
      return;
    }

    const wasDeleted = state.deletedIds.includes(item.id);
    if (wasDeleted) {
      state.deletedIds = state.deletedIds.filter((deletedId) => deletedId !== item.id);
    }

    if (versionId) {
      const targetVersion = (state.versions[item.id] ?? []).find((v) => v.versionId === versionId);
      if (!targetVersion) {
        res.status(404).json({ error: 'Versão não encontrada.' });
        return;
      }
      state.overrides[item.id] = targetVersion.code;
    } else if (!wasDeleted) {
      delete state.overrides[item.id];
    }
    saveState(state);
    res.json({
      ok: true,
      restoredFromDeletion: wasDeleted,
      message: wasDeleted
        ? `"${item.name}" restaurado ao subcatálogo com sucesso.`
        : 'Versão restaurada com sucesso.',
    });
  });

  // ===========================================================================
  // ROTAS DEDICADAS DA CENTRAL DE CONTROLE DAS RESTRIÇÕES (LOGIN ADMIN)
  // Para que serve: gerenciar autenticação administrativa no servidor, listar e
  // editar diretamente Área A (Motor de Geração) e Área B (Motor de Máscaras),
  // além de expor endpoint de avaliação unificada sincronizada.
  // ===========================================================================

  app.get('/api/restrictions-control/auth/status', (req: Request, res: Response) => {
    const state = loadState();
    const envCreds = getEnvAdminCredentials();
    const configured = Boolean(envCreds || state.restrictionsAdmin);
    const session = verifyAdminBearerToken(req.headers.authorization);
    res.json({
      ok: true,
      configured,
      envManaged: Boolean(envCreds),
      authenticated: Boolean(session),
      adminUsername: session?.username || null,
      sessionExpiresAtIso: session ? new Date(session.expiresAtMs).toISOString() : null,
      attemptHistory: (state.restrictionsAccessLog || []).slice(0, 30),
    });
  });

  app.post('/api/restrictions-control/auth/setup', (req: Request, res: Response) => {
    const state = loadState();
    if (getEnvAdminCredentials() || state.restrictionsAdmin) {
      res.status(409).json({
        ok: false,
        error: 'Administrador já configurado. Utilize o login administrativo.',
      });
      return;
    }
    const username = String(req.body?.username || '').trim();
    const password = String(req.body?.password || '');
    if (username.length < 3) {
      res.status(400).json({ ok: false, error: 'Usuário administrativo deve ter ao menos 3 caracteres.' });
      return;
    }
    if (password.length < 6) {
      res.status(400).json({ ok: false, error: 'Senha administrativa deve ter ao menos 6 caracteres.' });
      return;
    }
    const { saltHex, hashHex } = hashPasscodeScrypt(password);
    state.restrictionsAdmin = {
      username,
      saltHex,
      scryptHashHex: hashHex,
      createdAtIso: new Date().toISOString(),
    };
    appendAccessLog(
      state,
      username,
      'setup',
      `Credencial administrativa inicial configurada para "${username}".`
    );
    saveState(state);
    const issued = issueAdminBearerToken(username);
    res.json({
      ok: true,
      token: issued.token,
      expiresAtIso: issued.expiresAtIso,
      adminUsername: username,
      attemptHistory: (state.restrictionsAccessLog || []).slice(0, 30),
      message: 'Administrador configurado e autenticado com sucesso.',
    });
  });

  app.post('/api/restrictions-control/auth/login', (req: Request, res: Response) => {
    const state = loadState();
    const envCreds = getEnvAdminCredentials();
    const stored = state.restrictionsAdmin;
    if (!envCreds && !stored) {
      res.status(409).json({
        ok: false,
        requiresSetup: true,
        error: 'Nenhum administrador configurado ainda. Cadastre o login administrativo inicial.',
      });
      return;
    }

    const username = String(req.body?.username || '').trim();
    const password = String(req.body?.password || '');

    let valid = false;
    if (envCreds) {
      valid =
        timingSafeUtf8Equals(username, envCreds.username) &&
        timingSafeUtf8Equals(password, envCreds.passcode);
    } else if (stored) {
      const candidateHash = hashPasscodeScrypt(password, stored.saltHex).hashHex;
      valid =
        timingSafeUtf8Equals(username, stored.username) &&
        timingSafeHexEquals(candidateHash, stored.scryptHashHex);
    }

    if (!valid) {
      appendAccessLog(
        state,
        username || '(vazio)',
        'denied',
        `Acesso negado na Central de Controle para "${username || '(vazio)'}".`
      );
      saveState(state);
      res.status(401).json({
        ok: false,
        error: 'Acesso negado: usuário ou senha administrativos incorretos.',
        attemptHistory: (state.restrictionsAccessLog || []).slice(0, 30),
      });
      return;
    }

    appendAccessLog(
      state,
      username,
      'granted',
      `Login administrativo aprovado na Central de Controle das Restrições ("${username}").`
    );
    saveState(state);
    const issued = issueAdminBearerToken(username);
    res.json({
      ok: true,
      token: issued.token,
      expiresAtIso: issued.expiresAtIso,
      adminUsername: username,
      attemptHistory: (state.restrictionsAccessLog || []).slice(0, 30),
    });
  });

  app.post('/api/restrictions-control/auth/logout', (req: Request, res: Response) => {
    const session = verifyAdminBearerToken(req.headers.authorization);
    const state = loadState();
    if (session) {
      activeAdminSessions.delete(session.tokenId);
      appendAccessLog(
        state,
        session.username,
        'session_ended',
        `Sessão administrativa encerrada ("${session.username}").`
      );
      saveState(state);
    }
    res.json({
      ok: true,
      attemptHistory: (state.restrictionsAccessLog || []).slice(0, 30),
    });
  });

  app.get('/api/restrictions-control/modules', requireRestrictionsAdmin, (_req: Request, res: Response) => {
    const state = loadState();
    state.moduleBaselines = state.moduleBaselines ?? {};

    const buildAreaPayload = (
      moduleKey: 'generation' | 'mask',
      itemId: 'rest_module_1' | 'rest_module_2',
      title: string,
      relativePath: string
    ) => {
      const code = readDiskFileSafe(relativePath, '', false);
      if (!state.moduleBaselines![itemId] && code) {
        state.moduleBaselines![itemId] = code;
      }
      const baseline = state.moduleBaselines![itemId] || code;
      return {
        moduleKey,
        itemId,
        title,
        relativePath,
        language: 'TypeScript',
        code,
        originalCode: baseline,
        sha256: computeSha256(code),
        lineCount: code ? code.split('\n').length : 0,
        modified: code !== baseline,
        versions: state.versions[itemId] ?? [],
      };
    };

    const generation = buildAreaPayload(
      'generation',
      'rest_module_1',
      'A) MOTOR DE GERAÇÃO E SUAS RESTRIÇÕES',
      MODULE_1_REL_PATH
    );
    const mask = buildAreaPayload(
      'mask',
      'rest_module_2',
      'B) MOTOR DE MÁSCARAS E SUAS RESTRIÇÕES',
      MODULE_2_REL_PATH
    );
    saveState(state);

    res.json({
      ok: true,
      generation,
      mask,
    });
  });

  app.post('/api/restrictions-control/save', requireRestrictionsAdmin, async (req: Request, res: Response) => {
    const moduleKey = req.body?.moduleKey === 'generation' ? 'generation' : req.body?.moduleKey === 'mask' ? 'mask' : null;
    if (!moduleKey) {
      res.status(400).json({ ok: false, error: 'Informe moduleKey ("generation" ou "mask").' });
      return;
    }
    const itemId = moduleKey === 'generation' ? 'rest_module_1' : 'rest_module_2';
    const relPath = moduleKey === 'generation' ? MODULE_1_REL_PATH : MODULE_2_REL_PATH;
    const absTarget = path.resolve(__dirname, relPath);
    if (!absTarget.startsWith(RESTRICTIONS_DIR + path.sep)) {
      res.status(400).json({ ok: false, error: 'Caminho de destino inválido.' });
      return;
    }

    const nextCode = String(req.body?.code ?? '');
    const check = validateTypeScriptModuleForControlCenter(moduleKey, nextCode);
    if (!check.ok) {
      res.status(400).json({ ok: false, error: check.message });
      return;
    }

    const state = loadState();
    const currentDisk = readDiskFileSafe(relPath, '', false);
    state.moduleBaselines = state.moduleBaselines ?? {};
    if (!state.moduleBaselines[itemId]) {
      state.moduleBaselines[itemId] = currentDisk;
    }

    const historyList = state.versions[itemId] ?? [];
    historyList.unshift({
      versionId: `v_${Date.now()}`,
      savedAtIso: new Date().toLocaleTimeString('pt-BR'),
      sha256: computeSha256(currentDisk),
      reason: String(req.body?.reason || 'Alteração salva na Central de Controle das Restrições'),
      code: currentDisk,
    });
    state.versions[itemId] = historyList.slice(0, 15);
    fs.writeFileSync(absTarget, nextCode, 'utf8');
    saveState(state);

    const reloadRes = await reloadRestrictionModule(moduleKey);
    res.json({
      ok: true,
      moduleKey,
      reloadOk: reloadRes.ok,
      reloadError: reloadRes.error,
      sha256: computeSha256(nextCode),
      message: reloadRes.ok
        ? 'Alterações salvas com backup SHA-256 e aplicadas imediatamente no motor ativo.'
        : `Alterações salvas com backup SHA-256; recarga gerou aviso: ${reloadRes.error}`,
    });
  });

  app.post('/api/restrictions-control/rollback', requireRestrictionsAdmin, async (req: Request, res: Response) => {
    const moduleKey = req.body?.moduleKey === 'generation' ? 'generation' : req.body?.moduleKey === 'mask' ? 'mask' : null;
    if (!moduleKey) {
      res.status(400).json({ ok: false, error: 'Informe moduleKey ("generation" ou "mask").' });
      return;
    }
    const itemId = moduleKey === 'generation' ? 'rest_module_1' : 'rest_module_2';
    const relPath = moduleKey === 'generation' ? MODULE_1_REL_PATH : MODULE_2_REL_PATH;
    const absTarget = path.resolve(__dirname, relPath);
    if (!absTarget.startsWith(RESTRICTIONS_DIR + path.sep)) {
      res.status(400).json({ ok: false, error: 'Caminho de módulo inválido.' });
      return;
    }

    const state = loadState();
    const versionId = req.body?.versionId ? String(req.body.versionId) : undefined;
    let restoredCode: string | undefined;
    if (versionId) {
      const targetVersion = (state.versions[itemId] ?? []).find((v) => v.versionId === versionId);
      if (!targetVersion) {
        res.status(404).json({ ok: false, error: 'Versão de backup não encontrada.' });
        return;
      }
      restoredCode = targetVersion.code;
    } else if (state.moduleBaselines?.[itemId]) {
      restoredCode = state.moduleBaselines[itemId];
    }

    if (!restoredCode) {
      res.json({ ok: true, message: 'Módulo já está na versão original salva.' });
      return;
    }

    fs.writeFileSync(absTarget, restoredCode, 'utf8');
    saveState(state);
    const reloadRes = await reloadRestrictionModule(moduleKey);
    res.json({
      ok: true,
      moduleKey,
      reloadOk: reloadRes.ok,
      sha256: computeSha256(restoredCode),
      message: 'Código restaurado e recarregado com sucesso no motor ativo.',
    });
  });

  app.post('/api/restrictions-control/evaluate', async (req: Request, res: Response) => {
    const body = req.body ?? {};
    const modeRaw = String(body.mode || 'IMG2IMG').toUpperCase();
    const mode =
      modeRaw === 'TXT2IMG' || modeRaw === 'INPAINT' ? modeRaw : 'IMG2IMG';
    const result = await evaluateExclusiveRestrictionsOnServer({
      runGenerationCheck: Boolean(body.runGenerationCheck),
      runMaskCheck: Boolean(body.runMaskCheck),
      mode,
      stage: body.stage,
      positivePrompt: String(body.positivePrompt || ''),
      negativePrompt: String(body.negativePrompt || ''),
      steps: typeof body.steps === 'number' ? body.steps : undefined,
      cfg: typeof body.cfg === 'number' ? body.cfg : undefined,
      denoiseStrength:
        typeof body.denoiseStrength === 'number' ? body.denoiseStrength : undefined,
      width: typeof body.width === 'number' ? body.width : undefined,
      height: typeof body.height === 'number' ? body.height : undefined,
      isSecondAiPass: Boolean(body.isSecondAiPass),
      hasSourceImage: body.hasSourceImage !== undefined ? Boolean(body.hasSourceImage) : true,
      regions: Array.isArray(body.regions) ? body.regions : [],
      hasPaintedMask: Boolean(body.hasPaintedMask),
      hasRefinedMask: Boolean(body.hasRefinedMask),
      hasMaskPreview: Boolean(body.hasMaskPreview),
      isSelectionApproved: Boolean(body.isSelectionApproved),
      selectionApprovalMeta: body.selectionApprovalMeta ?? null,
      expectedImageFingerprint:
        typeof body.expectedImageFingerprint === 'string'
          ? body.expectedImageFingerprint
          : undefined,
      manualOperation: body.manualOperation,
      manualRegionId:
        typeof body.manualRegionId === 'string' ? body.manualRegionId : undefined,
      notes: typeof body.notes === 'string' ? body.notes : '',
      clientProfile: body.restrictionProfile ?? null,
    });
    res.json({ ok: true, ...result });
  });

  // Restrições reais persistentes
  app.get('/api/customization/restrictions', (_req: Request, res: Response) => {
    const state = loadState();
    res.json({
      activeProfileId: state.activeRestrictionProfileId,
      profiles: state.restrictionProfiles,
    });
  });

  app.post('/api/customization/restrictions', requireRestrictionsAdmin, (req: Request, res: Response) => {
    const { activeProfileId, profiles } = req.body ?? {};
    const state = loadState();
    if (activeProfileId) {
      state.activeRestrictionProfileId = activeProfileId;
    }
    if (Array.isArray(profiles) && profiles.length > 0) {
      // Garante que nenhuma regra imutável seja removida ou desativada via requisição
      state.restrictionProfiles = profiles.map((p: RestrictionProfileConfig) => ({
        ...p,
        rules: (p.rules || []).map((r: RestrictionRuleItem) =>
          r.immutable ? { ...r, enabled: true } : r
        ),
      }));
    }
    saveState(state);
    res.json({
      ok: true,
      activeProfileId: state.activeRestrictionProfileId,
      profiles: state.restrictionProfiles,
    });
  });

  // Status real dos 6 motores neurais locais (CPU) e modelos em local_models/
  app.get('/api/inference/status', (_req: Request, res: Response) => {
    res.json(inspectLocalModelsStatus());
  });

  // Download sob demanda dos pesos ONNX completos de uma das 6 IAs no Hugging Face
  app.post('/api/inference/download-engine', async (req: Request, res: Response) => {
    try {
      const requestedId = String(req.body?.engineId || '').trim();
      const validIds = new Set<string>(REGISTERED_AI_ENGINES.map((e) => e.id));
      if (!validIds.has(requestedId)) {
        res.status(400).json({
          ok: false,
          error: `Motor de IA inválido para download: ${requestedId || '(vazio)'}`,
        });
        return;
      }
      const result = await downloadEngineWeightsFromHf(requestedId as ConcreteAiEngineId);
      res.json({
        ...result,
        status: inspectLocalModelsStatus(),
      });
    } catch (err) {
      res.status(500).json({
        ok: false,
        error: err instanceof Error ? err.message : 'Falha ao baixar pesos ONNX do motor selecionado.',
      });
    }
  });

  // 1ª IA — Execução neural real offline/online em CPU (TXT2IMG, IMG2IMG, INPAINT)
  // Exclusividade: apenas Módulo 1 e Módulo 2 decidem bloqueio.
  app.post('/api/inference/generate', async (req: Request, res: Response) => {
    try {
      const body = req.body ?? {};
      const mode = String(body.mode || 'IMG2IMG').toUpperCase();
      if (mode !== 'TXT2IMG' && mode !== 'IMG2IMG' && mode !== 'INPAINT') {
        res.status(400).json({ error: `Modo de geração inválido: ${mode}` });
        return;
      }
      const requestedEngineRaw = String(body.engine || 'auto').trim();
      const validEngines = new Set<string>(['auto', ...REGISTERED_AI_ENGINES.map((e) => e.id)]);
      if (!validEngines.has(requestedEngineRaw)) {
        res.status(400).json({ error: `Motor de IA inválido: ${requestedEngineRaw}` });
        return;
      }
      const requestedEngine = requestedEngineRaw as InferenceEngineId;

      const positivePrompt = String(body.positivePrompt || '');
      const negativePrompt = String(body.negativePrompt || '');
      if (mode !== 'TXT2IMG' && !body.imageDataUrl) {
        res.status(400).json({ error: `Modo ${mode} exige imagem de entrada.` });
        return;
      }

      const gate = await evaluateExclusiveRestrictionsOnServer({
        runGenerationCheck: true,
        runMaskCheck: true,
        mode,
        stage: 'PRE_INPAINT_OR_GENERATION',
        positivePrompt,
        negativePrompt,
        steps: typeof body.steps === 'number' ? body.steps : undefined,
        cfg: typeof body.cfg === 'number' ? body.cfg : undefined,
        denoiseStrength:
          typeof body.denoiseStrength === 'number' ? body.denoiseStrength : undefined,
        width: typeof body.width === 'number' ? body.width : undefined,
        height: typeof body.height === 'number' ? body.height : undefined,
        isSecondAiPass: false,
        hasSourceImage: Boolean(body.imageDataUrl),
        regions: Array.isArray(body.regions) ? body.regions : [],
        hasPaintedMask: Boolean(body.hasPaintedMask ?? body.maskDataUrl),
        hasRefinedMask: Boolean(body.hasRefinedMask),
        hasMaskPreview: Boolean(body.maskDataUrl),
        isSelectionApproved: Boolean(body.isSelectionApproved),
        selectionApprovalMeta: body.selectionApprovalMeta ?? null,
        expectedImageFingerprint:
          typeof body.expectedImageFingerprint === 'string'
            ? body.expectedImageFingerprint
            : undefined,
        clientProfile: body.restrictionProfile ?? null,
      });

      if (!gate.allowed) {
        res.status(422).json({
          ok: false,
          blockedByModule: gate.blockedByModule,
          triggeredRuleId: gate.triggeredRuleId,
          error: gate.blockingReason || 'Geração bloqueada pelas restrições ativas.',
          restrictionWarnings: gate.warnings,
          restrictionFailedChecks: gate.failedChecks,
          restrictionFailureReport: gate.failureSummaryReport,
        });
        return;
      }

      const result = await runLocalNeuralGeneration({
        mode,
        engine: requestedEngine,
        imageDataUrl: body.imageDataUrl,
        maskDataUrl: body.maskDataUrl,
        positivePrompt: positivePrompt.trim(),
        negativePrompt,
        steps: typeof body.steps === 'number' ? body.steps : undefined,
        cfg: typeof body.cfg === 'number' ? body.cfg : undefined,
        seed: typeof body.seed === 'number' ? body.seed : undefined,
        denoiseStrength:
          typeof body.denoiseStrength === 'number' ? body.denoiseStrength : undefined,
        scheduler: typeof body.scheduler === 'string' ? body.scheduler : undefined,
        width: typeof body.width === 'number' ? body.width : undefined,
        height: typeof body.height === 'number' ? body.height : undefined,
        saveToOutputsName:
          typeof body.saveToOutputsName === 'string' ? body.saveToOutputsName : undefined,
      });

      res.json({
        ok: true,
        requiresPaidApi: false,
        restrictionWarnings: gate.warnings,
        restrictionFailedChecks: gate.failedChecks,
        restrictionFailureReport: gate.failureSummaryReport,
        ...result,
      });
    } catch (err) {
      if (err instanceof MissingModelWeightsError) {
        res.status(503).json({
          ok: false,
          error: err.message,
          engineId: err.engineId,
          missingFiles: err.missingFiles,
        });
        return;
      }
      res.status(500).json({
        ok: false,
        error: err instanceof Error ? err.message : 'Erro interno na inferência neural CPU.',
      });
    }
  });

  // 2ª IA — Passagem sequencial real mantendo os mesmos prompts após liberar 1ª IA
  app.post('/api/inference/refine', async (req: Request, res: Response) => {
    try {
      const body = req.body ?? {};
      const mode = String(body.mode || 'IMG2IMG').toUpperCase();
      if (mode !== 'TXT2IMG' && mode !== 'IMG2IMG' && mode !== 'INPAINT') {
        res.status(400).json({ error: `Modo inválido: ${mode}` });
        return;
      }
      if (!body.firstPassDataUrl) {
        res.status(400).json({ error: 'Imagem da 1ª IA ausente para passagem da 2ª IA.' });
        return;
      }
      const positivePrompt = String(body.positivePrompt || '');
      const negativePrompt = String(body.negativePrompt || '');

      const gate = await evaluateExclusiveRestrictionsOnServer({
        runGenerationCheck: true,
        runMaskCheck: true,
        mode,
        stage: 'IA2_POST_GENERATION',
        positivePrompt,
        negativePrompt,
        steps: typeof body.steps === 'number' ? body.steps : undefined,
        cfg: typeof body.cfg === 'number' ? body.cfg : undefined,
        denoiseStrength:
          typeof body.denoiseStrength === 'number' ? body.denoiseStrength : undefined,
        width: typeof body.width === 'number' ? body.width : undefined,
        height: typeof body.height === 'number' ? body.height : undefined,
        isSecondAiPass: true,
        hasSourceImage: Boolean(body.originalDataUrl || body.firstPassDataUrl),
        regions: Array.isArray(body.regions) ? body.regions : [],
        hasPaintedMask: Boolean(body.hasPaintedMask ?? body.maskDataUrl),
        hasRefinedMask: Boolean(body.hasRefinedMask),
        hasMaskPreview: Boolean(body.maskDataUrl),
        isSelectionApproved: Boolean(body.isSelectionApproved),
        selectionApprovalMeta: body.selectionApprovalMeta ?? null,
        expectedImageFingerprint:
          typeof body.expectedImageFingerprint === 'string'
            ? body.expectedImageFingerprint
            : undefined,
        clientProfile: body.restrictionProfile ?? null,
      });

      if (!gate.allowed) {
        res.status(422).json({
          ok: false,
          blockedByModule: gate.blockedByModule,
          triggeredRuleId: gate.triggeredRuleId,
          error: gate.blockingReason || '2ª IA bloqueada pelas restrições ativas.',
          restrictionWarnings: gate.warnings,
          restrictionFailedChecks: gate.failedChecks,
          restrictionFailureReport: gate.failureSummaryReport,
        });
        return;
      }

      const result = await runLocalNeuralSecondPass({
        firstPassDataUrl: body.firstPassDataUrl,
        originalDataUrl: body.originalDataUrl,
        maskDataUrl: body.maskDataUrl,
        mode,
        previousEngine: body.previousEngine,
        positivePrompt: positivePrompt.trim(),
        negativePrompt,
        steps: typeof body.steps === 'number' ? body.steps : undefined,
        cfg: typeof body.cfg === 'number' ? body.cfg : undefined,
        seed: typeof body.seed === 'number' ? body.seed : undefined,
        denoiseStrength:
          typeof body.denoiseStrength === 'number' ? body.denoiseStrength : undefined,
        scheduler: typeof body.scheduler === 'string' ? body.scheduler : undefined,
        width: typeof body.width === 'number' ? body.width : undefined,
        height: typeof body.height === 'number' ? body.height : undefined,
        saveToOutputsName:
          typeof body.saveToOutputsName === 'string' ? body.saveToOutputsName : undefined,
      });

      res.json({
        ok: true,
        requiresPaidApi: false,
        restrictionWarnings: gate.warnings,
        restrictionFailedChecks: gate.failedChecks,
        restrictionFailureReport: gate.failureSummaryReport,
        ...result,
      });
    } catch (err) {
      if (err instanceof MissingModelWeightsError) {
        res.status(503).json({
          ok: false,
          error: err.message,
          engineId: err.engineId,
          missingFiles: err.missingFiles,
        });
        return;
      }
      res.status(500).json({
        ok: false,
        error: err instanceof Error ? err.message : 'Erro interno na execução da 2ª IA.',
      });
    }
  });

  // IA 1 — Segmentação neural real via U2-Net ONNX CPU (passa pelo Módulo 2)
  app.post('/api/inference/segment', async (req: Request, res: Response) => {
    try {
      const body = req.body ?? {};
      const imageDataUrl = String(body.imageDataUrl || '');
      if (!imageDataUrl) {
        res.status(400).json({ ok: false, error: 'Imagem de entrada ausente para segmentação.' });
        return;
      }

      const gate = await evaluateExclusiveRestrictionsOnServer({
        runGenerationCheck: false,
        runMaskCheck: true,
        mode: 'INPAINT',
        stage: 'IA1_SEGMENTATION',
        positivePrompt: String(body.positivePrompt || ''),
        negativePrompt: String(body.negativePrompt || ''),
        notes: String(body.focusHint || ''),
        hasSourceImage: true,
        regions: Array.isArray(body.regions) ? body.regions : [],
        clientProfile: body.restrictionProfile ?? null,
      });

      if (!gate.allowed) {
        res.status(422).json({
          ok: false,
          blockedByModule: gate.blockedByModule,
          triggeredRuleId: gate.triggeredRuleId,
          error: gate.blockingReason || 'Segmentação IA 1 bloqueada pelo Motor de Máscaras.',
          restrictionWarnings: gate.warnings,
          restrictionFailedChecks: gate.failedChecks,
          restrictionFailureReport: gate.failureSummaryReport,
        });
        return;
      }

      const result = await runLocalNeuralSegmentation(
        imageDataUrl,
        String(body.focusHint || '')
      );
      res.json({
        ok: true,
        requiresPaidApi: false,
        restrictionWarnings: gate.warnings,
        restrictionFailedChecks: gate.failedChecks,
        restrictionFailureReport: gate.failureSummaryReport,
        ...result,
      });
    } catch (err) {
      if (err instanceof MissingModelWeightsError) {
        res.json({
          ok: true,
          isNeuralModelActive: false,
          engineUsed: null,
          engineId: err.engineId,
          missingFiles: err.missingFiles,
          message:
            'Peso neural u2net_human_seg.onnx ausente em local_models/u2net_human_seg/. O cliente pode usar segmentação heurística explícita ou instalar o arquivo .onnx.',
        });
        return;
      }
      res.status(500).json({
        ok: false,
        error: err instanceof Error ? err.message : 'Erro interno na segmentação neural.',
      });
    }
  });

  // IA 2 — Refinamento neural de máscaras e bloqueio de vazamento (passa pelo Módulo 2)
  app.post('/api/inference/refine-mask', async (req: Request, res: Response) => {
    try {
      const body = req.body ?? {};
      const imageDataUrl = String(body.imageDataUrl || '');
      const maskDataUrl = String(body.maskDataUrl || '');
      if (!imageDataUrl || !maskDataUrl) {
        res.status(400).json({
          ok: false,
          error: 'imageDataUrl e maskDataUrl são obrigatórios para refinamento da IA 2.',
        });
        return;
      }

      const gate = await evaluateExclusiveRestrictionsOnServer({
        runGenerationCheck: false,
        runMaskCheck: true,
        mode: 'INPAINT',
        stage: 'IA2_MASK_REFINEMENT',
        positivePrompt: String(body.positivePrompt || ''),
        negativePrompt: String(body.negativePrompt || ''),
        notes: String(body.notes || body.focusHint || ''),
        hasSourceImage: true,
        regions: Array.isArray(body.regions) ? body.regions : [],
        hasPaintedMask: Boolean(body.hasPaintedMask ?? maskDataUrl),
        hasMaskPreview: Boolean(maskDataUrl),
        clientProfile: body.restrictionProfile ?? null,
      });

      if (!gate.allowed) {
        res.status(422).json({
          ok: false,
          blockedByModule: gate.blockedByModule,
          triggeredRuleId: gate.triggeredRuleId,
          error: gate.blockingReason || 'Refinamento IA 2 bloqueado pelo Motor de Máscaras.',
          restrictionWarnings: gate.warnings,
          restrictionFailedChecks: gate.failedChecks,
          restrictionFailureReport: gate.failureSummaryReport,
        });
        return;
      }

      const result = await runLocalNeuralMaskRefinement({
        imageDataUrl,
        maskDataUrl,
        lockedMaskDataUrl:
          typeof body.lockedMaskDataUrl === 'string' ? body.lockedMaskDataUrl : undefined,
        featherPx: typeof body.featherPx === 'number' ? body.featherPx : 4,
        closeHoles: typeof body.closeHoles === 'boolean' ? body.closeHoles : true,
        focusHint: typeof body.focusHint === 'string' ? body.focusHint : undefined,
      });
      res.json({
        ok: true,
        requiresPaidApi: false,
        restrictionWarnings: gate.warnings,
        restrictionFailedChecks: gate.failedChecks,
        restrictionFailureReport: gate.failureSummaryReport,
        ...result,
      });
    } catch (err) {
      if (err instanceof MissingModelWeightsError) {
        res.json({
          ok: true,
          isNeuralModelActive: false,
          engineUsed: null,
          engineId: err.engineId,
          missingFiles: err.missingFiles,
          message:
            'Peso neural u2net_human_seg.onnx ausente para IA 2; usando refinamento morfológico Chamfer local.',
        });
        return;
      }
      res.status(500).json({
        ok: false,
        error: err instanceof Error ? err.message : 'Erro interno no refinamento de máscara IA 2.',
      });
    }
  });

  const isProd = process.env.NODE_ENV === 'production';
  if (!isProd) {
    const { createServer: createViteServer } = await import('vite');
    const vite = await createViteServer({
      server: { middlewareMode: true },
      appType: 'spa',
    });
    app.use(vite.middlewares);
  } else {
    const distDir = path.resolve(__dirname, 'dist');
    app.use(express.static(distDir));
    app.get('*', (_req: Request, res: Response) => {
      const indexHtml = path.join(distDir, 'index.html');
      if (fs.existsSync(indexHtml)) {
        res.sendFile(indexHtml);
      } else {
        res.status(404).send('Build dist/index.html not found');
      }
    });
  }

  app.listen(PORT, '0.0.0.0', () => {
    console.log(`NexaForge Studio local server listening on http://0.0.0.0:${PORT}`);
  });
}

startServer().catch((err) => {
  console.error('Failed to start server:', err);
  process.exit(1);
});
