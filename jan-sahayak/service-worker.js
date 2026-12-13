const CACHE="jan-sahayak-shell-v8";
const CORE=["./","./index.html","./app.html","./modules.html","./case-guide.html","./guidance-engine.html","./official-directory.html","./state-directory.html","./manifest.webmanifest","./icon.svg","./kalahandi-gp.json"];
self.addEventListener("install",event=>{event.waitUntil(caches.open(CACHE).then(cache=>cache.addAll(CORE)).then(()=>self.skipWaiting()));});
self.addEventListener("activate",event=>{event.waitUntil(caches.keys().then(keys=>Promise.all(keys.filter(key=>key!==CACHE).map(key=>caches.delete(key)))).then(()=>self.clients.claim()));});
self.addEventListener("fetch",event=>{
 const req=event.request;
 if(req.method!=="GET" || new URL(req.url).origin!==self.location.origin) return;
 event.respondWith(caches.match(req).then(cached=>{
   const network=fetch(req).then(response=>{
     if(response.ok){const copy=response.clone();caches.open(CACHE).then(cache=>cache.put(req,copy));}
     return response;
   }).catch(()=>cached || (req.mode==="navigate"?caches.match("./index.html"):undefined));
   return cached || network;
 }));
});