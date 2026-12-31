package dev.treefone.hud

object WebEnhancer {
    /**
     * Injects a lightweight Liquid Glass polish layer & native sync bridge
     * on top of https://treefone-hud.treefone.workers.dev/ without altering
     * any core API, OAuth, or admin logic.
     */
    val INJECT_JS: String = """
        (function(){
          if (window.__tfNativeInit) {
            if (window.__tfSync) window.__tfSync();
            return;
          }
          window.__tfNativeInit = true;

          // Enhanced Liquid Glass mobile polish CSS
          var style = document.createElement('style');
          style.id = 'tf-native-polish';
          style.textContent = [
            'body { -webkit-font-smoothing: antialiased; text-rendering: optimizeLegibility; }',
            'body.tf-authed { padding-bottom: 100px; }',
            'body::before {',
            '  background:',
            '    radial-gradient(circle at 20% 18%, rgba(45,212,191,.58), transparent 34%),',
            '    radial-gradient(circle at 82% 32%, rgba(56,189,248,.42), transparent 32%),',
            '    radial-gradient(circle at 42% 84%, rgba(74,222,128,.45), transparent 36%);',
            '  animation: tfFloat 14s ease-in-out infinite alternate;',
            '}',
            '@keyframes tfFloat { from { transform: translate3d(-1%, -1%, 0) scale(1); } to { transform: translate3d(1.5%, 1.5%, 0) scale(1.04); } }',
            'header, #drop, main form.f, main section, main .card, .hero {',
            '  -webkit-backdrop-filter: blur(18px) saturate(155%);',
            '  backdrop-filter: blur(18px) saturate(155%);',
            '}',
            'header { border-radius: 22px; margin: 10px 12px 0; padding: 9px 11px; }',
            'main { max-width: 520px; padding: 18px 14px 26px; }',
            '.hero { border-radius: 28px; padding: 28px 20px; }',
            '.tiles { gap: 13px; margin: 16px 0; }',
            'button.tile { border-radius: 24px; padding: 17px; }',
            'main .card { border-radius: 22px; }',
            '.discord { border-radius: 20px; font-size: 15px; letter-spacing: .01em; }',
            '::-webkit-scrollbar { width: 4px; height: 4px; }',
            '::-webkit-scrollbar-thumb { background: rgba(15,118,110,.35); border-radius: 99px; }',
            '@media(prefers-reduced-motion:reduce){ body::before { animation: none !important; } }'
          ].join('\n');
          document.head.appendChild(style);

          // Reliable clipboard bridge fallback for 1-tap script copying
          if (window.TreeFoneBridge) {
            var origCopy = navigator.clipboard && navigator.clipboard.writeText
              ? navigator.clipboard.writeText.bind(navigator.clipboard)
              : null;
            try {
              if (!navigator.clipboard) {
                Object.defineProperty(navigator, 'clipboard', {
                  value: {
                    writeText: function(text) {
                      window.TreeFoneBridge.copyText(String(text || ''));
                      return Promise.resolve();
                    }
                  },
                  configurable: true
                });
              } else {
                navigator.clipboard.writeText = function(text) {
                  window.TreeFoneBridge.copyText(String(text || ''));
                  if (origCopy) return origCopy(text).catch(function(){});
                  return Promise.resolve();
                };
              }
            } catch (e) {}
          }

          function syncState() {
            try {
              var isDark = document.documentElement.dataset.t === 'dark';
              var loggedIn = (typeof me !== 'undefined' && !!me) || (document.getElementById('menu') && !document.getElementById('menu').hidden);
              var curView = (typeof view !== 'undefined' && view) ? String(view) : 'home';
              document.body.classList.toggle('tf-authed', !!loggedIn);
              if (window.TreeFoneBridge) {
                window.TreeFoneBridge.onStateChanged(isDark, !!loggedIn, curView);
              }
            } catch (e) {}
          }
          window.__tfSync = syncState;

          // Wrap global draw() so native pill nav and status bar stay in sync immediately
          if (typeof draw === 'function' && !window.__tfWrappedDraw) {
            window.__tfWrappedDraw = true;
            var prevDraw = draw;
            draw = function() {
              var res = prevDraw.apply(this, arguments);
              syncState();
              return res;
            };
          }

          // Observe theme attribute changes
          new MutationObserver(syncState).observe(document.documentElement, {
            attributes: true,
            attributeFilter: ['data-t']
          });

          // Initial sync + periodic safety sync after async /api/me finishes
          syncState();
          setTimeout(syncState, 400);
          setTimeout(syncState, 1200);
        })();
    """.trimIndent()
}
