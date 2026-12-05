import { z } from 'zod';
import { useRef } from 'react';
import { Plus, Trash2 } from 'lucide-react';
import { FormattedMessage, useIntl } from 'react-intl';
import { useErrorNotification } from '@konfigyr/components/error';
import { RESERVED_CLAIMS } from '@konfigyr/components/namespace/applications/application-conditions-field';
import { issuerUriSchema } from '@konfigyr/components/namespace/applications/application-form';
import { Button } from '@konfigyr/ui/components/button';
import { Checkbox } from '@konfigyr/ui/components/checkbox';
import {
  Field,
  FieldDescription,
  FieldError,
  FieldGroup,
  FieldLegend,
  FieldSeparator,
  FieldSet,
} from '@konfigyr/ui/components/field';
import {
  FormControl,
  FormInput,
  FormTextarea,
  useForm,
  useFormSubmit,
} from '@konfigyr/ui/components/form';
import { Input } from '@konfigyr/ui/components/input';
import { Label } from '@konfigyr/ui/components/label';
import { CreateTrustedIssuerLabel, UpdateTrustedIssuerLabel } from './messages';
import { toServerFormErrors } from './errors';

import type { ReactNode } from 'react';
import type { CreateTrustedIssuer, SignatureAlgorithm, TrustedIssuer } from '@konfigyr/hooks/types';

export const SIGNATURE_ALGORITHMS: Array<SignatureAlgorithm> = [
  'RS256', 'RS384', 'RS512', 'PS256', 'PS384', 'PS512', 'ES256', 'ES384', 'ES512',
];

export const MAX_AUDIENCES = 10;
export const MAX_CLAIMS = 20;
export const MAX_CLAIM_VALUES = 20;
export const MAX_TOKEN_AGE_MINUTES = 24 * 60;

/**
 * Representation of a custom claim row in the form. The expected values are entered
 * as a comma separated text.
 */
export interface ClaimFormValue {
  name: string;
  values: string;
}

export interface TrustedIssuerFormValues {
  name: string;
  description: string;
  issuerUri: string;
  jwksUri: string;
  audiences: Array<string>;
  algorithms: Array<SignatureAlgorithm>;
  maxTokenAgeMinutes: string;
  claims: Array<ClaimFormValue>;
}

export const emptyClaim = (): ClaimFormValue => ({ name: '', values: '' });

export const splitClaimValues = (values: string): Array<string> => (
  values.split(',').map(value => value.trim()).filter(value => value !== '')
);

const defaultValues: TrustedIssuerFormValues = {
  name: '',
  description: '',
  issuerUri: '',
  jwksUri: '',
  audiences: [''],
  algorithms: ['RS256'],
  maxTokenAgeMinutes: '',
  claims: [],
};

const DURATION_PATTERN = /^PT(?:(\d+)H)?(?:(\d+)M)?(?:(\d+(?:\.\d+)?)S)?$/;

/**
 * Converts the ISO-8601 duration of the API, such as `PT90M` or `PT24H`, to a whole number of minutes.
 * A part of a minute is rounded up, so that a limit is never made longer than it was.
 *
 * @return the minutes as text, or an empty text for no duration or for one that can't be read
 */
export const durationToMinutes = (duration?: string | null): string => {
  const match = duration ? DURATION_PATTERN.exec(duration) : null;

  if (!match) {
    return '';
  }

  const [hours, minutes, seconds] = [match[1], match[2], match[3]].map(part => Number(part || 0));
  const total = hours * 3600 + minutes * 60 + seconds;
  return total > 0 ? String(Math.ceil(total / 60)) : '';
};

/**
 * Converts a stored trusted issuer to the values of the form. The expected values of every claim are joined
 * in the order that they are stored.
 */
export const toFormValues = (issuer: TrustedIssuer): TrustedIssuerFormValues => ({
  name: issuer.name,
  description: issuer.description ?? '',
  issuerUri: issuer.issuerUri,
  jwksUri: issuer.jwksUri ?? '',
  audiences: issuer.allowedAudiences.length > 0 ? issuer.allowedAudiences : [''],
  algorithms: issuer.allowedAlgorithms,
  maxTokenAgeMinutes: durationToMinutes(issuer.maxTokenAge),
  claims: Object.entries(issuer.customClaims).map(([name, values]) => ({ name, values: values.join(', ') })),
});

