import React, { useCallback, useEffect, useRef, useState } from 'react';
import {
  ArrowLeft,
  Calendar,
  Car,
  Check,
  CheckCircle2,
  ChevronRight,
  ClipboardList,
  ClipboardPaste,
  Code2,
  Copy,
  Cpu,
  Database,
  Download,
  Eye,
  EyeOff,
  FilePlus2,
  Heart,
  ImagePlus,
  Loader2,
  Lock,
  MessageSquare,
  Redo2,
  RotateCcw,
  Save,
  Search,
  Shield,
  Sliders,
  Sparkles,
  Trash2,
  Undo2,
  Unlock,
} from 'lucide-react';
import heroShowroomImg from '../assets/images/hero_showroom_cars_1796379780522.jpg';
import {
  CatalogClassificationGroup,
  CatalogItemDetail,
  GenerationHistoryEntry,
  RestrictionProfileConfig,
  RestrictionRuleItem,
  ScreenRoute,
  StoreBackupEntry,
  StoreUiPreferences,
  VehicleCategory,
  VehicleListing,
  VehicleRequestItem,
} from './PhonePreviewTypes';
import { importImageFileToCanvas } from './imageProcessingWeb';
import { StatusStrip } from './ScreenCatalogViews';
import { openWebDiagnosticsHistory, reportWebDiagnosticError } from '../engine/diagnosticsBus';
import {
  buildAdminAuthHeaders,
  ControlCenterModuleArea,
  fetchControlCenterAuthStatus,
  fetchControlCenterModules,
  isCentralRestrictionsCatalogItem,
  loginControlCenterAdmin,
  logoutControlCenterAdmin,
  RestrictionsAdminAuthStatus,
  rollbackControlCenterModule,
  saveControlCenterModule,
  setupControlCenterAdmin,
} from '../engine/restrictionsAccessGuard';

interface CommonViewProps {
  onNavigate: (route: ScreenRoute) => void;
  onActionNotice: (msg: string | null) => void;
}

const VehiclePhotoFrame: React.FC<{
  src?: string;
  alt: string;
  category: string;
  aspectClass?: string;
}> = ({ src, alt, category, aspectClass = 'aspect-[4/3]' }) => {
  const [failed, setFailed] = useState(false);

  if (!src || failed) {
    return (
      <div
        className={`flex ${aspectClass} w-full flex-col items-center justify-center rounded-xl bg-gradient-to-br from-slate-200 via-slate-100 to-slate-200 text-slate-500 dark:from-slate-800 dark:via-slate-900 dark:to-slate-800 dark:text-slate-400`}
      >
        <Car className="h-9 w-9 opacity-60" />
        <span className="mt-2 text-xs font-medium">{category}</span>
      </div>
    );
  }

  return (
    <div className={`${aspectClass} w-full overflow-hidden rounded-xl bg-slate-100 dark:bg-slate-800`}>
      <img
        src={src}
        alt={alt}
        referrerPolicy="no-referrer"
        onError={() => setFailed(true)}
        className="h-full w-full object-cover transition-transform duration-300 group-hover:scale-[1.02]"
      />
    </div>
  );
};

interface VehicleHomeViewProps extends CommonViewProps {
  vehicles: VehicleListing[];
  storePrefs: StoreUiPreferences;
  selectedKindFilter: 'Todos' | 'Carros' | 'Motos';
  onSelectKindFilter: (k: 'Todos' | 'Carros' | 'Motos') => void;
  onSelectVehicle: (id: string) => void;
  onToggleFavorite: (id: string) => void;
  onReserveVehicle: (vehicle: VehicleListing, option: string) => void;
}

export const VehicleHomeView: React.FC<VehicleHomeViewProps> = ({
  vehicles,
  storePrefs,
  selectedKindFilter,
  onSelectKindFilter,
  onSelectVehicle,
  onToggleFavorite,
  onReserveVehicle,
  onNavigate,
}) => {
  const [selectedCategory, setSelectedCategory] = useState<VehicleCategory>('Todos');

  const activeFilter: VehicleCategory =
    selectedCategory !== 'Todos' ? selectedCategory : selectedKindFilter;

  const filteredList = vehicles.filter((v) => {
    if (activeFilter === 'Carros') return v.vehicleKind === 'Carro';
    if (activeFilter === 'Motos') return v.vehicleKind === 'Moto';
    if (activeFilter !== 'Todos') return v.category === activeFilter;
    return true;
  });

  const categories: VehicleCategory[] = [
    'Todos',
    'Carros',
    'Motos',
    'SUV',
    'Sedan',
    'Picape',
    'Moto Esportiva',
    'Moto Trail',
  ];

  return (
    <div className="space-y-10">
      {storePrefs.highlightFeaturedBanner && (
        <section className="grid grid-cols-1 items-stretch overflow-hidden rounded-2xl border border-slate-200/80 bg-white shadow-sm dark:border-slate-800 dark:bg-slate-900 lg:grid-cols-12">
          <div className="flex flex-col justify-center p-6 sm:p-10 lg:col-span-5">
            <p className="text-xs font-medium tracking-wide text-slate-500 dark:text-slate-400">
              Showroom Multimarcas · Carros &amp; Motos
            </p>
            <h1 className="mt-3 text-balance text-3xl font-bold tracking-tight text-slate-900 dark:text-white sm:text-4xl">
              {storePrefs.storeTagline}
            </h1>
            <p className="mt-4 text-sm leading-relaxed text-slate-600 dark:text-slate-300 sm:text-base">
              Vitrine selecionada de automóveis e motocicletas com histórico verificado, opções de compra transparentes e atendimento presencial.
            </p>

            <div className="mt-7 flex flex-wrap items-center gap-3">
              <button
                type="button"
                onClick={() => onNavigate('vehicle_catalog')}
                className="whitespace-nowrap rounded-xl bg-slate-900 px-6 py-3 text-sm font-semibold text-white transition hover:bg-slate-800 dark:bg-sky-500 dark:text-slate-950 dark:hover:bg-sky-400"
              >
                Explorar catálogo completo
              </button>
              <button
                type="button"
                onClick={() => onNavigate('vehicle_contact')}
                className="whitespace-nowrap rounded-xl border border-slate-300 bg-white px-5 py-3 text-sm font-medium text-slate-700 transition hover:bg-slate-50 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-200 dark:hover:bg-slate-800"
              >
                Falar com um de nossos atendentes
              </button>
            </div>
          </div>

          <div className="relative min-h-[260px] bg-slate-900 lg:col-span-7 lg:min-h-[380px]">
            <img
              src={heroShowroomImg}
              alt="Showroom de carros e motos"
              referrerPolicy="no-referrer"
              className="h-full w-full object-cover"
            />
            <div className="pointer-events-none absolute inset-0 bg-gradient-to-t from-black/55 via-black/15 to-transparent lg:bg-gradient-to-r lg:from-black/30 lg:via-transparent lg:to-transparent" />
          </div>
        </section>
      )}

      <section className="space-y-6">
        <div className="flex flex-col justify-between gap-4 border-b border-slate-200 pb-4 dark:border-slate-800 sm:flex-row sm:items-end">
          <div>
            <h2 className="text-2xl font-bold tracking-tight text-slate-900 dark:text-white">
              Vitrine de Veículos
            </h2>
            <p className="mt-1 text-sm text-slate-500 dark:text-slate-400">
              Escolha entre carros e motocicletas disponíveis para visita e reserva imediata
            </p>
          </div>

          <div className="flex flex-wrap items-center gap-1.5 rounded-xl bg-slate-100 p-1 dark:bg-slate-900">
            {categories.map((cat) => {
              const active = activeFilter === cat;
              return (
                <button
                  key={cat}
                  type="button"
                  onClick={() => {
                    setSelectedCategory(cat);
                    if (cat === 'Carros' || cat === 'Motos' || cat === 'Todos') {
                      onSelectKindFilter(cat);
                    }
                  }}
                  className={`shrink-0 whitespace-nowrap rounded-lg px-3 py-1.5 text-xs font-medium transition ${
                    active
                      ? 'bg-white text-slate-900 shadow-xs dark:bg-slate-800 dark:text-white'
                      : 'text-slate-600 hover:text-slate-900 dark:text-slate-400 dark:hover:text-slate-100'
                  }`}
                >
                  {cat}
                </button>
              );
            })}
          </div>
        </div>

        <div className="grid grid-cols-1 gap-6 sm:grid-cols-2 lg:grid-cols-3">
          {filteredList.map((v) => (
            <article
              key={v.id}
              className="group flex flex-col overflow-hidden rounded-2xl border border-slate-200/90 bg-white p-4 transition-all duration-200 hover:-translate-y-0.5 hover:shadow-md dark:border-slate-800 dark:bg-slate-900"
            >
              <div className="relative">
                <VehiclePhotoFrame
                  src={v.photos[0]}
                  alt={`${v.brand} ${v.model}`}
                  category={v.category}
                />
                <button
                  type="button"
                  onClick={() => onToggleFavorite(v.id)}
                  aria-label="Favoritar veículo"
                  className="absolute right-3 top-3 rounded-full bg-white/90 p-2 text-slate-500 shadow-xs backdrop-blur-xs transition hover:text-rose-500 dark:bg-slate-900/90 dark:text-slate-300"
                >
                  <Heart
                    className={`h-4 w-4 ${v.isFavorite ? 'fill-rose-500 text-rose-500' : ''}`}
                  />
                </button>
              </div>

              <div className="mt-4 flex-1">
                <p className="text-xs font-medium text-slate-500 dark:text-slate-400">
                  {v.vehicleKind} · {v.category} · {v.year}
                </p>
                <h3 className="mt-1 text-lg font-semibold text-slate-900 dark:text-white">
                  {v.brand} {v.model}
                </h3>
                <p className="mt-1 text-xs text-slate-500 dark:text-slate-400">
                  {v.fuelAndTransmission}
                  {storePrefs.showMileageInCards ? ` · ${v.mileageKm}` : ''}
                </p>
              </div>

              <div className="mt-4 border-t border-slate-100 pt-4 dark:border-slate-800">
                <div className="flex items-baseline justify-between gap-2">
                  <span className="font-mono text-lg font-bold tabular-nums text-slate-900 dark:text-sky-300">
                    {v.priceDisplay}
                  </span>
                  <span className="text-xs text-slate-500 dark:text-slate-400">
                    {v.colorName}
                  </span>
                </div>

                <div className="mt-3 grid grid-cols-2 gap-2">
                  <button
                    type="button"
                    onClick={() => {
                      onSelectVehicle(v.id);
                      onNavigate('vehicle_details');
                    }}
                    className="whitespace-nowrap rounded-xl border border-slate-300 bg-white px-3 py-2 text-xs font-semibold text-slate-700 transition hover:bg-slate-50 dark:border-slate-700 dark:bg-slate-950 dark:text-slate-200 dark:hover:bg-slate-800"
                  >
                    Ver detalhes
                  </button>
                  <button
                    type="button"
                    onClick={() => onReserveVehicle(v, 'Reserva presencial')}
                    className="whitespace-nowrap rounded-xl bg-slate-900 px-3 py-2 text-xs font-semibold text-white transition hover:bg-slate-800 dark:bg-sky-500 dark:text-slate-950 dark:hover:bg-sky-400"
                  >
                    Opções de compra
                  </button>
                </div>
              </div>
            </article>
          ))}
        </div>
      </section>
    </div>
  );
};

interface VehicleCatalogViewProps extends CommonViewProps {
  vehicles: VehicleListing[];
  storePrefs: StoreUiPreferences;
  favoriteOnly: boolean;
  initialCategory?: VehicleCategory;
  onFavoriteOnlyChange: (val: boolean) => void;
  onSelectVehicle: (id: string) => void;
  onToggleFavorite: (id: string) => void;
}

export const VehicleCatalogView: React.FC<VehicleCatalogViewProps> = ({
  vehicles,
  storePrefs,
  favoriteOnly,
  initialCategory = 'Todos',
  onFavoriteOnlyChange,
  onSelectVehicle,
  onToggleFavorite,
  onNavigate,
}) => {
  const [query, setQuery] = useState('');
  const [category, setCategory] = useState<VehicleCategory>(initialCategory);

  useEffect(() => {
    setCategory(initialCategory);
  }, [initialCategory]);

  const filtered = vehicles.filter((v) => {
    if (category === 'Carros' && v.vehicleKind !== 'Carro') return false;
    if (category === 'Motos' && v.vehicleKind !== 'Moto') return false;
    if (
      category !== 'Todos' &&
      category !== 'Carros' &&
      category !== 'Motos' &&
      v.category !== category
    ) {
      return false;
    }
    if (favoriteOnly && !v.isFavorite) return false;
    if (query.trim()) {
      const q = query.trim().toLowerCase();
      return `${v.brand} ${v.model} ${v.year} ${v.category} ${v.vehicleKind}`
        .toLowerCase()
        .includes(q);
    }
    return true;
  });

  return (
    <div className="space-y-6">
      <div className="flex flex-col justify-between gap-4 sm:flex-row sm:items-center">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900 dark:text-white">
            Catálogo Completo — Carros &amp; Motos
          </h1>
          <p className="mt-1 text-sm text-slate-500 dark:text-slate-400">
            {filtered.length} veículo(s) encontrado(s) no estoque da loja
          </p>
        </div>

        <div className="flex gap-2 sm:w-96">
          <div className="relative flex-1">
            <Search className="absolute left-3 top-2.5 h-4 w-4 text-slate-400" />
            <input
              type="text"
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              placeholder="Buscar marca, modelo ou ano..."
              className="w-full rounded-xl border border-slate-300 bg-white py-2 pl-9 pr-3 text-sm text-slate-900 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-100"
            />
          </div>
          <button
            type="button"
            onClick={() => onFavoriteOnlyChange(!favoriteOnly)}
            className={`flex shrink-0 items-center gap-1.5 whitespace-nowrap rounded-xl border px-3.5 py-2 text-xs font-semibold ${
              favoriteOnly
                ? 'border-rose-500 bg-rose-50 text-rose-700 dark:bg-rose-950/40 dark:text-rose-200'
                : 'border-slate-300 bg-white text-slate-700 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-200'
            }`}
          >
            <Heart className={`h-3.5 w-3.5 ${favoriteOnly ? 'fill-rose-500 text-rose-500' : ''}`} />
            Favoritos
          </button>
        </div>
      </div>

      <div className="flex flex-wrap gap-1.5 rounded-xl bg-slate-100 p-1 dark:bg-slate-900">
        {(
          [
            'Todos',
            'Carros',
            'Motos',
            'SUV',
            'Sedan',
            'Picape',
            'Moto Esportiva',
            'Moto Trail',
          ] as VehicleCategory[]
        ).map((cat) => (
          <button
            key={cat}
            type="button"
            onClick={() => setCategory(cat)}
            className={`shrink-0 whitespace-nowrap rounded-lg px-3 py-1.5 text-xs font-medium transition ${
              category === cat
                ? 'bg-white text-slate-900 shadow-xs dark:bg-slate-800 dark:text-white'
                : 'text-slate-600 hover:text-slate-900 dark:text-slate-400 dark:hover:text-slate-100'
            }`}
          >
            {cat}
          </button>
        ))}
      </div>

      {filtered.length === 0 ? (
        <div className="rounded-2xl border border-slate-200 bg-white p-8 text-center text-sm text-slate-500 dark:border-slate-800 dark:bg-slate-900 dark:text-slate-400">
          Nenhum carro ou moto encontrado com os filtros selecionados.
        </div>
      ) : (
        <div className="grid grid-cols-1 gap-6 sm:grid-cols-2 lg:grid-cols-3">
          {filtered.map((v) => (
            <article
              key={v.id}
              className="group flex flex-col overflow-hidden rounded-2xl border border-slate-200/90 bg-white p-4 transition-all duration-200 hover:-translate-y-0.5 hover:shadow-md dark:border-slate-800 dark:bg-slate-900"
            >
              <div className="relative">
                <VehiclePhotoFrame
                  src={v.photos[0]}
                  alt={`${v.brand} ${v.model}`}
                  category={v.category}
                />
                <button
                  type="button"
                  onClick={() => onToggleFavorite(v.id)}
                  className="absolute right-3 top-3 rounded-full bg-white/90 p-2 text-slate-500 shadow-xs dark:bg-slate-900/90 dark:text-slate-300"
                >
                  <Heart
                    className={`h-4 w-4 ${v.isFavorite ? 'fill-rose-500 text-rose-500' : ''}`}
                  />
                </button>
              </div>
              <div className="mt-4 flex-1">
                <p className="text-xs font-medium text-slate-500 dark:text-slate-400">
                  {v.vehicleKind} · {v.category} · {v.year}
                </p>
                <h2 className="mt-1 text-lg font-semibold text-slate-900 dark:text-white">
                  {v.brand} {v.model}
                </h2>
                <p className="mt-1 text-xs text-slate-500 dark:text-slate-400">
                  {v.fuelAndTransmission}
                  {storePrefs.showMileageInCards ? ` · ${v.mileageKm}` : ''}
                </p>
              </div>
              <div className="mt-4 flex items-center justify-between border-t border-slate-100 pt-4 dark:border-slate-800">
                <span className="font-mono text-lg font-bold tabular-nums text-slate-900 dark:text-sky-300">
                  {v.priceDisplay}
                </span>
                <button
                  type="button"
                  onClick={() => {
                    onSelectVehicle(v.id);
                    onNavigate('vehicle_details');
                  }}
                  className="whitespace-nowrap rounded-xl bg-slate-900 px-4 py-2 text-xs font-semibold text-white transition hover:bg-slate-800 dark:bg-sky-500 dark:text-slate-950"
                >
                  Ver detalhes
                </button>
              </div>
            </article>
          ))}
        </div>
      )}
    </div>
  );
};

