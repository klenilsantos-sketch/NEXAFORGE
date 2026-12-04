// =============================================================================
// GUARDA DE ACESSO ADMINISTRATIVO — CENTRAL DE CONTROLE DAS RESTRIÇÕES
// =============================================================================
// Para que serve este arquivo:
// Conectar a interface da Central de Controle das Restrições às rotas protegidas
// do servidor local (/api/restrictions-control/*), sem armazenar senhas embutidas
// no cliente e mantendo o token Bearer apenas na memória da sessão React.
// =============================================================================

export type RestrictionsAccessOutcome =
  | 'setup'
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

export interface RestrictionsAdminAuthStatus {
  configured: boolean;
  envManaged: boolean;
  authenticated: boolean;
  adminUsername: string | null;
  sessionExpiresAtIso: string | null;
  attemptHistory: RestrictionsAccessAttempt[];
}

export interface ControlCenterModuleVersion {
  versionId: string;
  savedAtIso: string;
  sha256: string;
  reason: string;
  code: string;
}

export interface ControlCenterModuleArea {
  moduleKey: 'generation' | 'mask';
  itemId: 'rest_module_1' | 'rest_module_2';
  title: string;
  relativePath: string;
  language: string;
  code: string;
  originalCode: string;
  sha256: string;
  lineCount: number;
  modified: boolean;
  versions: ControlCenterModuleVersion[];
}

export const RESTRICTIONS_CONFIRMATION_MESSAGE =
  'Você está acessando a Central de Controle das Restrições. Todas as regras de geração e de máscaras ficam concentradas exclusivamente no Módulo 1 e no Módulo 2.';

export const CENTRAL_RESTRICTIONS_ITEM_IDS = new Set([
  'rest_module_1',
  'rest_module_2',
  'rest_general',
  'gen_motor_central',
]);

/**
 * Identifica se um item do catálogo pertence aos arquivos centrais de restrições.
 * Para que serve: exigir token administrativo válido ao abrir, salvar ou restaurar
 * os códigos dos Módulos 1 e 2 mesmo quando acessados pela aba Catálogo.
 */
export function isCentralRestrictionsCatalogItem(
  itemId?: string | null,
  relativePath?: string | null
): boolean {
  if (itemId && CENTRAL_RESTRICTIONS_ITEM_IDS.has(itemId)) return true;
  if (!relativePath) return false;
  const norm = relativePath.replace(/\\/g, '/');
  return (
    norm.endsWith('generationRestrictionsEngine.ts') ||
    norm.endsWith('maskRestrictionsEngine.ts') ||
    norm.endsWith('GenerationRestrictionsEngine.kt') ||
    norm.endsWith('MaskRestrictionsEngine.kt') ||
    norm.endsWith('MotorCentralGeracaoEdicao.kt') ||
    norm.endsWith('RestrictionsManager.kt') ||
    norm.endsWith('rules/nexaforge_rules.json') ||
    norm.endsWith('rules/safeguards_core.json')
  );
}

/**
 * Constrói cabeçalhos JSON com Bearer opcional quando há sessão administrativa ativa.
 * Para que serve: autenticar chamadas protegidas sem gravar token em localStorage.
 */
export function buildAdminAuthHeaders(token?: string | null): Record<string, string> {
  const headers: Record<string, string> = { 'Content-Type': 'application/json' };
  if (token) {
    headers.Authorization = `Bearer ${token}`;
  }
  return headers;
}

/**
 * Consulta o status da configuração e sessão administrativa no servidor.
 */
export async function fetchControlCenterAuthStatus(
  token?: string | null
): Promise<RestrictionsAdminAuthStatus> {
  const resp = await fetch('/api/restrictions-control/auth/status', {
    headers: token ? { Authorization: `Bearer ${token}` } : undefined,
  });
  const data = await resp.json().catch(() => ({}));
  if (!resp.ok) {
    throw new Error(data?.error || 'Falha ao verificar status do login administrativo.');
  }
  return {
    configured: Boolean(data.configured),
    envManaged: Boolean(data.envManaged),
    authenticated: Boolean(data.authenticated),
    adminUsername: data.adminUsername || null,
    sessionExpiresAtIso: data.sessionExpiresAtIso || null,
    attemptHistory: Array.isArray(data.attemptHistory) ? data.attemptHistory : [],
  };
}

/**
 * Cadastra o administrador inicial da Central quando ainda não há credencial definida.
 */