const jwksUriSchema = z.string().superRefine((value, ctx) => {
  if (value.trim() === '') {
    return;
  }

  try {
    if (new URL(value).protocol !== 'https:') {
      ctx.addIssue({ code: 'custom', message: 'Key URL must use https://' });
    }
  } catch {
    ctx.addIssue({ code: 'custom', message: 'Key URL must be a valid URL' });
  }
});

export const trustedIssuerSchema = z.object({
  name: z.string().trim()
    .min(3, 'Name must have at least 3 characters')
    .max(30, 'Name cannot have more than 30 characters'),
  description: z.string().max(255, 'Description cannot have more than 255 characters'),
  issuerUri: issuerUriSchema,
  jwksUri: jwksUriSchema,
  audiences: z.array(z.string()).superRefine((audiences, ctx) => {
    if (audiences.length === 0) {
      ctx.addIssue({ code: 'custom', message: 'At least one audience is required', path: [] });
    }

    if (audiences.length > MAX_AUDIENCES) {
      ctx.addIssue({ code: 'custom', message: `Cannot have more than ${MAX_AUDIENCES} audiences`, path: [] });
    }

    audiences.forEach((audience, index) => {
      if (audience.trim() === '') {
        ctx.addIssue({ code: 'custom', message: 'Audience cannot be blank', path: [index] });
      }
    });
  }),
  algorithms: z.array(z.enum(SIGNATURE_ALGORITHMS)).min(1, 'Select at least one signature algorithm'),
  maxTokenAgeMinutes: z.string().superRefine((value, ctx) => {
    if (value.trim() === '') {
      return;
    }

    const minutes = Number(value);

    if (!/^\d+$/.test(value.trim()) || minutes < 1 || minutes > MAX_TOKEN_AGE_MINUTES) {
      ctx.addIssue({
        code: 'custom',
        message: `Maximum token age must be a whole number of minutes between 1 and ${MAX_TOKEN_AGE_MINUTES}`,
      });
    }
  }),
  claims: z.array(z.object({ name: z.string(), values: z.string() })).superRefine((claims, ctx) => {
    if (claims.length > MAX_CLAIMS) {
      ctx.addIssue({ code: 'custom', message: `Cannot have more than ${MAX_CLAIMS} custom claims`, path: [] });
    }

    const seen = new Set<string>();

    claims.forEach(({ name, values }, index) => {
      const claim = name.trim();

      if (claim === '') {
        ctx.addIssue({ code: 'custom', message: 'Claim cannot be blank', path: [index, 'name'] });
      } else if (RESERVED_CLAIMS.includes(claim)) {
        ctx.addIssue({ code: 'custom', message: `Claim '${claim}' is reserved`, path: [index, 'name'] });
      } else if (seen.has(claim)) {
        ctx.addIssue({ code: 'custom', message: 'Claim is already used by another row', path: [index, 'name'] });
      }

      seen.add(claim);

      const expected = splitClaimValues(values);

      if (expected.length === 0) {
        ctx.addIssue({ code: 'custom', message: 'At least one value is required', path: [index, 'values'] });
      } else if (expected.length > MAX_CLAIM_VALUES) {
        ctx.addIssue({
          code: 'custom',
          message: `Cannot have more than ${MAX_CLAIM_VALUES} values`,
          path: [index, 'values'],
        });
      }
    });
  }),
});

export const toCreateTrustedIssuer = (value: TrustedIssuerFormValues): CreateTrustedIssuer => {
  const description = value.description.trim();
  const jwksUri = value.jwksUri.trim();
  const maxTokenAge = value.maxTokenAgeMinutes.trim();

  return {
    name: value.name.trim(),
    description: description || undefined,
    issuerUri: value.issuerUri.trim(),
    jwksUri: jwksUri || undefined,
    allowedAudiences: value.audiences.map(audience => audience.trim()),
    allowedAlgorithms: value.algorithms,
    maxTokenAge: maxTokenAge ? `PT${Number(maxTokenAge)}M` : undefined,
    customClaims: value.claims.length > 0
      ? Object.fromEntries(value.claims.map(claim => [claim.name.trim(), splitClaimValues(claim.values)]))
      : undefined,
  };
};

