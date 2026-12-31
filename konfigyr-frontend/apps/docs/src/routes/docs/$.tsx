import { Suspense, use } from 'react';
import { createFileRoute, notFound } from '@tanstack/react-router';
import { createServerFn } from '@tanstack/react-start';
import { DocsBody, DocsDescription, DocsPage, DocsTitle } from 'fumadocs-ui/layouts/docs/page';
import { mdxComponents } from '@konfigyr/components/mdx';
import { docsClient } from '@konfigyr/lib/collections';
import { source } from '@konfigyr/lib/source';

export const Route = createFileRoute('/docs/$')({
  component: RouteComponent,
  loader: async ({ params }) => {
    const page = await loadPage({ data: params._splat?.split('/') ?? [] });
    await docsClient.getPage(page.path)?.preload();
    return page;
  },
});

const loadPage = createServerFn({ method: 'GET' })
  .validator((slugs: Array<string>) => slugs)
  .handler(({ data: slugs }) => {
    const page = source.getPage(slugs);

    if (page?.type !== 'docs') {
      throw notFound();
    }

    return {
      path: page.path,
      title: page.data.title,
      description: page.data.description,
    };
  });

function RouteComponent() {
  const page = Route.useLoaderData();

  return (
    <Suspense>
      <Guide {...page} />
    </Suspense>
  );
}

function Guide({ path, title, description }: { path: string; title: string; description?: string }) {
  const page = docsClient.getPage(path);

  if (!page) {
    throw new Error(`Unknown page: ${path}`);
  }

  const { toc } = use(page.load());
  const Content = page.body;

  return (
    <DocsPage toc={toc}>
      <DocsTitle>{title}</DocsTitle>
      <DocsDescription>{description}</DocsDescription>
      <DocsBody>
        <Content components={mdxComponents} />
      </DocsBody>
    </DocsPage>
  );
}
