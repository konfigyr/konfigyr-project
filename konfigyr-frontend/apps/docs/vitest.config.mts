import { fumadocsMdx } from 'fumadocs-mdx/vite';
import { createVitestConfig } from '@konfigyr/vitest-config';

export default createVitestConfig({
  plugins: [fumadocsMdx()],
});
