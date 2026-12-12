/**
 * core/polyfills-process.js - window.process polyfill.
 *
 * main.js assumes an Electron-ish `process`. Provide a POSIX-shaped stub
 * without clobbering a real one.
 */
try {
  if (!window.process || typeof window.process !== 'object') window.process = {};
  var p = window.process;
  if (!p.platform) p.platform = 'linux';
  if (!p.arch) p.arch = 'arm64';
  if (!p.type) p.type = 'renderer';
  p.browser = p.browser !== undefined ? p.browser : true;
  if (!p.env || typeof p.env !== 'object') p.env = {};
  if (!p.versions || typeof p.versions !== 'object') p.versions = {};
  if (typeof p.cwd !== 'function') p.cwd = function () { return CONFIG.workspaceRoot || '/'; };
  if (typeof p.nextTick !== 'function') {
    p.nextTick = function (cb) {
      var args = Array.prototype.slice.call(arguments, 1);
      if (typeof queueMicrotask === 'function') queueMicrotask(function () { cb.apply(null, args); });
      else Promise.resolve().then(function () { cb.apply(null, args); });
    };
  }
} catch (e) { warn('process polyfill', e); }

// Bridge Web Notification API to native Android NotificationBridge
try {
  if (typeof window.Notification === 'undefined' || window.Notification.permission !== 'granted') {
    var AgyNotification = function (title, options) {
      var opts = options || {};
      this.title = String(title || '');
      this.body = String(opts.body || '');
      this.tag = String(opts.tag || '');
      this.close = function () {};
      try {
        if (window.Android && typeof window.Android.postNotification === 'function') {
          window.Android.postNotification(this.title, this.body, this.tag);
        }
      } catch (_e) {}
    };
    AgyNotification.permission = 'granted';
    AgyNotification.requestPermission = function (cb) {
      if (typeof cb === 'function') try { cb('granted'); } catch (_e) {}
      return Promise.resolve('granted');
    };
    window.Notification = AgyNotification;
  }
} catch (e) { warn('notification polyfill', e); }
