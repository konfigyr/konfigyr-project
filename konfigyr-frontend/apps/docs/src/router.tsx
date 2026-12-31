import { createRouter } from '@tanstack/react-router';
import { NotFound } from '@konfigyr/components/routing/not-found';
import { routeTree } from './routeTree.gen';

export function getRouter() {
  return createRouter({
    routeTree,
    defaultNotFoundComponent: () => <NotFound />,
    defaultPreload: 'intent',
    scrollRestoration: true,
  });
}

declare module '@tanstack/react-router' {
  interface Register {
    router: ReturnType<typeof getRouter>
  }
}
