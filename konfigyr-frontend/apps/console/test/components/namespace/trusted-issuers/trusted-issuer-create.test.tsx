import { afterEach, describe, expect, test, vi } from 'vitest';
import { cleanup, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { renderComponentWithRouter } from '@konfigyr/test/helpers/router';
import { namespaces } from '@konfigyr/test/helpers/mocks';
import { TrustedIssuerCreate } from '@konfigyr/components/namespace/trusted-issuers/trusted-issuer-create';

const TENANT = '5f1a1d3e-7c1b-4a39-9a3e-0d2c8b5f6e41';

describe('components | namespace | trusted-issuers | <TrustedIssuerCreate/>', () => {
  afterEach(() => cleanup());

  test('should render the source selection step when there is no source', async () => {
    const { findByRole } = renderComponentWithRouter(
      <TrustedIssuerCreate namespace={namespaces.konfigyr} onSourceSelect={vi.fn()} onCreated={vi.fn()} />,
    );

    expect(await findByRole('radio', { name: /microsoft azure/i })).toBeInTheDocument();
  });

  test('should pass the selected source on', async () => {
    const onSourceSelect = vi.fn();
    const user = userEvent.setup();
    const { findByRole, getByRole } = renderComponentWithRouter(
      <TrustedIssuerCreate namespace={namespaces.konfigyr} onSourceSelect={onSourceSelect} onCreated={vi.fn()} />,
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
      />,
    );

    expect(await findByText('This trusted issuer preset is not available.')).toBeInTheDocument();
    expect(getByRole('link', { name: 'Choose another option' }))
      .toHaveAttribute('href', '/namespace/konfigyr/trusted-issuers/create');
  });
});
