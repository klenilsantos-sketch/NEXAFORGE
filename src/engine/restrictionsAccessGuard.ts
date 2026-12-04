export type RestrictionsAuthStep =
  | 'locked'
  | 'step1_confirmation'
  | 'step2_authentication'
  | 'step3_unlocked';

export type RestrictionsAccessOutcome =
  | 'granted'
  | 'denied'
  | 'cancelled'
  | 'session_ended';

export interface RestrictionsAccessAttempt {
  attemptId: string;
  timestampIso: string;
  attemptedUsername: string;
  outcome: RestrictionsAccessOutcome;
  detail: string;
}

export interface RestrictionsAccessState {
  step: RestrictionsAuthStep;
  isEditUnlocked: boolean;
  errorMessage: string | null;
  failedAttemptsCount: number;
  unlockedAtIso: string | null;
  pendingTargetDescription: string | null;
  attemptHistory: RestrictionsAccessAttempt[];
}

// Credenciais fixas incorporadas localmente para uso pessoal offline
const EMBEDDED_USERNAME = 'admin25';
const EMBEDDED_PASSWORD = '251540';
const STORAGE_KEY = 'nexaforge_restrictions_access_log_v1';
const MAX_HISTORY_ENTRIES = 100;

export const RESTRICTIONS_CONFIRMATION_MESSAGE =
  'Você realmente deseja editar o código-fonte das restrições? Alterações incorretas podem comprometer o funcionamento do aplicativo.';

export const RESTRICTIONS_ACCESS_DENIED_MESSAGE =
  'Acesso negado: usuário ou senha incorretos. Tente novamente.';

export const CENTRAL_RESTRICTIONS_ITEM_IDS = new Set([
  'rest_general',
  'gen_motor_central',
]);

export function isCentralRestrictionsCatalogItem(
  itemId?: string | null,
  relativePath?: string | null
): boolean {
  if (itemId && CENTRAL_RESTRICTIONS_ITEM_IDS.has(itemId)) return true;
  if (!relativePath) return false;
  const norm = relativePath.replace(/\\/g, '/');
  return (
    norm.endsWith('MotorCentralGeracaoEdicao.kt') ||
    norm.endsWith('RestrictionsManager.kt') ||
    norm.endsWith('rules/nexaforge_rules.json') ||
    norm.endsWith('rules/safeguards_core.json')
  );
}

function constantTimeStringEquals(a: string, b: string): boolean {
  const maxLen = Math.max(a.length, b.length);
  let diff = a.length ^ b.length;
  for (let i = 0; i < maxLen; i++) {
    const ca = i < a.length ? a.charCodeAt(i) : 0;
    const cb = i < b.length ? b.charCodeAt(i) : 0;
    diff |= ca ^ cb;
  }
  return diff === 0;
}

function readLocalAccessHistory(): RestrictionsAccessAttempt[] {
  try {
    if (typeof window === 'undefined' || !window.localStorage) return [];
    const raw = window.localStorage.getItem(STORAGE_KEY);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    return Array.isArray(parsed) ? parsed.slice(0, MAX_HISTORY_ENTRIES) : [];
  } catch {
    return [];
  }
}

function writeLocalAccessHistory(entries: RestrictionsAccessAttempt[]): void {
  try {
    if (typeof window === 'undefined' || !window.localStorage) return;
    window.localStorage.setItem(
      STORAGE_KEY,
      JSON.stringify(entries.slice(0, MAX_HISTORY_ENTRIES))
    );
  } catch {
    // ignore storage quota errors
  }
}

export function createInitialRestrictionsAccessState(): RestrictionsAccessState {
  return {
    step: 'locked',
    isEditUnlocked: false,
    errorMessage: null,
    failedAttemptsCount: 0,
    unlockedAtIso: null,
    pendingTargetDescription: null,
    attemptHistory: readLocalAccessHistory(),
  };
}

function recordAttempt(
  current: RestrictionsAccessState,
  attemptedUsername: string,
  outcome: RestrictionsAccessOutcome,
  detail: string
): RestrictionsAccessAttempt[] {
  const entry: RestrictionsAccessAttempt = {
    attemptId: `auth_${Date.now()}_${Math.random().toString(36).slice(2, 7)}`,
    timestampIso: new Date().toLocaleString('pt-BR'),
    attemptedUsername,
    outcome,
    detail,
  };
  const updated = [entry, ...current.attemptHistory].slice(0, MAX_HISTORY_ENTRIES);
  writeLocalAccessHistory(updated);
  return updated;
}