const CLAIM_POINTER = /^customClaims\[(.+?)](\[])?$/;
const AUDIENCE_POINTER = /^allowedAudiences(\[\d+])?$/;

/**
 * Maps the pointer of an API validation error to the name of a field in the trusted issuer form.
 * A claim is found by its name, so the error is shown next to the row that holds it.
 */
export const resolveTrustedIssuerPointer = (
  pointer: string,
  value: Pick<TrustedIssuerFormValues, 'claims'>,
): string | undefined => {
  if (['name', 'description', 'issuerUri', 'jwksUri'].includes(pointer)) {
    return pointer;
  }

  if (pointer === 'maxTokenAge') {
    return 'maxTokenAgeMinutes';
  }

  if (pointer.startsWith('allowedAlgorithms')) {
    return 'algorithms';
  }

  const audience = AUDIENCE_POINTER.exec(pointer);
  if (audience) {
    return audience[1] ? `audiences${audience[1]}` : 'audiences';
  }

  if (pointer === 'customClaims') {
    return 'claims';
  }

  const claim = CLAIM_POINTER.exec(pointer);
  if (claim) {
    const index = value.claims.findIndex(it => it.name.trim() === claim[1]);

    if (index < 0) {
      return 'claims';
    }

    return `claims[${index}].${claim[2] ? 'values' : 'name'}`;
  }

  return undefined;
};

function normalizeFieldError(e: unknown): { message?: string } {
  if (typeof e === 'string') return { message: e };
  if (e && typeof e === 'object' && 'message' in e) return e as { message?: string };
  return {};
}

function FormSection({ title, description, children }: {
  title: ReactNode;
  description: ReactNode;
  children: ReactNode;
}) {
  return (
    <FieldSet className="gap-5">
      <div className="grid gap-1.5">
        <FieldLegend className="mb-0 text-lg font-semibold">{title}</FieldLegend>
        <FieldDescription>{description}</FieldDescription>
      </div>
      <div className="grid gap-6">
        {children}
      </div>
    </FieldSet>
  );
}

function AudiencesField({ form, field }: { form: any, field: any }) {
  const intl = useIntl();
  const audiences = field.state.value as Array<string>;

  return (
    <FieldSet>
      <FieldLegend variant="label">
        <FormattedMessage
          defaultMessage="Audiences"
          description="Label for the trusted issuer audiences field group"
        />
      </FieldLegend>
      <FieldDescription>
        <FormattedMessage
          defaultMessage="A token is only accepted when its aud claim contains one of these values."
          description="Help text for the trusted issuer audiences field"
        />
      </FieldDescription>
      <FieldGroup className="gap-2">
        {audiences.map((_, index) => (
          <form.Field key={index} name={`audiences[${index}]`}>
            {(audience: any) => (
              <Field>
                <div className="flex gap-2">
                  <Input
                    value={audience.state.value as string}
                    aria-label={intl.formatMessage({
                      defaultMessage: 'Audience',
                      description: 'Accessible label for an audience input of a trusted issuer',
                    })}
                    aria-invalid={!audience.state.meta.isValid}
                    onChange={(e) => audience.handleChange(e.target.value)}
                    onBlur={() => audience.handleBlur()}
                  />
                  <Button
                    type="button"
                    variant="ghost"
                    size="icon"
                    aria-label={intl.formatMessage({
                      defaultMessage: 'Remove audience',
                      description: 'Accessible label for the button that removes an audience row',
                    })}
                    onClick={() => field.removeValue(index)}
                  >
                    <Trash2 size="1rem" />
                  </Button>
                </div>
                <FieldError errors={audience.state.meta.errors.map(normalizeFieldError)} />
              </Field>
            )}
          </form.Field>
        ))}
        <FieldError errors={field.state.meta.errors.map(normalizeFieldError)} />
      </FieldGroup>
      <Button
        type="button"
        variant="outline"
        size="sm"
        className="w-fit"
        onClick={() => field.pushValue('')}
      >
        <Plus size="1rem" />
        <FormattedMessage
          defaultMessage="Add audience"
          description="Button label to add a new audience row"
        />
      </Button>
    </FieldSet>
  );
}

