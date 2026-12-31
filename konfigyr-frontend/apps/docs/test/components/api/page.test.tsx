import { afterEach, describe, expect, test } from 'vitest';
import { cleanup, render, within } from '@testing-library/react';
import { createOpenAPI } from 'fumadocs-openapi/server';
import { ApiPage } from '@konfigyr/components/api/page';

import type { Document } from 'fumadocs-openapi';

const document = {
  openapi: '3.1.0',
  info: { title: 'Test', version: '1' },
  paths: {
    '/services': {
      get: {
        operationId: 'listServices',
        parameters: [{
          name: 'size',
          in: 'query',
          description: 'Services on a page.',
          schema: { type: 'integer', minimum: 1, maximum: 100, default: 20 },
        }],
        responses: {
          200: {
            description: 'The services.',
            content: { 'application/json': { schema: { type: 'array', items: { $ref: '#/components/schemas/Service' } } } },
          },
          404: {
            description: 'Nothing found.',
            content: { 'application/json': { schema: { type: 'object', properties: { detail: { type: 'string', description: 'What went wrong.' } } } } },
          },
        },
      },
    },
  },
  components: {
    schemas: {
      Service: {
        type: 'object',
        properties: {
          owner: {
            type: 'object',
            required: ['email'],
            properties: { email: { type: 'string', description: 'Address of the owner.' } },
          },
          parent: { $ref: '#/components/schemas/Service' },
        },
      },
    },
  },
} as unknown as Document;

const node = { $ref: '#/components/schemas/Node' };

function documentWithNode(schema: object) {
  return {
    openapi: '3.1.0',
    info: { title: 'Test', version: '1' },
    paths: {
      '/nodes': {
        get: {
          operationId: 'getNode',
          responses: { 200: { description: 'The node.', content: { 'application/json': { schema: node } } } },
        },
      },
    },
    components: { schemas: { Node: schema } },
  } as unknown as Document;
}

async function renderPage(input: Document = document) {
  const source = await createOpenAPI({ input: { test: input } }).staticSource();
  const page = source.files.find(file => file.type === 'page');

  return render(<ApiPage {...page!.data.getOpenAPIPageProps()} />);
}

describe('components | api | page', () => {
  afterEach(() => cleanup());

  test('renders the limits and the default value of a parameter', async () => {
    const { getByRole, getByText } = await renderPage();
    const parameter = getByText('Services on a page.').closest<HTMLElement>('.border-t')!;

    expect(getByRole('heading', { name: /^Query Parameters/ })).toBeInTheDocument();
    expect(parameter).toHaveTextContent('size');
    expect(parameter).toHaveTextContent('100');
    expect(parameter).toHaveTextContent('Default: 20');
  });

  test('renders nested fields without opening them', async () => {
    const { getAllByText } = await renderPage();
    const [field] = getAllByText('Address of the owner.');

    expect(field.closest('details')).not.toHaveAttribute('open');
    expect(within(field.closest('details')!).getByText('required')).toBeInTheDocument();
  });

  test('renders every response status', async () => {
    const { getByRole, getByText } = await renderPage();

    expect(getByRole('heading', { name: /^200/ })).toBeInTheDocument();
    expect(getByRole('heading', { name: /^404/ })).toBeInTheDocument();
    expect(getByText('What went wrong.')).toBeInTheDocument();
  });

  test('skips a parameter without a schema', async () => {
    const { queryByText } = await renderPage({
      openapi: '3.1.0',
      info: { title: 'Test', version: '1' },
      paths: {
        '/services': {
          get: {
            operationId: 'listServices',
            parameters: [{ name: 'size', in: 'query' }],
            responses: { 200: { description: 'The services.' } },
          },
        },
      },
    } as unknown as Document);

    expect(queryByText('size')).not.toBeInTheDocument();
  });

  test('stops at a schema that refers to itself', async () => {
    const { getByText, queryByText } = await renderPage();

    expect(getByText('parent')).toBeInTheDocument();
    expect(queryByText('Fields of parent')).not.toBeInTheDocument();
  });

  test.each([
    ['oneOf', { oneOf: [node, { type: 'null' }] }],
    ['anyOf', { anyOf: [node, { type: 'null' }] }],
    ['allOf', { allOf: [node], description: 'The next node.' }],
    ['array', { type: 'array', items: { oneOf: [node, { type: 'null' }] } }],
  ])('stops at a schema that refers to itself through %s', async (_, next) => {
    const { getAllByText } = await renderPage(documentWithNode({ type: 'object', properties: { next } }));

    expect(getAllByText('Fields of next').length).toBeLessThanOrEqual(2);
  });

  test('stops at an array that contains itself', async () => {
    const { getByRole } = await renderPage(documentWithNode({ type: 'array', items: node }));

    expect(getByRole('heading', { name: /^200/ })).toBeInTheDocument();
  });

  test('renders a nullable value without fields', async () => {
    const { getByText, queryByText } = await renderPage(documentWithNode({
      type: 'object',
      properties: { nick: { type: ['string', 'null'], description: 'Name to display.' } },
    }));

    expect(getByText('Name to display.')).toBeInTheDocument();
    expect(queryByText('Fields of nick')).not.toBeInTheDocument();
  });

  test('renders the fields and allowed values of a nullable schema', async () => {
    const { getByText } = await renderPage(documentWithNode({
      type: 'object',
      properties: {
        role: { oneOf: [{ type: 'string', enum: ['ADMIN', 'USER'] }, { type: 'null' }] },
        owner: { oneOf: [{ type: 'object', properties: { email: { type: 'string' } } }, { type: 'null' }] },
      },
    }));

    expect(getByText('"ADMIN", "USER"')).toBeInTheDocument();
    expect(getByText('Fields of owner').closest('details')).toHaveTextContent('email');
  });

  test('renders the description and allowed values of array items', async () => {
    const { getByText } = await renderPage(documentWithNode({
      type: 'object',
      properties: {
        roles: { type: 'array', items: { type: 'string', enum: ['ADMIN', 'USER'], description: 'Role of a member.' } },
      },
    }));

    expect(getByText('Role of a member.')).toBeInTheDocument();
    expect(getByText('"ADMIN", "USER"')).toBeInTheDocument();
  });
});
