export type InferenceEngineId =
  | 'auto'
  | 'lama_inpaint'
  | 'lcm_tiny_sd'
  | 'epicrealism_cpu'
  | 'realistic_vision_cpu'
  | 'modi_3d_cpu'
  | 'redshift_3d_cpu';

export type ConcreteAiEngineId = Exclude<InferenceEngineId, 'auto'>;

export type AiEngineCategory = 'existing' | 'realistic' | '3d';

export type InferenceMode = 'TXT2IMG' | 'IMG2IMG' | 'INPAINT';

export interface AiEngineDefinition {
  id: ConcreteAiEngineId;
  name: string;
  definition: string;
  category: AiEngineCategory;
  shortDescription: string;
  sourceRepo: string;
  license: string;
  hasBuiltInSafetyChecker: false;
  supportsOfflineCpu: true;
  supportsOnlineCpu: true;
  supportedModes: InferenceMode[];
  recommendedSteps: number;
  recommendedCfg: number;
  recommendedScheduler: 'lcm' | 'euler' | 'ddim';
  styleTriggerTokens: string;
  defaultNegativeHints: string;
  approxDownloadLabel: string;
  androidMnnModelId: string;
  hfBaseUrl: string;
}

/**
 * Catálogo oficial das 6 IAs pré-cadastradas do NexaForge Studio:
 * - 2 existentes (LaMa Inpaint + LCM-Tiny-SD CPU)
 * - 2 novas IAs Realistas (epiCRealism Photo + Realistic Vision Hyper)
 * - 2 novas IAs de Imagem 3D CGI (Mo-Di Diffusion 3D + Redshift 3D Render)
 *
 * Todas possuem zero `safety_checker` interno no modelo ONNX:
 * qualquer restrição vem exclusivamente dos Módulos 1 e 2 editáveis pelo admin.
 */
