(function () {
  let shieldEnabled = true;
  let aggressiveAdBlock = true;

  const filters = (typeof globalThis !== "undefined" && globalThis.AnomahShieldFilters) || {};
  const coreSet = filters.CORE_TRACKER_SET || new Set();
  const aggressiveSet = filters.AGGRESSIVE_AD_SET || new Set();
  const aggressivePatterns = filters.AGGRESSIVE_URL_PATTERNS || [];
  const cosmeticCss = filters.COSMETIC_CSS || "";

  function matchesDomainSet(hostname, domainSet) {
    if (!hostname || domainSet.size === 0) return false;
    let current = hostname.toLowerCase();
    while (current.length > 0) {
      if (domainSet.has(current)) {
        return true;
      }
      const dotIndex = current.indexOf(".");
      if (dotIndex === -1) break;
      current = current.slice(dotIndex + 1);
    }
    return false;
  }

  function matchesAggressivePattern(url, resourceType) {
    if (!aggressiveAdBlock || !url) return false;
    // Never break primary HTML document navigation via generic path heuristics
    const isSubresource = resourceType && resourceType !== "main_frame";
    for (let i = 0; i < aggressivePatterns.length; i++) {
      const pattern = aggressivePatterns[i];
      if (i === aggressivePatterns.length - 1) {
        // Query-param tracking pattern only logs/blocks known tracking beacons, skip main_frame HTML so links stay clickable
        if (!isSubresource) continue;
      }
      if (pattern.test(url)) {
        return isSubresource || i === 0;
      }
    }
    return false;
  }

  function notifyHostBlocked(type, host, url) {
    if (!port) return;
    try {
      port.postMessage({
        type: type || "tracker_blocked",
        host: host || "tracker",
        url: url || ""
      });
    } catch (_) {}
  }

  let port = null;
  try {
    port = browser.runtime.connectNative("anomahShield");
    port.onMessage.addListener((msg) => {
      if (!msg) return;
      if (typeof msg.shieldEnabled === "boolean") {
        shieldEnabled = msg.shieldEnabled;
      }
      if (typeof msg.aggressiveAdBlock === "boolean") {
        aggressiveAdBlock = msg.aggressiveAdBlock;
      }
    });
  } catch (e) {
    // Native messaging bridge optional until attached
  }

  // Provide current Shield config & cosmetic CSS to document_start content scripts
  if (browser.runtime && browser.runtime.onMessage) {
    browser.runtime.onMessage.addListener((msg) => {
      if (!msg) return;
      if (msg.type === "get_shield_config") {
        return Promise.resolve({
          shieldEnabled: shieldEnabled,
          aggressiveAdBlock: aggressiveAdBlock,
          cosmeticCss: cosmeticCss,
          aggressiveDomains: Array.from(aggressiveSet)
        });
      }
      if (msg.type === "popup_blocked" && shieldEnabled) {
        notifyHostBlocked("popup_blocked", msg.host || "pop-up", msg.url || "");
      }
    });
  }

  browser.webRequest.onBeforeRequest.addListener(
    (details) => {
      if (!shieldEnabled) {
        return {};
      }
      try {
        const parsed = new URL(details.url);
        const host = parsed.hostname;
        const isCoreHit = matchesDomainSet(host, coreSet);
        const isAggressiveDomainHit = aggressiveAdBlock && matchesDomainSet(host, aggressiveSet);
        const isAggressiveUrlHit = matchesAggressivePattern(details.url, details.type);

        if (isCoreHit || isAggressiveDomainHit || isAggressiveUrlHit) {
          notifyHostBlocked(
            isAggressiveDomainHit || isAggressiveUrlHit ? "ad_blocked" : "tracker_blocked",
            host,
            details.url
          );
          return { cancel: true };
        }
      } catch (_) {}
      return {};
    },
    { urls: ["<all_urls>"] },
    ["blocking"]
  );
})();
