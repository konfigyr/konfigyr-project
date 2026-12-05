import { afterEach, describe, expect, test, vi } from 'vitest';
import { cleanup, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { HttpResponse, http } from 'msw/http';
import { renderWithQueryClient } from '@konfigyr/test/helpers/query-client';
import { namespaces, trustedIssuers } from '@konfigyr/test/helpers/mocks';
import { server } from '@konfigyr/test/helpers/server';
import { TrustedIssuerEdit } from '@konfigyr/components/namespace/trusted-issuers/trusted-issuer-edit';

describe('components | namespace | trusted-issuers | <TrustedIssuerEdit/>', () => {
  afterEach(() => cleanup());

  test('should render the loading state', () => {
    const { container } = renderWithQueryClient(
      <TrustedIssuerEdit namespace={namespaces.konfigyr} id={trustedIssuers.azureIssuer.id} onUpdated={vi.fn()} />,
    );

    expect(container.querySelector('[data-slot="trusted-issuer-edit-skeleton"]')).toBeInTheDocument();
  });

  test('should render the form with the values of the trusted issuer', async () => {
    const { findByLabelText, findByText } = renderWithQueryClient(
      <TrustedIssuerEdit namespace={namespaces.konfigyr} id={trustedIssuers.azureIssuer.id} onUpdated={vi.fn()} />,
    );

    expect(await findByLabelText('Name')).toHaveValue('Azure production');
    expect(await findByText('Edit Azure production')).toBeInTheDocument();
  });

  test('should send the update to the API and report it', async () => {
    const requested = vi.fn();
    const onUpdated = vi.fn();

    server.use(
      http.put('http://localhost/api/namespaces/:slug/trusted-issuers/:id', async ({ request }) => {
        requested(await request.clone().json());
        return HttpResponse.json(trustedIssuers.azureIssuer);
      }),
    );

    const user = userEvent.setup();
    const { findByLabelText, getByRole } = renderWithQueryClient(
      <TrustedIssuerEdit namespace={namespaces.konfigyr} id={trustedIssuers.azureIssuer.id} onUpdated={onUpdated} />,
    );

    await user.type(await findByLabelText('Description'), 'Production tenant');
    await user.click(getByRole('button', { name: /update trusted issuer/i }));

    await waitFor(() => expect(onUpdated).toHaveBeenCalledTimes(1));
    expect(requested).toHaveBeenCalledWith(expect.objectContaining({
      name: 'Azure production',
      description: 'Production tenant',
      allowedAudiences: ['b7f2c1d4-3a5e-4c68-9d10-27e8a4f0b913'],
    }));
  });

  test('should show the API error next to the field that it points to', async () => {
    server.use(
      http.put('http://localhost/api/namespaces/:slug/trusted-issuers/:id', () => HttpResponse.json({
        status: 400,
        title: 'Bad request',
        detail: 'Validation failed',
        errors: [{ pointer: 'issuerUri', detail: 'must be a valid URL' }],
      }, { status: 400 })),
    );

    const user = userEvent.setup();
    const { findByLabelText, findByText, getByRole } = renderWithQueryClient(
      <TrustedIssuerEdit namespace={namespaces.konfigyr} id={trustedIssuers.azureIssuer.id} onUpdated={vi.fn()} />,
    );

    await user.type(await findByLabelText('Description'), 'x');
    await user.click(getByRole('button', { name: /update trusted issuer/i }));

    expect(await findByText('must be a valid URL')).toBeInTheDocument();
    expect(await findByLabelText('Issuer URI')).toHaveAttribute('aria-invalid', 'true');
  });

  test('should render an error when the trusted issuer does not exist', async () => {
    const { findByText } = renderWithQueryClient(
      <TrustedIssuerEdit namespace={namespaces.konfigyr} id="unknown" onUpdated={vi.fn()} />,
    );

    expect(await findByText('Not found')).toBeInTheDocument();
  });
});