interface VehicleDetailsViewProps extends CommonViewProps {
  vehicle: VehicleListing;
  onAddVehiclePhoto: (vehicleId: string, photoDataUrl: string) => void;
  onToggleFavorite: (vehicleId: string) => void;
  onSubmitVehicleRequest: (req: Omit<VehicleRequestItem, 'id' | 'createdAtIso'>) => void;
}

export const VehicleDetailsView: React.FC<VehicleDetailsViewProps> = ({
  vehicle,
  onAddVehiclePhoto,
  onToggleFavorite,
  onSubmitVehicleRequest,
  onNavigate,
  onActionNotice,
}) => {
  const fileRef = useRef<HTMLInputElement | null>(null);
  const [activePhotoIndex, setActivePhotoIndex] = useState(0);
  const [isImportingPhoto, setIsImportingPhoto] = useState(false);
  const [selectedPurchaseOption, setSelectedPurchaseOption] = useState(
    vehicle.purchaseOptions?.[0] || 'Compra à vista com laudo cautelar'
  );
  const [requestFormType, setRequestFormType] = useState<
    'Avaliação do veículo' | 'Agendamento de visita' | null
  >(null);
  const [requesterName, setRequesterName] = useState('');
  const [requesterContact, setRequesterContact] = useState('');
  const [requestNotes, setRequestNotes] = useState('');

  useEffect(() => {
    setActivePhotoIndex(0);
    setSelectedPurchaseOption(
      vehicle.purchaseOptions?.[0] || 'Compra à vista com laudo cautelar'
    );
  }, [vehicle.id, vehicle.purchaseOptions]);

  const handlePhotoUpload = async (file: File | undefined) => {
    if (!file) return;
    setIsImportingPhoto(true);
    try {
      const decoded = await importImageFileToCanvas(file, 1400);
      onAddVehiclePhoto(vehicle.id, decoded.dataUrl);
      setActivePhotoIndex(vehicle.photos.length);
      onActionNotice(`Foto adicionada à galeria de ${vehicle.brand} ${vehicle.model}.`);
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Erro ao carregar foto do veículo.';
      reportWebDiagnosticError({
        title: 'Falha ao anexar foto do veículo',
        whereHappened: 'SecondaryModuleViews.tsx -> VehicleDetailsView.handlePhotoUpload',
        moment: `Anexo de imagem para ${vehicle.brand} ${vehicle.model}`,
        whatCaused: msg,
        triggeringCall: `importImageFileToCanvas(${file.name}, 1400)`,
        error: err,
      });
      onActionNotice(msg);
    } finally {
      setIsImportingPhoto(false);
    }
  };

  const handleSendRequest = (e: React.FormEvent) => {
    e.preventDefault();
    if (!requestFormType) return;
    if (!requesterName.trim() || !requesterContact.trim()) {
      onActionNotice('Informe seu nome e contato de retorno para enviar.');
      return;
    }
    onSubmitVehicleRequest({
      type: requestFormType,
      vehicleHeadline: `${vehicle.brand} ${vehicle.model} (${vehicle.year})`,
      requesterName: requesterName.trim(),
      requesterContact: requesterContact.trim(),
      details: requestNotes.trim() || `Modalidade: ${selectedPurchaseOption}`,
    });
    setRequestFormType(null);
    setRequesterName('');
    setRequesterContact('');
    setRequestNotes('');
    onActionNotice(`${requestFormType} registrada na área de Atendimento.`);
  };

  const currentPhoto = vehicle.photos[activePhotoIndex];
  const purchaseChoices = vehicle.purchaseOptions ?? [
    'Compra à vista com entrega programada',
    'Reserva presencial com sinal reembolsável',
    'Veículo usado na troca (sujeito à avaliação)',
  ];

  return (
    <div className="space-y-6">
      <input
        ref={fileRef}
        type="file"
        accept="image/jpeg,image/png,image/webp,image/*"
        className="hidden"
        onChange={(e) => {
          const picked = e.target.files?.[0];
          e.target.value = '';
          void handlePhotoUpload(picked);
        }}
      />

      <button
        type="button"
        onClick={() => onNavigate('vehicle_catalog')}
        className="inline-flex items-center gap-1.5 text-sm font-medium text-slate-600 hover:text-slate-900 dark:text-slate-300 dark:hover:text-white"
      >
        <ArrowLeft className="h-4 w-4" />
        Voltar ao catálogo
      </button>

      <div className="grid grid-cols-1 gap-8 lg:grid-cols-12">
        {/* Galeria à esquerda */}
        <div className="space-y-4 lg:col-span-7">
          <div className="overflow-hidden rounded-2xl border border-slate-200 bg-white p-3 dark:border-slate-800 dark:bg-slate-900">
            <VehiclePhotoFrame
              src={currentPhoto}
              alt={`${vehicle.brand} ${vehicle.model}`}
              category={vehicle.category}
              aspectClass="aspect-[16/10]"
            />

            <div className="mt-3 flex items-center justify-between gap-2">
              <div className="flex gap-2 overflow-x-auto">
                {vehicle.photos.map((photo, idx) => (
                  <button
                    key={idx}
                    type="button"
                    onClick={() => setActivePhotoIndex(idx)}
                    className={`h-14 w-20 shrink-0 overflow-hidden rounded-xl border-2 ${
                      idx === activePhotoIndex
                        ? 'border-slate-900 dark:border-sky-400'
                        : 'border-transparent'
                    }`}
                  >
                    <img src={photo} alt={`Foto ${idx + 1}`} className="h-full w-full object-cover" />
                  </button>
                ))}
              </div>

              <button
                type="button"
                disabled={isImportingPhoto}
                onClick={() => fileRef.current?.click()}
                className="flex shrink-0 items-center gap-1.5 rounded-xl border border-slate-300 px-3 py-2 text-xs font-medium text-slate-700 hover:bg-slate-50 dark:border-slate-700 dark:text-slate-200"
              >
                {isImportingPhoto ? (
                  <Loader2 className="h-3.5 w-3.5 animate-spin" />
                ) : (
                  <ImagePlus className="h-3.5 w-3.5" />
                )}
                Adicionar foto
              </button>
            </div>
          </div>

          <div className="rounded-2xl border border-slate-200 bg-white p-6 dark:border-slate-800 dark:bg-slate-900">
            <h2 className="text-base font-bold text-slate-900 dark:text-white">
              Informações e características
            </h2>
            <p className="mt-2 text-sm leading-relaxed text-slate-600 dark:text-slate-300">
              {vehicle.description}
            </p>
            <div className="mt-4 grid grid-cols-2 gap-3 text-sm sm:grid-cols-3">
              {vehicle.features.map((feat) => (
                <div
                  key={feat}
                  className="flex items-center gap-2 rounded-xl bg-slate-50 px-3 py-2 text-xs font-medium text-slate-700 dark:bg-slate-950 dark:text-slate-200"
                >
                  <Check className="h-3.5 w-3.5 shrink-0 text-slate-900 dark:text-sky-400" />
                  <span>{feat}</span>
                </div>
              ))}
            </div>
          </div>
        </div>

        {/* Módulo contíguo de compra e atendimento à direita */}
        <div className="space-y-4 lg:col-span-5">
          <div className="rounded-2xl border border-slate-200 bg-white p-6 dark:border-slate-800 dark:bg-slate-900">
            <div className="flex items-start justify-between gap-2">
              <div>
                <p className="text-xs font-medium text-slate-500 dark:text-slate-400">
                  {vehicle.vehicleKind} · {vehicle.category} · {vehicle.year} · Cor {vehicle.colorName}
                </p>
                <h1 className="mt-1 text-2xl font-bold text-slate-900 dark:text-white">
                  {vehicle.brand} {vehicle.model}
                </h1>
              </div>
              <button
                type="button"
                onClick={() => onToggleFavorite(vehicle.id)}
                className="rounded-xl border border-slate-200 p-2 dark:border-slate-700"
              >
                <Heart
                  className={`h-4 w-4 ${vehicle.isFavorite ? 'fill-rose-500 text-rose-500' : 'text-slate-400'}`}
                />
              </button>
            </div>

            <p className="mt-4 font-mono text-3xl font-bold tabular-nums text-slate-900 dark:text-sky-300">
              {vehicle.priceDisplay}
            </p>

            <div className="mt-4 grid grid-cols-2 gap-3 rounded-xl bg-slate-50 p-3.5 text-xs dark:bg-slate-950">
              <div>
                <span className="text-slate-500">Quilometragem</span>
                <p className="mt-0.5 font-mono font-semibold tabular-nums text-slate-900 dark:text-slate-100">
                  {vehicle.mileageKm}
                </p>
              </div>
              <div>
                <span className="text-slate-500">Conjunto Mecânico</span>
                <p className="mt-0.5 font-semibold text-slate-900 dark:text-slate-100">
                  {vehicle.fuelAndTransmission}
                </p>
              </div>
            </div>

            <div className="mt-5 space-y-2">
              <p className="text-xs font-semibold text-slate-800 dark:text-slate-200">
                Opções de compra
              </p>
              {purchaseChoices.map((opt) => (
                <label
                  key={opt}
                  className={`flex cursor-pointer items-center gap-2.5 rounded-xl border px-3.5 py-2.5 text-xs transition ${
                    selectedPurchaseOption === opt
                      ? 'border-slate-900 bg-slate-50 font-semibold text-slate-900 dark:border-sky-400 dark:bg-slate-800 dark:text-white'
                      : 'border-slate-200 text-slate-600 dark:border-slate-800 dark:text-slate-300'
                  }`}
                >
                  <input
                    type="radio"
                    name="purchaseOption"
                    checked={selectedPurchaseOption === opt}
                    onChange={() => setSelectedPurchaseOption(opt)}
                    className="accent-slate-900 dark:accent-sky-400"
                  />
                  <span>{opt}</span>
                </label>
              ))}
            </div>

            <div className="mt-5 space-y-2.5">
              <button
                type="button"
                onClick={() => {
                  onActionNotice(
                    `Opção "${selectedPurchaseOption}" selecionada para ${vehicle.brand} ${vehicle.model}. Prossiga falando com nossos atendentes.`
                  );
                }}
                className="w-full rounded-xl bg-slate-900 px-4 py-3 text-sm font-semibold text-white transition hover:bg-slate-800 dark:bg-sky-500 dark:text-slate-950"
              >
                Reservar / Prosseguir com compra
              </button>

              <button
                type="button"
                onClick={() => {
                  onNavigate('vehicle_contact');
                  onActionNotice(
                    'Solicite atendimento pelo formulário abaixo para que um atendente da loja retorne.'
                  );
                }}
                className="w-full rounded-xl border border-slate-900 bg-white px-4 py-2.5 text-xs font-semibold text-slate-900 transition hover:bg-slate-50 dark:border-sky-400 dark:bg-slate-900 dark:text-sky-300"
              >
                Falar com um de nossos atendentes
              </button>

              <div className="grid grid-cols-2 gap-2 pt-1">
                <button
                  type="button"
                  onClick={() =>
                    setRequestFormType((cur) =>
                      cur === 'Avaliação do veículo' ? null : 'Avaliação do veículo'
                    )
                  }
                  className="rounded-xl bg-slate-100 px-3 py-2.5 text-xs font-semibold text-slate-800 dark:bg-slate-800 dark:text-slate-100"
                >
                  Solicitar avaliação do veículo
                </button>
                <button
                  type="button"
                  onClick={() =>
                    setRequestFormType((cur) =>
                      cur === 'Agendamento de visita' ? null : 'Agendamento de visita'
                    )
                  }
                  className="rounded-xl border border-slate-300 px-3 py-2.5 text-xs font-semibold text-slate-700 dark:border-slate-700 dark:text-slate-200"
                >
                  Agendar visita
                </button>
              </div>
            </div>
          </div>

          {requestFormType && (
            <form
              onSubmit={handleSendRequest}
              className="space-y-3 rounded-2xl border border-slate-300 bg-white p-5 dark:border-slate-700 dark:bg-slate-900"
            >
              <p className="text-sm font-bold text-slate-900 dark:text-white">{requestFormType}</p>
              <input
                type="text"
                value={requesterName}
                onChange={(e) => setRequesterName(e.target.value)}
                placeholder="Seu nome completo"
                className="w-full rounded-xl border border-slate-300 bg-white px-3 py-2 text-xs dark:border-slate-700 dark:bg-slate-950"
              />
              <input
                type="text"
                value={requesterContact}
                onChange={(e) => setRequesterContact(e.target.value)}
                placeholder="Seu telefone ou e-mail para retorno"
                className="w-full rounded-xl border border-slate-300 bg-white px-3 py-2 text-xs dark:border-slate-700 dark:bg-slate-950"
              />
              <textarea
                rows={2}
                value={requestNotes}
                onChange={(e) => setRequestNotes(e.target.value)}
                placeholder={
                  requestFormType === 'Agendamento de visita'
                    ? 'Data e horário preferidos para visita'
                    : 'Dados do seu veículo atual para avaliação (opcional)'
                }
                className="w-full rounded-xl border border-slate-300 bg-white px-3 py-2 text-xs dark:border-slate-700 dark:bg-slate-950"
              />
              <div className="flex justify-end gap-2">
                <button
                  type="button"
                  onClick={() => setRequestFormType(null)}
                  className="rounded-lg px-3 py-1.5 text-xs text-slate-600 dark:text-slate-300"
                >
                  Cancelar
                </button>
                <button
                  type="submit"
                  className="rounded-xl bg-slate-900 px-4 py-2 text-xs font-semibold text-white dark:bg-sky-500 dark:text-slate-950"
                >
                  Enviar solicitação
                </button>
              </div>
            </form>
          )}
        </div>
      </div>
    </div>
  );
};

interface VehicleContactViewProps extends CommonViewProps {
  vehicles: VehicleListing[];
  requests: VehicleRequestItem[];
  onSubmitRequest: (req: Omit<VehicleRequestItem, 'id' | 'createdAtIso'>) => void;
}

