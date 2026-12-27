package de.prfctbaum.parkkino;

/** JavaScript, das die App in die Webseiten einfügt. */
final class Scripts {
    private Scripts() {}

    /** Hält die Wiedergabe an und verhindert, dass die Seite sie von selbst wieder startet. */
    static final String PAUSE_MEDIA = """
        (function () {
          window.parkkinoHold = true;
          if (!window.parkkinoGuard) {
            window.parkkinoGuard = true;
            document.addEventListener('play', function (e) {
              if (window.parkkinoHold) e.target.pause();
            }, true);
          }
          document.querySelectorAll('video,audio').forEach(function (m) {
            if (!m.paused) { m.parkkinoResume = true; m.pause(); }
          });
        })()""";

    /** Setzt nur fort, was PAUSE_MEDIA angehalten hat, nicht vom Nutzer Pausiertes. */
    static final String RESUME_MEDIA = """
        (function () {
          window.parkkinoHold = false;
          document.querySelectorAll('video,audio').forEach(function (m) {
            if (m.parkkinoResume) { m.parkkinoResume = false; m.play().catch(function () {}); }
          });
        })()""";

    /**
     * Für Displays ohne geschützten Ausgang: Videos mit Hardware-Kopierschutz (Widevine L1) bleiben
     * dort schwarz. Deshalb meldet die App diese Stufe dort als nicht verfügbar. Der Dienst
     * entscheidet dann selbst, ob er die Software-Stufe (L3) mit kleinerer Auflösung zulässt.
     */
    static final String SOFTWARE_DRM = """
        (function () {
          var ask = navigator.requestMediaKeySystemAccess;
          if (!ask) return;
          function hardware(c) { return /^HW_/.test((c && c.robustness) || ''); }
          function usable(config) {
            var copy = Object.assign({}, config);
            for (var kind of ['videoCapabilities', 'audioCapabilities']) {
              var all = config[kind];
              if (!all || !all.length) continue;
              copy[kind] = all.filter(function (c) { return !hardware(c); });
              if (!copy[kind].length) return null;
            }
            return copy;
          }
          navigator.requestMediaKeySystemAccess = function (system, configs) {
            var list = Array.from(configs || []);
            var left = list.map(usable).filter(Boolean);
            if (list.length && !left.length) {
              return Promise.reject(new DOMException('Unsupported keySystem', 'NotSupportedError'));
            }
            return ask.call(navigator, system, left);
          };
          var caps = navigator.mediaCapabilities;
          if (!caps || !caps.decodingInfo) return;
          var info = caps.decodingInfo;
          caps.decodingInfo = function (query) {
            var keys = query && query.keySystemConfiguration;
            if (keys && (hardware(keys.video) || hardware(keys.audio))) {
              return Promise.resolve({
                supported: false, smooth: false, powerEfficient: false, keySystemAccess: null
              });
            }
            return info.call(caps, query);
          };
        })()""";
}
