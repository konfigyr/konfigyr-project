import { generateSchemaUI } from '@fumadocs/json-schema/react';

import type { InfoTag, SchemaDataObjectProperty, SchemaUIGeneratedData } from '@fumadocs/json-schema/react';
import type { OpenAPIComponents } from 'fumadocs-openapi';
import type { ComponentProps } from 'react';

type Schemas = SchemaUIGeneratedData['refs'];

interface FieldProps extends SchemaDataObjectProperty {
  schemas: Schemas;
  parents?: Array<string>;
}

/**
 * Renders a schema with all of its nested fields.
 *
 * The default UI opens nested fields on click, which leaves them out of the server's HTML.
 */
export function ApiSchema({ client, ...options }: ComponentProps<OpenAPIComponents['SchemaUI']>) {
  const { $root, refs } = generateSchemaUI(options);

  if (client.as !== 'body') {
    return <Field schemas={refs} name={client.name} $type={$root} required={client.required ?? false} />;
  }

  const fields = fieldsOf(refs, $root);

  return (
    <div id={client.rootId} className="rounded-xl border bg-fd-card px-3">
      <div className="flex items-center justify-between border-b py-2 text-xs">
        {client.selector}
        <span className="font-mono text-fd-muted-foreground">{refs[$root].typeName}</span>
      </div>
      {fields.length > 0
        ? fields.map(field => <Field key={field.name} schemas={refs} parents={[$root]} {...field} />)
        : <Field schemas={refs} name={client.name} $type={$root} required={client.required ?? false} />}
    </div>
  );
}

function Field({ schemas, name, $type, required, parents = [] }: FieldProps) {
  const schema = schemas[$type];
  // a schema can refer to itself, stop at the first repetition
  const fields = parents.includes($type) ? [] : fieldsOf(schemas, $type);

  return (
    <div className="border-t py-2.5 text-sm first:border-t-0">
      <div className="flex flex-wrap items-center gap-2">
        <code>{name}</code>
        <span className="font-mono text-xs text-fd-muted-foreground">{schema.typeName}</span>
        {required && <span className="text-xs text-fd-muted-foreground">required</span>}
        {schema.deprecated && <span className="text-xs text-fd-muted-foreground">deprecated</span>}
      </div>
      {schema.description && (
        <div className="mt-1 prose-no-margin text-fd-muted-foreground">{schema.description}</div>
      )}
      {schema.infoTags && schema.infoTags.length > 0 && (
        <div className="mt-1 flex flex-wrap gap-2 text-xs text-fd-muted-foreground">
          {schema.infoTags.map((tag, index) => <Info key={index} tag={tag} />)}
        </div>
      )}
      {fields.length > 0 && (
        <details className="mt-1">
          <summary className="cursor-pointer text-xs">Fields of {name}</summary>
          <div className="ms-1 border-s ps-3">
            {fields.map(field => <Field key={field.name} schemas={schemas} parents={[...parents, $type]} {...field} />)}
          </div>
        </details>
      )}
    </div>
  );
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

function fieldsOf(schemas: Schemas, type: string): Array<SchemaDataObjectProperty> {
  const schema = schemas[type];

  switch (schema.type) {
    case 'object':
      return schema.props;
    case 'array':
      return fieldsOf(schemas, schema.item.$type);
    case 'or':
    case 'and':
      return schema.items.map(item => ({ ...item, required: false }));
    default:
      return [];
  }
}
