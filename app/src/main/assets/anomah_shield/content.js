(function () {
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
})();
