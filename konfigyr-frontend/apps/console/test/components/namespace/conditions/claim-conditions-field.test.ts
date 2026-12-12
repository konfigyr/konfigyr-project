import { describe, expect, test } from 'vitest';
import { z } from 'zod';
import {
  emptyCondition,
  toClaimCondition,
  toConditionFormValue,
  validateConditions,
} from '@konfigyr/components/namespace/conditions/claim-conditions-field';

import type { ConditionFormValue } from '@konfigyr/components/namespace/conditions/claim-conditions-field';
import type { ClaimCondition } from '@konfigyr/hooks/types';

const schema = z.object({
  conditions: z.array(z.object({
    type: z.enum(['value', 'pattern', 'all', 'any']),
    claim: z.string(),
    value: z.string(),
    entries: z.array(z.object({ type: z.enum(['value', 'pattern']), value: z.string() })).optional(),
  })),
}).superRefine((data, ctx) => validateConditions(data.conditions, ctx));

const paths = (conditions: Array<ConditionFormValue>) => {
  const result = schema.safeParse({ conditions });
  return result.success ? [] : result.error.issues.map(issue => issue.path.join('.'));
};

describe('components | namespace | conditions | claim conditions', () => {
  test.each<ClaimCondition>([
    { type: 'value', claim: 'tid', value: 'abc' },
    { type: 'pattern', claim: 'sub', pattern: 'repo:acme/.*' },
    {
      type: 'composite',
      operator: 'any',
      claim: 'groups',
      conditions: [
        { type: 'value', claim: 'groups', value: 'backend' },
        { type: 'pattern', claim: 'groups', pattern: 'platform-.*' },
      ],
    },
  ])('should convert the $type condition to a form row and back', (condition) => {
    expect(toClaimCondition(toConditionFormValue(condition))).toEqual(condition);
  });

  test('should represent a composite condition by its operator and entries', () => {
    expect(toConditionFormValue({
      type: 'composite',
      operator: 'all',
      claim: 'groups',
      conditions: [{ type: 'value', claim: 'groups', value: 'backend' }],
    })).toEqual({
      type: 'all',
      claim: 'groups',
      value: '',
      entries: [{ type: 'value', value: 'backend' }],
    });
  });

  test('should trim the claim of a row and apply it to every entry', () => {
    expect(toClaimCondition({
      type: 'all',
      claim: ' groups ',
      value: '',
      entries: [{ type: 'value', value: 'a' }, { type: 'pattern', value: 'b.*' }],
    })).toEqual({
      type: 'composite',
      operator: 'all',
      claim: 'groups',
      conditions: [
        { type: 'value', claim: 'groups', value: 'a' },
        { type: 'pattern', claim: 'groups', pattern: 'b.*' },
      ],
    });
  });

  test('should start with an empty pattern row', () => {
    expect(emptyCondition('sub')).toEqual({ type: 'pattern', claim: 'sub', value: '' });
  });

  test('should accept valid rows', () => {
    expect(paths([
      { type: 'value', claim: 'tid', value: 'abc' },
      { type: 'value', claim: 'tid', value: 'def' },
      { type: 'all', claim: 'groups', value: '', entries: [{ type: 'value', value: 'a' }] },
    ])).toEqual([]);
  });

  test('should reject a blank or reserved claim and a blank value', () => {
    expect(paths([{ type: 'value', claim: ' ', value: 'a' }])).toEqual(['conditions.0.claim']);
    expect(paths([{ type: 'pattern', claim: 'iat', value: 'a' }])).toEqual(['conditions.0.claim']);
    expect(paths([{ type: 'value', claim: 'groups', value: ' ' }])).toEqual(['conditions.0.value']);
  });

  test('should require entries for a row that combines them and reject blank ones', () => {
    expect(paths([{ type: 'any', claim: 'groups', value: '' }])).toEqual(['conditions.0.entries']);
    expect(paths([{ type: 'all', claim: 'groups', value: '', entries: [{ type: 'pattern', value: '' }] }]))
      .toEqual(['conditions.0.entries.0.value']);
  });

  test('should limit the number of rows and entries', () => {
    expect(paths(Array.from({ length: 21 }, (_, i) => ({ type: 'value' as const, claim: `c${i}`, value: 'a' }))))
      .toEqual(['conditions']);
    expect(paths([{
      type: 'all',
      claim: 'groups',
      value: '',
      entries: Array.from({ length: 21 }, (_, i) => ({ type: 'value' as const, value: `v${i}` })),
    }])).toEqual(['conditions.0.entries']);
  });
});
