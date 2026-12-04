export type WebDiagnosticSeverity =
  | 'Erro de Execução'
  | 'Falha Silenciosa / Não Executado'
  | 'Bloqueio por Regra / Validação'
  | 'Falha Inesperada';

export interface WebDiagnosticReport {
  id: string;
  timestampMs: number;
  severity: WebDiagnosticSeverity;
  title: string;
  whereHappened: string;
  whenHappened: string;
  whyHappened: string;
  whatCaused: string;
  triggeringCall: string;
  technicalDetails: string;
}

export interface WebDiagnosticsState {
  activeReport: WebDiagnosticReport | null;
  historyOpen: boolean;
  selectedHistoryId: string | null;
  history: WebDiagnosticReport[];
}

const STORAGE_KEY = 'nexaforge_web_diagnostics_v1';
const MAX_HISTORY = 30;
const DEDUP_WINDOW_MS = 1500;

let lastSignature = '';
let lastReportedMs = 0;

function loadInitialHistory(): WebDiagnosticReport[] {
  if (typeof window === 'undefined') return [];
  try {
    const raw = window.localStorage.getItem(STORAGE_KEY);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    return Array.isArray(parsed) ? parsed.slice(0, MAX_HISTORY) : [];
  } catch {
    return [];
  }
}

function saveHistory(history: WebDiagnosticReport[]) {
  if (typeof window === 'undefined') return;
  try {
    window.localStorage.setItem(STORAGE_KEY, JSON.stringify(history.slice(0, MAX_HISTORY)));
  } catch {
    // Ignore storage quota errors
  }
}

let state: WebDiagnosticsState = {
  activeReport: null,
  historyOpen: false,
  selectedHistoryId: null,
  history: loadInitialHistory(),
};

const listeners = new Set<() => void>();

function notify() {
  listeners.forEach((fn) => fn());
}

export function subscribeWebDiagnostics(listener: () => void): () => void {
  listeners.add(listener);
  return () => {
    listeners.delete(listener);
  };
}

export function getWebDiagnosticsSnapshot(): WebDiagnosticsState {
  return state;
}

export function formatDiagnosticReportText(report: WebDiagnosticReport): string {
  const lines = [
    '=== RELATÓRIO DE DIAGNÓSTICO NEXAFORGE STUDIO ===',
    `ID: ${report.id}`,
    `Severidade: ${report.severity}`,
    `Título: ${report.title}`,
    '',
    '1. AONDE FOI QUE ACONTECEU AQUELE ERRO:',
    report.whereHappened,
    '',
    '2. EM QUE MOMENTO FOI QUE ACONTECEU:',
    report.whenHappened,
    '',
    '3. POR QUE QUE ELE ACONTECEU:',
    report.whyHappened,
    '',
    '4. O QUE FOI QUE CAUSOU AQUELE ERRO:',
    report.whatCaused,
    '',
    '5. QUAL O CHAMADO QUE CAUSOU AQUELE ERRO:',
    report.triggeringCall,
  ];
  if (report.technicalDetails.trim()) {
    lines.push('', '--- DETALHES TÉCNICOS / PILHA ---', report.technicalDetails);
  }
  lines.push('=== FIM DO RELATÓRIO ===');
  return lines.join('\n');
}

