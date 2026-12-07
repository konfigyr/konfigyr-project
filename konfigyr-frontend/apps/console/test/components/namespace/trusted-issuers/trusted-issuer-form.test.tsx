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
  conditions: [],
};

function ConnectedForm() {
  const { mutateAsync } = useCreateTrustedIssuer(namespaces.konfigyr.slug);

  return <TrustedIssuerForm handleSubmit={async (payload) => {
    await mutateAsync(payload);
  }} />;
}

describe('components | namespace | trusted-issuers | <TrustedIssuerForm/>', () => {
  afterEach(() => cleanup());

  test('should explain that claim conditions are optional', () => {
    const { getByText } = renderWithQueryClient(<TrustedIssuerForm handleSubmit={vi.fn()} />);

    expect(getByText(/conditions are optional/i)).toBeInTheDocument();
  });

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
        claimConditions: undefined,
      });
    });
  });

  test('should submit the optional values, several audiences, algorithms and claim conditions', async () => {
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
    await user.click(getByRole('button', { name: /add condition/i }));
    await user.type(getByLabelText('Claim'), 'groups');
    await user.type(getByLabelText('Value or pattern'), 'backend|platform');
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
        claimConditions: [{ type: 'pattern', claim: 'groups', pattern: 'backend|platform' }],
      });
    });
  });

  test('should submit a condition that requires several values of a claim', async () => {
    const handleSubmit = vi.fn();
    const user = userEvent.setup();
    const { getByLabelText, getByRole, findByRole, findByLabelText, getAllByLabelText } = renderWithQueryClient(
      <TrustedIssuerForm handleSubmit={handleSubmit} />,
    );

    await user.type(getByLabelText('Name'), 'GitLab');
    await user.type(getByLabelText('Issuer URI'), 'https://gitlab.example.com');
    await user.type(getByLabelText('Audience'), 'konfigyr');
    await user.click(getByRole('button', { name: /add condition/i }));
    await user.type(getByLabelText('Claim'), 'groups');
    await user.click(getByRole('combobox', { name: 'Condition type' }));
    await user.click(await findByRole('option', { name: 'Matches all of' }));
    await user.type(await findByLabelText('Entry value or pattern'), 'backend');
    await user.click(getByRole('button', { name: /add entry/i }));
    await user.type(getAllByLabelText('Entry value or pattern')[1], 'platform');
    await user.click(getByRole('button', { name: /create trusted issuer/i }));

    await waitFor(() => {
      expect(handleSubmit).toHaveBeenCalledWith(expect.objectContaining({
        claimConditions: [{
          type: 'composite',
          operator: 'all',
          claim: 'groups',
          conditions: [
            { type: 'value', claim: 'groups', value: 'backend' },
            { type: 'value', claim: 'groups', value: 'platform' },
          ],
        }],
      }));
    });
  });

  test('should not submit a reserved claim in a condition and show the error on its row', async () => {
    const handleSubmit = vi.fn();
    const user = userEvent.setup();
    const { getByLabelText, getByRole, findByText } = renderWithQueryClient(
      <TrustedIssuerForm handleSubmit={handleSubmit} />,
    );

    await user.type(getByLabelText('Name'), 'GitHub');
    await user.type(getByLabelText('Issuer URI'), 'https://issuer.example.com');
    await user.type(getByLabelText('Audience'), 'konfigyr');
    await user.click(getByRole('button', { name: /add condition/i }));
    await user.type(getByLabelText('Claim'), 'iss');
    await user.type(getByLabelText('Value or pattern'), 'anything');
    await user.click(getByRole('button', { name: /create trusted issuer/i }));

    expect(await findByText('Claim \'iss\' is reserved')).toBeInTheDocument();
    expect(handleSubmit).not.toHaveBeenCalled();
  });

  test('should show the API error below the claim condition row that it points to', async () => {
    server.use(
      http.post('http://localhost/api/namespaces/:slug/trusted-issuers', () => HttpResponse.json({
        status: 400,
        title: 'Bad request',
        detail: 'Validation failed',
        errors: [{ pointer: 'claimConditions[0]', detail: 'Claim condition has an invalid pattern' }],
      }, { status: 400 })),
    );

    const user = userEvent.setup();
    const { getByLabelText, getByRole, findByText } = renderWithQueryClient(<ConnectedForm />);

    await user.type(getByLabelText('Name'), 'GitHub');
    await user.type(getByLabelText('Issuer URI'), 'https://issuer.example.com');
    await user.type(getByLabelText('Audience'), 'konfigyr');
    await user.click(getByRole('button', { name: /add condition/i }));
    await user.type(getByLabelText('Claim'), 'groups');
    await user.type(getByLabelText('Value or pattern'), 'backend');
    await user.click(getByRole('button', { name: /create trusted issuer/i }));

    expect(await findByText('Claim condition has an invalid pattern')).toBeInTheDocument();
  });

  test('should clear the API error of a claim condition row once the row is edited', async () => {
    server.use(
      http.post('http://localhost/api/namespaces/:slug/trusted-issuers', () => HttpResponse.json({
        status: 400,
        title: 'Bad request',
        detail: 'Validation failed',
        errors: [{ pointer: 'claimConditions[0]', detail: 'Claim condition has an invalid pattern' }],
      }, { status: 400 })),
    );

    const user = userEvent.setup();
    const { getByLabelText, getByRole, findByText, queryByText } = renderWithQueryClient(<ConnectedForm />);

    await user.type(getByLabelText('Name'), 'GitHub');
    await user.type(getByLabelText('Issuer URI'), 'https://issuer.example.com');
    await user.type(getByLabelText('Audience'), 'konfigyr');
    await user.click(getByRole('button', { name: /add condition/i }));
    await user.type(getByLabelText('Claim'), 'groups');
    await user.type(getByLabelText('Value or pattern'), 'backend');
    await user.click(getByRole('button', { name: /create trusted issuer/i }));

    expect(await findByText('Claim condition has an invalid pattern')).toBeInTheDocument();

    await user.type(getByLabelText('Value or pattern'), '-team');

    await waitFor(() => expect(queryByText('Claim condition has an invalid pattern')).not.toBeInTheDocument());
  });

  test('should remove an entry of a condition that combines several values', async () => {
    const user = userEvent.setup();
    const { getByLabelText, getByRole, findByRole, findByLabelText, getAllByLabelText, getAllByRole } = renderWithQueryClient(
      <TrustedIssuerForm handleSubmit={vi.fn()} />,
    );

    await user.click(getByRole('button', { name: /add condition/i }));
    await user.type(getByLabelText('Claim'), 'groups');
    await user.click(getByRole('combobox', { name: 'Condition type' }));
    await user.click(await findByRole('option', { name: 'Matches any of' }));
    await user.type(await findByLabelText('Entry value or pattern'), 'backend');
    await user.click(getByRole('button', { name: /add entry/i }));

    expect(getAllByLabelText('Entry value or pattern')).toHaveLength(2);

    await user.click(getAllByRole('button', { name: 'Remove entry' })[1]);

    await waitFor(() => expect(getAllByLabelText('Entry value or pattern')).toHaveLength(1));
    expect(getByLabelText('Entry value or pattern')).toHaveValue('backend');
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
    expect(paths({ conditions: [{ type: 'value', claim: 'exp', value: 'a' }] })).toEqual(['conditions.0.claim']);
    expect(paths({ conditions: [{ type: 'pattern', claim: 'groups', value: ' ' }] })).toEqual(['conditions.0.value']);
    expect(paths({
      conditions: [{ type: 'value', claim: 'groups', value: 'a' }, { type: 'pattern', claim: 'groups', value: 'b.*' }],
    })).toEqual([]);
    expect(paths({ conditions: [{ type: 'all', claim: 'groups', value: '', entries: [] }] }))
      .toEqual(['conditions.0.entries']);
    expect(paths({
      conditions: [{ type: 'any', claim: 'groups', value: '', entries: [{ type: 'value', value: ' ' }] }],
    })).toEqual(['conditions.0.entries.0.value']);
  });

  test('should limit the number of audiences, claim conditions and entries', () => {
    const paths = (value: Partial<TrustedIssuerFormValues>) => {
      const result = trustedIssuerSchema.safeParse({ ...values, ...value });
      return result.success ? [] : result.error.issues.map(issue => issue.path.join('.'));
    };

    expect(paths({ audiences: Array.from({ length: 11 }, (_, i) => `aud-${i}`) })).toEqual(['audiences']);
    expect(paths({
      conditions: Array.from({ length: 21 }, (_, i) => ({ type: 'value' as const, claim: `claim-${i}`, value: 'a' })),
    })).toEqual(['conditions']);
    expect(paths({
      conditions: [{
        type: 'any',
        claim: 'groups',
        value: '',
        entries: Array.from({ length: 21 }, (_, i) => ({ type: 'value' as const, value: `v${i}` })),
      }],
    })).toEqual(['conditions.0.entries']);
  });

  test('should map the form values to the API payload', () => {
    expect(toCreateTrustedIssuer({
      ...values,
      name: ' GitHub ',
      description: ' Description ',
      maxTokenAgeMinutes: '1440',
      conditions: [
        { type: 'value', claim: ' environment ', value: 'production' },
        { type: 'all', claim: ' groups ', value: '', entries: [{ type: 'value', value: 'a' }, { type: 'pattern', value: 'b.*' }] },
      ],
    })).toEqual({
      name: 'GitHub',
      description: 'Description',
      issuerUri: 'https://issuer.example.com',
      jwksUri: undefined,
      allowedAudiences: ['konfigyr'],
      allowedAlgorithms: ['RS256'],
      maxTokenAge: 'PT1440M',
      claimConditions: [
        { type: 'value', claim: 'environment', value: 'production' },
        {
          type: 'composite',
          operator: 'all',
          claim: 'groups',
          conditions: [
            { type: 'value', claim: 'groups', value: 'a' },
            { type: 'pattern', claim: 'groups', pattern: 'b.*' },
          ],
        },
      ],
    });
  });

  test('should resolve API pointers to trusted issuer form fields', () => {
    const conditions: TrustedIssuerFormValues['conditions'] = [
      { type: 'value', claim: 'team', value: 'a' },
      { type: 'pattern', claim: 'groups', value: 'b.*' },
    ];

    expect(resolveTrustedIssuerPointer('name', { conditions })).toBe('name');
    expect(resolveTrustedIssuerPointer('issuerUri', { conditions })).toBe('issuerUri');
    expect(resolveTrustedIssuerPointer('maxTokenAge', { conditions })).toBe('maxTokenAgeMinutes');
    expect(resolveTrustedIssuerPointer('allowedAudiences', { conditions })).toBe('audiences');
    expect(resolveTrustedIssuerPointer('allowedAudiences[2]', { conditions })).toBe('audiences[2]');
    expect(resolveTrustedIssuerPointer('allowedAlgorithms[0]', { conditions })).toBe('algorithms');
    expect(resolveTrustedIssuerPointer('claimConditions', { conditions })).toBe('conditions');
    expect(resolveTrustedIssuerPointer('claimConditions[1]', { conditions })).toBe('conditions[1]');
    expect(resolveTrustedIssuerPointer('claimConditions[0].conditions[2]', { conditions })).toBe('conditions[0]');
    expect(resolveTrustedIssuerPointer('claimConditions[5]', { conditions })).toBe('conditions');
    expect(resolveTrustedIssuerPointer('unknown', { conditions })).toBeUndefined();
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
      conditions: [{ type: 'value', claim: 'groups', value: 'backend' }],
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
        claimConditions: [{ type: 'value', claim: 'groups', value: 'backend' }],
      });
    });
  });
});
