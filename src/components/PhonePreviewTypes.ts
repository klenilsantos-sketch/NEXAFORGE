export type StoreRoute =
  | 'vehicle_home'
  | 'vehicle_catalog'
  | 'vehicle_details'
  | 'vehicle_contact'
  | 'vehicle_settings';

export type InternalRoute =
  | 'home'
  | 'image_editor'
  | 'selection'
  | 'refinement'
  | 'generation'
  | 'prompt_studio'
  | 'history'
  | 'settings'
  | 'settings_backups'
  | 'customization';

export type ScreenRoute = StoreRoute | InternalRoute;

export interface SecondaryAction {
  id: string;
  label: string;
  onSelect: () => void;
}

export type VehicleCategory =
  | 'Todos'
  | 'Carros'
  | 'Motos'
  | 'SUV'
  | 'Sedan'
  | 'Hatch'
  | 'Picape'
  | 'Moto Esportiva'
  | 'Moto Trail';

export interface VehicleListing {
  id: string;
  vehicleKind: 'Carro' | 'Moto';
  brand: string;
  model: string;
  year: string;
  mileageKm: string;
  priceDisplay: string;
  fuelAndTransmission: string;
  category: Exclude<VehicleCategory, 'Todos' | 'Carros' | 'Motos'>;
  colorName: string;
  features: string[];
  purchaseOptions?: string[];
  description: string;
  photos: string[];
  isFeatured: boolean;
  isFavorite: boolean;
}

export interface VehicleRequestItem {
  id: string;
  type: 'Avaliação do veículo' | 'Agendamento de visita';
  vehicleHeadline: string;
  requesterName: string;
  requesterContact: string;
  details: string;
  createdAtIso: string;
}

export interface StoreUiPreferences {
  showMileageInCards: boolean;
  highlightFeaturedBanner: boolean;
  storeTagline: string;
}

export interface StoreBackupEntry {
  backupId: string;
  createdAtIso: string;
  sha256: string;
  itemCount: number;
}

export interface ImportedEditorImage {
  dataUrl: string;
  fileName: string;
  mimeType: string;
  originalWidth: number;
  originalHeight: number;
  workingWidth: number;
  workingHeight: number;
  sampleSize: number;
  fileSizeKb: number;
}

export interface DetectedRegionBox {
  regionId: string;
  label: string;
  confidence: number;
  colorHex: string;
  description: string;
  bbox: {
    x: number;
    y: number;
    w: number;
    h: number;
  };
  maskDataUrl?: string;
  isTarget: boolean;
  isLocked: boolean;
}

export interface RefinementSummaryReport {
  refinementSummary: string;
  edgeQualityScore: number;
  leakPreventionNote: string;
  refinedPromptDirective: string;
  refinedOverlayDataUrl?: string;
  refinedMaskDataUrl?: string;
  featherPx: number;
  closeHoles: boolean;
  isNeuralModelActive?: boolean;
  leakPreventedPixels?: number;
  approvedReady: boolean;
  modelUsed: string;
}

export interface SelectionApprovalMetadata {
  approvedAtIso: string;
  sealSha256: string;
  imageFingerprint: string;
  targetLabels: string[];
  lockedLabels: string[];
  hasManualBrush: boolean;
  hasIa2Refinement: boolean;
}

export interface GenerationHistoryEntry {
  id: string;
  createdAtIso: string;
  mode: 'INPAINT' | 'IMG2IMG' | 'TXT2IMG';
  positivePrompt: string;
  negativePrompt: string;
  modelUsed: string;
  restrictionProfile: string;
  seed?: number;
  steps?: number;
  cfg?: number;
  denoiseStrength?: number;
  passNumber?: 1 | 2;
  sourcePreviewUrl?: string;
  resultImageUrl: string;
  notes?: string;
}

export interface RestrictionRuleItem {
  id: string;
  title: string;
  description: string;
  scope: 'Prompt' | 'Entrada' | 'Saída';
  enabled: boolean;
  immutable: boolean;
  blockedTerms: string[];
}

export interface RestrictionProfileConfig {
  id: 'Familiar' | 'Cinematográfico' | 'Documentário' | 'Personalizado';
  description: string;
  rules: RestrictionRuleItem[];
}

export interface CatalogSubFunctionSummary {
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
  isUserCreated: boolean;
  status: 'Salvo' | 'Validado' | 'Requer Rebuild APK' | 'Aplicado';
  sha256: string;
}

export interface CatalogClassificationGroup {
  id: string;
  title: string;
  description: string;
  generalEngineTitle: string;
  items: CatalogSubFunctionSummary[];
}

