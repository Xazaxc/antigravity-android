(function () {
  'use strict';

  if (window.__agMobileUiPolish && window.__agMobileUiPolish.__installed) {
    return;
  }

  var doc = window.document;
  if (!doc) return;

  var SETTINGS_MARKERS =
    '[data-testid="settings-sidebar"],' +
    '[data-testid^="settings-nav-item-"],' +
    '[data-testid="telemetry-setting-row"],' +
    '[data-testid="orchestrator-model"],' +
    '[data-testid="orchestrator-executor-model"],' +
    '[data-testid="orchestrator-mode"],' +
    '[data-testid="settings-app-version-card"],' +
    '[data-settings-search="true"]';

  var scanTimer = 0;

  function updateViewportAttr() {
    try {
      var w =
        (window.visualViewport && window.visualViewport.width) ||
        window.innerWidth ||
        doc.documentElement.clientWidth ||
        390;
      var tier = 'lg';
      if (w <= 360) tier = 'xs';
      else if (w <= 540) tier = 'sm';
      else if (w <= 768) tier = 'md';

      if (doc.documentElement.getAttribute('data-agy-vp') !== tier) {
        doc.documentElement.setAttribute('data-agy-vp', tier);
      }
    } catch (_) {}
  }

  function tagSettingsSurfaces() {
    try {
      var markers = doc.querySelectorAll(SETTINGS_MARKERS);
      for (var i = 0; i < markers.length; i++) {
        var el = markers[i];
        var surface =
          el.closest('[aria-label="Settings"]') ||
          el.closest('[role="dialog"]') ||
          el.closest('[data-base-ui-portal]') ||
          el.closest('.settings-modal-backdrop') ||
          el.parentElement;

        if (surface && surface !== doc.body && surface !== doc.documentElement) {
          if (surface.getAttribute('data-agy-settings-surface') !== '1') {
            surface.setAttribute('data-agy-settings-surface', '1');
          }
        }
      }
    } catch (_) {}
  }

  
  function mountAdbPairingCard() {
    try {
      if (!window.Android || typeof window.Android.startAdbPairing !== "function") return;
      var anchor = doc.getElementById("agy-settings-power-section") || doc.getElementById("agy-settings-toolbar-section");
      if (!anchor || doc.getElementById("agy-settings-adb-section")) return;

      var wrap = doc.createElement("div");
      wrap.id = "agy-settings-adb-section";
      wrap.className = "mt-4 space-y-2";
      wrap.innerHTML =
        "<h3 class=\"m-0 font-medium\">ADB Wireless</h3>" +
        "<div class=\"rounded-xl border border-border bg-card p-3 space-y-2\">" +
          "<div class=\"text-sm font-medium text-foreground\">Pairing Wireless Debugging</div>" +
          "<div id=\"agy-adb-status-text\" class=\"text-sm text-muted-foreground\">Memuat status...</div>" +
          "<div class=\"flex flex-wrap gap-2 pt-1\">" +
            "<button type=\"button\" id=\"agy-adb-pair-btn\" class=\"px-3 py-1.5 rounded-lg bg-primary text-primary-foreground text-sm font-medium border-none cursor-pointer\">Start ADB Pairing</button>" +
            "<button type=\"button\" id=\"agy-adb-stop-btn\" class=\"px-3 py-1.5 rounded-lg bg-secondary text-secondary-foreground text-sm font-medium border border-border cursor-pointer\" style=\"display:none\">Stop</button>" +
          "</div>" +
        "</div>";
      anchor.parentNode.insertBefore(wrap, anchor.nextSibling);

      function refreshStatus() {
        try {
          var raw = window.Android.getAdbPairingStatusJson ? window.Android.getAdbPairingStatusJson() : "{}";
          var st = JSON.parse(raw || "{}");
          var el = doc.getElementById("agy-adb-status-text");
          var pairBtn = doc.getElementById("agy-adb-pair-btn");
          var stopBtn = doc.getElementById("agy-adb-stop-btn");
          var isConn = !!(st.connectedDevice && st.connectedDevice.length > 0);
          if (el) {
            el.textContent = isConn
              ? ("Terhubung: " + st.connectedDevice)
              : (st.lastMessage || "Siap untuk pairing Wireless Debugging.");
          }
          if (pairBtn) pairBtn.style.display = isConn ? "none" : "inline-flex";
          if (stopBtn) stopBtn.style.display = (isConn || st.discovering) ? "inline-flex" : "none";
        } catch (_) {}
      }

      doc.getElementById("agy-adb-pair-btn").addEventListener("click", function () {
        window.Android.startAdbPairing();
        setTimeout(refreshStatus, 400);
      });
      doc.getElementById("agy-adb-stop-btn").addEventListener("click", function () {
        if (window.Android.stopAdbPairing) window.Android.stopAdbPairing();
        setTimeout(refreshStatus, 300);
      });
      refreshStatus();
      if (window.Android.connectAdbKnown) {
        try {
          var initSt = JSON.parse((window.Android.getAdbPairingStatusJson ? window.Android.getAdbPairingStatusJson() : "{}") || "{}");
          if (!initSt.connectedDevice) {
            window.Android.connectAdbKnown();
          }
        } catch (_) {}
      }
      if (!window.__agAdbPollTimer) {
        window.__agAdbPollTimer = setInterval(function () {
          var sec = doc.getElementById("agy-settings-adb-section");
          if (!sec) {
            clearInterval(window.__agAdbPollTimer);
            window.__agAdbPollTimer = 0;
            return;
          }
          if (!doc.hidden && sec.offsetParent !== null) refreshStatus();
        }, 2000);
      }
    } catch (_) {}
  }

  function scheduleScan() {
    if (scanTimer || doc.hidden) return;
    scanTimer = setTimeout(function () {
      scanTimer = 0;
      if (!doc.querySelector('[role="dialog"], [data-base-ui-portal], [data-testid="settings-sidebar"], #agy-settings-power-section, #agy-settings-toolbar-section')) {
        return;
      }
      tagSettingsSurfaces();
      mountAdbPairingCard();
      injectAndroidShortcutsBanner();
    }, 220);
  }

  function injectAndroidShortcutsBanner() {
    try {
      var headings = doc.querySelectorAll('[data-agy-settings-surface="1"] h1, [data-agy-settings-surface="1"] h2, [role="dialog"][aria-label="Settings"] h1, [role="dialog"][aria-label="Settings"] h2');
      for (var i = 0; i < headings.length; i++) {
        var h = headings[i];
        var txt = (h.textContent || '').trim();
        if (txt !== 'Shortcuts' && txt !== 'Pintasan') continue;
        var container = h.closest('[data-agy-settings-surface="1"], [role="dialog"][aria-label="Settings"]');
        if (!container || container.querySelector('[data-agy-android-shortcuts-note="1"]')) continue;
        var searchInput = container.querySelector('input[type="text"], input[type="search"]');
        var anchor = searchInput && searchInput.parentElement ? searchInput.parentElement.parentElement : null;
        if (!anchor || !anchor.parentElement) continue;
        var isId = (txt === 'Pintasan') || ((doc.documentElement.getAttribute('lang') || '').indexOf('id') === 0);
        var banner = doc.createElement('div');
        banner.setAttribute('data-agy-android-shortcuts-note', '1');
        banner.style.cssText =
          'border-radius:14px;padding:10px 12px;font-size:12.5px;line-height:1.45;' +
          'background:rgba(59,130,246,0.10);border:1px solid rgba(59,130,246,0.28);color:var(--foreground);';
        banner.textContent = isId
          ? 'Mode Android: Gunakan sentuhan langsung pada bilah atas, menu titik tiga, & tombol suara. Pintasan Ctrl/Alt di bawah berlaku saat memakai keyboard fisik/Bluetooth.'
          : 'Android Mode: Use touch controls on the top bar, overflow menus, & voice pill. Ctrl/Alt shortcuts below apply when using a physical/Bluetooth keyboard.';
        anchor.parentElement.insertBefore(banner, anchor);
      }
    } catch (_) {}
  }

  function installScrollToBottomFix() {
    var rafId = 0;
    var activeViewport = null;

    function cancelAnim() {
      if (rafId) {
        cancelAnimationFrame(rafId);
        rafId = 0;
      }
      activeViewport = null;
    }

    function animateToBottom(vp, startTop) {
      cancelAnim();
      activeViewport = vp;
      var startTime = 0;
      var duration = 250;
      var maxDuration = 580;

      function step(now) {
        if (activeViewport !== vp) return;
        if (!startTime) {
          startTime = now;
          try {
            var curTarget = Math.max(0, vp.scrollHeight - vp.clientHeight);
            if (curTarget - startTop > 20) {
              vp.scrollTop = startTop;
            }
          } catch (_) {}
        }
        var elapsed = now - startTime;
        var target = Math.max(0, vp.scrollHeight - vp.clientHeight);
        var dist = target - vp.scrollTop;

        if (elapsed >= duration && dist <= 2) {
          vp.scrollTop = target;
          cancelAnim();
          return;
        }
        if (elapsed >= maxDuration) {
          vp.scrollTop = target;
          cancelAnim();
          return;
        }

        var t = Math.min(1, elapsed / duration);
        var ease = 1 - Math.pow(1 - t, 3);
        var nextTop = t < 1 ? startTop + (target - startTop) * ease : vp.scrollTop + dist * 0.42;
        try {
          vp.scrollTop = nextTop;
        } catch (_) {
          cancelAnim();
          return;
        }
        rafId = requestAnimationFrame(step);
      }

      rafId = requestAnimationFrame(step);
    }

    doc.addEventListener(
      'touchstart',
      function (evt) {
        if (activeViewport && evt.target && activeViewport.contains(evt.target)) {
          cancelAnim();
        }
      },
      { passive: true, capture: true }
    );

    doc.addEventListener(
      'wheel',
      function (evt) {
        if (activeViewport && evt.target && activeViewport.contains(evt.target)) {
          cancelAnim();
        }
      },
      { passive: true, capture: true }
    );

    doc.addEventListener(
      'click',
      function (evt) {
        var target = evt.target;
        if (!target || !target.closest) return;
        var btn = target.closest('.agy-scroll-bottom');
        if (!btn) {
          var host = target.closest('[data-autoscroll-overlay-host="true"]');
          if (!host) return;
          var maybeBtn = target.closest('button');
          if (!maybeBtn || maybeBtn.parentElement !== host) return;
          btn = maybeBtn;
        }
        var hostEl = btn.closest('[data-autoscroll-overlay-host="true"]');
        if (!hostEl) return;
        var vp = hostEl.querySelector('[data-testid="autoscroll-viewport"]');
        if (!vp) return;
        animateToBottom(vp, vp.scrollTop);
      },
      true
    );
  }

  function install() {
    updateViewportAttr();
    tagSettingsSurfaces();
    injectAndroidShortcutsBanner();
    installScrollToBottomFix();

    window.addEventListener('resize', updateViewportAttr, { passive: true });
    if (window.visualViewport) {
      window.visualViewport.addEventListener('resize', updateViewportAttr, { passive: true });
    }

    if (window.MutationObserver) {
      var observer = new MutationObserver(function (mutations) {
        for (var i = 0; i < mutations.length; i++) {
          if (mutations[i].addedNodes && mutations[i].addedNodes.length > 0) {
            scheduleScan();
            return;
          }
        }
      });
      observer.observe(doc.documentElement, { childList: true, subtree: true });
    }
  }

  window.__agMobileUiPolish = {
    __installed: true,
    refresh: function () {
      updateViewportAttr();
      tagSettingsSurfaces();
    }
  };

  if (doc.readyState === 'loading') {
    doc.addEventListener('DOMContentLoaded', install);
  } else {
    install();
  }
})();
