import { createOpenAPI } from 'fumadocs-openapi/server';
import document from '../../openapi.json';

import type { Document } from 'fumadocs-openapi';

export const openapi = createOpenAPI({
  // imported instead of read by path, so that the build output contains the document
  input: {
    services: document as Document,
  },
});
