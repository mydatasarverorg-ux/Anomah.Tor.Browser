(function () {
  let shieldEnabled = true;

  const TRACKER_DOMAINS = [
    "doubleclick.net",
    "googlesyndication.com",
    "googleadservices.com",
    "google-analytics.com",
    "googletagmanager.com",
    "googletagservices.com",
    "facebook.net",
    "connect.facebook.net",
    "ads-twitter.com",
    "analytics.twitter.com",
    "scorecardresearch.com",
    "quantserve.com",
    "adnxs.com",
    "criteo.com",
    "criteo.net",
    "outbrain.com",
    "taboola.com",
    "hotjar.com",
    "mixpanel.com",
    "segment.io",
    "segment.com",
    "amplitude.com",
    "pubmatic.com",
    "rubiconproject.com",
    "openx.net",
    "adsrvr.org",
    "chartbeat.com",
    "omtrdc.net",
    "demdex.net",
    "krxd.net",
    "mathtag.com",
    "bluekai.com",
    "casalemedia.com",
    "amazon-adsystem.com",
    "moatads.com",
    "adform.net",
    "appsflyer.com",
    "adjust.com",
    "branch.io",
    "sentry.io",
    "bugsnag.com",
    "newrelic.com",
    "nr-data.net"
  ];

  function matchesTracker(hostname) {
    if (!hostname) return false;
    const lower = hostname.toLowerCase();
    for (let i = 0; i < TRACKER_DOMAINS.length; i++) {
      const domain = TRACKER_DOMAINS[i];
      if (lower === domain || lower.endsWith("." + domain)) {
        return true;
      }
    }
    return false;
  }

  let port = null;
  try {
    port = browser.runtime.connectNative("anomahShield");
    port.onMessage.addListener((msg) => {
      if (msg && typeof msg.shieldEnabled === "boolean") {
        shieldEnabled = msg.shieldEnabled;
      }
    });
  } catch (e) {
    // Native messaging bridge optional until attached
  }

  browser.webRequest.onBeforeRequest.addListener(
    (details) => {
      if (!shieldEnabled) {
        return {};
      }
      try {
        const parsed = new URL(details.url);
        if (matchesTracker(parsed.hostname)) {
          if (port) {
            try {
              port.postMessage({
                type: "tracker_blocked",
                host: parsed.hostname,
                url: details.url
              });
            } catch (_) {}
          }
          return { cancel: true };
        }
      } catch (_) {}
      return {};
    },
    { urls: ["<all_urls>"] },
    ["blocking"]
  );
})();
