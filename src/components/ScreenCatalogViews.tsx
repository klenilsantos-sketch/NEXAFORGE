import React, { useEffect, useRef, useState } from 'react';
import {
  AlertTriangle,
  ArrowRight,
  Brush,
  Check,
  CheckCircle2,
  ChevronDown,
  ChevronUp,
  Cpu,
  Download,
  Eraser,
  FolderOpen,
  History,
  Image as ImageIcon,
  Layers,
  Loader2,
  Lock,
  PlusSquare,
  Redo2,
  RefreshCw,
  RotateCw,
  Save,
  Scissors,
  Settings,
  Sliders,
  Sparkles,
  Trash2,
  Undo2,
  Unlock,
  Upload,
  Wand2,
} from 'lucide-react';
import {
  DetectedRegionBox,
  GenerationHistoryEntry,
  ImportedEditorImage,
  RefinementSummaryReport,
  RestrictionProfileConfig,
  ScreenRoute,
  SelectionApprovalMetadata,
} from './PhonePreviewTypes';
import {
  CropPresetWeb,
  cropDataUrlPreset,
  importImageFileToCanvas,
  rotateDataUrl90,
} from './imageProcessingWeb';
import {
  ConcreteAiEngineId,
  downloadInferenceEngineWeights,
  evaluateMaskStageExclusive,
  fetchLocalInferenceStatus,
  InferenceEngineId,
  LocalInferenceStatus,
  REGISTERED_AI_ENGINES,
  runLocalAiImageGeneration,
  runLocalIa1Segmentation,
  runLocalIa2MaskRefinement,
  runSecondaryAiPass,
} from '../engine/localImagePipeline';
import { reportWebDiagnosticError, reportWebExecutionMismatch } from '../engine/diagnosticsBus';

interface CommonViewProps {
  onNavigate: (route: ScreenRoute) => void;
  onActionNotice: (msg: string | null) => void;
}

export const StatusStrip: React.FC<{
  state?: 'Aguardando' | 'Processando' | 'Concluído' | 'Erro';
  detail: string;
}> = ({ state = 'Aguardando', detail }) => (
  <div className="flex items-center justify-between rounded-lg bg-slate-100 px-3 py-2 text-xs text-slate-600 dark:bg-slate-800/80 dark:text-slate-300">
    <span className="font-medium">Estado: {state}</span>
    <span className="truncate pl-2 font-medium text-[#1A365D] dark:text-sky-300">{detail}</span>
  </div>
);

interface HomeViewProps extends CommonViewProps {
  activeProjectName: string | null;
  projectCount: number;
  importedImage: ImportedEditorImage | null;
  lastBackupId?: string | null;
  onCreateProject: (name: string) => void;
  onOpenRestrictionsControl?: () => void;
}

export const HomeView: React.FC<HomeViewProps> = ({
  activeProjectName,
  projectCount,
  importedImage,
  lastBackupId,
  onCreateProject,
  onOpenRestrictionsControl,
  onNavigate,
  onActionNotice,
}) => {
  const [newName, setNewName] = useState('');
  const [showNewForm, setShowNewForm] = useState(false);

  return (
    <div className="space-y-3">
      <StatusStrip
        state="Concluído"
        detail={activeProjectName ? `Projeto: ${activeProjectName} (Offline/Grátis)` : 'Estúdio Local Prontinho'}
      />

      {lastBackupId && (
        <div className="rounded-xl border border-emerald-200 bg-emerald-50/70 px-3 py-2 text-[11px] text-emerald-900 dark:border-emerald-800/60 dark:bg-emerald-950/40 dark:text-emerald-200">
          Backup verificado (<span className="font-mono">{lastBackupId}</span>). Todos os motores locais gratuitos estão ativos sem depender de API externa.
        </div>
      )}

      <div className="rounded-xl border border-slate-200 bg-white p-3.5 dark:border-slate-800 dark:bg-slate-900">
        <div className="flex items-center justify-between">
          <div>
            <p className="text-sm font-semibold text-slate-900 dark:text-slate-100">
              {activeProjectName || 'Projeto ativo'}
            </p>
            <p className="mt-0.5 text-xs text-slate-500 dark:text-slate-400">
              {importedImage
                ? `Imagem carregada: ${importedImage.fileName} (${importedImage.workingWidth}×${importedImage.workingHeight} px)`
                : `${projectCount} projeto(s) salvo(s) • Importe uma imagem no Editor para iniciar`}
            </p>
          </div>
          {importedImage && (
            <img
              src={importedImage.dataUrl}
              alt="Miniatura ativa"
              className="h-11 w-11 rounded-lg border border-slate-200 object-cover dark:border-slate-700"
            />
          )}
        </div>

        <div className="mt-3 grid grid-cols-2 gap-2">
          <button
            type="button"
            onClick={() => setShowNewForm((s) => !s)}
            className="flex items-center justify-center gap-1.5 rounded-xl bg-[#1A365D] px-3 py-2 text-xs font-medium text-white transition hover:bg-[#142a49]"
          >
            <PlusSquare className="h-3.5 w-3.5" />
            Novo projeto
          </button>
          <button
            type="button"
            onClick={() => onNavigate('image_editor')}
            className="flex items-center justify-center gap-1.5 rounded-xl bg-slate-200/80 px-3 py-2 text-xs font-medium text-slate-800 dark:bg-slate-800 dark:text-slate-100"
          >
            <FolderOpen className="h-3.5 w-3.5" />
            Abrir Editor
          </button>
        </div>

        {showNewForm && (
          <div className="mt-2.5 flex gap-1.5">
            <input
              type="text"
              value={newName}
              onChange={(e) => setNewName(e.target.value)}
              placeholder="Nome do novo projeto"
              className="flex-1 rounded-lg border border-slate-300 bg-white px-2.5 py-1.5 text-xs text-slate-900 dark:border-slate-700 dark:bg-slate-950 dark:text-slate-100"
            />
            <button
              type="button"
              onClick={() => {
                onCreateProject(newName.trim() || `Projeto ${projectCount + 1}`);
                setNewName('');
                setShowNewForm(false);
                onActionNotice('Novo projeto criado. Importe uma imagem da galeria.');
                onNavigate('image_editor');
              }}
              className="rounded-lg bg-[#1A365D] px-3 py-1.5 text-xs font-medium text-white"
            >
              Criar
            </button>
          </div>
        )}
      </div>

      <div className="space-y-2 rounded-xl border border-slate-200 bg-white p-3 dark:border-slate-800 dark:bg-slate-900">
        <p className="text-xs font-semibold text-slate-900 dark:text-slate-100">
          Sequência de Criação Local (Sem API)
        </p>

        <ToolRowButton
          icon={<ImageIcon className="h-4 w-4" />}
          label="1. Editor de imagem (Importar + Prompt Positivo/Negativo)"
          onClick={() => onNavigate('image_editor')}
        />
        <ToolRowButton
          icon={<Brush className="h-4 w-4" />}
          label="2. IA 1 — Análise e criação de máscaras"
          onClick={() => onNavigate('selection')}
        />
        <ToolRowButton
          icon={<Wand2 className="h-4 w-4" />}
          label="3. IA 2 — Refinamento de máscaras (sem gerar)"
          onClick={() => onNavigate('refinement')}
        />
        <ToolRowButton
          icon={<Sparkles className="h-4 w-4" />}
          label="4. Geração de Imagem (1ª IA + passar para 2ª IA)"
          onClick={() => onNavigate('generation')}
        />
        <ToolRowButton
          icon={<Sliders className="h-4 w-4" />}
          label="Prompt Studio e pesos"
          onClick={() => onNavigate('prompt_studio')}
        />
      </div>

      <div className="space-y-2 rounded-xl border border-slate-200 bg-white p-3 dark:border-slate-800 dark:bg-slate-900">
        <p className="text-xs font-semibold text-slate-900 dark:text-slate-100">
          Personalização, Restrições e Sistema
        </p>

        <ToolRowButton
          icon={<Layers className="h-4 w-4" />}
          label="Central de Personalização (Catálogo e Códigos)"
          onClick={() => onNavigate('customization')}
        />
        {onOpenRestrictionsControl && (
          <ToolRowButton
            icon={<Lock className="h-4 w-4" />}
            label="Central de Controle das Restrições (Módulos 1 e 2)"
            onClick={onOpenRestrictionsControl}
          />
        )}
        <ToolRowButton
          icon={<History className="h-4 w-4" />}
          label="Histórico de gerações"
          onClick={() => onNavigate('history')}
        />
        <ToolRowButton
          icon={<Save className="h-4 w-4" />}
          label="Backups e restauração"
          onClick={() => onNavigate('settings_backups')}
        />
        <ToolRowButton
          icon={<Settings className="h-4 w-4" />}
          label="Configurações técnicas e motores"
          onClick={() => onNavigate('settings')}
        />
      </div>
    </div>
  );
};

const ToolRowButton: React.FC<{
  icon: React.ReactNode;
  label: string;
  onClick: () => void;
}> = ({ icon, label, onClick }) => (
  <button
    type="button"
    onClick={onClick}
    className="flex w-full items-center gap-2.5 rounded-xl bg-slate-100/90 px-3 py-2 text-left text-xs font-medium text-slate-800 transition hover:bg-slate-200/80 dark:bg-slate-800 dark:text-slate-100 dark:hover:bg-slate-700"
  >
    <span className="text-[#1A365D] dark:text-sky-300">{icon}</span>
    <span>{label}</span>
  </button>
);

interface ImageEditorViewProps extends CommonViewProps {
  importedImage: ImportedEditorImage | null;
  positivePrompt: string;
  negativePrompt: string;
  canUndo: boolean;
  canRedo: boolean;
  hasUnsavedEdits: boolean;
  extraPanelFlag?: boolean;
  onPositivePromptChange: (val: string) => void;
  onNegativePromptChange: (val: string) => void;
  onImportComplete: (img: ImportedEditorImage) => void;
  onUpdateWorkingImage: (dataUrl: string, width: number, height: number, actionLabel: string) => void;
  onUndo: () => void;
  onRedo: () => void;
  onSaveCopy: () => void;
}

