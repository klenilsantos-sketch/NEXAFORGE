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
  beginRestrictionsEditAuthorization,
  cancelRestrictionsAuthentication,
  cancelRestrictionsConfirmation,
  createInitialRestrictionsAccessState,
  isCentralRestrictionsCatalogItem,
  lockRestrictionsEditSession,
  proceedRestrictionsToAuthentication,
  RESTRICTIONS_CONFIRMATION_MESSAGE,
  RestrictionsAccessState,
  submitRestrictionsCredentials,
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

        <button
          type="button"
          onClick={onTriggerBackupBridge}
          className="mt-4 flex w-full items-center justify-center gap-2 rounded-xl bg-slate-900 py-3 text-sm font-semibold text-white transition hover:bg-slate-800 dark:bg-sky-500 dark:text-slate-950 dark:hover:bg-sky-400"
        >
          <Save className="h-4 w-4" />
          Fazer Backup
        </button>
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
  restrictionProfiles,
  activeRestrictionProfileId,
  onUpdateRestrictions,
  onActionNotice,
}) => {
  const [mainTab, setMainTab] = useState<'Catálogo' | 'Restrições'>('Catálogo');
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

  // Estados da aba Restrições e Proteção Local em 3 etapas
  const [newRuleTitle, setNewRuleTitle] = useState('');
  const [newRuleTerms, setNewRuleTerms] = useState('');
  const [newRuleScope, setNewRuleScope] = useState<RestrictionRuleItem['scope']>('Prompt');
  const [restrictionsAccess, setRestrictionsAccess] = useState<RestrictionsAccessState>(() =>
    createInitialRestrictionsAccessState()
  );
  const [authUsername, setAuthUsername] = useState('');
  const [authPassword, setAuthPassword] = useState('');
  const [showAuthPassword, setShowAuthPassword] = useState(false);

  // Editor dedicado do código-fonte central de restrições (painel RESTRIÇÕES)
  const [restCodeItem, setRestCodeItem] = useState<CatalogItemDetail | null>(null);
  const [restEditorCode, setRestEditorCode] = useState('');
  const [restUndoStack, setRestUndoStack] = useState<string[]>([]);
  const [restRedoStack, setRestRedoStack] = useState<string[]>([]);
  const [restSaveReason, setRestSaveReason] = useState('Atualização protegida de restrições');
  const [restShowDiff, setRestShowDiff] = useState(false);
  const [restShowSearchReplace, setRestShowSearchReplace] = useState(false);
  const [restFindQuery, setRestFindQuery] = useState('');
  const [restReplaceValue, setRestReplaceValue] = useState('');
  const [restShowCreateFn, setRestShowCreateFn] = useState(false);
  const [restNewFnName, setRestNewFnName] = useState('');
  const [restNewFnCode, setRestNewFnCode] = useState(
    'fun regraPersonalizada(entrada: String): Boolean {\n    return entrada.isNotBlank()\n}'
  );

  // Encerra sessão autorizada automaticamente ao sair da Central de Personalização
  useEffect(() => {
    return () => {
      setRestrictionsAccess((prev) =>
        lockRestrictionsEditSession(prev, 'Saída do painel Restrições.')
      );
    };
  }, []);

  const fetchCentralRestrictionsCode = useCallback(async () => {
    try {
      const resp = await fetch('/api/customization/item?id=rest_general');
      const data = await resp.json();
      if (resp.ok) {
        setRestCodeItem(data);
        setRestEditorCode(data.code || '');
        setRestUndoStack([]);
        setRestRedoStack([]);
      }
    } catch {
      // ignora erro transitório de carregamento inicial
    }
  }, []);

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
    void fetchCentralRestrictionsCode();
  }, [fetchCatalog, fetchCentralRestrictionsCode]);

  const requestRestrictionsUnlock = (targetDesc: string) => {
    setRestrictionsAccess((prev) => beginRestrictionsEditAuthorization(prev, targetDesc));
  };

  const handleConfirmRestrictionsStep1 = () => {
    setAuthPassword('');
    setRestrictionsAccess((prev) => proceedRestrictionsToAuthentication(prev));
  };

  const handleCancelRestrictionsStep1 = () => {
    setRestrictionsAccess((prev) => cancelRestrictionsConfirmation(prev));
    onActionNotice('Edição de restrições cancelada.');
  };

  const handleCancelRestrictionsStep2 = () => {
    setAuthPassword('');
    setRestrictionsAccess((prev) => cancelRestrictionsAuthentication(prev));
    onActionNotice('Autenticação local cancelada; painel mantido em somente visualização.');
  };

  const handleSubmitRestrictionsStep2 = (e: React.FormEvent) => {
    e.preventDefault();
    const { granted, nextState } = submitRestrictionsCredentials(
      restrictionsAccess,
      authUsername,
      authPassword
    );
    setRestrictionsAccess(nextState);
    if (granted) {
      setAuthPassword('');
      onActionNotice('Autenticação local aprovada. Editor completo de restrições liberado.');
    } else {
      onActionNotice(nextState.errorMessage || 'Acesso negado.');
    }
  };

  const handleLockRestrictionsSession = (reason = 'Sessão de edição encerrada pelo usuário.') => {
    setRestrictionsAccess((prev) => lockRestrictionsEditSession(prev, reason));
    setRestShowSearchReplace(false);
    setRestShowCreateFn(false);
    onActionNotice('Sessão de edição das restrições encerrada e bloqueada novamente.');
  };

  const applyRestCodeMutation = (nextCode: string, notice?: string) => {
    if (!restrictionsAccess.isEditUnlocked) {
      requestRestrictionsUnlock('Edição do código central de restrições');
      return;
    }
    if (nextCode === restEditorCode) return;
    setRestUndoStack((prev) => [...prev.slice(-24), restEditorCode]);
    setRestRedoStack([]);
    setRestEditorCode(nextCode);
    if (notice) onActionNotice(notice);
  };

  const handleRestUndo = () => {
    if (!restrictionsAccess.isEditUnlocked || restUndoStack.length === 0) return;
    const prevCode = restUndoStack[restUndoStack.length - 1];
    setRestUndoStack((prev) => prev.slice(0, -1));
    setRestRedoStack((prev) => [...prev.slice(-24), restEditorCode]);
    setRestEditorCode(prevCode);
    onActionNotice('Alteração desfeita no editor de restrições.');
  };

  const handleRestRedo = () => {
    if (!restrictionsAccess.isEditUnlocked || restRedoStack.length === 0) return;
    const nextCode = restRedoStack[restRedoStack.length - 1];
    setRestRedoStack((prev) => prev.slice(0, -1));
    setRestUndoStack((prev) => [...prev.slice(-24), restEditorCode]);
    setRestEditorCode(nextCode);
    onActionNotice('Alteração refeita no editor de restrições.');
  };

  const handleRestSearchReplace = (replaceAll: boolean) => {
    if (!restrictionsAccess.isEditUnlocked) {
      requestRestrictionsUnlock('Pesquisar e substituir no código de restrições');
      return;
    }
    if (!restFindQuery) {
      onActionNotice('Informe o trecho a pesquisar.');
      return;
    }
    if (!restEditorCode.includes(restFindQuery)) {
      onActionNotice(`Trecho "${restFindQuery}" não encontrado.`);
      return;
    }
    const updated = replaceAll
      ? restEditorCode.split(restFindQuery).join(restReplaceValue)
      : restEditorCode.replace(restFindQuery, restReplaceValue);
    applyRestCodeMutation(
      updated,
      replaceAll
        ? `Todas as ocorrências de "${restFindQuery}" substituídas.`
        : `Primeira ocorrência de "${restFindQuery}" substituída.`
    );
  };

  const handleRestAddFunction = (e: React.FormEvent) => {
    e.preventDefault();
    if (!restrictionsAccess.isEditUnlocked) {
      requestRestrictionsUnlock('Adicionar função nas restrições');
      return;
    }
    const snippet = restNewFnCode.trim();
    if (!snippet) return;
    const header = restNewFnName.trim() ? `\n// Função adicionada: ${restNewFnName.trim()}\n` : '\n';
    applyRestCodeMutation(`${restEditorCode}${header}${snippet}\n`, 'Função adicionada ao editor. Clique em Validar e Salvar.');
    setRestNewFnName('');
    setRestShowCreateFn(false);
  };

  const handleRestCreateBackup = async () => {
    if (!restrictionsAccess.isEditUnlocked) {
      requestRestrictionsUnlock('Criar backup do código de restrições');
      return;
    }
    if (!restCodeItem) return;
    setIsLoading(true);
    try {
      const resp = await fetch('/api/customization/backup', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          id: restCodeItem.id,
          code: restEditorCode,
          reason: restSaveReason || 'Backup manual no painel Restrições',
        }),
      });
      const data = await resp.json();
      if (!resp.ok) throw new Error(data.error || 'Falha ao criar backup.');
      onActionNotice(data.message);
      await fetchCentralRestrictionsCode();
    } catch (err) {
      onActionNotice(err instanceof Error ? err.message : 'Erro ao criar backup.');
    } finally {
      setIsLoading(false);
    }
  };

  const handleRestSaveCode = async () => {
    if (!restrictionsAccess.isEditUnlocked) {
      requestRestrictionsUnlock('Salvar código central de restrições');
      return;
    }
    if (!restCodeItem) return;
    setIsLoading(true);
    try {
      const resp = await fetch('/api/customization/save', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          id: restCodeItem.id,
          code: restEditorCode,
          reason: restSaveReason,
        }),
      });
      const data = await resp.json();
      if (!resp.ok) throw new Error(data.error || 'Falha na validação/salvamento.');
      onActionNotice(data.message);
      await fetchCatalog();
      await fetchCentralRestrictionsCode();
    } catch (err) {
      onActionNotice(err instanceof Error ? err.message : 'Erro ao salvar restrições.');
    } finally {
      setIsLoading(false);
    }
  };

  const handleRestRollback = async (versionId?: string) => {
    if (!restrictionsAccess.isEditUnlocked) {
      requestRestrictionsUnlock('Restaurar versão anterior das restrições');
      return;
    }
    if (!restCodeItem) return;
    setIsLoading(true);
    try {
      const resp = await fetch('/api/customization/rollback', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ id: restCodeItem.id, versionId }),
      });
      const data = await resp.json();
      if (!resp.ok) throw new Error(data.error || 'Falha ao restaurar versão.');
      onActionNotice(data.message);
      await fetchCentralRestrictionsCode();
    } catch (err) {
      onActionNotice(err instanceof Error ? err.message : 'Erro ao restaurar versão.');
    } finally {
      setIsLoading(false);
    }
  };

  const openItemEditor = async (itemId: string) => {
    setIsLoading(true);
    setShowDiff(false);
    try {
      const resp = await fetch(`/api/customization/item?id=${encodeURIComponent(itemId)}`);
      const data = await resp.json();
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
    if (
      isCentralRestrictionsCatalogItem(selectedItem.id, selectedItem.relativePath) &&
      !restrictionsAccess.isEditUnlocked
    ) {
      requestRestrictionsUnlock(`Salvar código de restrições (${selectedItem.name})`);
      return;
    }
    setIsLoading(true);
    try {
      const resp = await fetch('/api/customization/save', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          id: selectedItem.id,
          code: editorCode,
          reason: saveReason,
        }),
      });
      const data = await resp.json();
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
    setIsLoading(true);
    try {
      const resp = await fetch('/api/customization/rollback', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ id: targetId, versionId }),
      });
      const data = await resp.json();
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
    setIsLoading(true);
    try {
      const resp = await fetch('/api/customization/create', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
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
    onUpdateRestrictions(nextActiveId, nextProfiles);
    try {
      const resp = await fetch('/api/customization/restrictions', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          activeProfileId: nextActiveId,
          profiles: nextProfiles,
        }),
      });
      if (!resp.ok) {
        const errData = await resp.json().catch(() => ({}));
        reportWebDiagnosticError({
          title: 'Falha ao persistir regras de restrição',
          whereHappened: 'SecondaryModuleViews.tsx -> CustomizationView.persistRestrictions',
          moment: `Atualização das restrições do perfil "${nextActiveId}"`,
          whatCaused: errData?.error || `Servidor retornou HTTP ${resp.status}.`,
          triggeringCall: `POST /api/customization/restrictions (profile=${nextActiveId})`,
        });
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

  return (
    <div className="space-y-3">
      <StatusStrip
        state={isLoading ? 'Processando' : 'Concluído'}
        detail={
          selectedItem
            ? `${selectedItem.status} • ${selectedItem.language}`
            : activeGroup
              ? `Subcatálogo (${activeGroup.items.length} itens)`
              : `${groups.length} classificações no catálogo`
        }
      />

      <div className="grid grid-cols-2 gap-1.5">
        {(['Catálogo', 'Restrições'] as const).map((tab) => (
          <button
            key={tab}
            type="button"
            onClick={() => {
              if (mainTab === 'Restrições' && tab !== 'Restrições' && restrictionsAccess.isEditUnlocked) {
                handleLockRestrictionsSession('Saída da aba Restrições.');
              }
              setMainTab(tab);
            }}
            className={`rounded-lg border py-1.5 text-xs font-semibold ${
              mainTab === tab
                ? 'border-[#1A365D] bg-[#1A365D] text-white'
                : 'border-slate-200 bg-white text-slate-600 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-300'
            }`}
          >
            {tab === 'Catálogo' ? 'Catálogo, Subcatálogo e Código' : 'Restrições e Regras'}
          </button>
        ))}
      </div>

      {mainTab === 'Catálogo' && (
        <div className="space-y-2.5">
          {/* NÍVEL 3: EDITOR DE CÓDIGO DO MOTOR GERAL OU PASSO SELECIONADO */}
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
                  !restrictionsAccess.isEditUnlocked;
                return (
                  <>
                    {isCatalogRestrictionsLocked && (
                      <div className="rounded-xl border border-amber-300 bg-amber-50 p-2.5 text-xs dark:border-amber-800 dark:bg-amber-950/30">
                        <p className="flex items-center gap-1.5 font-bold text-amber-900 dark:text-amber-200">
                          <Lock className="h-3.5 w-3.5" />
                          Código central de restrições protegido (somente leitura)
                        </p>
                        <p className="mt-0.5 text-[11px] text-amber-800 dark:text-amber-300">
                          Conclua as 3 etapas locais para liberar a edição deste código.
                        </p>
                        <button
                          type="button"
                          onClick={() => requestRestrictionsUnlock(`Editar ${selectedItem.name}`)}
                          className="mt-2 w-full rounded-lg bg-[#1A365D] py-1.5 text-[11px] font-semibold text-white"
                        >
                          Desbloquear edição das restrições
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
                              {visibleLines.length > 300 && (
                                <p className="pt-1 text-slate-400">
                                  ... exibindo 300 de {visibleLines.length} linhas de diff.
                                </p>
                              )}
                            </div>
                          </div>
                        );
                      })()
                    ) : (
                      <textarea
                        rows={10}
                        readOnly={isCatalogRestrictionsLocked}
                        value={editorCode}
                        onChange={(e) => {
                          if (isCatalogRestrictionsLocked) {
                            requestRestrictionsUnlock(`Editar ${selectedItem.name}`);
                            return;
                          }
                          setEditorCode(e.target.value);
                        }}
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
            /* NÍVEL 2: SUBCATÁLOGO (CÓDIGO DO MOTOR GERAL + TODOS OS PASSOS E FUNÇÕES) */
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

              {/* Código do Motor Geral do catálogo */}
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
                      {item.relativePath} • Clique para editar / copiar / colar / salvar
                    </p>
                  </button>
                ))}

              {/* Subcatálogo com todos os passos e funções */}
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
                        <span className="font-mono truncate pr-2">{item.relativePath}</span>
                        <span className="shrink-0 font-semibold text-[#1A365D] dark:text-sky-300">
                          {item.language}
                        </span>
                      </div>
                    </button>
                  ))}
              </div>
            </div>
          ) : (
            /* NÍVEL 1: CLASSIFICAÇÃO PRINCIPAL DO CATÁLOGO */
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

      {mainTab === 'Restrições' && activeProfile && (
        <div className="space-y-2.5">
          {/* Status e controle da proteção local em 3 etapas */}
          <div
            className={`rounded-xl border p-3 text-xs ${
              restrictionsAccess.isEditUnlocked
                ? 'border-emerald-300 bg-emerald-50/70 dark:border-emerald-800 dark:bg-emerald-950/30'
                : 'border-amber-300 bg-amber-50/70 dark:border-amber-800 dark:bg-amber-950/30'
            }`}
          >
            <div className="flex items-start justify-between gap-2">
              <div>
                <p className="flex items-center gap-1.5 font-bold text-slate-900 dark:text-slate-100">
                  {restrictionsAccess.isEditUnlocked ? (
                    <Unlock className="h-3.5 w-3.5 text-emerald-600" />
                  ) : (
                    <Lock className="h-3.5 w-3.5 text-amber-600" />
                  )}
                  {restrictionsAccess.isEditUnlocked
                    ? 'Modo de edição das restrições liberado'
                    : 'Painel RESTRIÇÕES protegido (somente visualização)'}
                </p>
                <p className="mt-0.5 text-[11px] text-slate-600 dark:text-slate-300">
                  {restrictionsAccess.isEditUnlocked
                    ? 'Autenticação local concluída (100% offline). Ao sair ou encerrar, será exigida nova senha.'
                    : 'Autenticação local em 3 etapas sem internet ou servidores externos antes de editar regras ou código central.'}
                </p>
              </div>
            </div>
            <div className="mt-2">
              {!restrictionsAccess.isEditUnlocked ? (
                <button
                  type="button"
                  onClick={() => requestRestrictionsUnlock('Painel RESTRIÇÕES — Código central')}
                  className="w-full rounded-lg bg-[#1A365D] py-2 text-xs font-semibold text-white"
                >
                  Editar código e regras das restrições
                </button>
              ) : (
                <button
                  type="button"
                  onClick={() =>
                    handleLockRestrictionsSession('Sessão de edição encerrada manualmente.')
                  }
                  className="w-full rounded-lg border border-slate-300 bg-white py-1.5 text-xs font-semibold text-slate-700 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-200"
                >
                  Encerrar modo de edição (Bloquear novamente)
                </button>
              )}
            </div>
          </div>

          {/* Visualizador / Editor completo do Código-Fonte Central das Restrições */}
          {restCodeItem && (
            <div className="space-y-2 rounded-xl border border-slate-200 bg-white p-3 text-xs dark:border-slate-800 dark:bg-slate-900">
              <div className="flex items-center justify-between gap-2">
                <p className="font-bold text-slate-900 dark:text-slate-100">
                  Código Central das Restrições
                </p>
                <span className="rounded bg-slate-100 px-1.5 py-0.5 font-mono text-[10px] text-slate-600 dark:bg-slate-800 dark:text-slate-300">
                  {restrictionsAccess.isEditUnlocked ? 'Editável' : 'Somente leitura'}
                </span>
              </div>
              <p className="font-mono text-[10px] text-slate-500">
                {restCodeItem.relativePath} • {restEditorCode.split('\n').length} linhas
              </p>

              {restrictionsAccess.isEditUnlocked && (
                <>
                  <div className="grid grid-cols-4 gap-1">
                    <button
                      type="button"
                      onClick={() => {
                        void navigator.clipboard?.writeText(restEditorCode);
                        onActionNotice('Código central copiado.');
                      }}
                      className="flex items-center justify-center gap-1 rounded-lg border border-slate-300 py-1 text-[10px] font-medium dark:border-slate-700"
                    >
                      <Copy className="h-3 w-3" />
                      Copiar
                    </button>
                    <button
                      type="button"
                      disabled={restUndoStack.length === 0}
                      onClick={handleRestUndo}
                      className="flex items-center justify-center gap-1 rounded-lg border border-slate-300 py-1 text-[10px] font-medium disabled:opacity-40 dark:border-slate-700"
                    >
                      <Undo2 className="h-3 w-3" />
                      Desfazer
                    </button>
                    <button
                      type="button"
                      disabled={restRedoStack.length === 0}
                      onClick={handleRestRedo}
                      className="flex items-center justify-center gap-1 rounded-lg border border-slate-300 py-1 text-[10px] font-medium disabled:opacity-40 dark:border-slate-700"
                    >
                      <Redo2 className="h-3 w-3" />
                      Refazer
                    </button>
                    <button
                      type="button"
                      onClick={() => setRestShowSearchReplace((s) => !s)}
                      className="flex items-center justify-center gap-1 rounded-lg border border-slate-300 py-1 text-[10px] font-medium dark:border-slate-700"
                    >
                      <Search className="h-3 w-3" />
                      Buscar
                    </button>
                  </div>

                  <div className="grid grid-cols-3 gap-1">
                    <button
                      type="button"
                      onClick={() => setRestShowCreateFn((s) => !s)}
                      className="flex items-center justify-center gap-1 rounded-lg border border-slate-300 py-1 text-[10px] font-medium dark:border-slate-700"
                    >
                      <FilePlus2 className="h-3 w-3" />
                      Add função
                    </button>
                    <button
                      type="button"
                      onClick={() => setRestShowDiff((d) => !d)}
                      className="rounded-lg border border-slate-300 py-1 text-[10px] font-medium dark:border-slate-700"
                    >
                      {restShowDiff ? 'Editor' : 'Diff'}
                    </button>
                    <button
                      type="button"
                      disabled={isLoading}
                      onClick={() => void handleRestCreateBackup()}
                      className="rounded-lg border border-slate-300 py-1 text-[10px] font-medium dark:border-slate-700"
                    >
                      Criar backup
                    </button>
                  </div>

                  {restShowSearchReplace && (
                    <div className="space-y-1.5 rounded-lg border border-slate-200 bg-slate-50 p-2 dark:border-slate-700 dark:bg-slate-950">
                      <input
                        type="text"
                        value={restFindQuery}
                        onChange={(e) => setRestFindQuery(e.target.value)}
                        placeholder="Pesquisar trecho..."
                        className="w-full rounded border border-slate-300 px-2 py-1 text-[11px] dark:border-slate-700 dark:bg-slate-900"
                      />
                      <input
                        type="text"
                        value={restReplaceValue}
                        onChange={(e) => setRestReplaceValue(e.target.value)}
                        placeholder="Substituir por..."
                        className="w-full rounded border border-slate-300 px-2 py-1 text-[11px] dark:border-slate-700 dark:bg-slate-900"
                      />
                      <div className="grid grid-cols-2 gap-1.5">
                        <button
                          type="button"
                          onClick={() => handleRestSearchReplace(false)}
                          className="rounded border border-slate-300 py-1 text-[10px] font-semibold dark:border-slate-700"
                        >
                          Substituir 1ª
                        </button>
                        <button
                          type="button"
                          onClick={() => handleRestSearchReplace(true)}
                          className="rounded bg-[#1A365D] py-1 text-[10px] font-semibold text-white"
                        >
                          Substituir tudo
                        </button>
                      </div>
                    </div>
                  )}

                  {restShowCreateFn && (
                    <form
                      onSubmit={handleRestAddFunction}
                      className="space-y-1.5 rounded-lg border border-[#1A365D]/40 bg-slate-50 p-2 dark:bg-slate-950"
                    >
                      <input
                        type="text"
                        value={restNewFnName}
                        onChange={(e) => setRestNewFnName(e.target.value)}
                        placeholder="Nome da função a inserir"
                        className="w-full rounded border border-slate-300 px-2 py-1 text-[11px] dark:border-slate-700 dark:bg-slate-900"
                      />
                      <textarea
                        rows={3}
                        value={restNewFnCode}
                        onChange={(e) => setRestNewFnCode(e.target.value)}
                        className="w-full rounded border border-slate-300 bg-slate-950 p-1.5 font-mono text-[10px] text-slate-100"
                      />
                      <button
                        type="submit"
                        className="w-full rounded bg-[#1A365D] py-1 text-[10px] font-semibold text-white"
                      >
                        Inserir função no código
                      </button>
                    </form>
                  )}
                </>
              )}

              {restShowDiff && restrictionsAccess.isEditUnlocked ? (
                <div className="max-h-48 overflow-y-auto rounded-lg border border-slate-300 bg-slate-950 p-2 font-mono text-[10px] text-slate-200">
                  {computeLineDiff(restCodeItem.originalCode, restEditorCode).lines
                    .slice(0, 120)
                    .map((entry, idx) => (
                      <div
                        key={`${entry.kind}_${idx}`}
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
                  rows={8}
                  readOnly={!restrictionsAccess.isEditUnlocked}
                  value={restEditorCode}
                  onChange={(e) => applyRestCodeMutation(e.target.value)}
                  className="w-full rounded-lg border border-slate-300 bg-slate-950 p-2 font-mono text-[10px] leading-relaxed text-slate-100 focus:border-[#1A365D] focus:outline-none dark:border-slate-700"
                />
              )}

              {restrictionsAccess.isEditUnlocked && (
                <>
                  <input
                    type="text"
                    value={restSaveReason}
                    onChange={(e) => setRestSaveReason(e.target.value)}
                    placeholder="Motivo da alteração / backup"
                    className="w-full rounded border border-slate-300 px-2 py-1 text-[11px] dark:border-slate-700 dark:bg-slate-950"
                  />
                  <div className="grid grid-cols-2 gap-1.5">
                    <button
                      type="button"
                      disabled={isLoading}
                      onClick={() => void handleRestRollback()}
                      className="flex items-center justify-center gap-1 rounded-lg border border-slate-300 py-1.5 text-[11px] font-medium dark:border-slate-700"
                    >
                      <RotateCcw className="h-3 w-3" />
                      Restaurar original
                    </button>
                    <button
                      type="button"
                      disabled={isLoading}
                      onClick={() => void handleRestSaveCode()}
                      className="flex items-center justify-center gap-1 rounded-lg bg-[#1A365D] py-1.5 text-[11px] font-semibold text-white"
                    >
                      <Save className="h-3 w-3" />
                      Validar e Salvar
                    </button>
                  </div>
                  {restCodeItem.versions.length > 0 && (
                    <div className="max-h-28 space-y-1 overflow-y-auto rounded-lg border border-slate-200 p-2 dark:border-slate-800">
                      <p className="text-[10px] font-semibold text-slate-600 dark:text-slate-300">
                        Backups e versões anteriores ({restCodeItem.versions.length}):
                      </p>
                      {restCodeItem.versions.map((v) => (
                        <div key={v.versionId} className="flex items-center justify-between gap-2 text-[10px]">
                          <span className="truncate font-mono text-slate-500">
                            {v.savedAtIso} • {v.sha256.slice(0, 8)} • {v.reason}
                          </span>
                          <button
                            type="button"
                            onClick={() => void handleRestRollback(v.versionId)}
                            className="shrink-0 font-semibold text-[#1A365D] dark:text-sky-300"
                          >
                            Restaurar
                          </button>
                        </div>
                      ))}
                    </div>
                  )}
                </>
              )}
            </div>
          )}

          <div className="flex gap-1.5 overflow-x-auto pb-1">
            {restrictionProfiles.map((p) => (
              <button
                key={p.id}
                type="button"
                onClick={() => {
                  if (!restrictionsAccess.isEditUnlocked) {
                    requestRestrictionsUnlock(`Alterar perfil ativo para ${p.id}`);
                    return;
                  }
                  void persistRestrictions(
                    p.id,
                    restrictionProfiles,
                    `Perfil de restrição ativado: ${p.id}.`
                  );
                }}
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

          <div className="rounded-xl border border-slate-200 bg-white p-3 text-xs dark:border-slate-800 dark:bg-slate-900">
            <p className="font-bold text-slate-900 dark:text-slate-100">
              Perfil ativo: {activeProfile.id}
            </p>
            <p className="mt-0.5 text-[11px] text-slate-500 dark:text-slate-400">
              {activeProfile.description}
            </p>
          </div>

          <div className="space-y-2">
            {activeProfile.rules.map((rule) => (
              <div
                key={rule.id}
                className="rounded-xl border border-slate-200 bg-white p-3 text-xs dark:border-slate-800 dark:bg-slate-900"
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
                      if (!restrictionsAccess.isEditUnlocked) {
                        requestRestrictionsUnlock(`Alterar regra "${rule.title}"`);
                        return;
                      }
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
                    readOnly={!restrictionsAccess.isEditUnlocked}
                    value={rule.blockedTerms.join(', ')}
                    onChange={(e) => {
                      if (!restrictionsAccess.isEditUnlocked) {
                        requestRestrictionsUnlock(`Editar termos da regra "${rule.title}"`);
                        return;
                      }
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
                    onBlur={() => {
                      if (!restrictionsAccess.isEditUnlocked) return;
                      void persistRestrictions(
                        activeProfile.id,
                        restrictionProfiles,
                        'Termos de restrição atualizados.'
                      );
                    }}
                    placeholder="Termos bloqueados separados por vírgula"
                    className="mt-2 w-full rounded-lg border border-slate-300 bg-white px-2 py-1 text-[11px] dark:border-slate-700 dark:bg-slate-950"
                  />
                )}
              </div>
            ))}
          </div>

          <div className="space-y-2 rounded-xl border border-slate-200 bg-white p-3 text-xs dark:border-slate-800 dark:bg-slate-900">
            <p className="font-semibold text-slate-900 dark:text-slate-100">
              Adicionar nova regra configurável
            </p>
            <input
              type="text"
              readOnly={!restrictionsAccess.isEditUnlocked}
              value={newRuleTitle}
              onChange={(e) => setNewRuleTitle(e.target.value)}
              placeholder="Nome da regra (ex.: Bloquear marcas registradas)"
              className="w-full rounded-lg border border-slate-300 px-2.5 py-1.5 text-xs dark:border-slate-700 dark:bg-slate-950"
            />
            <div className="flex gap-1.5">
              <input
                type="text"
                readOnly={!restrictionsAccess.isEditUnlocked}
                value={newRuleTerms}
                onChange={(e) => setNewRuleTerms(e.target.value)}
                placeholder="Termos separados por vírgula"
                className="flex-1 rounded-lg border border-slate-300 px-2.5 py-1.5 text-xs dark:border-slate-700 dark:bg-slate-950"
              />
              <select
                disabled={!restrictionsAccess.isEditUnlocked}
                value={newRuleScope}
                onChange={(e) => setNewRuleScope(e.target.value as RestrictionRuleItem['scope'])}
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
                if (!restrictionsAccess.isEditUnlocked) {
                  requestRestrictionsUnlock('Adicionar nova regra de restrição');
                  return;
                }
                if (!newRuleTitle.trim()) {
                  onActionNotice('Informe o título da nova regra.');
                  return;
                }
                const newRule: RestrictionRuleItem = {
                  id: `rule_${Date.now()}`,
                  title: newRuleTitle.trim(),
                  description: 'Regra personalizada criada na Central de Personalização.',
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
              {restrictionsAccess.isEditUnlocked
                ? `Adicionar regra ao perfil ${activeProfile.id}`
                : 'Desbloquear para adicionar regra'}
            </button>
          </div>

          {/* Histórico local de tentativas de autenticação */}
          <div className="rounded-xl border border-slate-200 bg-white p-3 text-xs dark:border-slate-800 dark:bg-slate-900">
            <p className="font-semibold text-slate-900 dark:text-slate-100">
              Histórico local de tentativas de acesso ({restrictionsAccess.attemptHistory.length})
            </p>
            {restrictionsAccess.attemptHistory.length === 0 ? (
              <p className="mt-1 text-[11px] text-slate-500">
                Nenhuma tentativa de acesso registrada ainda.
              </p>
            ) : (
              <div className="mt-1.5 max-h-32 space-y-1 overflow-y-auto">
                {restrictionsAccess.attemptHistory.slice(0, 10).map((item) => (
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

      {/* ETAPA 1 — Janela de Confirmação */}
      {restrictionsAccess.step === 'step1_confirmation' && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/60 p-4">
          <div className="w-full max-w-sm rounded-2xl border border-slate-200 bg-white p-4 shadow-2xl dark:border-slate-700 dark:bg-slate-900">
            <p className="text-xs font-bold text-[#1A365D] dark:text-sky-300">
              Etapa 1 de 3 — Confirmação
            </p>
            <p className="mt-2 text-xs leading-relaxed text-slate-700 dark:text-slate-200">
              {RESTRICTIONS_CONFIRMATION_MESSAGE}
            </p>
            <div className="mt-4 grid grid-cols-2 gap-2">
              <button
                type="button"
                onClick={handleCancelRestrictionsStep1}
                className="rounded-xl border border-slate-300 py-2 text-xs font-semibold text-slate-700 dark:border-slate-700 dark:text-slate-200"
              >
                Cancelar
              </button>
              <button
                type="button"
                onClick={handleConfirmRestrictionsStep1}
                className="rounded-xl bg-[#1A365D] py-2 text-xs font-semibold text-white"
              >
                Continuar
              </button>
            </div>
          </div>
        </div>
      )}

      {/* ETAPA 2 — Janela de Autenticação Local */}
      {restrictionsAccess.step === 'step2_authentication' && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/60 p-4">
          <form
            onSubmit={handleSubmitRestrictionsStep2}
            className="w-full max-w-sm rounded-2xl border border-slate-200 bg-white p-4 shadow-2xl dark:border-slate-700 dark:bg-slate-900"
          >
            <p className="text-xs font-bold text-[#1A365D] dark:text-sky-300">
              Etapa 2 de 3 — Autenticação Local
            </p>
            <p className="mt-1 text-[11px] text-slate-500 dark:text-slate-400">
              Validação 100% offline usando credenciais embutidas no código-fonte.
            </p>
            <div className="mt-3 space-y-2">
              <input
                type="text"
                value={authUsername}
                onChange={(e) => setAuthUsername(e.target.value)}
                placeholder="Usuário"
                autoComplete="off"
                className="w-full rounded-xl border border-slate-300 px-3 py-2 text-xs dark:border-slate-700 dark:bg-slate-950"
              />
              <div className="relative">
                <input
                  type={showAuthPassword ? 'text' : 'password'}
                  value={authPassword}
                  onChange={(e) => setAuthPassword(e.target.value)}
                  placeholder="Senha"
                  autoComplete="off"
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
              {restrictionsAccess.errorMessage && (
                <p className="text-[11px] font-medium text-rose-600 dark:text-rose-400">
                  {restrictionsAccess.errorMessage} (Tentativas negadas: {restrictionsAccess.failedAttemptsCount})
                </p>
              )}
            </div>
            <div className="mt-4 grid grid-cols-2 gap-2">
              <button
                type="button"
                onClick={handleCancelRestrictionsStep2}
                className="rounded-xl border border-slate-300 py-2 text-xs font-semibold text-slate-700 dark:border-slate-700 dark:text-slate-200"
              >
                Cancelar
              </button>
              <button
                type="submit"
                className="rounded-xl bg-[#1A365D] py-2 text-xs font-semibold text-white"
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
