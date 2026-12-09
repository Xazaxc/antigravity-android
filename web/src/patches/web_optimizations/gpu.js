/**
 * patches/web_optimizations/gpu.js - GPU-accelerate scroll/animation surfaces
 * and isolate layout for lists.
 */
function installGpu(doc) {
  try {
    if (!doc.querySelector('style[data-agy="gpu-acceleration"]')) {
      var gpu = doc.createElement('style');
      gpu.setAttribute('data-agy', 'gpu-acceleration');
      // Promote ONLY the real scroll containers. Never inline <code>/<pre>:
      // per-element layers explode on Mali and saturate RenderThread.
      gpu.textContent =
        'main, [data-testid="chat-container"], .scrollable, [role="tabpanel"], [role="dialog"], aside {' +
        ' transform: translateZ(0);' +
        ' backface-visibility: hidden;' +
        ' overscroll-behavior: contain;' +
        ' -webkit-overflow-scrolling: touch; }' +
        '[role="listitem"], .message-row, .artifact-viewer, [role="tabpanel"] {' +
        ' contain: layout style; }' +
        '@keyframes agyPopIn { 0% { opacity: 0; transform: translate3d(0, 6px, 0) scale(0.965); } 100% { opacity: 1; transform: translate3d(0, 0, 0) scale(1); } }' +
        '@keyframes agySheetIn { 0% { opacity: 0.72; transform: translate3d(0, 14px, 0); } 100% { opacity: 1; transform: translate3d(0, 0, 0); } }' +
        '[role="menu"], [role="listbox"], [data-radix-popper-content-wrapper] > div {' +
        ' animation: agyPopIn 200ms cubic-bezier(0.22, 1.22, 0.36, 1); transform-origin: top center; }' +
        '[role="dialog"]:not([aria-label="Settings"]) {' +
        ' animation: agyPopIn 220ms cubic-bezier(0.22, 1.2, 0.36, 1); }' +
        '[role="dialog"][aria-label="Settings"] {' +
        ' animation: agySheetIn 220ms cubic-bezier(0.22, 1.08, 0.36, 1); }' +
        'aside, [data-testid="left-sidebar"], [data-testid="aux-sidebar"] {' +
        ' transition-duration: 220ms !important; transition-timing-function: cubic-bezier(0.22, 1, 0.36, 1) !important; }' +
        '*{ -webkit-tap-highlight-color: transparent; }';
      (doc.head || doc.documentElement).appendChild(gpu);
    }
  } catch (e) {}
}