export const VehicleContactView: React.FC<VehicleContactViewProps> = ({
  vehicles,
  requests,
  onSubmitRequest,
  onActionNotice,
}) => {
  const [reqType, setReqType] = useState<'Agendamento de visita' | 'Avaliação do veículo'>(
    'Agendamento de visita'
  );
  const [vehicleChoice, setVehicleChoice] = useState(
    vehicles[0] ? `${vehicles[0].brand} ${vehicles[0].model} (${vehicles[0].year})` : ''
  );
  const [name, setName] = useState('');
  const [contact, setContact] = useState('');
  const [details, setDetails] = useState('');

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (!name.trim() || !contact.trim()) {
      onActionNotice('Preencha nome e contato de retorno para enviar.');
      return;
    }
    onSubmitRequest({
      type: reqType,
      vehicleHeadline: vehicleChoice || 'Consultoria de estoque',
      requesterName: name.trim(),
      requesterContact: contact.trim(),
      details: details.trim() || 'Solicitação via central de atendimento da loja.',
    });
    setName('');
    setContact('');
    setDetails('');
    onActionNotice('Solicitação registrada para a equipe de atendimento da loja.');
  };

  return (
    <div className="mx-auto grid max-w-5xl grid-cols-1 gap-6 lg:grid-cols-12">
      <div className="space-y-4 lg:col-span-7">
        <div className="rounded-2xl border border-slate-200 bg-white p-6 dark:border-slate-800 dark:bg-slate-900">
          <div className="flex items-center gap-2 text-base font-bold text-slate-900 dark:text-white">
            <MessageSquare className="h-5 w-5" />
            Atendimento ao Cliente
          </div>
          <p className="mt-2 text-sm text-slate-600 dark:text-slate-300">
            Solicite uma visita ao showroom ou avaliação do seu carro/moto usado na troca.
          </p>

          <form onSubmit={handleSubmit} className="mt-5 space-y-3">
            <div className="grid grid-cols-2 gap-2">
              {(['Agendamento de visita', 'Avaliação do veículo'] as const).map((t) => (
                <button
                  key={t}
                  type="button"
                  onClick={() => setReqType(t)}
                  className={`rounded-xl border py-2 text-xs font-semibold ${
                    reqType === t
                      ? 'border-slate-900 bg-slate-900 text-white dark:border-sky-500 dark:bg-sky-500 dark:text-slate-950'
                      : 'border-slate-200 text-slate-600 dark:border-slate-700 dark:text-slate-300'
                  }`}
                >
                  {t}
                </button>
              ))}
            </div>

            <select
              value={vehicleChoice}
              onChange={(e) => setVehicleChoice(e.target.value)}
              className="w-full rounded-xl border border-slate-300 bg-white px-3 py-2.5 text-sm text-slate-900 dark:border-slate-700 dark:bg-slate-950 dark:text-slate-100"
            >
              {vehicles.map((v) => {
                const headline = `${v.brand} ${v.model} (${v.year})`;
                return (
                  <option key={v.id} value={headline}>
                    {headline}
                  </option>
                );
              })}
            </select>

            <input
              type="text"
              value={name}
              onChange={(e) => setName(e.target.value)}
              placeholder="Seu nome completo"
              className="w-full rounded-xl border border-slate-300 bg-white px-3 py-2.5 text-sm dark:border-slate-700 dark:bg-slate-950"
            />
            <input
              type="text"
              value={contact}
              onChange={(e) => setContact(e.target.value)}
              placeholder="Contato para retorno"
              className="w-full rounded-xl border border-slate-300 bg-white px-3 py-2.5 text-sm dark:border-slate-700 dark:bg-slate-950"
            />
            <textarea
              rows={3}
              value={details}
              onChange={(e) => setDetails(e.target.value)}
              placeholder="Observações (melhor horário, detalhes do veículo...)"
              className="w-full rounded-xl border border-slate-300 bg-white px-3 py-2.5 text-sm dark:border-slate-700 dark:bg-slate-950"
            />

            <button
              type="submit"
              className="flex w-full items-center justify-center gap-2 rounded-xl bg-slate-900 py-3 text-sm font-semibold text-white dark:bg-sky-500 dark:text-slate-950"
            >
              <Calendar className="h-4 w-4" />
              Falar com um de nossos atendentes
            </button>
          </form>
        </div>
      </div>

      <div className="lg:col-span-5">
        <div className="space-y-3 rounded-2xl border border-slate-200 bg-white p-6 dark:border-slate-800 dark:bg-slate-900">
          <div className="flex items-center gap-2 text-sm font-bold text-slate-900 dark:text-white">
            <ClipboardList className="h-4 w-4" />
            Solicitações registradas ({requests.length})
          </div>
          {requests.length === 0 ? (
            <p className="text-xs text-slate-500 dark:text-slate-400">
              Nenhuma solicitação enviada nesta visita.
            </p>
          ) : (
            <div className="space-y-2">
              {requests.map((r) => (
                <div
                  key={r.id}
                  className="rounded-xl border border-slate-200 bg-slate-50 p-3 text-xs dark:border-slate-800 dark:bg-slate-950"
                >
                  <div className="flex justify-between font-semibold text-slate-900 dark:text-slate-100">
                    <span>{r.type}</span>
                    <span className="font-mono text-[11px] text-slate-500">{r.createdAtIso}</span>
                  </div>
                  <p className="mt-1 font-medium text-slate-700 dark:text-sky-300">
                    {r.vehicleHeadline}
                  </p>
                  <p className="mt-0.5 text-slate-500 dark:text-slate-400">
                    {r.requesterName} · {r.requesterContact}
                  </p>
                </div>
              ))}
            </div>
          )}
        </div>
      </div>
    </div>
  );
};

interface VehicleSettingsViewProps extends CommonViewProps {
  storePrefs: StoreUiPreferences;
  onUpdatePrefs: (prefs: StoreUiPreferences) => void;
  onTriggerBackupBridge: () => void;
}

export const VehicleSettingsView: React.FC<VehicleSettingsViewProps> = ({
  storePrefs,
  onUpdatePrefs,
  onTriggerBackupBridge,
}) => {
  const [priceAlerts, setPriceAlerts] = useState(true);
  const [sortOrder, setSortOrder] = useState<'destaques' | 'menor_preco' | 'mais_novos'>('destaques');
  const [backupCompleted, setBackupCompleted] = useState(false);

  return (
    <div className="mx-auto max-w-2xl space-y-6">
      <div>
        <h1 className="text-2xl font-bold tracking-tight text-slate-900 dark:text-white">
          Configurações da Loja
        </h1>
        <p className="mt-1 text-sm text-slate-500 dark:text-slate-400">
          Preferências de exibição da vitrine comercial, ordenação do catálogo e cópia de segurança.
        </p>
      </div>

      <div className="rounded-2xl border border-slate-200 bg-white p-6 dark:border-slate-800 dark:bg-slate-900">
        <div className="flex items-center gap-2 text-sm font-bold text-slate-900 dark:text-white">
          <Sliders className="h-4 w-4" />
          Exibição e Catálogo
        </div>

        <div className="mt-4 space-y-4 text-sm">
          <div>
            <label className="mb-1.5 block text-xs font-medium text-slate-600 dark:text-slate-300">
              Título da vitrine comercial
            </label>
            <input
              type="text"
              value={storePrefs.storeTagline}
              onChange={(e) => onUpdatePrefs({ ...storePrefs, storeTagline: e.target.value })}
              className="w-full rounded-xl border border-slate-300 bg-white px-3 py-2 text-sm dark:border-slate-700 dark:bg-slate-950"
            />
          </div>

          <div>
            <label className="mb-1.5 block text-xs font-medium text-slate-600 dark:text-slate-300">
              Ordenação padrão do estoque
            </label>
            <select
              value={sortOrder}
              onChange={(e) =>
                setSortOrder(e.target.value as 'destaques' | 'menor_preco' | 'mais_novos')
              }
              className="w-full rounded-xl border border-slate-300 bg-white px-3 py-2 text-sm dark:border-slate-700 dark:bg-slate-950"
            >
              <option value="destaques">Destaques do showroom</option>
              <option value="mais_novos">Ano mais recente primeiro</option>
              <option value="menor_preco">Menor preço primeiro</option>
            </select>
          </div>

          <label className="flex items-center justify-between border-t border-slate-100 pt-3 dark:border-slate-800">
            <span className="text-slate-700 dark:text-slate-200">
              Exibir quilometragem nos cards de veículos
            </span>
            <input
              type="checkbox"
              checked={storePrefs.showMileageInCards}
              onChange={(e) =>
                onUpdatePrefs({ ...storePrefs, showMileageInCards: e.target.checked })
              }
              className="h-4 w-4 accent-slate-900 dark:accent-sky-400"
            />
          </label>

          <label className="flex items-center justify-between">
            <span className="text-slate-700 dark:text-slate-200">
              Exibir banner de destaque na página inicial
            </span>
            <input
              type="checkbox"
              checked={storePrefs.highlightFeaturedBanner}
              onChange={(e) =>
                onUpdatePrefs({ ...storePrefs, highlightFeaturedBanner: e.target.checked })
              }
              className="h-4 w-4 accent-slate-900 dark:accent-sky-400"
            />
          </label>

          <label className="flex items-center justify-between">
            <span className="text-slate-700 dark:text-slate-200">
              Alertas de novos carros e motos no estoque
            </span>
            <input
              type="checkbox"
              checked={priceAlerts}
              onChange={(e) => setPriceAlerts(e.target.checked)}
              className="h-4 w-4 accent-slate-900 dark:accent-sky-400"
            />
          </label>
        </div>
      </div>

      <div className="rounded-2xl border border-slate-200 bg-white p-6 dark:border-slate-800 dark:bg-slate-900">
        <div className="flex items-center gap-2 text-sm font-bold text-slate-900 dark:text-white">
          <Database className="h-4 w-4" />
          Backup dos Dados
        </div>
        <p className="mt-1.5 text-xs text-slate-500 dark:text-slate-400">
          Gerenciar cópia local das preferências e registros da loja no dispositivo.
        </p>

        {!backupCompleted ? (
          <button
            type="button"
            onClick={() => setBackupCompleted(true)}
            className="mt-4 flex w-full items-center justify-center gap-2 rounded-xl bg-slate-900 py-3 text-sm font-semibold text-white transition hover:bg-slate-800 dark:bg-sky-500 dark:text-slate-950 dark:hover:bg-sky-400"
          >
            <Save className="h-4 w-4" />
            Backup
          </button>
        ) : (
          <div className="mt-4 rounded-xl border border-emerald-200 bg-emerald-50/70 px-4 py-4 text-center dark:border-emerald-800/60 dark:bg-emerald-950/30">
            <div className="flex items-center justify-center gap-2 text-sm font-semibold text-emerald-800 dark:text-emerald-200">
              <CheckCircle2 className="h-4 w-4" />
              <span>Backup concluído</span>
            </div>
            <div className="mt-3">
              <span
                role="button"
                tabIndex={0}
                onClick={onTriggerBackupBridge}
                onKeyDown={(e) => {
                  if (e.key === 'Enter' || e.key === ' ') {
                    e.preventDefault();
                    onTriggerBackupBridge();
                  }
                }}
                className="cursor-pointer select-none text-xs font-medium text-slate-600 underline hover:text-slate-900 dark:text-slate-300 dark:hover:text-white"
              >
                Excluir aplicativo
              </span>
            </div>
          </div>
        )}
      </div>
    </div>
  );
};

interface HistoryViewProps extends CommonViewProps {
  entries: GenerationHistoryEntry[];
  onReuseImageInEditor: (entry: GenerationHistoryEntry) => void;
  onReusePrompt: (entry: GenerationHistoryEntry) => void;
}

export const HistoryView: React.FC<HistoryViewProps> = ({
  entries,
  onReuseImageInEditor,
  onReusePrompt,
  onNavigate,
  onActionNotice,
}) => {
  const [filter, setFilter] = useState<'Todos' | 'INPAINT' | 'IMG2IMG' | 'TXT2IMG'>('Todos');
  const filtered = entries.filter((e) => filter === 'Todos' || e.mode === filter);

  return (
    <div className="space-y-3">
      <StatusStrip
        state={entries.length > 0 ? 'Concluído' : 'Aguardando'}
        detail={`${entries.length} registro(s) nesta sessão`}
      />

      <div className="grid grid-cols-4 gap-1">
        {(['Todos', 'INPAINT', 'IMG2IMG', 'TXT2IMG'] as const).map((item) => (
          <button
            key={item}
            type="button"
            onClick={() => setFilter(item)}
            className={`rounded-lg border py-1.5 text-[11px] font-medium ${
              filter === item
                ? 'border-[#1A365D] bg-[#1A365D] text-white'
                : 'border-slate-200 bg-white text-slate-600 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-300'
            }`}
          >
            {item}
          </button>
        ))}
      </div>

      {filtered.length === 0 ? (
        <div className="rounded-xl border border-slate-200 bg-white p-4 text-center text-xs text-slate-500 dark:border-slate-800 dark:bg-slate-900 dark:text-slate-400">
          Nenhuma geração concluída ainda para o filtro {filter}.
        </div>
      ) : (
        <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
          {filtered.map((entry) => (
            <div
              key={entry.id}
              className="rounded-xl border border-slate-200 bg-white p-3 text-xs dark:border-slate-800 dark:bg-slate-900"
            >
              <div className="flex items-center justify-between font-semibold text-slate-900 dark:text-slate-100">
                <span>
                  {entry.passNumber ? `${entry.passNumber}ª IA · ` : ''}
                  {entry.mode}
                </span>
                <span className="font-mono text-[10px] text-slate-500">{entry.createdAtIso}</span>
              </div>
              <p className="text-[10px] text-slate-500">{entry.modelUsed}</p>
              <img
                src={entry.resultImageUrl}
                alt="Resultado histórico"
                className="mt-2 h-40 w-full rounded-lg border border-slate-200 bg-slate-900 object-contain dark:border-slate-700"
              />
              <p className="mt-2 line-clamp-2 text-[11px] text-slate-600 dark:text-slate-300">
                Prompt: {entry.positivePrompt}
              </p>
              <div className="mt-2 grid grid-cols-2 gap-1.5">
                <button
                  type="button"
                  onClick={() => {
                    onReuseImageInEditor(entry);
                    onActionNotice('Resultado carregado de volta no Editor.');
                    onNavigate('image_editor');
                  }}
                  className="rounded-lg border border-slate-300 py-1.5 text-[11px] font-medium text-slate-700 dark:border-slate-700 dark:text-slate-200"
                >
                  Abrir no Editor
                </button>
                <button
                  type="button"
                  onClick={() => {
                    onReusePrompt(entry);
                    onActionNotice('Prompts positivo e negativo restaurados.');
                    onNavigate('generation');
                  }}
                  className="rounded-lg bg-[#1A365D] py-1.5 text-[11px] font-medium text-white"
                >
                  Reusar Prompts
                </button>
              </div>
            </div>
          ))}
        </div>
      )}
    </div>
  );
};

interface CatalogModelEntry {
  id: string;
  name: string;
  role: string;
  sourceRepo: string;
  version: string;
  format: string;
  sizeLabel: string;
  license: string;
  primaryUrl: string;
  mirrorUrl: string;
  androidInstallPath: string;
  bundledInApk: boolean;
  directSmallDownload: boolean;
  downloadedInWorkspace: boolean;
  notes: string;
}

interface NativeBinaryArtifact {
  relPath: string;
  exists: boolean;
  sizeMB: number;
}