function AlgorithmsField({ field }: { field: any }) {
  const selected = field.state.value as Array<SignatureAlgorithm>;

  const toggle = (algorithm: SignatureAlgorithm, checked: boolean) => {
    field.handleChange(
      checked ? [...selected, algorithm] : selected.filter(it => it !== algorithm),
    );
  };

  return (
    <FieldSet>
      <FieldLegend variant="label">
        <FormattedMessage
          defaultMessage="Signature algorithms"
          description="Label for the trusted issuer signature algorithms field group"
        />
      </FieldLegend>
      <FieldDescription>
        <FormattedMessage
          defaultMessage="Only tokens signed with one of these algorithms are accepted. Keep the default unless your issuer signs differently."
          description="Help text for the trusted issuer signature algorithms field"
        />
      </FieldDescription>
      <div className="grid grid-cols-3 gap-4 sm:grid-cols-5">
        {SIGNATURE_ALGORITHMS.map(algorithm => (
          <Label key={algorithm} className="gap-2 font-normal">
            <Checkbox
              checked={selected.includes(algorithm)}
              onCheckedChange={(checked) => toggle(algorithm, checked)}
            />
            {algorithm}
          </Label>
        ))}
      </div>
      <FieldError errors={field.state.meta.errors.map(normalizeFieldError)} />
    </FieldSet>
  );
}

