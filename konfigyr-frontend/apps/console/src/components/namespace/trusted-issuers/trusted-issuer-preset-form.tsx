import { z } from 'zod';
import { useMemo, useRef } from 'react';
import { FormattedMessage } from 'react-intl';
import { useErrorNotification } from '@konfigyr/components/error';
import { FormControl, FormInput, useForm, useFormSubmit } from '@konfigyr/ui/components/form';
import { CreateTrustedIssuerLabel } from './messages';
import { getBadRequestDetail, toServerFormErrors } from './errors';
import { humanizeInputName, validatePresetInput } from './preset-input';

import type { ApplyTrustedIssuerPreset, TrustedIssuerPreset } from '@konfigyr/hooks/types';

const INPUT_POINTER = /^inputs\[(.+)]$/;

/**
 * Creates the validation schema for the given preset, it checks every input that the preset needs.
 */
export const createPresetSchema = (preset: TrustedIssuerPreset) => z.object({
  name: z.string().trim()
    .min(3, 'Name must have at least 3 characters')
    .max(30, 'Name cannot have more than 30 characters'),
  inputs: z.record(z.string(), z.string()),
}).superRefine((value, ctx) => {
  for (const [input, type] of Object.entries(preset.inputs)) {
    const message = validatePresetInput(type, humanizeInputName(input), value.inputs[input] ?? '');

    if (message) {
      ctx.addIssue({ code: 'custom', message, path: ['inputs', input] });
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
  const inputNames = useMemo(() => Object.keys(preset.inputs), [preset]);

  const defaultValues = useMemo(() => ({
    name: '',
    inputs: Object.fromEntries(inputNames.map(input => [input, ''])),
  }), [inputNames]);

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
            inputs: Object.fromEntries(inputNames.map(input => [input, (value.inputs[input] ?? '').trim()])),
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

        {inputNames.map(input => (
          <form.AppField key={input} name={`inputs.${input}`} children={() => (
            <FormControl
              label={humanizeInputName(input)}
              render={<FormInput autoComplete="off" />}
            />
          )} />
        ))}

        <form.Submit>
          <CreateTrustedIssuerLabel />
        </form.Submit>
      </form>
    </form.AppForm>
  );
}
