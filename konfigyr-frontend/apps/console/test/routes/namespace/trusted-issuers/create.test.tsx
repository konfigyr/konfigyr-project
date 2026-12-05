import { afterEach, describe, expect, test } from 'vitest';
import { cleanup } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { renderWithRouter } from '@konfigyr/test/helpers/router';

describe('routes | namespace | trusted-issuers | create', () => {
  afterEach(() => cleanup());

  test('should render the source selection step when there is no source', async () => {
    const { findByRole } = renderWithRouter('/namespace/konfigyr/trusted-issuers/create');

    expect(await findByRole('radio', { name: /microsoft azure/i })).toBeInTheDocument();
    expect(await findByRole('radio', { name: /manual setup/i })).toBeInTheDocument();
  });

  test('should keep the selected preset in the search params', async () => {
    const user = userEvent.setup();
    const { findByRole, findByLabelText } = renderWithRouter('/namespace/konfigyr/trusted-issuers/create');

    await user.click(await findByRole('radio', { name: /microsoft azure/i }));
    await user.click(await findByRole('button', { name: /continue to issuer configuration/i }));

    expect(await findByLabelText('Tenant ID')).toBeInTheDocument();
  });

  test('should render the preset form from the search params', async () => {
    const { findByLabelText } = renderWithRouter('/namespace/konfigyr/trusted-issuers/create?preset=azure');

    expect(await findByLabelText('Tenant ID')).toBeInTheDocument();
  });

  test('should render the manual form from the search params', async () => {
    const { findByLabelText } = renderWithRouter('/namespace/konfigyr/trusted-issuers/create?manual=true');

    expect(await findByLabelText('Issuer URI')).toBeInTheDocument();
  });

  test('should return to the trusted issuers after the trusted issuer is created', async () => {
    const user = userEvent.setup();
    const { findByLabelText, findByText, getByLabelText, getByRole } = renderWithRouter(
      '/namespace/konfigyr/trusted-issuers/create?manual=true',
    );

    await user.type(await findByLabelText('Name'), 'GitHub');
    await user.type(getByLabelText('Issuer URI'), 'https://issuer.example.com');
    await user.type(getByLabelText('Audience'), 'konfigyr');
    await user.click(getByRole('button', { name: /create trusted issuer/i }));

    expect(await findByText('Azure production')).toBeInTheDocument();
  });
});