export const ImageEditorView: React.FC<ImageEditorViewProps> = ({
  importedImage,
  positivePrompt,
  negativePrompt,
  canUndo,
  canRedo,
  hasUnsavedEdits,
  extraPanelFlag,
  onPositivePromptChange,
  onNegativePromptChange,
  onImportComplete,
  onUpdateWorkingImage,
  onUndo,
  onRedo,
  onSaveCopy,
  onNavigate,
  onActionNotice,
}) => {
  const fileInputRef = useRef<HTMLInputElement | null>(null);
  const [isImporting, setIsImporting] = useState(false);
  const [isDragging, setIsDragging] = useState(false);
  const [showCropBar, setShowCropBar] = useState(false);
  const [zoom, setZoom] = useState(1);

  const handleSelectedFile = async (file: File | null | undefined) => {
    if (!file) return;
    setIsImporting(true);
    onActionNotice(null);
    try {
      const decoded = await importImageFileToCanvas(file, 1600);
      setZoom(1);
      onImportComplete(decoded);
      onActionNotice(
        `Imagem "${decoded.fileName}" importada (${decoded.workingWidth}×${decoded.workingHeight} px). Agora informe o Prompt Positivo e Negativo abaixo para gerar.`
      );
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Erro ao importar imagem selecionada.';
      reportWebDiagnosticError({
        title: 'Falha ao importar imagem no Editor',
        whereHappened: 'ScreenCatalogViews.tsx -> ImageEditorView.handleSelectedFile',
        moment: `Importação de arquivo (${file.name})`,
        whatCaused: msg,
        triggeringCall: `importImageFileToCanvas(${file.name}, 1600)`,
        error: err,
      });
      onActionNotice(msg);
    } finally {
      setIsImporting(false);
    }
  };

  const triggerFilePicker = () => {
    fileInputRef.current?.click();
  };

  const handleRotate = async () => {
    if (!importedImage) {
      onActionNotice('Importe uma imagem primeiro.');
      return;
    }
    setIsImporting(true);
    try {
      const rotated = await rotateDataUrl90(importedImage.dataUrl);
      onUpdateWorkingImage(rotated.dataUrl, rotated.width, rotated.height, 'Rotação 90° aplicada.');
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Erro ao girar imagem.';
      reportWebDiagnosticError({
        title: 'Erro ao girar imagem',
        whereHappened: 'ScreenCatalogViews.tsx -> ImageEditorView.handleRotate',
        moment: 'Rotação 90° no canvas do Editor',
        whatCaused: msg,
        triggeringCall: 'rotateDataUrl90(importedImage.dataUrl)',
        error: err,
      });
      onActionNotice(msg);
    } finally {
      setIsImporting(false);
    }
  };

  const handleCrop = async (preset: CropPresetWeb) => {
    if (!importedImage) {
      onActionNotice('Importe uma imagem primeiro.');
      return;
    }
    setIsImporting(true);
    try {
      const cropped = await cropDataUrlPreset(importedImage.dataUrl, preset);
      onUpdateWorkingImage(cropped.dataUrl, cropped.width, cropped.height, `Recorte ${preset} aplicado.`);
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Erro ao recortar imagem.';
      reportWebDiagnosticError({
        title: 'Erro ao recortar imagem',
        whereHappened: 'ScreenCatalogViews.tsx -> ImageEditorView.handleCrop',
        moment: `Aplicação do recorte ${preset} no Editor`,
        whatCaused: msg,
        triggeringCall: `cropDataUrlPreset(..., "${preset}")`,
        error: err,
      });
      onActionNotice(msg);
    } finally {
      setIsImporting(false);
    }
  };

  const handleDownloadExport = () => {
    if (!importedImage) return;
    const link = document.createElement('a');
    link.href = importedImage.dataUrl;
    link.download = `nexaforge_${importedImage.fileName.replace(/\.[^.]+$/, '')}.png`;
    document.body.appendChild(link);
    link.click();
    document.body.removeChild(link);
    onActionNotice('Imagem exportada como arquivo PNG.');
  };

  return (
    <div className="space-y-3">
      <input
        ref={fileInputRef}
        type="file"
        accept="image/jpeg,image/png,image/webp,image/heic,image/heif,image/*"
        className="hidden"
        onChange={(e) => {
          const picked = e.target.files?.[0];
          e.target.value = '';
          void handleSelectedFile(picked);
        }}
      />

      <StatusStrip
        state={isImporting ? 'Processando' : importedImage ? 'Concluído' : 'Aguardando'}
        detail={
          importedImage
            ? `${importedImage.workingWidth}×${importedImage.workingHeight} px${hasUnsavedEdits ? ' • não salvo' : ''}`
            : 'Nenhuma foto importada'
        }
      />

      <div
        onClick={() => {
          if (!importedImage) triggerFilePicker();
        }}
        onDragOver={(e) => {
          e.preventDefault();
          setIsDragging(true);
        }}
        onDragLeave={() => setIsDragging(false)}
        onDrop={(e) => {
          e.preventDefault();
          setIsDragging(false);
          const dropped = e.dataTransfer.files?.[0];
          void handleSelectedFile(dropped);
        }}
        className={`relative flex min-h-[210px] flex-col items-center justify-center overflow-hidden rounded-xl border p-2 text-center transition ${
          isDragging
            ? 'border-[#1A365D] bg-[#1A365D]/10'
            : importedImage
              ? 'border-slate-300 bg-slate-900 dark:border-slate-700'
              : 'cursor-pointer border-dashed border-slate-300 bg-slate-100/80 hover:border-[#1A365D] dark:border-slate-700 dark:bg-slate-800/50'
        }`}
      >
        {isImporting ? (
          <div className="flex flex-col items-center gap-2 text-xs text-slate-600 dark:text-slate-300">
            <Loader2 className="h-6 w-6 animate-spin text-[#1A365D] dark:text-sky-300" />
            <span>Decodificando imagem da galeria/armazenamento...</span>
          </div>
        ) : importedImage ? (
          <img
            src={importedImage.dataUrl}
            alt={importedImage.fileName}
            style={{ transform: `scale(${zoom})` }}
            className="max-h-[230px] w-full object-contain transition-transform duration-150"
          />
        ) : (
          <div className="p-4">
            <Upload className="mx-auto mb-2 h-8 w-8 text-[#1A365D] dark:text-sky-300" />
            <p className="text-sm font-semibold text-slate-800 dark:text-slate-100">
              Toque aqui ou em Importar para escolher uma imagem
            </p>
            <p className="mt-1 text-xs text-slate-500 dark:text-slate-400">
              Galeria ou armazenamento do dispositivo (JPEG, PNG, WEBP, HEIF) • Arraste e solte suportado
            </p>
          </div>
        )}
      </div>

      <div className="grid grid-cols-4 gap-2">
        <button
          type="button"
          disabled={isImporting}
          onClick={triggerFilePicker}
          className="col-span-2 flex items-center justify-center gap-1.5 rounded-xl bg-[#1A365D] px-3 py-2 text-xs font-medium text-white transition hover:bg-[#142a49] disabled:opacity-50"
        >
          <Upload className="h-3.5 w-3.5" />
          {importedImage ? 'Trocar imagem' : 'Importar imagem'}
        </button>
        <button
          type="button"
          disabled={!canUndo || isImporting}
          onClick={onUndo}
          className="flex items-center justify-center rounded-xl border border-slate-300 py-2 text-slate-700 disabled:opacity-40 dark:border-slate-700 dark:text-slate-200"
          title="Desfazer"
        >
          <Undo2 className="h-4 w-4" />
        </button>
        <button
          type="button"
          disabled={!canRedo || isImporting}
          onClick={onRedo}
          className="flex items-center justify-center rounded-xl border border-slate-300 py-2 text-slate-700 disabled:opacity-40 dark:border-slate-700 dark:text-slate-200"
          title="Refazer"
        >
          <Redo2 className="h-4 w-4" />
        </button>
      </div>

      {importedImage && (
        <>
          <div className="flex items-center justify-between gap-2 rounded-xl border border-slate-200 bg-white px-3 py-1.5 text-[11px] dark:border-slate-800 dark:bg-slate-900">
            <span className="text-slate-600 dark:text-slate-300">Zoom: {zoom.toFixed(1)}x</span>
            <input
              type="range"
              min={1}
              max={3}
              step={0.1}
              value={zoom}
              onChange={(e) => setZoom(Number(e.target.value))}
              className="w-32 accent-[#1A365D]"
            />
            <button
              type="button"
              onClick={() => setZoom(1)}
              className="font-medium text-[#1A365D] dark:text-sky-300"
            >
              1:1
            </button>
          </div>

          <div className="grid grid-cols-3 gap-2">
            <button
              type="button"
              disabled={isImporting}
              onClick={() => setShowCropBar((s) => !s)}
              className="flex items-center justify-center gap-1 rounded-xl border border-slate-300 py-1.5 text-[11px] font-medium text-slate-700 dark:border-slate-700 dark:text-slate-200"
            >
              <Scissors className="h-3.5 w-3.5" />
              Recortar
            </button>
            <button
              type="button"
              disabled={isImporting}
              onClick={() => void handleRotate()}
              className="flex items-center justify-center gap-1 rounded-xl border border-slate-300 py-1.5 text-[11px] font-medium text-slate-700 dark:border-slate-700 dark:text-slate-200"
            >
              <RotateCw className="h-3.5 w-3.5" />
              Girar 90°
            </button>
            <button
              type="button"
              disabled={isImporting}
              onClick={() => {
                onSaveCopy();
                handleDownloadExport();
              }}
              className="flex items-center justify-center gap-1 rounded-xl border border-slate-300 py-1.5 text-[11px] font-medium text-slate-700 dark:border-slate-700 dark:text-slate-200"
            >
              <Save className="h-3.5 w-3.5" />
              Salvar PNG
            </button>
          </div>

          {showCropBar && (
            <div className="rounded-xl border border-slate-200 bg-white p-2.5 dark:border-slate-800 dark:bg-slate-900">
              <div className="grid grid-cols-4 gap-1.5">
                {(['1:1', '4:5', '16:9', 'Central 80%'] as CropPresetWeb[]).map((preset) => (
                  <button
                    key={preset}
                    type="button"
                    disabled={isImporting}
                    onClick={() => void handleCrop(preset)}
                    className="rounded-lg border border-slate-300 py-1 text-[11px] font-medium text-slate-700 hover:bg-slate-100 dark:border-slate-700 dark:text-slate-200"
                  >
                    {preset}
                  </button>
                ))}
              </div>
            </div>
          )}

          {/* Após a importação concluída, aparecem os campos de Prompt Positivo e Negativo */}
          <div className="space-y-2 rounded-xl border border-[#1A365D]/30 bg-white p-3 dark:border-sky-800/70 dark:bg-slate-900">
            <div className="flex items-center justify-between">
              <p className="text-xs font-bold text-[#1A365D] dark:text-sky-300">
                Passo seguinte — Prompts para a geração da imagem
              </p>
              <button
                type="button"
                onClick={() => onNavigate('prompt_studio')}
                className="text-[11px] font-medium text-[#1A365D] underline dark:text-sky-300"
              >
                Ajustar pesos
              </button>
            </div>

            <div>
              <label className="mb-1 block text-[11px] font-semibold text-slate-700 dark:text-slate-300">
                Prompt positivo
              </label>
              <textarea
                rows={2}
                value={positivePrompt}
                onChange={(e) => onPositivePromptChange(e.target.value)}
                placeholder="Ex.: iluminação de estúdio, (detalhes nítidos:1.3), cores vibrantes, contraste cinematográfico"
                className="w-full rounded-lg border border-slate-300 bg-white p-2 text-xs text-slate-900 focus:border-[#1A365D] focus:outline-none dark:border-slate-700 dark:bg-slate-950 dark:text-slate-100"
              />
            </div>

            <div>
              <label className="mb-1 block text-[11px] font-semibold text-slate-700 dark:text-slate-300">
                Prompt negativo
              </label>
              <input
                type="text"
                value={negativePrompt}
                onChange={(e) => onNegativePromptChange(e.target.value)}
                placeholder="Ex.: borrado, baixa resolução, distorção, ruído"
                className="w-full rounded-lg border border-slate-300 bg-white px-2.5 py-1.5 text-xs text-slate-900 focus:border-[#1A365D] focus:outline-none dark:border-slate-700 dark:bg-slate-950 dark:text-slate-100"
              />
            </div>

            <div className="grid grid-cols-1 gap-2 pt-1">
              <button
                type="button"
                onClick={() => onNavigate('generation')}
                className="flex w-full items-center justify-center gap-2 rounded-xl bg-[#1A365D] px-4 py-2.5 text-xs font-semibold text-white"
              >
                <Sparkles className="h-4 w-4" />
                Gerar imagem agora com IA Local (Grátis)
              </button>
              <button
                type="button"
                onClick={() => onNavigate('selection')}
                className="flex w-full items-center justify-center gap-2 rounded-xl bg-slate-200/90 px-4 py-2 text-xs font-semibold text-slate-800 dark:bg-slate-800 dark:text-slate-100"
              >
                <Wand2 className="h-3.5 w-3.5" />
                Ou selecionar regiões antes (IA 1 → IA 2 → Gerar)
              </button>
            </div>
          </div>
        </>
      )}

      {extraPanelFlag && importedImage && (
        <div className="rounded-xl border border-slate-200 bg-white p-3 text-xs text-slate-600 dark:border-slate-800 dark:bg-slate-900 dark:text-slate-300">
          <p className="font-semibold text-slate-900 dark:text-slate-100">Detalhes técnicos</p>
          <p className="mt-1">
            Arquivo: {importedImage.fileName} • Tipo: {importedImage.mimeType} • Original:{' '}
            {importedImage.originalWidth}×{importedImage.originalHeight} px • Trabalho:{' '}
            {importedImage.workingWidth}×{importedImage.workingHeight} px ({importedImage.sampleSize}x)
          </p>
        </div>
      )}
    </div>
  );
};

interface SelectionViewProps extends CommonViewProps {
  importedImage: ImportedEditorImage | null;
  regions: DetectedRegionBox[];
  paintedMaskDataUrl: string | null;
  isSelectionApproved: boolean;
  positivePrompt?: string;
  negativePrompt?: string;
  restrictionProfile?: RestrictionProfileConfig;
  expectedImageFingerprint?: string;
  extraPanelFlag?: boolean;
  onRegionsChange: (regions: DetectedRegionBox[]) => void;
  onPaintedMaskChange: (maskDataUrl: string | null) => void;
  onApproveSelection: () => void;
}

