import { afterEach, describe, expect, test, vi } from 'vitest';
import { cleanup, waitFor } from '@testing-library/react';
import { HttpResponse, http } from 'msw/http';
import { renderComponentWithRouter } from '@konfigyr/test/helpers/router';
import { namespaces, trustedIssuers } from '@konfigyr/test/helpers/mocks';
import { server } from '@konfigyr/test/helpers/server';
import {
  TrustedIssuerArticle,
  TrustedIssuers,
} from '@konfigyr/components/namespace/trusted-issuers/trusted-issuers';

describe('components | namespace | trusted-issuers | <TrustedIssuers/>', () => {
  afterEach(() => cleanup());

  test('should render the loading state', () => {
    const result = renderComponentWithRouter(<TrustedIssuers namespace={namespaces.konfigyr} />);

    expect(result.getByText('Trusted issuers')).toBeInTheDocument();
    expect(result.container.querySelector('[data-slot="trusted-issuer-skeleton"]')).toBeInTheDocument();
  });

  test('should render the empty state', async () => {
    const result = renderComponentWithRouter(<TrustedIssuers namespace={namespaces.johnDoe} />);

    await waitFor(() => {
      expect(result.getByText('Your namespace has no trusted issuers yet.')).toBeInTheDocument();
    });
  });

  test('should render the trusted issuers of the namespace', async () => {
    const result = renderComponentWithRouter(<TrustedIssuers namespace={namespaces.konfigyr} />);

    await waitFor(() => {
      expect(result.getByText('Azure production')).toBeInTheDocument();
      expect(result.getByText('Legacy issuer')).toBeInTheDocument();
    });
  });

  test('should link to the create trusted issuer route', async () => {
    const result = renderComponentWithRouter(<TrustedIssuers namespace={namespaces.konfigyr} />);

    expect(await result.findByRole('link', { name: 'Create trusted issuer' }))
      .toHaveAttribute('href', '/namespace/konfigyr/trusted-issuers/create');
  });

  test('should link every trusted issuer to its edit route', async () => {
    const result = renderComponentWithRouter(<TrustedIssuers namespace={namespaces.konfigyr} />);

    expect(await result.findByRole('link', { name: /azure production/i }))
      .toHaveAttribute('href', '/namespace/konfigyr/trusted-issuers/azure-issuer-id');
  });

  test('should render an error when trusted issuers can not be loaded', async () => {
    server.use(
      http.get('http://localhost/api/namespaces/:slug/trusted-issuers', () => HttpResponse.json({
        status: 500,
        title: 'Trusted issuers are not available',
        detail: 'Try again later',
      }, { status: 500 })),
    );

    const result = renderComponentWithRouter(<TrustedIssuers namespace={namespaces.konfigyr} />);

    expect(await result.findByText('Trusted issuers are not available')).toBeInTheDocument();
  });

  test('should render the issuer and mark an inactive one', () => {
    const result = renderComponentWithRouter(
      <>
        <TrustedIssuerArticle namespace={namespaces.konfigyr} issuer={trustedIssuers.azureIssuer} />
        <TrustedIssuerArticle namespace={namespaces.konfigyr} issuer={trustedIssuers.inactiveIssuer} />
      </>,
    );

    expect(result.getByText(trustedIssuers.azureIssuer.issuerUri)).toBeInTheDocument();
    expect(result.getAllByText('Inactive')).toHaveLength(1);
  });

  test('should request the page from the pageable and render the pagination', async () => {
    const requested = vi.fn();

    server.use(
      http.get('http://localhost/api/namespaces/:slug/trusted-issuers', ({ request }) => {
        requested(Object.fromEntries(new URL(request.url).searchParams));

        return HttpResponse.json({
          data: [trustedIssuers.azureIssuer],
          metadata: { size: 5, number: 2, total: 12, pages: 3 },
        });
      }),
    );

    const result = renderComponentWithRouter(
      <TrustedIssuers namespace={namespaces.konfigyr} pageable={{ page: 2, size: 5 }} />,
    );

    expect(await result.findByText('Azure production')).toBeInTheDocument();
    expect(requested).toHaveBeenCalledWith({ page: '2', size: '5' });
    expect(result.getByRole('link', { name: '3' })).toBeInTheDocument();
  });

  test('should not render the pagination when there is a single page', async () => {
    const result = renderComponentWithRouter(<TrustedIssuers namespace={namespaces.konfigyr} />);

    expect(await result.findByText('Azure production')).toBeInTheDocument();
    expect(result.queryByRole('navigation')).not.toBeInTheDocument();
  });
});
