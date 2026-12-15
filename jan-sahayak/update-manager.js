/* Automatically check for a newer hosted app shell and reload after it activates.
   APK-bundled assets still require installing a newly built APK on Android. */
(() => {\n  // Shared mandatory guidance pattern on every page using this manager.\n  const loadGuidance = () => {\n    if (document.querySelector("script[data-jan-workflow-standard]")) return;\n    const script = document.createElement("script");\n    script.src = "./workflow-standard.js";\n    script.defer = true;\n    script.dataset.janWorkflowStandard = "true";\n    document.head.appendChild(script);\n  };\n  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", loadGuidance, { once: true });\n  else loadGuidance();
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
