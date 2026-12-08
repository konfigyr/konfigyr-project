import { z } from 'zod';
import { useNamespace } from '@konfigyr/hooks';
import { createFileRoute, useNavigate } from '@tanstack/react-router';
import { TrustedIssuersBreadcrumbs } from '@konfigyr/components/namespace/trusted-issuers/breadcrumbs';
import { CreateTrustedIssuerLabel } from '@konfigyr/components/namespace/trusted-issuers/messages';
import { TrustedIssuerCreate } from '@konfigyr/components/namespace/trusted-issuers/trusted-issuer-create';
import { rememberConsentNamespace } from '@konfigyr/components/namespace/trusted-issuers/trusted-issuer-consent-callback';

const searchSchema = z.object({
  preset: z.string().optional().catch(undefined),
  manual: z.boolean().optional().catch(undefined),
});

export const Route = createFileRoute(
  '/_authenticated/namespace/$namespace/_overview/trusted-issuers/create',
)({
  validateSearch: searchSchema,
  component: RouteComponent,
});

function RouteComponent() {
  const { preset, manual } = Route.useSearch();
  const namespace = useNamespace();
  const navigate = useNavigate({ from: Route.fullPath });

  return (
    <div className="mx-4 space-y-6">
      <TrustedIssuersBreadcrumbs namespace={namespace}>
        <CreateTrustedIssuerLabel />
      </TrustedIssuersBreadcrumbs>

      <div className="lg:w-2/3 xl:w-3/5 px-4 mx-auto">
        <TrustedIssuerCreate
          namespace={namespace}
          source={{ preset, manual }}
          onSourceSelect={(source) => navigate({ search: source.manual ? { manual: true } : { preset: source.preset } })}
          onCreated={() => navigate({
            to: '/namespace/$namespace/trusted-issuers',
            params: { namespace: namespace.slug },
          })}
          onConsentStarted={(consenting, consentUri) => {
            rememberConsentNamespace(consenting.id, namespace.slug);
            window.location.assign(consentUri);
          }}
        />
      </div>
    </div>
  );
}
