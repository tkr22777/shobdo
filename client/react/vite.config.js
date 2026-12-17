import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';
import { VitePWA } from 'vite-plugin-pwa';

export default defineConfig({
  plugins: [
    react(),
    VitePWA({
      registerType: 'autoUpdate',
      injectRegister: false, // registered in main.jsx, on the website only
      includeAssets: ['favicon.ico', 'favicon.svg', 'apple-touch-icon.png'],
      manifest: {
        name: 'শব্দ - বাংলা অভিধান',
        short_name: 'শব্দ',
        description: 'সহজ ও দ্রুত বাংলা শব্দকোষ অনলাইন অভিধান',
        theme_color: '#C66A42',
        background_color: '#F6EEE8',
        display: 'standalone',
        scope: '/',
        start_url: '/',
        lang: 'bn',
        orientation: 'portrait',
        icons: [
          {
            src: '/icons/icon-192.png',
            sizes: '192x192',
            type: 'image/png',
            purpose: 'any',
          },
          {
            src: '/icons/icon-512.png',
            sizes: '512x512',
            type: 'image/png',
            purpose: 'any',
          },
          {
            src: '/icons/icon-512-maskable.png',
            sizes: '512x512',
            type: 'image/png',
            purpose: 'maskable',
          },
        ],
      },
      workbox: {
        globPatterns: ['**/*.{js,css,html,ico,png,svg,woff2}'],
        // capacitor-*: native app only (website visitors never load it); /design/: review pages
        // outside the app, not cached and never answered with the app
        globIgnores: ['**/capacitor-*.js', 'design/**'],
        navigateFallbackDenylist: [/^\/design\//],
        runtimeCaching: [
          {
            // Font CSS from Google — must be StaleWhileRevalidate so the
            // Bengali subset entry is always fresh (CacheFirst can serve a
            // stale sheet that omits the Noto Serif Bengali unicode-range).
            urlPattern: /^https:\/\/fonts\.googleapis\.com\/.*/i,
            handler: 'StaleWhileRevalidate',
            options: {
              cacheName: 'google-fonts-stylesheets',
              cacheableResponse: { statuses: [0, 200] },
            },
          },
          {
            // Actual woff2 font files are immutable — CacheFirst is correct.
            // maxEntries raised to 30: Noto Serif Bengali alone has many
            // unicode-range subset files.
            urlPattern: /^https:\/\/fonts\.gstatic\.com\/.*/i,
            handler: 'CacheFirst',
            options: {
              cacheName: 'google-fonts-webfonts',
              expiration: { maxEntries: 30, maxAgeSeconds: 60 * 60 * 24 * 365 },
              cacheableResponse: { statuses: [0, 200] },
            },
          },
          // API calls (POST-heavy) are intentionally not cached — service
          // worker body-cloning of POST requests can silently empty the body.
        ],
      },
    }),
  ],
  build: {
    outDir: 'dist',
    emptyOutDir: true,
    rollupOptions: {
      output: {
        // Capacitor and the sign-in plugin are lazy chunks only the native app loads; the prefix
        // keeps them out of the service worker's precache (globIgnores above).
        chunkFileNames: (chunk) =>
          chunk.moduleIds.some((id) => /\/node_modules\/@(capacitor|capgo)\//.test(id))
            ? 'assets/capacitor-[hash].js'
            : 'assets/[name]-[hash].js',
      },
    },
  },
  server: {
    proxy: {
      '/api': 'http://localhost:9000',
    },
  },
});
