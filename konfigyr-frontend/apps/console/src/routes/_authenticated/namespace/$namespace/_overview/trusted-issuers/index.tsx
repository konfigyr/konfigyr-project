import { z } from 'zod';
import { useNamespace } from '@konfigyr/hooks';
import { createFileRoute } from '@tanstack/react-router';
import { TrustedIssuers } from '@konfigyr/components/namespace/trusted-issuers/trusted-issuers';

import type { Pageable } from '@konfigyr/hooks/types';

const searchQuerySchema = z.object({
  page: z.number().optional().catch(undefined),
  size: z.number().optional().catch(undefined),
});

export const Route = createFileRoute(
  '/_authenticated/namespace/$namespace/_overview/trusted-issuers/',
)({
  validateSearch: searchQuerySchema,
  component: RouteComponent,
});

function RouteComponent() {
  const namespace = useNamespace();
  const pageable: Pageable = Route.useSearch();

  return (
    <div className="lg:w-2/3 xl:w-3/5 px-4 mx-auto">
      <TrustedIssuers namespace={namespace} pageable={pageable} />
    </div>
  );
}
