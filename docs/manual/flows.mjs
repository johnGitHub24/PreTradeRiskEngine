/**
 * 【職責】PreTradeRiskEngine 操作手冊劇本（自動截圖＋紅框標註）。
 * 【概念】EOS 機制 5；真開埠後 .\docs\run-manual.ps1 重產。
 */

export const meta = {
  title: 'PreTradeRiskEngine 操作手冊',
  subtitle: '交易前風控 → Atomic Hold → 雙式記帳（自動截圖產生）',
  prereq: [
    { item: '種子帳戶', value: 'DEMO-001', note: 'bootRun 後自動種子；可用額初始 10000' },
    { item: '網址', value: 'http://localhost:8096/', note: 'Gradle bootRun（勿對 *Application 綠箭頭）' },
    { item: '驗證', value: 'check.ps1', note: '單元＋整合（含 CONC-001）不進本手冊' }
  ]
};

export const chapters = [
  { id: 'start', title: '開始：Demo 入口與教學導航' },
  { id: 'trade', title: '下單：通過風控與肥手指拒絕' },
  { id: 'observe', title: '觀察：快照、呼叫鏈、併發不變量' }
];

/** 導覽圖結局（本倉：成交／風控拒絕） */
export const outcomes = [
  { key: 'filled', label: '風控通過 FILLED', step: 'place-ok', tone: 'ok' },
  { key: 'reject', label: '肥手指 422', step: 'fat-finger', tone: 'warn' }
];

export const steps = [
  {
    id: 'overview',
    chapter: 'start',
    title: '首頁全貌：Demo 入口與導航',
    shot: 'full',
    async run({ ui }) {
      await ui.open();
    },
    callouts: [
      { sel: '[data-eos-demo-entry="true"]', text: 'Demo 入口：教學／觀測按鈕（EOS 機制 6，先探測再開）' },
      { sel: '[data-testid="nav-manual"]', text: '操作手冊：新分頁開啟本手冊（截圖產物）' },
      { sel: '[data-testid="nav-runner"]', text: 'UI Smoke：瀏覽器內跑 ORDER／SNAP 自動驗收' },
      { sel: '[data-testid="nav-swagger"]', text: 'Swagger／OpenAPI' },
      { sel: '#app', text: '交易前台：下單表單、帳戶快照、demoTrace、訂單列表' }
    ],
    purpose: '一頁看懂入口：上面是可探測的教學／觀測捷徑，下面是下單與帳本不變量展示。',
    ops: ['開啟 http://localhost:8096/', '確認 Demo 入口 health 為 UP', '需要對照時點「操作手冊」'],
    expect: '首頁載入；Demo 入口可見；種子帳戶 DEMO-001 已帶入表單。',
    cases: ['BOOT-001'],
    api: 'GET /actuator/health、GET /api/v1/accounts/by-code/DEMO-001',
    traceKey: 'action:refresh'
  },
  {
    id: 'place-ok',
    chapter: 'trade',
    title: 'Happy Path：AAPL 下單成交',
    shot: 'full',
    async run({ ui, state }) {
      state.filled = await ui.placeOrder({ symbol: 'AAPL', quantity: 1, price: 180, key: 'manual-ok-' + Date.now() });
    },
    callouts: [
      { sel: '[data-testid="btn-place"]', text: '送出下單（帶 X-Idempotency-Key）' },
      { sel: '[data-trace="panel:flow"]', text: 'PROCESS FLOW：demoTrace hops（風控→撮合→過帳）' },
      { sel: '[data-testid="panel-snapshot"]', text: '帳戶快照：available／成交拒絕數／ledgerBalanced' },
      { sel: '[data-testid="orders-table"]', text: '訂單列表出現 FILLED' }
    ],
    purpose: '委託價在基準價 ±10% 內且餘額足夠：責任鏈通過 → 模擬全成 → 雙式記帳。',
    ops: ['標的 AAPL、數量 1、價格 180（或選單帶入基準價）', '按「送出下單」', '看 PROCESS FLOW 與快照'],
    expect: (s) => `訂單 #${s.filled?.orderId ?? '?'} 狀態 FILLED；ledgerBalanced=true；available 減少名目金額。`,
    cases: ['ORDER-001'],
    api: 'POST /api/v1/orders（Header X-Idempotency-Key）→ 201 FILLED',
    traceKey: 'action:place'
  },
  {
    id: 'fat-finger',
    chapter: 'trade',
    title: '肥手指拒絕：偏離 > ±10%',
    shot: 'full',
    async run({ ui, state }) {
      state.reject = await ui.placeFatFinger();
    },
    callouts: [
      { sel: '[data-testid="btn-fat"]', text: '肥手指測試：價格改為基準價 ×1.25' },
      { sel: '[data-testid="toast"]', text: '畫面提示 REJECT／R_FAT_FINGER' }
    ],
    purpose: '事前風控零妥協：價格偏離過大直接 422，不進撮合與帳本。',
    ops: ['按「肥手指測試」', '確認出現風控拒絕訊息'],
    expect: (s) => `HTTP 422；ruleCode=${s.reject?.ruleCode ?? 'R_FAT_FINGER'}；可用額不因本筆成功扣減。`,
    cases: ['ORDER-002', 'RISK-002'],
    api: 'POST /api/v1/orders → 422 ProblemDetail.ruleCode=R_FAT_FINGER',
    traceKey: 'action:place'
  },
  {
    id: 'snapshot',
    chapter: 'observe',
    title: '帳戶快照：借貸平衡不變量',
    shot: 'element',
    el: '[data-testid="panel-snapshot"]',
    async run({ ui, state }) {
      state.snap = await ui.refreshSnapshot();
    },
    callouts: [
      { sel: '[data-testid="snap-available"]', text: 'Hold 可用額度（熱路徑）' },
      { sel: '[data-testid="snap-balanced"]', text: 'ledgerBalanced：Σ debit = Σ credit' },
      { sel: '[data-testid="btn-refresh"]', text: '重新整理快照與訂單' }
    ],
    purpose: '面試亮點：任何時刻帳本借貸合計相等；可用額由 Atomic Hold 維護。',
    ops: ['按「重新整理」', '確認 ledgerBalanced 為 true'],
    expect: (s) => `ledgerBalanced=${s.snap?.ledgerBalanced}；available=${s.snap?.available}。`,
    cases: ['SNAP-001', 'LEDGER-001'],
    api: 'GET /api/v1/accounts/{id}/snapshot',
    traceKey: 'panel:snapshot'
  },
  {
    id: 'concurrent',
    chapter: 'observe',
    title: '50×500 併發：20 成 30 拒、餘額 0',
    shot: 'full',
    async run({ ui, state }) {
      state.conc = await ui.runConcurrent();
    },
    callouts: [
      { sel: '[data-testid="btn-conc"]', text: '開新帳戶後 50 筆 FUND@500 併發' },
      { sel: '[data-testid="panel-snapshot"]', text: '期望 filled≈20、rejected≈30、available=0、balanced=true' }
    ],
    purpose: '高併發下 Atomic Hold 不超賣；與 CONC-001 整合測同一不變量。',
    ops: ['按「50×500 併發」', '等待提示顯示 FILLED／REJECTED 計數'],
    expect: (s) => `FILLED=${s.conc?.filled ?? '?'} REJECTED=${s.conc?.rejected ?? '?'}；available 應為 0。`,
    cases: ['CONC-001', 'HOLD-001'],
    api: 'POST /api/v1/demo/accounts → 50× POST /api/v1/orders',
    traceKey: 'action:concurrent'
  }
];