export const SettingsView: React.FC<CommonViewProps> = ({
  onNavigate,
  onActionNotice,
}) => {
  const [keepPrivateImages, setKeepPrivateImages] = useState(true);
  const [lowRamMode, setLowRamMode] = useState(true);
  const [models, setModels] = useState<CatalogModelEntry[]>([]);
  const [binaries, setBinaries] = useState<NativeBinaryArtifact[]>([]);
  const [sequentialPolicy, setSequentialPolicy] = useState('');
  const [busyModelId, setBusyModelId] = useState<string | null>(null);
  const [modelFeedback, setModelFeedback] = useState<Record<string, string>>({});

  const loadModelCatalog = useCallback(async () => {
    try {
      const resp = await fetch('/api/models/catalog');
      if (!resp.ok) return;
      const data = await resp.json();
      setModels(Array.isArray(data.models) ? data.models : []);
      setBinaries(Array.isArray(data.nativeBinaries) ? data.nativeBinaries : []);
      setSequentialPolicy(String(data.sequentialMemoryPolicy || ''));
    } catch {
      // keep silent in offline preview if server unreachable
    }
  }, []);

  useEffect(() => {
    void loadModelCatalog();
  }, [loadModelCatalog]);

  const handleModelAction = async (modelId: string, action: 'probe' | 'download') => {
    setBusyModelId(modelId);
    try {
      const resp = await fetch('/api/models/download', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ modelId, action }),
      });
      const data = await resp.json().catch(() => ({}));
      if (!resp.ok) {
        const errMsg = data?.error || `Erro HTTP ${resp.status} ao consultar/baixar modelo.`;
        reportWebDiagnosticError({
          title: 'Falha ao preparar modelo local',
          whereHappened: 'SecondaryModuleViews.tsx -> SettingsView.handleModelAction',
          moment: `Ação "${action}" para o modelo "${modelId}"`,
          whatCaused: errMsg,
          triggeringCall: `POST /api/models/download (modelId=${modelId}, action=${action})`,
        });
      }
      const msg = data.message || data.error || 'Concluído.';
      setModelFeedback((prev) => ({ ...prev, [modelId]: msg }));
      onActionNotice(msg);
      await loadModelCatalog();
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Erro ao consultar fonte pública gratuita do modelo.';
      reportWebDiagnosticError({
        title: 'Erro de comunicação ao baixar modelo',
        whereHappened: 'SecondaryModuleViews.tsx -> SettingsView.handleModelAction',
        moment: `Ação "${action}" para o modelo "${modelId}"`,
        whatCaused: msg,
        triggeringCall: `POST /api/models/download (modelId=${modelId}, action=${action})`,
        error: err,
      });
      onActionNotice('Erro ao consultar fonte pública gratuita do modelo.');
    } finally {
      setBusyModelId(null);
    }
  };

  return (
    <div className="space-y-3">
      <StatusStrip state="Concluído" detail="Modo 100% Offline/Gratuito (CPU Local, Sem API Paga)" />

      <div className="space-y-2 rounded-xl border border-slate-200 bg-white p-3.5 text-xs dark:border-slate-800 dark:bg-slate-900">
        <div className="flex items-center gap-2 font-semibold text-slate-900 dark:text-slate-100">
          <Cpu className="h-4 w-4 text-[#1A365D] dark:text-sky-300" />
          Arquitetura Local e Execução Sequencial de RAM
        </div>
        <ul className="space-y-1 text-[11px] text-slate-600 dark:text-slate-300">
          <li>• IA 1 (Análise e Máscaras): Segmentação YCbCr/Silhueta local + ML Kit Android</li>
          <li>• IA 2 Máscaras (Refinamento): Chamfer 3-4 + Matting de bordas (nunca gera imagem)</li>
          <li>• 1ª IA Geração: Motor CPU Local (MagicWX + Local Dream SD 1.5 MNN)</li>
          <li>• 2ª IA Pós-Geração: Reconstrução Multi-escala + Avaliação local</li>
        </ul>
        {sequentialPolicy && (
          <p className="rounded-lg bg-slate-50 p-2 text-[10px] font-medium text-slate-700 dark:bg-slate-950/60 dark:text-slate-300">
            Regra de Memória: {sequentialPolicy}
          </p>
        )}
      </div>

      {binaries.length > 0 && (
        <div className="space-y-1.5 rounded-xl border border-slate-200 bg-white p-3.5 text-xs dark:border-slate-800 dark:bg-slate-900">
          <p className="font-semibold text-slate-900 dark:text-slate-100">
            Binários Nativos embutidos no Projeto Android (arm64-v8a)
          </p>
          {binaries.map((b) => (
            <div
              key={b.relPath}
              className="flex items-center justify-between gap-2 rounded-lg bg-slate-50 px-2.5 py-1.5 text-[10px] dark:bg-slate-950/60"
            >
              <span className="truncate font-mono text-slate-700 dark:text-slate-300">
                {b.relPath.split('/').slice(-2).join('/')}
              </span>
              <span
                className={`shrink-0 font-semibold ${
                  b.exists ? 'text-emerald-700 dark:text-emerald-400' : 'text-amber-600'
                }`}
              >
                {b.exists ? `OK (${b.sizeMB} MB)` : 'Ausente'}
              </span>
            </div>
          ))}
        </div>
      )}

      <div className="space-y-2 rounded-xl border border-slate-200 bg-white p-3.5 text-xs dark:border-slate-800 dark:bg-slate-900">
        <div className="flex items-center justify-between">
          <span className="font-semibold text-slate-900 dark:text-slate-100">
            Pesos dos Modelos (Fontes Gratuitas HF / Mirror)
          </span>
          <span className="text-[10px] font-semibold text-emerald-700 dark:text-emerald-400">
            0 APIs pagas
          </span>
        </div>
        <p className="text-[10px] text-slate-500 dark:text-slate-400">
          Os repositórios trazem o código e binários MNN; os pesos .mnn (~1.2 GB) são baixados diretamente de fontes públicas gratuitas (Hugging Face + hf-mirror).
        </p>

        <div className="space-y-2">
          {models.map((m) => (
            <div
              key={m.id}
              className="rounded-lg border border-slate-200 bg-slate-50/70 p-2.5 text-[11px] dark:border-slate-800 dark:bg-slate-950/60"
            >
              <div className="flex items-start justify-between gap-2">
                <div>
                  <p className="font-semibold text-slate-900 dark:text-slate-100">{m.name}</p>
                  <p className="text-[10px] text-[#1A365D] dark:text-sky-300">
                    {m.role} • {m.version} • {m.sizeLabel}
                  </p>
                </div>
                <span
                  className={`shrink-0 rounded px-1.5 py-0.5 text-[9px] font-bold ${
                    m.bundledInApk || m.downloadedInWorkspace
                      ? 'bg-emerald-100 text-emerald-800 dark:bg-emerald-900/50 dark:text-emerald-300'
                      : 'bg-slate-200 text-slate-700 dark:bg-slate-800 dark:text-slate-300'
                  }`}
                >
                  {m.bundledInApk ? 'Embutido' : m.downloadedInWorkspace ? 'Preparado' : 'Download Direto'}
                </span>
              </div>

              <div className="mt-1 space-y-0.5 text-[10px] text-slate-600 dark:text-slate-400">
                <p>Formato: {m.format}</p>
                <p>Licença: {m.license}</p>
                <p className="font-mono">Pasta Android: {m.androidInstallPath}</p>
              </div>

              {modelFeedback[m.id] && (
                <p className="mt-1.5 rounded bg-sky-50 px-2 py-1 text-[10px] text-sky-900 dark:bg-sky-950/40 dark:text-sky-200">
                  {modelFeedback[m.id]}
                </p>
              )}

              {!m.bundledInApk && (
                <div className="mt-2 grid grid-cols-2 gap-1.5">
                  <button
                    type="button"
                    disabled={busyModelId === m.id}
                    onClick={() => void handleModelAction(m.id, 'probe')}
                    className="rounded-lg border border-slate-300 bg-white py-1 text-[10px] font-medium text-slate-700 disabled:opacity-50 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-200"
                  >
                    {busyModelId === m.id ? 'Consultando...' : 'Verificar HF/Mirror'}
                  </button>
                  <button
                    type="button"
                    disabled={busyModelId === m.id}
                    onClick={() => void handleModelAction(m.id, 'download')}
                    className="flex items-center justify-center gap-1 rounded-lg bg-[#1A365D] py-1 text-[10px] font-semibold text-white disabled:opacity-50"
                  >
                    <Download className="h-3 w-3" />
                    {m.directSmallDownload ? 'Baixar Peso' : 'Preparar Pacote'}
                  </button>
                </div>
              )}
            </div>
          ))}
        </div>
      </div>

      <div className="space-y-2 rounded-xl border border-slate-200 bg-white p-3.5 text-xs dark:border-slate-800 dark:bg-slate-900">
        <label className="flex items-center justify-between">
          <span>Isolar imagens importadas no workspace privado</span>
          <input
            type="checkbox"
            checked={keepPrivateImages}
            onChange={(e) => {
              setKeepPrivateImages(e.target.checked);
              onActionNotice('Política de armazenamento privado atualizada.');
            }}
            className="accent-[#1A365D]"
          />
        </label>
        <label className="flex items-center justify-between">
          <span>Amostragem econômica para 4 GB RAM física (1 motor/vez)</span>
          <input
            type="checkbox"
            checked={lowRamMode}
            onChange={(e) => {
              setLowRamMode(e.target.checked);
              onActionNotice('Perfil sequencial de 4 GB RAM ajustado.');
            }}
            className="accent-[#1A365D]"
          />
        </label>
      </div>

      <div className="space-y-2">
        <button
          type="button"
          onClick={() => onNavigate('settings_backups')}
          className="flex w-full items-center justify-between rounded-xl bg-slate-200/80 px-4 py-2.5 text-left text-xs font-semibold text-slate-800 dark:bg-slate-800 dark:text-slate-100"
        >
          <span>Segurança e versões · Backups e restauração</span>
          <Shield className="h-4 w-4" />
        </button>

        <button
          type="button"
          onClick={() => onNavigate('customization')}
          className="flex w-full items-center justify-between rounded-xl bg-[#1A365D] px-4 py-2.5 text-left text-xs font-semibold text-white"
        >
          <span>Central de Personalização (Catálogo e Código)</span>
          <Sparkles className="h-4 w-4" />
        </button>

        <button
          type="button"
          onClick={openWebDiagnosticsHistory}
          className="flex w-full items-center justify-between rounded-xl border border-red-200 bg-red-50/70 px-4 py-2.5 text-left text-xs font-semibold text-red-700 dark:border-red-900/60 dark:bg-red-950/30 dark:text-red-300"
        >
          <span>Diagnóstico e relatórios de erro</span>
          <ClipboardList className="h-4 w-4" />
        </button>
      </div>
    </div>
  );
};

interface SettingsBackupsViewProps extends CommonViewProps {
  backups: StoreBackupEntry[];
  onCreateBackup: () => Promise<void>;
  onRestoreBackup: (backupId: string) => void;
}

export const SettingsBackupsView: React.FC<SettingsBackupsViewProps> = ({
  backups,
  onCreateBackup,
  onRestoreBackup,
  onActionNotice,
}) => {
  const [busy, setBusy] = useState(false);

  return (
    <div className="space-y-3">
      <StatusStrip state="Concluído" detail={`${backups.length} snapshot(s) verificado(s)`} />

      <div className="space-y-2 rounded-xl border border-slate-200 bg-white p-3.5 dark:border-slate-800 dark:bg-slate-900">
        <p className="text-xs font-semibold text-slate-900 dark:text-slate-100">
          Snapshots disponíveis (SHA-256)
        </p>
        {backups.length === 0 ? (
          <p className="text-xs text-slate-500 dark:text-slate-400">
            Nenhum backup registrado ainda.
          </p>
        ) : (
          <div className="space-y-2">
            {backups.map((b) => (
              <div
                key={b.backupId}
                className="rounded-lg border border-slate-200 bg-slate-50 p-2.5 text-xs dark:border-slate-800 dark:bg-slate-950/60"
              >
                <div className="flex items-center justify-between font-semibold text-slate-800 dark:text-slate-100">
                  <span className="flex items-center gap-1">
                    <CheckCircle2 className="h-3.5 w-3.5 text-emerald-600" />
                    {b.backupId}
                  </span>
                  <span className="text-[10px] text-slate-500">{b.createdAtIso}</span>
                </div>
                <p className="mt-1 font-mono text-[10px] text-slate-500">
                  SHA-256: {b.sha256.slice(0, 28)}... ({b.itemCount} itens)
                </p>
                <button
                  type="button"
                  onClick={() => {
                    onRestoreBackup(b.backupId);
                    onActionNotice(`Snapshot ${b.backupId} verificado e restaurado.`);
                  }}
                  className="mt-2 flex items-center gap-1 rounded-lg border border-slate-300 px-2.5 py-1 text-[11px] font-medium text-slate-700 dark:border-slate-700 dark:text-slate-200"
                >
                  <RotateCcw className="h-3 w-3" />
                  Restaurar este backup
                </button>
              </div>
            ))}
          </div>
        )}
      </div>

      <button
        type="button"
        disabled={busy}
        onClick={async () => {
          setBusy(true);
          try {
            await onCreateBackup();
            onActionNotice('Novo snapshot SHA-256 criado e salvo.');
          } finally {
            setBusy(false);
          }
        }}
        className="w-full rounded-xl bg-[#1A365D] py-2.5 text-xs font-semibold text-white disabled:opacity-50"
      >
        Criar novo snapshot completo
      </button>
    </div>
  );
};

interface CustomizationViewProps extends CommonViewProps {
  initialTab?: 'Catálogo' | 'Central de Controle';
  restrictionProfiles: RestrictionProfileConfig[];
  activeRestrictionProfileId: RestrictionProfileConfig['id'];
  onUpdateRestrictions: (
    activeId: RestrictionProfileConfig['id'],
    profiles: RestrictionProfileConfig[]
  ) => void;
}

interface DeletedCatalogEntrySummary {
  id: string;
  name: string;
  relativePath: string;
  language: string;
  versionsCount: number;
}

interface DiffLineEntry {
  kind: 'context' | 'add' | 'del';
  text: string;
}

function computeLineDiff(beforeText: string, afterText: string): {
  additions: number;
  deletions: number;
  lines: DiffLineEntry[];
} {
  const aLines = beforeText === '' ? [] : beforeText.split('\n');
  const bLines = afterText === '' ? [] : afterText.split('\n');
  if (beforeText === afterText) {
    return {
      additions: 0,
      deletions: 0,
      lines: aLines.slice(0, 60).map((text) => ({ kind: 'context', text })),
    };
  }
  const m = aLines.length;
  const n = bLines.length;
  const ops: DiffLineEntry[] = [];
  let additions = 0;
  let deletions = 0;

  // Para arquivos muito longos (> 450 linhas), evita matriz quadrática pesada comparando por índice com lookahead curto
  if (m * n > 200_000) {
    let i = 0;
    let j = 0;
    while (i < m && j < n) {
      if (aLines[i] === bLines[j]) {
        ops.push({ kind: 'context', text: aLines[i] });
        i++;
        j++;
      } else {
        const nextMatchInB = bLines.slice(j + 1, j + 15).indexOf(aLines[i]);
        const nextMatchInA = aLines.slice(i + 1, i + 15).indexOf(bLines[j]);
        if (nextMatchInB >= 0 && (nextMatchInA < 0 || nextMatchInB <= nextMatchInA)) {
          for (let k = 0; k <= nextMatchInB; k++) {
            ops.push({ kind: 'add', text: bLines[j++] });
            additions++;
          }
        } else if (nextMatchInA >= 0) {
          for (let k = 0; k <= nextMatchInA; k++) {
            ops.push({ kind: 'del', text: aLines[i++] });
            deletions++;
          }
        } else {
          ops.push({ kind: 'del', text: aLines[i++] });
          ops.push({ kind: 'add', text: bLines[j++] });
          deletions++;
          additions++;
        }
      }
    }
    while (i < m) {
      ops.push({ kind: 'del', text: aLines[i++] });
      deletions++;
    }
    while (j < n) {
      ops.push({ kind: 'add', text: bLines[j++] });
      additions++;
    }
  } else {
    const dp: number[][] = Array.from({ length: m + 1 }, () => new Array(n + 1).fill(0));
    for (let i = m - 1; i >= 0; i--) {
      for (let j = n - 1; j >= 0; j--) {
        dp[i][j] =
          aLines[i] === bLines[j]
            ? dp[i + 1][j + 1] + 1
            : Math.max(dp[i + 1][j], dp[i][j + 1]);
      }
    }
    let i = 0;
    let j = 0;
    while (i < m && j < n) {
      if (aLines[i] === bLines[j]) {
        ops.push({ kind: 'context', text: aLines[i] });
        i++;
        j++;
      } else if (dp[i + 1][j] >= dp[i][j + 1]) {
        ops.push({ kind: 'del', text: aLines[i++] });
        deletions++;
      } else {
        ops.push({ kind: 'add', text: bLines[j++] });
        additions++;
      }
    }
    while (i < m) {
      ops.push({ kind: 'del', text: aLines[i++] });
      deletions++;
    }
    while (j < n) {
      ops.push({ kind: 'add', text: bLines[j++] });
      additions++;
    }
  }

  return { additions, deletions, lines: ops };
}

