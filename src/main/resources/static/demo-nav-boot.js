/**
 * 【職責】讀 /demo-nav.config.json，渲染 Demo 入口分組按鈕（EOS 機制 6）。
 * 【技巧】只渲染 kind=external；按鈕屬性交給 demo-nav.js 的 data-demo-nav。
 */
(function () {
  function chip(item) {
    if (!item || item.kind !== 'external' || !item.href) return '';
    const probe = item.probe == null ? item.href : item.probe;
    const hint = item.startHint || '.\\gradlew.bat bootRun';
    const label = item.label || item.href;
    return (
      '<button type="button" class="demo-chip"' +
      ' data-demo-nav' +
      ' data-href="' + esc(item.href) + '"' +
      ' data-probe="' + esc(probe) + '"' +
      ' data-start-hint="' + esc(hint) + '"' +
      ' data-status="#demo-nav-status">' +
      esc(label) +
      '</button>'
    );
  }

  function esc(s) {
    return String(s)
      .replace(/&/g, '&amp;')
      .replace(/"/g, '&quot;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;');
  }

  function render(cfg) {
    const mount = document.getElementById('demo-nav-groups');
    if (!mount || !cfg || !Array.isArray(cfg.groups)) return;
    const html = cfg.groups.map(function (g) {
      const chips = (g.items || []).map(chip).filter(Boolean).join('');
      if (!chips) return '';
      return (
        '<div class="mb-2">' +
        '<div class="muted mb-1">' + esc(g.title || '') + '</div>' +
        '<div>' + chips + '</div>' +
        '</div>'
      );
    }).join('');
    mount.innerHTML = html || '<p class="muted mb-0">無可用導航項（請檢查 demo-nav.config.json）</p>';
  }

  fetch('/demo-nav.config.json', { cache: 'no-store' })
    .then(function (r) {
      if (!r.ok) throw new Error('demo-nav.config HTTP ' + r.status);
      return r.json();
    })
    .then(render)
    .catch(function (e) {
      const mount = document.getElementById('demo-nav-groups');
      if (mount) {
        mount.innerHTML = '<p class="text-warning mb-0">載入 demo-nav.config 失敗：' + esc(e.message || e) + '</p>';
      }
    });
})();
