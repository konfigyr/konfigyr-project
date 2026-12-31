import { loader } from 'fumadocs-core/source';
import { docs } from '@konfigyr/lib/collections';
import { openapi } from '@konfigyr/lib/openapi';

export const source = loader(
  {
    docs: docs.toFumadocsSource(),
    openapi: await openapi.staticSource({
      baseDir: 'api',
    }),
  },
  {
    baseUrl: '/docs',
    plugins: [openapi.loaderPlugin()],
  },
);
