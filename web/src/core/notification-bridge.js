/**
 * Adapt the workbench's native & browser notification APIs to the Android host,
 * and keep document visibility/focus honest when Android backgrounds the app
 * while WebView timers remain active.
 */
(function () {
  var host = window.Android;
  if (!host || typeof host.postNotification !== 'function' ||
      typeof host.notificationsEnabled !== 'function') return;

  var appInForeground = true;
  try {
    if (typeof host.isAppInForeground === 'function') {
      appInForeground = !!host.isAppInForeground();
    }
  } catch (e) {}

  function isHostForeground() {
    try {
      if (typeof host.isAppInForeground === 'function') {
        appInForeground = !!host.isAppInForeground();
      }
    } catch (e) {}
    return appInForeground;
  }

  function localizeCompletionBody(body) {
    var s = String(body || '');
    if (!s) return s;
    var isId = false;
    try {
      var lang = window.__AG_RESOLVED_LANG__ ||
        (document.documentElement && document.documentElement.getAttribute('lang')) || '';
      isId = String(lang).toLowerCase().indexOf('id') === 0;
    } catch (e) {}
    if (!isId) return s;
    if (s === 'Agent finished') return 'Tugas selesai';
    if (s.indexOf('Agent finished: ') === 0) return 'Tugas selesai: ' + s.slice(16);
    return s;
  }

  // Sync real Android Activity foreground/focus state into document.hasFocus & visibilityState
  // so main.js's isConversationInView() knows immediately when the app is backgrounded or locked.
  try {
    var origHasFocus = typeof document.hasFocus === 'function' ? document.hasFocus.bind(document) : null;
    if (origHasFocus) {
      document.hasFocus = function () {
        if (!isHostForeground()) return false;
        return origHasFocus();
      };
    }
    var origVisDesc = Object.getOwnPropertyDescriptor(Document.prototype, 'visibilityState') ||
      Object.getOwnPropertyDescriptor(document, 'visibilityState');
    var origHiddenDesc = Object.getOwnPropertyDescriptor(Document.prototype, 'hidden') ||
      Object.getOwnPropertyDescriptor(document, 'hidden');
    if (origVisDesc && origVisDesc.configurable !== false) {
      Object.defineProperty(document, 'visibilityState', {
        configurable: true,
        get: function () {
          if (!isHostForeground()) return 'hidden';
          return origVisDesc.get ? origVisDesc.get.call(document) : 'visible';
        }
      });
    }
    if (origHiddenDesc && origHiddenDesc.configurable !== false) {
      Object.defineProperty(document, 'hidden', {
        configurable: true,
        get: function () {
          if (!isHostForeground()) return true;
          return origHiddenDesc.get ? origHiddenDesc.get.call(document) : false;
        }
      });
    }
  } catch (e) {}

  window.__agSyncAppForeground = function (fg) {
    var next = !!fg;
    if (next === appInForeground) return;
    appInForeground = next;
    try {
      document.dispatchEvent(new Event('visibilitychange'));
    } catch (e) {}
    try {
      window.dispatchEvent(new Event(next ? 'focus' : 'blur'));
    } catch (e) {}
  };

  // Click handler bridge for tapping an Android agent-completion notification.
  var clickListeners = [];
  var pendingClickCascadeId = null;
  window.__agOnNotificationClick = function (cascadeId) {
    if (!cascadeId) return;
    var cid = String(cascadeId);
    if (clickListeners.length === 0) {
      pendingClickCascadeId = cid;
      return;
    }
    clickListeners.slice().forEach(function (fn) {
      try { fn({ cascadeId: cid }); } catch (e) {}
    });
  };

  // Expose first-class window.nativeNotifications so main.js mounts its native
  // notification service (w3e) instead of web-only L3e (which drops alerts when
  // document.hasFocus() is true on another tab or stale in Android WebView).
  window.nativeNotifications = {
    send: function (opts) {
      opts = opts || {};
      var title = String(opts.title || 'Antigravity');
      var body = localizeCompletionBody(opts.body || '');
      var tag = String(opts.id || opts.tag || ('agy_task_' + Date.now()));
      var silent = !!opts.silent;
      var cascadeId = String((opts.payload && opts.payload.cascadeId) || opts.cascadeId || '');
      try {
        if (typeof host.postNotificationFull === 'function') {
          host.postNotificationFull(title, body, tag, silent, cascadeId);
        } else {
          host.postNotification(title, body, tag);
        }
      } catch (e) {}
      return Promise.resolve();
    },
    onClicked: function (cb) {
      if (typeof cb !== 'function') return;
      clickListeners.push(cb);
      if (pendingClickCascadeId) {
        var cid = pendingClickCascadeId;
        pendingClickCascadeId = null;
        try { cb({ cascadeId: cid }); } catch (e) {}
      }
    },
    openSystemPreferences: function () {
      try {
        if (typeof host.openAppSettings === 'function') {
          host.openAppSettings();
        }
      } catch (e) {}
      return Promise.resolve();
    }
  };

  var active = Object.create(null);
  var sequence = 0;
  function permission() {
    try { return host.notificationsEnabled() ? 'granted' : 'denied'; }
    catch (e) { return 'denied'; }
  }
  function AndroidNotification(title, options) {
    if (!(this instanceof AndroidNotification)) throw new TypeError('Use new Notification');
    if (permission() !== 'granted') throw new TypeError('Notifications are disabled');
    options = options || {};
    this.tag = String(options.tag || ('agy_web_' + Date.now() + '_' + (++sequence)));
    this.title = String(title);
    this.body = localizeCompletionBody(options.body || '');
    this.onclose = null;
    this.onclick = null;
    this._listeners = [];
    var previous = active[this.tag];
    var posted = (typeof host.postNotificationFull === 'function')
      ? host.postNotificationFull(this.title, this.body, this.tag, !!options.silent, '')
      : host.postNotification(this.title, this.body, this.tag);
    if (!posted) throw new TypeError('Notification failed');
    active[this.tag] = this;
    if (previous) previous._closed();
  }
  Object.defineProperty(AndroidNotification, 'permission', { get: permission });
  AndroidNotification.requestPermission = function (callback) {
    var result = permission();
    if (typeof callback === 'function') callback(result);
    return Promise.resolve(result);
  };
  AndroidNotification.prototype.addEventListener = function (type, fn) {
    if (type === 'close' && typeof fn === 'function') this._listeners.push(fn);
  };
  AndroidNotification.prototype.removeEventListener = function (type, fn) {
    if (type === 'close') this._listeners = this._listeners.filter(function (item) { return item !== fn; });
  };
  AndroidNotification.prototype._closed = function () {
    if (this._isClosed) return;
    this._isClosed = true;
    var event = { type: 'close', target: this };
    this._listeners.slice().forEach(function (fn) { fn.call(this, event); }, this);
    if (typeof this.onclose === 'function') this.onclose(event);
  };
  AndroidNotification.prototype.close = function () {
    if (active[this.tag] === this) {
      delete active[this.tag];
      host.cancelNotification(this.tag);
    }
    this._closed();
  };
  window.Notification = AndroidNotification;
}());