export interface CatalogItemDetail extends CatalogSubFunctionSummary {
  code: string;
  originalCode: string;
  dependencies: string[];
  callers: string[];
  versions: Array<{
    versionId: string;
    savedAtIso: string;
    sha256: string;
    reason: string;
    code: string;
  }>;
}

export interface ScreenMetadata {
  route: ScreenRoute;
  title: string;
  area: 'store' | 'internal';
  isPrimaryTab: boolean;
  helpText: string;
}

export const SCREEN_LIST: ScreenMetadata[] = [
  {
    route: 'vehicle_home',
    title: 'AutoPrime Motors — Carros & Motos',
    area: 'store',
    isPrimaryTab: true,
    helpText:
      'Vitrine comercial de carros e motos. Explore os destaques, filtre por categoria, veja opções de compra e agende atendimento.',
  },
  {
    route: 'vehicle_catalog',
    title: 'Catálogo de Carros & Motos',
    area: 'store',
    isPrimaryTab: true,
    helpText:
      'Catálogo filtrável entre carros e motos por categoria, busca e favoritos.',
  },
  {
    route: 'vehicle_details',
    title: 'Detalhes do Veículo',
    area: 'store',
    isPrimaryTab: false,
    helpText:
      'Galeria de fotos, especificações técnicas, opções de compra, solicitação de avaliação e agendamento de visita.',
  },
  {
    route: 'vehicle_contact',
    title: 'Atendimento e Contato',
    area: 'store',
    isPrimaryTab: true,
    helpText:
      'Área de atendimento ao cliente, solicitação de avaliação do veículo e agendamento de visita.',
  },
  {
    route: 'vehicle_settings',
    title: 'Configurações da Loja',
    area: 'store',
    isPrimaryTab: true,
    helpText:
      'Preferências visuais da loja, notificações e opção de backup dos dados da vitrine.',
  },
  {
    route: 'home',
    title: 'NexaForge Studio — Área Interna',
    area: 'internal',
    isPrimaryTab: true,
    helpText:
      'Área interna gratuita e local do NexaForge Studio: Editor de imagem, Prompt Positivo/Negativo, IA 1, IA 2, Geração local, Prompt Studio, Central de Personalização e Backups.',
  },
  {
    route: 'image_editor',
    title: 'Editor de imagem',
    area: 'internal',
    isPrimaryTab: true,
    helpText:
      'Importe uma imagem da sua galeria/armazenamento, informe o Prompt Positivo e Negativo logo após importar, faça rotação, recorte, zoom, desfazer/refazer e avance para IA 1 ou Geração.',
  },
  {
    route: 'selection',
    title: 'Seleção (IA 1 Local)',
    area: 'internal',
    isPrimaryTab: false,
    helpText:
      'A IA 1 local analisa a imagem importada na CPU (sem API paga) e cria máscaras/regiões editáveis e bloqueadas antes da edição.',
  },
  {
    route: 'refinement',
    title: 'Refinamento de Máscaras (IA 2)',
    area: 'internal',
    isPrimaryTab: false,
    helpText:
      'Refina bordas, vazamentos e bloqueios das máscaras antes da aprovação explícita. Não gera a imagem final nesta etapa.',
  },
  {
    route: 'generation',
    title: 'Geração de Imagem (IA Local)',
    area: 'internal',
    isPrimaryTab: true,
    helpText:
      'Executa a 1ª IA localmente com base nos prompts positivo e negativo e nas máscaras aprovadas, e permite passar o resultado + mesmos prompts para uma 2ª IA refazer/aprimorar.',
  },
  {
    route: 'prompt_studio',
    title: 'Prompt Studio e Pesos',
    area: 'internal',
    isPrimaryTab: false,
    helpText:
      'Editor de prompt positivo/negativo com ajuste visual de peso por palavra ou trecho (trecho:peso) e envio direto para geração.',
  },
  {
    route: 'customization',
    title: 'Central de Personalização',
    area: 'internal',
    isPrimaryTab: false,
    helpText:
      'Classificação completa por catálogo e subcatálogo (Código do Motor Geral + passos e funções) com edição, cópia, colagem, exclusão, criação, rollback e restrições.',
  },
  {
    route: 'history',
    title: 'Histórico',
    area: 'internal',
    isPrimaryTab: false,
    helpText: 'Histórico de gerações e edições concluídas com prompt, parâmetros, passagem da IA e preview.',
  },
  {
    route: 'settings',
    title: 'Configurações Técnicas',
    area: 'internal',
    isPrimaryTab: true,
    helpText:
      'Configurações locais de CPU, armazenamento privado, motores gratuitos/offline, backups e retorno à interface comercial da loja.',
  },
  {
    route: 'settings_backups',
    title: 'Backups e Restauração',
    area: 'internal',
    isPrimaryTab: false,
    helpText: 'Snapshots salvos e verificação SHA-256.',
  },
];
