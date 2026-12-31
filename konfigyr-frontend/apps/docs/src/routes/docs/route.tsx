import { Outlet, createFileRoute } from '@tanstack/react-router';
import { createServerFn } from '@tanstack/react-start';
import { useFumadocsLoader } from 'fumadocs-core/source/client';
import { DocsLayout } from 'fumadocs-ui/layouts/docs';
import { layoutOptions } from '@konfigyr/lib/layout';
import { source } from '@konfigyr/lib/source';

export const Route = createFileRoute('/docs')({
  component: RouteComponent,
  loader: () => loadPageTree(),
  // the page tree is the same for every page
  staleTime: Infinity,
});

const loadPageTree = createServerFn({ method: 'GET' })
  .handler(async () => ({
    pageTree: await source.serializePageTree(source.getPageTree()),
  }));

function RouteComponent() {
  const { pageTree } = useFumadocsLoader(Route.useLoaderData());

  return (
    <DocsLayout {...layoutOptions} tree={pageTree}>
      <Outlet />
    </DocsLayout>
  );
}
