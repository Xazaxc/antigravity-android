/*
 * liquid_glass.js - Adaptive theme sync + tactile touch shimmer & directional
 * drag/pull jelly spring physics for Antigravity Android's Liquid Glass layer.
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
   * Tactile Touch Shimmer (--lg-x / --lg-y) & Directional Jelly Pull Physics
   * ========================================================================= */
  var INTERACTIVE_SELECTOR =
    'button, a.agy-button, [role="button"], [role="menuitem"], [role="option"], [role="switch"], ' +
    '[role="tab"], .agy-select-trigger, [data-testid^="settings-nav-item-"]';

  var activeEl = null;
  var activeRect = null;
  var startX = 0;
  var startY = 0;
  var moveRaf = 0;
  var lastMoveEvt = null;

  function clamp(v, min, max) {
    return v < min ? min : (v > max ? max : v);
  }

  function findGlassTarget(node) {
    if (!node || !node.closest) return null;
    var el = node.closest(INTERACTIVE_SELECTOR);
    if (!el || el.disabled || el.getAttribute('aria-disabled') === 'true') return null;
    if (el.classList && el.classList.contains('agy-spotlight-tile')) return null;
    if (el.getAttribute('aria-label') && /color picker$/i.test(el.getAttribute('aria-label'))) {
      return null;
    }
    return el;
  }

  function updateGlowOrigin(el, evt, rect) {
    try {
      var r = rect || el.getBoundingClientRect();
      if (!r || !r.width || !r.height) return;
      var x = clamp(((evt.clientX - r.left) / r.width) * 100, 0, 100);
      var y = clamp(((evt.clientY - r.top) / r.height) * 100, 0, 100);
      el.style.setProperty('--lg-x', x.toFixed(1) + '%');
      el.style.setProperty('--lg-y', y.toFixed(1) + '%');
    } catch (_) {}
  }

  function tanhApprox(x) {
    if (x > 6) return 1;
    if (x < -6) return -1;
    var e2 = Math.exp(2 * x);
    return (e2 - 1) / (e2 + 1);
  }

  function updateDragPull(el, evt) {
    try {
      var dx = evt.clientX - startX;
      var dy = evt.clientY - startY;
      var tx = 14 * tanhApprox(dx / 42);
      var ty = 11 * tanhApprox(dy / 38);
      var ax = Math.abs(tx) / 14;
      var ay = Math.abs(ty) / 11;
      var sx = 1.0 + ax * 0.12 - ay * 0.06;
      var sy = 1.0 + ay * 0.11 - ax * 0.06;
      if (Math.abs(dx) <= 2 && Math.abs(dy) <= 2) {
        sx = 0.94;
        sy = 0.94;
      }
      el.style.setProperty('--lg-tx', tx.toFixed(2) + 'px');
      el.style.setProperty('--lg-ty', ty.toFixed(2) + 'px');
      el.style.setProperty('--lg-sx', sx.toFixed(3));
      el.style.setProperty('--lg-sy', sy.toFixed(3));
      if (Math.abs(dx) > 2 || Math.abs(dy) > 2) {
        el.setAttribute('data-lg-dragging', '1');
      }
    } catch (_) {}
  }

  function resetDragVars(el) {
    try {
      el.style.removeProperty('--lg-tx');
      el.style.removeProperty('--lg-ty');
      el.style.removeProperty('--lg-sx');
      el.style.removeProperty('--lg-sy');
    } catch (_) {}
  }

  function releaseActive() {
    if (moveRaf) {
      cancelAnimationFrame(moveRaf);
      moveRaf = 0;
    }
    lastMoveEvt = null;
    activeRect = null;
    if (!activeEl) return;
    var el = activeEl;
    activeEl = null;
    if (el.__lgSettleTimer) {
      clearTimeout(el.__lgSettleTimer);
      el.__lgSettleTimer = 0;
    }
    el.removeAttribute('data-lg-dragging');
    el.removeAttribute('data-lg-pressed');
    resetDragVars(el);
    el.setAttribute('data-lg-settling', '1');
    el.__lgSettleTimer = setTimeout(function () {
      try {
        el.__lgSettleTimer = 0;
        el.removeAttribute('data-lg-settling');
      } catch (_) {}
    }, 390);
  }

  function installTouchPhysics() {
    doc.addEventListener(
      'pointerdown',
      function (evt) {
        var el = findGlassTarget(evt.target);
        if (!el) return;
        releaseActive();
        activeEl = el;
        startX = evt.clientX || 0;
        startY = evt.clientY || 0;
        try {
          activeRect = el.getBoundingClientRect();
        } catch (_) {
          activeRect = null;
        }
        if (el.__lgSettleTimer) {
          clearTimeout(el.__lgSettleTimer);
          el.__lgSettleTimer = 0;
        }
        updateGlowOrigin(el, evt, activeRect);
        resetDragVars(el);
        el.removeAttribute('data-lg-settling');
        el.setAttribute('data-lg-pressed', '1');
      },
      { passive: true, capture: true }
    );

    doc.addEventListener(
      'pointermove',
      function (evt) {
        if (!activeEl) return;
        var dy = (evt.clientY || 0) - startY;
        var dx = (evt.clientX || 0) - startX;
        if (Math.abs(dy) > 56 || Math.abs(dx) > 72) {
          releaseActive();
          return;
        }
        lastMoveEvt = { clientX: evt.clientX || 0, clientY: evt.clientY || 0 };
        if (moveRaf) return;
        moveRaf = requestAnimationFrame(function () {
          moveRaf = 0;
          if (!activeEl || !lastMoveEvt) return;
          updateGlowOrigin(activeEl, lastMoveEvt, activeRect);
          updateDragPull(activeEl, lastMoveEvt);
        });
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
