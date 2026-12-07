const GUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

/**
 * Turns the name of a preset input, such as `tenantId`, into a label that can be shown to the admin.
 */
export const humanizeInputName = (name: string): string => {
  const words = name
    .replace(/([a-z0-9])([A-Z])/g, '$1 $2')
    .replace(/[_-]+/g, ' ')
    .trim()
    .split(/\s+/)
    .map(word => word.toLowerCase() === 'id' ? 'ID' : word.toLowerCase());

  const label = words.join(' ');
  return label.charAt(0).toUpperCase() + label.slice(1);
};

/**
 * Validates the value of a preset input in the browser. The API stays the source of truth, so values
 * of an input type that is not known here are only checked for being present. A pattern is only checked
 * for being present as well, as the API decides which regular expressions it accepts.
 *
 * @return the error message, or `undefined` when the value is valid
 */
export const validatePresetInput = (
  type: string,
  label: string,
  value: string,
  conditionType: 'value' | 'pattern' = 'value',
): string | undefined => {
  const trimmed = value.trim();

  if (!trimmed) {
    return `${label} is required`;
  }

  if (type === 'GUID' && conditionType === 'value' && !GUID_PATTERN.test(trimmed)) {
    return `${label} must be a valid GUID`;
  }

  return undefined;
};