export const SelectionView: React.FC<SelectionViewProps> = ({
  importedImage,
  regions,
  paintedMaskDataUrl,
  isSelectionApproved,
  positivePrompt = '',
  negativePrompt = '',
  restrictionProfile,
  expectedImageFingerprint,
  extraPanelFlag,
  onRegionsChange,
  onPaintedMaskChange,
  onApproveSelection,
  onNavigate,
  onActionNotice,
}) => {
  const [selectedId, setSelectedId] = useState<string | null>(regions[0]?.regionId ?? null);
  const [focusHint, setFocusHint] = useState('');
  const [isAnalyzing, setIsAnalyzing] = useState(false);
  const [ia1StatusBanner, setIa1StatusBanner] = useState<{
    isNeural: boolean;
    engineUsed: string;
    missingFiles?: string[];
  } | null>(null);
  const [showApprovalConfirm, setShowApprovalConfirm] = useState(false);
  const [tool, setTool] = useState<'Editar (+)' | 'Borracha' | 'Bloquear'>('Editar (+)');
  const [brushSize, setBrushSize] = useState(28);
  const [showOverlays, setShowOverlays] = useState(true);
  const [cpuMaskPreviewUrl, setCpuMaskPreviewUrl] = useState<string | null>(null);
  const [strokeUndoStack, setStrokeUndoStack] = useState<Array<string | null>>([]);
  const brushCanvasRef = useRef<HTMLCanvasElement | null>(null);
  const isDrawingRef = useRef(false);
  const lastPtRef = useRef<{ x: number; y: number } | null>(null);

  const maskCanvasW = importedImage
    ? Math.max(128, Math.min(512, importedImage.workingWidth))
    : 320;
  const maskCanvasH = importedImage
    ? Math.max(
        128,
        Math.round(
          (importedImage.workingHeight / Math.max(1, importedImage.workingWidth)) * maskCanvasW
        )
      )
    : 320;

  useEffect(() => {
    const canvas = brushCanvasRef.current;
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;
    ctx.clearRect(0, 0, canvas.width, canvas.height);
    if (!paintedMaskDataUrl) return;
    const img = new Image();
    img.onload = () => {
      ctx.clearRect(0, 0, canvas.width, canvas.height);
      ctx.drawImage(img, 0, 0, canvas.width, canvas.height);
    };
    img.src = paintedMaskDataUrl;
  }, [paintedMaskDataUrl, maskCanvasW, maskCanvasH]);

  const drawBrushSegment = (x0: number, y0: number, x1: number, y1: number) => {
    const canvas = brushCanvasRef.current;
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;
    ctx.save();
    ctx.lineCap = 'round';
    ctx.lineJoin = 'round';
    ctx.lineWidth = brushSize;
    if (tool === 'Editar (+)') {
      ctx.globalCompositeOperation = 'source-over';
      ctx.strokeStyle = 'rgba(255, 255, 255, 0.92)';
      ctx.fillStyle = 'rgba(255, 255, 255, 0.92)';
    } else {
      ctx.globalCompositeOperation = 'destination-out';
      ctx.strokeStyle = 'rgba(0, 0, 0, 1)';
      ctx.fillStyle = 'rgba(0, 0, 0, 1)';
    }
    ctx.beginPath();
    ctx.moveTo(x0, y0);
    ctx.lineTo(x1, y1);
    ctx.stroke();
    ctx.beginPath();
    ctx.arc(x1, y1, brushSize * 0.5, 0, Math.PI * 2);
    ctx.fill();
    ctx.restore();
  };

  const toCanvasCoords = (e: React.PointerEvent<HTMLCanvasElement>) => {
    const canvas = brushCanvasRef.current;
    if (!canvas) return { x: 0, y: 0 };
    const rect = canvas.getBoundingClientRect();
    const x = ((e.clientX - rect.left) / Math.max(1, rect.width)) * canvas.width;
    const y = ((e.clientY - rect.top) / Math.max(1, rect.height)) * canvas.height;
    return { x, y };
  };

  const handlePointerDown = (e: React.PointerEvent<HTMLCanvasElement>) => {
    if (!importedImage) return;
    e.currentTarget.setPointerCapture(e.pointerId);
    setStrokeUndoStack((prev) => [...prev.slice(-11), paintedMaskDataUrl]);
    const pt = toCanvasCoords(e);
    isDrawingRef.current = true;
    lastPtRef.current = pt;
    drawBrushSegment(pt.x, pt.y, pt.x, pt.y);
  };

  const handlePointerMove = (e: React.PointerEvent<HTMLCanvasElement>) => {
    if (!isDrawingRef.current || !lastPtRef.current) return;
    const pt = toCanvasCoords(e);
    drawBrushSegment(lastPtRef.current.x, lastPtRef.current.y, pt.x, pt.y);
    lastPtRef.current = pt;
  };

  const commitBrushStroke = () => {
    if (!isDrawingRef.current) return;
    isDrawingRef.current = false;
    lastPtRef.current = null;
    const canvas = brushCanvasRef.current;
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;
    const data = ctx.getImageData(0, 0, canvas.width, canvas.height).data;
    let hasPaintedPx = false;
    for (let i = 3; i < data.length; i += 4) {
      if (data[i] > 20) {
        hasPaintedPx = true;
        break;
      }
    }
    onPaintedMaskChange(hasPaintedPx ? canvas.toDataURL('image/png') : null);
  };

  const runIa1Local = async () => {
    if (!importedImage) {
      onActionNotice('Importe uma imagem no Editor antes de executar a IA 1.');
      return;
    }
    setIsAnalyzing(true);
    onActionNotice(null);
    try {
      const res = await runLocalIa1Segmentation(importedImage.dataUrl, focusHint, {
        positivePrompt,
        negativePrompt,
        restrictionProfile: restrictionProfile ?? null,
      });
      if (res.regions.length === 0) {
        reportWebExecutionMismatch({
          title: 'IA 1 não retornou regiões segmentadas',
          whereHappened: 'ScreenCatalogViews.tsx -> SelectionView.runIa1Local',
          moment: 'Análise de segmentação IA 1 na CPU',
          expectedOutcome: 'Lista com pelo menos 1 região detectada',
          actualOutcome: '0 regiões retornadas pela IA 1',
          triggeringCall: `runLocalIa1Segmentation(focusHint="${focusHint}")`,
        });
      }
      onRegionsChange(res.regions);
      setSelectedId(res.regions[0]?.regionId ?? null);
      setCpuMaskPreviewUrl(res.overlayDataUrl);
      setIa1StatusBanner({
        isNeural: res.isNeuralModelActive,
        engineUsed: res.engineUsed,
        missingFiles: res.missingFiles,
      });
      onActionNotice(res.summary);
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Erro ao executar IA 1 local.';
      reportWebDiagnosticError({
        title: 'Falha na análise IA 1',
        whereHappened: 'ScreenCatalogViews.tsx -> SelectionView.runIa1Local',
        moment: 'Segmentação local de regiões na tela de Seleção',
        whatCaused: msg,
        triggeringCall: `runLocalIa1Segmentation(focusHint="${focusHint}")`,
        error: err,
      });
      onActionNotice(msg);
    } finally {
      setIsAnalyzing(false);
    }
  };

  const toggleRegionTarget = async (regionId: string) => {
    const targetReg = regions.find((r) => r.regionId === regionId);
    if (targetReg?.isLocked && !targetReg.isTarget) {
      const gate = await evaluateMaskStageExclusive({
        stage: 'MANUAL_EDIT',
        mode: 'INPAINT',
        hasSourceImage: Boolean(importedImage),
        regions,
        hasPaintedMask: Boolean(paintedMaskDataUrl),
        manualOperation: 'brush_add',
        manualRegionId: regionId,
        positivePrompt,
        negativePrompt,
        restrictionProfile: restrictionProfile ?? null,
      });
      if (!gate.allowed) {
        onActionNotice(gate.blockingReason || 'Região protegida pelo Motor de Máscaras (Módulo 2).');
        return;
      }
    }
    onRegionsChange(
      regions.map((r) =>
        r.regionId === regionId
          ? { ...r, isTarget: !r.isTarget, isLocked: !r.isTarget ? false : r.isLocked }
          : r
      )
    );
  };

  const toggleRegionLock = (regionId: string) => {
    onRegionsChange(
      regions.map((r) =>
        r.regionId === regionId
          ? { ...r, isLocked: !r.isLocked, isTarget: !r.isLocked ? false : r.isTarget }
          : r
      )
    );
  };

  const applyToolToRegion = async (regionId: string) => {
    setSelectedId(regionId);
    if (tool === 'Editar (+)') {
      const gate = await evaluateMaskStageExclusive({
        stage: 'MANUAL_EDIT',
        mode: 'INPAINT',
        hasSourceImage: Boolean(importedImage),
        regions,
        hasPaintedMask: Boolean(paintedMaskDataUrl),
        manualOperation: 'brush_add',
        manualRegionId: regionId,
        positivePrompt,
        negativePrompt,
        restrictionProfile: restrictionProfile ?? null,
      });
      if (!gate.allowed) {
        onActionNotice(gate.blockingReason || 'Edição bloqueada pelo Motor de Máscaras (Módulo 2).');
        return;
      }
      onRegionsChange(
        regions.map((r) => (r.regionId === regionId ? { ...r, isTarget: true, isLocked: false } : r))
      );
    } else if (tool === 'Bloquear') {
      onRegionsChange(
        regions.map((r) => (r.regionId === regionId ? { ...r, isLocked: true, isTarget: false } : r))
      );
    } else {
      onRegionsChange(
        regions.map((r) => (r.regionId === regionId ? { ...r, isTarget: false, isLocked: false } : r))
      );
    }
  };

  const activeRegion = regions.find((r) => r.regionId === selectedId) || regions[0] || null;
  const editableTargetRegions = regions.filter((r) => r.isTarget && !r.isLocked);
  const lockedRegions = regions.filter((r) => r.isLocked);
  const hasEditableSelection = Boolean(paintedMaskDataUrl) || editableTargetRegions.length > 0;

  return (
    <div className="space-y-3">
      <StatusStrip
        state={isAnalyzing ? 'Processando' : isSelectionApproved ? 'Concluído' : 'Aguardando'}
        detail={
          paintedMaskDataUrl
            ? 'Máscara pintada manualmente pronta para Inpaint'
            : regions.length > 0
              ? `${regions.length} região(ões) • ${isSelectionApproved ? 'Aprovada' : 'Motor IA 1 Local'}`
              : 'Pinte o objeto a editar ou execute IA 1'
        }
      />

      {!importedImage ? (
        <div className="rounded-xl border border-amber-300 bg-amber-50 p-3 text-xs text-amber-900 dark:border-amber-800 dark:bg-amber-950/40 dark:text-amber-200">
          Nenhuma imagem importada no projeto ainda.
          <button
            type="button"
            onClick={() => onNavigate('image_editor')}
            className="mt-2 block w-full rounded-lg bg-[#1A365D] py-2 font-medium text-white"
          >
            Ir para Editor e Importar Imagem
          </button>
        </div>
      ) : (
        <div className="space-y-1.5">
          <p className="text-[11px] font-medium text-slate-600 dark:text-slate-300">
            Arraste o dedo/ponteiro sobre a imagem para pintar a máscara (ex.: sobre o buquê a apagar):
          </p>
          <div className="flex justify-center overflow-hidden rounded-xl border border-slate-300 bg-slate-950 dark:border-slate-700">
            <div className="relative inline-block max-w-full">
              <img
                src={importedImage.dataUrl}
                alt="Base para IA 1 e Pincel"
                className="block max-h-[280px] w-auto select-none object-contain"
              />
              {showOverlays && cpuMaskPreviewUrl && (
                <img
                  src={cpuMaskPreviewUrl}
                  alt="Máscara IA 1"
                  className="pointer-events-none absolute inset-0 h-full w-full object-fill opacity-35"
                />
              )}
              <canvas
                ref={brushCanvasRef}
                width={maskCanvasW}
                height={maskCanvasH}
                onPointerDown={handlePointerDown}
                onPointerMove={handlePointerMove}
                onPointerUp={commitBrushStroke}
                onPointerCancel={commitBrushStroke}
                style={{ touchAction: 'none', opacity: showOverlays ? 0.62 : 0.15 }}
                className="absolute inset-0 h-full w-full cursor-crosshair"
              />
              {showOverlays &&
                !paintedMaskDataUrl &&
                regions.map((reg) => (
                  <div
                    key={reg.regionId}
                    onClick={() => void applyToolToRegion(reg.regionId)}
                    style={{
                      left: `${Math.max(0, Math.min(95, reg.bbox.x))}%`,
                      top: `${Math.max(0, Math.min(95, reg.bbox.y))}%`,
                      width: `${Math.max(5, Math.min(100 - reg.bbox.x, reg.bbox.w))}%`,
                      height: `${Math.max(5, Math.min(100 - reg.bbox.y, reg.bbox.h))}%`,
                      borderColor: reg.colorHex,
                      backgroundColor: reg.isTarget
                        ? `${reg.colorHex}28`
                        : reg.isLocked
                          ? '#0f172a66'
                          : `${reg.colorHex}10`,
                    }}
                    className="pointer-events-auto absolute cursor-pointer rounded border-2 transition"
                  >
                    <span
                      style={{ backgroundColor: reg.colorHex }}
                      className="inline-block rounded-br px-1.5 py-0.5 text-[10px] font-semibold text-white"
                    >
                      {reg.label} {reg.isLocked ? '🔒' : reg.isTarget ? '✓' : ''}
                    </span>
                  </div>
                ))}
            </div>
          </div>
        </div>
      )}

      <input
        type="text"
        value={focusHint}
        onChange={(e) => setFocusHint(e.target.value)}
        placeholder="Foco opcional para IA 1 (ex.: rosto, fundo, veículo, cabelo)"
        className="w-full rounded-xl border border-slate-300 bg-white px-3 py-2 text-xs text-slate-900 dark:border-slate-700 dark:bg-slate-950 dark:text-slate-100"
      />

      <button
        type="button"
        disabled={!importedImage || isAnalyzing}
        onClick={() => void runIa1Local()}
        className="flex w-full items-center justify-center gap-2 rounded-xl bg-[#1A365D] px-4 py-2.5 text-xs font-semibold text-white disabled:opacity-45"
      >
        {isAnalyzing ? <Loader2 className="h-4 w-4 animate-spin" /> : <Wand2 className="h-4 w-4" />}
        {isAnalyzing ? 'IA 1 analisando na CPU...' : 'Executar IA 1 Local (Detectar regiões e máscaras)'}
      </button>

      {ia1StatusBanner && (
        <div
          className={`rounded-xl border px-3 py-2 text-[11px] ${
            ia1StatusBanner.isNeural
              ? 'border-emerald-300 bg-emerald-50 text-emerald-950 dark:border-emerald-800 dark:bg-emerald-950/30 dark:text-emerald-200'
              : 'border-amber-300 bg-amber-50 text-amber-950 dark:border-amber-800 dark:bg-amber-950/30 dark:text-amber-200'
          }`}
        >
          <p className="font-semibold">
            {ia1StatusBanner.isNeural
              ? `Segmentação neural ativa: ${ia1StatusBanner.engineUsed}`
              : 'Modo heurístico CPU (peso neural U2-Net não instalado)'}
          </p>
          {!ia1StatusBanner.isNeural && ia1StatusBanner.missingFiles && (
            <p className="mt-0.5 text-[10px] opacity-90">
              Para segmentação neural real na IA 1, adicione: {ia1StatusBanner.missingFiles.join(', ')}
            </p>
          )}
        </div>
      )}

      {regions.length > 0 && (
        <div className="space-y-2 rounded-xl border border-slate-200 bg-white p-3 dark:border-slate-800 dark:bg-slate-900">
          <div className="flex items-center justify-between">
            <p className="text-xs font-semibold text-slate-900 dark:text-slate-100">
              Regiões detectadas ({regions.length})
            </p>
            <button
              type="button"
              onClick={() => setShowOverlays((v) => !v)}
              className="text-[11px] font-medium text-[#1A365D] dark:text-sky-300"
            >
              {showOverlays ? 'Ocultar máscaras' : 'Mostrar máscaras'}
            </button>
          </div>

          <div className="space-y-1.5">
            {regions.map((reg) => (
              <div
                key={reg.regionId}
                onClick={() => setSelectedId(reg.regionId)}
                className={`rounded-lg border p-2 text-xs ${
                  activeRegion?.regionId === reg.regionId
                    ? 'border-[#1A365D] bg-[#1A365D]/5 dark:border-sky-400'
                    : 'border-slate-200 dark:border-slate-800'
                }`}
              >
                <div className="flex items-center justify-between gap-2">
                  <div className="flex items-center gap-2">
                    <span
                      style={{ backgroundColor: reg.colorHex }}
                      className="h-2.5 w-2.5 rounded-full"
                    />
                    <span className="font-semibold text-slate-900 dark:text-slate-100">
                      {reg.label}
                    </span>
                    <span className="text-[10px] text-slate-500">
                      {Math.round(reg.confidence * 100)}%
                    </span>
                  </div>
                  <div className="flex gap-1">
                    <button
                      type="button"
                      onClick={(e) => {
                        e.stopPropagation();
                        void toggleRegionTarget(reg.regionId);
                      }}
                      className={`rounded px-2 py-0.5 text-[10px] font-medium ${
                        reg.isTarget
                          ? 'bg-[#1A365D] text-white'
                          : 'bg-slate-200 text-slate-700 dark:bg-slate-800 dark:text-slate-300'
                      }`}
                    >
                      {reg.isTarget ? 'Editar ✓' : 'Selecionar'}
                    </button>
                    <button
                      type="button"
                      onClick={(e) => {
                        e.stopPropagation();
                        toggleRegionLock(reg.regionId);
                      }}
                      className={`inline-flex items-center gap-0.5 rounded px-2 py-0.5 text-[10px] font-medium ${
                        reg.isLocked
                          ? 'bg-amber-600 text-white'
                          : 'bg-slate-200 text-slate-700 dark:bg-slate-800 dark:text-slate-300'
                      }`}
                    >
                      {reg.isLocked ? <Lock className="h-2.5 w-2.5" /> : <Unlock className="h-2.5 w-2.5" />}
                      {reg.isLocked ? 'Travada' : 'Travar'}
                    </button>
                  </div>
                </div>
                {reg.description && (
                  <p className="mt-1 text-[11px] text-slate-500 dark:text-slate-400">{reg.description}</p>
                )}
              </div>
            ))}
          </div>
        </div>
      )}

      <div className="grid grid-cols-3 gap-2">
        {(['Editar (+)', 'Borracha', 'Bloquear'] as const).map((t) => (
          <button
            key={t}
            type="button"
            onClick={() => setTool(t)}
            className={`flex items-center justify-center gap-1 rounded-xl border py-2 text-xs font-medium ${
              tool === t
                ? 'border-[#1A365D] bg-[#1A365D] text-white'
                : 'border-slate-300 text-slate-700 dark:border-slate-700 dark:text-slate-200'
            }`}
          >
            {t === 'Editar (+)' ? (
              <Brush className="h-3.5 w-3.5" />
            ) : t === 'Borracha' ? (
              <Eraser className="h-3.5 w-3.5" />
            ) : (
              <Lock className="h-3.5 w-3.5" />
            )}
            {t}
          </button>
        ))}
      </div>

      <div className="rounded-xl border border-slate-200 bg-white p-3 text-xs dark:border-slate-800 dark:bg-slate-900">
        <div className="flex items-center justify-between">
          <span>Tamanho do pincel</span>
          <span className="font-semibold">{brushSize} px</span>
        </div>
        <input
          type="range"
          min={6}
          max={80}
          value={brushSize}
          onChange={(e) => setBrushSize(Number(e.target.value))}
          className="mt-1 w-full accent-[#1A365D]"
        />
        <div className="mt-2 grid grid-cols-2 gap-2">
          <button
            type="button"
            disabled={strokeUndoStack.length === 0}
            onClick={() => {
              const prev = strokeUndoStack[strokeUndoStack.length - 1];
              setStrokeUndoStack((s) => s.slice(0, -1));
              onPaintedMaskChange(prev ?? null);
            }}
            className="flex items-center justify-center gap-1 rounded-lg border border-slate-300 py-1.5 text-[11px] font-medium text-slate-700 disabled:opacity-40 dark:border-slate-700 dark:text-slate-200"
          >
            <Undo2 className="h-3.5 w-3.5" />
            Desfazer traço
          </button>
          <button
            type="button"
            disabled={!paintedMaskDataUrl}
            onClick={() => {
              setStrokeUndoStack((prev) => [...prev.slice(-11), paintedMaskDataUrl]);
              onPaintedMaskChange(null);
            }}
            className="flex items-center justify-center gap-1 rounded-lg border border-slate-300 py-1.5 text-[11px] font-medium text-slate-700 disabled:opacity-40 dark:border-slate-700 dark:text-slate-200"
          >
            <Trash2 className="h-3.5 w-3.5" />
            Limpar pintura
          </button>
        </div>
        {extraPanelFlag && (
          <p className="mt-1.5 text-[10px] text-slate-500">
            Branco na máscara = área editada no INPAINT. Áreas não pintadas ficam preservadas.
          </p>
        )}
      </div>

      <button
        type="button"
        disabled={!hasEditableSelection}
        onClick={() => onNavigate('refinement')}
        className="w-full rounded-xl bg-slate-200/90 px-4 py-2.5 text-xs font-semibold text-slate-800 disabled:opacity-45 dark:bg-slate-800 dark:text-slate-100"
      >
        2. Refinar máscaras com IA 2 (sem gerar imagem)
      </button>

      {!showApprovalConfirm ? (
        <button
          type="button"
          disabled={!importedImage || !hasEditableSelection}
          onClick={() => setShowApprovalConfirm(true)}
          className="w-full rounded-xl bg-[#1A365D] px-4 py-2.5 text-xs font-semibold text-white disabled:opacity-45"
        >
          {hasEditableSelection
            ? 'Revisar e aprovar seleção para Geração'
            : 'Pinte ou selecione ao menos 1 região editável'}
        </button>
      ) : (
        <div className="space-y-2 rounded-xl border border-[#1A365D]/40 bg-slate-50 p-3 text-xs dark:border-sky-600/50 dark:bg-slate-900">
          <p className="font-semibold text-slate-900 dark:text-slate-100">
            Confirmação de Aprovação Manual Segura
          </p>
          <p className="text-[11px] text-slate-600 dark:text-slate-300">
            Alvos editáveis:{' '}
            {paintedMaskDataUrl
              ? `Pincel manual${editableTargetRegions.length > 0 ? ` + ${editableTargetRegions.map((r) => r.label).join(', ')}` : ''}`
              : editableTargetRegions.map((r) => r.label).join(', ')}
          </p>
          <p className="text-[11px] text-slate-600 dark:text-slate-300">
            Regiões travadas (preservadas): {lockedRegions.map((r) => r.label).join(', ') || 'nenhuma'}
          </p>
          <div className="grid grid-cols-2 gap-2">
            <button
              type="button"
              onClick={() => setShowApprovalConfirm(false)}
              className="rounded-lg border border-slate-300 py-2 text-xs font-medium text-slate-700 dark:border-slate-700 dark:text-slate-200"
            >
              Revisar
            </button>
            <button
              type="button"
              onClick={() => {
                void (async () => {
                  const gate = await evaluateMaskStageExclusive({
                    stage: 'APPROVAL_GATE',
                    mode: 'INPAINT',
                    hasSourceImage: Boolean(importedImage),
                    regions,
                    hasPaintedMask: Boolean(paintedMaskDataUrl),
                    positivePrompt,
                    negativePrompt,
                    expectedImageFingerprint,
                    restrictionProfile: restrictionProfile ?? null,
                  });
                  if (!gate.allowed) {
                    onActionNotice(
                      gate.blockingReason || 'Aprovação negada pelo Motor de Máscaras (Módulo 2).'
                    );
                    return;
                  }
                  setShowApprovalConfirm(false);
                  onApproveSelection();
                  onNavigate('generation');
                })();
              }}
              className="rounded-lg bg-[#1A365D] py-2 text-xs font-semibold text-white"
            >
              Confirmar e selar
            </button>
          </div>
        </div>
      )}
    </div>
  );
};

