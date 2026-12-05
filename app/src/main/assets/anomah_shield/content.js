(function () {
  let shieldEnabled = true;
  let aggressiveAdBlock = false;
  let siteWhitelisted = false;
  let coreAdSet = new Set();
  let aggressiveSet = new Set();

  function normalizeHost(hostname) {
    if (!hostname) return "";
    return hostname.toLowerCase().trim().replace(/^www\./, "");
  }

  function matchesSet(hostname, domainSet) {
    if (!hostname || domainSet.size === 0) return false;
    let current = normalizeHost(hostname);
    while (current.length > 0) {
      if (domainSet.has(current)) return true;
      const dot = current.indexOf(".");
      if (dot === -1) break;
      current = current.slice(dot + 1);
    }
    return false;
  }

  function injectCosmeticCss(cssText) {
    if (!cssText || document.getElementById("anomah-shield-cosmetic")) return;
    const style = document.createElement("style");
    style.id = "anomah-shield-cosmetic";
    style.type = "text/css";
    style.textContent = cssText;
    const target = document.head || document.documentElement;
    if (target) {
      target.appendChild(style);
    }
  }

  function installPopupGuard() {
    const originalOpen = window.open;
    if (typeof originalOpen !== "function") return;
    try {
      window.open = function (url, target, features) {
        if (shieldEnabled && !siteWhitelisted && typeof url === "string" && url.length > 0) {
          try {
            const parsed = new URL(url, window.location.href);
            const looksLikePopAd =
              matchesSet(parsed.hostname, coreAdSet) ||
              (aggressiveAdBlock && matchesSet(parsed.hostname, aggressiveSet)) ||
              /popunder|adclick|doubleclick|googlesyndication|adsterra|propellerads/i.test(url);
            if (looksLikePopAd) {
              try {
                browser.runtime.sendMessage({
                  type: "popup_blocked",
                  host: parsed.hostname || "pop-up",
                  pageHost: (window.location && window.location.hostname) || "",
                  url: parsed.href
                });
              } catch (_) {}
              return null;
            }
          } catch (_) {}
        }
        return originalOpen.apply(window, arguments);
      };
    } catch (_) {}
  }

  function skipYouTubeInlineAds() {
    if (!shieldEnabled || siteWhitelisted || window !== window.top) return;
    const host = (window.location && window.location.hostname) || "";
    if (!host.endsWith("youtube.com")) return;

    const trySkip = () => {
      if (siteWhitelisted) return;
      try {
        const skipBtn = document.querySelector(
          ".ytp-skip-ad-button, .ytp-ad-skip-button, .ytp-ad-skip-button-modern"
        );
        if (skipBtn) {
          skipBtn.click();
        }
        const adShowing = document.querySelector(".ad-showing video");
        if (adShowing && isFinite(adShowing.duration) && adShowing.duration > 0) {
          adShowing.muted = true;
          adShowing.currentTime = adShowing.duration;
        }
      } catch (_) {}
    };

    if (document.readyState === "loading") {
      document.addEventListener("DOMContentLoaded", trySkip, { once: true });
    } else {
      trySkip();
    }

    // Throttle DOM checks so YouTube scrolling and video playback remain fluid on mobile
    let scheduled = false;
    const observer = new MutationObserver(() => {
      if (scheduled) return;
      scheduled = true;
      setTimeout(() => {
        scheduled = false;
        trySkip();
      }, 350);
    });
    const root = document.documentElement;
    if (root) {
      observer.observe(root, { childList: true, subtree: true });
    }
  }

  function parseRgbLuminance(colorStr) {
    if (!colorStr) return null;
    const match = colorStr.match(/rgba?\((\d+),\s*(\d+),\s*(\d+)(?:,\s*([\d.]+))?\)/i);
    if (!match) return null;
    const a = match[4] !== undefined ? parseFloat(match[4]) : 1;
    if (a === 0) return null;
    const r = parseInt(match[1], 10) / 255;
    const g = parseInt(match[2], 10) / 255;
    const b = parseInt(match[3], 10) / 255;
    return 0.2126 * r + 0.7152 * g + 0.0722 * b;
  }

  function applyForceDarkIfLight() {
    if (window !== window.top) return;
    if (document.getElementById("anomah-force-dark-style")) return;

    const checkAndInject = () => {
      if (document.getElementById("anomah-force-dark-style")) return;
      try {
        const bodyStyle = document.body ? window.getComputedStyle(document.body).backgroundColor : "";
        const htmlStyle = document.documentElement ? window.getComputedStyle(document.documentElement).backgroundColor : "";
        const lum = parseRgbLuminance(bodyStyle) ?? parseRgbLuminance(htmlStyle);
        if (lum !== null && lum < 0.42) {
          return;
        }
      } catch (_) {}

      const style = document.createElement("style");
      style.id = "anomah-force-dark-style";
      style.type = "text/css";
      style.textContent = `
        html {
          filter: invert(0.91) hue-rotate(180deg) !important;
          background: #121216 !important;
        }
        img, video, picture, canvas, iframe, [style*="background-image"] {
          filter: invert(1) hue-rotate(180deg) !important;
        }
      `;
      const target = document.head || document.documentElement;
      if (target) {
        target.appendChild(style);
      }
    };

    if (document.readyState === "loading") {
      document.addEventListener("DOMContentLoaded", checkAndInject, { once: true });
    } else {
      checkAndInject();
    }
  }

  installPopupGuard();

  try {
    if (browser && browser.runtime && browser.runtime.sendMessage) {
      browser.runtime
        .sendMessage({ type: "get_shield_config" })
        .then((cfg) => {
          if (!cfg) return;
          shieldEnabled = Boolean(cfg.shieldEnabled);
          aggressiveAdBlock = Boolean(cfg.aggressiveAdBlock);
          const forceDarkWebsites = Boolean(cfg.forceDarkWebsites);
          if (forceDarkWebsites) {
            applyForceDarkIfLight();
          }

          const disabledSet = Array.isArray(cfg.disabledHosts)
            ? new Set(cfg.disabledHosts.map(normalizeHost).filter(Boolean))
            : new Set();
          const currentHost = (window.location && window.location.hostname) || "";
          siteWhitelisted = matchesSet(currentHost, disabledSet);

          if (siteWhitelisted || !shieldEnabled) {
            return;
          }

          if (Array.isArray(cfg.coreAdDomains)) {
            coreAdSet = new Set(cfg.coreAdDomains);
          }
          if (Array.isArray(cfg.aggressiveDomains)) {
            aggressiveSet = new Set(cfg.aggressiveDomains);
          }

          // Always hide ad containers & skip inline YouTube ads when Shield is active (zero ad annoyance)
          if (cfg.cosmeticCss) {
            if (document.documentElement || document.head) {
              injectCosmeticCss(cfg.cosmeticCss);
            } else {
              document.addEventListener(
                "DOMContentLoaded",
                () => injectCosmeticCss(cfg.cosmeticCss),
                { once: true }
              );
            }
          }
          skipYouTubeInlineAds();

          // Extra strict telemetry/battery API neutralization only when Aggressive mode is enabled
          if (aggressiveAdBlock) {
            try {
              Object.defineProperty(Navigator.prototype, "sendBeacon", {
                value: function () { return false; },
                configurable: false,
                writable: false
              });
            } catch (_) {}
            try {
              if ("getBattery" in Navigator.prototype) {
                Object.defineProperty(Navigator.prototype, "getBattery", {
                  value: function () {
                    return Promise.reject(new DOMException("Disabled by Anomah Shield", "NotAllowedError"));
                  }
                });
              }
            } catch (_) {}
          }
        })
        .catch(() => {});
    }
  } catch (_) {}
})();