export function beginRestrictionsEditAuthorization(
  state: RestrictionsAccessState,
  targetDescription = 'Código central das restrições'
): RestrictionsAccessState {
  if (state.step === 'step3_unlocked' && state.isEditUnlocked) {
    return state;
  }
  return {
    ...state,
    step: 'step1_confirmation',
    isEditUnlocked: false,
    errorMessage: null,
    pendingTargetDescription: targetDescription,
  };
}

export function cancelRestrictionsConfirmation(
  state: RestrictionsAccessState
): RestrictionsAccessState {
  const attemptHistory = recordAttempt(
    state,
    '',
    'cancelled',
    'Confirmação inicial cancelada pelo usuário.'
  );
  return {
    ...state,
    step: 'locked',
    isEditUnlocked: false,
    errorMessage: null,
    pendingTargetDescription: null,
    attemptHistory,
  };
}

export function proceedRestrictionsToAuthentication(
  state: RestrictionsAccessState
): RestrictionsAccessState {
  if (state.step !== 'step1_confirmation') {
    return beginRestrictionsEditAuthorization(state);
  }
  return {
    ...state,
    step: 'step2_authentication',
    isEditUnlocked: false,
    errorMessage: null,
  };
}

export function cancelRestrictionsAuthentication(
  state: RestrictionsAccessState
): RestrictionsAccessState {
  const attemptHistory = recordAttempt(
    state,
    '',
    'cancelled',
    'Autenticação local cancelada pelo usuário.'
  );
  return {
    ...state,
    step: 'locked',
    isEditUnlocked: false,
    errorMessage: null,
    pendingTargetDescription: null,
    attemptHistory,
  };
}

export function submitRestrictionsCredentials(
  state: RestrictionsAccessState,
  username: string,
  password: string
): { granted: boolean; nextState: RestrictionsAccessState } {
  if (state.step !== 'step2_authentication') {
    return {
      granted: false,
      nextState: {
        ...state,
        isEditUnlocked: false,
        errorMessage: 'Confirme a Etapa 1 antes de autenticar.',
      },
    };
  }

  const normalizedUser = username.trim();
  const ok =
    constantTimeStringEquals(normalizedUser, EMBEDDED_USERNAME) &&
    constantTimeStringEquals(password, EMBEDDED_PASSWORD);

  if (ok) {
    const target = state.pendingTargetDescription || 'Código central das restrições';
    const attemptHistory = recordAttempt(
      state,
      normalizedUser,
      'granted',
      `Acesso local autorizado para edição (${target}).`
    );
    return {
      granted: true,
      nextState: {
        ...state,
        step: 'step3_unlocked',
        isEditUnlocked: true,
        errorMessage: null,
        unlockedAtIso: new Date().toLocaleTimeString('pt-BR'),
        attemptHistory,
      },
    };
  }

  const safeUser = normalizedUser || '(vazio)';
  const attemptHistory = recordAttempt(
    state,
    safeUser,
    'denied',
    `Acesso negado: credenciais locais incorretas para '${safeUser}'.`
  );
  return {
    granted: false,
    nextState: {
      ...state,
      step: 'step2_authentication',
      isEditUnlocked: false,
      failedAttemptsCount: state.failedAttemptsCount + 1,
      errorMessage: RESTRICTIONS_ACCESS_DENIED_MESSAGE,
      attemptHistory,
    },
  };
}

export function lockRestrictionsEditSession(
  state: RestrictionsAccessState,
  reason = 'Sessão de edição de restrições encerrada.'
): RestrictionsAccessState {
  if (!state.isEditUnlocked && state.step === 'locked') {
    return state;
  }
  const attemptHistory = state.isEditUnlocked
    ? recordAttempt(state, EMBEDDED_USERNAME, 'session_ended', reason)
    : state.attemptHistory;
  return {
    ...state,
    step: 'locked',
    isEditUnlocked: false,
    errorMessage: null,
    unlockedAtIso: null,
    pendingTargetDescription: null,
    attemptHistory,
  };
}
