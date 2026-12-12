import { afterEach, describe, expect, test } from 'vitest';
import { applications, namespaces } from '@konfigyr/test/helpers/mocks';
import { cleanup, waitFor } from '@testing-library/react';
import { ApplicationDetails } from '@konfigyr/components/namespace/applications/application-details';
import { renderComponentWithRouter } from '@konfigyr/test/helpers/router';
import userEvents from '@testing-library/user-event/dist/cjs/index.js';

describe('components | namespace | applications | <ApplicationDetails/>', () => {
  afterEach(() => cleanup());

  test('should render service account details without client secret', () => {
    const { getByRole, getByText } = renderComponentWithRouter(
      <ApplicationDetails namespace={namespaces.konfigyr} application={applications.konfigyr}/>,
    );

    expect(getByRole('textbox', { name: 'Client ID' })).toBeInTheDocument();
    expect(getByRole('textbox', { name: 'Client secret' })).toBeInTheDocument();
    expect(getByRole('textbox', { name: 'Client secret' })).toHaveValue('***********');
    expect(getByRole('textbox', { name: 'Client secret' })).toHaveAccessibleDescription(
      'For security reasons, the client secret is never persisted. It is shown only once upon creation or reset. If lost, you must reset the application to generate a new secret.',
    );
    expect(getByRole('textbox', { name: 'Scopes' })).toBeInTheDocument();
    expect(getByText('Service Account')).toBeInTheDocument();

    expect(getByRole('button', { name: 'Reset application' })).toBeInTheDocument();
    expect(getByRole('button', { name: 'Delete application' })).toBeInTheDocument();
  });

  test('should render service account details with client secret', () => {
    const { getByRole } = renderComponentWithRouter(
      <ApplicationDetails namespace={namespaces.konfigyr}
        application={{
          ...applications.konfigyr,
          clientSecret: 'shhh! secret',
        }}
      />,
    );

    expect(getByRole('textbox', { name: 'Client secret' })).toBeInTheDocument();
    expect(getByRole('textbox', { name: 'Client secret' })).toHaveValue('shhh! secret');
    expect(getByRole('textbox', { name: 'Client secret' })).toHaveAccessibleDescription(
      'Confidential credential used to authenticate this application with the Identity Provider. Store it securely. You can reset it at any time if compromised.',
    );
  });

  test('should render agent application details with redirect URIs', () => {
    const { getByText, getAllByRole } = renderComponentWithRouter(
      <ApplicationDetails namespace={namespaces.konfigyr} application={applications.agentApplication}/>,
    );

    expect(getByText('AI Agent')).toBeInTheDocument();

    const uriInputs = getAllByRole('textbox').filter(
      (el) => el.getAttribute('value')?.startsWith('https://'),
    );
    expect(uriInputs).toHaveLength(2);
    expect(uriInputs[0]).toHaveValue('https://example.com/callback');
    expect(uriInputs[1]).toHaveValue('https://other.example.com/callback');
  });

  test('should render workload application details with issuer URI and claim conditions', () => {
    const { getByRole, getByText } = renderComponentWithRouter(
      <ApplicationDetails namespace={namespaces.konfigyr} application={applications.workloadApplication}/>,
    );

    expect(getByText('Workload Identity')).toBeInTheDocument();
    expect(getByRole('textbox', { name: 'Issuer URI' })).toHaveValue('https://token.actions.githubusercontent.com');
    expect(getByText('Claim conditions')).toBeInTheDocument();
    expect(getByText('sub')).toBeInTheDocument();
    expect(getByText('repo:owner/name:ref:refs/heads/main')).toBeInTheDocument();
    expect(getByText('environment')).toBeInTheDocument();
    expect(getByText('production')).toBeInTheDocument();
  });

  test('should render a composite claim condition with its operator and entries', () => {
    const { getByText } = renderComponentWithRouter(
      <ApplicationDetails
        namespace={namespaces.konfigyr}
        application={{
          ...applications.workloadApplication,
          settings: {
            type: 'workload' as const,
            issuerUri: 'https://token.actions.githubusercontent.com',
            conditions: [{
              type: 'composite' as const,
              operator: 'any' as const,
              claim: 'groups',
              conditions: [
                { type: 'value' as const, claim: 'groups', value: 'backend' },
                { type: 'pattern' as const, claim: 'groups', pattern: 'platform-.*' },
              ],
            }],
          },
        }}
      />,
    );

    expect(getByText('groups')).toBeInTheDocument();
    expect(getByText('matches any of')).toBeInTheDocument();
    expect(getByText('backend, /platform-.*/')).toBeInTheDocument();
  });

  test('should render workload application details without claim conditions when none are set', () => {
    const { getByRole, queryByText, getByText } = renderComponentWithRouter(
      <ApplicationDetails
        namespace={namespaces.konfigyr}
        application={{
          ...applications.workloadApplication,
          settings: { type: 'workload' as const, issuerUri: 'https://token.actions.githubusercontent.com', conditions: [] },
        }}
      />,
    );

    expect(getByText('Workload Identity')).toBeInTheDocument();
    expect(getByRole('textbox', { name: 'Issuer URI' })).toBeInTheDocument();
    expect(queryByText('Claim conditions')).not.toBeInTheDocument();
  });

  test('should click on the Delete application button', async () => {
    const user = userEvents.setup();
    const { getByRole, getByText } = renderComponentWithRouter(
      <ApplicationDetails namespace={namespaces.konfigyr} application={applications.konfigyr}/>,
    );

    expect(getByRole('button', { name: 'Delete application' })).toBeInTheDocument();

    await user.click(
      getByRole('button', { name: 'Delete application' }),
    );

    await waitFor(() => {
      expect(
        getByText((_, e) => e?.textContent === 'Delete konfigyr test application',
        ),
      ).toBeInTheDocument();
      expect(getByRole('button', { name: 'Yes, I am sure' })).toBeInTheDocument();
    });

    await user.click(
      getByRole('button', { name: 'Yes, I am sure' }),
    );
  });

  test('should click on the Reset application button', async () => {
    const user = userEvents.setup();
    const { getByRole, getByText } = renderComponentWithRouter(
      <ApplicationDetails namespace={namespaces.konfigyr} application={applications.konfigyr}/>,
    );

    expect(getByRole('button', { name: 'Reset application' })).toBeInTheDocument();

    await user.click(
      getByRole('button', { name: 'Reset application' }),
    );

    await waitFor(() => {
      expect(
        getByText((_, e) => e?.textContent === 'Reset konfigyr test application',
        ),
      ).toBeInTheDocument();
      expect(getByRole('button', { name: 'Yes, I am sure' })).toBeInTheDocument();
    });

    await user.click(
      getByRole('button', { name: 'Yes, I am sure' }),
    );
  });

});
