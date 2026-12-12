import { afterEach, describe, expect, test, vi } from 'vitest';
import { cleanup, waitFor } from '@testing-library/react';
import { HttpResponse, http } from 'msw/http';
import { renderComponentWithRouter } from '@konfigyr/test/helpers/router';
import { server } from '@konfigyr/test/helpers/server';
import { namespaces } from '@konfigyr/test/helpers/mocks';
import {
  TrustedIssuerConsentCallback,
  rememberConsentNamespace,
} from '@konfigyr/components/namespace/trusted-issuers/trusted-issuer-consent-callback';

const TENANT = '5f1a1d3e-7c1b-4a39-9a3e-0d2c8b5f6e41';

const rejectWith = (status: number) => server.use(
  http.post('http://localhost/api/trusted-issuers/presets/:preset/consent', () => (
    HttpResponse.json({ status, title: 'Rejected', detail: 'Consent was rejected.' }, { status })
  )),
);

describe('components | namespace | trusted-issuers | <TrustedIssuerConsentCallback/>', () => {
  afterEach(() => {
    cleanup();
    window.sessionStorage.clear();
  });

  test('should complete the consent with the state and the remaining parameters', async () => {
    const requests: Array<unknown> = [];
    server.events.on('request:start', async ({ request }) => {
      if (request.url.endsWith('/api/trusted-issuers/presets/azure/consent')) {
        requests.push(await request.clone().json());
      }
    });

    rememberConsentNamespace('azure', namespaces.konfigyr.slug);

    const onCompleted = vi.fn();
    renderComponentWithRouter(
      <TrustedIssuerConsentCallback
        preset="azure"
        parameters={{ state: 'konfigyr-state', tenant: TENANT, admin_consent: 'True' }}
        onCompleted={onCompleted}
      />,
    );

    await waitFor(() => expect(onCompleted).toHaveBeenCalledWith(expect.objectContaining({
      namespace: namespaces.konfigyr.slug,
      issuer: expect.objectContaining({ id: 'consented-issuer-id' }),
    })));

    expect(requests).toStrictEqual([
      { state: 'konfigyr-state', parameters: { tenant: TENANT, admin_consent: 'True' } },
    ]);
    expect(window.sessionStorage.length).toBe(0);

    server.events.removeAllListeners();
  });

  test('should explain a declined consent without completing it', async () => {
    rememberConsentNamespace('azure', namespaces.konfigyr.slug);

    const onCompleted = vi.fn();
    const { findByText, findByRole } = renderComponentWithRouter(
      <TrustedIssuerConsentCallback
        preset="azure"
        parameters={{ state: 'konfigyr-state', error: 'access_denied', error_description: 'AADSTS65004' }}
        onCompleted={onCompleted}
      />,
    );

    expect(await findByText('Access was not granted')).toBeInTheDocument();
    expect(await findByText(/the consent was cancelled or declined/i)).toBeInTheDocument();
    expect(await findByRole('link', { name: /start again/i }))
      .toHaveAttribute('href', '/namespace/konfigyr/trusted-issuers/create?preset=azure');
    expect(await findByRole('link', { name: /back to trusted issuers/i }))
      .toHaveAttribute('href', '/namespace/konfigyr/trusted-issuers');
    expect(onCompleted).not.toHaveBeenCalled();
  });

  test('should explain any other provider error', async () => {
    const { findByText } = renderComponentWithRouter(
      <TrustedIssuerConsentCallback
        preset="azure"
        parameters={{ state: 'konfigyr-state', error: 'server_error' }}
        onCompleted={vi.fn()}
      />,
    );

    expect(await findByText(/the provider could not complete the consent/i)).toBeInTheDocument();
  });

  test('should link to the namespaces when the namespace that started the consent is not known', async () => {
    const { findByText, findByRole, queryByRole } = renderComponentWithRouter(
      <TrustedIssuerConsentCallback preset="azure" parameters={{ tenant: TENANT }} onCompleted={vi.fn()} />,
    );

    expect(await findByText('This setup link is no longer valid')).toBeInTheDocument();
    expect(await findByRole('link', { name: /go to your namespaces/i })).toHaveAttribute('href', '/');
    expect(queryByRole('link', { name: /start again/i })).not.toBeInTheDocument();
  });

  test('should explain an invalid, expired or used state', async () => {
    const { findByText } = renderComponentWithRouter(
      <TrustedIssuerConsentCallback
        preset="azure"
        parameters={{ state: 'expired-state', tenant: TENANT }}
        onCompleted={vi.fn()}
      />,
    );

    expect(await findByText('This setup link is no longer valid')).toBeInTheDocument();
  });

  test.each([
    [403, 'Only namespace administrators can finish this setup'],
    [404, 'This setup is not available'],
    [409, 'This trusted issuer already exists'],
  ])('should explain a consent that the API rejected with %i', async (status, message) => {
    rejectWith(status);

    const { findByText } = renderComponentWithRouter(
      <TrustedIssuerConsentCallback
        preset="azure"
        parameters={{ state: 'konfigyr-state', tenant: TENANT }}
        onCompleted={vi.fn()}
      />,
    );

    expect(await findByText(message)).toBeInTheDocument();
  });

  test('should render the error of an unexpected failure', async () => {
    rejectWith(500);

    const { findByText } = renderComponentWithRouter(
      <TrustedIssuerConsentCallback
        preset="azure"
        parameters={{ state: 'konfigyr-state', tenant: TENANT }}
        onCompleted={vi.fn()}
      />,
    );

    expect(await findByText('Consent was rejected.')).toBeInTheDocument();
  });
});
