import { useComponents } from 'fumadocs-openapi';
import { useOperation } from 'fumadocs-openapi/operation';

/**
 * Lists all responses of an operation below each other.
 *
 * The default UI renders only the selected status, which leaves the others out of the server's HTML.
 */
export function ApiResponses() {
  const { responses } = useOperation();
  const { CodeBlock, Heading, Markdown, SchemaUI } = useComponents();

  return (
    <section className="mt-10">
      <Heading id="responses" depth={2}>Responses</Heading>
      {responses.map(({ status, response, content }) => (
        <div key={status} className="mt-6">
          <Heading id={`response-${status}`} depth={3}>{status}</Heading>
          {response.description && <Markdown md={response.description} />}
          {Object.entries(content).map(([mediaType, { schema }]) => schema && (
            <SchemaUI
              key={mediaType}
              root={schema}
              readOnly
              renderMarkdown={md => <Markdown md={md} />}
              renderCodeblock={props => <CodeBlock {...props} />}
              client={{
                rootId: `response-${status}-body`,
                name: 'response',
                as: 'body',
                selector: <code>{mediaType}</code>,
              }}
            />
          ))}
        </div>
      ))}
    </section>
  );
}
