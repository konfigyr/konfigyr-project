import { generateSchemaUI } from '@fumadocs/json-schema/react';
import { Badge } from '@konfigyr/ui/components/badge';
import { Card, CardContent, CardHeader } from '@konfigyr/ui/components/card';

import type { InfoTag, SchemaData, SchemaDataObjectProperty, SchemaUIGeneratedData } from '@fumadocs/json-schema/react';
import type { OpenAPIComponents } from 'fumadocs-openapi';
import type { ComponentProps, ReactNode } from 'react';

type Schemas = SchemaUIGeneratedData['refs'];
type RenderMarkdown = (md: string) => ReactNode;

interface FieldProps extends SchemaDataObjectProperty {
  schemas: Schemas;
  renderMarkdown: RenderMarkdown;
  parents?: Array<string>;
}

interface Details {
  label?: string;
  description?: ReactNode;
  infoTags: Array<InfoTag>;
}

const MAX_WRAPPERS = 10;

/**
 * Renders a schema with all of its nested fields.
 *
 * The default UI opens nested fields on click, which leaves them out of the server's HTML.
 */
export function ApiSchema({ client, renderMarkdown, ...options }: ComponentProps<OpenAPIComponents['SchemaUI']>) {
  // descriptions stay plain text here, so that they can be compared
  const { $root, refs } = generateSchemaUI({ ...options, renderMarkdown: md => md });
  const { type, details } = unwrap(refs, $root);
  const fields = fieldsOf(refs, type);
  const root = (
    <Field
      schemas={refs}
      renderMarkdown={renderMarkdown}
      name={client.name}
      $type={$root}
      required={client.required ?? false}
    />
  );

  if (client.as !== 'body') {
    return root;
  }

  return (
    <Card id={client.rootId} className="rounded-xl">
      <CardHeader className="flex items-center justify-between border-b text-xs">
        {client.selector}
        <span className="font-mono text-fd-muted-foreground">{refs[$root].typeName}</span>
      </CardHeader>
      <CardContent className="wrap-anywhere *:first:pt-0 *:last:pb-0">
        {fields.length === 0 ? root : (
          <>
            <FieldDetails details={details} renderMarkdown={renderMarkdown} />
            {fields.map(field => (
              <Field
                key={field.name}
                schemas={refs}
                renderMarkdown={renderMarkdown}
                parents={[shapeOf(refs, type)]}
                {...field}
              />
            ))}
          </>
        )}
      </CardContent>
    </Card>
  );
}

function Field({ schemas, renderMarkdown, name, $type, required, parents = [] }: FieldProps) {
  const schema = schemas[$type];
  const { type, details } = unwrap(schemas, $type);
  const shape = shapeOf(schemas, type);
  // a schema can refer to itself, stop at the first repetition
  const fields = parents.includes(shape) ? [] : fieldsOf(schemas, type);

  return (
    <div className="border-t py-3 text-sm first:border-t-0">
      <div className="flex flex-wrap items-center gap-2">
        <code>{name}</code>
        <span className="font-mono text-xs text-fd-muted-foreground">{schema.typeName}</span>
        {required && <Badge variant="outline" size="xs">required</Badge>}
        {schema.deprecated && <Badge variant="secondary" size="xs">deprecated</Badge>}
      </div>
      <FieldDetails details={details} renderMarkdown={renderMarkdown} />
      {fields.length > 0 && (
        <details className="mt-1">
          <summary className="cursor-pointer text-xs">Fields of {name}</summary>
          <div className="ms-1 border-s ps-3">
            {fields.map(field => (
              <Field
                key={field.name}
                schemas={schemas}
                renderMarkdown={renderMarkdown}
                parents={[...parents, shape]}
                {...field}
              />
            ))}
          </div>
        </details>
      )}
    </div>
  );
}

function FieldDetails({ details, renderMarkdown }: { details: Array<Details>; renderMarkdown: RenderMarkdown }) {
  return details
    .filter(({ description, infoTags }) => description || infoTags.length > 0)
    .map(({ label, description, infoTags }, index) => (
      <div key={index} className="mt-1 text-fd-muted-foreground">
        {label && <div className="text-xs font-medium">{label}</div>}
        {typeof description === 'string' && (
          <div className="prose-no-margin">{renderMarkdown(description)}</div>
        )}
        {infoTags.length > 0 && (
          <div className="mt-1 flex flex-wrap gap-2 text-xs">
            {infoTags.map((tag, position) => <Info key={position} tag={tag} />)}
          </div>
        )}
      </div>
    ));
}

function Info({ tag }: { tag: InfoTag }) {
  if ('node' in tag) {
    return tag.node;
  }

  if ('list' in tag) {
    const values = tag.list.map(item => typeof item === 'string' ? item : item.value);
    return <span>{tag.label}: <code>{values.join(', ')}</code></span>;
  }

  return <span>{tag.label}: <code>{tag.value}</code></span>;
}

/**
 * Follows arrays to their items and nullable schemas to their value.
 *
 * Returns the type inside, with the details of every schema on the way to it.
 */
function unwrap(schemas: Schemas, $type: string): { type: string; details: Array<Details> } {
  const details = [detailsOf(schemas[$type])];
  let type = $type;

  // an array can contain itself, which would never end
  for (let depth = 0; depth < MAX_WRAPPERS; depth++) {
    const schema = schemas[type];

    if (schema.type === 'array') {
      type = schema.item.$type;
      details.push({ ...detailsOf(schemas[type]), label: 'Each item' });
      continue;
    }

    const values = schema.type === 'or' ? valuesOf(schemas, schema.items) : [];

    if (values.length !== 1) {
      break;
    }

    type = values[0].$type;
    details.push(withoutInherited(detailsOf(schemas[type]), detailsOf(schema)));
  }

  return { type, details };
}

function detailsOf({ description, infoTags = [] }: SchemaData): Details {
  return { description, infoTags };
}

/** The members of a union inherit what the union itself defines. */
function withoutInherited(member: Details, union: Details): Details {
  return {
    description: member.description === union.description ? undefined : member.description,
    infoTags: member.infoTags.filter(({ id }) => !union.infoTags.some(tag => tag.id === id)),
  };
}

function valuesOf<T extends { $type: string }>(schemas: Schemas, members: Array<T>): Array<T> {
  return members.filter(({ $type }) => {
    const member = schemas[$type];
    return member.type !== 'primitive' || member.primitive !== 'null';
  });
}

function fieldsOf(schemas: Schemas, type: string): Array<SchemaDataObjectProperty> {
  const schema = schemas[type];

  switch (schema.type) {
    case 'object':
      return schema.props;
    case 'or':
    case 'and':
      return valuesOf(schemas, schema.items)
        // `type: [string, integer]` has members that only repeat the union
        .filter(({ $type }) => !$type.startsWith(`${type}_type:`) || schemas[$type].type !== 'primitive')
        .map(item => ({ ...item, required: false }));
    default:
      return [];
  }
}

/**
 * Describes a schema by its name and its fields.
 *
 * The type isn't enough to recognize a schema, it is a different one each time a union or `allOf` refers to it.
 */
function shapeOf(schemas: Schemas, type: string): string {
  const { aliasName } = schemas[type];
  const fields = fieldsOf(schemas, type).map(({ name, $type }) => [name, schemas[$type].aliasName]);

  return JSON.stringify([aliasName, fields]);
}
