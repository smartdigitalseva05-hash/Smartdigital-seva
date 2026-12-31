/* Smart Digital Seva: keep the installed PWA fresh without clearing user data. */
(() => {
  if (!("serviceWorker" in navigator)) return;
  let refreshing = false;
  navigator.serviceWorker.addEventListener("controllerchange", () => {
    if (refreshing) return;
    refreshing = true;
    window.location.reload();
  });
  async function registerAndCheck() {
    try {
      const registration = await navigator.serviceWorker.register("./sw.js", {
        scope: "./", updateViaCache: "none"
      });
      await registration.update();
      return registration;
    } catch (error) {
      console.warn("Smart Digital Seva update check unavailable:", error);
      return null;
    }
  }
  window.addEventListener("load", () => {
    registerAndCheck().then(registration => {
      if (!registration) return;
      document.addEventListener("visibilitychange", () => {
        if (document.visibilityState === "visible") registration.update().catch(() => {});
      });
      window.addEventListener("online", () => registration.update().catch(() => {}));
      window.setInterval(() => {
        if (document.visibilityState === "visible") registration.update().catch(() => {});
      }, 60 * 60 * 1000);
    });
  }, { once: true });
})();