function explainWebRootCause(whatCaused: string, whereHappened: string, customWhy?: string): string {
  if (customWhy && customWhy.trim()) return customWhy.trim();
  const combined = `${whatCaused} ${whereHappened}`.toLowerCase();

  if (combined.includes('bloqueado') || combined.includes('salvaguarda') || combined.includes('aprovação')) {
    return 'Uma regra do perfil de restrições ou salvaguarda obrigatória do pipeline impediu a execução antes de processar a imagem/código.';
  }
  if (combined.includes('/api/inference') || combined.includes('onnx') || combined.includes('http 5') || combined.includes('http 4')) {
    return 'O servidor local de inferência (/api/inference) retornou erro ou os arquivos do modelo ONNX não puderam ser executados neste ambiente.';
  }
  if (combined.includes('formato não suportado') || combined.includes('dimensões inválidas') || combined.includes('2d')) {
    return 'O navegador não conseguiu decodificar o arquivo como uma imagem compatível ou o canvas 2D não pôde ser inicializado.';
  }
  if (combined.includes('validação') || combined.includes('sintaxe') || combined.includes('chave') || combined.includes('travessia')) {
    return 'O validador estático detectou erro de sintaxe, regra de segurança ou bloqueio estrutural antes de aplicar a alteração.';
  }
  if (combined.includes('imagedataurl') || combined.includes('não executou') || combined.includes('vazio')) {
    return 'A chamada retornou sem entregar a imagem final esperada, caracterizando falha de integridade da execução.';
  }
  return 'Não foi possível determinar automaticamente a causa raiz exata além da mensagem retornada; consulte os campos "O que causou", "Chamado" e detalhes técnicos abaixo.';
}

export function reportWebDiagnosticError(input: {
  title: string;
  whereHappened: string;
  moment: string;
  whatCaused: string;
  triggeringCall: string;
  error?: unknown;
  whyOverride?: string;
  severity?: WebDiagnosticSeverity;
}): WebDiagnosticReport {
  const now = Date.now();
  const sig = `${input.whereHappened}|${input.whatCaused}|${input.triggeringCall}`;
  if (sig === lastSignature && now - lastReportedMs < DEDUP_WINDOW_MS && state.history[0]) {
    return state.history[0];
  }
  lastSignature = sig;
  lastReportedMs = now;

  const formattedTime = new Date(now).toLocaleString('pt-BR');
  const errObj = input.error instanceof Error ? input.error : null;
  const report: WebDiagnosticReport = {
    id: `wdiag_${now}_${Math.random().toString(36).slice(2, 6)}`,
    timestampMs: now,
    severity: input.severity ?? 'Erro de Execução',
    title: input.title,
    whereHappened: input.whereHappened,
    whenHappened: `${formattedTime} • ${input.moment}`,
    whyHappened: explainWebRootCause(input.whatCaused, input.whereHappened, input.whyOverride),
    whatCaused: input.whatCaused,
    triggeringCall: input.triggeringCall,
    technicalDetails: errObj?.stack ? errObj.stack.slice(0, 2500) : '',
  };

  const nextHistory = [report, ...state.history].slice(0, MAX_HISTORY);
  saveHistory(nextHistory);
  state = {
    ...state,
    activeReport: report,
    history: nextHistory,
  };
  notify();
  return report;
}

export function reportWebExecutionMismatch(input: {
  title: string;
  whereHappened: string;
  moment: string;
  expectedOutcome: string;
  actualOutcome: string;
  triggeringCall: string;
}): WebDiagnosticReport {
  return reportWebDiagnosticError({
    title: input.title,
    whereHappened: input.whereHappened,
    moment: input.moment,
    whatCaused: `Esperado: ${input.expectedOutcome} | Observado: ${input.actualOutcome}`,
    triggeringCall: input.triggeringCall,
    whyOverride: `O aplicativo não executou o que deveria entregar (${input.expectedOutcome}), encerrando com (${input.actualOutcome}).`,
    severity: 'Falha Silenciosa / Não Executado',
  });
}

export function dismissActiveWebDiagnostic() {
  state = { ...state, activeReport: null };
  notify();
}

export function openWebDiagnosticsHistory() {
  state = {
    ...state,
    historyOpen: true,
    selectedHistoryId: state.selectedHistoryId ?? state.history[0]?.id ?? null,
  };
  notify();
}

export function closeWebDiagnosticsHistory() {
  state = { ...state, historyOpen: false };
  notify();
}

export function selectWebDiagnosticHistoryItem(id: string) {
  state = { ...state, selectedHistoryId: id };
  notify();
}

export function clearWebDiagnosticsHistory() {
  saveHistory([]);
  state = {
    activeReport: null,
    historyOpen: false,
    selectedHistoryId: null,
    history: [],
  };
  notify();
}
