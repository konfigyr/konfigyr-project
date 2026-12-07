import { useEffect } from 'react';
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

import type { ReactNode } from 'react';
import type { z } from 'zod';
import type { ClaimCondition } from '@konfigyr/hooks/types';

/**
 * The type of a claim condition row. A `value` row requires the claim to be equal to the text, a `pattern`
 * row requires it to match the text as a regular expression, and an `all` or `any` row combines the
 * entries of the row: every entry or at least one entry must be satisfied.
 */
export type ConditionType = 'value' | 'pattern' | 'all' | 'any';

/** The type of an entry of an `all` or `any` condition row. */
export type EntryType = 'value' | 'pattern';

/**
 * An entry of a condition row that combines several entries. Like a condition row, it keeps its text
 * in the `value` field and the type decides how it is sent to the API.
 */
export interface ConditionEntryFormValue {
  type: EntryType;
  value: string;
}

/**
 * Representation of a claim condition row in a form. A `value` or `pattern` row keeps its text in the
 * `value` field, an `all` or `any` row keeps its entries in the `entries` field.
 */
export interface ConditionFormValue {
  type: ConditionType;
  claim: string;
  value: string;
  entries?: Array<ConditionEntryFormValue>;
}

/** Claims that are verified by the token validators and can't be used in a condition. */
export const RESERVED_CLAIMS = ['iss', 'exp', 'nbf', 'iat'];

/** The maximum number of conditions that a workload application or a trusted issuer can have. */
export const MAX_CONDITIONS = 20;

/** The maximum number of entries that an `all` or `any` condition can combine. */
export const MAX_ENTRIES = 20;

const isComposite = (type: ConditionType): type is 'all' | 'any' => type === 'all' || type === 'any';

export const emptyEntry = (): ConditionEntryFormValue => ({ type: 'value', value: '' });

export const emptyCondition = (claim = ''): ConditionFormValue => ({ type: 'pattern', claim, value: '' });

const toEntry = (condition: ClaimCondition): ConditionEntryFormValue => (
  condition.type === 'pattern'
    ? { type: 'pattern', value: condition.pattern }
    : { type: 'value', value: condition.type === 'value' ? condition.value : '' }
);

export const toConditionFormValue = (condition: ClaimCondition): ConditionFormValue => {
  switch (condition.type) {
    case 'value':
      return { type: 'value', claim: condition.claim, value: condition.value };
    case 'pattern':
      return { type: 'pattern', claim: condition.claim, value: condition.pattern };
    default:
      return {
        type: condition.operator,
        claim: condition.claim,
        value: '',
        entries: condition.conditions.map(toEntry),
      };
  }
};

export const toClaimCondition = ({ type, claim, value, entries }: ConditionFormValue): ClaimCondition => {
  const name = claim.trim();

  if (isComposite(type)) {
    return {
      type: 'composite',
      operator: type,
      claim: name,
      conditions: (entries ?? []).map(entry => (
        entry.type === 'value'
          ? { type: 'value', claim: name, value: entry.value }
          : { type: 'pattern', claim: name, pattern: entry.value }
      )),
    };
  }

  return type === 'value'
    ? { type, claim: name, value }
    : { type, claim: name, pattern: value };
};

/**
 * Adds an issue to the validation context for every rule that is violated by the given conditions. The rules
 * are the ones that the REST API enforces for every condition, it doesn't check how many conditions are
 * required or which claims they apply to.
 *
 * @param conditions the rows of the form
 * @param ctx the validation context
 * @param name the name of the form field that holds the rows
 */
