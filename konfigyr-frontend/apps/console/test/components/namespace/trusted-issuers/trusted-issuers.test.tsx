import { afterEach, describe, expect, test, vi } from 'vitest';
import { cleanup, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { HttpResponse, http } from 'msw/http';
import { renderComponentWithRouter } from '@konfigyr/test/helpers/router';
import { namespaces, trustedIssuers } from '@konfigyr/test/helpers/mocks';
import { server } from '@konfigyr/test/helpers/server';
import {
  TrustedIssuerRow,
  TrustedIssuers,
} from '@konfigyr/components/namespace/trusted-issuers/trusted-issuers';

describe('components | namespace | trusted-issuers | <TrustedIssuers/>', () => {
  afterEach(() => cleanup());

  test('should render the loading state', () => {
    const result = renderComponentWithRouter(<TrustedIssuers namespace={namespaces.konfigyr} query={{}} onQueryChange={vi.fn()} />);

    expect(result.container.querySelector('[data-slot="trusted-issuer-skeleton"]')).toBeInTheDocument();
  });

  test('should render the empty state', async () => {
    const result = renderComponentWithRouter(<TrustedIssuers namespace={namespaces.johnDoe} query={{}} onQueryChange={vi.fn()} />);

    await waitFor(() => {
      expect(result.getByText('Your namespace has no trusted issuers yet.')).toBeInTheDocument();
    });
  });

  test('should render the trusted issuers of the namespace', async () => {
    const result = renderComponentWithRouter(<TrustedIssuers namespace={namespaces.konfigyr} query={{}} onQueryChange={vi.fn()} />);

    await waitFor(() => {
      expect(result.getByText('Azure production')).toBeInTheDocument();
      expect(result.getByText('Legacy issuer')).toBeInTheDocument();
    });
  });

  test('should link to the create trusted issuer route', async () => {
    const result = renderComponentWithRouter(<TrustedIssuers namespace={namespaces.konfigyr} query={{}} onQueryChange={vi.fn()} />);

    expect(await result.findByRole('link', { name: 'Create trusted issuer' }))
      .toHaveAttribute('href', '/namespace/konfigyr/trusted-issuers/create');
  });

  test('should link every trusted issuer to its edit route', async () => {
    const result = renderComponentWithRouter(<TrustedIssuers namespace={namespaces.konfigyr} query={{}} onQueryChange={vi.fn()} />);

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

    const result = renderComponentWithRouter(<TrustedIssuers namespace={namespaces.konfigyr} query={{}} onQueryChange={vi.fn()} />);

    expect(await result.findByText('Trusted issuers are not available')).toBeInTheDocument();
  });

  test('should render the trusted issuers as table rows with their status', async () => {
    const result = renderComponentWithRouter(<TrustedIssuers namespace={namespaces.konfigyr} query={{}} onQueryChange={vi.fn()} />);

    expect(await result.findByText('Azure production')).toBeInTheDocument();
    expect(result.getByRole('columnheader', { name: 'Name' })).toBeInTheDocument();
    expect(result.getByRole('columnheader', { name: 'Issuer URI' })).toBeInTheDocument();
    expect(result.getByRole('columnheader', { name: 'Status' })).toBeInTheDocument();

    const [, active, inactive] = result.getAllByRole('row');

    expect(within(active).getByText(trustedIssuers.azureIssuer.issuerUri)).toBeInTheDocument();
    expect(within(active).getByText('Active')).toBeInTheDocument();

    expect(within(inactive).getByText('Not used anymore')).toBeInTheDocument();
    expect(within(inactive).getByText('Inactive')).toBeInTheDocument();
  });

  test('should offer to disable an active issuer and enable an inactive one', async () => {
    const user = userEvent.setup();
    const result = renderComponentWithRouter(
      <table>
        <tbody>
          <TrustedIssuerRow namespace={namespaces.konfigyr} issuer={trustedIssuers.azureIssuer} />
          <TrustedIssuerRow namespace={namespaces.konfigyr} issuer={trustedIssuers.inactiveIssuer} />
        </tbody>
      </table>,
    );

    await user.click(await result.findByRole('button', { name: 'Azure production actions' }));
    expect(await result.findByRole('menuitem', { name: 'Disable' })).toBeInTheDocument();
    expect(result.getByRole('menuitem', { name: 'Edit' })).toHaveAttribute(
      'href', '/namespace/konfigyr/trusted-issuers/azure-issuer-id',
    );
    await user.keyboard('{Escape}');

    await user.click(result.getByRole('button', { name: 'Legacy issuer actions' }));
    expect(await result.findByRole('menuitem', { name: 'Enable' })).toBeInTheDocument();
  });

  test('should send the flipped active state while keeping the other values', async () => {
    const requested = vi.fn();

    server.use(
      http.put('http://localhost/api/namespaces/:slug/trusted-issuers/:id', async ({ request }) => {
        requested(await request.clone().json());
        return HttpResponse.json({ ...trustedIssuers.inactiveIssuer, active: true });
      }),
    );

    const user = userEvent.setup();
    const result = renderComponentWithRouter(
      <table>
        <tbody>
          <TrustedIssuerRow namespace={namespaces.konfigyr} issuer={trustedIssuers.inactiveIssuer} />
        </tbody>
      </table>,
    );

    await user.click(await result.findByRole('button', { name: 'Legacy issuer actions' }));
    await user.click(await result.findByRole('menuitem', { name: 'Enable' }));

    await waitFor(() => expect(requested).toHaveBeenCalledWith({
      name: 'Legacy issuer',
      description: 'Not used anymore',
      issuerUri: 'https://issuer.example.com',
      allowedAudiences: ['konfigyr'],
      allowedAlgorithms: ['RS256', 'ES384'],
      maxTokenAge: 'PT1H',
      claimConditions: [{ type: 'value', claim: 'groups', value: 'backend' }],
      active: true,
    }));
  });

  test('should delete the trusted issuer after confirmation', async () => {
    const requested = vi.fn();

    server.use(
      http.delete('http://localhost/api/namespaces/:slug/trusted-issuers/:id', ({ params }) => {
        requested(params['id']);
        return new HttpResponse(null, { status: 204 });
      }),
    );

    const user = userEvent.setup();
    const result = renderComponentWithRouter(
      <table>
        <tbody>
          <TrustedIssuerRow namespace={namespaces.konfigyr} issuer={trustedIssuers.azureIssuer} />
        </tbody>
      </table>,
    );

    await user.click(await result.findByRole('button', { name: 'Azure production actions' }));
    await user.click(await result.findByRole('menuitem', { name: 'Delete' }));
    await user.click(await result.findByRole('button', { name: 'Yes, I am sure' }));

    await waitFor(() => expect(requested).toHaveBeenCalledWith(trustedIssuers.azureIssuer.id));
  });

  test('should not delete the trusted issuer when the confirmation is cancelled', async () => {
    const requested = vi.fn();

    server.use(
      http.delete('http://localhost/api/namespaces/:slug/trusted-issuers/:id', () => {
        requested();
        return new HttpResponse(null, { status: 204 });
      }),
    );

    const user = userEvent.setup();
    const result = renderComponentWithRouter(
      <table>
        <tbody>
          <TrustedIssuerRow namespace={namespaces.konfigyr} issuer={trustedIssuers.azureIssuer} />
        </tbody>
      </table>,
    );

    await user.click(await result.findByRole('button', { name: 'Azure production actions' }));
    await user.click(await result.findByRole('menuitem', { name: 'Delete' }));
    await user.click(await result.findByRole('button', { name: 'Cancel' }));

    await waitFor(() => expect(result.queryByRole('button', { name: 'Yes, I am sure' })).not.toBeInTheDocument());
    expect(requested).not.toHaveBeenCalled();
  });

  test('should send the search term and the active filter to the API', async () => {
    const requested = vi.fn();

    server.use(
      http.get('http://localhost/api/namespaces/:slug/trusted-issuers', ({ request }) => {
        requested(Object.fromEntries(new URL(request.url).searchParams));
        return HttpResponse.json({ data: [], metadata: { size: 20, number: 1, total: 0, pages: 1 } });
      }),
    );

    const result = renderComponentWithRouter(
      <TrustedIssuers namespace={namespaces.konfigyr} query={{ term: 'azure', active: true }} onQueryChange={vi.fn()} />,
    );

    expect(await result.findByText('No trusted issuers found')).toBeInTheDocument();
    expect(requested).toHaveBeenCalledWith({ term: 'azure', active: 'true' });
  });

  test('should report the search term and the active toggle changes', async () => {
    const onQueryChange = vi.fn();
    const user = userEvent.setup();

    const result = renderComponentWithRouter(
      <TrustedIssuers namespace={namespaces.konfigyr} query={{}} onQueryChange={onQueryChange} />,
    );

    await user.type(await result.findByRole('searchbox', { name: 'Search trusted issuers' }), 'azure');
    await waitFor(() => expect(onQueryChange).toHaveBeenLastCalledWith({ term: 'azure', active: undefined }));

    await user.click(result.getByRole('switch', { name: 'Active only' }));
    await waitFor(() => expect(onQueryChange).toHaveBeenLastCalledWith({ term: 'azure', active: true }));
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
      <TrustedIssuers namespace={namespaces.konfigyr} query={{ page: 2, size: 5 }} onQueryChange={vi.fn()} />,
    );

    expect(await result.findByText('Azure production')).toBeInTheDocument();
    expect(requested).toHaveBeenCalledWith({ page: '2', size: '5' });
    expect(result.getByRole('link', { name: '3' })).toBeInTheDocument();
  });

  test('should not render the pagination when there is a single page', async () => {
    const result = renderComponentWithRouter(<TrustedIssuers namespace={namespaces.konfigyr} query={{}} onQueryChange={vi.fn()} />);

    expect(await result.findByText('Azure production')).toBeInTheDocument();
    expect(result.queryByRole('navigation')).not.toBeInTheDocument();
  });
});
