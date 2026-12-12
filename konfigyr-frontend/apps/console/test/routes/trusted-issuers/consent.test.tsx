import { afterEach, describe, expect, test } from 'vitest';
import { cleanup, waitFor } from '@testing-library/react';
import { renderWithRouter } from '@konfigyr/test/helpers/router';

const TENANT = '5f1a1d3e-7c1b-4a39-9a3e-0d2c8b5f6e41';

describe('routes | trusted-issuers | presets | consent', () => {
  afterEach(() => cleanup());

  test('should return to the trusted issuers of the namespace after the consent', async () => {
    const { router } = renderWithRouter(`/trusted-issuers/presets/azure/consent?state=konfigyr-state&tenant=${TENANT}`);

    await waitFor(() => expect(router.state.location.pathname).toBe('/namespace/konfigyr/trusted-issuers'));
  });

  test('should explain a declined consent', async () => {
    const { findByText } = renderWithRouter('/trusted-issuers/presets/azure/consent?state=konfigyr-state&error=access_denied');

    expect(await findByText('Access was not granted')).toBeInTheDocument();
  });
});
