import { z } from 'zod';
import { useCallback } from 'react';
import { useNamespace } from '@konfigyr/hooks';
import { createFileRoute, useNavigate } from '@tanstack/react-router';
import { TrustedIssuers } from '@konfigyr/components/namespace/trusted-issuers/trusted-issuers';

import type { TrustedIssuerSearchQuery } from '@konfigyr/hooks/types';

const searchQuerySchema = z.object({
  term: z.string().min(3).optional().catch(undefined),
  active: z.boolean().optional().catch(undefined),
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
  const query: TrustedIssuerSearchQuery = Route.useSearch();
  const navigate = useNavigate({ from: Route.fullPath });

  const onQueryChange = useCallback(async (value: TrustedIssuerSearchQuery) => {
    await navigate({
      search: current => ({ ...current, ...value, page: undefined }),
      viewTransition: false,
    });
  }, []);

  return (
    <TrustedIssuers namespace={namespace} query={query} onQueryChange={onQueryChange} />
  );
}
