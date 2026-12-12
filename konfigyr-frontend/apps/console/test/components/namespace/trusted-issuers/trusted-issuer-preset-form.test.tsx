import { afterEach, describe, expect, test, vi } from 'vitest';
import { cleanup, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { HttpResponse, http } from 'msw/http';
import { renderWithQueryClient } from '@konfigyr/test/helpers/query-client';
import { namespaces, trustedIssuers } from '@konfigyr/test/helpers/mocks';
import { server } from '@konfigyr/test/helpers/server';
import { useApplyTrustedIssuerPreset } from '@konfigyr/hooks';
import {
  TrustedIssuerPresetForm,
  createPresetSchema,
  resolvePresetPointer,
} from '@konfigyr/components/namespace/trusted-issuers/trusted-issuer-preset-form';

const TENANT = '5F1A1D3E-7C1B-4A39-9A3E-0D2C8B5F6E41';

function ConnectedForm() {
  const { mutateAsync } = useApplyTrustedIssuerPreset(namespaces.konfigyr.slug, trustedIssuers.azurePreset.id);

  return <TrustedIssuerPresetForm preset={trustedIssuers.azurePreset} handleSubmit={async (payload) => {
    await mutateAsync(payload);
  }} />;
}

describe('components | namespace | trusted-issuers | <TrustedIssuerPresetForm/>', () => {
  afterEach(() => cleanup());

  test('should render a field for every input of the preset', () => {
    const { getByLabelText } = renderWithQueryClient(
      <TrustedIssuerPresetForm preset={trustedIssuers.azurePreset} handleSubmit={vi.fn()} />,
    );

    expect(getByLabelText('Name')).toBeInTheDocument();
    expect(getByLabelText('Tenant ID')).toBeInTheDocument();
  });

  test('should submit the name and the trimmed inputs', async () => {
    const handleSubmit = vi.fn();
    const user = userEvent.setup();
    const { getByLabelText, getByRole } = renderWithQueryClient(
      <TrustedIssuerPresetForm preset={trustedIssuers.azurePreset} handleSubmit={handleSubmit} />,
    );

    await user.type(getByLabelText('Name'), 'Azure prod');
    await user.type(getByLabelText('Tenant ID'), ` ${TENANT} `);
    await user.click(getByRole('button', { name: /create trusted issuer/i }));

    await waitFor(() => {
      expect(handleSubmit).toHaveBeenCalledWith({
        name: 'Azure prod',
        inputs: { tenantId: { value: TENANT, type: 'value' } },
      });
    });
  });

  test('should submit a pattern for an input that allows one and leave the type off the other inputs', async () => {
    const handleSubmit = vi.fn();
    const user = userEvent.setup();
    const { getByLabelText, getByRole, findByRole } = renderWithQueryClient(
      <TrustedIssuerPresetForm preset={trustedIssuers.gitlabPreset} handleSubmit={handleSubmit} />,
    );

    await user.type(getByLabelText('Name'), 'GitLab');
    await user.type(getByLabelText('Instance url'), 'https://gitlab.com');
    await user.click(getByRole('combobox', { name: 'Condition type' }));
    await user.click(await findByRole('option', { name: 'Matches pattern' }));
    await user.type(getByLabelText('Namespace path'), 'acme(/.*)?');
    await user.type(getByLabelText('Audience'), 'konfigyr');
    await user.click(getByRole('button', { name: /create trusted issuer/i }));

    await waitFor(() => {
      expect(handleSubmit).toHaveBeenCalledWith({
        name: 'GitLab',
        inputs: {
          instance_url: { value: 'https://gitlab.com', type: undefined },
          namespace_path: { value: 'acme(/.*)?', type: 'pattern' },
          audience: { value: 'konfigyr', type: undefined },
        },
      });
    });
  });

  test('should not offer a condition type for an input that allows only one', () => {
    const { queryByRole } = renderWithQueryClient(
      <TrustedIssuerPresetForm preset={trustedIssuers.azurePreset} handleSubmit={vi.fn()} />,
    );

    expect(queryByRole('combobox', { name: 'Condition type' })).not.toBeInTheDocument();
  });

  test('should not submit an input that is not a GUID', async () => {
    const handleSubmit = vi.fn();
    const user = userEvent.setup();
    const { getByLabelText, getByRole, findByText } = renderWithQueryClient(
      <TrustedIssuerPresetForm preset={trustedIssuers.azurePreset} handleSubmit={handleSubmit} />,
    );

    await user.type(getByLabelText('Name'), 'Azure prod');
    await user.type(getByLabelText('Tenant ID'), 'common');
    await user.click(getByRole('button', { name: /create trusted issuer/i }));

    expect(await findByText('Tenant ID must be a valid GUID')).toBeInTheDocument();
    expect(handleSubmit).not.toHaveBeenCalled();
  });

  test('should show the API error next to the input when it does not point to a field', async () => {
    server.use(
      http.post('http://localhost/api/namespaces/:slug/trusted-issuers/presets/:preset', () => HttpResponse.json({
        status: 400,
        title: 'Bad request',
        detail: 'Invalid \'tenantId\' for the \'azure\' trusted issuer preset: tenant must be a GUID',
      }, { status: 400 })),
    );

    const user = userEvent.setup();
    const { getByLabelText, getByRole, findByText } = renderWithQueryClient(<ConnectedForm />);

    await user.type(getByLabelText('Name'), 'Azure prod');
    await user.type(getByLabelText('Tenant ID'), TENANT);
    await user.click(getByRole('button', { name: /create trusted issuer/i }));

    expect(await findByText(/tenant must be a GUID/)).toBeInTheDocument();
    expect(getByLabelText('Tenant ID')).toHaveAttribute('aria-invalid', 'true');
    expect(getByLabelText('Name')).not.toHaveAttribute('aria-invalid', 'true');
  });

  test('should show the API validation error next to the field that it points to', async () => {
    server.use(
      http.post('http://localhost/api/namespaces/:slug/trusted-issuers/presets/:preset', () => HttpResponse.json({
        status: 400,
        title: 'Bad request',
        detail: 'Validation failed',
        errors: [{ pointer: 'name', detail: 'length must be between 3 and 30' }],
      }, { status: 400 })),
    );

    const user = userEvent.setup();
    const { getByLabelText, getByRole, findByText } = renderWithQueryClient(<ConnectedForm />);

    await user.type(getByLabelText('Name'), 'Azure prod');
    await user.type(getByLabelText('Tenant ID'), TENANT);
    await user.click(getByRole('button', { name: /create trusted issuer/i }));

    expect(await findByText('length must be between 3 and 30')).toBeInTheDocument();
    expect(getByLabelText('Name')).toHaveAttribute('aria-invalid', 'true');
  });

  test('should only send one request when the form is submitted twice quickly', async () => {
    const requests = vi.fn();

    server.use(
      http.post('http://localhost/api/namespaces/:slug/trusted-issuers/presets/:preset', async () => {
        requests();
        await new Promise(resolve => setTimeout(resolve, 200));
        return HttpResponse.json({ ...trustedIssuers.azureIssuer }, { status: 201 });
      }),
    );

    const user = userEvent.setup();
    const { getByLabelText, getByRole } = renderWithQueryClient(<ConnectedForm />);

    await user.type(getByLabelText('Name'), 'Azure prod');
    await user.type(getByLabelText('Tenant ID'), TENANT);
    await user.dblClick(getByRole('button', { name: /create trusted issuer/i }));

    await waitFor(() => expect(requests).toHaveBeenCalledTimes(1));
    await new Promise(resolve => setTimeout(resolve, 300));
    expect(requests).toHaveBeenCalledTimes(1);
  });

  test('should validate the name and every input of the preset', () => {
    const schema = createPresetSchema(trustedIssuers.azurePreset);
    const invalid = schema.safeParse({ name: 'ab', inputs: { tenantId: 'common' }, types: { tenantId: 'value' } });

    expect(invalid.success).toBe(false);
    expect(invalid.error?.issues.map(issue => issue.path.join('.')).sort()).toEqual(['inputs.tenantId', 'name']);
    expect(schema.safeParse({ name: 'Azure', inputs: { tenantId: TENANT }, types: { tenantId: 'value' } }).success).toBe(true);
  });

  test('should resolve API pointers to preset form fields', () => {
    expect(resolvePresetPointer('name')).toBe('name');
    expect(resolvePresetPointer('inputs[tenantId]')).toBe('inputs.tenantId');
    expect(resolvePresetPointer('inputs[tenantId].value')).toBe('inputs.tenantId');
    expect(resolvePresetPointer('unknown')).toBeUndefined();
  });
});
