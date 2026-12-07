import { z } from 'zod';
import { useMemo, useRef } from 'react';
import { FormattedMessage, useIntl } from 'react-intl';
import { useErrorNotification } from '@konfigyr/components/error';
import { FormControl, FormInput, useForm, useFormSubmit } from '@konfigyr/ui/components/form';
import { ConditionTypeSelect } from '@konfigyr/components/namespace/conditions/claim-conditions-field';
import { CreateTrustedIssuerLabel } from './messages';
import { getBadRequestDetail, toServerFormErrors } from './errors';
import { humanizeInputName, validatePresetInput } from './preset-input';


import type {
  ApplyTrustedIssuerPreset,
  TrustedIssuerPreset,
  TrustedIssuerPresetConditionType,
  TrustedIssuerPresetInput,
} from '@konfigyr/hooks/types';

const INPUT_POINTER = /^inputs\[(.+?)](?:\.value)?$/;

/**
 * The condition type that a claim input starts with: an exact value, unless the input only allows a pattern.
 */
const initialConditionType = (input: TrustedIssuerPresetInput): TrustedIssuerPresetConditionType => (
  input.conditionTypes.length === 0 || input.conditionTypes.includes('value') ? 'value' : input.conditionTypes[0]
);

/**
 * Creates the validation schema for the given preset, it checks every input that the preset needs.
 */
export const createPresetSchema = (preset: TrustedIssuerPreset) => z.object({
  name: z.string().trim()
    .min(3, 'Name must have at least 3 characters')
    .max(30, 'Name cannot have more than 30 characters'),
  inputs: z.record(z.string(), z.string()),
  types: z.record(z.string(), z.enum(['value', 'pattern'])),
}).superRefine((value, ctx) => {
  for (const input of preset.inputs) {
    const message = validatePresetInput(
      input.type,
      humanizeInputName(input.name),
      value.inputs[input.name] ?? '',
      value.types[input.name] ?? 'value',
    );

    if (message) {
      ctx.addIssue({ code: 'custom', message, path: ['inputs', input.name] });
    }
  }
});

/**
 * Maps the pointer of an API validation error to the name of a field in the preset form.
 */
export const resolvePresetPointer = (pointer: string): string | undefined => {
  if (pointer === 'name') {
    return pointer;
  }

  const input = INPUT_POINTER.exec(pointer);
  return input ? `inputs.${input[1]}` : undefined;
};

export function TrustedIssuerPresetForm({ preset, handleSubmit }: {
  preset: TrustedIssuerPreset;
  handleSubmit: (payload: ApplyTrustedIssuerPreset) => void | Promise<void>;
}) {
  const errorNotification = useErrorNotification();
  const pending = useRef(false);

  const schema = useMemo(() => createPresetSchema(preset), [preset]);
  const intl = useIntl();
  const inputNames = useMemo(() => preset.inputs.map(input => input.name), [preset]);

  const defaultValues = useMemo(() => ({
    name: '',
    inputs: Object.fromEntries(preset.inputs.map(input => [input.name, ''])),
    types: Object.fromEntries(
      preset.inputs
        .filter(input => input.conditionTypes.length > 0)
        .map(input => [input.name, initialConditionType(input)]),
    ),
  }), [preset]);

  const form = useForm({
    defaultValues,
    validators: {
      onSubmit: schema,
      onSubmitAsync: async ({ value }) => {
        if (pending.current) {
          return undefined;
        }

        pending.current = true;

        try {
          await handleSubmit({
            name: value.name.trim(),
            inputs: Object.fromEntries(preset.inputs.map(input => [input.name, {
              value: (value.inputs[input.name] ?? '').trim(),
              type: input.conditionTypes.length > 0 ? value.types[input.name] : undefined,
            }])),
          });
        } catch (error) {
          const mapped = toServerFormErrors(error, resolvePresetPointer);
          if (mapped) {
            return mapped;
          }

          // the API rejects an invalid preset input without pointing to it, so it is shown next to the only input
          const detail = inputNames.length === 1 ? getBadRequestDetail(error) : undefined;
          if (detail) {
            return { fields: { [`inputs.${inputNames[0]}`]: detail } };
          }

          errorNotification(error);
        } finally {
          pending.current = false;
        }

        return undefined;
      },
    },
  });

  return (
    <form.AppForm>
      <form name="trusted-issuer-preset-form" className="grid gap-4" onSubmit={useFormSubmit(form)}>
        <form.AppField name="name" children={() => (
          <FormControl
            label={<FormattedMessage
              defaultMessage="Name"
              description="Label for the trusted issuer name form field"
            />}
            description={<FormattedMessage
              defaultMessage="Enter a name to recognize this trusted issuer by."
              description="Help text for the trusted issuer name field"
            />}
            render={<FormInput />}
          />
        )} />

        {preset.inputs.map(input => (
          <div
            key={input.name}
            className={input.conditionTypes.length > 1 ? 'grid gap-2 md:grid-cols-[10rem_1fr] md:items-end' : 'grid'}
          >
            {input.conditionTypes.length > 1 && (
              <form.Field name={`types.${input.name}`}>
                {(type: any) => (
                  <ConditionTypeSelect
                    value={type.state.value}
                    options={input.conditionTypes}
                    label={intl.formatMessage({
                      defaultMessage: 'Condition type',
                      description: 'Accessible label for the select of the condition type of a preset input',
                    })}
                    onChange={(next) => type.handleChange(next)}
                  />
                )}
              </form.Field>
            )}

            <form.AppField name={`inputs.${input.name}`} children={() => (
              <FormControl
                label={humanizeInputName(input.name)}
                render={<FormInput autoComplete="off" />}
              />
            )} />
          </div>
        ))}

        <form.Submit>
          <CreateTrustedIssuerLabel />
        </form.Submit>
      </form>
    </form.AppForm>
  );
}
