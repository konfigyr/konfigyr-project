import { defineConfig } from 'vite';
import { nitro } from 'nitro/vite';
import viteReact from '@vitejs/plugin-react-swc';
import { tanstackStart } from '@tanstack/react-start/plugin/vite';
import tailwindcss from '@tailwindcss/vite';
import { fumadocsMdx } from 'fumadocs-mdx/vite';
import { reactCompiler } from '@konfigyr/config/react-compiler';

export default defineConfig({
  server: {
    port: 3002,
  },
  resolve: {
    tsconfigPaths: true,
  },
  plugins: [
    fumadocsMdx(),
    tanstackStart(),
    nitro(),
    reactCompiler(),
    viteReact(),
    tailwindcss(),
  ],
});
