import { loader } from 'fumadocs-core/source';
import { docs } from '@konfigyr/lib/collections';

export const source = loader(docs.toFumadocsSource(), {
  baseUrl: '/docs',
});