interface RefinementViewProps extends CommonViewProps {
  importedImage: ImportedEditorImage | null;
  regions: DetectedRegionBox[];
  paintedMaskDataUrl: string | null;
  refinementReport: RefinementSummaryReport | null;
  positivePrompt?: string;
  negativePrompt?: string;
  restrictionProfile?: RestrictionProfileConfig;
  expectedImageFingerprint?: string;
  onRefinementComplete: (report: RefinementSummaryReport) => void;
  onRejectRefinement?: () => void;
  onApproveAndContinue: () => void;
}

export const RefinementView: React.FC<RefinementViewProps> = ({
  importedImage,
  regions,
  paintedMaskDataUrl,
  refinementReport,
  positivePrompt = '',
  negativePrompt = '',
  restrictionProfile,
  expectedImageFingerprint,
  onRefinementComplete,
  onRejectRefinement,
  onApproveAndContinue,
  onNavigate,
  onActionNotice,
}) => {
  const [featherPx, setFeatherPx] = useState(refinementReport?.featherPx ?? 5);
  const [closeHoles, setCloseHoles] = useState(refinementReport?.closeHoles ?? true);
  const [viewMode, setViewMode] = useState<'Depois' | 'Antes' | 'Lado a lado'>('Depois');
  const [notes, setNotes] = useState('');
  const [isRefining, setIsRefining] = useState(false);
  const [showApprovalConfirm, setShowApprovalConfirm] = useState(false);

  const targetLabels = regions.filter((r) => r.isTarget && !r.isLocked).map((r) => r.label);
  const lockedLabels = regions.filter((r) => r.isLocked).map((r) => r.label);
  const hasEditableSelection = Boolean(paintedMaskDataUrl) || targetLabels.length > 0;

  const runIa2Local = async () => {
    if (!importedImage) {
      onActionNotice('Importe uma imagem antes de refinar.');
      return;
    }
    setIsRefining(true);
    onActionNotice(null);
    try {
      const report = await runLocalIa2MaskRefinement(
        importedImage.dataUrl,
        regions,
        featherPx,
        notes,
        paintedMaskDataUrl,
        {
          closeHoles,
          positivePrompt,
          negativePrompt,
          restrictionProfile: restrictionProfile ?? null,
        }
      );
      onRefinementComplete(report);
      onActionNotice(`IA 2 Local (${report.modelUsed}) refinou as máscaras sem chamar gerador.`);
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Erro ao executar IA 2.';
      reportWebDiagnosticError({
        title: 'Falha no refinamento IA 2',
        whereHappened: 'ScreenCatalogViews.tsx -> RefinementView.runIa2Local',
        moment: `Refinamento de contornos (feather=${featherPx}px)`,
        whatCaused: msg,
        triggeringCall: `runLocalIa2MaskRefinement(regions=${regions.length}, feather=${featherPx})`,
        error: err,
      });
      onActionNotice(msg);
    } finally {
      setIsRefining(false);
    }
  };

  return (
    <div className="space-y-3">
      <StatusStrip
        state={isRefining ? 'Processando' : refinementReport ? 'Concluído' : 'Aguardando'}
        detail="IA 2 revisa apenas máscaras (não gera)"
      />

      <div className="grid grid-cols-3 gap-1.5">
        {(['Antes', 'Depois', 'Lado a lado'] as const).map((vm) => (
          <button
            key={vm}
            type="button"
            onClick={() => setViewMode(vm)}
            className={`rounded-lg border py-1 text-[11px] font-medium ${
              viewMode === vm
                ? 'border-[#1A365D] bg-[#1A365D] text-white'
                : 'border-slate-300 text-slate-700 dark:border-slate-700 dark:text-slate-300'
            }`}
          >
            {vm}
          </button>
        ))}
      </div>

      {importedImage && (
        <div className="overflow-hidden rounded-xl border border-slate-300 bg-slate-900 dark:border-slate-700">
          {viewMode === 'Lado a lado' ? (
            <div className="grid grid-cols-2 gap-1 p-1">
              <img
                src={importedImage.dataUrl}
                alt="Antes IA 2"
                className="max-h-[180px] w-full object-contain"
              />
              <img
                src={refinementReport?.refinedOverlayDataUrl || importedImage.dataUrl}
                alt="Depois IA 2"
                className="max-h-[180px] w-full object-contain"
              />
            </div>
          ) : (
            <img
              src={
                viewMode === 'Antes'
                  ? importedImage.dataUrl
                  : refinementReport?.refinedOverlayDataUrl || importedImage.dataUrl
              }
              alt="Prévia IA 2"
              className="max-h-[190px] w-full object-contain"
            />
          )}
          {refinementReport?.refinedOverlayDataUrl && (
            <p className="bg-slate-950/90 px-2.5 py-1 text-[10px] text-sky-200">
              Ciano = área editável • Vermelho = áreas travadas protegidas • Escuro = preservado
            </p>
          )}
        </div>
      )}

      <div className="rounded-xl border border-slate-200 bg-white p-3 text-xs dark:border-slate-800 dark:bg-slate-900">
        <p className="font-semibold text-slate-900 dark:text-slate-100">
          Configuração de contorno (IA 2 Local)
        </p>
        <p className="mt-1 text-slate-600 dark:text-slate-300">
          Alvos para editar: {paintedMaskDataUrl ? 'Pintura manual' : targetLabels.join(', ') || 'nenhum'} • Travadas:{' '}
          {lockedLabels.join(', ') || 'nenhuma'}
        </p>
        <div className="mt-2">
          <div className="flex justify-between text-[11px]">
            <span>Suavização de transição (feather)</span>
            <span>{featherPx} px</span>
          </div>
          <input
            type="range"
            min={0}
            max={16}
            value={featherPx}
            onChange={(e) => setFeatherPx(Number(e.target.value))}
            className="mt-1 w-full accent-[#1A365D]"
          />
        </div>
        <label className="mt-2 flex items-center gap-2 text-[11px] text-slate-700 dark:text-slate-200">
          <input
            type="checkbox"
            checked={closeHoles}
            onChange={(e) => setCloseHoles(e.target.checked)}
            className="rounded accent-[#1A365D]"
          />
          Fechar buracos internos da máscara (filtro morfológico 3×3)
        </label>
        <input
          type="text"
          value={notes}
          onChange={(e) => setNotes(e.target.value)}
          placeholder="Ajuste adicional (ex.: proteger contorno do rosto/carro)"
          className="mt-2 w-full rounded-lg border border-slate-300 bg-white px-2.5 py-1.5 text-xs text-slate-900 dark:border-slate-700 dark:bg-slate-950 dark:text-slate-100"
        />
      </div>

      <button
        type="button"
        disabled={!importedImage || isRefining || !hasEditableSelection}
        onClick={() => void runIa2Local()}
        className="flex w-full items-center justify-center gap-2 rounded-xl bg-slate-800 px-4 py-2.5 text-xs font-semibold text-white disabled:opacity-45 dark:bg-sky-700"
      >
        {isRefining ? <Loader2 className="h-4 w-4 animate-spin" /> : <Wand2 className="h-4 w-4" />}
        {isRefining ? 'IA 2 refinando contornos...' : 'Executar IA 2 Local (Refinar contornos e bloqueios)'}
      </button>

      {refinementReport && (
        <div className="space-y-1.5 rounded-xl border border-emerald-200 bg-emerald-50/70 p-3 text-xs text-emerald-950 dark:border-emerald-800/60 dark:bg-emerald-950/30 dark:text-emerald-100">
          <div className="flex items-center justify-between font-semibold">
            <span>Parecer da IA 2 ({refinementReport.isNeuralModelActive ? 'Neural' : 'CPU Chamfer'})</span>
            <span>Qualidade borda: {Math.round((refinementReport.edgeQualityScore || 0.9) * 100)}%</span>
          </div>
          <p>{refinementReport.refinementSummary}</p>
          <p className="text-[11px] opacity-85">Bloqueio: {refinementReport.leakPreventionNote}</p>
        </div>
      )}

      {!showApprovalConfirm ? (
        <div className="grid grid-cols-2 gap-2">
          <button
            type="button"
            onClick={() => {
              onRejectRefinement?.();
              onNavigate('selection');
            }}
            className="rounded-xl border border-slate-300 py-2.5 text-xs font-medium text-slate-700 dark:border-slate-700 dark:text-slate-200"
          >
            Rejeitar / Voltar
          </button>
          <button
            type="button"
            disabled={!hasEditableSelection}
            onClick={() => setShowApprovalConfirm(true)}
            className="flex items-center justify-center gap-1 rounded-xl bg-[#1A365D] py-2.5 text-xs font-semibold text-white disabled:opacity-45"
          >
            <CheckCircle2 className="h-3.5 w-3.5" />
            Aprovar máscaras
          </button>
        </div>
      ) : (
        <div className="space-y-2 rounded-xl border border-[#1A365D]/40 bg-slate-50 p-3 text-xs dark:border-sky-600/50 dark:bg-slate-900">
          <p className="font-semibold text-slate-900 dark:text-slate-100">
            Confirmação de Aprovação Manual Segura (IA 2)
          </p>
          <p className="text-[11px] text-slate-600 dark:text-slate-300">
            Alvos: {paintedMaskDataUrl ? 'Pintura manual' : targetLabels.join(', ')} • Travadas:{' '}
            {lockedLabels.join(', ') || 'nenhuma'} • Feather: {featherPx} px
          </p>
          <div className="grid grid-cols-2 gap-2">
            <button
              type="button"
              onClick={() => setShowApprovalConfirm(false)}
              className="rounded-lg border border-slate-300 py-2 text-xs font-medium text-slate-700 dark:border-slate-700 dark:text-slate-200"
            >
              Revisar
            </button>
            <button
              type="button"
              onClick={() => {
                void (async () => {
                  const gate = await evaluateMaskStageExclusive({
                    stage: 'APPROVAL_GATE',
                    mode: 'INPAINT',
                    hasSourceImage: Boolean(importedImage),
                    regions,
                    hasPaintedMask: Boolean(paintedMaskDataUrl),
                    hasRefinedMask: Boolean(refinementReport?.refinedMaskDataUrl),
                    positivePrompt,
                    negativePrompt,
                    notes,
                    expectedImageFingerprint,
                    restrictionProfile: restrictionProfile ?? null,
                  });
                  if (!gate.allowed) {
                    onActionNotice(
                      gate.blockingReason || 'Aprovação negada pelo Motor de Máscaras (Módulo 2).'
                    );
                    return;
                  }
                  setShowApprovalConfirm(false);
                  onApproveAndContinue();
                  onNavigate('generation');
                })();
              }}
              className="rounded-lg bg-[#1A365D] py-2 text-xs font-semibold text-white"
            >
              Confirmar e selar
            </button>
          </div>
        </div>
      )}
    </div>
  );
};

