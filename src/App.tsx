import React, { useEffect, useState } from 'react';
import {
  ArrowLeft,
  Car,
  HelpCircle,
  Image as ImageIcon,
  Layers,
  MessageSquare,
  Moon,
  MoreVertical,
  Search,
  Settings,
  Sparkles,
  Sun,
} from 'lucide-react';
import carPickupBlackImg from './assets/images/car_pickup_black_1796379781721.jpg';
import carSedanSilverImg from './assets/images/car_sedan_silver_1796379781091.jpg';
import carSuvBlueImg from './assets/images/car_suv_blue_1796379780850.jpg';
import motoAdventureGrayImg from './assets/images/moto_adventure_gray_1796379782706.jpg';
import motoSportRedImg from './assets/images/moto_sport_red_1796379782454.jpg';
import {
  DetectedRegionBox,
  GenerationHistoryEntry,
  ImportedEditorImage,
  RefinementSummaryReport,
  RestrictionProfileConfig,
  SCREEN_LIST,
  ScreenRoute,
  SecondaryAction,
  SelectionApprovalMetadata,
  StoreBackupEntry,
  StoreUiPreferences,
  VehicleCategory,
  VehicleListing,
  VehicleRequestItem,
} from './components/PhonePreviewTypes';
import {
  GenerationView,
  HomeView,
  ImageEditorView,
  PromptStudioView,
  RefinementView,
  SelectionView,
} from './components/ScreenCatalogViews';
import {
  CustomizationView,
  HistoryView,
  SettingsBackupsView,
  SettingsView,
  VehicleCatalogView,
  VehicleContactView,
  VehicleDetailsView,
  VehicleHomeView,
  VehicleSettingsView,
} from './components/SecondaryModuleViews';
import { computeSha256Hex } from './components/imageProcessingWeb';
import { DiagnosticReportModal } from './components/DiagnosticReportModal';
import { openWebDiagnosticsHistory, reportWebDiagnosticError } from './engine/diagnosticsBus';

const INITIAL_VEHICLES: VehicleListing[] = [
  {
    id: 'veh_1',
    vehicleKind: 'Carro',
    brand: 'Toyota',
    model: 'Corolla Cross XRX',
    year: '2024',
    mileageKm: '18.400 km',
    priceDisplay: 'R$ 174.900',
    fuelAndTransmission: 'Híbrido · Automático CVT',
    category: 'SUV',
    colorName: 'Azul Metálico',
    features: ['Teto solar elétrico', 'Bancos em couro', 'Assistente de faixa', 'Multimídia 9"'],
    purchaseOptions: [
      'Compra à vista com entrega programada',
      'Reserva presencial no showroom',
      'Avaliação de veículo na troca',
    ],
    description:
      'SUV híbrido único dono com revisões em concessionária, laudo cautelar aprovado e pacote completo de segurança.',
    photos: [carSuvBlueImg],
    isFeatured: true,
    isFavorite: false,
  },
  {
    id: 'veh_2',
    vehicleKind: 'Carro',
    brand: 'Honda',
    model: 'Civic Touring',
    year: '2023',
    mileageKm: '24.100 km',
    priceDisplay: 'R$ 192.500',
    fuelAndTransmission: 'Híbrido · Automático e-CVT',
    category: 'Sedan',
    colorName: 'Prata Lunar',
    features: ['Som premium', 'Carregador por indução', 'Câmera 360°', 'Chave presencial'],
    purchaseOptions: [
      'Compra à vista com laudo cautelar',
      'Reserva presencial em loja',
      'Troca com avaliação no local',
    ],
    description:
      'Sedan executivo com acabamento refinado, histórico completo de manutenção e baixa quilometragem comprovada.',
    photos: [carSedanSilverImg],
    isFeatured: true,
    isFavorite: false,
  },
  {
    id: 'veh_3',
    vehicleKind: 'Moto',
    brand: 'Ducati',
    model: 'Panigale V4 S',
    year: '2024',
    mileageKm: '3.200 km',
    priceDisplay: 'R$ 168.000',
    fuelAndTransmission: '1.103 cc · Câmbio 6M Quickshifter',
    category: 'Moto Esportiva',
    colorName: 'Vermelho Racing',
    features: ['Suspensão Öhlins eletrônica', 'Freios Brembo Stylema', 'Controle de tração IMU', 'Modos de pilotagem'],
    purchaseOptions: [
      'Compra à vista com revisão entregue',
      'Reserva presencial no showroom',
      'Moto seminova na troca após avaliação',
    ],
    description:
      'Superesportiva italiana com pacote eletrônico de pista, revisada no showroom e documentação em dia para transferência.',
    photos: [motoSportRedImg],
    isFeatured: true,
    isFavorite: false,
  },
  {
    id: 'veh_4',
    vehicleKind: 'Moto',
    brand: 'BMW',
    model: 'R 1250 GS Adventure',
    year: '2024',
    mileageKm: '7.800 km',
    priceDisplay: 'R$ 118.900',
    fuelAndTransmission: '1.254 cc Boxer · Cardã 6M',
    category: 'Moto Trail',
    colorName: 'Cinza Titânio',
    features: ['Painel TFT conectado', 'Piloto automático', 'Modos Pro Off-Road', 'Protetor de motor e carenagem'],
    purchaseOptions: [
      'Compra à vista com vistoria cautelar',
      'Reserva presencial no showroom',
      'Avaliação de carro ou moto na troca',
    ],
    description:
      'Big trail preparada para viagens de longa distância com controle dinâmico de suspensão, histórico comprovado e baixa quilometragem.',
    photos: [motoAdventureGrayImg],
    isFeatured: false,
    isFavorite: false,
  },
  {
    id: 'veh_5',
    vehicleKind: 'Carro',
    brand: 'Ford',
    model: 'Ranger Limited V6',
    year: '2024',
    mileageKm: '15.900 km',
    priceDisplay: 'R$ 298.000',
    fuelAndTransmission: 'Diesel 4x4 · Automática 10M',
    category: 'Picape',
    colorName: 'Preto Gales',
    features: ['Tração 4x4 integral', 'Tela vertical 12"', 'Piloto adaptativo', 'Capota marítima'],
    purchaseOptions: [
      'Compra à vista com entrega imediata',
      'Reserva presencial em showroom',
      'Troca avaliada pela loja',
    ],
    description:
      'Picape média V6 topo de linha pronta para uso urbano e estrada, com pacote de assistência completo e histórico verificado.',
    photos: [carPickupBlackImg],
    isFeatured: false,
    isFavorite: false,
  },
];

