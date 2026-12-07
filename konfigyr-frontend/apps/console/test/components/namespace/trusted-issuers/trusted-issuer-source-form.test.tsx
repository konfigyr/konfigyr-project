import { afterEach, describe, expect, test, vi } from 'vitest';
import { cleanup, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { HttpResponse, http } from 'msw/http';
import { renderWithQueryClient } from '@konfigyr/test/helpers/query-client';
import { namespaces } from '@konfigyr/test/helpers/mocks';
import { server } from '@konfigyr/test/helpers/server';
import { TrustedIssuerSourceForm } from '@konfigyr/components/namespace/trusted-issuers/trusted-issuer-source-form';

describe('components | namespace | trusted-issuers | <TrustedIssuerSourceForm/>', () => {
  afterEach(() => cleanup());

  test('should offer the presets of the API and the manual setup', async () => {
    const { findByRole, getAllByRole } = renderWithQueryClient(
      <TrustedIssuerSourceForm namespace={namespaces.konfigyr} onSubmit={vi.fn()} />,
    );

    expect(await findByRole('radio', { name: /microsoft azure/i })).toBeInTheDocument();
    expect(getAllByRole('radio')).toHaveLength(2);
    expect(await findByRole('radio', { name: /manual setup/i })).toBeChecked();
  });

  test('should show the input of a preset by a readable name', async () => {
    const { findByText } = renderWithQueryClient(
      <TrustedIssuerSourceForm namespace={namespaces.konfigyr} onSubmit={vi.fn()} />,
    );

    expect(await findByText('Only needs your Tenant ID.')).toBeInTheDocument();
  });

  test('should offer a preset that the API adds without a frontend change', async () => {
    server.use(
      http.get('http://localhost/api/namespaces/:slug/trusted-issuers/presets', () => HttpResponse.json({
        data: [
          { id: 'azure', label: 'Microsoft Azure', inputs: [{ name: 'tenantId', type: 'GUID', conditionTypes: [] }] },
          { id: 'aws', label: 'Amazon Web Services', inputs: [{ name: 'accountUrl', type: 'URL', conditionTypes: [] }] },
        ],
      })),
    );

    const { findByRole, getAllByRole } = renderWithQueryClient(
      <TrustedIssuerSourceForm namespace={namespaces.konfigyr} onSubmit={vi.fn()} />,
    );

    expect(await findByRole('radio', { name: /amazon web services/i })).toBeInTheDocument();
    expect(getAllByRole('radio')).toHaveLength(3);
  });

  test('should only offer the manual setup when there are no presets', async () => {
    const { findByRole, getAllByRole, queryByRole } = renderWithQueryClient(
      <TrustedIssuerSourceForm namespace={namespaces.johnDoe} onSubmit={vi.fn()} />,
    );

    expect(await findByRole('radio', { name: /manual setup/i })).toBeInTheDocument();

    await waitFor(() => {
      expect(queryByRole('radio', { name: /microsoft azure/i })).not.toBeInTheDocument();
    });
    expect(getAllByRole('radio')).toHaveLength(1);
  });

  test('should submit the selected preset', async () => {
    const onSubmit = vi.fn();
    const user = userEvent.setup();
    const { findByRole, getByRole } = renderWithQueryClient(
      <TrustedIssuerSourceForm namespace={namespaces.konfigyr} onSubmit={onSubmit} />,
    );

    await user.click(await findByRole('radio', { name: /microsoft azure/i }));
    await user.click(getByRole('button', { name: /continue to issuer configuration/i }));

    await waitFor(() => {
      expect(onSubmit).toHaveBeenCalledWith({ preset: 'azure' });
    });
  });

  test('should not mistake a preset with the identifier manual for the manual setup', async () => {
    server.use(
      http.get('http://localhost/api/namespaces/:slug/trusted-issuers/presets', () => HttpResponse.json({
        data: [{ id: 'manual', label: 'Custom provider', inputs: [{ name: 'tenantId', type: 'GUID', conditionTypes: [] }] }],
      })),
    );

    const onSubmit = vi.fn();
    const user = userEvent.setup();
    const { findByRole, getByRole } = renderWithQueryClient(
      <TrustedIssuerSourceForm namespace={namespaces.konfigyr} onSubmit={onSubmit} />,
    );

    await user.click(await findByRole('radio', { name: /custom provider/i }));
    await user.click(getByRole('button', { name: /continue to issuer configuration/i }));

    await waitFor(() => {
      expect(onSubmit).toHaveBeenCalledWith({ preset: 'manual' });
    });
  });

  test('should submit the manual setup by default', async () => {
    const onSubmit = vi.fn();
    const user = userEvent.setup();
    const { findByRole } = renderWithQueryClient(
      <TrustedIssuerSourceForm namespace={namespaces.konfigyr} onSubmit={onSubmit} />,
    );

    await user.click(await findByRole('button', { name: /continue to issuer configuration/i }));

    await waitFor(() => {
      expect(onSubmit).toHaveBeenCalledWith({ manual: true });
    });
  });

  test('should show an error with a retry action and keep the manual setup when presets fail to load', async () => {
    let failing = true;

    server.use(
      http.get('http://localhost/api/namespaces/:slug/trusted-issuers/presets', () => {
        if (failing) {
          return HttpResponse.json({
            status: 500,
            title: 'Presets are not available',
            detail: 'Try again later',
          }, { status: 500 });
        }

        return HttpResponse.json({ data: [{ id: 'azure', label: 'Microsoft Azure', inputs: [{ name: 'tenantId', type: 'GUID', conditionTypes: [] }] }] });
      }),
    );

    const user = userEvent.setup();
    const { findByText, findByRole, getByRole, queryByRole } = renderWithQueryClient(
      <TrustedIssuerSourceForm namespace={namespaces.konfigyr} onSubmit={vi.fn()} />,
    );

    expect(await findByText('Presets are not available')).toBeInTheDocument();
    expect(getByRole('radio', { name: /manual setup/i })).toBeInTheDocument();
    expect(queryByRole('radio', { name: /microsoft azure/i })).not.toBeInTheDocument();

    failing = false;
    await user.click(getByRole('button', { name: /try again/i }));

    expect(await findByRole('radio', { name: /microsoft azure/i })).toBeInTheDocument();
  });
});