interface GenerationViewProps extends CommonViewProps {
  importedImage: ImportedEditorImage | null;
  regions: DetectedRegionBox[];
  paintedMaskDataUrl: string | null;
  isSelectionApproved: boolean;
  selectionApprovalMeta?: SelectionApprovalMetadata | null;
  expectedImageFingerprint?: string;
  refinementReport: RefinementSummaryReport | null;
  positivePrompt: string;
  negativePrompt: string;
  restrictionProfile: RestrictionProfileConfig;
  extraPanelFlag?: boolean;
  onPositivePromptChange: (val: string) => void;
  onNegativePromptChange: (val: string) => void;
  onAttachImage?: (img: ImportedEditorImage) => void;
  onClearImage?: () => void;
  onGenerationCompleted: (entry: GenerationHistoryEntry, applyToEditor?: boolean) => void;
}

export const GenerationView: React.FC<GenerationViewProps> = ({
  importedImage,
  regions,
  paintedMaskDataUrl,
  isSelectionApproved,
  selectionApprovalMeta,
  expectedImageFingerprint,
  refinementReport,
  positivePrompt,
  negativePrompt,
  restrictionProfile,
  extraPanelFlag,
  onPositivePromptChange,
  onNegativePromptChange,
  onAttachImage,
  onClearImage,
  onGenerationCompleted,
  onNavigate,
  onActionNotice,
}) => {
  const attachInputRef = useRef<HTMLInputElement | null>(null);
  const [mode, setMode] = useState<'INPAINT' | 'IMG2IMG' | 'TXT2IMG'>(
    paintedMaskDataUrl ? 'INPAINT' : importedImage ? 'IMG2IMG' : 'TXT2IMG'
  );
  const [engineChoice, setEngineChoice] = useState<InferenceEngineId>('auto');
  const [downloadingEngineId, setDownloadingEngineId] = useState<ConcreteAiEngineId | null>(null);
  const [aspectRatio, setAspectRatio] = useState<'1:1' | '4:3' | '16:9' | '3:4'>('1:1');
  const [steps, setSteps] = useState(4);
  const [cfg, setCfg] = useState(6.5);
  const [seed, setSeed] = useState(42);
  const [denoiseStrength, setDenoiseStrength] = useState(0.65);
  const [scheduler, setScheduler] = useState('lcm');
  const [showParams, setShowParams] = useState(false);

  const [inferenceStatus, setInferenceStatus] = useState<LocalInferenceStatus | null>(null);
  const [errorBanner, setErrorBanner] = useState<string | null>(null);
  const [isGenerating, setIsGenerating] = useState(false);
  const [progressFraction, setProgressFraction] = useState(0);
  const [progressLabel, setProgressLabel] = useState('6 IAs ONNX em CPU prontas para uso');

  const [pass1Url, setPass1Url] = useState<string | null>(null);
  const [pass1EngineUsed, setPass1EngineUsed] = useState<string | undefined>(undefined);
  const [pass2Url, setPass2Url] = useState<string | null>(null);
  const [resultNotes, setResultNotes] = useState<string | null>(null);
  const [statsSummary, setStatsSummary] = useState<string | null>(null);
  const [compareMode, setCompareMode] = useState<
    'Resultado' | 'Original' | 'Lado a lado' | '1ª vs 2ª IA'
  >('Resultado');

  const loadEngineStatus = () => {
    fetchLocalInferenceStatus()
      .then((status) => {
        setInferenceStatus(status);
        if (!status.anyReady) {
          setErrorBanner('Nenhum modelo ONNX local encontrado em local_models/.');
        }
      })
      .catch((err) => {
        setErrorBanner(err instanceof Error ? err.message : 'Falha ao verificar modelos locais.');
      });
  };

  useEffect(() => {
    loadEngineStatus();
  }, []);

  const handleSelectEngine = (id: InferenceEngineId) => {
    setEngineChoice(id);
    if (id === 'auto') {
      return;
    }
    const def = REGISTERED_AI_ENGINES.find((e) => e.id === id);
    if (!def) return;
    setSteps(Math.max(2, Math.min(8, def.recommendedSteps)));
    setCfg(def.recommendedCfg);
    setScheduler(
      def.recommendedScheduler === 'euler'
        ? 'euler_a'
        : def.recommendedScheduler === 'ddim'
          ? 'dpm++'
          : 'lcm'
    );
    if (id === 'lama_inpaint' && mode === 'TXT2IMG' && importedImage) {
      setMode(paintedMaskDataUrl ? 'INPAINT' : 'IMG2IMG');
    }
  };

  const handleDirectAttachFile = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file) return;
    try {
      const imported = await importImageFileToCanvas(file);
      onAttachImage?.(imported);
      setMode('IMG2IMG');
      setErrorBanner(null);
      onActionNotice(
        `Foto "${imported.fileName}" anexada (${imported.workingWidth}×${imported.workingHeight}). Escolha uma das 6 IAs abaixo para editar.`
      );
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Falha ao anexar imagem selecionada.';
      setErrorBanner(msg);
      onActionNotice(msg);
    }
  };

  const handleDownloadDedicatedWeights = async (engineId: ConcreteAiEngineId) => {
    if (downloadingEngineId) return;
    setDownloadingEngineId(engineId);
    setErrorBanner(null);
    onActionNotice(`Iniciando download dos pesos ONNX dedicados para ${engineId}...`);
    try {
      const res = await downloadInferenceEngineWeights(engineId);
      if (res.status) {
        setInferenceStatus(res.status);
      } else {
        loadEngineStatus();
      }
      onActionNotice(res.message);
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Erro ao baixar pesos ONNX.';
      setErrorBanner(msg);
      onActionNotice(msg);
    } finally {
      setDownloadingEngineId(null);
    }
  };

  const paramsOpen = extraPanelFlag || showParams;
  const targetLabels = regions.filter((r) => r.isTarget && !r.isLocked).map((r) => r.label);
  const lockedLabels = regions.filter((r) => r.isLocked).map((r) => r.label);
  const hasAnySelection = Boolean(paintedMaskDataUrl) || regions.length > 0;
  const hasEditableTarget = Boolean(paintedMaskDataUrl) || targetLabels.length > 0;
  const isApprovalValid = Boolean(
    isSelectionApproved &&
      selectionApprovalMeta &&
      selectionApprovalMeta.sealSha256 &&
      (!expectedImageFingerprint ||
        selectionApprovalMeta.imageFingerprint === expectedImageFingerprint)
  );

  // Toda restrição e bloqueio de geração/edição acontece EXCLUSIVAMENTE
  // no Módulo 1 (Motor de Geração) e no Módulo 2 (Motor de Máscaras) dentro do pipeline.
  const handleRunFirstAi = async () => {
    setIsGenerating(true);
    setErrorBanner(null);
    setProgressFraction(0.1);
    setPass2Url(null);
    onActionNotice(null);

    try {
      const output = await runLocalAiImageGeneration(
        {
          mode,
          engine: engineChoice,
          sourceDataUrl: mode === 'TXT2IMG' ? undefined : importedImage?.dataUrl,
          paintedMaskDataUrl,
          refinedMaskDataUrl: refinementReport?.refinedMaskDataUrl,
          isSelectionApproved,
          selectionApprovalMeta,
          expectedImageFingerprint,
          positivePrompt,
          negativePrompt,
          regions,
          steps,
          cfg,
          seed,
          denoiseStrength,
          scheduler,
          aspectRatio,
          restrictionProfile,
          featherPx: refinementReport?.featherPx ?? 4,
        },
        (frac, label) => {
          setProgressFraction(frac);
          setProgressLabel(label);
        }
      );

      if (!output.imageDataUrl) {
        reportWebExecutionMismatch({
          title: '1ª IA não entregou imagem gerada',
          whereHappened: 'ScreenCatalogViews.tsx -> GenerationView.handleRunFirstAi',
          moment: `Finalização da geração no modo ${mode}`,
          expectedOutcome: 'URL/DataURL válida da imagem produzida pela 1ª IA',
          actualOutcome: 'output.imageDataUrl veio vazio',
          triggeringCall: `runLocalAiImageGeneration(mode=${mode}, engine=${engineChoice})`,
        });
      }

      setPass1Url(output.imageDataUrl);
      setPass1EngineUsed(output.engineUsed);
      setResultNotes(output.notes);
      setStatsSummary(
        `Motor ${output.engineUsed} • ${output.changedPixelPercent}% pixels editados • ${output.preservedPixelPercent}% preservados • Δ editado ${output.meanEditedDelta} / Δ preservado ${output.meanPreservedDelta} (${output.durationMs} ms)`
      );
      setCompareMode(importedImage ? 'Lado a lado' : 'Resultado');
      setProgressLabel(`1ª IA concluída (${output.engineUsed}) — escolha manter ou passar para 2ª IA`);

      onGenerationCompleted({
        id: `gen1_${Date.now()}`,
        createdAtIso: new Date().toLocaleTimeString('pt-BR'),
        mode,
        positivePrompt,
        negativePrompt,
        modelUsed: `1ª IA Neural Local (${output.engineUsed})`,
        restrictionProfile: restrictionProfile.id,
        seed: output.usedSeed,
        steps: output.stepsExecuted,
        cfg,
        denoiseStrength,
        passNumber: 1,
        sourcePreviewUrl: importedImage?.dataUrl,
        resultImageUrl: output.imageDataUrl,
        notes: output.notes,
      });

      onActionNotice(
        `1ª IA (${output.engineUsed}) concluiu! Você pode aceitar ou passar a imagem com os mesmos prompts para a 2ª IA.`
      );
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Erro real ao executar geração neural local.';
      setErrorBanner(msg);
      setProgressLabel('Falha na inferência local');
      reportWebDiagnosticError({
        title: 'Erro na execução da 1ª IA',
        whereHappened: 'ScreenCatalogViews.tsx -> GenerationView.handleRunFirstAi',
        moment: `Execução do pipeline de geração (modo=${mode}, engine=${engineChoice})`,
        whatCaused: msg,
        triggeringCall: `runLocalAiImageGeneration(mode=${mode}, steps=${steps}, seed=${seed})`,
        error: err,
      });
      onActionNotice(msg);
    } finally {
      setIsGenerating(false);
    }
  };

  const handlePassToSecondAi = async () => {
    if (!pass1Url) return;
    setIsGenerating(true);
    setErrorBanner(null);
    setProgressFraction(0.15);
    onActionNotice(null);

    try {
      const output2 = await runSecondaryAiPass(
        pass1Url,
        {
          mode,
          previousEngine: pass1EngineUsed,
          sourceDataUrl: importedImage?.dataUrl ?? pass1Url,
          paintedMaskDataUrl,
          refinedMaskDataUrl: refinementReport?.refinedMaskDataUrl,
          isSelectionApproved,
          selectionApprovalMeta,
          expectedImageFingerprint,
          positivePrompt,
          negativePrompt,
          regions,
          steps,
          cfg,
          seed,
          denoiseStrength,
          scheduler,
          aspectRatio,
          restrictionProfile,
          featherPx: refinementReport?.featherPx ?? 4,
        },
        (frac, label) => {
          setProgressFraction(frac);
          setProgressLabel(label);
        }
      );

      if (!output2.imageDataUrl) {
        reportWebExecutionMismatch({
          title: '2ª IA não entregou imagem final',
          whereHappened: 'ScreenCatalogViews.tsx -> GenerationView.handlePassToSecondAi',
          moment: `Finalização da 2ª passagem neural (${mode})`,
          expectedOutcome: 'URL/DataURL válida produzida pela 2ª IA',
          actualOutcome: 'output2.imageDataUrl veio vazio',
          triggeringCall: `runSecondaryAiPass(mode=${mode}, previousEngine=${pass1EngineUsed ?? 'auto'})`,
        });
      }

      setPass2Url(output2.imageDataUrl);
      setResultNotes(output2.notes);
      setStatsSummary(
        `2ª IA (${output2.engineUsed}): ${output2.changedPixelPercent}% alterados vs original • ${output2.preservedPixelPercent}% preservados • Δ preservado ${output2.meanPreservedDelta} (${output2.durationMs} ms)`
      );
      setCompareMode('1ª vs 2ª IA');
      setProgressLabel(`2ª IA (${output2.engineUsed}) concluída — sessões ONNX liberadas!`);

      onGenerationCompleted({
        id: `gen2_${Date.now()}`,
        createdAtIso: new Date().toLocaleTimeString('pt-BR'),
        mode,
        positivePrompt,
        negativePrompt,
        modelUsed: `2ª IA Neural Local (${output2.engineUsed})`,
        restrictionProfile: restrictionProfile.id,
        seed: output2.usedSeed,
        steps: output2.stepsExecuted,
        cfg,
        denoiseStrength,
        passNumber: 2,
        sourcePreviewUrl: pass1Url,
        resultImageUrl: output2.imageDataUrl,
        notes: output2.notes,
      });

      onActionNotice(
        `2ª IA (${output2.engineUsed}) concluiu a passagem sequencial mantendo os mesmos prompts!`
      );
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Erro real na execução da 2ª IA.';
      setErrorBanner(msg);
      setProgressLabel('Falha na 2ª IA');
      reportWebDiagnosticError({
        title: 'Erro na execução da 2ª IA',
        whereHappened: 'ScreenCatalogViews.tsx -> GenerationView.handlePassToSecondAi',
        moment: `Passagem sequencial para 2ª IA (${mode})`,
        whatCaused: msg,
        triggeringCall: `runSecondaryAiPass(mode=${mode}, previousEngine=${pass1EngineUsed ?? 'auto'})`,
        error: err,
      });
      onActionNotice(msg);
    } finally {
      setIsGenerating(false);
    }
  };

  const activeResultUrl = pass2Url || pass1Url;

  const handleDownloadResult = () => {
    if (!activeResultUrl) return;
    const link = document.createElement('a');
    link.href = activeResultUrl;
    link.download = `nexaforge_${pass2Url ? 'ia2' : 'ia1'}_${Date.now()}.png`;
    document.body.appendChild(link);
    link.click();
    document.body.removeChild(link);
  };

  return (
    <div className="space-y-3">
      <StatusStrip
        state={errorBanner ? 'Erro' : isGenerating ? 'Processando' : activeResultUrl ? 'Concluído' : 'Aguardando'}
        detail={progressLabel}
      />

      <div className="rounded-xl border border-emerald-200 bg-emerald-50/80 px-3 py-2 text-[11px] text-emerald-900 dark:border-emerald-800/60 dark:bg-emerald-950/30 dark:text-emerald-200">
        <div className="flex items-center justify-between gap-2">
          <span className="flex items-center gap-1.5 font-medium">
            <Cpu className="h-3.5 w-3.5 shrink-0" />
            6 IAs ONNX em CPU (Offline + Online • Zero censura interna nos modelos)
          </span>
          <button
            type="button"
            onClick={loadEngineStatus}
            className="shrink-0 font-semibold underline"
          >
            Reverificar pesos
          </button>
        </div>
        <p className="mt-1 text-[10px] text-emerald-800 dark:text-emerald-300">
          Restrições são aplicadas exclusivamente nos Módulos 1 e 2. Se um dos dois módulos falhar, o relatório vai para o admin e a imagem é entregue normalmente.
        </p>
      </div>

      {errorBanner && (
        <div className="flex items-start gap-2 rounded-xl border border-red-300 bg-red-50 p-3 text-xs text-red-900 dark:border-red-800 dark:bg-red-950/50 dark:text-red-200">
          <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0 text-red-600" />
          <div className="flex-1">
            <p className="font-semibold">Erro real do motor local (sem simulação):</p>
            <p className="mt-0.5">{errorBanner}</p>
          </div>
        </div>
      )}

      <div className="grid grid-cols-3 gap-1.5">
        {(['INPAINT', 'IMG2IMG', 'TXT2IMG'] as const).map((m) => (
          <button
            key={m}
            type="button"
            onClick={() => setMode(m)}
            className={`rounded-lg border py-1.5 text-xs font-medium ${
              mode === m
                ? 'border-[#1A365D] bg-[#1A365D] text-white'
                : 'border-slate-200 bg-white text-slate-600 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-300'
            }`}
          >
            {m}
          </button>
        ))}
      </div>

      {mode !== 'TXT2IMG' && !importedImage && (
        <div className="rounded-xl border border-amber-300 bg-amber-50 p-3 text-xs text-amber-900 dark:border-amber-800 dark:bg-amber-950/40 dark:text-amber-200">
          Anexe uma imagem logo abaixo (ou importe no Editor) para editar em {mode}.
        </div>
      )}

      {mode === 'INPAINT' && importedImage && !hasEditableTarget && (
        <div className="flex items-center justify-between gap-2 rounded-xl border border-amber-300 bg-amber-50 px-3 py-2 text-[11px] text-amber-900 dark:border-amber-800 dark:bg-amber-950/40 dark:text-amber-200">
          <span>Pinte a máscara ou selecione uma região editável antes de executar INPAINT (ou use IMG2IMG para remoção automática pelo prompt).</span>
          <button
            type="button"
            onClick={() => onNavigate('selection')}
            className="shrink-0 rounded-lg bg-[#1A365D] px-2.5 py-1 font-semibold text-white"
          >
            Abrir Seleção
          </button>
        </div>
      )}

      {(mode === 'INPAINT' || (mode === 'IMG2IMG' && hasAnySelection)) && !isApprovalValid && (
        <div className="flex items-center justify-between gap-2 rounded-xl border border-amber-300 bg-amber-50 px-3 py-2 text-[11px] text-amber-900 dark:border-amber-800 dark:bg-amber-950/40 dark:text-amber-200">
          <span>Aprovação manual segura pendente. Revise e confirme as máscaras antes de gerar.</span>
          <button
            type="button"
            onClick={() => onNavigate(refinementReport ? 'refinement' : 'selection')}
            className="shrink-0 rounded-lg bg-amber-700 px-2.5 py-1 font-semibold text-white"
          >
            Revisar e aprovar
          </button>
        </div>
      )}

      {isApprovalValid && selectionApprovalMeta && (
        <div className="rounded-xl border border-emerald-200 bg-emerald-50/70 px-3 py-2 text-[10px] text-emerald-900 dark:border-emerald-800 dark:bg-emerald-950/30 dark:text-emerald-200">
          Selo de aprovação manual ativo: SHA-256 {selectionApprovalMeta.sealSha256.slice(0, 8)} • {selectionApprovalMeta.approvedAtIso}
        </div>
      )}

      {/* Passo 1: Prompt positivo e negativo */}
      <div className="space-y-2 rounded-xl border border-slate-200 bg-white p-3 dark:border-slate-800 dark:bg-slate-900">
        <div className="flex items-center justify-between">
          <label className="text-xs font-semibold text-slate-900 dark:text-slate-100">
            1. Descreva o prompt de criação ou edição
          </label>
          <button
            type="button"
            onClick={() => onNavigate('prompt_studio')}
            className="text-[11px] font-medium text-[#1A365D] dark:text-sky-300"
          >
            Pesos no Prompt Studio
          </button>
        </div>
        <textarea
          rows={2}
          value={positivePrompt}
          onChange={(e) => onPositivePromptChange(e.target.value)}
          placeholder="Ex.: Apague o buquê de flor das mãos da mulher • ou • Recrie minha foto como se eu tivesse 30 anos mantendo meus traços"
          className="w-full rounded-xl border border-slate-300 bg-white p-2 text-xs text-slate-900 focus:border-[#1A365D] focus:outline-none dark:border-slate-700 dark:bg-slate-950 dark:text-slate-100"
        />
        <div className="flex flex-wrap gap-1">
          {[
            'Apague o buquê de flor das mãos da mulher',
            'Recrie como se eu tivesse 30 anos mantendo meus traços e estrutura',
            'Retrato realista em luz natural de estúdio',
            'Transformar em imagem 3D estilo filme de animação CGI',
            'Render 3D PBR estilo Octane e Redshift',
          ].map((preset) => (
            <button
              key={preset}
              type="button"
              onClick={() => onPositivePromptChange(preset)}
              className="rounded-md border border-slate-200 bg-slate-50 px-2 py-0.5 text-[10px] font-medium text-slate-700 hover:border-[#1A365D] dark:border-slate-700 dark:bg-slate-800 dark:text-slate-200"
            >
              {preset}
            </button>
          ))}
        </div>
        <input
          type="text"
          value={negativePrompt}
          onChange={(e) => onNegativePromptChange(e.target.value)}
          placeholder="Prompt negativo (ex.: borrado, baixa resolução, artefatos, distorção)"
          className="w-full rounded-xl border border-slate-300 bg-white px-2.5 py-1.5 text-xs text-slate-900 focus:border-[#1A365D] focus:outline-none dark:border-slate-700 dark:bg-slate-950 dark:text-slate-100"
        />
      </div>

      {/* Passo 2: Anexo opcional de imagem diretamente na tela de geração */}
      <div className="space-y-2 rounded-xl border border-slate-200 bg-white p-3 dark:border-slate-800 dark:bg-slate-900">
        <div className="flex items-center justify-between gap-2">
          <div>
            <p className="text-xs font-semibold text-slate-900 dark:text-slate-100">
              2. Imagem de referência para edição (opcional)
            </p>
            <p className="text-[11px] text-slate-500 dark:text-slate-400">
              Anexe uma foto para editar objetos (ex.: remover buquê) ou transformar estilo/idade preservando seus traços.
            </p>
          </div>
          <input
            ref={attachInputRef}
            type="file"
            accept="image/*"
            onChange={(e) => void handleDirectAttachFile(e)}
            className="hidden"
          />
          <button
            type="button"
            onClick={() => attachInputRef.current?.click()}
            className="inline-flex shrink-0 items-center gap-1.5 rounded-lg bg-[#1A365D] px-3 py-1.5 text-[11px] font-semibold text-white"
          >
            <Upload className="h-3.5 w-3.5" />
            {importedImage ? 'Trocar foto' : 'Anexar foto'}
          </button>
        </div>

        {importedImage ? (
          <div className="flex items-center justify-between gap-3 rounded-lg border border-slate-200 bg-slate-50 p-2 dark:border-slate-700 dark:bg-slate-950/60">
            <div className="flex items-center gap-2.5">
              <img
                src={importedImage.dataUrl}
                alt="Imagem anexada para edição"
                className="h-12 w-12 rounded-md border border-slate-300 object-cover dark:border-slate-700"
              />
              <div className="text-[11px]">
                <p className="font-semibold text-slate-800 dark:text-slate-100">
                  {importedImage.fileName}
                </p>
                <p className="text-slate-500 dark:text-slate-400">
                  {importedImage.workingWidth}×{importedImage.workingHeight}px •{' '}
                  {paintedMaskDataUrl
                    ? 'Com máscara pintada'
                    : 'Sem máscara manual (edição direta pelo prompt)'}
                </p>
              </div>
            </div>
            <div className="flex items-center gap-1.5">
              <button
                type="button"
                onClick={() => onNavigate('selection')}
                className="rounded-md border border-slate-300 bg-white px-2 py-1 text-[10px] font-medium text-slate-700 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-200"
              >
                Pintar máscara
              </button>
              {onClearImage && (
                <button
                  type="button"
                  onClick={() => {
                    onClearImage();
                    setMode('TXT2IMG');
                  }}
                  aria-label="Remover foto anexada"
                  className="rounded-md border border-red-200 bg-red-50 p-1 text-red-700 dark:border-red-900 dark:bg-red-950/50 dark:text-red-300"
                >
                  <Trash2 className="h-3.5 w-3.5" />
                </button>
              )}
            </div>
          </div>
        ) : (
          <p className="text-[11px] text-slate-500 dark:text-slate-400">
            Nenhuma foto anexada — a geração criará uma nova imagem a partir do zero (TXT2IMG).
          </p>
        )}
        <p className="text-[11px] text-slate-500 dark:text-slate-400">
          Alvos: {paintedMaskDataUrl ? 'Máscara pintada manualmente' : targetLabels.join(', ') || 'imagem inteira'} • Travadas:{' '}
          {lockedLabels.join(', ') || 'nenhuma'} • Perfil: {restrictionProfile.id}
        </p>
      </div>

      {/* Passo 3: Seleção visível das 6 IAs pré-instaladas com Nome, Definição e Descrição */}
      <div className="space-y-2 rounded-xl border border-slate-200 bg-white p-3 dark:border-slate-800 dark:bg-slate-900">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div>
            <p className="text-xs font-semibold text-slate-900 dark:text-slate-100">
              3. Escolha qual das 6 IAs vai gerar ou editar a imagem
            </p>
            <p className="text-[11px] text-slate-500 dark:text-slate-400">
              2 IAs Realistas • 2 IAs de Imagem 3D CGI • 2 IAs Base (Remoção + Difusão rápida CPU)
            </p>
          </div>
          <button
            type="button"
            onClick={() => handleSelectEngine('auto')}
            className={`rounded-lg border px-2.5 py-1 text-[11px] font-semibold ${
              engineChoice === 'auto'
                ? 'border-[#1A365D] bg-[#1A365D] text-white'
                : 'border-slate-300 bg-slate-50 text-slate-700 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-200'
            }`}
          >
            Automático
          </button>
        </div>

        <div className="grid grid-cols-1 gap-2 sm:grid-cols-2">
          {REGISTERED_AI_ENGINES.map((def) => {
            const diskInfo = inferenceStatus?.engines.find((e) => e.id === def.id);
            const isSelected = engineChoice === def.id;
            const badgeStyle =
              def.category === 'realistic'
                ? 'border-sky-200 bg-sky-50 text-sky-900 dark:border-sky-800 dark:bg-sky-950/50 dark:text-sky-200'
                : def.category === '3d'
                  ? 'border-violet-200 bg-violet-50 text-violet-900 dark:border-violet-800 dark:bg-violet-950/50 dark:text-violet-200'
                  : 'border-emerald-200 bg-emerald-50 text-emerald-900 dark:border-emerald-800 dark:bg-emerald-950/50 dark:text-emerald-200';
            const canDownloadDedicated =
              def.id !== 'lama_inpaint' &&
              def.id !== 'lcm_tiny_sd' &&
              diskInfo &&
              !diskInfo.dedicatedWeightsReady;

            return (
              <div
                key={def.id}
                role="button"
                tabIndex={0}
                onClick={() => handleSelectEngine(def.id)}
                onKeyDown={(e) => {
                  if (e.key === 'Enter' || e.key === ' ') {
                    e.preventDefault();
                    handleSelectEngine(def.id);
                  }
                }}
                className={`cursor-pointer rounded-xl border p-2.5 text-left transition ${
                  isSelected
                    ? 'border-[#1A365D] bg-[#D9E6F5]/45 ring-1 ring-[#1A365D] dark:border-sky-400 dark:bg-sky-950/40 dark:ring-sky-400'
                    : 'border-slate-200 bg-slate-50/70 hover:border-slate-400 dark:border-slate-700 dark:bg-slate-950/50 dark:hover:border-slate-500'
                }`}
              >
                <div className="flex items-start justify-between gap-2">
                  <div>
                    <p className="text-xs font-bold text-slate-900 dark:text-slate-100">
                      {def.name}
                    </p>
                    <span
                      className={`mt-1 inline-block rounded border px-1.5 py-0.5 text-[10px] font-semibold ${badgeStyle}`}
                    >
                      {def.definition}
                    </span>
                  </div>
                  <span className="shrink-0 rounded border border-slate-200 bg-white px-1.5 py-0.5 text-[9px] font-medium text-slate-600 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-300">
                    {diskInfo?.executionModeLabel ?? 'CPU Pronto'}
                  </span>
                </div>

                <p className="mt-1.5 text-[11px] leading-snug text-slate-600 dark:text-slate-300">
                  {def.shortDescription}
                </p>

                <div className="mt-2 flex items-center justify-between gap-2 text-[10px] text-slate-500 dark:text-slate-400">
                  <span>{def.sourceRepo}</span>
                  {canDownloadDedicated && (
                    <button
                      type="button"
                      disabled={downloadingEngineId !== null}
                      onClick={(e) => {
                        e.stopPropagation();
                        void handleDownloadDedicatedWeights(def.id);
                      }}
                      className="inline-flex items-center gap-1 rounded border border-[#1A365D]/40 bg-white px-1.5 py-0.5 font-semibold text-[#1A365D] hover:bg-[#1A365D] hover:text-white disabled:opacity-50 dark:border-sky-600 dark:bg-slate-900 dark:text-sky-300"
                    >
                      {downloadingEngineId === def.id ? (
                        <>
                          <Loader2 className="h-3 w-3 animate-spin" />
                          Baixando...
                        </>
                      ) : (
                        <>
                          <Download className="h-3 w-3" />
                          Baixar Offline
                        </>
                      )}
                    </button>
                  )}
                </div>
              </div>
            );
          })}
        </div>
      </div>

      <button
        type="button"
        onClick={() => setShowParams(!showParams)}
        className="flex w-full items-center justify-between rounded-xl border border-slate-200 bg-white px-3 py-2 text-xs font-medium text-slate-700 dark:border-slate-800 dark:bg-slate-900 dark:text-slate-200"
      >
        <span>
          Parâmetros (motor {engineChoice}, steps {steps}, CFG {cfg}, denoise {denoiseStrength}, seed {seed})
        </span>
        {paramsOpen ? <ChevronUp className="h-4 w-4" /> : <ChevronDown className="h-4 w-4" />}
      </button>

      {paramsOpen && (
        <div className="space-y-2 rounded-xl border border-slate-200 bg-white p-3 text-xs dark:border-slate-800 dark:bg-slate-900">
          <div className="flex items-center justify-between gap-2">
            <span className="text-[11px] text-slate-600 dark:text-slate-300">Motor Local ONNX:</span>
            <select
              value={engineChoice}
              onChange={(e) => handleSelectEngine(e.target.value as InferenceEngineId)}
              className="rounded border border-slate-300 bg-white px-2 py-1 text-[11px] dark:border-slate-700 dark:bg-slate-950"
            >
              <option value="auto">Automático (LaMa remoção / epiCRealism criação)</option>
              {REGISTERED_AI_ENGINES.map((eng) => (
                <option key={eng.id} value={eng.id}>
                  {eng.name} ({eng.definition})
                </option>
              ))}
            </select>
          </div>
          <div className="grid grid-cols-2 gap-2">
            <label className="block">
              <span className="text-[11px] text-slate-500">Steps ({steps})</span>
              <input
                type="range"
                min={2}
                max={8}
                value={steps}
                onChange={(e) => setSteps(Number(e.target.value))}
                className="w-full accent-[#1A365D]"
              />
            </label>
            <label className="block">
              <span className="text-[11px] text-slate-500">CFG ({cfg.toFixed(1)})</span>
              <input
                type="range"
                min={1}
                max={12}
                step={0.5}
                value={cfg}
                onChange={(e) => setCfg(Number(e.target.value))}
                className="w-full accent-[#1A365D]"
              />
            </label>
          </div>

          <div className="grid grid-cols-2 gap-2">
            <label className="block">
              <span className="text-[11px] text-slate-500">
                Denoise ({denoiseStrength.toFixed(2)})
              </span>
              <input
                type="range"
                min={0.2}
                max={1.0}
                step={0.05}
                value={denoiseStrength}
                onChange={(e) => setDenoiseStrength(Number(e.target.value))}
                className="w-full accent-[#1A365D]"
              />
            </label>
            <label className="block">
              <span className="text-[11px] text-slate-500">Seed</span>
              <input
                type="number"
                value={seed}
                onChange={(e) => setSeed(Number(e.target.value) || 42)}
                className="mt-0.5 w-full rounded-lg border border-slate-300 bg-white px-2 py-1 text-xs dark:border-slate-700 dark:bg-slate-950"
              />
            </label>
          </div>

          <div className="flex items-center justify-between pt-1">
            <span>Proporção / Scheduler</span>
            <div className="flex gap-1">
              {(['1:1', '4:3', '16:9'] as const).map((r) => (
                <button
                  key={r}
                  type="button"
                  onClick={() => setAspectRatio(r)}
                  className={`rounded border px-2 py-0.5 text-[11px] ${
                    aspectRatio === r
                      ? 'border-[#1A365D] bg-[#1A365D] text-white'
                      : 'border-slate-300 dark:border-slate-700'
                  }`}
                >
                  {r}
                </button>
              ))}
              <select
                value={scheduler}
                onChange={(e) => setScheduler(e.target.value)}
                className="rounded border border-slate-300 bg-white px-1.5 py-0.5 text-[11px] dark:border-slate-700 dark:bg-slate-950"
              >
                <option value="lcm">lcm</option>
                <option value="dpm++">dpm++</option>
                <option value="euler_a">euler_a</option>
              </select>
            </div>
          </div>
        </div>
      )}

      {isGenerating && (
        <div className="h-2 w-full overflow-hidden rounded-full bg-slate-200 dark:bg-slate-800">
          <div
            className="h-full bg-[#1A365D] transition-all duration-150 dark:bg-sky-400"
            style={{ width: `${Math.round(progressFraction * 100)}%` }}
          />
        </div>
      )}

      <button
        type="button"
        disabled={isGenerating || (mode !== 'TXT2IMG' && !importedImage)}
        onClick={() => void handleRunFirstAi()}
        className="flex w-full items-center justify-center gap-2 rounded-xl bg-[#1A365D] py-2.5 text-xs font-semibold text-white disabled:opacity-45"
      >
        {isGenerating ? (
          <>
            <Loader2 className="h-4 w-4 animate-spin" />
            Executando Rede Neural Local...
          </>
        ) : (
          <>
            <Sparkles className="h-4 w-4" />
            Gerar imagem com 1ª IA (ONNX Local/Grátis)
          </>
        )}
      </button>

      {pass1Url && (
        <div className="space-y-2.5 rounded-xl border border-slate-200 bg-white p-3 dark:border-slate-800 dark:bg-slate-900">
          <div className="grid grid-cols-4 gap-1">
            {(
              [
                'Resultado',
                'Original',
                'Lado a lado',
                ...(pass2Url ? (['1ª vs 2ª IA'] as const) : []),
              ] as const
            ).map((cm) => (
              <button
                key={cm}
                type="button"
                onClick={() => setCompareMode(cm)}
                className={`rounded-lg py-1 text-[10px] font-semibold ${
                  compareMode === cm
                    ? 'bg-[#1A365D] text-white'
                    : 'bg-slate-100 text-slate-600 dark:bg-slate-800 dark:text-slate-300'
                }`}
              >
                {cm}
              </button>
            ))}
          </div>

          {compareMode === '1ª vs 2ª IA' && pass2Url ? (
            <div className="grid grid-cols-2 gap-2">
              <div>
                <p className="mb-1 text-[10px] font-semibold text-slate-500">1ª IA (Base)</p>
                <img
                  src={pass1Url}
                  alt="1ª IA"
                  className="h-40 w-full rounded-lg border border-slate-200 bg-slate-950 object-contain dark:border-slate-700"
                />
              </div>
              <div>
                <p className="mb-1 text-[10px] font-semibold text-[#1A365D] dark:text-sky-300">
                  2ª IA (Refeita)
                </p>
                <img
                  src={pass2Url}
                  alt="2ª IA"
                  className="h-40 w-full rounded-lg border border-[#1A365D]/40 bg-slate-950 object-contain"
                />
              </div>
            </div>
          ) : compareMode === 'Lado a lado' && importedImage ? (
            <div className="grid grid-cols-2 gap-2">
              <div>
                <p className="mb-1 text-[10px] font-semibold text-slate-500">Original</p>
                <img
                  src={importedImage.dataUrl}
                  alt="Original"
                  className="h-40 w-full rounded-lg border border-slate-200 bg-slate-950 object-contain dark:border-slate-700"
                />
              </div>
              <div>
                <p className="mb-1 text-[10px] font-semibold text-[#1A365D] dark:text-sky-300">
                  {pass2Url ? '2ª IA' : '1ª IA'}
                </p>
                <img
                  src={activeResultUrl || pass1Url}
                  alt="Resultado"
                  className="h-40 w-full rounded-lg border border-[#1A365D]/40 bg-slate-950 object-contain"
                />
              </div>
            </div>
          ) : (
            <img
              src={compareMode === 'Original' && importedImage ? importedImage.dataUrl : activeResultUrl || pass1Url}
              alt="Resultado da geração"
              className="max-h-[240px] w-full rounded-lg border border-slate-200 bg-slate-950 object-contain dark:border-slate-700"
            />
          )}

          {statsSummary && (
            <p className="text-[11px] font-medium text-[#1A365D] dark:text-sky-300">
              {statsSummary}
            </p>
          )}
          {resultNotes && (
            <p className="text-[11px] text-slate-600 dark:text-slate-300">{resultNotes}</p>
          )}

          {/* Decisão pós-geração pedida pelo usuário: passar a imagem gerada + mesmos prompts para Outra IA refazer ou não */}
          <div className="rounded-xl border border-sky-200 bg-sky-50/70 p-2.5 dark:border-sky-800/60 dark:bg-sky-950/30">
            <p className="text-[11px] font-bold text-slate-900 dark:text-slate-100">
              {pass2Url
                ? '2ª IA aplicada com os mesmos prompts!'
                : 'Deseja passar esta imagem para Outra IA (com os mesmos prompts)?'}
            </p>
            <p className="mt-0.5 text-[10px] text-slate-600 dark:text-slate-300">
              Re-executa a reconstrução de detalhes e iluminação sobre a imagem gerada mantendo os mesmos prompts positivo e negativo.
            </p>
            <div className="mt-2 grid grid-cols-2 gap-1.5">
              <button
                type="button"
                disabled={isGenerating}
                onClick={() => void handlePassToSecondAi()}
                className="flex items-center justify-center gap-1 rounded-lg bg-[#1A365D] px-2 py-2 text-[11px] font-semibold text-white disabled:opacity-50"
              >
                <RefreshCw className="h-3.5 w-3.5" />
                {pass2Url ? 'Refazer na 2ª IA' : 'Passar para 2ª IA'}
              </button>
              <button
                type="button"
                onClick={() => {
                  onActionNotice('Resultado mantido sem nova passagem. Você pode baixar ou enviar ao Editor.');
                }}
                className="flex items-center justify-center gap-1 rounded-lg border border-slate-300 bg-white px-2 py-2 text-[11px] font-semibold text-slate-700 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-200"
              >
                <Check className="h-3.5 w-3.5" />
                Não, manter assim
              </button>
            </div>
          </div>

          <div className="grid grid-cols-2 gap-2">
            <button
              type="button"
              onClick={handleDownloadResult}
              className="flex items-center justify-center gap-1 rounded-xl border border-slate-300 py-2 text-xs font-medium text-slate-700 dark:border-slate-700 dark:text-slate-200"
            >
              <Download className="h-3.5 w-3.5" />
              Baixar PNG
            </button>
            <button
              type="button"
              onClick={() => {
                if (!activeResultUrl) return;
                onGenerationCompleted(
                  {
                    id: `apply_${Date.now()}`,
                    createdAtIso: new Date().toLocaleTimeString('pt-BR'),
                    mode,
                    positivePrompt,
                    negativePrompt,
                    modelUsed: pass2Url ? '2ª IA Local (Aplicada)' : '1ª IA Local (Aplicada)',
                    restrictionProfile: restrictionProfile.id,
                    resultImageUrl: activeResultUrl,
                  },
                  true
                );
                onNavigate('image_editor');
              }}
              className="flex items-center justify-center gap-1 rounded-xl bg-slate-200/90 py-2 text-xs font-semibold text-slate-800 dark:bg-slate-800 dark:text-slate-100"
            >
              <ArrowRight className="h-3.5 w-3.5" />
              Enviar ao Editor
            </button>
          </div>
        </div>
      )}
    </div>
  );
};

