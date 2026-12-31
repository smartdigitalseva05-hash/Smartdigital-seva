const CACHE_NAME = "smart-digital-seva-v5";
const BASE = new URL("./", self.location.href).pathname;
const APP_FILES = [
  BASE, BASE + "index.html", BASE + "customer_request.html", BASE + "track.html",
  BASE + "service_guide.html", BASE + "faq.html", BASE + "policies.html",
  BASE + "complaint.html", BASE + "404.html", BASE + "offline.html",
  BASE + "manifest.webmanifest", BASE + "icon.svg", BASE + "services.js",
  BASE + "auto-update.js"
];
self.addEventListener("install", event => {
  event.waitUntil(caches.open(CACHE_NAME).then(cache => cache.addAll(APP_FILES)).then(() => self.skipWaiting()));
});
self.addEventListener("activate", event => {
  event.waitUntil(caches.keys()
    .then(keys => Promise.all(keys.filter(key => key.startsWith("smart-digital-seva-") && key !== CACHE_NAME).map(key => caches.delete(key))))
    .then(() => self.clients.claim()));
});
self.addEventListener("fetch", event => {
  const request = event.request;
  if (request.method !== "GET" || new URL(request.url).origin !== self.location.origin) return;
  event.respondWith((async () => {
    const cached = await caches.match(request);
    try {
      const response = await fetch(request);
      if (response && response.ok) {
        const cache = await caches.open(CACHE_NAME);
        await cache.put(request, response.clone());
      }
      return response;
    } catch (error) {
      if (cached) return cached;
      if (request.mode === "navigate") {
        return (await caches.match(BASE + "offline.html")) || (await caches.match(BASE + "index.html")) || Response.error();
      }
      return Response.error();
    }
  })());
});
