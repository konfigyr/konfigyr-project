import { Plus, Trash2 } from 'lucide-react';
import { FormattedMessage, useIntl } from 'react-intl';
import { Button } from '@konfigyr/ui/components/button';
import {
  Field,
  FieldDescription,
  FieldError,
  FieldGroup,
  FieldLegend,
  FieldSet,
} from '@konfigyr/ui/components/field';
import { Input } from '@konfigyr/ui/components/input';
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from '@konfigyr/ui/components/select';

import type { z } from 'zod';
import type { ClaimCondition } from '@konfigyr/hooks/types';

export type ConditionType = ClaimCondition['type'];

/**
 * Representation of a claim condition row in the application form. Both condition types
 * keep their text in the `value` field, the type decides how it is sent to the API.
 */
export interface ConditionFormValue {
  type: ConditionType;
  claim: string;
  value: string;
}

/** Claims that are verified by the token validators and can't be used in a condition. */
export const RESERVED_CLAIMS = ['iss', 'exp', 'nbf', 'iat'];

/** The claim that every workload application must have a condition for. */
export const SUBJECT_CLAIM = 'sub';

/** The maximum number of conditions that a workload application can have. */
export const MAX_CONDITIONS = 20;

export const emptyCondition = (claim = ''): ConditionFormValue => ({ type: 'pattern', claim, value: '' });

export const toConditionFormValue = (condition: ClaimCondition): ConditionFormValue => (
  condition.type === 'value'
    ? { type: 'value', claim: condition.claim, value: condition.value }
    : { type: 'pattern', claim: condition.claim, value: condition.pattern }
);

export const toClaimCondition = ({ type, claim, value }: ConditionFormValue): ClaimCondition => (
  type === 'value'
    ? { type, claim: claim.trim(), value }
    : { type, claim: claim.trim(), pattern: value }
);

/**
 * Adds an issue to the validation context for every condition rule that is violated. The rules
 * are the ones that the REST API enforces for workload applications.
 */
export function validateConditions(conditions: Array<ConditionFormValue>, ctx: z.RefinementCtx) {
  const claims = new Set<string>();

  if (conditions.length === 0) {
    ctx.addIssue({ code: 'custom', message: 'At least one claim condition is required', path: ['conditions'] });
    return;
  }

  if (conditions.length > MAX_CONDITIONS) {
    ctx.addIssue({
      code: 'custom',
      message: `Cannot have more than ${MAX_CONDITIONS} claim conditions`,
      path: ['conditions'],
    });
  }

  conditions.forEach(({ type, claim, value }, index) => {
    const name = claim.trim();

    if (!name) {
      ctx.addIssue({ code: 'custom', message: 'Claim cannot be blank', path: ['conditions', index, 'claim'] });
    } else if (RESERVED_CLAIMS.includes(name)) {
      ctx.addIssue({ code: 'custom', message: `Claim '${name}' is reserved`, path: ['conditions', index, 'claim'] });
    } else if (claims.has(name)) {
      ctx.addIssue({ code: 'custom', message: 'Claim is already used by another condition', path: ['conditions', index, 'claim'] });
    }
    claims.add(name);

    if (!value.trim()) {
      ctx.addIssue({
        code: 'custom',
        message: type === 'value' ? 'Value cannot be blank' : 'Pattern cannot be blank',
        path: ['conditions', index, 'value'],
      });
    }
  });

  if (!claims.has(SUBJECT_CLAIM)) {
    ctx.addIssue({
      code: 'custom',
      message: `A condition for the '${SUBJECT_CLAIM}' claim is required`,
      path: ['conditions'],
    });
  }
}

function normalizeFieldError(e: unknown): { message?: string } {
  if (typeof e === 'string') return { message: e };
  if (e && typeof e === 'object' && 'message' in e) return e as { message?: string };
  return {};
}

function ConditionTypeLabel({ type }: { type: ConditionType }) {
  return type === 'value'
    ? <FormattedMessage defaultMessage="Equals" description="Label of the claim condition type that matches an exact value" />
    : <FormattedMessage defaultMessage="Matches pattern" description="Label of the claim condition type that matches a regular expression" />;
}

/**
 * Editor for the claim conditions of a workload application. It expects the TanStack form
 * instance, the array field that holds the conditions and the current rows.
 */