export const REGISTERED_AI_ENGINES: AiEngineDefinition[] = [
  {
    id: 'epicrealism_cpu',
    name: 'epiCRealism Photo',
    definition: 'Imagem Realista',
    category: 'realistic',
    shortDescription:
      'Geração e edição fotorrealista cinematográfica na CPU, mantendo iluminação natural, tecidos e cenário fiel.',
    sourceRepo: 'TheyCallMeHex/epiCRealism-ONNX',
    license: 'CreativeML Open RAIL-M (Sem safety checker)',
    hasBuiltInSafetyChecker: false,
    supportsOfflineCpu: true,
    supportsOnlineCpu: true,
    supportedModes: ['TXT2IMG', 'IMG2IMG', 'INPAINT'],
    recommendedSteps: 6,
    recommendedCfg: 6.5,
    recommendedScheduler: 'ddim',
    styleTriggerTokens:
      'raw photo, photorealistic, natural skin pores, studio daylight, crisp focus, high detail',
    defaultNegativeHints: 'cartoon, anime, 3d render, plastic skin, blurry, artifacts',
    approxDownloadLabel: '~4.2 GB ONNX (CPU)',
    androidMnnModelId: 'absoluterealitycpu',
    hfBaseUrl: 'https://huggingface.co/TheyCallMeHex/epiCRealism-ONNX/resolve/main',
  },
  {
    id: 'realistic_vision_cpu',
    name: 'Realistic Vision Hyper',
    definition: 'Imagem Realista',
    category: 'realistic',
    shortDescription:
      'Foco em retratos humanos realistas em 4 passos na CPU; preserva traços faciais, estrutura e transições de idade.',
    sourceRepo: 'Heliosoph/realistic-vision-hyper-onnx',
    license: 'CreativeML Open RAIL-M (Sem safety checker)',
    hasBuiltInSafetyChecker: false,
    supportsOfflineCpu: true,
    supportsOnlineCpu: true,
    supportedModes: ['TXT2IMG', 'IMG2IMG', 'INPAINT'],
    recommendedSteps: 4,
    recommendedCfg: 1.5,
    recommendedScheduler: 'euler',
    styleTriggerTokens:
      'photorealistic portrait, realistic human anatomy, natural facial traits, true lighting, candid photo',
    defaultNegativeHints: 'cgi, illustration, plastic face, deformed features, blurry',
    approxDownloadLabel: '~4.2 GB ONNX Hyper (4 passos CPU)',
    androidMnnModelId: 'chilloutmixcpu',
    hfBaseUrl: 'https://huggingface.co/Heliosoph/realistic-vision-hyper-onnx/resolve/main',
  },
  {
    id: 'modi_3d_cpu',
    name: 'Mo-Di Diffusion 3D',
    definition: 'Imagem 3D (Animação CGI)',
    category: '3d',
    shortDescription:
      'Cria e transforma fotos em imagens 3D estilo filme de animação CGI com volume suave e luz volumétrica (não impressão 3D).',
    sourceRepo: 'TheyCallMeHex/Mo-Di-Diffusion-ONNX',
    license: 'CreativeML Open RAIL-M (Sem safety checker)',
    hasBuiltInSafetyChecker: false,
    supportsOfflineCpu: true,
    supportsOnlineCpu: true,
    supportedModes: ['TXT2IMG', 'IMG2IMG', 'INPAINT'],
    recommendedSteps: 6,
    recommendedCfg: 7.0,
    recommendedScheduler: 'ddim',
    styleTriggerTokens:
      'modern disney style, 3d cgi animated movie still, volumetric studio lighting, subsurface scattering, 3d character shading',
    defaultNegativeHints: '2d flat sketch, wireframe, stl mesh, 3d printing filament, lowres',
    approxDownloadLabel: '~4.2 GB ONNX (CPU)',
    androidMnnModelId: 'qteamixcpu',
    hfBaseUrl: 'https://huggingface.co/TheyCallMeHex/Mo-Di-Diffusion-ONNX/resolve/main',
  },
  {
    id: 'redshift_3d_cpu',
    name: 'Redshift 3D Render',
    definition: 'Imagem 3D (Render PBR)',
    category: '3d',
    shortDescription:
      'Produz imagens 3D CGI estilo Octane/Redshift com materiais PBR, reflexos especulares e profundidade tridimensional.',
    sourceRepo: 'TheyCallMeHex/Redshift-Diffusion-ONNX',
    license: 'CreativeML Open RAIL-M (Sem safety checker)',
    hasBuiltInSafetyChecker: false,
    supportsOfflineCpu: true,
    supportsOnlineCpu: true,
    supportedModes: ['TXT2IMG', 'IMG2IMG', 'INPAINT'],
    recommendedSteps: 6,
    recommendedCfg: 7.0,
    recommendedScheduler: 'ddim',
    styleTriggerTokens:
      'redshift style, 3d cgi render, octane render, pbr materials, global illumination, raytracing depth',
    defaultNegativeHints: '2d drawing, flat painting, cad wireframe, stl print, noisy artifacts',
    approxDownloadLabel: '~4.2 GB ONNX (CPU)',
    androidMnnModelId: 'cuteyukimixcpu',
    hfBaseUrl: 'https://huggingface.co/TheyCallMeHex/Redshift-Diffusion-ONNX/resolve/main',
  },
  {
    id: 'lama_inpaint',
    name: 'LaMa Inpaint Neural',
    definition: 'Remoção & Reconstrução',
    category: 'existing',
    shortDescription:
      'Especializada em apagar objetos indesejados (como buquê, bolsas ou itens) reconstruindo fundo, roupas e mãos com precisão.',
    sourceRepo: 'Carve/LaMa-ONNX',
    license: 'Apache-2.0 (Sem safety checker)',
    hasBuiltInSafetyChecker: false,
    supportsOfflineCpu: true,
    supportsOnlineCpu: true,
    supportedModes: ['INPAINT', 'IMG2IMG'],
    recommendedSteps: 1,
    recommendedCfg: 1.0,
    recommendedScheduler: 'lcm',
    styleTriggerTokens: '',
    defaultNegativeHints: '',
    approxDownloadLabel: '208 MB ONNX FFC (Instalado)',
    androidMnnModelId: 'lama_inpaint',
    hfBaseUrl: 'https://huggingface.co/Carve/LaMa-ONNX/resolve/main',
  },
  {
    id: 'lcm_tiny_sd',
    name: 'LCM-Tiny-SD CPU',
    definition: 'Difusão Base Rápida',
    category: 'existing',
    shortDescription:
      'Motor leve de difusão em 4 passos na CPU ideal para testes rápidos, variações de cena e edição com mínimo uso de RAM.',
    sourceRepo: 'akameswa/lcm-tiny-sd-onnx-fp16',
    license: 'CreativeML Open RAIL-M (Sem safety checker)',
    hasBuiltInSafetyChecker: false,
    supportsOfflineCpu: true,
    supportsOnlineCpu: true,
    supportedModes: ['TXT2IMG', 'IMG2IMG', 'INPAINT'],
    recommendedSteps: 4,
    recommendedCfg: 6.5,
    recommendedScheduler: 'lcm',
    styleTriggerTokens: '',
    defaultNegativeHints: '',
    approxDownloadLabel: '~1.08 GB ONNX (Instalado)',
    androidMnnModelId: 'anythingv5cpu',
    hfBaseUrl: 'https://huggingface.co/akameswa/lcm-tiny-sd-onnx-fp16/resolve/main',
  },
];

export function getAiEngineDefinition(id: InferenceEngineId): AiEngineDefinition {
  if (id === 'auto') {
    return REGISTERED_AI_ENGINES[0];
  }
  return REGISTERED_AI_ENGINES.find((e) => e.id === id) ?? REGISTERED_AI_ENGINES[5];
}