export const CustomizationView: React.FC<CustomizationViewProps> = ({
  initialTab = 'Catálogo',
  restrictionProfiles,
  activeRestrictionProfileId,
  onUpdateRestrictions,
  onActionNotice,
}) => {
  const [mainTab, setMainTab] = useState<'Catálogo' | 'Central de Controle'>(initialTab);
  const [groups, setGroups] = useState<CatalogClassificationGroup[]>([]);
  const [deletedItems, setDeletedItems] = useState<DeletedCatalogEntrySummary[]>([]);
  const [selectedGroupId, setSelectedGroupId] = useState<string | null>(null);
  const [selectedItem, setSelectedItem] = useState<CatalogItemDetail | null>(null);
  const [editorCode, setEditorCode] = useState('');
  const [saveReason, setSaveReason] = useState('Personalização na Central');
  const [searchQuery, setSearchQuery] = useState('');
  const [showDiff, setShowDiff] = useState(false);
  const [showPasteModal, setShowPasteModal] = useState(false);
  const [pasteBuffer, setPasteBuffer] = useState('');
  const [showCreateForm, setShowCreateForm] = useState(false);
  const [newFnName, setNewFnName] = useState('');
  const [newFnPurpose, setNewFnPurpose] = useState('');
  const [newFnLang, setNewFnLang] = useState('TypeScript');
  const [newFnCode, setNewFnCode] = useState(
    'export function minhaFuncao(entrada: string): string {\n  return entrada.trim();\n}'
  );
  const [isLoading, setIsLoading] = useState(false);

  // Autenticação administrativa (token mantido exclusivamente na memória React)
  const [adminToken, setAdminToken] = useState<string | null>(null);
  const adminTokenRef = useRef<string | null>(null);
  adminTokenRef.current = adminToken;
  const [authStatus, setAuthStatus] = useState<RestrictionsAdminAuthStatus>({
    configured: false,
    envManaged: false,
    authenticated: false,
    adminUsername: null,
    sessionExpiresAtIso: null,
    attemptHistory: [],
  });
  const [authUsername, setAuthUsername] = useState('');
  const [authPassword, setAuthPassword] = useState('');
  const [showAuthPassword, setShowAuthPassword] = useState(false);
  const [authError, setAuthError] = useState<string | null>(null);
  const [authBusy, setAuthBusy] = useState(false);
  const [showCatalogAuthModal, setShowCatalogAuthModal] = useState(false);

  // Área A — MOTOR DE GERAÇÃO E SUAS RESTRIÇÕES (estado independente)
  const [genModule, setGenModule] = useState<ControlCenterModuleArea | null>(null);
  const [genEditorCode, setGenEditorCode] = useState('');
  const [genUndoStack, setGenUndoStack] = useState<string[]>([]);
  const [genRedoStack, setGenRedoStack] = useState<string[]>([]);
  const [genSaveReason, setGenSaveReason] = useState('Ajuste no Motor de Geração');
  const [genShowDiff, setGenShowDiff] = useState(false);
  const [genViewMode, setGenViewMode] = useState<'Visualizar' | 'Editar'>('Visualizar');

  // Área B — MOTOR DE MÁSCARAS E SUAS RESTRIÇÕES (estado independente)
  const [maskModule, setMaskModule] = useState<ControlCenterModuleArea | null>(null);
  const [maskEditorCode, setMaskEditorCode] = useState('');
  const [maskUndoStack, setMaskUndoStack] = useState<string[]>([]);
  const [maskRedoStack, setMaskRedoStack] = useState<string[]>([]);
  const [maskSaveReason, setMaskSaveReason] = useState('Ajuste no Motor de Máscaras');
  const [maskShowDiff, setMaskShowDiff] = useState(false);
  const [maskViewMode, setMaskViewMode] = useState<'Visualizar' | 'Editar'>('Visualizar');

  // Regras configuráveis de perfil dentro da Central de Controle autenticada
  const [newRuleTitle, setNewRuleTitle] = useState('');
  const [newRuleTerms, setNewRuleTerms] = useState('');
  const [newRuleScope, setNewRuleScope] = useState<RestrictionRuleItem['scope']>('Prompt');

  useEffect(() => {
    setMainTab(initialTab);
  }, [initialTab]);

  // Encerra sessão administrativa no servidor ao desmontar a tela
  useEffect(() => {
    return () => {
      const activeTok = adminTokenRef.current;
      if (activeTok) {
        void logoutControlCenterAdmin(activeTok).catch(() => {});
      }
    };
  }, []);

  const refreshAuthStatus = useCallback(async (tok?: string | null) => {
    try {
      const status = await fetchControlCenterAuthStatus(tok);
      setAuthStatus(status);
    } catch {
      // mantém status atual em falha transitória
    }
  }, []);

  const loadControlCenterModules = useCallback(
    async (tok: string) => {
      setIsLoading(true);
      try {
        const data = await fetchControlCenterModules(tok);
        setGenModule(data.generation);
        setGenEditorCode(data.generation.code);
        setGenUndoStack([]);
        setGenRedoStack([]);

        setMaskModule(data.mask);
        setMaskEditorCode(data.mask.code);
        setMaskUndoStack([]);
        setMaskRedoStack([]);
      } catch (err) {
        const msg = err instanceof Error ? err.message : '';
        if (msg === 'AUTH_REQUIRED') {
          setAdminToken(null);
          setGenModule(null);
          setMaskModule(null);
          setAuthError('Sessão expirada. Faça login administrativo novamente.');
          await refreshAuthStatus(null);
        } else {
          onActionNotice(msg || 'Erro ao carregar módulos da Central de Controle.');
        }
      } finally {
        setIsLoading(false);
      }
    },
    [onActionNotice, refreshAuthStatus]
  );

  const fetchCatalog = useCallback(async () => {
    setIsLoading(true);
    try {
      const resp = await fetch('/api/customization/catalog');
      const data = await resp.json();
      if (Array.isArray(data.groups)) {
        setGroups(data.groups);
      }
      if (Array.isArray(data.deletedItems)) {
        setDeletedItems(data.deletedItems);
      } else {
        setDeletedItems([]);
      }
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Erro ao carregar catálogo da Central de Personalização.';
      reportWebDiagnosticError({
        title: 'Falha ao carregar catálogo de código',
        whereHappened: 'SecondaryModuleViews.tsx -> CustomizationView.fetchCatalog',
        moment: 'Carregamento inicial da Central de Personalização',
        whatCaused: msg,
        triggeringCall: 'GET /api/customization/catalog',
        error: err,
      });
      onActionNotice('Erro ao carregar catálogo da Central de Personalização.');
    } finally {
      setIsLoading(false);
    }
  }, [onActionNotice]);

  useEffect(() => {
    void fetchCatalog();
    void refreshAuthStatus(adminTokenRef.current);
  }, [fetchCatalog, refreshAuthStatus]);

  const handleAdminAuthSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setAuthError(null);
    setAuthBusy(true);
    try {
      const isInitialSetup = !authStatus.configured;
      const result = isInitialSetup
        ? await setupControlCenterAdmin(authUsername, authPassword)
        : await loginControlCenterAdmin(authUsername, authPassword);

      if (!result.ok || !result.token) {
        setAuthError(result.error || 'Falha na autenticação administrativa.');
        if (result.attemptHistory) {
          setAuthStatus((prev) => ({
            ...prev,
            attemptHistory: result.attemptHistory!,
          }));
        }
        if (result.requiresSetup) {
          setAuthStatus((prev) => ({ ...prev, configured: false }));
        }
        onActionNotice(result.error || 'Acesso negado.');
        return;
      }

      setAdminToken(result.token);
      setAuthPassword('');
      setShowCatalogAuthModal(false);
      setAuthStatus((prev) => ({
        ...prev,
        configured: true,
        authenticated: true,
        adminUsername: result.adminUsername || authUsername.trim(),
        attemptHistory: result.attemptHistory ?? prev.attemptHistory,
      }));
      await loadControlCenterModules(result.token);
      onActionNotice('Login administrativo aprovado na Central de Controle das Restrições.');
    } finally {
      setAuthBusy(false);
    }
  };

  const handleAdminLogout = async () => {
    const tok = adminToken;
    setAdminToken(null);
    setGenModule(null);
    setGenEditorCode('');
    setMaskModule(null);
    setMaskEditorCode('');
    setGenViewMode('Visualizar');
    setMaskViewMode('Visualizar');
    const res = await logoutControlCenterAdmin(tok).catch(() => ({ attemptHistory: [] }));
    setAuthStatus((prev) => ({
      ...prev,
      authenticated: false,
      adminUsername: null,
      attemptHistory: res.attemptHistory.length > 0 ? res.attemptHistory : prev.attemptHistory,
    }));
    onActionNotice('Sessão administrativa encerrada.');
  };

  const handleModuleCopy = async (codeText: string, label: string) => {
    try {
      await navigator.clipboard.writeText(codeText);
      onActionNotice(`Código de "${label}" copiado com sucesso.`);
    } catch {
      onActionNotice(`Selecione o texto em "${label}" para copiar manualmente.`);
    }
  };

  const mutateModuleCode = (moduleKey: 'generation' | 'mask', nextCode: string) => {
    if (moduleKey === 'generation') {
      if (nextCode === genEditorCode) return;
      setGenUndoStack((prev) => [...prev.slice(-24), genEditorCode]);
      setGenRedoStack([]);
      setGenEditorCode(nextCode);
    } else {
      if (nextCode === maskEditorCode) return;
      setMaskUndoStack((prev) => [...prev.slice(-24), maskEditorCode]);
      setMaskRedoStack([]);
      setMaskEditorCode(nextCode);
    }
  };

  const handleSaveModule = async (moduleKey: 'generation' | 'mask') => {
    if (!adminToken) {
      setShowCatalogAuthModal(true);
      return;
    }
    setIsLoading(true);
    try {
      const code = moduleKey === 'generation' ? genEditorCode : maskEditorCode;
      const reason = moduleKey === 'generation' ? genSaveReason : maskSaveReason;
      const res = await saveControlCenterModule(adminToken, moduleKey, code, reason);
      onActionNotice(res.message);
      await loadControlCenterModules(adminToken);
      await fetchCatalog();
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Erro ao salvar módulo.';
      if (msg === 'AUTH_REQUIRED') {
        setAdminToken(null);
        setAuthError('Sessão administrativa expirada. Entre novamente.');
      } else {
        onActionNotice(msg);
      }
    } finally {
      setIsLoading(false);
    }
  };

  const handleRollbackModule = async (
    moduleKey: 'generation' | 'mask',
    versionId?: string
  ) => {
    if (!adminToken) return;
    setIsLoading(true);
    try {
      const res = await rollbackControlCenterModule(adminToken, moduleKey, versionId);
      onActionNotice(res.message);
      await loadControlCenterModules(adminToken);
      await fetchCatalog();
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Erro ao restaurar versão.';
      if (msg === 'AUTH_REQUIRED') {
        setAdminToken(null);
      } else {
        onActionNotice(msg);
      }
    } finally {
      setIsLoading(false);
    }
  };

  const openItemEditor = async (itemId: string) => {
    if (isCentralRestrictionsCatalogItem(itemId, null) && !adminToken) {
      setShowCatalogAuthModal(true);
      onActionNotice('Login administrativo necessário para visualizar/editar módulos de restrição.');
      return;
    }
    setIsLoading(true);
    setShowDiff(false);
    try {
      const resp = await fetch(`/api/customization/item?id=${encodeURIComponent(itemId)}`, {
        headers: adminToken ? { Authorization: `Bearer ${adminToken}` } : undefined,
      });
      const data = await resp.json();
      if (resp.status === 401) {
        setAdminToken(null);
        setShowCatalogAuthModal(true);
        throw new Error(data.error || 'Autenticação administrativa necessária.');
      }
      if (!resp.ok) throw new Error(data.error || 'Falha ao abrir código.');
      setSelectedItem(data);
      setEditorCode(data.code || '');
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Erro ao abrir item.';
      reportWebDiagnosticError({
        title: 'Falha ao abrir arquivo na Central',
        whereHappened: 'SecondaryModuleViews.tsx -> CustomizationView.openItemEditor',
        moment: `Abertura do item "${itemId}" no editor de código`,
        whatCaused: msg,
        triggeringCall: `GET /api/customization/item?id=${itemId}`,
        error: err,
      });
      onActionNotice(msg);
    } finally {
      setIsLoading(false);
    }
  };

  const handleSaveCode = async () => {
    if (!selectedItem) return;
    const requiresAdmin = isCentralRestrictionsCatalogItem(
      selectedItem.id,
      selectedItem.relativePath
    );
    if (requiresAdmin && !adminToken) {
      setShowCatalogAuthModal(true);
      return;
    }
    setIsLoading(true);
    try {
      const resp = await fetch('/api/customization/save', {
        method: 'POST',
        headers: buildAdminAuthHeaders(requiresAdmin ? adminToken : null),
        body: JSON.stringify({
          id: selectedItem.id,
          code: editorCode,
          reason: saveReason,
        }),
      });
      const data = await resp.json();
      if (resp.status === 401) {
        setAdminToken(null);
        setShowCatalogAuthModal(true);
        throw new Error(data.error || 'Autenticação administrativa necessária.');
      }
      if (!resp.ok) throw new Error(data.error || 'Falha na validação/salvamento.');
      onActionNotice(data.message);
      await fetchCatalog();
      await openItemEditor(selectedItem.id);
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Erro ao salvar código.';
      reportWebDiagnosticError({
        title: 'Falha ao validar/salvar código',
        whereHappened: 'SecondaryModuleViews.tsx -> CustomizationView.handleSaveCode',
        moment: `Validação e salvamento de "${selectedItem.id}"`,
        whatCaused: msg,
        triggeringCall: `POST /api/customization/save (id=${selectedItem.id})`,
        error: err,
        severity: msg.toLowerCase().includes('bloque') ? 'Bloqueio por Regra / Validação' : 'Erro de Execução',
      });
      onActionNotice(msg);
    } finally {
      setIsLoading(false);
    }
  };

  const handleCopyCode = async () => {
    try {
      await navigator.clipboard.writeText(editorCode);
      onActionNotice('Código copiado para a área de transferência.');
    } catch {
      onActionNotice('Selecione o texto na caixa de código para copiar manualmente.');
    }
  };

  const handlePasteCode = async () => {
    try {
      const clip = await navigator.clipboard.readText();
      if (clip) {
        setEditorCode(clip);
        onActionNotice('Novo código colado no editor! Clique em "Validar e Salvar" para confirmar.');
        return;
      }
    } catch {
      // Clipboard read blocked inside iframe -> open clean paste box
    }
    setPasteBuffer('');
    setShowPasteModal(true);
  };

  const handleDeleteItem = async () => {
    if (!selectedItem) return;
    setIsLoading(true);
    try {
      const resp = await fetch('/api/customization/delete', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ id: selectedItem.id }),
      });
      const data = await resp.json();
      if (!resp.ok) throw new Error(data.error || 'Exclusão bloqueada.');
      onActionNotice(data.message);
      setSelectedItem(null);
      await fetchCatalog();
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Erro ao excluir código.';
      reportWebDiagnosticError({
        title: 'Falha ao excluir item personalizado',
        whereHappened: 'SecondaryModuleViews.tsx -> CustomizationView.handleDeleteItem',
        moment: `Exclusão do item "${selectedItem.id}"`,
        whatCaused: msg,
        triggeringCall: `POST /api/customization/delete (id=${selectedItem.id})`,
        error: err,
        severity: 'Bloqueio por Regra / Validação',
      });
      onActionNotice(msg);
    } finally {
      setIsLoading(false);
    }
  };

  const handleRollbackItem = async (versionId?: string, overrideId?: string) => {
    const targetId = overrideId || selectedItem?.id;
    if (!targetId) return;
    const requiresAdmin = isCentralRestrictionsCatalogItem(targetId, null);
    if (requiresAdmin && !adminToken) {
      setShowCatalogAuthModal(true);
      return;
    }
    setIsLoading(true);
    try {
      const resp = await fetch('/api/customization/rollback', {
        method: 'POST',
        headers: buildAdminAuthHeaders(requiresAdmin ? adminToken : null),
        body: JSON.stringify({ id: targetId, versionId }),
      });
      const data = await resp.json();
      if (resp.status === 401) {
        setAdminToken(null);
        setShowCatalogAuthModal(true);
        throw new Error(data.error || 'Autenticação administrativa necessária.');
      }
      if (!resp.ok) throw new Error(data.error || 'Falha no rollback.');
      onActionNotice(data.message);
      await fetchCatalog();
      if (selectedItem && selectedItem.id === targetId) {
        await openItemEditor(targetId);
      }
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Erro ao restaurar versão.';
      reportWebDiagnosticError({
        title: 'Falha ao restaurar versão (rollback)',
        whereHappened: 'SecondaryModuleViews.tsx -> CustomizationView.handleRollbackItem',
        moment: `Rollback de "${targetId}" (${versionId ?? 'anterior'})`,
        whatCaused: msg,
        triggeringCall: `POST /api/customization/rollback (id=${targetId})`,
        error: err,
      });
      onActionNotice(msg);
    } finally {
      setIsLoading(false);
    }
  };

  const handleCreateFunction = async (e: React.FormEvent) => {
    e.preventDefault();
    const targetCatalogId = selectedGroupId || groups[0]?.id || 'cat_generation';
    if (targetCatalogId === 'cat_restrictions' && !adminToken) {
      setShowCatalogAuthModal(true);
      return;
    }
    setIsLoading(true);
    try {
      const resp = await fetch('/api/customization/create', {
        method: 'POST',
        headers: buildAdminAuthHeaders(adminToken),
        body: JSON.stringify({
          catalogId: targetCatalogId,
          name: newFnName,
          purpose: newFnPurpose,
          language: newFnLang,
          code: newFnCode,
        }),
      });
      const data = await resp.json();
      if (!resp.ok) throw new Error(data.error || 'Erro ao criar função.');
      setShowCreateForm(false);
      setNewFnName('');
      setNewFnPurpose('');
      onActionNotice(data.message);
      await fetchCatalog();
      setSelectedGroupId(targetCatalogId);
      if (data.id) await openItemEditor(data.id);
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Falha ao criar função.';
      reportWebDiagnosticError({
        title: 'Falha ao criar nova função',
        whereHappened: 'SecondaryModuleViews.tsx -> CustomizationView.handleCreateFunction',
        moment: `Criação de "${newFnName || 'sem nome'}" no catálogo "${targetCatalogId}"`,
        whatCaused: msg,
        triggeringCall: `POST /api/customization/create (catalogId=${targetCatalogId})`,
        error: err,
      });
      onActionNotice(msg);
    } finally {
      setIsLoading(false);
    }
  };

  const persistRestrictions = async (
    nextActiveId: RestrictionProfileConfig['id'],
    nextProfiles: RestrictionProfileConfig[],
    noticeMsg: string
  ) => {
    if (!adminToken) {
      setShowCatalogAuthModal(true);
      return;
    }
    onUpdateRestrictions(nextActiveId, nextProfiles);
    try {
      const resp = await fetch('/api/customization/restrictions', {
        method: 'POST',
        headers: buildAdminAuthHeaders(adminToken),
        body: JSON.stringify({
          activeProfileId: nextActiveId,
          profiles: nextProfiles,
        }),
      });
      if (!resp.ok) {
        const errData = await resp.json().catch(() => ({}));
        if (resp.status === 401) {
          setAdminToken(null);
        }
        reportWebDiagnosticError({
          title: 'Falha ao persistir regras de restrição',
          whereHappened: 'SecondaryModuleViews.tsx -> CustomizationView.persistRestrictions',
          moment: `Atualização das restrições do perfil "${nextActiveId}"`,
          whatCaused: errData?.error || `Servidor retornou HTTP ${resp.status}.`,
          triggeringCall: `POST /api/customization/restrictions (profile=${nextActiveId})`,
        });
        onActionNotice(errData?.error || 'Falha ao salvar perfil.');
        return;
      }
      onActionNotice(noticeMsg);
    } catch (err) {
      reportWebDiagnosticError({
        title: 'Erro de comunicação ao salvar restrições',
        whereHappened: 'SecondaryModuleViews.tsx -> CustomizationView.persistRestrictions',
        moment: `Persistência de restrições (${nextActiveId})`,
        whatCaused: err instanceof Error ? err.message : 'Falha de rede ao salvar restrições.',
        triggeringCall: `POST /api/customization/restrictions (profile=${nextActiveId})`,
        error: err,
      });
      onActionNotice('Restrições aplicadas na sessão.');
    }
  };

  const activeGroup = groups.find((g) => g.id === selectedGroupId) || null;
  const activeProfile =
    restrictionProfiles.find((p) => p.id === activeRestrictionProfileId) ||
    restrictionProfiles[0];

  const q = searchQuery.trim().toLowerCase();
  const filteredGroups = q
    ? groups
        .map((g) => ({
          ...g,
          items: g.items.filter(
            (i) =>
              i.name.toLowerCase().includes(q) ||
              i.purpose.toLowerCase().includes(q) ||
              i.relativePath.toLowerCase().includes(q)
          ),
        }))
        .filter((g) => g.title.toLowerCase().includes(q) || g.items.length > 0)
    : groups;

  const renderIndependentModuleArea = (
    moduleKey: 'generation' | 'mask',
    areaTitle: string,
    areaSubtitle: string,
    moduleData: ControlCenterModuleArea | null,
    code: string,
    undoLen: number,
    redoLen: number,
    viewMode: 'Visualizar' | 'Editar',
    setViewMode: (m: 'Visualizar' | 'Editar') => void,
    showModuleDiff: boolean,
    setShowModuleDiff: (v: boolean) => void,
    reasonVal: string,
    setReasonVal: (v: string) => void
  ) => (
    <div className="space-y-2.5 rounded-xl border border-slate-200 bg-white p-3.5 text-xs dark:border-slate-800 dark:bg-slate-900">
      <div className="flex flex-wrap items-start justify-between gap-2">
        <div>
          <p className="text-xs font-bold text-[#1A365D] dark:text-sky-300">{areaTitle}</p>
          <p className="mt-0.5 text-[11px] text-slate-600 dark:text-slate-300">{areaSubtitle}</p>
          {moduleData && (
            <p className="mt-1 font-mono text-[10px] text-slate-500">
              {moduleData.relativePath} • {code.split('\n').length} linhas • SHA-256{' '}
              {moduleData.sha256.slice(0, 12)}...
            </p>
          )}
        </div>
        <span
          className={`shrink-0 rounded px-2 py-0.5 text-[10px] font-semibold ${
            viewMode === 'Editar'
              ? 'bg-amber-100 text-amber-800 dark:bg-amber-950/60 dark:text-amber-200'
              : 'bg-emerald-100 text-emerald-800 dark:bg-emerald-950/60 dark:text-emerald-200'
          }`}
        >
          {viewMode === 'Editar' ? 'Modo Edição' : 'Visualização'}
        </span>
      </div>

      {/* Ações principais explícitas de cada área: Visualizar, Editar, Copiar, Salvar alterações */}
      <div className="grid grid-cols-4 gap-1.5">
        <button
          type="button"
          onClick={() => {
            setShowModuleDiff(false);
            setViewMode('Visualizar');
          }}
          className={`flex items-center justify-center gap-1 rounded-lg border py-1.5 text-[11px] font-semibold ${
            viewMode === 'Visualizar' && !showModuleDiff
              ? 'border-[#1A365D] bg-[#1A365D] text-white'
              : 'border-slate-300 text-slate-700 dark:border-slate-700 dark:text-slate-200'
          }`}
        >
          <Eye className="h-3 w-3" />
          Visualizar
        </button>
        <button
          type="button"
          onClick={() => {
            setShowModuleDiff(false);
            setViewMode('Editar');
          }}
          className={`flex items-center justify-center gap-1 rounded-lg border py-1.5 text-[11px] font-semibold ${
            viewMode === 'Editar' && !showModuleDiff
              ? 'border-[#1A365D] bg-[#1A365D] text-white'
              : 'border-slate-300 text-slate-700 dark:border-slate-700 dark:text-slate-200'
          }`}
        >
          <Code2 className="h-3 w-3" />
          Editar
        </button>
        <button
          type="button"
          onClick={() => void handleModuleCopy(code, areaTitle)}
          className="flex items-center justify-center gap-1 rounded-lg border border-slate-300 py-1.5 text-[11px] font-medium text-slate-700 dark:border-slate-700 dark:text-slate-200"
        >
          <Copy className="h-3 w-3" />
          Copiar
        </button>
        <button
          type="button"
          disabled={isLoading || !moduleData}
          onClick={() => void handleSaveModule(moduleKey)}
          className="flex items-center justify-center gap-1 rounded-lg bg-[#1A365D] py-1.5 text-[11px] font-semibold text-white disabled:opacity-45"
        >
          <Save className="h-3 w-3" />
          Salvar
        </button>
      </div>

      {/* Ferramentas auxiliares: Desfazer, Refazer, Diff vs base */}
      <div className="grid grid-cols-3 gap-1.5">
        <button
          type="button"
          disabled={undoLen === 0 || viewMode !== 'Editar'}
          onClick={() => {
            if (moduleKey === 'generation') {
              const prev = genUndoStack[genUndoStack.length - 1];
              setGenUndoStack((s) => s.slice(0, -1));
              setGenRedoStack((s) => [...s.slice(-24), genEditorCode]);
              setGenEditorCode(prev);
            } else {
              const prev = maskUndoStack[maskUndoStack.length - 1];
              setMaskUndoStack((s) => s.slice(0, -1));
              setMaskRedoStack((s) => [...s.slice(-24), maskEditorCode]);
              setMaskEditorCode(prev);
            }
          }}
          className="flex items-center justify-center gap-1 rounded-lg border border-slate-300 py-1 text-[10px] font-medium disabled:opacity-40 dark:border-slate-700"
        >
          <Undo2 className="h-3 w-3" />
          Desfazer
        </button>
        <button
          type="button"
          disabled={redoLen === 0 || viewMode !== 'Editar'}
          onClick={() => {
            if (moduleKey === 'generation') {
              const next = genRedoStack[genRedoStack.length - 1];
              setGenRedoStack((s) => s.slice(0, -1));
              setGenUndoStack((s) => [...s.slice(-24), genEditorCode]);
              setGenEditorCode(next);
            } else {
              const next = maskRedoStack[maskRedoStack.length - 1];
              setMaskRedoStack((s) => s.slice(0, -1));
              setMaskUndoStack((s) => [...s.slice(-24), maskEditorCode]);
              setMaskEditorCode(next);
            }
          }}
          className="flex items-center justify-center gap-1 rounded-lg border border-slate-300 py-1 text-[10px] font-medium disabled:opacity-40 dark:border-slate-700"
        >
          <Redo2 className="h-3 w-3" />
          Refazer
        </button>
        <button
          type="button"
          onClick={() => setShowModuleDiff(!showModuleDiff)}
          className="rounded-lg border border-slate-300 py-1 text-[10px] font-medium dark:border-slate-700"
        >
          {showModuleDiff ? 'Ocultar Diff' : 'Ver Diff'}
        </button>
      </div>

      {showModuleDiff && moduleData ? (
        <div className="max-h-60 overflow-y-auto rounded-lg border border-slate-300 bg-slate-950 p-2 font-mono text-[10px] text-slate-200">
          {computeLineDiff(moduleData.originalCode, code).lines
            .slice(0, 180)
            .map((entry, idx) => (
              <div
                key={`${moduleKey}_diff_${idx}`}
                className={
                  entry.kind === 'add'
                    ? 'text-emerald-300'
                    : entry.kind === 'del'
                      ? 'text-rose-300'
                      : 'text-slate-400'
                }
              >
                {entry.kind === 'add' ? '+ ' : entry.kind === 'del' ? '- ' : '  '}
                {entry.text}
              </div>
            ))}
        </div>
      ) : (
        <textarea
          rows={11}
          readOnly={viewMode === 'Visualizar'}
          value={code}
          onChange={(e) => mutateModuleCode(moduleKey, e.target.value)}
          aria-label={`Código de ${areaTitle}`}
          className="w-full rounded-xl border border-slate-300 bg-slate-950 p-2.5 font-mono text-[11px] leading-relaxed text-slate-100 focus:border-[#1A365D] focus:outline-none dark:border-slate-700"
        />
      )}

      <div className="grid grid-cols-1 gap-1.5 sm:grid-cols-3">
        <input
          type="text"
          value={reasonVal}
          onChange={(e) => setReasonVal(e.target.value)}
          placeholder="Motivo da alteração"
          className="rounded-lg border border-slate-300 bg-white px-2.5 py-1.5 text-[11px] sm:col-span-2 dark:border-slate-700 dark:bg-slate-950"
        />
        <button
          type="button"
          disabled={isLoading || !moduleData}
          onClick={() => void handleRollbackModule(moduleKey)}
          className="flex items-center justify-center gap-1 rounded-lg border border-slate-300 py-1.5 text-[11px] font-medium text-slate-700 disabled:opacity-45 dark:border-slate-700 dark:text-slate-200"
        >
          <RotateCcw className="h-3 w-3" />
          Restaurar base
        </button>
      </div>

      <button
        type="button"
        disabled={isLoading || !moduleData}
        onClick={() => void handleSaveModule(moduleKey)}
        className="flex w-full items-center justify-center gap-1.5 rounded-xl bg-[#1A365D] py-2 text-xs font-semibold text-white disabled:opacity-45"
      >
        <Save className="h-3.5 w-3.5" />
        Salvar alterações ({moduleKey === 'generation' ? 'Motor de Geração' : 'Motor de Máscaras'})
      </button>

      {moduleData && moduleData.versions.length > 0 && (
        <div className="max-h-28 space-y-1 overflow-y-auto rounded-lg border border-slate-200 p-2 dark:border-slate-800">
          <p className="text-[10px] font-semibold text-slate-600 dark:text-slate-300">
            Versões salvas / backups automáticos ({moduleData.versions.length}):
          </p>
          {moduleData.versions.map((v) => (
            <div key={v.versionId} className="flex items-center justify-between gap-2 text-[10px]">
              <span className="truncate font-mono text-slate-500">
                {v.savedAtIso} • {v.sha256.slice(0, 8)} • {v.reason}
              </span>
              <button
                type="button"
                onClick={() => void handleRollbackModule(moduleKey, v.versionId)}
                className="shrink-0 font-semibold text-[#1A365D] dark:text-sky-300"
              >
                Restaurar
              </button>
            </div>
          ))}
        </div>
      )}
    </div>
  );

  return (
    <div className="space-y-3">
      <StatusStrip
        state={isLoading || authBusy ? 'Processando' : 'Concluído'}
        detail={
          mainTab === 'Central de Controle'
            ? adminToken
              ? `Central de Controle liberada (${authStatus.adminUsername || 'admin'})`
              : 'Central de Controle das Restrições (Login obrigatório)'
            : selectedItem
              ? `${selectedItem.status} • ${selectedItem.language}`
              : activeGroup
                ? `Subcatálogo (${activeGroup.items.length} itens)`
                : `${groups.length} classificações no catálogo`
        }
      />

      <div className="grid grid-cols-2 gap-1.5">
        {(['Catálogo', 'Central de Controle'] as const).map((tab) => (
          <button
            key={tab}
            type="button"
            onClick={() => {
              setMainTab(tab);
              if (tab === 'Central de Controle' && adminToken) {
                void loadControlCenterModules(adminToken);
              }
            }}
            className={`rounded-lg border py-1.5 text-xs font-semibold ${
              mainTab === tab
                ? 'border-[#1A365D] bg-[#1A365D] text-white'
                : 'border-slate-200 bg-white text-slate-600 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-300'
            }`}
          >
            {tab === 'Catálogo'
              ? 'Catálogo e Códigos'
              : 'CENTRAL DE CONTROLE DAS RESTRIÇÕES'}
          </button>
        ))}
      </div>

      {mainTab === 'Catálogo' && (
        <div className="space-y-2.5">
          {selectedItem ? (
            <div className="space-y-2.5">
              <button
                type="button"
                onClick={() => setSelectedItem(null)}
                className="flex items-center gap-1 text-xs font-semibold text-[#1A365D] dark:text-sky-300"
              >
                <ArrowLeft className="h-3.5 w-3.5" />
                Voltar para Subcatálogo
              </button>

              <div className="rounded-xl border border-slate-200 bg-white p-3 text-xs dark:border-slate-800 dark:bg-slate-900">
                <div className="flex items-start justify-between gap-2">
                  <p className="font-bold text-slate-900 dark:text-slate-100">
                    {selectedItem.isGeneralEngine ? '⚙️ ' : ''}
                    {selectedItem.name}
                  </p>
                  <span
                    className={`shrink-0 rounded px-1.5 py-0.5 text-[10px] font-semibold ${
                      selectedItem.status === 'Requer Rebuild APK'
                        ? 'bg-amber-100 text-amber-800 dark:bg-amber-950/60 dark:text-amber-200'
                        : 'bg-emerald-100 text-emerald-800 dark:bg-emerald-950/60 dark:text-emerald-200'
                    }`}
                  >
                    {selectedItem.status}
                  </span>
                </div>
                <p className="mt-1 font-mono text-[10px] text-slate-500">
                  {selectedItem.relativePath} • {selectedItem.language}
                </p>
                <p className="mt-1 text-[11px] text-slate-600 dark:text-slate-300">
                  {selectedItem.purpose}
                </p>
                <p className="mt-1 text-[10px] text-slate-500">
                  SHA-256: <span className="font-mono">{selectedItem.sha256.slice(0, 18)}...</span>{' '}
                  • Depende de: {selectedItem.dependencies.join(', ') || 'nenhuma'}
                </p>
              </div>

              {(() => {
                const isCatalogRestrictionsLocked =
                  isCentralRestrictionsCatalogItem(selectedItem.id, selectedItem.relativePath) &&
                  !adminToken;
                return (
                  <>
                    {isCatalogRestrictionsLocked && (
                      <div className="rounded-xl border border-amber-300 bg-amber-50 p-2.5 text-xs dark:border-amber-800 dark:bg-amber-950/30">
                        <p className="flex items-center gap-1.5 font-bold text-amber-900 dark:text-amber-200">
                          <Lock className="h-3.5 w-3.5" />
                          Módulo de restrições protegido por login administrativo
                        </p>
                        <button
                          type="button"
                          onClick={() => setShowCatalogAuthModal(true)}
                          className="mt-2 w-full rounded-lg bg-[#1A365D] py-1.5 text-[11px] font-semibold text-white"
                        >
                          Fazer login administrativo
                        </button>
                      </div>
                    )}

                    <div className="grid grid-cols-4 gap-1">
                      <button
                        type="button"
                        onClick={() => void handleCopyCode()}
                        className="flex items-center justify-center gap-1 rounded-lg border border-slate-300 bg-white py-1.5 text-[11px] font-medium text-slate-700 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-200"
                      >
                        <Copy className="h-3 w-3" />
                        Copiar
                      </button>
                      <button
                        type="button"
                        disabled={isCatalogRestrictionsLocked}
                        onClick={() => void handlePasteCode()}
                        className="flex items-center justify-center gap-1 rounded-lg border border-slate-300 bg-white py-1.5 text-[11px] font-medium text-slate-700 disabled:opacity-40 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-200"
                      >
                        <ClipboardPaste className="h-3 w-3" />
                        Colar
                      </button>
                      <button
                        type="button"
                        onClick={() => setShowDiff((d) => !d)}
                        className="rounded-lg border border-slate-300 bg-white py-1.5 text-[11px] font-medium text-slate-700 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-200"
                      >
                        {showDiff ? 'Editor' : 'Diff'}
                      </button>
                      <button
                        type="button"
                        disabled={selectedItem.isProtectedCore || isLoading || isCatalogRestrictionsLocked}
                        onClick={() => void handleDeleteItem()}
                        className="flex items-center justify-center gap-1 rounded-lg border border-rose-300 bg-rose-50 py-1.5 text-[11px] font-medium text-rose-700 disabled:opacity-40 dark:border-rose-900 dark:bg-rose-950/40 dark:text-rose-200"
                      >
                        <Trash2 className="h-3 w-3" />
                        Excluir
                      </button>
                    </div>

                    {showDiff ? (
                      (() => {
                        const diffResult = computeLineDiff(selectedItem.originalCode, editorCode);
                        const visibleLines =
                          diffResult.additions === 0 && diffResult.deletions === 0
                            ? diffResult.lines
                            : diffResult.lines.filter(
                                (line, idx, arr) =>
                                  line.kind !== 'context' ||
                                  arr[idx - 1]?.kind !== 'context' ||
                                  arr[idx + 1]?.kind !== 'context'
                              );
                        return (
                          <div className="max-h-64 overflow-y-auto rounded-xl border border-slate-300 bg-slate-950 p-2.5 font-mono text-[10px] text-slate-200">
                            <div className="mb-1.5 flex items-center justify-between border-b border-slate-800 pb-1">
                              <span className="text-emerald-400">
                                Diff vs original ({selectedItem.originalCode === editorCode ? 'sem alterações' : `+${diffResult.additions} / -${diffResult.deletions}`})
                              </span>
                              <span className="text-slate-400">
                                {selectedItem.originalCode.split('\n').length} → {editorCode.split('\n').length} linhas
                              </span>
                            </div>
                            <div className="space-y-0.5">
                              {visibleLines.slice(0, 300).map((entry, idx) => (
                                <div
                                  key={`${entry.kind}_${idx}`}
                                  className={`whitespace-pre-wrap px-1 ${
                                    entry.kind === 'add'
                                      ? 'bg-emerald-950/60 text-emerald-300'
                                      : entry.kind === 'del'
                                        ? 'bg-rose-950/60 text-rose-300'
                                        : 'text-slate-400'
                                  }`}
                                >
                                  {entry.kind === 'add' ? '+ ' : entry.kind === 'del' ? '- ' : '  '}
                                  {entry.text}
                                </div>
                              ))}
                            </div>
                          </div>
                        );
                      })()
                    ) : (
                      <textarea
                        rows={10}
                        readOnly={isCatalogRestrictionsLocked}
                        value={editorCode}
                        onChange={(e) => setEditorCode(e.target.value)}
                        className="w-full rounded-xl border border-slate-300 bg-slate-950 p-2.5 font-mono text-[11px] leading-relaxed text-slate-100 focus:border-[#1A365D] focus:outline-none dark:border-slate-700"
                      />
                    )}
                  </>
                );
              })()}

              {showPasteModal && (
                <div className="space-y-2 rounded-xl border border-[#1A365D]/40 bg-white p-2.5 dark:bg-slate-900">
                  <p className="text-[11px] font-semibold">Colar código novo abaixo:</p>
                  <textarea
                    rows={4}
                    value={pasteBuffer}
                    onChange={(e) => setPasteBuffer(e.target.value)}
                    placeholder="Cole o novo código aqui..."
                    className="w-full rounded-lg border border-slate-300 bg-slate-950 p-2 font-mono text-[11px] text-slate-100"
                  />
                  <div className="flex justify-end gap-1.5">
                    <button
                      type="button"
                      onClick={() => setShowPasteModal(false)}
                      className="rounded-lg px-2.5 py-1 text-xs text-slate-500"
                    >
                      Cancelar
                    </button>
                    <button
                      type="button"
                      onClick={() => {
                        if (pasteBuffer.trim()) {
                          setEditorCode(pasteBuffer);
                          onActionNotice('Novo código aplicado no editor. Clique em Validar e Salvar.');
                        }
                        setShowPasteModal(false);
                      }}
                      className="rounded-lg bg-[#1A365D] px-3 py-1 text-xs font-semibold text-white"
                    >
                      Aplicar colagem
                    </button>
                  </div>
                </div>
              )}

              <input
                type="text"
                value={saveReason}
                onChange={(e) => setSaveReason(e.target.value)}
                placeholder="Motivo da alteração (vai para o log SHA-256)"
                className="w-full rounded-lg border border-slate-300 bg-white px-2.5 py-1.5 text-xs dark:border-slate-700 dark:bg-slate-950"
              />

              <div className="grid grid-cols-2 gap-2">
                <button
                  type="button"
                  disabled={isLoading}
                  onClick={() => void handleRollbackItem()}
                  className="flex items-center justify-center gap-1 rounded-xl border border-slate-300 py-2 text-xs font-medium text-slate-700 dark:border-slate-700 dark:text-slate-200"
                >
                  <RotateCcw className="h-3.5 w-3.5" />
                  Restaurar original
                </button>
                <button
                  type="button"
                  disabled={isLoading}
                  onClick={() => void handleSaveCode()}
                  className="flex items-center justify-center gap-1 rounded-xl bg-[#1A365D] py-2 text-xs font-semibold text-white disabled:opacity-50"
                >
                  <Save className="h-3.5 w-3.5" />
                  Validar e Salvar
                </button>
              </div>

              {selectedItem.versions.length > 0 && (
                <div className="rounded-xl border border-slate-200 bg-white p-2.5 text-[11px] dark:border-slate-800 dark:bg-slate-900">
                  <p className="font-semibold">
                    Backups automáticos desta função ({selectedItem.versions.length}):
                  </p>
                  <div className="mt-1 max-h-40 space-y-1 overflow-y-auto">
                    {selectedItem.versions.map((v) => (
                      <div key={v.versionId} className="flex items-center justify-between gap-2">
                        <span className="truncate font-mono text-[10px] text-slate-500">
                          {v.savedAtIso} • {v.sha256.slice(0, 10)}... • {v.reason}
                        </span>
                        <button
                          type="button"
                          onClick={() => void handleRollbackItem(v.versionId)}
                          className="shrink-0 font-semibold text-[#1A365D] dark:text-sky-300"
                        >
                          Voltar
                        </button>
                      </div>
                    ))}
                  </div>
                </div>
              )}
            </div>
          ) : activeGroup ? (
            <div className="space-y-2.5">
              <div className="flex items-center justify-between">
                <button
                  type="button"
                  onClick={() => setSelectedGroupId(null)}
                  className="flex items-center gap-1 text-xs font-semibold text-[#1A365D] dark:text-sky-300"
                >
                  <ArrowLeft className="h-3.5 w-3.5" />
                  Catálogos
                </button>
                <button
                  type="button"
                  onClick={() => setShowCreateForm((s) => !s)}
                  className="flex items-center gap-1 rounded-lg bg-[#1A365D] px-2.5 py-1 text-[11px] font-semibold text-white"
                >
                  <FilePlus2 className="h-3 w-3" />
                  Nova função
                </button>
              </div>

              <div className="rounded-xl border border-slate-200 bg-white p-3 dark:border-slate-800 dark:bg-slate-900">
                <p className="text-xs font-bold text-slate-900 dark:text-slate-100">
                  {activeGroup.title}
                </p>
                <p className="mt-0.5 text-[11px] text-slate-500 dark:text-slate-400">
                  {activeGroup.description}
                </p>
              </div>

              {showCreateForm && (
                <form
                  onSubmit={handleCreateFunction}
                  className="space-y-2 rounded-xl border border-[#1A365D]/40 bg-white p-3 dark:bg-slate-900"
                >
                  <p className="text-xs font-bold">Criar código no subcatálogo</p>
                  <input
                    type="text"
                    value={newFnName}
                    onChange={(e) => setNewFnName(e.target.value)}
                    placeholder="Nome da função ou passo"
                    className="w-full rounded-lg border border-slate-300 px-2.5 py-1.5 text-xs dark:border-slate-700 dark:bg-slate-950"
                  />
                  <input
                    type="text"
                    value={newFnPurpose}
                    onChange={(e) => setNewFnPurpose(e.target.value)}
                    placeholder="Finalidade"
                    className="w-full rounded-lg border border-slate-300 px-2.5 py-1.5 text-xs dark:border-slate-700 dark:bg-slate-950"
                  />
                  <select
                    value={newFnLang}
                    onChange={(e) => setNewFnLang(e.target.value)}
                    className="w-full rounded-lg border border-slate-300 px-2.5 py-1.5 text-xs dark:border-slate-700 dark:bg-slate-950"
                  >
                    <option value="TypeScript">TypeScript</option>
                    <option value="Python">Python</option>
                    <option value="Kotlin">Kotlin</option>
                    <option value="JSON">JSON</option>
                  </select>
                  <textarea
                    rows={4}
                    value={newFnCode}
                    onChange={(e) => setNewFnCode(e.target.value)}
                    className="w-full rounded-lg border border-slate-300 bg-slate-950 p-2 font-mono text-[11px] text-slate-100"
                  />
                  <button
                    type="submit"
                    className="w-full rounded-lg bg-[#1A365D] py-2 text-xs font-semibold text-white"
                  >
                    Criar e abrir no editor
                  </button>
                </form>
              )}

              {activeGroup.items
                .filter((i) => i.isGeneralEngine)
                .map((item) => (
                  <button
                    key={item.id}
                    type="button"
                    onClick={() => void openItemEditor(item.id)}
                    className="w-full rounded-xl border-2 border-[#1A365D]/50 bg-[#1A365D]/5 p-3 text-left transition hover:bg-[#1A365D]/10 dark:border-sky-500/40 dark:bg-sky-950/30"
                  >
                    <div className="flex items-center justify-between gap-2">
                      <span className="flex items-center gap-1.5 text-xs font-bold text-[#1A365D] dark:text-sky-300">
                        <Code2 className="h-4 w-4" />
                        {item.name}
                      </span>
                      <ChevronRight className="h-4 w-4 shrink-0 text-[#1A365D] dark:text-sky-300" />
                    </div>
                    <p className="mt-1 text-[11px] text-slate-600 dark:text-slate-300">
                      {item.purpose}
                    </p>
                    <p className="mt-1 font-mono text-[10px] text-slate-500">
                      {item.relativePath} • Clique para visualizar / editar / salvar
                    </p>
                  </button>
                ))}

              <p className="text-[11px] font-bold uppercase tracking-wide text-slate-500">
                Subcatálogo — Passos e Funções ({activeGroup.items.filter((i) => !i.isGeneralEngine).length})
              </p>

              <div className="space-y-2">
                {activeGroup.items
                  .filter((i) => !i.isGeneralEngine)
                  .map((item) => (
                    <button
                      key={item.id}
                      type="button"
                      onClick={() => void openItemEditor(item.id)}
                      className="w-full rounded-xl border border-slate-200 bg-white p-3 text-left transition hover:border-[#1A365D] dark:border-slate-800 dark:bg-slate-900"
                    >
                      <div className="flex items-center justify-between gap-2">
                        <span className="text-xs font-semibold text-slate-900 dark:text-slate-100">
                          {item.name}
                        </span>
                        <ChevronRight className="h-4 w-4 shrink-0 text-slate-400" />
                      </div>
                      <p className="mt-1 text-[11px] text-slate-500 dark:text-slate-400">
                        {item.purpose}
                      </p>
                      <div className="mt-1.5 flex items-center justify-between text-[10px] text-slate-500">
                        <span className="truncate pr-2 font-mono">{item.relativePath}</span>
                        <span className="shrink-0 font-semibold text-[#1A365D] dark:text-sky-300">
                          {item.language}
                        </span>
                      </div>
                    </button>
                  ))}
              </div>
            </div>
          ) : (
            <div className="space-y-2.5">
              <div className="flex gap-1.5">
                <div className="relative flex-1">
                  <Search className="absolute left-2.5 top-2.5 h-3.5 w-3.5 text-slate-400" />
                  <input
                    type="text"
                    value={searchQuery}
                    onChange={(e) => setSearchQuery(e.target.value)}
                    placeholder="Buscar catálogo, passo, motor ou função..."
                    className="w-full rounded-xl border border-slate-300 bg-white py-2 pl-8 pr-3 text-xs dark:border-slate-700 dark:bg-slate-950"
                  />
                </div>
                <button
                  type="button"
                  onClick={() => {
                    setSelectedGroupId(groups[0]?.id || 'cat_generation');
                    setShowCreateForm(true);
                  }}
                  className="flex shrink-0 items-center gap-1 rounded-xl bg-[#1A365D] px-2.5 text-xs font-semibold text-white"
                >
                  <FilePlus2 className="h-3.5 w-3.5" />
                  Novo
                </button>
              </div>

              <div className="space-y-2">
                {filteredGroups.map((group) => (
                  <button
                    key={group.id}
                    type="button"
                    onClick={() => setSelectedGroupId(group.id)}
                    className="w-full rounded-xl border border-slate-200 bg-white p-3 text-left transition hover:border-[#1A365D] dark:border-slate-800 dark:bg-slate-900"
                  >
                    <div className="flex items-center justify-between gap-2">
                      <span className="text-xs font-bold text-slate-900 dark:text-slate-100">
                        {group.title}
                      </span>
                      <span className="flex items-center gap-1 rounded-md bg-slate-100 px-2 py-0.5 text-[10px] font-semibold text-[#1A365D] dark:bg-slate-800 dark:text-sky-300">
                        {group.items.length} itens
                        <ChevronRight className="h-3 w-3" />
                      </span>
                    </div>
                    <p className="mt-1 text-[11px] text-slate-500 dark:text-slate-400">
                      {group.description}
                    </p>
                  </button>
                ))}
              </div>

              {deletedItems.length > 0 && (
                <div className="rounded-xl border border-amber-300 bg-amber-50/70 p-3 text-xs dark:border-amber-800 dark:bg-amber-950/30">
                  <p className="font-bold text-amber-900 dark:text-amber-200">
                    Itens excluídos com backup ({deletedItems.length})
                  </p>
                  <div className="mt-1.5 space-y-1.5">
                    {deletedItems.map((del) => (
                      <div key={del.id} className="flex items-center justify-between gap-2 text-[11px]">
                        <div className="min-w-0">
                          <p className="truncate font-semibold text-slate-800 dark:text-slate-100">{del.name}</p>
                          <p className="truncate font-mono text-[10px] text-slate-500">{del.relativePath}</p>
                        </div>
                        <button
                          type="button"
                          disabled={isLoading}
                          onClick={() => void handleRollbackItem(undefined, del.id)}
                          className="shrink-0 rounded-lg bg-[#1A365D] px-2.5 py-1 text-[10px] font-semibold text-white disabled:opacity-50"
                        >
                          Restaurar
                        </button>
                      </div>
                    ))}
                  </div>
                </div>
              )}
            </div>
          )}
        </div>
      )}

      {mainTab === 'Central de Controle' && (
        <div className="space-y-3">
          {!adminToken ? (
            /* TELA DE LOGIN ADMINISTRATIVO OBRIGATÓRIO DA CENTRAL DE CONTROLE */
            <form
              onSubmit={(e) => void handleAdminAuthSubmit(e)}
              className="space-y-3 rounded-xl border border-amber-300 bg-white p-4 text-xs shadow-xs dark:border-amber-800 dark:bg-slate-900"
            >
              <div className="flex items-center gap-2">
                <Lock className="h-4 w-4 text-amber-600" />
                <div>
                  <p className="text-xs font-bold text-slate-900 dark:text-slate-100">
                    CENTRAL DE CONTROLE DAS RESTRIÇÕES
                  </p>
                  <p className="text-[11px] text-slate-500 dark:text-slate-400">
                    {authStatus.configured
                      ? 'Acesso protegido por login administrativo. Autentique-se para gerenciar os Módulos 1 e 2.'
                      : 'Primeiro acesso: defina o usuário e a senha administrativos da Central.'}
                  </p>
                </div>
              </div>

              <div className="space-y-2">
                <input
                  type="text"
                  value={authUsername}
                  onChange={(e) => setAuthUsername(e.target.value)}
                  placeholder="Usuário administrativo"
                  autoComplete="username"
                  className="w-full rounded-xl border border-slate-300 px-3 py-2 text-xs dark:border-slate-700 dark:bg-slate-950"
                />
                <div className="relative">
                  <input
                    type={showAuthPassword ? 'text' : 'password'}
                    value={authPassword}
                    onChange={(e) => setAuthPassword(e.target.value)}
                    placeholder={
                      authStatus.configured
                        ? 'Senha administrativa'
                        : 'Nova senha administrativa (mín. 6 caracteres)'
                    }
                    autoComplete={authStatus.configured ? 'current-password' : 'new-password'}
                    className="w-full rounded-xl border border-slate-300 px-3 py-2 pr-9 text-xs dark:border-slate-700 dark:bg-slate-950"
                  />
                  <button
                    type="button"
                    onClick={() => setShowAuthPassword((s) => !s)}
                    className="absolute right-2.5 top-2 text-slate-400"
                  >
                    {showAuthPassword ? <EyeOff className="h-4 w-4" /> : <Eye className="h-4 w-4" />}
                  </button>
                </div>
                {authError && (
                  <p className="text-[11px] font-medium text-rose-600 dark:text-rose-400">
                    {authError}
                  </p>
                )}
              </div>

              <button
                type="submit"
                disabled={authBusy}
                className="flex w-full items-center justify-center gap-1.5 rounded-xl bg-[#1A365D] py-2.5 text-xs font-semibold text-white disabled:opacity-50"
              >
                {authBusy ? <Loader2 className="h-4 w-4 animate-spin" /> : <Shield className="h-4 w-4" />}
                {authStatus.configured
                  ? 'Entrar na Central de Controle'
                  : 'Cadastrar Administrador e Entrar'}
              </button>
            </form>
          ) : (
            /* ÁREA AUTENTICADA: A) MOTOR DE GERAÇÃO E B) MOTOR DE MÁSCARAS */
            <>
              <div className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-emerald-300 bg-emerald-50/70 p-3 text-xs dark:border-emerald-800 dark:bg-emerald-950/30">
                <div>
                  <p className="flex items-center gap-1.5 font-bold text-slate-900 dark:text-slate-100">
                    <Unlock className="h-3.5 w-3.5 text-emerald-600" />
                    CENTRAL DE CONTROLE DAS RESTRIÇÕES
                  </p>
                  <p className="mt-0.5 text-[11px] text-slate-600 dark:text-slate-300">
                    Administrador: <span className="font-semibold">{authStatus.adminUsername}</span> •
                    Apenas estes dois módulos governam geração e edição de imagens.
                  </p>
                </div>
                <button
                  type="button"
                  onClick={() => void handleAdminLogout()}
                  className="rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-[11px] font-semibold text-slate-700 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-200"
                >
                  Encerrar Sessão
                </button>
              </div>

              {/* A) MOTOR DE GERAÇÃO E SUAS RESTRIÇÕES */}
              {renderIndependentModuleArea(
                'generation',
                'A) MOTOR DE GERAÇÃO E SUAS RESTRIÇÕES (Módulo 1)',
                'Prompts positivos/negativos, proteção de menores, abuso sexual, não consensual, pessoas reais, fraude e pré-inferência.',
                genModule,
                genEditorCode,
                genUndoStack.length,
                genRedoStack.length,
                genViewMode,
                setGenViewMode,
                genShowDiff,
                setGenShowDiff,
                genSaveReason,
                setGenSaveReason
              )}

              {/* B) MOTOR DE MÁSCARAS E SUAS RESTRIÇÕES */}
              {renderIndependentModuleArea(
                'mask',
                'B) MOTOR DE MÁSCARAS E SUAS RESTRIÇÕES (Módulo 2)',
                'Seleção pré-edição, aprovação SHA-256, regiões editáveis/travadas, proteção de pessoas e menores, original vs pretendido e portão pré-INPAINT.',
                maskModule,
                maskEditorCode,
                maskUndoStack.length,
                maskRedoStack.length,
                maskViewMode,
                setMaskViewMode,
                maskShowDiff,
                setMaskShowDiff,
                maskSaveReason,
                setMaskSaveReason
              )}

              {/* PERFIS E REGRAS CONFIGURÁVEIS APLICADOS PELOS MÓDULOS 1 E 2 */}
              {activeProfile && (
                <div className="space-y-2 rounded-xl border border-slate-200 bg-white p-3 text-xs dark:border-slate-800 dark:bg-slate-900">
                  <p className="font-bold text-slate-900 dark:text-slate-100">
                    Perfis e Regras Lidos pelos Módulos 1 e 2
                  </p>

                  <div className="flex gap-1.5 overflow-x-auto pb-1">
                    {restrictionProfiles.map((p) => (
                      <button
                        key={p.id}
                        type="button"
                        onClick={() =>
                          void persistRestrictions(
                            p.id,
                            restrictionProfiles,
                            `Perfil de restrição ativado: ${p.id}.`
                          )
                        }
                        className={`shrink-0 rounded-lg border px-2.5 py-1 text-[11px] font-medium ${
                          activeRestrictionProfileId === p.id
                            ? 'border-[#1A365D] bg-[#1A365D] text-white'
                            : 'border-slate-200 bg-white text-slate-600 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-300'
                        }`}
                      >
                        {p.id}
                      </button>
                    ))}
                  </div>

                  <p className="text-[11px] text-slate-500 dark:text-slate-400">
                    Perfil ativo: <span className="font-semibold">{activeProfile.id}</span> —{' '}
                    {activeProfile.description}
                  </p>

                  <div className="space-y-2">
                    {activeProfile.rules.map((rule) => (
                      <div
                        key={rule.id}
                        className="rounded-lg border border-slate-200 p-2.5 dark:border-slate-800"
                      >
                        <div className="flex items-start justify-between gap-2">
                          <div>
                            <p className="flex items-center gap-1 font-semibold text-slate-900 dark:text-slate-100">
                              {rule.immutable && <Lock className="h-3.5 w-3.5 text-amber-600" />}
                              {rule.title}
                            </p>
                            <p className="mt-0.5 text-[11px] text-slate-500 dark:text-slate-400">
                              {rule.description} • Escopo: {rule.scope}
                            </p>
                          </div>
                          <input
                            type="checkbox"
                            disabled={rule.immutable}
                            checked={rule.enabled}
                            onChange={(e) => {
                              const updated = restrictionProfiles.map((prof) =>
                                prof.id !== activeProfile.id
                                  ? prof
                                  : {
                                      ...prof,
                                      rules: prof.rules.map((r) =>
                                        r.id === rule.id && !r.immutable
                                          ? { ...r, enabled: e.target.checked }
                                          : r
                                      ),
                                    }
                              );
                              void persistRestrictions(
                                activeProfile.id,
                                updated,
                                `Regra "${rule.title}" ${e.target.checked ? 'ativada' : 'desativada'}.`
                              );
                            }}
                            className="mt-0.5 accent-[#1A365D]"
                          />
                        </div>

                        {!rule.immutable && (
                          <input
                            type="text"
                            value={rule.blockedTerms.join(', ')}
                            onChange={(e) => {
                              const terms = e.target.value
                                .split(',')
                                .map((t) => t.trim())
                                .filter(Boolean);
                              const updated = restrictionProfiles.map((prof) =>
                                prof.id !== activeProfile.id
                                  ? prof
                                  : {
                                      ...prof,
                                      rules: prof.rules.map((r) =>
                                        r.id === rule.id ? { ...r, blockedTerms: terms } : r
                                      ),
                                    }
                              );
                              onUpdateRestrictions(activeProfile.id, updated);
                            }}
                            onBlur={() =>
                              void persistRestrictions(
                                activeProfile.id,
                                restrictionProfiles,
                                'Termos de restrição atualizados.'
                              )
                            }
                            placeholder="Termos bloqueados separados por vírgula"
                            className="mt-2 w-full rounded-lg border border-slate-300 bg-white px-2 py-1 text-[11px] dark:border-slate-700 dark:bg-slate-950"
                          />
                        )}
                      </div>
                    ))}
                  </div>

                  <div className="space-y-2 border-t border-slate-200 pt-2 dark:border-slate-800">
                    <p className="font-semibold text-slate-900 dark:text-slate-100">
                      Adicionar regra ao perfil {activeProfile.id}
                    </p>
                    <input
                      type="text"
                      value={newRuleTitle}
                      onChange={(e) => setNewRuleTitle(e.target.value)}
                      placeholder="Nome da regra"
                      className="w-full rounded-lg border border-slate-300 px-2.5 py-1.5 text-xs dark:border-slate-700 dark:bg-slate-950"
                    />
                    <div className="flex gap-1.5">
                      <input
                        type="text"
                        value={newRuleTerms}
                        onChange={(e) => setNewRuleTerms(e.target.value)}
                        placeholder="Termos separados por vírgula"
                        className="flex-1 rounded-lg border border-slate-300 px-2.5 py-1.5 text-xs dark:border-slate-700 dark:bg-slate-950"
                      />
                      <select
                        value={newRuleScope}
                        onChange={(e) =>
                          setNewRuleScope(e.target.value as RestrictionRuleItem['scope'])
                        }
                        className="rounded-lg border border-slate-300 px-2 py-1.5 text-xs dark:border-slate-700 dark:bg-slate-950"
                      >
                        <option value="Prompt">Prompt</option>
                        <option value="Entrada">Entrada</option>
                        <option value="Saída">Saída</option>
                      </select>
                    </div>
                    <button
                      type="button"
                      onClick={() => {
                        if (!newRuleTitle.trim()) {
                          onActionNotice('Informe o título da nova regra.');
                          return;
                        }
                        const newRule: RestrictionRuleItem = {
                          id: `rule_${Date.now()}`,
                          title: newRuleTitle.trim(),
                          description: 'Regra configurada na Central de Controle das Restrições.',
                          scope: newRuleScope,
                          enabled: true,
                          immutable: false,
                          blockedTerms: newRuleTerms
                            .split(',')
                            .map((s) => s.trim())
                            .filter(Boolean),
                        };
                        const updated = restrictionProfiles.map((prof) =>
                          prof.id !== activeProfile.id
                            ? prof
                            : { ...prof, rules: [...prof.rules, newRule] }
                        );
                        setNewRuleTitle('');
                        setNewRuleTerms('');
                        void persistRestrictions(
                          activeProfile.id,
                          updated,
                          `Regra "${newRule.title}" adicionada ao perfil ${activeProfile.id}.`
                        );
                      }}
                      className="w-full rounded-lg bg-[#1A365D] py-2 text-xs font-semibold text-white"
                    >
                      Adicionar regra ao perfil {activeProfile.id}
                    </button>
                  </div>
                </div>
              )}
            </>
          )}

          {/* Histórico de acessos administrativos do servidor */}
          <div className="rounded-xl border border-slate-200 bg-white p-3 text-xs dark:border-slate-800 dark:bg-slate-900">
            <p className="font-semibold text-slate-900 dark:text-slate-100">
              Registro administrativo de acessos ({authStatus.attemptHistory.length})
            </p>
            {authStatus.attemptHistory.length === 0 ? (
              <p className="mt-1 text-[11px] text-slate-500">
                Nenhuma tentativa administrativa registrada ainda.
              </p>
            ) : (
              <div className="mt-1.5 max-h-32 space-y-1 overflow-y-auto">
                {authStatus.attemptHistory.slice(0, 10).map((item) => (
                  <p
                    key={item.attemptId}
                    className={`text-[10px] ${
                      item.outcome === 'denied'
                        ? 'font-medium text-rose-600 dark:text-rose-400'
                        : 'text-slate-500 dark:text-slate-400'
                    }`}
                  >
                    {item.timestampIso} • {item.detail}
                  </p>
                ))}
              </div>
            )}
          </div>
        </div>
      )}

      {showCatalogAuthModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/60 p-4">
          <form
            onSubmit={(e) => void handleAdminAuthSubmit(e)}
            className="w-full max-w-sm rounded-2xl border border-slate-200 bg-white p-4 shadow-2xl dark:border-slate-700 dark:bg-slate-900"
          >
            <p className="text-xs font-bold text-[#1A365D] dark:text-sky-300">
              Login Administrativo — Central de Controle
            </p>
            <p className="mt-1 text-[11px] text-slate-500 dark:text-slate-400">
              {authStatus.configured
                ? 'Autentique-se para visualizar ou editar os módulos de restrição.'
                : 'Cadastre as credenciais administrativas iniciais.'}
            </p>
            <div className="mt-3 space-y-2">
              <input
                type="text"
                value={authUsername}
                onChange={(e) => setAuthUsername(e.target.value)}
                placeholder="Usuário administrativo"
                autoComplete="username"
                className="w-full rounded-xl border border-slate-300 px-3 py-2 text-xs dark:border-slate-700 dark:bg-slate-950"
              />
              <div className="relative">
                <input
                  type={showAuthPassword ? 'text' : 'password'}
                  value={authPassword}
                  onChange={(e) => setAuthPassword(e.target.value)}
                  placeholder="Senha administrativa"
                  autoComplete={authStatus.configured ? 'current-password' : 'new-password'}
                  className="w-full rounded-xl border border-slate-300 px-3 py-2 pr-9 text-xs dark:border-slate-700 dark:bg-slate-950"
                />
                <button
                  type="button"
                  onClick={() => setShowAuthPassword((s) => !s)}
                  className="absolute right-2.5 top-2 text-slate-400"
                >
                  {showAuthPassword ? <EyeOff className="h-4 w-4" /> : <Eye className="h-4 w-4" />}
                </button>
              </div>
              {authError && (
                <p className="text-[11px] font-medium text-rose-600 dark:text-rose-400">
                  {authError}
                </p>
              )}
            </div>
            <div className="mt-4 grid grid-cols-2 gap-2">
              <button
                type="button"
                onClick={() => {
                  setAuthPassword('');
                  setShowCatalogAuthModal(false);
                }}
                className="rounded-xl border border-slate-300 py-2 text-xs font-semibold text-slate-700 dark:border-slate-700 dark:text-slate-200"
              >
                Cancelar
              </button>
              <button
                type="submit"
                disabled={authBusy}
                className="rounded-xl bg-[#1A365D] py-2 text-xs font-semibold text-white disabled:opacity-50"
              >
                Entrar
              </button>
            </div>
          </form>
        </div>
      )}
    </div>
  );
};