export function ApplicationConditionsField({ form, field, conditions }: {
  form: any,
  field: { pushValue: (value: ConditionFormValue) => void, removeValue: (index: number) => void, state: { meta: { errors: Array<unknown> } } },
  conditions: Array<ConditionFormValue>,
}) {
  const intl = useIntl();

  return (
    <FieldSet>
      <FieldLegend variant="label">
        <FormattedMessage
          defaultMessage="Claim conditions"
          description="Label for the claim conditions field group of a workload application"
        />
      </FieldLegend>
      <FieldDescription>
        <FormattedMessage
          defaultMessage="All conditions must be satisfied by the claims of the incoming token. A condition for the sub claim is required."
          description="Help text for the claim conditions field of a workload application"
        />
      </FieldDescription>
      <FieldGroup className="gap-3">
        {conditions.length === 0 && (
          <FieldDescription className="italic">
            <FormattedMessage
              defaultMessage="No claim conditions defined yet. A workload application requires at least one condition, including one for the sub claim."
              description="Empty state shown in the claim conditions field when no conditions have been added"
            />
          </FieldDescription>
        )}

        {conditions.map((_, index) => (
          <div key={index} role="group" className="grid gap-2 md:grid-cols-[1fr_10rem_2fr_auto] md:items-start">
            <form.Field name={`conditions[${index}].claim`}>
              {(claim: any) => (
                <Field>
                  <Input
                    value={claim.state.value as string}
                    placeholder="sub"
                    aria-label={intl.formatMessage({
                      defaultMessage: 'Claim',
                      description: 'Accessible label for the claim name input of a claim condition',
                    })}
                    aria-invalid={!claim.state.meta.isValid}
                    onChange={(e) => claim.handleChange(e.target.value)}
                    onBlur={() => claim.handleBlur()}
                  />
                  <FieldError errors={claim.state.meta.errors.map(normalizeFieldError)} />
                </Field>
              )}
            </form.Field>

            <form.Field name={`conditions[${index}].type`}>
              {(type: any) => (
                <Field>
                  <Select
                    value={type.state.value as ConditionType}
                    onValueChange={(next) => next && type.handleChange(next)}
                  >
                    <SelectTrigger
                      className="w-full"
                      aria-label={intl.formatMessage({
                        defaultMessage: 'Condition type',
                        description: 'Accessible label for the type select of a claim condition',
                      })}
                    >
                      <SelectValue>
                        {(selected: ConditionType) => <ConditionTypeLabel type={selected} />}
                      </SelectValue>
                    </SelectTrigger>
                    <SelectContent>
                      {(['value', 'pattern'] as const).map((option) => (
                        <SelectItem key={option} value={option}>
                          <ConditionTypeLabel type={option} />
                        </SelectItem>
                      ))}
                    </SelectContent>
                  </Select>
                </Field>
              )}
            </form.Field>

            <form.Field name={`conditions[${index}].value`}>
              {(value: any) => (
                <Field>
                  <Input
                    value={value.state.value as string}
                    placeholder={conditions[index]?.type === 'value' ? 'repo:owner/name' : 'repo:owner/.*'}
                    aria-label={intl.formatMessage({
                      defaultMessage: 'Value or pattern',
                      description: 'Accessible label for the value input of a claim condition',
                    })}
                    aria-invalid={!value.state.meta.isValid}
                    onChange={(e) => value.handleChange(e.target.value)}
                    onBlur={() => value.handleBlur()}
                  />
                  <FieldError errors={value.state.meta.errors.map(normalizeFieldError)} />
                </Field>
              )}
            </form.Field>

            <Button
              type="button"
              variant="ghost"
              size="icon"
              aria-label={intl.formatMessage({
                defaultMessage: 'Remove claim condition',
                description: 'Accessible label for the button that removes a claim condition row',
              })}
              onClick={() => field.removeValue(index)}
            >
              <Trash2 size="1rem" />
            </Button>
          </div>
        ))}

        <FieldError errors={field.state.meta.errors.map(normalizeFieldError)} />
      </FieldGroup>
      <Button
        type="button"
        variant="outline"
        size="sm"
        className="w-fit"
        onClick={() => field.pushValue(emptyCondition())}
      >
        <Plus size="1rem" />
        <FormattedMessage
          defaultMessage="Add condition"
          description="Button label to add a new claim condition row"
        />
      </Button>
    </FieldSet>
  );
}
