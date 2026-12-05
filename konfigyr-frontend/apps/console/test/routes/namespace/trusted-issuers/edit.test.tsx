import { afterEach, describe, expect, test } from 'vitest';
import { cleanup } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { renderWithRouter } from '@konfigyr/test/helpers/router';

describe('routes | namespace | trusted-issuers | edit', () => {
  afterEach(() => cleanup());

  test('should render the form of the trusted issuer from the path', async () => {
    const { findByLabelText } = renderWithRouter('/namespace/konfigyr/trusted-issuers/azure-issuer-id');

    expect(await findByLabelText('Name')).toHaveValue('Azure production');
  });

  test('should return to the trusted issuers after the trusted issuer is updated', async () => {
    const user = userEvent.setup();
    const { findByLabelText, findByRole, findByText } = renderWithRouter(
      '/namespace/konfigyr/trusted-issuers/azure-issuer-id',
    );

    await user.type(await findByLabelText('Description'), 'Production tenant');
    await user.click(await findByRole('button', { name: /update trusted issuer/i }));

    expect(await findByText('Legacy issuer')).toBeInTheDocument();
  });
});
