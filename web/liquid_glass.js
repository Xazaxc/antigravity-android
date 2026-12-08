/*
 * liquid_glass.js - Adaptive theme sync + tactile touch shimmer & jelly spring physics
 * for Antigravity Android's Liquid Glass UI layer.
 */
(function () {
  'use strict';

  if (window.__agLiquidGlass && window.__agLiquidGlass.__installed) {
    return;
  }

  var doc = window.document;
  if (!doc) return;

  function detectTheme() {
    try {
      var html = doc.documentElement;
      var body = doc.body;
      if (body && body.classList) {
        if (body.classList.contains('theme-light')) return 'light';
        if (body.classList.contains('theme-dark')) return 'dark';
      }
      if (html && html.classList) {
        if (html.classList.contains('light')) return 'light';
        if (html.classList.contains('dark')) return 'dark';
      }
      if (window.__agThemeSync && typeof window.__agThemeSync.getTheme === 'function') {
        var t = window.__agThemeSync.getTheme();
        if (t === 'light' || t === 'dark') return t;
      }
      if (window.matchMedia && window.matchMedia('(prefers-color-scheme: light)').matches) {
        return 'light';
      }
    } catch (_) {}
    return 'dark';
  }

  function syncThemeAttr() {
    try {
      var t = detectTheme();
      if (doc.documentElement && doc.documentElement.getAttribute('data-lg-theme') !== t) {
        doc.documentElement.setAttribute('data-lg-theme', t);
      }
    } catch (_) {}
  }

  /* =========================================================================
   * Tactile Touch Shimmer (--lg-x / --lg-y) & Jelly Spring Response
   * ========================================================================= */
  var INTERACTIVE_SELECTOR =
    'button, [role="button"], [role="menuitem"], [role="option"], [role="switch"], ' +
    '.agy-select-trigger, [data-testid^="settings-nav-item-"]';

  var activeEl = null;

  function findGlassTarget(node) {
    if (!node || !node.closest) return null;
    var el = node.closest(INTERACTIVE_SELECTOR);
    if (!el || el.disabled || el.getAttribute('aria-disabled') === 'true') return null;
    if (el.getAttribute('aria-label') && /color picker$/i.test(el.getAttribute('aria-label'))) {
      return null;
    }
    return el;
  }

  function updateGlowOrigin(el, evt) {
    try {
      var rect = el.getBoundingClientRect();
      if (!rect.width || !rect.height) return;
      var x = Math.max(0, Math.min(100, ((evt.clientX - rect.left) / rect.width) * 100));
      var y = Math.max(0, Math.min(100, ((evt.clientY - rect.top) / rect.height) * 100));
      el.style.setProperty('--lg-x', x.toFixed(1) + '%');
      el.style.setProperty('--lg-y', y.toFixed(1) + '%');
    } catch (_) {}
  }

  function releaseActive() {
    if (!activeEl) return;
    var el = activeEl;
    activeEl = null;
    if (el.__lgSettleTimer) {
      clearTimeout(el.__lgSettleTimer);
      el.__lgSettleTimer = 0;
    }
    el.removeAttribute('data-lg-pressed');
    el.setAttribute('data-lg-settling', '1');
    el.__lgSettleTimer = setTimeout(function () {
      try {
        el.__lgSettleTimer = 0;
        el.removeAttribute('data-lg-settling');
      } catch (_) {}
    }, 420);
  }

  function installTouchPhysics() {
    doc.addEventListener(
      'pointerdown',
      function (evt) {
        var el = findGlassTarget(evt.target);
        if (!el) return;
        releaseActive();
        activeEl = el;
        if (el.__lgSettleTimer) {
          clearTimeout(el.__lgSettleTimer);
          el.__lgSettleTimer = 0;
        }
        updateGlowOrigin(el, evt);
        el.removeAttribute('data-lg-settling');
        el.setAttribute('data-lg-pressed', '1');
      },
      { passive: true, capture: true }
    );

    doc.addEventListener(
      'pointermove',
      function (evt) {
        if (!activeEl) return;
        updateGlowOrigin(activeEl, evt);
      },
      { passive: true, capture: true }
    );

    doc.addEventListener('pointerup', releaseActive, { passive: true, capture: true });
    doc.addEventListener('pointercancel', releaseActive, { passive: true, capture: true });
    window.addEventListener('blur', releaseActive, { passive: true });
  }

  function install() {
    syncThemeAttr();
    installTouchPhysics();

    window.addEventListener('__ag_theme_change', syncThemeAttr, { passive: true });
    if (window.matchMedia) {
      try {
        var mql = window.matchMedia('(prefers-color-scheme: light)');
        if (mql.addEventListener) {
          mql.addEventListener('change', syncThemeAttr);
        }
      } catch (_) {}
    }

    if (window.MutationObserver) {
      var obs = new MutationObserver(syncThemeAttr);
      obs.observe(doc.documentElement, { attributes: true, attributeFilter: ['class'] });
      if (doc.body) {
        obs.observe(doc.body, { attributes: true, attributeFilter: ['class', 'data-agy-theme'] });
      }
    }
  }

  window.__agLiquidGlass = {
    __installed: true,
    syncTheme: syncThemeAttr
  };

  syncThemeAttr();

  if (doc.readyState === 'loading') {
    doc.addEventListener('DOMContentLoaded', install);
  } else {
    install();
  }
})();
