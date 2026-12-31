import { RouterContextProvider, createMemoryHistory, createRouter } from '@tanstack/react-router';
import { render } from '@testing-library/react';
import { routeTree } from '@konfigyr/routeTree.gen';

import type { ReactNode } from 'react';

export function renderComponentWithRouter(ui: ReactNode) {
  const router = createRouter({
    routeTree,
    history: createMemoryHistory(),
    defaultPreload: false,
  });

  return render(
    <RouterContextProvider router={router}>{ui}</RouterContextProvider>,
  );
}
