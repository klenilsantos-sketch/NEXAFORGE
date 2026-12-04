import React, { useEffect, useState } from 'react';
import { AlertOctagon, Check, Copy, History, Trash2, X } from 'lucide-react';
import {
  clearWebDiagnosticsHistory,
  closeWebDiagnosticsHistory,
  dismissActiveWebDiagnostic,
  formatDiagnosticReportText,
  getWebDiagnosticsSnapshot,
  openWebDiagnosticsHistory,
  selectWebDiagnosticHistoryItem,
  subscribeWebDiagnostics,
  WebDiagnosticReport,
  WebDiagnosticsState,
} from '../engine/diagnosticsBus';

async function copyTextSafe(text: string): Promise<boolean> {
  try {
    if (navigator.clipboard && navigator.clipboard.writeText) {
      await navigator.clipboard.writeText(text);
      return true;
    }
  } catch {
    // Fallback below
  }
  try {
    const textarea = document.createElement('textarea');
    textarea.value = text;
    textarea.style.position = 'fixed';
    textarea.style.opacity = '0';
    document.body.appendChild(textarea);
    textarea.select();
    const ok = document.execCommand('copy');
    document.body.removeChild(textarea);
    return ok;
  } catch {
    return false;
  }
}

const DiagnosticFields: React.FC<{ report: WebDiagnosticReport }> = ({ report }) => {
  const [showTech, setShowTech] = useState(false);

  return (
    <div className="space-y-2.5 text-xs">
      <div className="rounded-xl border border-slate-200 bg-slate-50 p-2.5 dark:border-slate-800 dark:bg-slate-950">
        <p className="font-semibold text-[#1A365D] dark:text-sky-300">
          1. Aonde foi que aconteceu aquele erro
        </p>
        <p className="mt-0.5 text-slate-800 dark:text-slate-200">{report.whereHappened}</p>
      </div>

      <div className="rounded-xl border border-slate-200 bg-slate-50 p-2.5 dark:border-slate-800 dark:bg-slate-950">
        <p className="font-semibold text-[#1A365D] dark:text-sky-300">
          2. Em que momento foi que aconteceu
        </p>
        <p className="mt-0.5 text-slate-800 dark:text-slate-200">{report.whenHappened}</p>
      </div>

      <div className="rounded-xl border border-slate-200 bg-slate-50 p-2.5 dark:border-slate-800 dark:bg-slate-950">
        <p className="font-semibold text-[#1A365D] dark:text-sky-300">
          3. Por que que ele aconteceu
        </p>
        <p className="mt-0.5 text-slate-800 dark:text-slate-200">{report.whyHappened}</p>
      </div>

      <div className="rounded-xl border border-red-200 bg-red-50/70 p-2.5 dark:border-red-900/60 dark:bg-red-950/30">
        <p className="font-semibold text-red-700 dark:text-red-300">
          4. O que foi que causou aquele erro
        </p>
        <p className="mt-0.5 text-red-900 dark:text-red-100">{report.whatCaused}</p>
      </div>

      <div className="rounded-xl border border-slate-200 bg-slate-50 p-2.5 dark:border-slate-800 dark:bg-slate-950">
        <p className="font-semibold text-[#1A365D] dark:text-sky-300">
          5. Qual o chamado que causou aquele erro
        </p>
        <p className="mt-0.5 whitespace-pre-wrap font-mono text-[11px] text-slate-800 dark:text-slate-200">
          {report.triggeringCall}
        </p>
      </div>

      {report.technicalDetails.trim() && (
        <div>
          <button
            type="button"
            onClick={() => setShowTech((v) => !v)}
            className="text-[11px] font-semibold text-slate-600 underline hover:text-slate-900 dark:text-slate-400 dark:hover:text-slate-200"
          >
            {showTech ? 'Ocultar detalhes técnicos' : 'Ver pilha / detalhes técnicos'}
          </button>
          {showTech && (
            <pre className="mt-1.5 max-h-40 overflow-auto rounded-lg bg-slate-900 p-2.5 font-mono text-[10px] text-slate-100">
              {report.technicalDetails}
            </pre>
          )}
        </div>
      )}
    </div>
  );
};

