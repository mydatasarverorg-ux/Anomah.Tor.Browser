(function () {
  let shieldEnabled = true;
  let aggressiveAdBlock = false;
  let forceDarkWebsites = false;
  let disabledHosts = new Set();
  let socksPortOverride = 0;

  const filters = (typeof globalThis !== "undefined" && globalThis.AnomahShieldFilters) || {};
  const coreSet = filters.CORE_TRACKER_SET || new Set();
  const aggressiveSet = filters.AGGRESSIVE_AD_SET || new Set();
  const coreAdPatterns = filters.CORE_AD_URL_PATTERNS || [];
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
    return disabledHosts.size > 0 && matchesDomainSet(pageHost, disabledHosts);
  }

  function matchesPatternList(url, resourceType, patterns, allowMainFrameFirst) {
    if (!url || patterns.length === 0) return false;
    const isSubresource = resourceType && resourceType !== "main_frame";
    for (let i = 0; i < patterns.length; i++) {
      if (patterns[i].test(url)) {
        return isSubresource || (allowMainFrameFirst && i === 0);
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

  // Register proxy.onRequest ONLY when Tor switches SOCKS port after GeckoRuntime startup.
  // Keeping it unregistered during normal operation eliminates JS IPC round-trips on every request.
  let proxyListenerRegistered = false;
  function proxyRequestHandler() {
    if (socksPortOverride > 0) {
      return {
        type: "socks",
        host: "127.0.0.1",
        port: socksPortOverride,
        proxyDNS: true
      };
    }
    return undefined;
  }

  function syncProxyListener() {
    try {
      if (!browser.proxy || !browser.proxy.onRequest) return;
      if (socksPortOverride > 0 && !proxyListenerRegistered) {
        browser.proxy.onRequest.addListener(
          proxyRequestHandler,
          { urls: ["<all_urls>"] }
        );
        proxyListenerRegistered = true;
      } else if (socksPortOverride <= 0 && proxyListenerRegistered) {
        browser.proxy.onRequest.removeListener(proxyRequestHandler);
        proxyListenerRegistered = false;
      }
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
        syncProxyListener();
      }
    });
  } catch (e) {
    // Native messaging bridge optional until attached
  }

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
          cosmeticCss: shieldEnabled ? cosmeticCss : "",
          coreAdDomains: shieldEnabled ? Array.from(coreSet) : [],
          aggressiveDomains: shieldEnabled && aggressiveAdBlock ? Array.from(aggressiveSet) : []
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
      const rawUrl = details.url;
      if (!rawUrl || (!rawUrl.startsWith("http://") && !rawUrl.startsWith("https://"))) {
        return {};
      }
      try {
        const parsed = new URL(rawUrl);
        const host = parsed.hostname;
        if (disabledHosts.size > 0) {
          const pageUrlStr = details.documentUrl || details.originUrl || rawUrl;
          const pageHost = new URL(pageUrlStr).hostname;
          if (isSiteDisabled(pageHost)) {
            return {};
          }
        }

        const isCoreHit = matchesDomainSet(host, coreSet) ||
          matchesPatternList(rawUrl, details.type, coreAdPatterns, true);
        if (isCoreHit) {
          notifyHostBlocked("ad_blocked", host, rawUrl);
          return { cancel: true };
        }

        if (aggressiveAdBlock) {
          const isAggressiveHit = matchesDomainSet(host, aggressiveSet) ||
            matchesPatternList(rawUrl, details.type, aggressivePatterns, false);
          if (isAggressiveHit) {
            notifyHostBlocked("ad_blocked", host, rawUrl);
            return { cancel: true };
          }
        }
      } catch (_) {}
      return {};
    },
    { urls: ["<all_urls>"] },
    ["blocking"]
  );
})();
