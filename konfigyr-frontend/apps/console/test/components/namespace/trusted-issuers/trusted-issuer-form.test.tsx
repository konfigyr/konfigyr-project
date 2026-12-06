import { afterEach, describe, expect, test, vi } from 'vitest';
import { cleanup, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { HttpResponse, http } from 'msw/http';
import { renderWithQueryClient } from '@konfigyr/test/helpers/query-client';
import { namespaces, trustedIssuers } from '@konfigyr/test/helpers/mocks';
import { server } from '@konfigyr/test/helpers/server';
import { useCreateTrustedIssuer } from '@konfigyr/hooks';
import {
  TrustedIssuerForm,
  durationToMinutes,
  resolveTrustedIssuerPointer,
  toCreateTrustedIssuer,
  toFormValues,
  trustedIssuerSchema,
} from '@konfigyr/components/namespace/trusted-issuers/trusted-issuer-form';

import type { TrustedIssuerFormValues } from '@konfigyr/components/namespace/trusted-issuers/trusted-issuer-form';

const values: TrustedIssuerFormValues = {
  name: 'GitHub',
  description: '',
  issuerUri: 'https://issuer.example.com',
  jwksUri: '',
  audiences: ['konfigyr'],
  algorithms: ['RS256'],
  maxTokenAgeMinutes: '',
  claims: [],
};

function ConnectedForm() {
  const { mutateAsync } = useCreateTrustedIssuer(namespaces.konfigyr.slug);

  return <TrustedIssuerForm handleSubmit={async (payload) => {
    await mutateAsync(payload);
  }} />;
}

describe('components | namespace | trusted-issuers | <TrustedIssuerForm/>', () => {
  afterEach(() => cleanup());

  test('should submit the required values of a manual setup', async () => {
    const handleSubmit = vi.fn();
    const user = userEvent.setup();
    const { getByLabelText, getByRole } = renderWithQueryClient(<TrustedIssuerForm handleSubmit={handleSubmit} />);

    await user.type(getByLabelText('Name'), 'GitHub');
    await user.type(getByLabelText('Issuer URI'), 'https://issuer.example.com');
    await user.type(getByLabelText('Audience'), 'konfigyr');
    await user.click(getByRole('button', { name: /create trusted issuer/i }));

    await waitFor(() => {
      expect(handleSubmit).toHaveBeenCalledWith({
        name: 'GitHub',
        description: undefined,
        issuerUri: 'https://issuer.example.com',
        jwksUri: undefined,
        allowedAudiences: ['konfigyr'],
        allowedAlgorithms: ['RS256'],
        maxTokenAge: undefined,
        customClaims: undefined,
      });
    });
  });

  test('should submit the optional values, several audiences, algorithms and custom claims', async () => {
    const handleSubmit = vi.fn();
    const user = userEvent.setup();
    const { getByLabelText, getByRole, getAllByLabelText } = renderWithQueryClient(
      <TrustedIssuerForm handleSubmit={handleSubmit} />,
    );

    await user.type(getByLabelText('Name'), 'AWS');
    await user.type(getByLabelText('Description'), 'Production account');
    await user.type(getByLabelText('Issuer URI'), 'https://issuer.example.com');
    await user.type(getByLabelText('Key URL'), 'https://issuer.example.com/keys');
    await user.type(getByLabelText('Audience'), 'konfigyr');
    await user.click(getByRole('button', { name: /add audience/i }));
    await user.type(getAllByLabelText('Audience')[1], 'konfigyr-eu');
    await user.click(getByRole('checkbox', { name: 'ES384' }));
    await user.type(getByLabelText('Maximum token age (minutes)'), '90');
    await user.click(getByRole('button', { name: /add claim/i }));
    await user.type(getByLabelText('Claim'), 'groups');
    await user.type(getByLabelText('Values'), 'backend, platform');
    await user.click(getByRole('button', { name: /create trusted issuer/i }));

    await waitFor(() => {
      expect(handleSubmit).toHaveBeenCalledWith({
        name: 'AWS',
        description: 'Production account',
        issuerUri: 'https://issuer.example.com',
        jwksUri: 'https://issuer.example.com/keys',
        allowedAudiences: ['konfigyr', 'konfigyr-eu'],
        allowedAlgorithms: ['RS256', 'ES384'],
        maxTokenAge: 'PT90M',
        customClaims: { groups: ['backend', 'platform'] },
      });
    });
  });

  test('should not submit a reserved custom claim and show the error on its row', async () => {
    const handleSubmit = vi.fn();
    const user = userEvent.setup();
    const { getByLabelText, getByRole, findByText } = renderWithQueryClient(
      <TrustedIssuerForm handleSubmit={handleSubmit} />,
    );

    await user.type(getByLabelText('Name'), 'GitHub');
    await user.type(getByLabelText('Issuer URI'), 'https://issuer.example.com');
    await user.type(getByLabelText('Audience'), 'konfigyr');
    await user.click(getByRole('button', { name: /add claim/i }));
    await user.type(getByLabelText('Claim'), 'iss');
    await user.type(getByLabelText('Values'), 'anything');
    await user.click(getByRole('button', { name: /create trusted issuer/i }));

    expect(await findByText('Claim \'iss\' is reserved')).toBeInTheDocument();
    expect(handleSubmit).not.toHaveBeenCalled();
  });

  test('should show the API error next to the custom claim row that it points to', async () => {
    server.use(
      http.post('http://localhost/api/namespaces/:slug/trusted-issuers', () => HttpResponse.json({
        status: 400,
        title: 'Bad request',
        detail: 'Validation failed',
        errors: [{ pointer: 'customClaims[groups][]', detail: 'must not be blank' }],
      }, { status: 400 })),
    );

    const user = userEvent.setup();
    const { getByLabelText, getByRole, findByText } = renderWithQueryClient(<ConnectedForm />);

    await user.type(getByLabelText('Name'), 'GitHub');
    await user.type(getByLabelText('Issuer URI'), 'https://issuer.example.com');
    await user.type(getByLabelText('Audience'), 'konfigyr');
    await user.click(getByRole('button', { name: /add claim/i }));
    await user.type(getByLabelText('Claim'), 'groups');
    await user.type(getByLabelText('Values'), 'backend');
    await user.click(getByRole('button', { name: /create trusted issuer/i }));

    expect(await findByText('must not be blank')).toBeInTheDocument();
    expect(getByLabelText('Values')).toHaveAttribute('aria-invalid', 'true');
    expect(getByLabelText('Claim')).not.toHaveAttribute('aria-invalid', 'true');
  });

  test('should only send one request when the form is submitted twice quickly', async () => {
    const requests = vi.fn();

    server.use(
      http.post('http://localhost/api/namespaces/:slug/trusted-issuers', async () => {
        requests();
        await new Promise(resolve => setTimeout(resolve, 200));
        return HttpResponse.json({ id: 'created-issuer-id' }, { status: 201 });
      }),
    );

    const user = userEvent.setup();
    const { getByLabelText, getByRole } = renderWithQueryClient(<ConnectedForm />);

    await user.type(getByLabelText('Name'), 'GitHub');
    await user.type(getByLabelText('Issuer URI'), 'https://issuer.example.com');
    await user.type(getByLabelText('Audience'), 'konfigyr');
    await user.dblClick(getByRole('button', { name: /create trusted issuer/i }));

    await waitFor(() => expect(requests).toHaveBeenCalledTimes(1));
    await new Promise(resolve => setTimeout(resolve, 300));
    expect(requests).toHaveBeenCalledTimes(1);
  });

  test('should accept valid values and reject invalid ones', () => {
    expect(trustedIssuerSchema.safeParse(values).success).toBe(true);

    const paths = (value: Partial<TrustedIssuerFormValues>) => {
      const result = trustedIssuerSchema.safeParse({ ...values, ...value });
      return result.success ? [] : result.error.issues.map(issue => issue.path.join('.'));
    };

    expect(paths({ name: 'ab' })).toEqual(['name']);
    expect(paths({ issuerUri: 'http://issuer.example.com' })).toEqual(['issuerUri']);
    expect(paths({ jwksUri: 'ftp://issuer.example.com' })).toEqual(['jwksUri']);
    expect(paths({ audiences: [] })).toEqual(['audiences']);
    expect(paths({ audiences: ['konfigyr', ' '] })).toEqual(['audiences.1']);
    expect(paths({ algorithms: [] })).toEqual(['algorithms']);
    expect(paths({ maxTokenAgeMinutes: '1441' })).toEqual(['maxTokenAgeMinutes']);
    expect(paths({ maxTokenAgeMinutes: '1.5' })).toEqual(['maxTokenAgeMinutes']);
    expect(paths({ maxTokenAgeMinutes: '0x10' })).toEqual(['maxTokenAgeMinutes']);
    expect(paths({ maxTokenAgeMinutes: '1e1' })).toEqual(['maxTokenAgeMinutes']);
    expect(paths({ maxTokenAgeMinutes: ' 12 ' })).toEqual([]);
    expect(paths({ claims: [{ name: 'exp', values: 'a' }] })).toEqual(['claims.0.name']);
    expect(paths({ claims: [{ name: 'groups', values: ' , ' }] })).toEqual(['claims.0.values']);
    expect(paths({
      claims: [{ name: 'groups', values: 'a' }, { name: 'groups', values: 'b' }],
    })).toEqual(['claims.1.name']);
  });

  test('should limit the number of audiences, claims and claim values', () => {
    const paths = (value: Partial<TrustedIssuerFormValues>) => {
      const result = trustedIssuerSchema.safeParse({ ...values, ...value });
      return result.success ? [] : result.error.issues.map(issue => issue.path.join('.'));
    };

    expect(paths({ audiences: Array.from({ length: 11 }, (_, i) => `aud-${i}`) })).toEqual(['audiences']);
    expect(paths({ claims: Array.from({ length: 21 }, (_, i) => ({ name: `claim-${i}`, values: 'a' })) }))
      .toEqual(['claims']);
    expect(paths({
      claims: [{ name: 'groups', values: Array.from({ length: 21 }, (_, i) => `v${i}`).join(',') }],
    })).toEqual(['claims.0.values']);
  });

  test('should map the form values to the API payload', () => {
    expect(toCreateTrustedIssuer({
      ...values,
      name: ' GitHub ',
      description: ' Description ',
      maxTokenAgeMinutes: '1440',
      claims: [{ name: ' groups ', values: 'a, b,, c' }],
    })).toEqual({
      name: 'GitHub',
      description: 'Description',
      issuerUri: 'https://issuer.example.com',
      jwksUri: undefined,
      allowedAudiences: ['konfigyr'],
      allowedAlgorithms: ['RS256'],
      maxTokenAge: 'PT1440M',
      customClaims: { groups: ['a', 'b', 'c'] },
    });
  });

  test('should resolve API pointers to trusted issuer form fields', () => {
    const claims = [{ name: 'team', values: 'a' }, { name: 'groups', values: 'b' }];

    expect(resolveTrustedIssuerPointer('name', { claims })).toBe('name');
    expect(resolveTrustedIssuerPointer('issuerUri', { claims })).toBe('issuerUri');
    expect(resolveTrustedIssuerPointer('maxTokenAge', { claims })).toBe('maxTokenAgeMinutes');
    expect(resolveTrustedIssuerPointer('allowedAudiences', { claims })).toBe('audiences');
    expect(resolveTrustedIssuerPointer('allowedAudiences[2]', { claims })).toBe('audiences[2]');
    expect(resolveTrustedIssuerPointer('allowedAlgorithms[0]', { claims })).toBe('algorithms');
    expect(resolveTrustedIssuerPointer('customClaims', { claims })).toBe('claims');
    expect(resolveTrustedIssuerPointer('customClaims[groups]', { claims })).toBe('claims[1].name');
    expect(resolveTrustedIssuerPointer('customClaims[groups][]', { claims })).toBe('claims[1].values');
    expect(resolveTrustedIssuerPointer('customClaims[missing]', { claims })).toBe('claims');
    expect(resolveTrustedIssuerPointer('unknown', { claims })).toBeUndefined();
  });

  test.each([
    ['PT90M', '90'],
    ['PT24H', '1440'],
    ['PT1H30M', '90'],
    ['PT61S', '2'],
    ['PT0S', ''],
    ['not a duration', ''],
    [null, ''],
    [undefined, ''],
  ])('should convert the duration %s to %s minutes', (duration, expected) => {
    expect(durationToMinutes(duration)).toBe(expected);
  });

  test('should convert a stored trusted issuer to form values', () => {
    expect(toFormValues(trustedIssuers.inactiveIssuer)).toEqual({
      name: 'Legacy issuer',
      description: 'Not used anymore',
      issuerUri: 'https://issuer.example.com',
      jwksUri: '',
      audiences: ['konfigyr'],
      algorithms: ['RS256', 'ES384'],
      maxTokenAgeMinutes: '60',
      claims: [{ name: 'groups', values: 'backend' }],
    });
  });

  test('should prefill the form with the trusted issuer and submit the update', async () => {
    const handleSubmit = vi.fn();
    const user = userEvent.setup();
    const { getByLabelText, getByRole, queryByRole } = renderWithQueryClient(
      <TrustedIssuerForm issuer={trustedIssuers.inactiveIssuer} handleSubmit={handleSubmit} />,
    );

    expect(getByLabelText('Name')).toHaveValue('Legacy issuer');
    expect(getByLabelText('Maximum token age (minutes)')).toHaveValue('60');
    expect(getByRole('checkbox', { name: 'ES384' })).toBeChecked();
    expect(queryByRole('button', { name: /create trusted issuer/i })).not.toBeInTheDocument();

    await user.clear(getByLabelText('Name'));
    await user.type(getByLabelText('Name'), 'Renamed issuer');
    await user.click(getByRole('button', { name: /update trusted issuer/i }));

    await waitFor(() => {
      expect(handleSubmit).toHaveBeenCalledWith({
        name: 'Renamed issuer',
        description: 'Not used anymore',
        issuerUri: 'https://issuer.example.com',
        jwksUri: undefined,
        allowedAudiences: ['konfigyr'],
        allowedAlgorithms: ['RS256', 'ES384'],
        maxTokenAge: 'PT60M',
        customClaims: { groups: ['backend'] },
      });
    });
  });
});
