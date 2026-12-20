/**
 * PreTradeRiskEngine L1 UI Smoke — 純 JS（對齊 FinTechDemo／Payment runner）。
 * <p>風險情境（CONC-001、IDEM-001／002）每案先 {@code POST /demo/accounts} 開一個注資 10000 的新帳戶，
 * 不污染 DEMO-001，也讓同一個 bootRun 內重跑 Runner 結果不變。
 * HOLD-002／003、CONC-002 需 {@code risk.hold.mode=redis}（預設 memory），只列在頁尾唯讀表。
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

/** 開一個注資 {@code funds} 的 Demo 帳戶，回 tradingAccountId。 */
async function openAccount(funds) {
    const res = await fetch(`${API}/demo/accounts?funds=${funds}`, { method: 'POST' });
    if (res.status !== 201) throw new Error('open demo account HTTP ' + res.status);
    return (await res.json()).tradingAccountId;
}

async function snapshotOf(accountId) {
    const res = await fetch(`${API}/accounts/${accountId}/snapshot`);
    if (!res.ok) throw new Error('snapshot HTTP ' + res.status);
    return res.json();
}

/** 依狀態碼分組計數，例如 { 201: 20, 422: 30 }。 */
function countStatuses(results) {
    return results.reduce((acc, r) => { acc[r.status] = (acc[r.status] || 0) + 1; return acc; }, {});
}

/**
 * 【職責】斷言「只扣一次」：可用額度＝10000−500、本帳戶 FILLED 恰 1 筆、全域借貸平衡。
 * 【概念】分錄張數只在 Gradle（AccountBook 直查 DB）；前台以 filledCount＋可用額度驗資金面。
 */
async function assertChargedOnce(accountId, logs) {
    const snap = await snapshotOf(accountId);
    logs.push('available=' + snap.available + ' filled=' + snap.filledCount + ' balanced=' + snap.ledgerBalanced);
    if (Number(snap.available) !== 9500) throw new Error('expected available 9500 got ' + snap.available);
    if (snap.filledCount !== 1) throw new Error('expected filledCount 1 got ' + snap.filledCount);
    if (snap.ledgerBalanced !== true) throw new Error('ledger not balanced');
}

/**
 * 【職責】渲染「風險情境測試（由 gradlew check 整合測試驗證）」唯讀表。
 * <p>【技巧】資料來源 {@code /test/risk-cases.json}（與 docs/testing.md §風險情境測試同步）；
 * 字串一律經 {@code textContent} 寫入，不拼 innerHTML。
 * <p>【概念】表格放在 {@code #smoke-app} 外，不影響 headless 對結果卡的判定。
 */
