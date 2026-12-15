// Offline cache includes the local-only personal action-plan tracker.
// Keep every cache operation inside this app's namespace and URL scope.
const CACHE = "jan-sahayak-shell-v100";
const CACHE_PREFIX = "jan-sahayak-shell-";
const APP_SCOPE = new URL(self.registration.scope);
const CORE = ["./","./index.html","./app.html","./syllabus.html","./syllabus-quiz.html","./problem-library.html","./modules.html","./case-guide.html","./guidance-engine.html","./problem-solver.html","./scenario-guides.html","./action-plan.html","./documents-tracker.html","./district-offices.html","./gram-panchayat-directory.html","./communication-practice.html","./emergency-mode.html","./privacy-trust.html","./decision-engine.html","./smart-assistant.html","./feature-center.html","./topic-library.html","./topic-guide.html","./topic-data.js","./life-skills.html","./family-safety.html","./fear-masterclass.html","./fear-root-cause.html","./quick-thinking.html","./communication-skills.html","./skills-hub.html","./situational-safety.html","./daily-growth.html","./office-visit.html","./official-directory.html","./department-directory.html","./government-work-guide.html","./all-government-workflows.html","./hospital-patient-guide.html","./scheme-guide.html","./state-directory.html","./manifest.webmanifest","./icon.svg","./design-system.css","./update-manager.js","./workflow-standard.js","./qrcode.min.js","./universal-work-planner.html","./visual-guide.html","./kalahandi-gp.json"];

function isInsideAppScope(url) {
  return url.origin === APP_SCOPE.origin && url.pathname.startsWith(APP_SCOPE.pathname);
}

self.addEventListener("install", event => {
  event.waitUntil(
    caches.open(CACHE)
      .then(cache => cache.addAll(CORE))
      .then(() => self.skipWaiting())
  );
});

self.addEventListener("activate", event => {
  event.waitUntil(
    caches.keys()
      .then(keys => Promise.all(
        keys.filter(key => key.startsWith(CACHE_PREFIX) && key !== CACHE)
          .map(key => caches.delete(key))
      ))
      .then(() => self.clients.claim())
  );
});

self.addEventListener("fetch", event => {
  const request = event.request;
  if (request.method !== "GET") return;
  const url = new URL(request.url);
  if (!isInsideAppScope(url)) return;

  event.respondWith(
    caches.open(CACHE).then(cache =>
      cache.match(request).then(cached => {
        const network = fetch(request).then(response => {
          if (response.ok && isInsideAppScope(new URL(response.url || request.url))) {
            cache.put(request, response.clone()).catch(() => {});
          }
          return response;
        }).catch(() => cached || (
          request.mode === "navigate" ? cache.match("./index.html") : undefined
        ));
        return cached || network;
      })
    )
  );
});
