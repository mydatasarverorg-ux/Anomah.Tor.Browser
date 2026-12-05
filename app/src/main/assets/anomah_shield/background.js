(function () {
  let shieldEnabled = true;
  let aggressiveAdBlock = true;
  let forceDarkWebsites = false;
  let disabledHosts = new Set();
  let socksPortOverride = 0;

  const filters = (typeof globalThis !== "undefined" && globalThis.AnomahShieldFilters) || {};
  const coreSet = filters.CORE_TRACKER_SET || new Set();
  const aggressiveSet = filters.AGGRESSIVE_AD_SET || new Set();
  const aggressivePatterns = filters.AGGRESSIVE_URL_PATTERNS || [];
  const cosmeticCss = filters.COSMETIC_CSS || "";

  function normalizeHost(hostname) {
    if (!hostname) return "";
    return hostname.toLowerCase().trim().replace(/^www\./, "");
  }

  function matchesDomainSet(hostname, domainSet) {
    if (!hostname || domainSet.size === 0) return false;
    let current = normalizeHost(hostname);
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

  function isSiteDisabled(pageHost) {
    return matchesDomainSet(pageHost, disabledHosts);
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
      if (typeof msg.forceDarkWebsites === "boolean") {
        forceDarkWebsites = msg.forceDarkWebsites;
      }
      if (Array.isArray(msg.disabledHosts)) {
        disabledHosts = new Set(msg.disabledHosts.map(normalizeHost).filter(Boolean));
      }
      if (typeof msg.socksPortOverride === "number") {
        socksPortOverride = msg.socksPortOverride;
      }
    });
  } catch (e) {
    // Native messaging bridge optional until attached
  }

  // Live Tor SOCKS5 proxy fallback if Tor switches port after GeckoRuntime initialization
  try {
    if (browser.proxy && browser.proxy.onRequest) {
      browser.proxy.onRequest.addListener(
        () => {
          if (socksPortOverride > 0) {
            return {
              type: "socks",
              host: "127.0.0.1",
              port: socksPortOverride,
              proxyDNS: true
            };
          }
          return undefined;
        },
        { urls: ["<all_urls>"] }
      );
    }
  } catch (_) {}

  // Provide current Shield & appearance config to document_start content scripts
  if (browser.runtime && browser.runtime.onMessage) {
    browser.runtime.onMessage.addListener((msg) => {
      if (!msg) return;
      if (msg.type === "get_shield_config") {
        return Promise.resolve({
          shieldEnabled: shieldEnabled,
          aggressiveAdBlock: aggressiveAdBlock,
          forceDarkWebsites: forceDarkWebsites,
          disabledHosts: Array.from(disabledHosts),
          cosmeticCss: cosmeticCss,
          aggressiveDomains: Array.from(aggressiveSet)
        });
      }
      if (msg.type === "popup_blocked" && shieldEnabled && !isSiteDisabled(msg.pageHost || "")) {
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
        const pageUrlStr = details.documentUrl || details.originUrl || details.url;
        const pageHost = new URL(pageUrlStr).hostname;
        if (isSiteDisabled(pageHost)) {
          return {};
        }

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