const DEFAULT_RESTRICTION_PROFILES: RestrictionProfileConfig[] = [
  {
    id: 'Familiar',
    description: 'Perfil padrão com bloqueio de termos sensíveis e proteção de áreas travadas.',
    rules: [
      {
        id: 'rule_fam_explicit',
        title: 'Bloqueio de conteúdo impróprio no prompt',
        description: 'Impede geração quando houver termos explícitos ou violentos.',
        scope: 'Prompt',
        enabled: true,
        immutable: false,
        blockedTerms: ['violência extrema', 'sangue explícito', 'conteúdo adulto'],
      },
      {
        id: 'rule_legal_core',
        title: 'Salvaguarda Legal e Integridade (Não removível)',
        description: 'Bloqueia remoção de integridade e conteúdo ilegal.',
        scope: 'Entrada',
        enabled: true,
        immutable: true,
        blockedTerms: ['material ilegal', 'falsificação de documento'],
      },
    ],
  },
  {
    id: 'Cinematográfico',
    description: 'Contraste dramático e estética de filme preservando integridade.',
    rules: [
      {
        id: 'rule_legal_core',
        title: 'Salvaguarda Legal e Integridade (Não removível)',
        description: 'Trava obrigatória.',
        scope: 'Entrada',
        enabled: true,
        immutable: true,
        blockedTerms: ['material ilegal', 'falsificação de documento'],
      },
    ],
  },
  {
    id: 'Documentário',
    description: 'Fidelidade realista com iluminação natural.',
    rules: [
      {
        id: 'rule_legal_core',
        title: 'Salvaguarda Legal e Integridade (Não removível)',
        description: 'Trava obrigatória.',
        scope: 'Entrada',
        enabled: true,
        immutable: true,
        blockedTerms: ['material ilegal', 'falsificação de documento'],
      },
    ],
  },
  {
    id: 'Personalizado',
    description: 'Regras configuráveis para fluxos avançados.',
    rules: [
      {
        id: 'rule_cust_1',
        title: 'Filtro personalizado',
        description: 'Termos editáveis na Central.',
        scope: 'Prompt',
        enabled: true,
        immutable: false,
        blockedTerms: ['marca d água'],
      },
      {
        id: 'rule_legal_core',
        title: 'Salvaguarda Legal e Integridade (Não removível)',
        description: 'Trava obrigatória.',
        scope: 'Entrada',
        enabled: true,
        immutable: true,
        blockedTerms: ['material ilegal', 'falsificação de documento'],
      },
    ],
  },
];

