import { LayoutContent, LayoutNavbar } from '@konfigyr/layout';
import { Outlet, createFileRoute } from '@tanstack/react-router';
import { TrustedIssuersTitle } from '@konfigyr/components/namespace/trusted-issuers/messages';

export const Route = createFileRoute(
  '/_authenticated/namespace/$namespace/_overview/trusted-issuers',
)({
  component: TrustedIssuersLayoutComponent,
});

function TrustedIssuersLayoutComponent() {
  return (
    <LayoutContent>
      <LayoutNavbar title={<TrustedIssuersTitle />} />
      <Outlet />
    </LayoutContent>
  );
}
