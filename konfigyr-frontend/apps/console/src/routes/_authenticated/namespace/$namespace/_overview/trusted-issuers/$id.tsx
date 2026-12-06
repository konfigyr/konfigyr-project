import { useNamespace } from '@konfigyr/hooks';
import { createFileRoute, useNavigate } from '@tanstack/react-router';
import { TrustedIssuersBreadcrumbs } from '@konfigyr/components/namespace/trusted-issuers/breadcrumbs';
import { UpdateTrustedIssuerLabel } from '@konfigyr/components/namespace/trusted-issuers/messages';
import { TrustedIssuerEdit } from '@konfigyr/components/namespace/trusted-issuers/trusted-issuer-edit';

export const Route = createFileRoute(
  '/_authenticated/namespace/$namespace/_overview/trusted-issuers/$id',
)({
  component: RouteComponent,
});

function RouteComponent() {
  const { id } = Route.useParams();
  const namespace = useNamespace();
  const navigate = useNavigate({ from: Route.fullPath });

  return (
    <div className="mx-4 space-y-6">
      <TrustedIssuersBreadcrumbs namespace={namespace}>
        <UpdateTrustedIssuerLabel />
      </TrustedIssuersBreadcrumbs>

      <div className="lg:w-2/3 xl:w-3/5 px-4 mx-auto">
        <TrustedIssuerEdit
          namespace={namespace}
          id={id}
          onUpdated={() => navigate({
            to: '/namespace/$namespace/trusted-issuers',
            params: { namespace: namespace.slug },
          })}
        />
      </div>
    </div>
  );
}
