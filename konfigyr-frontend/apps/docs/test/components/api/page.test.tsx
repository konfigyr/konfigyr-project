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

async function renderPage() {
  const source = await createOpenAPI({ input: { test: document } }).staticSource();
  const page = source.files.find(file => file.type === 'page');

  return render(<ApiPage {...page!.data.getOpenAPIPageProps()} />);
}

describe('components | api | page', () => {
  afterEach(() => cleanup());

  test('renders the limits and the default value of a parameter', async () => {
    const { getByText } = await renderPage();
    const parameter = getByText('Services on a page.').closest<HTMLElement>('.border-t')!;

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

  test('stops at a schema that refers to itself', async () => {
    const { getByText } = await renderPage();

    expect(getByText('Fields of parent')).toBeInTheDocument();
  });
});
