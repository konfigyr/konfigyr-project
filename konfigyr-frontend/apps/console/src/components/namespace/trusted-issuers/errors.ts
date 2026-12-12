import { isHTTPError } from 'ky';

/**
 * Errors that the TanStack form accepts from an async submit validator.
 */
export interface ServerFormErrors {
  fields: Record<string, string>;
}

/**
 * Maps the validation errors of a REST API error response to the fields of a form.
 *
 * Every error pointer is resolved to a form field name by the given function. Pointers that can't
 * be resolved are ignored.
 *
 * @param error the error that was thrown by the HTTP client
 * @param resolve function that resolves the error pointer to the form field name
 * @return errors by form field name, or `undefined` when no error could be mapped to a field
 */
export function toServerFormErrors(
  error: unknown,
  resolve: (pointer: string) => string | undefined,
): ServerFormErrors | undefined {
  if (!isHTTPError(error) || !error.problem?.errors) {
    return undefined;
  }

  const fields: Record<string, string> = {};

  for (const { pointer, detail } of error.problem.errors) {
    const field = pointer ? resolve(pointer) : undefined;

    if (field && !(field in fields)) {
      fields[field] = detail ?? 'Invalid value';
    }
  }

  return Object.keys(fields).length > 0 ? { fields } : undefined;
}

/**
 * Returns the detail message of a REST API response that was rejected with a 400 status
 * and that does not point to any field, or `undefined` for any other error.
 */
export function getBadRequestDetail(error: unknown): string | undefined {
  if (isHTTPError(error) && error.response.status === 400 && !error.problem?.errors?.length) {
    return error.problem?.detail;
  }
  return undefined;
}