export function validateConditions(conditions: Array<ConditionFormValue>, ctx: z.RefinementCtx, name = 'conditions') {
  if (conditions.length > MAX_CONDITIONS) {
    ctx.addIssue({
      code: 'custom',
      message: `Cannot have more than ${MAX_CONDITIONS} claim conditions`,
      path: [name],
    });
  }

  conditions.forEach(({ type, claim, value, entries }, index) => {
    const claimName = claim.trim();

    if (!claimName) {
      ctx.addIssue({ code: 'custom', message: 'Claim cannot be blank', path: [name, index, 'claim'] });
    } else if (RESERVED_CLAIMS.includes(claimName)) {
      ctx.addIssue({ code: 'custom', message: `Claim '${claimName}' is reserved`, path: [name, index, 'claim'] });
    }

    if (!isComposite(type)) {
      if (!value.trim()) {
        ctx.addIssue({
          code: 'custom',
          message: type === 'value' ? 'Value cannot be blank' : 'Pattern cannot be blank',
          path: [name, index, 'value'],
        });
      }
      return;
    }

    const items = entries ?? [];

    if (items.length === 0) {
      ctx.addIssue({ code: 'custom', message: 'At least one entry is required', path: [name, index, 'entries'] });
    } else if (items.length > MAX_ENTRIES) {
      ctx.addIssue({
        code: 'custom',
        message: `Cannot have more than ${MAX_ENTRIES} entries`,
        path: [name, index, 'entries'],
      });
    }

    items.forEach((entry, entryIndex) => {
      if (!entry.value.trim()) {
        ctx.addIssue({
          code: 'custom',
          message: entry.type === 'value' ? 'Value cannot be blank' : 'Pattern cannot be blank',
          path: [name, index, 'entries', entryIndex, 'value'],
        });
      }
    });
  });
}

function normalizeFieldError(e: unknown): { message?: string } {
  if (typeof e === 'string') return { message: e };
  if (e && typeof e === 'object' && 'message' in e) return e as { message?: string };
  return {};
}

function ConditionTypeLabel({ type }: { type: ConditionType }) {
  switch (type) {
    case 'value':
      return <FormattedMessage defaultMessage="Equals" description="Label of the claim condition type that matches an exact value" />;
    case 'pattern':
      return <FormattedMessage defaultMessage="Matches pattern" description="Label of the claim condition type that matches a regular expression" />;
    case 'all':
      return <FormattedMessage defaultMessage="Matches all of" description="Label of the claim condition type that requires every entry to be satisfied" />;
    default:
      return <FormattedMessage defaultMessage="Matches any of" description="Label of the claim condition type that requires one entry to be satisfied" />;
  }
}

/**
 * Select for the type of a claim condition, it offers only the given types.
 */
export function ConditionTypeSelect({ value, options, label, onChange }: {
  value: ConditionType;
  options: ReadonlyArray<ConditionType>;
  label: string;
  onChange: (type: ConditionType) => void;
}) {
  return (
    <Select value={value} onValueChange={(next) => next && onChange(next)}>
      <SelectTrigger className="w-full" aria-label={label}>
        <SelectValue>
          {(selected: ConditionType) => <ConditionTypeLabel type={selected} />}
        </SelectValue>
      </SelectTrigger>
      <SelectContent>
        {options.map((option) => (
          <SelectItem key={option} value={option}>
            <ConditionTypeLabel type={option} />
          </SelectItem>
        ))}
      </SelectContent>
    </Select>
  );
}

/**
 * Shows the error that the API reports for a whole row. The error is cleared as soon as the row is edited,
 * as none of the inputs of the row owns it.
 */
function ConditionRowError({ form, index, row }: { form: any, index: number, row: ConditionFormValue }) {
  return (
    <form.Field name={`conditions[${index}]`}>
      {(field: any) => <ConditionRowErrorMessage field={field} row={row} />}
    </form.Field>
  );
}

function ConditionRowErrorMessage({ field, row }: { field: any, row: ConditionFormValue }) {
  const serialized = JSON.stringify(row);
  const errors = field.state.meta.errors as Array<unknown>;

  useEffect(() => {
    field.setMeta((meta: any) => (
      Object.values(meta.errorMap ?? {}).some(error => error !== undefined) ? { ...meta, errorMap: {} } : meta
    ));
    // the error is cleared when the row changes, not when the error itself arrives
  }, [serialized]);

  return <FieldError errors={errors.map(normalizeFieldError)} />;
}

