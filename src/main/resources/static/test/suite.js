/**
 * PreTradeRiskEngine L1 UI Smoke — 純 JS（對齊 FinTechDemo／Payment runner）。
 */
const API = '/api/v1';

const appEl = document.getElementById('smoke-app');
const runBtn = document.getElementById('run-btn');
const resultsEl = document.getElementById('results');

function setStatus(value, failures) {
    appEl.dataset.value = value;
    appEl.dataset.failures = String(failures ? 1 : 0);
}

function renderResult(entry) {
    const col = document.createElement('div');
    col.className = 'col-12';
    col.innerHTML = `
      <div class="card"><div class="card-body">
        <div class="d-flex justify-content-between">
          <strong>${entry.caseId}</strong>
          <span class="${entry.pass ? 'pass' : 'fail'}">${entry.pass ? 'PASS' : 'FAIL'}</span>
        </div>
        <div class="muted small">${entry.name}</div>
        <div class="muted small mt-1"><strong>NOTE：</strong>${entry.note}</div>
        ${entry.logs.length ? `<pre class="mt-2 mb-0">${entry.logs.join('\n')}</pre>` : ''}
      </div></div>`;
    resultsEl.appendChild(col);
}

async function runCase(caseId, name, note, fn) {
    const entry = { caseId, name, note: note, pass: false, logs: [] };
    try {
        await fn(entry.logs);
        entry.pass = true;
    } catch (e) {
        entry.logs.push(String(e));
    }
    renderResult(entry);
    return entry;
}

async function seedAccount() {
    const res = await fetch(`${API}/accounts/by-code/DEMO-001`);
    if (!res.ok) throw new Error('seed HTTP ' + res.status);
    return (await res.json()).tradingAccountId;
}

async function place(accountId, key, symbol, qty, price) {
    const res = await fetch(`${API}/orders`, {
        method: 'POST',
        headers: {
            'Content-Type': 'application/json',
            'X-Idempotency-Key': key
        },
        body: JSON.stringify({
            tradingAccountId: accountId,
            symbol,
            side: 'BUY',
            quantity: qty,
            price
        })
    });
    const body = await res.json();
    return { status: res.status, body };
}

async function runTests() {
    if (runBtn.disabled) return;
    runBtn.disabled = true;
    setStatus('running', false);
    resultsEl.innerHTML = '';
    runBtn.textContent = 'TESTING...';

    const cases = [
        ['ORDER-001', 'Happy Path FILLED + demoTrace', '功能測試：以種子帳戶送出符合市場與風控條件的訂單，驗證交易前風控、撮合與教學追蹤鏈路。成功條件：HTTP 201、status=FILLED，且 demoTrace.hops 非空。', async (logs) => {
            const id = await seedAccount();
            const r = await place(id, 'smoke-order-001-' + Date.now(), 'AAPL', 1, 180);
            logs.push('HTTP ' + r.status + ' status=' + r.body.status);
            if (r.status !== 201 || r.body.status !== 'FILLED') throw new Error('expected FILLED');
            if (!r.body.demoTrace?.hops?.length) throw new Error('missing demoTrace hops');
        }],
        ['ORDER-002', 'Fat-finger → 422 R_FAT_FINGER', '功能測試：送出偏離市場價格過大的訂單，驗證 Fat-finger 風控規則會攔截。成功條件：HTTP 422 且 ruleCode=R_FAT_FINGER。', async (logs) => {
            const id = await seedAccount();
            const r = await place(id, 'smoke-fat-' + Date.now(), 'AAPL', 1, 250);
            logs.push('HTTP ' + r.status + ' rule=' + r.body.ruleCode);
            if (r.status !== 422 || r.body.ruleCode !== 'R_FAT_FINGER') {
                throw new Error('expected 422 R_FAT_FINGER');
            }
        }],
        ['SNAP-001', 'snapshot ledgerBalanced=true', '功能測試：查詢帳戶快照，驗證資金與雙式記帳彙總仍保持平衡。成功條件：Snapshot API 回應成功且 ledgerBalanced=true。', async (logs) => {
            const id = await seedAccount();
            const res = await fetch(`${API}/accounts/${id}/snapshot`);
            if (!res.ok) throw new Error('snapshot HTTP ' + res.status);
            const snap = await res.json();
            logs.push('balanced=' + snap.ledgerBalanced + ' available=' + snap.available);
            if (snap.ledgerBalanced !== true) throw new Error('ledger not balanced');
        }],
        ['MKT-001', 'market symbols includes AAPL', '功能測試：查詢可交易市場標的，確認 Demo 所需的 AAPL 行情已載入。成功條件：Market Symbols API 回應成功且清單包含 AAPL。', async (logs) => {
            const res = await fetch(`${API}/market/symbols`);
            if (!res.ok) throw new Error('symbols HTTP ' + res.status);
            const list = await res.json();
            logs.push('count=' + list.length);
            if (!list.find(s => s.symbol === 'AAPL')) throw new Error('AAPL missing');
        }]
    ];

    const results = [];
    for (const [id, name, note, fn] of cases) {
        results.push(await runCase(id, name, note, fn));
    }
    const failed = results.some(r => !r.pass);
    setStatus(failed ? 'fail' : 'pass', failed);
    runBtn.textContent = failed ? 'FAILED — RUN AGAIN' : 'ALL PASS — RUN AGAIN';
    runBtn.className = 'btn btn-lg w-100 mb-4 btn-run ' + (failed ? 'btn-warning' : 'btn-success');
    runBtn.disabled = false;
}

runBtn.addEventListener('click', runTests);
