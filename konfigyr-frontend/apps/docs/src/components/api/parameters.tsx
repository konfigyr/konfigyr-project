import { Card, CardContent } from '@konfigyr/ui/components/card';
import { useComponents, useOpenAPI } from 'fumadocs-openapi';
import { useOperation } from 'fumadocs-openapi/operation';

const LABELS: Record<string, string> = {
  path: 'Path Parameters',
  query: 'Query Parameters',
  header: 'Header Parameters',
  cookie: 'Cookie Parameters',
};

/**
 * Lists the parameters of an operation, one card for each location.
 *
 * The default UI renders its own card, which can not be replaced on its own.
 */
export function ApiParameters() {
  const { resolve } = useOpenAPI().doc;
  const { method, parameters } = useOperation();
  const { CodeBlock, Heading, Markdown, SchemaUI } = useComponents();

  return parameters.map(({ in: location, items }) => (
    <section key={location}>
      <Heading id={`parameters-${location}`} depth={2}>{LABELS[location]}</Heading>
      <Card className="rounded-xl">
        <CardContent className="wrap-anywhere *:first:pt-0 *:last:pb-0">
          {items.map(param => {
            // a parameter describes its value with a schema, or with a single media type
            const media = Object.values(param.content ?? {}).at(0);
            const raw = param.schema ?? (media && resolve(media).schema);

            if (raw === undefined) {
              return null;
            }

            const schema = resolve(raw);

            return (
              <SchemaUI
                key={param.name}
                root={typeof schema === 'object' ? {
                  ...schema,
                  description: param.description ?? schema.description,
                  deprecated: (param.deprecated ?? false) || (schema.deprecated ?? false),
                } : schema}
                readOnly={method === 'get'}
                writeOnly={method !== 'get'}
                renderMarkdown={md => <Markdown md={md} />}
                renderCodeblock={props => <CodeBlock {...props} />}
                client={{
                  rootId: `parameters-${location}-${param.name}`,
                  name: param.name,
                  required: param.required ?? false,
                }}
              />
            );
          })}
        </CardContent>
      </Card>
    </section>
  ));
}
