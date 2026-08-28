import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

export default defineConfig({
  plugins: [react()],

  server: {
    // Listen on 0.0.0.0, not localhost. Without this the Vite dev server is
    // invisible to guest phones on the hotspot, which is the whole point.
    host: true,
    port: 5173,

    // Proxy the API through Vite so the app can use relative paths ('/booth/...')
    // in development AND in production, where Spring serves the built bundle
    // from the same origin. Without this the frontend would need to know the
    // backend's address at build time.
    proxy: {
      '/booth': 'http://localhost:8080',
      '/photo': 'http://localhost:8080',
      '/ws': { target: 'ws://localhost:8080', ws: true },
    },
  },

  build: {
    // Build straight into Spring's static folder so `mvn spring-boot:run`
    // serves the finished app on :8080 with no copy step.
    outDir: '../demo/src/main/resources/static',
    emptyOutDir: true,
  },
})
