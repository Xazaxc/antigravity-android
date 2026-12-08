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

  function scheduleScan() {
    if (scanTimer) return;
    scanTimer = setTimeout(function () {
      scanTimer = 0;
      tagSettingsSurfaces();
    }, 150);
  }

  function install() {
    updateViewportAttr();
    tagSettingsSurfaces();

    window.addEventListener('resize', updateViewportAttr, { passive: true });
    if (window.visualViewport) {
      window.visualViewport.addEventListener('resize', updateViewportAttr, { passive: true });
    }

    if (window.MutationObserver) {
      var observer = new MutationObserver(scheduleScan);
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