function ClaimsField({ form, field }: { form: any, field: any }) {
  const intl = useIntl();
  const claims = field.state.value as Array<ClaimFormValue>;

  return (
    <FieldSet>
      <FieldLegend variant="label" className="sr-only">
        <FormattedMessage
          defaultMessage="Custom claims"
          description="Label for the trusted issuer custom claims field group"
        />
      </FieldLegend>
      <FieldDescription>
        <FormattedMessage
          defaultMessage="A token must carry every listed value of a claim. Separate several values with a comma."
          description="Help text for the trusted issuer custom claims field"
        />
      </FieldDescription>
      <FieldGroup className="gap-3">
        {claims.map((_, index) => (
          <div key={index} role="group" className="grid gap-2 md:grid-cols-[1fr_2fr_auto] md:items-start">
            <form.Field name={`claims[${index}].name`}>
              {(name: any) => (
                <Field>
                  <Input
                    value={name.state.value as string}
                    placeholder="groups"
                    aria-label={intl.formatMessage({
                      defaultMessage: 'Claim',
                      description: 'Accessible label for the claim name input of a custom claim',
                    })}
                    aria-invalid={!name.state.meta.isValid}
                    onChange={(e) => name.handleChange(e.target.value)}
                    onBlur={() => name.handleBlur()}
                  />
                  <FieldError errors={name.state.meta.errors.map(normalizeFieldError)} />
                </Field>
              )}
            </form.Field>

            <form.Field name={`claims[${index}].values`}>
              {(values: any) => (
                <Field>
                  <Input
                    value={values.state.value as string}
                    placeholder="backend, platform"
                    aria-label={intl.formatMessage({
                      defaultMessage: 'Values',
                      description: 'Accessible label for the values input of a custom claim',
                    })}
                    aria-invalid={!values.state.meta.isValid}
                    onChange={(e) => values.handleChange(e.target.value)}
                    onBlur={() => values.handleBlur()}
                  />
                  <FieldError errors={values.state.meta.errors.map(normalizeFieldError)} />
                </Field>
              )}
            </form.Field>

            <Button
              type="button"
              variant="ghost"
              size="icon"
              aria-label={intl.formatMessage({
                defaultMessage: 'Remove custom claim',
                description: 'Accessible label for the button that removes a custom claim row',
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
        onClick={() => field.pushValue(emptyClaim())}
      >
        <Plus size="1rem" />
        <FormattedMessage
          defaultMessage="Add claim"
          description="Button label to add a new custom claim row"
        />
      </Button>
    </FieldSet>
  );
}

export function TrustedIssuerForm({ issuer, handleSubmit }: {
  issuer?: TrustedIssuer;
  handleSubmit: (payload: CreateTrustedIssuer) => void | Promise<void>;
}) {
  const errorNotification = useErrorNotification();
  const pending = useRef(false);

  const form = useForm({
    defaultValues: issuer ? toFormValues(issuer) : defaultValues,
    validators: {
      onSubmit: trustedIssuerSchema,
      onSubmitAsync: async ({ value }) => {
        if (pending.current) {
          return undefined;
        }

        pending.current = true;

        try {
          await handleSubmit(toCreateTrustedIssuer(value));
        } catch (error) {
          const mapped = toServerFormErrors(error, pointer => resolveTrustedIssuerPointer(pointer, value));
          if (mapped) {
            return mapped as any;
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
      <form name="trusted-issuer-form" className="grid gap-8 pt-4" onSubmit={useFormSubmit(form)}>
        <FormSection
          title={<FormattedMessage
            defaultMessage="General"
            description="Title of the general section of the trusted issuer form"
          />}
          description={<FormattedMessage
            defaultMessage="How this trusted issuer is named in the console."
            description="Description of the general section of the trusted issuer form"
          />}
        >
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

          <form.AppField name="description" children={() => (
            <FormControl
              label={<FormattedMessage
                defaultMessage="Description"
                description="Label for the trusted issuer description form field"
              />}
              render={<FormTextarea />}
            />
          )} />

        </FormSection>

        <FieldSeparator />

        <FormSection
          title={<FormattedMessage
            defaultMessage="Issuer"
            description="Title of the issuer section of the trusted issuer form"
          />}
          description={<FormattedMessage
            defaultMessage="Where the tokens come from and where their signing keys are found."
            description="Description of the issuer section of the trusted issuer form"
          />}
        >
          <form.AppField name="issuerUri" children={() => (
            <FormControl
              label={<FormattedMessage
                defaultMessage="Issuer URI"
                description="Label for the trusted issuer URI field"
              />}
              description={<FormattedMessage
                defaultMessage="The HTTPS URL of the OIDC issuer, it must match the iss claim of the tokens."
                description="Help text for the trusted issuer URI field"
              />}
              render={<FormInput placeholder="https://token.actions.githubusercontent.com" />}
            />
          )} />

          <form.AppField name="jwksUri" children={() => (
            <FormControl
              label={<FormattedMessage
                defaultMessage="Key URL"
                description="Label for the trusted issuer JWKS URL field"
              />}
              description={<FormattedMessage
                defaultMessage="Optional. The HTTPS URL of the signing keys. When it is empty, the keys are discovered from the issuer."
                description="Help text for the trusted issuer JWKS URL field"
              />}
              render={<FormInput placeholder="https://example.com/.well-known/jwks.json" />}
            />
          )} />

        </FormSection>

        <FieldSeparator />

        <FormSection
          title={<FormattedMessage
            defaultMessage="Token validation"
            description="Title of the token validation section of the trusted issuer form"
          />}
          description={<FormattedMessage
            defaultMessage="What a token must satisfy before it can be exchanged."
            description="Description of the token validation section of the trusted issuer form"
          />}
        >
          <form.AppField name="audiences" mode="array" children={(field) => (
            <AudiencesField form={form} field={field} />
          )} />

          <form.AppField name="algorithms" children={(field) => (
            <AlgorithmsField field={field} />
          )} />

          <form.AppField name="maxTokenAgeMinutes" children={() => (
            <FormControl
              label={<FormattedMessage
                defaultMessage="Maximum token age (minutes)"
                description="Label for the trusted issuer maximum token age field"
              />}
              description={<FormattedMessage
                defaultMessage="Optional. Reject tokens that were issued longer ago than this, up to 1440 minutes (24 hours)."
                description="Help text for the trusted issuer maximum token age field"
              />}
              render={<FormInput inputMode="numeric" placeholder="60" />}
            />
          )} />

        </FormSection>

        <FieldSeparator />

        <FormSection
          title={<FormattedMessage
            defaultMessage="Custom claims"
            description="Title of the custom claims section of the trusted issuer form"
          />}
          description={<FormattedMessage
            defaultMessage="Optional extra requirements on the claims of every token of this issuer."
            description="Description of the custom claims section of the trusted issuer form"
          />}
        >
          <form.AppField name="claims" mode="array" children={(field) => (
            <ClaimsField form={form} field={field} />
          )} />

        </FormSection>

        <form.Submit className="mt-2">
          {issuer ? <UpdateTrustedIssuerLabel /> : <CreateTrustedIssuerLabel />}
        </form.Submit>
      </form>
    </form.AppForm>
  );
}
