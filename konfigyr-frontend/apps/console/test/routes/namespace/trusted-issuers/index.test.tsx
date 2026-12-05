import { afterEach, describe, expect, test } from 'vitest';
import { cleanup } from '@testing-library/react';
import { renderWithRouter } from '@konfigyr/test/helpers/router';

describe('routes | namespace | trusted-issuers | index', () => {
  afterEach(() => cleanup());

  test('should render the trusted issuers of the namespace', async () => {
    const { findByText } = renderWithRouter('/namespace/konfigyr/trusted-issuers');

    expect(await findByText('Azure production')).toBeInTheDocument();
  });
});
