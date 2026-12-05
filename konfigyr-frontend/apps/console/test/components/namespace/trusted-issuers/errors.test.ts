import { describe, expect, test } from 'vitest';
import { HttpResponse, http } from 'msw/http';
import request from '@konfigyr/lib/http';
import { server } from '@konfigyr/test/helpers/server';
import { getBadRequestDetail, toServerFormErrors } from '@konfigyr/components/namespace/trusted-issuers/errors';

const fail = async (status: number, body: Record<string, unknown>) => {
  server.use(http.post('http://localhost/api/failure', () => HttpResponse.json(body, { status })));

  try {
    await request.post('api/failure');
  } catch (error) {
    return error;
  }

  throw new Error('The request should have failed');
};

const resolve = (pointer: string) => pointer === 'unknown' ? undefined : `fields.${pointer}`;

describe('components | namespace | trusted-issuers | errors', () => {
  test('should map the validation errors to form fields', async () => {
    const error = await fail(400, {
      status: 400,
      errors: [
        { pointer: 'name', detail: 'must not be blank' },
        { pointer: 'name', detail: 'ignored second error' },
        { pointer: 'unknown', detail: 'unresolved' },
        { detail: 'no pointer' },
      ],
    });

    expect(toServerFormErrors(error, resolve)).toEqual({ fields: { 'fields.name': 'must not be blank' } });
  });

  test('should not map errors that do not point to a field', async () => {
    expect(toServerFormErrors(await fail(400, { status: 400, detail: 'Bad request' }), resolve)).toBeUndefined();
    expect(toServerFormErrors(new Error('failure'), resolve)).toBeUndefined();
  });

  test('should return the detail of a bad request without a pointer', async () => {
    expect(getBadRequestDetail(await fail(400, { status: 400, detail: 'Invalid tenant' }))).toBe('Invalid tenant');
  });

  test('should not return the detail of other errors', async () => {
    const withPointer = await fail(400, { status: 400, detail: 'Invalid', errors: [{ pointer: 'name' }] });

    expect(getBadRequestDetail(withPointer)).toBeUndefined();
    expect(getBadRequestDetail(await fail(409, { status: 409, detail: 'Conflict' }))).toBeUndefined();
    expect(getBadRequestDetail(new Error('failure'))).toBeUndefined();
  });
});