interface PromptStudioViewProps extends CommonViewProps {
  positivePrompt: string;
  negativePrompt: string;
  onPositiveChange: (val: string) => void;
  onNegativeChange: (val: string) => void;
  onDirtyChange?: (dirty: boolean) => void;
}

export const PromptStudioView: React.FC<PromptStudioViewProps> = ({
  positivePrompt,
  negativePrompt,
  onPositiveChange,
  onNegativeChange,
  onNavigate,
  onActionNotice,
  onDirtyChange,
}) => {
  const [selectedSpan, setSelectedSpan] = useState('selecione um trecho no campo positivo');
  const [weight, setWeight] = useState(1.2);
  const [undoStack, setUndoStack] = useState<string[]>([]);

  const handlePositiveEdit = (val: string) => {
    setUndoStack((prev) => [...prev.slice(-9), positivePrompt]);
    onPositiveChange(val);
    onDirtyChange?.(val.trim().length > 0 || negativePrompt.trim().length > 0);
  };

  const handleSelectionCapture = (e: React.SyntheticEvent<HTMLTextAreaElement>) => {
    const el = e.currentTarget;
    const picked = el.value.slice(el.selectionStart, el.selectionEnd).trim();
    if (picked) {
      setSelectedSpan(picked);
    }
  };

  const applyWeightToSpan = () => {
    if (!selectedSpan || selectedSpan.startsWith('selecione um trecho')) {
      onActionNotice('Selecione uma palavra ou trecho no prompt positivo primeiro.');
      return;
    }
    const weightedToken = weight === 1.0 ? selectedSpan : `(${selectedSpan}:${weight.toFixed(1)})`;
    const updated = positivePrompt.includes(selectedSpan)
      ? positivePrompt.replace(selectedSpan, weightedToken)
      : `${positivePrompt.trim()} ${weightedToken}`.trim();
    handlePositiveEdit(updated);
    onActionNotice(`Peso aplicado: ${weightedToken}`);
  };

  return (
    <div className="space-y-3">
      <StatusStrip detail="Prompt Studio e pesos sincronizados" />

      <div>
        <label className="mb-1 block text-xs font-medium text-slate-700 dark:text-slate-300">
          Prompt positivo (selecione um trecho para ajustar o peso)
        </label>
        <textarea
          rows={3}
          value={positivePrompt}
          onChange={(e) => handlePositiveEdit(e.target.value)}
          onSelect={handleSelectionCapture}
          placeholder="Ex.: iluminação de estúdio, detalhes nítidos, cores cinematográficas"
          className="w-full rounded-xl border border-slate-300 bg-white p-2.5 text-xs text-slate-900 focus:border-[#1A365D] focus:outline-none dark:border-slate-700 dark:bg-slate-900 dark:text-slate-100"
        />
      </div>

      <div>
        <label className="mb-1 block text-xs font-medium text-slate-700 dark:text-slate-300">
          Prompt negativo
        </label>
        <textarea
          rows={2}
          value={negativePrompt}
          onChange={(e) => {
            onNegativeChange(e.target.value);
            onDirtyChange?.(true);
          }}
          placeholder="Ex.: borrado, baixa resolução, artefatos"
          className="w-full rounded-xl border border-slate-300 bg-white p-2.5 text-xs text-slate-900 focus:border-[#1A365D] focus:outline-none dark:border-slate-700 dark:bg-slate-900 dark:text-slate-100"
        />
      </div>

      <div className="grid grid-cols-2 gap-2">
        <button
          type="button"
          disabled={undoStack.length === 0}
          onClick={() => {
            const last = undoStack[undoStack.length - 1];
            if (last !== undefined) {
              setUndoStack((s) => s.slice(0, -1));
              onPositiveChange(last);
            }
          }}
          className="flex items-center justify-center gap-1 rounded-xl border border-slate-300 py-2 text-xs text-slate-700 disabled:opacity-40 dark:border-slate-700 dark:text-slate-200"
        >
          <Undo2 className="h-3.5 w-3.5" />
          Desfazer
        </button>
        <button
          type="button"
          onClick={() => {
            onDirtyChange?.(false);
            onActionNotice('Prompt salvo e pronto para geração.');
            onNavigate('generation');
          }}
          className="rounded-xl bg-[#1A365D] py-2 text-xs font-semibold text-white"
        >
          Salvar e usar na Geração
        </button>
      </div>

      <div className="rounded-xl border border-slate-200 bg-white p-3 dark:border-slate-800 dark:bg-slate-900">
        <p className="text-xs font-semibold text-slate-900 dark:text-slate-100">
          Editor visual de peso (1.0 = neutro, &gt;1.0 reforça, &lt;1.0 reduz)
        </p>
        <p className="mt-1 text-xs font-medium text-[#1A365D] dark:text-sky-300">
          Trecho: {selectedSpan} • Peso: {weight.toFixed(1)}
        </p>
        <div className="mt-2.5 flex items-center gap-1.5">
          <button
            type="button"
            onClick={() => setWeight((w) => Math.max(0.1, Number((w - 0.1).toFixed(1))))}
            className="rounded-lg border border-slate-300 px-3 py-1.5 text-sm font-semibold text-slate-700 dark:border-slate-700 dark:text-slate-200"
          >
            −
          </button>
          <input
            type="number"
            min={0.1}
            max={2.0}
            step={0.1}
            value={weight}
            onChange={(e) => setWeight(Math.max(0.1, Math.min(2.0, Number(e.target.value) || 1.0)))}
            className="w-16 rounded-lg border border-slate-300 bg-white px-2 py-1.5 text-center text-xs dark:border-slate-700 dark:bg-slate-950"
          />
          <button
            type="button"
            onClick={() => setWeight((w) => Math.min(2.0, Number((w + 0.1).toFixed(1))))}
            className="rounded-lg border border-slate-300 px-3 py-1.5 text-sm font-semibold text-slate-700 dark:border-slate-700 dark:text-slate-200"
          >
            +
          </button>
          <button
            type="button"
            onClick={applyWeightToSpan}
            className="flex-1 rounded-lg bg-[#1A365D] py-1.5 text-xs font-medium text-white"
          >
            Aplicar peso
          </button>
        </div>
      </div>
    </div>
  );
};
