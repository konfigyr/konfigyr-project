import { useMemo } from 'react';
import { LayoutContent, LayoutNavbar } from '@konfigyr/layout';
import { createFileRoute, useNavigate, useRouterState } from '@tanstack/react-router';
import { TrustedIssuersTitle } from '@konfigyr/components/namespace/trusted-issuers/messages';
import { TrustedIssuerConsentCallback } from '@konfigyr/components/namespace/trusted-issuers/trusted-issuer-consent-callback';

/**
 * The page that the provider redirects to after the admin granted the consent of a trusted issuer preset.
 * Its URI is registered at the provider, so it has no namespace in its path.
 *
 * The query parameters are read from the raw search string. They are defined by the provider, and the router
 * would otherwise parse values that look like JSON.
 */
export const Route = createFileRoute('/_authenticated/trusted-issuers/presets/$preset/consent')({
  component: RouteComponent,
});

function RouteComponent() {
  const { preset } = Route.useParams();
  const search = useRouterState({ select: state => state.location.searchStr });
  const parameters = useMemo(() => Object.fromEntries(new URLSearchParams(search)), [search]);
  const navigate = useNavigate();

  return (
    <LayoutContent>
      <LayoutNavbar title={<TrustedIssuersTitle />} />
      <div className="w-full px-4">
        <TrustedIssuerConsentCallback
          preset={preset}
          parameters={parameters}
          onCompleted={({ namespace }) => navigate({
            to: '/namespace/$namespace/trusted-issuers',
            params: { namespace },
            replace: true,
          })}
        />
      </div>
    </LayoutContent>
  );
}
