/* Automatically check for a newer hosted app shell and reload after it activates.
   APK-bundled assets still require installing a newly built APK on Android. */
(() => {
  // Shared mandatory guidance pattern on every page using this manager.
  const loadGuidance = () => {
    if (document.querySelector("script[data-jan-workflow-standard]")) return;
    const script = document.createElement("script");
    script.src = "./workflow-standard.js";
    script.defer = true;
    script.dataset.janWorkflowStandard = "true";
    document.head.appendChild(script);
  };
  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", loadGuidance, { once: true });
  else loadGuidance();
  if (!("serviceWorker" in navigator) || !/^https?:$/.test(location.protocol)) return;
  let reloading = false;
  navigator.serviceWorker.addEventListener("controllerchange", () => {
    if (reloading) return;
    reloading = true;
    location.reload();
  });
  window.addEventListener("load", async () => {
    try {
      const registration = await navigator.serviceWorker.register("./service-worker.js", {
        updateViaCache: "none"
      });
      await registration.update();
    } catch (_) {
      // Keep the app usable when offline or when update checks are unavailable.
    }
  });
})();
