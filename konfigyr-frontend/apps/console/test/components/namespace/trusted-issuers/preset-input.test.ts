import { describe, expect, test } from 'vitest';
import { humanizeInputName, validatePresetInput } from '@konfigyr/components/namespace/trusted-issuers/preset-input';

describe('components | namespace | trusted-issuers | preset input', () => {
  test.each([
    ['tenantId', 'Tenant ID'],
    ['accountUrl', 'Account url'],
    ['tenant_id', 'Tenant ID'],
    ['region', 'Region'],
  ])('should humanize the input name %s', (name, expected) => {
    expect(humanizeInputName(name)).toBe(expected);
  });

  test('should require a value', () => {
    expect(validatePresetInput('GUID', 'Tenant ID', '  ')).toBe('Tenant ID is required');
    expect(validatePresetInput('TEXT', 'Region', '')).toBe('Region is required');
  });

  test.each([
    'common',
    'organizations',
    '5f1a1d3e-7c1b-4a39-9a3e',
  ])('should reject %s as a GUID', (value) => {
    expect(validatePresetInput('GUID', 'Tenant ID', value)).toBe('Tenant ID must be a valid GUID');
  });

  test('should accept a GUID in any letter case', () => {
    expect(validatePresetInput('GUID', 'Tenant ID', '5F1A1D3E-7C1B-4A39-9A3E-0D2C8B5F6E41')).toBeUndefined();
  });

  test('should only require a value for a pattern, whatever the input type', () => {
    expect(validatePresetInput('GUID', 'Tenant ID', '5f1a.*', 'pattern')).toBeUndefined();
    expect(validatePresetInput('GUID', 'Tenant ID', ' ', 'pattern')).toBe('Tenant ID is required');
  });

  test('should only require a value for an unknown input type', () => {
    expect(validatePresetInput('SOMETHING_NEW', 'Value', 'anything')).toBeUndefined();
  });
});
