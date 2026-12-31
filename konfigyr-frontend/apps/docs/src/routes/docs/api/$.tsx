import { createFileRoute, notFound } from '@tanstack/react-router';
import { createServerFn } from '@tanstack/react-start';
import { DocsBody, DocsPage, DocsTitle } from 'fumadocs-ui/layouts/docs/page';
import { ApiPage } from '@konfigyr/components/api/page';
import { source } from '@konfigyr/lib/source';

export const Route = createFileRoute('/docs/api/$')({
  component: RouteComponent,
  loader: ({ params }) => loadApiPage({ data: params._splat?.split('/') ?? [] }),
});

const loadApiPage = createServerFn({ method: 'GET' })
  .validator((slugs: Array<string>) => slugs)
  .handler(({ data: slugs }) => {
    const page = source.getPage(['api', ...slugs]);

    if (page?.type !== 'openapi') {
      throw notFound();
    }

    return {
      title: page.data.title,
      props: page.data.getOpenAPIPageProps(),
    };
  });

function RouteComponent() {
  const { title, props } = Route.useLoaderData();

  return (
    <DocsPage full>
      <DocsTitle>{title}</DocsTitle>
      <DocsBody>
        <ApiPage {...props} />
      </DocsBody>
    </DocsPage>
  );
}