export const DiagnosticReportModal: React.FC = () => {
  const [diagState, setDiagState] = useState<WebDiagnosticsState>(() => getWebDiagnosticsSnapshot());
  const [copiedId, setCopiedId] = useState<string | null>(null);

  useEffect(() => {
    return subscribeWebDiagnostics(() => {
      setDiagState({ ...getWebDiagnosticsSnapshot() });
    });
  }, []);

  const active = diagState.activeReport;
  const selectedHistory =
    diagState.history.find((item) => item.id === diagState.selectedHistoryId) ??
    diagState.history[0] ??
    null;

  return (
    <>
      {active && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/60 p-4 backdrop-blur-xs">
          <div className="flex max-h-[90vh] w-full max-w-lg flex-col rounded-2xl border border-red-200 bg-white shadow-2xl dark:border-red-900/70 dark:bg-slate-900">
            <div className="flex items-start justify-between gap-3 border-b border-slate-200 px-5 py-4 dark:border-slate-800">
              <div className="flex items-start gap-2.5">
                <AlertOctagon className="mt-0.5 h-5 w-5 shrink-0 text-red-600 dark:text-red-400" />
                <div>
                  <p className="text-[11px] font-bold uppercase tracking-wide text-red-600 dark:text-red-400">
                    {active.severity}
                  </p>
                  <h3 className="text-sm font-bold text-slate-900 dark:text-white">
                    {active.title}
                  </h3>
                </div>
              </div>
              <button
                type="button"
                onClick={dismissActiveWebDiagnostic}
                aria-label="Fechar"
                className="rounded-lg p-1 text-slate-400 hover:bg-slate-100 hover:text-slate-700 dark:hover:bg-slate-800"
              >
                <X className="h-4 w-4" />
              </button>
            </div>

            <div className="flex-1 overflow-y-auto px-5 py-4">
              <DiagnosticFields report={active} />
            </div>

            <div className="flex flex-wrap items-center justify-between gap-2 border-t border-slate-200 px-5 py-3.5 dark:border-slate-800">
              <button
                type="button"
                onClick={async () => {
                  const ok = await copyTextSafe(formatDiagnosticReportText(active));
                  if (ok) {
                    setCopiedId(active.id);
                    setTimeout(() => setCopiedId(null), 2500);
                  }
                }}
                className="inline-flex items-center gap-1.5 rounded-xl bg-red-600 px-3.5 py-2 text-xs font-semibold text-white transition hover:bg-red-700"
              >
                {copiedId === active.id ? (
                  <>
                    <Check className="h-3.5 w-3.5" />
                    Erro copiado!
                  </>
                ) : (
                  <>
                    <Copy className="h-3.5 w-3.5" />
                    Copiar erro completo
                  </>
                )}
              </button>

              <div className="flex items-center gap-2">
                {diagState.history.length > 1 && (
                  <button
                    type="button"
                    onClick={() => {
                      dismissActiveWebDiagnostic();
                      openWebDiagnosticsHistory();
                    }}
                    className="inline-flex items-center gap-1 rounded-xl border border-slate-300 px-3 py-2 text-xs font-semibold text-slate-700 hover:bg-slate-50 dark:border-slate-700 dark:text-slate-200 dark:hover:bg-slate-800"
                  >
                    <History className="h-3.5 w-3.5" />
                    Relatórios ({diagState.history.length})
                  </button>
                )}
                <button
                  type="button"
                  onClick={dismissActiveWebDiagnostic}
                  className="rounded-xl px-3 py-2 text-xs font-semibold text-slate-600 hover:bg-slate-100 dark:text-slate-300 dark:hover:bg-slate-800"
                >
                  Fechar
                </button>
              </div>
            </div>
          </div>
        </div>
      )}

      {diagState.historyOpen && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/60 p-4 backdrop-blur-xs">
          <div className="flex max-h-[90vh] w-full max-w-xl flex-col rounded-2xl border border-slate-200 bg-white shadow-2xl dark:border-slate-800 dark:bg-slate-900">
            <div className="flex items-center justify-between border-b border-slate-200 px-5 py-4 dark:border-slate-800">
              <div className="flex items-center gap-2">
                <History className="h-4 w-4 text-[#1A365D] dark:text-sky-300" />
                <h3 className="text-sm font-bold text-slate-900 dark:text-white">
                  Relatórios de Erro e Execução ({diagState.history.length})
                </h3>
              </div>
              <button
                type="button"
                onClick={closeWebDiagnosticsHistory}
                className="rounded-lg p-1 text-slate-400 hover:bg-slate-100 hover:text-slate-700 dark:hover:bg-slate-800"
              >
                <X className="h-4 w-4" />
              </button>
            </div>

            <div className="flex-1 space-y-3 overflow-y-auto px-5 py-4">
              {diagState.history.length === 0 ? (
                <p className="text-xs text-slate-500 dark:text-slate-400">
                  Nenhum erro ou falha de execução registrado até o momento.
                </p>
              ) : (
                <>
                  <div className="flex flex-wrap gap-1.5">
                    {diagState.history.map((item) => {
                      const selected = selectedHistory?.id === item.id;
                      return (
                        <button
                          key={item.id}
                          type="button"
                          onClick={() => selectWebDiagnosticHistoryItem(item.id)}
                          className={`rounded-lg border px-2.5 py-1 text-left text-[11px] font-medium transition ${
                            selected
                              ? 'border-[#1A365D] bg-[#1A365D] text-white dark:border-sky-500 dark:bg-sky-500 dark:text-slate-950'
                              : 'border-slate-200 bg-slate-50 text-slate-700 hover:bg-slate-100 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-200'
                          }`}
                        >
                          {item.whenHappened.split(' • ')[0]} • {item.title}
                        </button>
                      );
                    })}
                  </div>

                  {selectedHistory && (
                    <div className="space-y-3 border-t border-slate-200 pt-3 dark:border-slate-800">
                      <p className="text-xs font-bold text-red-600 dark:text-red-400">
                        {selectedHistory.severity} — {selectedHistory.title}
                      </p>
                      <DiagnosticFields report={selectedHistory} />
                    </div>
                  )}
                </>
              )}
            </div>

            <div className="flex flex-wrap items-center justify-between gap-2 border-t border-slate-200 px-5 py-3.5 dark:border-slate-800">
              <div className="flex items-center gap-2">
                {selectedHistory && (
                  <button
                    type="button"
                    onClick={async () => {
                      const ok = await copyTextSafe(formatDiagnosticReportText(selectedHistory));
                      if (ok) {
                        setCopiedId(selectedHistory.id);
                        setTimeout(() => setCopiedId(null), 2500);
                      }
                    }}
                    className="inline-flex items-center gap-1.5 rounded-xl bg-[#1A365D] px-3 py-2 text-xs font-semibold text-white hover:bg-[#142a49]"
                  >
                    <Copy className="h-3.5 w-3.5" />
                    {copiedId === selectedHistory.id ? 'Copiado!' : 'Copiar este relatório'}
                  </button>
                )}
                {diagState.history.length > 0 && (
                  <button
                    type="button"
                    onClick={clearWebDiagnosticsHistory}
                    className="inline-flex items-center gap-1 rounded-xl border border-red-200 px-3 py-2 text-xs font-semibold text-red-600 hover:bg-red-50 dark:border-red-900 dark:text-red-400 dark:hover:bg-red-950/30"
                  >
                    <Trash2 className="h-3.5 w-3.5" />
                    Limpar
                  </button>
                )}
              </div>
              <button
                type="button"
                onClick={closeWebDiagnosticsHistory}
                className="rounded-xl px-3 py-2 text-xs font-semibold text-slate-600 hover:bg-slate-100 dark:text-slate-300 dark:hover:bg-slate-800"
              >
                Fechar
              </button>
            </div>
          </div>
        </div>
      )}
    </>
  );
};
