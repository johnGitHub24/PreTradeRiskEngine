/**
 * 【職責】PreTradeRisk hover 呼叫鏈純函式（對齊 TradingProtection／FinTechDemo）。
 */
export const ACTION_TRACE_KEYS = [
  'action:place', 'action:refresh', 'action:concurrent',
  'panel:snapshot', 'panel:flow', 'status:FILLED', 'status:REJECTED'
];

export function expectedTraceKeys() {
  return [...ACTION_TRACE_KEYS];
}

export function layerOf(simpleName) {
  if (simpleName.endsWith('Controller')) return 'Controller';
  if (simpleName.includes('Rule') || simpleName.includes('Guard')) return 'Risk';
  if (simpleName.includes('Ledger') || simpleName.includes('Hold')) return 'Ledger';
  if (simpleName.endsWith('Service')) return 'Service';
  return 'Domain';
}

export function formatRef(ref) {
  const [fqcn, method] = String(ref).split('#');
  const simple = fqcn.slice(fqcn.lastIndexOf('.') + 1);
  return { ref, label: simple + '.' + method, layer: layerOf(simple) };
}

const ENTRY_ZH = { HTTP: 'HTTP', KAFKA: 'Kafka', SCHEDULED: '排程', NONE: '無路徑' };

export function entryKey(e) {
  if (!e || !e.kind || e.kind === 'NONE') return null;
  if (e.kind === 'KAFKA') return e.kind + ' ' + e.topic;
  if (e.kind === 'SCHEDULED') return e.kind + ' ' + (e.property ?? e.every);
  const detail = [e.method, e.path].filter(Boolean).join(' ');
  return detail ? e.kind + ' ' + detail : null;
}

export function buildTrace(traces, key, glossary = {}) {
  const t = key && traces ? traces[key] : null;
  if (!t || Array.isArray(t)) return null;
  const e = t.entry || { kind: 'NONE' };
  let entry = '目前沒有程式路徑會產生此狀態';
  if (e.kind === 'HTTP') entry = e.method + ' ' + e.path;
  else if (e.kind === 'KAFKA') entry = 'topic ' + e.topic;
  else if (e.kind === 'SCHEDULED') entry = '@Scheduled（${' + (e.every || e.property) + '}）';
  const methods = glossary.methods || {};
  return {
    key,
    kind: e.kind,
    kindZh: ENTRY_ZH[e.kind] ?? e.kind,
    entry,
    entryZh: (glossary.entries || {})[entryKey(e)] || '',
    zh: t.zh ?? '',
    steps: (t.chain || []).map((ref) => ({ ...formatRef(ref), zh: methods[ref] || '' }))
  };
}
