const CACHE_NAME = 'sudip-erp-v1.0.0';
const ASSETS = ['./', './index.html', './manifest.webmanifest', './sudip-web-wasm.js'];

self.addEventListener('install', (event) => {
  event.waitUntil(caches.open(CACHE_NAME).then((cache) => cache.addAll(ASSETS)));
});

self.addEventListener('fetch', (event) => {
  event.respondWith(
    caches.match(event.request).then((cached) => cached || fetch(event.request))
  );
});
