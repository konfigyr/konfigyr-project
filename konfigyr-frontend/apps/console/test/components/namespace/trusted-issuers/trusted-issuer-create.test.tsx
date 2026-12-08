import { afterEach, describe, expect, test, vi } from 'vitest';
import { cleanup, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { HttpResponse, http } from 'msw/http';
import { renderComponentWithRouter } from '@konfigyr/test/helpers/router';
import { server } from '@konfigyr/test/helpers/server';
import { namespaces, trustedIssuers } from '@konfigyr/test/helpers/mocks';
import { TrustedIssuerCreate } from '@konfigyr/components/namespace/trusted-issuers/trusted-issuer-create';

const TENANT = '5f1a1d3e-7c1b-4a39-9a3e-0d2c8b5f6e41';

const useConsentingPreset = () => server.use(
  http.get('http://localhost/api/namespaces/:slug/trusted-issuers/presets', () => (
    HttpResponse.json({ data: [trustedIssuers.consentingAzurePreset] })
  )),
);

describe('components | namespace | trusted-issuers | <TrustedIssuerCreate/>', () => {
  afterEach(() => cleanup());

  test('should render the source selection step when there is no source', async () => {
    const { findByRole } = renderComponentWithRouter(
      <TrustedIssuerCreate namespace={namespaces.konfigyr} onSourceSelect={vi.fn()} onCreated={vi.fn()} onConsentStarted={vi.fn()} />,
    );

    expect(await findByRole('radio', { name: /microsoft azure/i })).toBeInTheDocument();
  });

  test('should pass the selected source on', async () => {
    const onSourceSelect = vi.fn();
    const user = userEvent.setup();
    const { findByRole, getByRole } = renderComponentWithRouter(
      <TrustedIssuerCreate namespace={namespaces.konfigyr} onSourceSelect={onSourceSelect} onCreated={vi.fn()} onConsentStarted={vi.fn()} />,
    );

    await user.click(await findByRole('radio', { name: /microsoft azure/i }));
    await user.click(getByRole('button', { name: /continue to issuer configuration/i }));

    await waitFor(() => expect(onSourceSelect).toHaveBeenCalledWith({ preset: 'azure' }));
  });

  test('should create a trusted issuer from a preset', async () => {
    const onCreated = vi.fn();
    const user = userEvent.setup();
    const { findByLabelText, getByRole } = renderComponentWithRouter(
      <TrustedIssuerCreate
        namespace={namespaces.konfigyr}
        source={{ preset: 'azure' }}
        onSourceSelect={vi.fn()}
        onCreated={onCreated}
        onConsentStarted={vi.fn()}
      />,
    );

    await user.type(await findByLabelText('Name'), 'Azure prod');
    await user.type(await findByLabelText('Tenant ID'), TENANT);
    await user.click(getByRole('button', { name: /create trusted issuer/i }));

    await waitFor(() => expect(onCreated).toHaveBeenCalledTimes(1));
  });

  test('should create a trusted issuer manually', async () => {
    const onCreated = vi.fn();
    const user = userEvent.setup();
    const { findByLabelText, getByLabelText, getByRole } = renderComponentWithRouter(
      <TrustedIssuerCreate
        namespace={namespaces.konfigyr}
        source={{ manual: true }}
        onSourceSelect={vi.fn()}
        onCreated={onCreated}
        onConsentStarted={vi.fn()}
      />,
    );

    await user.type(await findByLabelText('Name'), 'GitHub');
    await user.type(getByLabelText('Issuer URI'), 'https://issuer.example.com');
    await user.type(getByLabelText('Audience'), 'konfigyr');
    await user.click(getByRole('button', { name: /create trusted issuer/i }));

    await waitFor(() => expect(onCreated).toHaveBeenCalledTimes(1));
  });

  test('should explain that a preset is not available', async () => {
    const { findByText, getByRole } = renderComponentWithRouter(
      <TrustedIssuerCreate
        namespace={namespaces.konfigyr}
        source={{ preset: 'unknown' }}
        onSourceSelect={vi.fn()}
        onCreated={vi.fn()}
        onConsentStarted={vi.fn()}
      />,
    );

    expect(await findByText('This trusted issuer preset is not available.')).toBeInTheDocument();
    expect(getByRole('link', { name: 'Choose another option' }))
      .toHaveAttribute('href', '/namespace/konfigyr/trusted-issuers/create');
  });

  test('should not offer the consent flow for a preset without a consent link', async () => {
    const { findByLabelText, queryByRole } = renderComponentWithRouter(
      <TrustedIssuerCreate
        namespace={namespaces.konfigyr}
        source={{ preset: 'azure' }}
        onSourceSelect={vi.fn()}
        onCreated={vi.fn()}
        onConsentStarted={vi.fn()}
      />,
    );

    expect(await findByLabelText('Tenant ID')).toBeInTheDocument();
    expect(queryByRole('button', { name: /continue to microsoft azure/i })).not.toBeInTheDocument();
  });

  test('should start the consent flow of a consenting preset', async () => {
    useConsentingPreset();

    const onConsentStarted = vi.fn();
    const user = userEvent.setup();
    const { findByRole, getByLabelText, queryByLabelText } = renderComponentWithRouter(
      <TrustedIssuerCreate
        namespace={namespaces.konfigyr}
        source={{ preset: 'azure' }}
        onSourceSelect={vi.fn()}
        onCreated={vi.fn()}
        onConsentStarted={onConsentStarted}
      />,
    );

    const submit = await findByRole('button', { name: /continue to microsoft azure/i });
    expect(queryByLabelText('Tenant ID')).not.toBeInTheDocument();

    await user.type(getByLabelText('Name'), 'Azure prod');
    await user.click(submit);

    await waitFor(() => expect(onConsentStarted).toHaveBeenCalledWith(
      trustedIssuers.consentingAzurePreset,
      'https://login.microsoftonline.com/organizations/adminconsent?client_id=konfigyr&state=konfigyr-state',
    ));

    await user.click(submit);

    expect(onConsentStarted).toHaveBeenCalledOnce();
  });

  test('should not start the consent flow without a valid name', async () => {
    useConsentingPreset();

    const onConsentStarted = vi.fn();
    const user = userEvent.setup();
    const { findByRole, findByText } = renderComponentWithRouter(
      <TrustedIssuerCreate
        namespace={namespaces.konfigyr}
        source={{ preset: 'azure' }}
        onSourceSelect={vi.fn()}
        onCreated={vi.fn()}
        onConsentStarted={onConsentStarted}
      />,
    );

    await user.click(await findByRole('button', { name: /continue to microsoft azure/i }));

    expect(await findByText('Name must have at least 3 characters')).toBeInTheDocument();
    expect(onConsentStarted).not.toHaveBeenCalled();
  });

  test('should create a trusted issuer from a consenting preset with the values entered by the admin', async () => {
    useConsentingPreset();

    const onCreated = vi.fn();
    const user = userEvent.setup();
    const { findByRole, getByRole, findByLabelText, getAllByLabelText } = renderComponentWithRouter(
      <TrustedIssuerCreate
        namespace={namespaces.konfigyr}
        source={{ preset: 'azure' }}
        onSourceSelect={vi.fn()}
        onCreated={onCreated}
        onConsentStarted={vi.fn()}
      />,
    );

    await user.click(await findByRole('button', { name: /enter the values yourself instead/i }));
    await user.type(await findByLabelText('Tenant ID'), TENANT);
    await user.type(getAllByLabelText('Name')[1], 'Azure prod');
    await user.click(getByRole('button', { name: /create trusted issuer/i }));

    await waitFor(() => expect(onCreated).toHaveBeenCalledTimes(1));
  });
});
