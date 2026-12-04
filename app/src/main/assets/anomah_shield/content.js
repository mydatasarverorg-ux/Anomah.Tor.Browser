(function () {
  let shieldEnabled = true;
  let aggressiveAdBlock = true;
  let aggressiveSet = new Set();

  // Neutralize navigator.sendBeacon telemetry beacons and battery fingerprinting API
  try {
    Object.defineProperty(Navigator.prototype, "sendBeacon", {
      value: function () {
        return false;
      },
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

  function matchesDomain(hostname) {
    if (!hostname || aggressiveSet.size === 0) return false;
    let current = hostname.toLowerCase();
    while (current.length > 0) {
      if (aggressiveSet.has(current)) return true;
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
        if (shieldEnabled && aggressiveAdBlock && typeof url === "string" && url.length > 0) {
          try {
            const parsed = new URL(url, window.location.href);
            const looksLikePopAd =
              matchesDomain(parsed.hostname) ||
              /popunder|adclick|doubleclick|googlesyndication/i.test(url);
            if (looksLikePopAd) {
              try {
                browser.runtime.sendMessage({
                  type: "popup_blocked",
                  host: parsed.hostname || "pop-up",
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
    if (!shieldEnabled || !aggressiveAdBlock) return;
    const host = (window.location && window.location.hostname) || "";
    if (!host.endsWith("youtube.com")) return;

    const trySkip = () => {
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

    const observer = new MutationObserver(() => trySkip());
    const root = document.documentElement;
    if (root) {
      observer.observe(root, { childList: true, subtree: true });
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
          if (Array.isArray(cfg.aggressiveDomains)) {
            aggressiveSet = new Set(cfg.aggressiveDomains);
          }
          if (shieldEnabled && aggressiveAdBlock && cfg.cosmeticCss) {
            if (document.documentElement || document.head) {
              injectCosmeticCss(cfg.cosmeticCss);
            } else {
              document.addEventListener(
                "DOMContentLoaded",
                () => injectCosmeticCss(cfg.cosmeticCss),
                { once: true }
              );
            }
            skipYouTubeInlineAds();
          }
        })
        .catch(() => {});
    }
  } catch (_) {}
})();