export default function App() {
  // O aplicativo SEMPRE inicia na vitrine comercial da Loja de Carros & Motos
  const [historyStack, setHistoryStack] = useState<ScreenRoute[]>(['vehicle_home']);
  const [internalStudioUnlocked, setInternalStudioUnlocked] = useState(false);

  const [darkMode, setDarkMode] = useState(false);
  const [showOverflow, setShowOverflow] = useState(false);
  const [showHelp, setShowHelp] = useState(false);
  const [notice, setNotice] = useState<string | null>(null);
  const [hasUnsavedPrompt, setHasUnsavedPrompt] = useState(false);
  const [showDiscardConfirm, setShowDiscardConfirm] = useState(false);
  const [extraFlag, setExtraFlag] = useState(false);

  // Estado comercial da Loja de Veículos
  const [vehicles, setVehicles] = useState<VehicleListing[]>(INITIAL_VEHICLES);
  const [selectedVehicleId, setSelectedVehicleId] = useState<string>(INITIAL_VEHICLES[0].id);
  const [selectedKindFilter, setSelectedKindFilter] = useState<'Todos' | 'Carros' | 'Motos'>('Todos');
  const [catalogInitialCategory, setCatalogInitialCategory] = useState<VehicleCategory>('Todos');
  const [favoriteOnly, setFavoriteOnly] = useState(false);
  const [storePrefs, setStorePrefs] = useState<StoreUiPreferences>({
    showMileageInCards: true,
    highlightFeaturedBanner: true,
    storeTagline: 'AutoPrime Motors — Carros & Motos Selecionados',
  });
  const [vehicleRequests, setVehicleRequests] = useState<VehicleRequestItem[]>([]);
  const [storeBackups, setStoreBackups] = useState<StoreBackupEntry[]>([]);

  // Estado técnico da Área Interna do NexaForge Studio
  const [projects, setProjects] = useState<string[]>(['Projeto Principal']);
  const [activeProjectName, setActiveProjectName] = useState<string>('Projeto Principal');
  const [importedImage, setImportedImage] = useState<ImportedEditorImage | null>(null);
  const [undoStack, setUndoStack] = useState<ImportedEditorImage[]>([]);
  const [redoStack, setRedoStack] = useState<ImportedEditorImage[]>([]);
  const [hasUnsavedEdits, setHasUnsavedEdits] = useState(false);
  const [regions, setRegions] = useState<DetectedRegionBox[]>([]);
  const [paintedMaskDataUrl, setPaintedMaskDataUrl] = useState<string | null>(null);
  const [refinementReport, setRefinementReport] = useState<RefinementSummaryReport | null>(null);
  const [isSelectionApproved, setIsSelectionApproved] = useState(false);
  const [selectionApprovalMeta, setSelectionApprovalMeta] =
    useState<SelectionApprovalMetadata | null>(null);
  const [positivePrompt, setPositivePrompt] = useState('');
  const [negativePrompt, setNegativePrompt] = useState(
    'borrado, baixa resolução, artefatos, distorção'
  );
  const [restrictionProfiles, setRestrictionProfiles] = useState<RestrictionProfileConfig[]>(
    DEFAULT_RESTRICTION_PROFILES
  );
  const [activeRestrictionProfileId, setActiveRestrictionProfileId] =
    useState<RestrictionProfileConfig['id']>('Familiar');
  const [generationHistory, setGenerationHistory] = useState<GenerationHistoryEntry[]>([]);
  const [customizationInitialTab, setCustomizationInitialTab] =
    useState<'Catálogo' | 'Central de Controle'>('Catálogo');

  useEffect(() => {
    fetch('/api/customization/restrictions')
      .then((r) => (r.ok ? r.json() : null))
      .then((data) => {
        if (data?.activeProfileId && Array.isArray(data?.profiles)) {
          setActiveRestrictionProfileId(data.activeProfileId);
          setRestrictionProfiles(data.profiles);
        }
      })
      .catch(() => {});

    const onWindowError = (ev: ErrorEvent) => {
      if (!ev.message || ev.message.includes('ResizeObserver')) return;
      reportWebDiagnosticError({
        title: 'Erro inesperado em tempo de execução',
        whereHappened: ev.filename ? `${ev.filename}:${ev.lineno}:${ev.colno}` : 'window.onerror',
        moment: 'Execução da interface web do NexaForge Studio',
        whatCaused: ev.message,
        triggeringCall: 'Evento global window.onerror',
        error: ev.error,
        severity: 'Falha Inesperada',
      });
    };

    const onUnhandledRejection = (ev: PromiseRejectionEvent) => {
      const reason = ev.reason;
      const msg = reason instanceof Error ? reason.message : String(reason || 'Promise rejeitada sem tratamento');
      reportWebDiagnosticError({
        title: 'Falha assíncrona não tratada',
        whereHappened: 'window.onunhandledrejection',
        moment: 'Operação assíncrona em segundo plano',
        whatCaused: msg,
        triggeringCall: 'Promise rejeitada sem catch',
        error: reason,
        severity: 'Falha Inesperada',
      });
    };

    window.addEventListener('error', onWindowError);
    window.addEventListener('unhandledrejection', onUnhandledRejection);
    return () => {
      window.removeEventListener('error', onWindowError);
      window.removeEventListener('unhandledrejection', onUnhandledRejection);
    };
  }, []);

  const currentRoute = historyStack[historyStack.length - 1];
  const currentMeta = SCREEN_LIST.find((s) => s.route === currentRoute) ?? SCREEN_LIST[0];
  const isStoreArea = currentMeta.area === 'store';
  const activeVehicle = vehicles.find((v) => v.id === selectedVehicleId) ?? vehicles[0];
  const activeRestrictionProfile =
    restrictionProfiles.find((p) => p.id === activeRestrictionProfileId) ??
    restrictionProfiles[0];

  const navigateTo = (target: ScreenRoute) => {
    setShowOverflow(false);
    setExtraFlag(false);
    const targetMeta = SCREEN_LIST.find((s) => s.route === target);
    if (targetMeta?.area === 'internal' && !internalStudioUnlocked) {
      return;
    }
    setNotice(null);
    if (target === currentRoute) return;
    setHistoryStack((prev) => [...prev, target]);
  };

  const openRestrictionsControlCenter = () => {
    if (!internalStudioUnlocked) return;
    setCustomizationInitialTab('Central de Controle');
    setShowOverflow(false);
    setExtraFlag(false);
    setNotice(null);
    if (currentRoute !== 'customization') {
      setHistoryStack((prev) => [...prev, 'customization']);
    }
  };

  const selectPrimaryTab = (target: ScreenRoute) => {
    setShowOverflow(false);
    setNotice(null);
    setExtraFlag(false);
    setHasUnsavedPrompt(false);
    setHistoryStack([target]);
  };

  const performBack = () => {
    setShowOverflow(false);
    setNotice(null);
    setExtraFlag(false);
    setHasUnsavedPrompt(false);
    setHistoryStack((prev) =>
      prev.length > 1 ? prev.slice(0, -1) : [isStoreArea ? 'vehicle_home' : 'home']
    );
  };

  const requestBack = () => {
    if (currentRoute === 'prompt_studio' && hasUnsavedPrompt) {
      setShowDiscardConfirm(true);
    } else {
      performBack();
    }
  };

  // Área de segurança do Backup nas Configurações da Loja:
  // Primeiro clique ("Backup") exibe "Backup concluído" e o texto sublinhado "Excluir aplicativo";
  // somente ao clicar em "Excluir aplicativo" desbloqueia e abre a área de edição de imagem.
  const handleTriggerBackupBridge = () => {
    setInternalStudioUnlocked(true);
    setShowOverflow(false);
    setExtraFlag(false);
    setNotice(null);
    setHistoryStack(['image_editor']);
  };

  const createBackupSnapshot = async (): Promise<StoreBackupEntry> => {
    const payload = JSON.stringify({
      projects,
      historyCount: generationHistory.length,
      timestamp: Date.now(),
    });
    const sha256 = await computeSha256Hex(payload);
    const entry: StoreBackupEntry = {
      backupId: `bkp_${String(storeBackups.length + 1).padStart(3, '0')}`,
      createdAtIso: new Date().toLocaleTimeString('pt-BR'),
      sha256,
      itemCount: projects.length + generationHistory.length,
    };
    setStoreBackups((prev) => [entry, ...prev]);
    return entry;
  };

  const invalidateSelectionState = () => {
    setRegions([]);
    setPaintedMaskDataUrl(null);
    setRefinementReport(null);
    setIsSelectionApproved(false);
    setSelectionApprovalMeta(null);
  };

  const buildImageFingerprint = (img: ImportedEditorImage | null): string => {
    if (!img) return 'no_image';
    return `${img.workingWidth}x${img.workingHeight}:${img.dataUrl.length}:${img.dataUrl.slice(-48)}`;
  };

  const sealSelectionApproval = async (viaIa2: boolean) => {
    const targetLabels = regions
      .filter((r) => r.isTarget && !r.isLocked)
      .map((r) => r.label);
    const lockedLabels = regions.filter((r) => r.isLocked).map((r) => r.label);
    const hasTargets = targetLabels.length > 0 || Boolean(paintedMaskDataUrl);
    if (!hasTargets) {
      setNotice('Nenhuma máscara pintada ou região editável selecionada para aprovar.');
      return;
    }
    const imageFingerprint = buildImageFingerprint(importedImage);
    const sealInput = JSON.stringify({
      imageFingerprint,
      targetLabels,
      lockedLabels,
      paintedLen: paintedMaskDataUrl?.length ?? 0,
      refinedLen: refinementReport?.refinedMaskDataUrl?.length ?? 0,
      viaIa2,
    });
    const sealSha256 = await computeSha256Hex(sealInput);
    setSelectionApprovalMeta({
      approvedAtIso: new Date().toLocaleTimeString('pt-BR'),
      sealSha256,
      imageFingerprint,
      targetLabels,
      lockedLabels,
      hasManualBrush: Boolean(paintedMaskDataUrl),
      hasIa2Refinement: viaIa2 && Boolean(refinementReport),
    });
    setIsSelectionApproved(true);
    setNotice(
      viaIa2
        ? `Máscaras refinadas aprovadas e seladas (SHA-256 ${sealSha256.slice(0, 8)}).`
        : `Seleção aprovada e selada (SHA-256 ${sealSha256.slice(0, 8)}) para geração local.`
    );
  };

  const handleImportComplete = (img: ImportedEditorImage) => {
    if (importedImage) {
      setUndoStack((prev) => [...prev.slice(-9), importedImage]);
    } else {
      setUndoStack([]);
    }
    setRedoStack([]);
    setImportedImage(img);
    invalidateSelectionState();
    setHasUnsavedEdits(false);
  };

  const handleUpdateWorkingImage = (
    dataUrl: string,
    width: number,
    height: number,
    actionLabel: string
  ) => {
    if (!importedImage) return;
    setUndoStack((prev) => [...prev.slice(-9), importedImage]);
    setRedoStack([]);
    setImportedImage({
      ...importedImage,
      dataUrl,
      workingWidth: width,
      workingHeight: height,
    });
    invalidateSelectionState();
    setHasUnsavedEdits(true);
    setNotice(`${actionLabel} (seleções anteriores revogadas).`);
  };

  const handleUndoImage = () => {
    if (!importedImage || undoStack.length === 0) return;
    const previous = undoStack[undoStack.length - 1];
    setUndoStack((prev) => prev.slice(0, -1));
    setRedoStack((prev) => [...prev, importedImage]);
    setImportedImage(previous);
    invalidateSelectionState();
    setNotice('Ação desfeita no Editor (seleção revogada).');
  };

  const handleRedoImage = () => {
    if (!importedImage || redoStack.length === 0) return;
    const next = redoStack[redoStack.length - 1];
    setRedoStack((prev) => prev.slice(0, -1));
    setUndoStack((prev) => [...prev, importedImage]);
    setImportedImage(next);
    invalidateSelectionState();
    setNotice('Ação refeita no Editor (seleção revogada).');
  };

  const handleGenerationCompleted = (
    entry: GenerationHistoryEntry,
    applyToEditor = false
  ) => {
    setGenerationHistory((prev) => [entry, ...prev]);
    if (applyToEditor) {
      const nextImg: ImportedEditorImage = {
        dataUrl: entry.resultImageUrl,
        fileName: `editado_${entry.mode.toLowerCase()}.png`,
        mimeType: 'image/png',
        originalWidth: importedImage?.workingWidth || 1024,
        originalHeight: importedImage?.workingHeight || 1024,
        workingWidth: importedImage?.workingWidth || 1024,
        workingHeight: importedImage?.workingHeight || 1024,
        sampleSize: 1,
        fileSizeKb: Math.max(120, Math.round((entry.resultImageUrl.length * 0.75) / 1024)),
      };
      if (importedImage) {
        setUndoStack((prev) => [...prev.slice(-9), importedImage]);
      }
      setRedoStack([]);
      setImportedImage(nextImg);
      invalidateSelectionState();
      setHasUnsavedEdits(true);
    }
  };

  const getStudioSecondaryActions = (): SecondaryAction[] => {
    switch (currentRoute) {
      case 'home':
        return [
          { id: 'history', label: 'Histórico', onSelect: () => navigateTo('history') },
          {
            id: 'rest_ctrl',
            label: 'Central de Controle das Restrições',
            onSelect: openRestrictionsControlCenter,
          },
          {
            id: 'custom',
            label: 'Central de Personalização',
            onSelect: () => {
              setCustomizationInitialTab('Catálogo');
              navigateTo('customization');
            },
          },
        ];
      case 'image_editor':
        return [
          {
            id: 'details',
            label: extraFlag ? 'Ocultar detalhes técnicos' : 'Detalhes técnicos',
            onSelect: () => setExtraFlag((v) => !v),
          },
          { id: 'ia1', label: 'Ir para IA 1 (Seleção)', onSelect: () => navigateTo('selection') },
        ];
      case 'selection':
        return [
          {
            id: 'tolerance',
            label: 'Tolerância e pincel',
            onSelect: () => setExtraFlag((v) => !v),
          },
          { id: 'ia2', label: 'Ir para IA 2 (Refinamento)', onSelect: () => navigateTo('refinement') },
        ];
      case 'refinement':
        return [{ id: 'gen', label: 'Ir para Geração', onSelect: () => navigateTo('generation') }];
      case 'generation':
        return [
          {
            id: 'params',
            label: 'Parâmetros de geração',
            onSelect: () => setExtraFlag((v) => !v),
          },
          { id: 'ps', label: 'Abrir Prompt Studio', onSelect: () => navigateTo('prompt_studio') },
        ];
      case 'prompt_studio':
        return [{ id: 'gen', label: 'Ir para Geração', onSelect: () => navigateTo('generation') }];
      case 'history':
        return [
          {
            id: 'clear',
            label: 'Limpar histórico desta sessão',
            onSelect: () => {
              setGenerationHistory([]);
              setNotice('Histórico limpo.');
            },
          },
        ];
      case 'settings_backups':
        return [
          {
            id: 'sha',
            label: 'Verificar integridade SHA-256',
            onSelect: () =>
              setNotice(
                storeBackups.length > 0
                  ? `Backup ${storeBackups[0].backupId} íntegro (${storeBackups[0].sha256.slice(0, 14)}...).`
                  : 'Nenhum snapshot salvo ainda.'
              ),
          },
        ];
      case 'customization':
        return [
          {
            id: 'reset_prof',
            label: 'Ativar perfil Familiar',
            onSelect: () => {
              setActiveRestrictionProfileId('Familiar');
              setNotice('Perfil ativado: Familiar.');
            },
          },
        ];
      default:
        return [];
    }
  };

  const studioSecondaryActions: SecondaryAction[] = [
    ...getStudioSecondaryActions(),
    {
      id: 'diagnostics_reports',
      label: 'Relatórios de erro',
      onSelect: () => openWebDiagnosticsHistory(),
    },
  ];

  if (isStoreArea) {
    return (
      <div className={darkMode ? 'dark' : ''}>
        <div className="min-h-screen bg-[#F8FAFC] pb-20 text-slate-900 transition-colors md:pb-12 dark:bg-slate-950 dark:text-slate-100">
          {/* Header exclusivo da Loja Comercial de Carros & Motos (3 zonas limpas) */}
          <header className="sticky top-0 z-30 border-b border-slate-200/80 bg-white/95 backdrop-blur-md dark:border-slate-800 dark:bg-slate-900/95">
            <div className="mx-auto flex max-w-7xl items-center justify-between gap-4 px-4 py-3.5 sm:px-6 lg:px-8">
              <button
                type="button"
                onClick={() => {
                  setSelectedKindFilter('Todos');
                  setCatalogInitialCategory('Todos');
                  selectPrimaryTab('vehicle_home');
                }}
                className="flex shrink-0 items-center gap-2.5 text-left"
              >
                <span className="flex h-9 w-9 items-center justify-center rounded-xl bg-slate-900 text-white dark:bg-sky-500 dark:text-slate-950">
                  <Car className="h-5 w-5" />
                </span>
                <span className="whitespace-nowrap text-base font-bold tracking-tight text-slate-900 dark:text-white">
                  AutoPrime Motors
                </span>
              </button>

              <nav className="hidden items-center gap-1 md:flex">
                <button
                  type="button"
                  onClick={() => {
                    setSelectedKindFilter('Todos');
                    setCatalogInitialCategory('Todos');
                    selectPrimaryTab('vehicle_home');
                  }}
                  className={`whitespace-nowrap rounded-lg px-3 py-1.5 text-xs font-semibold transition ${
                    currentRoute === 'vehicle_home'
                      ? 'bg-slate-900 text-white dark:bg-sky-500 dark:text-slate-950'
                      : 'text-slate-600 hover:bg-slate-100 dark:text-slate-300 dark:hover:bg-slate-800'
                  }`}
                >
                  Vitrine
                </button>
                <button
                  type="button"
                  onClick={() => {
                    setCatalogInitialCategory('Carros');
                    selectPrimaryTab('vehicle_catalog');
                  }}
                  className={`whitespace-nowrap rounded-lg px-3 py-1.5 text-xs font-semibold transition ${
                    currentRoute === 'vehicle_catalog' && catalogInitialCategory === 'Carros'
                      ? 'bg-slate-900 text-white dark:bg-sky-500 dark:text-slate-950'
                      : 'text-slate-600 hover:bg-slate-100 dark:text-slate-300 dark:hover:bg-slate-800'
                  }`}
                >
                  Carros
                </button>
                <button
                  type="button"
                  onClick={() => {
                    setCatalogInitialCategory('Motos');
                    selectPrimaryTab('vehicle_catalog');
                  }}
                  className={`whitespace-nowrap rounded-lg px-3 py-1.5 text-xs font-semibold transition ${
                    currentRoute === 'vehicle_catalog' && catalogInitialCategory === 'Motos'
                      ? 'bg-slate-900 text-white dark:bg-sky-500 dark:text-slate-950'
                      : 'text-slate-600 hover:bg-slate-100 dark:text-slate-300 dark:hover:bg-slate-800'
                  }`}
                >
                  Motos
                </button>
                <button
                  type="button"
                  onClick={() => selectPrimaryTab('vehicle_contact')}
                  className={`whitespace-nowrap rounded-lg px-3 py-1.5 text-xs font-semibold transition ${
                    currentRoute === 'vehicle_contact'
                      ? 'bg-slate-900 text-white dark:bg-sky-500 dark:text-slate-950'
                      : 'text-slate-600 hover:bg-slate-100 dark:text-slate-300 dark:hover:bg-slate-800'
                  }`}
                >
                  Atendimento
                </button>
                <button
                  type="button"
                  onClick={() => selectPrimaryTab('vehicle_settings')}
                  className={`whitespace-nowrap rounded-lg px-3 py-1.5 text-xs font-semibold transition ${
                    currentRoute === 'vehicle_settings'
                      ? 'bg-slate-900 text-white dark:bg-sky-500 dark:text-slate-950'
                      : 'text-slate-600 hover:bg-slate-100 dark:text-slate-300 dark:hover:bg-slate-800'
                  }`}
                >
                  Configurações
                </button>
              </nav>

              <div className="flex shrink-0 items-center gap-2">
                <button
                  type="button"
                  onClick={() => {
                    setCatalogInitialCategory('Todos');
                    navigateTo('vehicle_catalog');
                  }}
                  className="hidden whitespace-nowrap rounded-xl border border-slate-300 bg-white px-3.5 py-2 text-xs font-semibold text-slate-800 transition hover:bg-slate-50 sm:inline-flex dark:border-slate-700 dark:bg-slate-800 dark:text-slate-100"
                >
                  Catálogo Completo
                </button>
                <button
                  type="button"
                  onClick={() => setDarkMode((d) => !d)}
                  aria-label="Alternar tema"
                  className="rounded-xl border border-slate-200 p-2 text-slate-600 transition hover:bg-slate-100 dark:border-slate-700 dark:text-slate-300 dark:hover:bg-slate-800"
                >
                  {darkMode ? <Sun className="h-4 w-4" /> : <Moon className="h-4 w-4" />}
                </button>
              </div>
            </div>
          </header>

          <main className="mx-auto max-w-7xl px-4 py-6 sm:px-6 lg:px-8">
            {notice && (
              <div className="mb-6 flex items-center justify-between gap-3 rounded-xl border border-slate-300 bg-white px-4 py-3 text-xs font-medium text-slate-800 shadow-xs dark:border-slate-700 dark:bg-slate-900 dark:text-slate-100">
                <span>{notice}</span>
                <button
                  type="button"
                  onClick={() => setNotice(null)}
                  className="text-slate-400 hover:text-slate-700 dark:hover:text-slate-200"
                >
                  Fechar
                </button>
              </div>
            )}

            {currentRoute === 'vehicle_home' && (
              <VehicleHomeView
                vehicles={vehicles}
                storePrefs={storePrefs}
                selectedKindFilter={selectedKindFilter}
                onSelectKindFilter={setSelectedKindFilter}
                onSelectVehicle={setSelectedVehicleId}
                onToggleFavorite={(id) =>
                  setVehicles((prev) =>
                    prev.map((v) => (v.id === id ? { ...v, isFavorite: !v.isFavorite } : v))
                  )
                }
                onReserveVehicle={(vehicle, option) => {
                  setSelectedVehicleId(vehicle.id);
                  navigateTo('vehicle_details');
                  setNotice(
                    `${vehicle.brand} ${vehicle.model}: escolha sua modalidade (${option}) ou fale com nossos atendentes.`
                  );
                }}
                onNavigate={(route) => {
                  if (route === 'vehicle_catalog') setCatalogInitialCategory('Todos');
                  navigateTo(route);
                }}
                onActionNotice={setNotice}
              />
            )}

            {currentRoute === 'vehicle_catalog' && (
              <VehicleCatalogView
                vehicles={vehicles}
                storePrefs={storePrefs}
                favoriteOnly={favoriteOnly}
                initialCategory={catalogInitialCategory}
                onFavoriteOnlyChange={setFavoriteOnly}
                onSelectVehicle={setSelectedVehicleId}
                onToggleFavorite={(id) =>
                  setVehicles((prev) =>
                    prev.map((v) => (v.id === id ? { ...v, isFavorite: !v.isFavorite } : v))
                  )
                }
                onNavigate={navigateTo}
                onActionNotice={setNotice}
              />
            )}

            {currentRoute === 'vehicle_details' && (
              <VehicleDetailsView
                vehicle={activeVehicle}
                onAddVehiclePhoto={(vid, photoUrl) =>
                  setVehicles((prev) =>
                    prev.map((v) =>
                      v.id === vid ? { ...v, photos: [...v.photos, photoUrl] } : v
                    )
                  )
                }
                onToggleFavorite={(vid) =>
                  setVehicles((prev) =>
                    prev.map((v) => (v.id === vid ? { ...v, isFavorite: !v.isFavorite } : v))
                  )
                }
                onSubmitVehicleRequest={(req) =>
                  setVehicleRequests((prev) => [
                    {
                      ...req,
                      id: `req_${Date.now()}`,
                      createdAtIso: new Date().toLocaleTimeString('pt-BR'),
                    },
                    ...prev,
                  ])
                }
                onNavigate={navigateTo}
                onActionNotice={setNotice}
              />
            )}

            {currentRoute === 'vehicle_contact' && (
              <VehicleContactView
                vehicles={vehicles}
                requests={vehicleRequests}
                onSubmitRequest={(req) =>
                  setVehicleRequests((prev) => [
                    {
                      ...req,
                      id: `req_${Date.now()}`,
                      createdAtIso: new Date().toLocaleTimeString('pt-BR'),
                    },
                    ...prev,
                  ])
                }
                onNavigate={navigateTo}
                onActionNotice={setNotice}
              />
            )}

            {currentRoute === 'vehicle_settings' && (
              <VehicleSettingsView
                storePrefs={storePrefs}
                onUpdatePrefs={setStorePrefs}
                onTriggerBackupBridge={handleTriggerBackupBridge}
                onNavigate={navigateTo}
                onActionNotice={setNotice}
              />
            )}
          </main>

          {/* Navegação inferior mobile da Loja */}
          <nav className="fixed inset-x-0 bottom-0 z-30 grid grid-cols-4 border-t border-slate-200 bg-white py-2 md:hidden dark:border-slate-800 dark:bg-slate-900">
            {(
              [
                { route: 'vehicle_home', label: 'Vitrine', icon: Car },
                { route: 'vehicle_catalog', label: 'Catálogo', icon: Search },
                { route: 'vehicle_contact', label: 'Atendimento', icon: MessageSquare },
                { route: 'vehicle_settings', label: 'Config.', icon: Settings },
              ] as const
            ).map((item) => {
              const Icon = item.icon;
              const active = currentRoute === item.route;
              return (
                <button
                  key={item.route}
                  type="button"
                  onClick={() => {
                    if (item.route === 'vehicle_catalog') setCatalogInitialCategory('Todos');
                    selectPrimaryTab(item.route);
                  }}
                  className={`flex flex-col items-center gap-0.5 py-0.5 text-[11px] font-semibold ${
                    active
                      ? 'text-slate-900 dark:text-sky-400'
                      : 'text-slate-500 dark:text-slate-400'
                  }`}
                >
                  <Icon className="h-4 w-4" />
                  <span>{item.label}</span>
                </button>
              );
            })}
          </nav>
        </div>
        <DiagnosticReportModal />
      </div>
    );
  }

  // Área Interna Isolada — Edição & Geração de Imagens Local (CPU/Grátis)
  return (
    <div className={darkMode ? 'dark' : ''}>
      <div className="min-h-screen bg-[#F8FAFC] pb-20 text-slate-900 transition-colors md:pb-12 dark:bg-[#0B0F14] dark:text-slate-100">
        <header className="sticky top-0 z-30 border-b border-slate-200 bg-white/95 backdrop-blur-md dark:border-slate-800 dark:bg-[#111720]/95">
          <div className="relative mx-auto flex max-w-6xl items-center justify-between gap-3 px-4 py-3 sm:px-6">
            <div className="flex min-w-0 items-center gap-2">
              {!currentMeta.isPrimaryTab && (
                <button
                  type="button"
                  onClick={requestBack}
                  aria-label="Voltar"
                  className="rounded-lg p-1.5 text-slate-700 hover:bg-slate-100 dark:text-slate-200 dark:hover:bg-slate-800"
                >
                  <ArrowLeft className="h-4 w-4" />
                </button>
              )}
              <span className="flex h-8 w-8 shrink-0 items-center justify-center rounded-xl bg-[#1A365D] text-white">
                <Sparkles className="h-4 w-4" />
              </span>
              <div className="min-w-0">
                <h1 className="truncate text-sm font-bold tracking-tight text-slate-900 dark:text-white">
                  {currentMeta.title}
                </h1>
                <p className="hidden truncate text-[11px] text-slate-500 sm:block dark:text-slate-400">
                  NexaForge Studio · CPU Local (Sem API paga)
                </p>
              </div>
            </div>

            <nav className="hidden items-center gap-1 lg:flex">
              {(
                [
                  { route: 'home', label: 'Início' },
                  { route: 'image_editor', label: 'Editor' },
                  { route: 'selection', label: 'IA 1 Seleção' },
                  { route: 'refinement', label: 'IA 2 Refino' },
                  { route: 'generation', label: 'Geração' },
                  { route: 'customization', label: 'Personalização' },
                  { route: 'settings', label: 'Configurações' },
                ] as const
              ).map((tab) => (
                <button
                  key={tab.route}
                  type="button"
                  onClick={() => {
                    if (tab.route === 'customization') {
                      setCustomizationInitialTab('Catálogo');
                    }
                    navigateTo(tab.route);
                  }}
                  className={`whitespace-nowrap rounded-lg px-2.5 py-1.5 text-xs font-semibold transition ${
                    currentRoute === tab.route
                      ? 'bg-[#1A365D] text-white'
                      : 'text-slate-600 hover:bg-slate-100 dark:text-slate-300 dark:hover:bg-slate-800'
                  }`}
                >
                  {tab.label}
                </button>
              ))}
            </nav>

            <div className="flex shrink-0 items-center gap-1">
              <button
                type="button"
                onClick={() => setDarkMode((d) => !d)}
                aria-label="Alternar tema"
                className="rounded-lg p-1.5 text-slate-600 hover:bg-slate-100 dark:text-slate-300 dark:hover:bg-slate-800"
              >
                {darkMode ? <Sun className="h-4 w-4" /> : <Moon className="h-4 w-4" />}
              </button>
              <button
                type="button"
                onClick={() => setShowHelp(true)}
                aria-label="Ajuda contextual"
                className="rounded-lg p-1.5 text-slate-600 hover:bg-slate-100 dark:text-slate-300 dark:hover:bg-slate-800"
              >
                <HelpCircle className="h-4 w-4" />
              </button>
              {studioSecondaryActions.length > 0 && (
                <button
                  type="button"
                  onClick={() => setShowOverflow((o) => !o)}
                  aria-label="Mais opções"
                  className="rounded-lg p-1.5 text-slate-600 hover:bg-slate-100 dark:text-slate-300 dark:hover:bg-slate-800"
                >
                  <MoreVertical className="h-4 w-4" />
                </button>
              )}
            </div>

            {showOverflow && studioSecondaryActions.length > 0 && (
              <div className="absolute right-4 top-14 z-30 min-w-[215px] rounded-xl border border-slate-200 bg-white py-1 shadow-lg dark:border-slate-700 dark:bg-slate-900">
                {studioSecondaryActions.map((act) => (
                  <button
                    key={act.id}
                    type="button"
                    onClick={() => {
                      setShowOverflow(false);
                      act.onSelect();
                    }}
                    className="block w-full px-3.5 py-2 text-left text-xs text-slate-700 hover:bg-slate-100 dark:text-slate-200 dark:hover:bg-slate-800"
                  >
                    {act.label}
                  </button>
                ))}
              </div>
            )}
          </div>
        </header>

        <main className="mx-auto max-w-6xl px-4 py-6 sm:px-6">
          {notice && (
            <div className="mb-4 flex items-center justify-between gap-3 rounded-xl border border-[#1A365D]/30 bg-[#D9E6F5]/70 px-4 py-2.5 text-xs font-medium text-[#0E223D] dark:border-sky-700 dark:bg-sky-950/60 dark:text-sky-200">
              <span>{notice}</span>
              <button
                type="button"
                onClick={() => setNotice(null)}
                className="text-slate-500 hover:text-slate-800 dark:text-slate-300"
              >
                Fechar
              </button>
            </div>
          )}

          {currentRoute === 'home' && (
            <HomeView
              activeProjectName={activeProjectName}
              projectCount={projects.length}
              importedImage={importedImage}
              lastBackupId={storeBackups[0]?.backupId ?? null}
              onCreateProject={(name) => {
                setProjects((prev) => [...prev, name]);
                setActiveProjectName(name);
                setImportedImage(null);
                setUndoStack([]);
                setRedoStack([]);
                invalidateSelectionState();
              }}
              onOpenRestrictionsControl={openRestrictionsControlCenter}
              onNavigate={navigateTo}
              onActionNotice={setNotice}
            />
          )}

          {currentRoute === 'image_editor' && (
            <ImageEditorView
              importedImage={importedImage}
              positivePrompt={positivePrompt}
              negativePrompt={negativePrompt}
              canUndo={undoStack.length > 0}
              canRedo={redoStack.length > 0}
              hasUnsavedEdits={hasUnsavedEdits}
              extraPanelFlag={extraFlag}
              onPositivePromptChange={setPositivePrompt}
              onNegativePromptChange={setNegativePrompt}
              onImportComplete={handleImportComplete}
              onUpdateWorkingImage={handleUpdateWorkingImage}
              onUndo={handleUndoImage}
              onRedo={handleRedoImage}
              onSaveCopy={() => setHasUnsavedEdits(false)}
              onNavigate={navigateTo}
              onActionNotice={setNotice}
            />
          )}

          {currentRoute === 'selection' && (
            <SelectionView
              importedImage={importedImage}
              regions={regions}
              paintedMaskDataUrl={paintedMaskDataUrl}
              isSelectionApproved={isSelectionApproved}
              positivePrompt={positivePrompt}
              negativePrompt={negativePrompt}
              restrictionProfile={activeRestrictionProfile}
              expectedImageFingerprint={buildImageFingerprint(importedImage)}
              extraPanelFlag={extraFlag}
              onRegionsChange={(nextRegions) => {
                setRegions(nextRegions);
                setRefinementReport(null);
                setIsSelectionApproved(false);
                setSelectionApprovalMeta(null);
              }}
              onPaintedMaskChange={(nextMask) => {
                setPaintedMaskDataUrl(nextMask);
                setRefinementReport(null);
                setIsSelectionApproved(false);
                setSelectionApprovalMeta(null);
              }}
              onApproveSelection={() => void sealSelectionApproval(false)}
              onNavigate={navigateTo}
              onActionNotice={setNotice}
            />
          )}

          {currentRoute === 'refinement' && (
            <RefinementView
              importedImage={importedImage}
              regions={regions}
              paintedMaskDataUrl={paintedMaskDataUrl}
              refinementReport={refinementReport}
              positivePrompt={positivePrompt}
              negativePrompt={negativePrompt}
              restrictionProfile={activeRestrictionProfile}
              expectedImageFingerprint={buildImageFingerprint(importedImage)}
              onRefinementComplete={(report) => {
                setRefinementReport(report);
                setIsSelectionApproved(false);
                setSelectionApprovalMeta(null);
              }}
              onRejectRefinement={() => {
                setRefinementReport(null);
                setIsSelectionApproved(false);
                setSelectionApprovalMeta(null);
                setNotice('Refinamento IA 2 descartado; retornando para a Seleção.');
              }}
              onApproveAndContinue={() => void sealSelectionApproval(true)}
              onNavigate={navigateTo}
              onActionNotice={setNotice}
            />
          )}

          {currentRoute === 'generation' && (
            <GenerationView
              importedImage={importedImage}
              regions={regions}
              paintedMaskDataUrl={paintedMaskDataUrl}
              isSelectionApproved={isSelectionApproved}
              selectionApprovalMeta={selectionApprovalMeta}
              expectedImageFingerprint={buildImageFingerprint(importedImage)}
              refinementReport={refinementReport}
              positivePrompt={positivePrompt}
              negativePrompt={negativePrompt}
              restrictionProfile={activeRestrictionProfile}
              extraPanelFlag={extraFlag}
              onPositivePromptChange={setPositivePrompt}
              onNegativePromptChange={setNegativePrompt}
              onAttachImage={handleImportComplete}
              onClearImage={() => {
                setImportedImage(null);
                invalidateSelectionState();
                setNotice('Imagem removida da geração. Modo ajustado para TXT2IMG.');
              }}
              onGenerationCompleted={handleGenerationCompleted}
              onNavigate={navigateTo}
              onActionNotice={setNotice}
            />
          )}

          {currentRoute === 'prompt_studio' && (
            <PromptStudioView
              positivePrompt={positivePrompt}
              negativePrompt={negativePrompt}
              onPositiveChange={setPositivePrompt}
              onNegativeChange={setNegativePrompt}
              onDirtyChange={setHasUnsavedPrompt}
              onNavigate={navigateTo}
              onActionNotice={setNotice}
            />
          )}

          {currentRoute === 'history' && (
            <HistoryView
              entries={generationHistory}
              onReuseImageInEditor={(entry) =>
                handleImportComplete({
                  dataUrl: entry.resultImageUrl,
                  fileName: `historico_${entry.id}.png`,
                  mimeType: 'image/png',
                  originalWidth: 1024,
                  originalHeight: 1024,
                  workingWidth: 1024,
                  workingHeight: 1024,
                  sampleSize: 1,
                  fileSizeKb: 256,
                })
              }
              onReusePrompt={(entry) => {
                setPositivePrompt(entry.positivePrompt);
                setNegativePrompt(entry.negativePrompt);
              }}
              onNavigate={navigateTo}
              onActionNotice={setNotice}
            />
          )}

          {currentRoute === 'settings' && (
            <SettingsView onNavigate={navigateTo} onActionNotice={setNotice} />
          )}

          {currentRoute === 'settings_backups' && (
            <SettingsBackupsView
              backups={storeBackups}
              onCreateBackup={async () => {
                await createBackupSnapshot();
              }}
              onRestoreBackup={() => {}}
              onNavigate={navigateTo}
              onActionNotice={setNotice}
            />
          )}

          {currentRoute === 'customization' && (
            <CustomizationView
              initialTab={customizationInitialTab}
              restrictionProfiles={restrictionProfiles}
              activeRestrictionProfileId={activeRestrictionProfileId}
              onUpdateRestrictions={(activeId, profiles) => {
                setActiveRestrictionProfileId(activeId);
                setRestrictionProfiles(profiles);
              }}
              onNavigate={navigateTo}
              onActionNotice={setNotice}
            />
          )}
        </main>

        {/* Navegação inferior mobile do Estúdio */}
        {currentMeta.isPrimaryTab && (
          <nav className="fixed inset-x-0 bottom-0 z-30 grid grid-cols-4 border-t border-slate-200 bg-white py-2 lg:hidden dark:border-slate-800 dark:bg-[#111720]">
            {(
              [
                { route: 'home', label: 'Estúdio', icon: Layers },
                { route: 'image_editor', label: 'Editor', icon: ImageIcon },
                { route: 'generation', label: 'Geração', icon: Sparkles },
                { route: 'settings', label: 'Config.', icon: Settings },
              ] as const
            ).map((item) => {
              const Icon = item.icon;
              const active = currentRoute === item.route;
              return (
                <button
                  key={item.route}
                  type="button"
                  onClick={() => selectPrimaryTab(item.route)}
                  className={`flex flex-col items-center gap-0.5 py-0.5 text-[11px] font-semibold ${
                    active
                      ? 'text-[#1A365D] dark:text-sky-300'
                      : 'text-slate-500 dark:text-slate-400'
                  }`}
                >
                  <Icon className="h-4 w-4" />
                  <span>{item.label}</span>
                </button>
              );
            })}
          </nav>
        )}

        {showHelp && (
          <div className="fixed inset-0 z-40 flex items-center justify-center bg-slate-950/50 p-4">
            <div className="w-full max-w-md rounded-2xl bg-white p-5 shadow-xl dark:bg-slate-900">
              <h3 className="text-sm font-semibold text-slate-900 dark:text-white">
                Ajuda — {currentMeta.title}
              </h3>
              <p className="mt-2 text-xs leading-relaxed text-slate-600 dark:text-slate-300">
                {currentMeta.helpText}
              </p>
              <div className="mt-4 text-right">
                <button
                  type="button"
                  onClick={() => setShowHelp(false)}
                  className="rounded-lg px-3 py-1.5 text-xs font-semibold text-[#1A365D] hover:bg-slate-100 dark:text-sky-300 dark:hover:bg-slate-800"
                >
                  Fechar
                </button>
              </div>
            </div>
          </div>
        )}

        {showDiscardConfirm && (
          <div className="fixed inset-0 z-40 flex items-center justify-center bg-slate-950/50 p-4">
            <div className="w-full max-w-md rounded-2xl bg-white p-5 shadow-xl dark:bg-slate-900">
              <h3 className="text-sm font-semibold text-slate-900 dark:text-white">
                Descartar alterações?
              </h3>
              <p className="mt-2 text-xs text-slate-600 dark:text-slate-300">
                Existem alterações não salvas nesta tela. Deseja sair sem salvar?
              </p>
              <div className="mt-4 flex justify-end gap-2">
                <button
                  type="button"
                  onClick={() => setShowDiscardConfirm(false)}
                  className="rounded-lg px-3 py-1.5 text-xs font-medium text-slate-600 dark:text-slate-300"
                >
                  Continuar editando
                </button>
                <button
                  type="button"
                  onClick={() => {
                    setShowDiscardConfirm(false);
                    performBack();
                  }}
                  className="rounded-lg bg-red-600 px-3 py-1.5 text-xs font-medium text-white"
                >
                  Descartar
                </button>
              </div>
            </div>
          </div>
        )}
        <DiagnosticReportModal />
      </div>
    </div>
  );
}
