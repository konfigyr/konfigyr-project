import { defineConfig } from 'vite';
import { nitro } from 'nitro/vite';
import svgr from 'vite-plugin-svgr';
import viteReact from '@vitejs/plugin-react-swc';
import { tanstackStart } from '@tanstack/react-start/plugin/vite';
import tailwindcss from '@tailwindcss/vite';
import { reactCompiler } from '@konfigyr/config/react-compiler';

export default defineConfig({
  server: {
    port: 3000,
  },
  resolve: {
    tsconfigPaths: true,
  },
  plugins: [
    tanstackStart(),
    nitro(),
    reactCompiler(),
    viteReact({
      tsDecorators: true,
      plugins: [
        [
          '@swc/plugin-formatjs',
          {
            idInterpolationPattern: '[sha512:contenthash:base64:10]',
            ast: true,
          },
        ],
      ],
    }),
    svgr({
      include: '**/*.svg',
    }),
    tailwindcss(),
  ],
});
