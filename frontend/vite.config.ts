/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';
import tailwindcss from '@tailwindcss/vite';
import { fileURLToPath } from 'node:url';

// The SPA is served by Pentaho from /pentaho/content/analytics-studio/resources/web/, but index.html is
// also returned for /pentaho/api/repos/<file>/xview.view, so asset URLs must be absolute. Override with
// STUDIO_BASE for a non-default webapp context.
const base = process.env.STUDIO_BASE ?? '/pentaho/content/analytics-studio/resources/web/';
const target = process.env.PENTAHO_URL ?? 'http://localhost:8090';
// @studio/common (pentaho-studio-common/web) is linked as TypeScript source.
const common = fileURLToPath(new URL('./node_modules/@studio/common/src', import.meta.url));

export default defineConfig({
  base,
  plugins: [react(), tailwindcss()],
  resolve: {
    alias: { '@studio/common': common },
    // Linked packages (@studio/common, @helix/ui) must use this app's single copy of these.
    dedupe: ['react', 'react-dom', 'zustand', 'lucide-react', '@tanstack/react-query', '@helix/ui', '@dnd-kit/core'],
  },
  build: { outDir: 'dist', emptyOutDir: true, chunkSizeWarningLimit: 2000 },
  server: {
    // `npm run dev` proxies the Pentaho APIs; log in at http://localhost:5173/pentaho/Login first.
    proxy: { '/pentaho': { target, changeOrigin: true } },
  },
  test: { environment: 'jsdom', exclude: ['e2e/**', 'node_modules/**', 'dist/**'] },
});
