/**
 * EOS 同埠 static — 教學／Demo 外部連結（精簡版 openExternal）
 * 【契約】EngineeringOS knowledge/frontend-demo-entry.md「教學／Demo 導航按鈕」· 機制 6
 * 【用法】data-demo-nav data-href data-probe data-start-hint；狀態列 #demo-nav-status
 * 【技巧】同步 open('about:blank') 再 await probe；同源看 res.ok。
 */
(function () {
  async function probeUrl(url) {
    if (!url) return true;
    try {
      const u = new URL(url, window.location.href);
      const same = u.origin === window.location.origin;
      const ctrl = new AbortController();
      const t = setTimeout(function () { ctrl.abort(); }, 2500);
      if (same) {
        const res = await fetch(u.href, { method: 'GET', signal: ctrl.signal, cache: 'no-store' });
        clearTimeout(t);
        return res.ok;
      }
      await fetch(u.href, { method: 'GET', mode: 'no-cors', signal: ctrl.signal, cache: 'no-store' });
      clearTimeout(t);
      return true;
    } catch (e) {
      return false;
    }
  }

  async function openExternal(href, probe, startHint) {
    if (!href) return '缺少連結網址';
    const win = window.open('about:blank', '_blank');
    if (!win) {
      return '瀏覽器擋下彈出視窗。請允許本站彈出，或手動開：' + href;
    }
    const check = probe || href;
    try {
      const ok = await probeUrl(check);
      if (!ok) {
        win.close();
        return '連不上 ' + check + '。請先：' + (startHint || '啟動對應服務') + '，再開一次。';
      }
      win.location.href = href;
      try { win.opener = null; } catch (e) { /* ignore */ }
      return null;
    } catch (e) {
      try { win.close(); } catch (e2) { /* ignore */ }
      return '開啟失敗：' + (e && e.message ? e.message : e) + '。可手動開：' + href;
    }
  }

  window.EosDemoNav = { probeUrl: probeUrl, openExternal: openExternal };

  function bind() {
    document.addEventListener('click', function (ev) {
      const btn = ev.target.closest('[data-demo-nav]');
      if (!btn) return;
      ev.preventDefault();
      const href = btn.getAttribute('data-href');
      const probe = btn.getAttribute('data-probe');
      const hint = btn.getAttribute('data-start-hint');
      const statusSel = btn.getAttribute('data-status') || '#demo-nav-status';
      openExternal(href, probe, hint).then(function (err) {
        const el = document.querySelector(statusSel);
        if (el) {
          el.textContent = err || ('已開啟 ' + (btn.textContent || href).trim());
          el.classList.toggle('text-warning', !!err);
          el.classList.toggle('text-success', !err);
          el.hidden = false;
        } else if (err) {
          window.alert(err);
        }
      });
    });
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', bind);
  } else {
    bind();
  }
})();