async function renderRiskCases() {
    const body = document.getElementById('risk-cases-body');
    if (!body) return;
    try {
        const res = await fetch('/test/risk-cases.json', { cache: 'no-store' });
        if (!res.ok) throw new Error('HTTP ' + res.status);
        const data = await res.json();
        for (const row of data.cases) {
            const tr = document.createElement('tr');
            for (const v of [row.caseId, row.category, row.verifies, row.testClass, row.runner, row.bugFixed || '—']) {
                const td = document.createElement('td');
                td.textContent = v;
                tr.appendChild(td);
            }
            body.appendChild(tr);
        }
    } catch (e) {
        const tr = document.createElement('tr');
        const td = document.createElement('td');
        td.colSpan = 6;
        td.textContent = 'risk-cases.json 載入失敗：' + e;
        tr.appendChild(td);
        body.appendChild(tr);
    }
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
        }],
        ['CONC-001', '新帳戶 10000 × 50 筆 500 併發 → 20 成 30 拒', '功能測試：同一帳戶 50 筆買單同時送出（各 500、資金只夠 20 筆），驗證原子預扣不超賣、帳不歪。成功條件：恰 20 筆 HTTP 201 FILLED、30 筆 422、無 5xx；快照 available=0、filledCount=20、rejectedCount=30、ledgerBalanced=true。', async (logs) => {
            const id = await openAccount(10000);
            const results = await Promise.all(Array.from({ length: 50 }, (_, i) =>
                place(id, `smoke-conc-${id}-${i}`, 'FUND', 1, 500)));
            const counts = countStatuses(results);
            logs.push('account=' + id + ' ' + JSON.stringify(counts));
            if (results.some(r => r.status >= 500)) throw new Error('got 5xx');
            if (counts[201] !== 20 || counts[422] !== 30) throw new Error('expected 20×201 + 30×422');
            if (results.some(r => r.status === 201 && r.body.status !== 'FILLED')) throw new Error('201 but not FILLED');
            const snap = await snapshotOf(id);
            logs.push('available=' + snap.available + ' filled=' + snap.filledCount + ' rejected=' + snap.rejectedCount + ' balanced=' + snap.ledgerBalanced);
            if (Number(snap.available) !== 0) throw new Error('expected available 0');
            if (snap.filledCount !== 20 || snap.rejectedCount !== 30) throw new Error('expected filled 20 / rejected 30');
            if (snap.ledgerBalanced !== true) throw new Error('ledger not balanced');
        }],
        ['IDEM-001', '同 key 依序重送 → 同一張單、只扣一次', '功能測試：同一個 X-Idempotency-Key 下單送兩次（模擬網路重試），驗證不會重複預扣與過帳；被風控拒絕的 key 重送也回同一個拒絕。成功條件：兩次皆 HTTP 201、同一 orderId、第一次 replayed=false、第二次 replayed=true；available=9500、filledCount=1；肥手指 key 重送兩次皆 422 R_FAT_FINGER。', async (logs) => {
            const id = await openAccount(10000);
            const key = `smoke-idem1-${id}`;
            const first = await place(id, key, 'FUND', 1, 500);
            const second = await place(id, key, 'FUND', 1, 500);
            logs.push('HTTP ' + first.status + '/' + second.status + ' orderId=' + first.body.orderId + '/' + second.body.orderId
                + ' replayed=' + first.body.replayed + '/' + second.body.replayed);
            if (first.status !== 201 || second.status !== 201) throw new Error('expected 201 twice');
            if (first.body.orderId !== second.body.orderId) throw new Error('orderId differs');
            if (first.body.replayed !== false || second.body.replayed !== true) throw new Error('expected replayed false→true');
            await assertChargedOnce(id, logs);
            const rejectKey = `smoke-idem1-rej-${id}`;
            const r1 = await place(id, rejectKey, 'AAPL', 1, 250);
            const r2 = await place(id, rejectKey, 'AAPL', 1, 250);
            logs.push('reject replay HTTP ' + r1.status + '/' + r2.status + ' rule=' + r1.body.ruleCode + '/' + r2.body.ruleCode);
            if (r1.status !== 422 || r2.status !== 422) throw new Error('expected 422 twice');
            if (r1.body.ruleCode !== 'R_FAT_FINGER' || r2.body.ruleCode !== r1.body.ruleCode) throw new Error('expected same R_FAT_FINGER');
        }],
        ['IDEM-002', '同 key 8 筆併發 → 全 201、單一 orderId', '功能測試：同一個 X-Idempotency-Key 8 個請求同時送出（併發重送），驗證只有一張單、只扣一次，輸家不會撞唯一索引變 500。成功條件：8 筆皆 HTTP 201（無 5xx）、orderId 全相同、恰 1 筆 replayed=false；available=9500、filledCount=1。', async (logs) => {
            const id = await openAccount(10000);
            const key = `smoke-idem2-${id}`;
            const results = await Promise.all(Array.from({ length: 8 }, () => place(id, key, 'FUND', 1, 500)));
            const counts = countStatuses(results);
            const orderIds = new Set(results.map(r => r.body.orderId));
            const originals = results.filter(r => r.body.replayed === false).length;
            logs.push(JSON.stringify(counts) + ' orderIds=' + [...orderIds].join(',') + ' nonReplayed=' + originals);
            if (counts[201] !== 8) throw new Error('expected 8×201');
            if (orderIds.size !== 1) throw new Error('expected one orderId');
            if (originals !== 1) throw new Error('expected exactly one non-replayed');
            await assertChargedOnce(id, logs);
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

renderRiskCases();

runBtn.addEventListener('click', runTests);
