/**
 * PreTradeRiskEngine 同埠前台（對齊 FinTechDemo 交易前台節奏 + Payment 同埠 Vue）。
 * 【職責】下單／快照／demoTrace／併發演示／服務探測／精確 hover 呼叫鏈。
 */
import { createApp, ref, nextTick, onMounted } from '/vendor/vue.esm-browser.js';
import { buildTrace } from '/risk-trace.js';

const API = '/api/v1';

createApp({
    setup() {
        const loading = ref(false);
        const probing = ref(false);
        const msg = ref('');
        const msgOk = ref(true);
        const seedCode = 'DEMO-001';
        const seedId = ref(null);
        const symbols = ref([]);
        const orders = ref([]);
        const lastTrace = ref(null);
        const snapshot = ref({
            available: '—', filledCount: 0, rejectedCount: 0,
            ledgerBalanced: true, sumDebits: '—', sumCredits: '—'
        });
        const form = ref({
            tradingAccountId: 1,
            symbol: 'AAPL',
            side: 'BUY',
            quantity: 1,
            price: 180,
            idempotencyKey: 'ui-' + Date.now()
        });
        const services = ref([
            { id: 'app', label: 'App :8096', up: false },
            { id: 'prometheus', label: 'Prometheus', up: false },
            { id: 'swagger', label: 'Swagger', up: false }
        ]);
        const tip = ref(null);
        const tipEl = ref(null);
        const glossary = ref({ entries: {}, methods: {} });
        const traces = ref({});
        let hideTimer = null;
        let currentEl = null;
        /** 離視窗底／頂預留（px）；長鏈（送出下單 5 hops）避免第 4～5 點被裁 */
        const TIP_EDGE = 96;
        const TIP_WIDTH = 440;

        const toast = (text, ok = true) => {
            msg.value = text;
            msgOk.value = ok;
        };

        const probeServices = async () => {
            probing.value = true;
            try {
                const checks = await Promise.all([
                    fetch('/actuator/health').then(r => r.ok).catch(() => false),
                    fetch('/actuator/prometheus').then(r => r.ok).catch(() => false),
                    fetch('/v3/api-docs').then(r => r.ok).catch(() => false)
                ]);
                services.value = [
                    { id: 'app', label: 'App :8096', up: checks[0] },
                    { id: 'prometheus', label: 'Prometheus', up: checks[1] },
                    { id: 'swagger', label: 'Swagger', up: checks[2] }
                ];
            } finally {
                probing.value = false;
            }
        };

        const loadSeed = async () => {
            const res = await fetch(`${API}/accounts/by-code/${seedCode}`);
            if (!res.ok) throw new Error('seed account HTTP ' + res.status);
            const data = await res.json();
            seedId.value = data.tradingAccountId;
            form.value.tradingAccountId = data.tradingAccountId;
        };

        const loadSymbols = async () => {
            const res = await fetch(`${API}/market/symbols`);
            if (!res.ok) throw new Error('symbols HTTP ' + res.status);
            symbols.value = await res.json();
            if (symbols.value.length && !symbols.value.find(s => s.symbol === form.value.symbol)) {
                form.value.symbol = symbols.value[0].symbol;
                onSymbol();
            }
        };

        const onSymbol = () => {
            const hit = symbols.value.find(s => s.symbol === form.value.symbol);
            if (hit) form.value.price = Number(hit.refPrice);
        };

        const refresh = async () => {
            loading.value = true;
            try {
                const id = form.value.tradingAccountId;
                const [snapRes, ordRes] = await Promise.all([
                    fetch(`${API}/accounts/${id}/snapshot`),
                    fetch(`${API}/orders?tradingAccountId=${id}`)
                ]);
                if (!snapRes.ok) throw new Error('snapshot HTTP ' + snapRes.status);
                snapshot.value = await snapRes.json();
                orders.value = ordRes.ok ? await ordRes.json() : [];
            } catch (e) {
                toast(String(e), false);
            } finally {
                loading.value = false;
            }
        };

        const placeWith = async (priceOverride) => {
            loading.value = true;
            msg.value = '';
            try {
                const body = {
                    tradingAccountId: form.value.tradingAccountId,
                    symbol: form.value.symbol,
                    side: form.value.side,
                    quantity: form.value.quantity,
                    price: priceOverride ?? form.value.price
                };
                const key = form.value.idempotencyKey || ('ui-' + Date.now());
                const res = await fetch(`${API}/orders`, {
                    method: 'POST',
                    headers: {
                        'Content-Type': 'application/json',
                        'X-Idempotency-Key': key
                    },
                    body: JSON.stringify(body)
                });
                const data = await res.json();
                if (res.status === 201 && data.replayed) {
                    // 同一冪等鍵重送：後端回第一次那張單，沒有再預扣／過帳，保留上一筆的 PROCESS FLOW
                    toast(`冪等重送：沿用訂單 #${data.orderId}（未重複扣款）`, true);
                } else if (res.status === 201) {
                    lastTrace.value = data.demoTrace || null;
                    toast(`FILLED #${data.orderId} notional=${data.notional}`, true);
                } else {
                    lastTrace.value = data.demoTrace || null;
                    toast(`REJECT ${data.ruleCode || res.status}: ${data.detail || data.title}`, false);
                }
                form.value.idempotencyKey = 'ui-' + Date.now();
                await refresh();
            } catch (e) {
                toast(String(e), false);
            } finally {
                loading.value = false;
            }
        };

        const place = () => placeWith(null);

        const placeFatFinger = async () => {
            const ref = symbols.value.find(s => s.symbol === form.value.symbol)?.refPrice || form.value.price;
            await placeWith(Number(ref) * 1.25);
        };

        /** 開新帳戶後 50 筆 FUND@500 併發（CONC-001 前台版）。 */
        const runConcurrent = async () => {
            loading.value = true;
            msg.value = '';
            try {
                const openRes = await fetch(`${API}/demo/accounts?funds=10000`, { method: 'POST' });
                if (!openRes.ok) throw new Error('open demo account failed');
                const opened = await openRes.json();
                const accountId = opened.tradingAccountId;
                form.value.tradingAccountId = accountId;

                const tasks = [];
                for (let i = 0; i < 50; i += 1) {
                    tasks.push(fetch(`${API}/orders`, {
                        method: 'POST',
                        headers: {
                            'Content-Type': 'application/json',
                            'X-Idempotency-Key': `conc-ui-${accountId}-${i}`
                        },
                        body: JSON.stringify({
                            tradingAccountId: accountId,
                            symbol: 'FUND',
                            side: 'BUY',
                            quantity: 1,
                            price: 500
                        })
                    }).then(async (r) => ({ status: r.status, body: await r.json() })));
                }
                const results = await Promise.all(tasks);
                const filled = results.filter(r => r.status === 201).length;
                const rejected = results.filter(r => r.status === 422).length;
                await refresh();
                toast(`併發完成：FILLED=${filled} REJECTED=${rejected} available=${snapshot.value.available}`, filled === 20);
            } catch (e) {
                toast(String(e), false);
            } finally {
                loading.value = false;
            }
        };

        const loadTraceMap = async () => {
            try {
                const res = await fetch('/code-trace.json', { cache: 'no-store' });
                if (!res.ok) return;
                const data = await res.json();
                traces.value = data.traces || {};
                glossary.value = { entries: data.entries || {}, methods: data.methods || {} };
            } catch (_) { /* ignore */ }
        };

        /**
         * 【技巧】對齊 TradingProtection／FinTechDemo：buildTrace 組模型；
         * 貼在元素下方，量完高度後若超出「視窗底 − TIP_EDGE」改放上方。
         */
        const placeTip = async (anchorEl, model) => {
            const r = anchorEl.getBoundingClientRect();
            const x = Math.max(8, Math.min(r.left, window.innerWidth - TIP_WIDTH - 8));
            tip.value = { ...model, x, y: r.bottom + 8, above: false, maxH: Math.max(120, window.innerHeight - r.bottom - TIP_EDGE) };
            currentEl = anchorEl;
            await nextTick();
            const h = tipEl.value?.offsetHeight || 0;
            const bottomLimit = window.innerHeight - TIP_EDGE;
            if (tip.value.y + h > bottomLimit && r.top > h + TIP_EDGE) {
                tip.value = {
                    ...tip.value,
                    above: true,
                    y: r.top - 6,
                    maxH: Math.max(120, r.top - TIP_EDGE)
                };
            }
        };

        const keepTip = () => {
            clearTimeout(hideTimer);
            hideTimer = null;
        };

        const scheduleHideTip = () => {
            clearTimeout(hideTimer);
            hideTimer = setTimeout(() => { tip.value = null; currentEl = null; }, 150);
        };

        const bindTraceHover = () => {
            document.addEventListener('mouseover', (ev) => {
                const el = ev.target.closest('[data-trace]');
                if (!el) return;
                keepTip();
                const model = buildTrace(traces.value, el.getAttribute('data-trace'), glossary.value);
                if (!model) return;
                if (el !== currentEl) placeTip(el, model);
            });
            document.addEventListener('mouseout', (ev) => {
                const el = ev.target.closest('[data-trace]');
                if (!el || el !== currentEl) return;
                if (el.contains(ev.relatedTarget)) return;
                scheduleHideTip();
            });
            window.addEventListener('scroll', (ev) => {
                if (tipEl.value && tipEl.value.contains(ev.target)) return;
                tip.value = null;
                currentEl = null;
            }, true);
        };

        onMounted(async () => {
            bindTraceHover();
            await Promise.all([loadTraceMap(), probeServices(), loadSymbols()]);
            try {
                await loadSeed();
                await refresh();
            } catch (e) {
                toast(String(e), false);
            }
        });

        return {
            loading, probing, msg, msgOk, seedCode, seedId, symbols, orders, lastTrace,
            snapshot, form, services, tip, tipEl, glossary,
            probeServices, onSymbol, refresh, place, placeFatFinger, runConcurrent,
            keepTip, scheduleHideTip
        };
    }
}).mount('#app');