function ConditionEntries({ form, index, entries }: {
  form: any,
  index: number,
  entries: Array<ConditionEntryFormValue>,
}) {
  const intl = useIntl();

  return (
    <form.Field name={`conditions[${index}].entries`} mode="array">
      {(field: any) => (
        <Field className="gap-2 md:pl-4">
          {entries.map((entry, entryIndex) => (
            <div
              key={entryIndex}
              role="group"
              className="grid gap-2 md:grid-cols-[10rem_1fr_auto] md:items-start"
            >
              <form.Field name={`conditions[${index}].entries[${entryIndex}].type`}>
                {(type: any) => (
                  <Field>
                    <ConditionTypeSelect
                      value={type.state.value as ConditionType}
                      options={['value', 'pattern']}
                      label={intl.formatMessage({
                        defaultMessage: 'Entry type',
                        description: 'Accessible label for the type select of an entry of a claim condition',
                      })}
                      onChange={(next) => type.handleChange(next)}
                    />
                  </Field>
                )}
              </form.Field>

              <form.Field name={`conditions[${index}].entries[${entryIndex}].value`}>
                {(value: any) => (
                  <Field>
                    <Input
                      value={value.state.value as string}
                      placeholder={entry.type === 'value' ? 'backend' : 'platform-.*'}
                      aria-label={intl.formatMessage({
                        defaultMessage: 'Entry value or pattern',
                        description: 'Accessible label for the value input of an entry of a claim condition',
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
                  defaultMessage: 'Remove entry',
                  description: 'Accessible label for the button that removes an entry of a claim condition',
                })}
                onClick={() => field.removeValue(entryIndex)}
              >
                <Trash2 size="1rem" />
              </Button>
            </div>
          ))}

          <FieldError errors={field.state.meta.errors.map(normalizeFieldError)} />

          <Button
            type="button"
            variant="outline"
            size="sm"
            className="w-fit"
            onClick={() => field.pushValue(emptyEntry())}
          >
            <Plus size="1rem" />
            <FormattedMessage
              defaultMessage="Add entry"
              description="Button label to add an entry to a claim condition that combines several entries"
            />
          </Button>
        </Field>
      )}
    </form.Field>
  );
}

/**
 * Editor for the claim conditions of a workload application or of a trusted issuer. It expects the
 * TanStack form instance, the array field that holds the rows, named `conditions`, and the current rows.
 * It enforces no rule about which claims the conditions must have, that is up to the form that uses it.
 */
export function ClaimConditionsField({ form, field, conditions, legend, description, emptyMessage }: {
  form: any,
  field: { pushValue: (value: ConditionFormValue) => void, removeValue: (index: number) => void, state: { meta: { errors: Array<unknown> } } },
  conditions: Array<ConditionFormValue>,
  legend: ReactNode,
  description: ReactNode,
  emptyMessage: ReactNode,
}) {
  const intl = useIntl();

  return (
    <FieldSet>
      <FieldLegend variant="label">{legend}</FieldLegend>
      <FieldDescription>{description}</FieldDescription>
      <FieldGroup className="gap-3">
        {conditions.length === 0 && (
          <FieldDescription className="italic">{emptyMessage}</FieldDescription>
        )}

        {conditions.map((_, index) => (
          <form.Subscribe key={index} selector={(state: any) => state.values.conditions?.[index] as ConditionFormValue | undefined}>
            {(row: ConditionFormValue | undefined) => {
              const condition = row ?? conditions[index];

              return (
                <div className="grid gap-2">
                  <div role="group" className="grid gap-2 md:grid-cols-[1fr_10rem_2fr_auto] md:items-start">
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
                          <ConditionTypeSelect
                            value={type.state.value as ConditionType}
                            options={['value', 'pattern', 'all', 'any']}
                            label={intl.formatMessage({
                              defaultMessage: 'Condition type',
                              description: 'Accessible label for the type select of a claim condition',
                            })}
                            onChange={(next) => {
                              type.handleChange(next);

                              if (isComposite(next) && !condition.entries?.length) {
                                form.setFieldValue(`conditions[${index}].entries`, [emptyEntry()]);
                              }
                            }}
                          />
                        </Field>
                      )}
                    </form.Field>

                    {isComposite(condition.type) ? (
                      <div aria-hidden className="hidden md:block" />
                    ) : (
                      <form.Field name={`conditions[${index}].value`}>
                        {(value: any) => (
                          <Field>
                            <Input
                              value={value.state.value as string}
                              placeholder={condition.type === 'value' ? 'repo:owner/name' : 'repo:owner/.*'}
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
                    )}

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

                  {isComposite(condition.type) && (
                    <ConditionEntries form={form} index={index} entries={condition.entries ?? []} />
                  )}

                  <ConditionRowError form={form} index={index} row={condition} />
                </div>
              );
            }}
          </form.Subscribe>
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