export async function setupControlCenterAdmin(
  username: string,
  password: string
): Promise<{
  ok: boolean;
  token?: string;
  adminUsername?: string;
  requiresSetup?: boolean;
  attemptHistory?: RestrictionsAccessAttempt[];
  error?: string;
}> {
  const resp = await fetch('/api/restrictions-control/auth/setup', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username, password }),
  });
  const data = await resp.json().catch(() => ({}));
  if (!resp.ok || !data?.ok) {
    return {
      ok: false,
      error: data?.error || 'Não foi possível cadastrar o login administrativo.',
    };
  }
  return {
    ok: true,
    token: data.token,
    adminUsername: data.adminUsername,
    attemptHistory: Array.isArray(data.attemptHistory) ? data.attemptHistory : [],
  };
}

/**
 * Autentica o administrador e retorna um token Bearer em memória para a sessão.
 */
export async function loginControlCenterAdmin(
  username: string,
  password: string
): Promise<{
  ok: boolean;
  token?: string;
  adminUsername?: string;
  requiresSetup?: boolean;
  attemptHistory?: RestrictionsAccessAttempt[];
  error?: string;
}> {
  const resp = await fetch('/api/restrictions-control/auth/login', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username, password }),
  });
  const data = await resp.json().catch(() => ({}));
  if (!resp.ok || !data?.ok) {
    return {
      ok: false,
      requiresSetup: Boolean(data?.requiresSetup),
      attemptHistory: Array.isArray(data?.attemptHistory) ? data.attemptHistory : undefined,
      error: data?.error || 'Acesso negado: usuário ou senha inválidos.',
    };
  }
  return {
    ok: true,
    token: data.token,
    adminUsername: data.adminUsername,
    attemptHistory: Array.isArray(data.attemptHistory) ? data.attemptHistory : [],
  };
}

/**
 * Encerra a sessão administrativa ativa no servidor.
 */
export async function logoutControlCenterAdmin(
  token?: string | null
): Promise<{ attemptHistory: RestrictionsAccessAttempt[] }> {
  const resp = await fetch('/api/restrictions-control/auth/logout', {
    method: 'POST',
    headers: token ? { Authorization: `Bearer ${token}` } : undefined,
  });
  const data = await resp.json().catch(() => ({}));
  return {
    attemptHistory: Array.isArray(data?.attemptHistory) ? data.attemptHistory : [],
  };
}

/**
 * Carrega os dois módulos independentes (Área A: Motor de Geração, Área B: Motor de Máscaras).
 */
export async function fetchControlCenterModules(token: string): Promise<{
  generation: ControlCenterModuleArea;
  mask: ControlCenterModuleArea;
}> {
  const resp = await fetch('/api/restrictions-control/modules', {
    headers: { Authorization: `Bearer ${token}` },
  });
  const data = await resp.json().catch(() => ({}));
  if (resp.status === 401) {
    throw new Error('AUTH_REQUIRED');
  }
  if (!resp.ok || !data?.ok) {
    throw new Error(data?.error || 'Erro ao carregar Módulos 1 e 2 da Central.');
  }
  return {
    generation: data.generation,
    mask: data.mask,
  };
}

/**
 * Salva e recarrega ao vivo um dos dois módulos na Central de Controle das Restrições.
 */
export async function saveControlCenterModule(
  token: string,
  moduleKey: 'generation' | 'mask',
  code: string,
  reason: string
): Promise<{ ok: boolean; message: string; sha256?: string }> {
  const resp = await fetch('/api/restrictions-control/save', {
    method: 'POST',
    headers: buildAdminAuthHeaders(token),
    body: JSON.stringify({ moduleKey, code, reason }),
  });
  const data = await resp.json().catch(() => ({}));
  if (resp.status === 401) {
    throw new Error('AUTH_REQUIRED');
  }
  if (!resp.ok || !data?.ok) {
    throw new Error(data?.error || 'Falha ao validar/salvar módulo.');
  }
  return {
    ok: true,
    message: data.message || 'Alterações salvas e aplicadas.',
    sha256: data.sha256,
  };
}

/**
 * Restaura o código original ou uma versão anterior de backup de um dos dois módulos.
 */
export async function rollbackControlCenterModule(
  token: string,
  moduleKey: 'generation' | 'mask',
  versionId?: string
): Promise<{ ok: boolean; message: string }> {
  const resp = await fetch('/api/restrictions-control/rollback', {
    method: 'POST',
    headers: buildAdminAuthHeaders(token),
    body: JSON.stringify({ moduleKey, versionId }),
  });
  const data = await resp.json().catch(() => ({}));
  if (resp.status === 401) {
    throw new Error('AUTH_REQUIRED');
  }
  if (!resp.ok || !data?.ok) {
    throw new Error(data?.error || 'Falha ao restaurar versão do módulo.');
  }
  return {
    ok: true,
    message: data.message || 'Código restaurado e recarregado.',
  };
}
