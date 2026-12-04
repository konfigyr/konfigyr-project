import { afterEach, describe, expect, test, vi } from 'vitest';
import { cleanup, waitFor } from '@testing-library/react';
import userEvents from '@testing-library/user-event';
import { renderWithQueryClient } from '@konfigyr/test/helpers/query-client';
import { ConfigurationPropertyState } from '@konfigyr/hooks/vault/types';
import { namespaces, profiles, propertyDescriptors, services } from '@konfigyr/test/helpers/mocks';
import { PropertyDialog } from '@konfigyr/components/vault/properties/property-dialog';

import type { ChangesetState, ConfigurationProperty, ServiceCatalog } from '@konfigyr/hooks/types';

const changeset: ChangesetState = {
  namespace: namespaces.konfigyr,
  service: services.konfigyrApi,
  profile: profiles.development,
  name: 'test changeset',
  state: 'DRAFT',
  properties: [{
    name: 'application.name',
    description: 'Application name property',
    typeName: 'java.lang.String',
    state: ConfigurationPropertyState.UPDATED,
    value: {
      encoded: 'konfigyr-frontend',
      decoded: 'konfigyr-frontend',
    },
    schema: {
      type: 'string',
    },
  }, {
    name: 'application.profile',
    description: 'Application profile property',
    typeName: 'java.lang.String',
    state: ConfigurationPropertyState.UNCHANGED,
    value: {
      encoded: 'staging',
      decoded: 'staging',
    },
    deprecation: {
      reason: 'This property is deprecated',
    },
    schema: {
      type: 'string',
      enum: ['staging', 'production'],
    },
  }],
  added: 0,
  modified: 1,
  deleted: 0,
};

const catalog: ServiceCatalog = {
  service: services.konfigyrApi,
  properties: [
    {
      artifact: 'io.konfigyr:konfigyr-test:1.0.0',
      name: 'konfigyr.test.constrained',
      typeName: 'java.lang.String',
      schema: { type: 'string', minLength: 5, maxLength: 20 },
      description: 'Test property with string length constraints',
    },
    {
      artifact: 'io.konfigyr:konfigyr-test:1.0.0',
      name: 'konfigyr.test.valid-default',
      typeName: 'java.lang.String',
      schema: { type: 'string', minLength: 5, maxLength: 20 },
      description: 'Test property with a valid default value',
      defaultValue: 'default-value',
    },
    {
      artifact: 'io.konfigyr:konfigyr-test:1.0.0',
      name: 'konfigyr.test.providers',
      typeName: 'java.util.Map<java.lang.String,io.konfigyr.test.ProviderSettings>',
      schema: {
        type: 'object',
        propertyNames: { type: 'string' },
        additionalProperties: {
          type: 'object',
          properties: {
            name: { type: 'string' },
            allow: { type: 'array', items: { type: 'string' } },
            limits: {
              type: 'object',
              properties: {
                timeout: { type: 'integer' },
                retries: { type: 'integer' },
              },
            },
          },
        },
      },
      description: 'Test property with a map of nested objects',
    },
    ...propertyDescriptors.springAopProperties,
    ...propertyDescriptors.springConfigProperties,
    ...propertyDescriptors.springLoggingProperties,
    ...propertyDescriptors.springSecurityProperties,
  ],
};

describe('components | vault | properties | <PropertyDialog/>', () => {
  const onAdd: (property: ConfigurationProperty<unknown>) => void = vi.fn();

  afterEach(() => {
    vi.clearAllMocks();
    cleanup();
  });

  test('should render the property dialog with the closed state', () => {
    const { getByRole, queryByRole } = renderWithQueryClient((
      <PropertyDialog changeset={changeset} catalog={catalog} onAdd={onAdd} debounceMs={0} />
    ));

    expect(getByRole('button', { name: 'Add property' })).toBeInTheDocument();
    expect(queryByRole('dialog')).not.toBeInTheDocument();
  });

  test('should open the property dialog with the property search combobox in focus', async () => {
    const user = userEvents.setup();
    const { getByRole, queryByRole } = renderWithQueryClient((
      <PropertyDialog changeset={changeset} catalog={catalog} onAdd={onAdd} debounceMs={0} />
    ));

    await user.click(getByRole('button', { name: 'Add property' }));

    expect(getByRole('dialog')).toBeInTheDocument();

    expect(getByRole('combobox', { name: 'Property name' })).toBeInTheDocument();
    expect(getByRole('combobox', { name: 'Property name' })).toHaveFocus();

    expect(queryByRole('textbox')).not.toBeInTheDocument();
  });

  test('should find a configuration property with simple string type', async () => {
    const user = userEvents.setup();
    const { getAllByRole, getByRole } = renderWithQueryClient((
      <PropertyDialog changeset={changeset} catalog={catalog} onAdd={onAdd} debounceMs={0} />
    ));

    await user.click(getByRole('button', { name: 'Add property' }));

    await user.type(
      getByRole('combobox', { name: 'Property name' }),
      'spring.config.name',
    );

    await waitFor(() => {
      expect(getAllByRole('option')).toHaveLength(1);
    });

    expect(getByRole('option', { name: 'spring.config.name' })).toBeInTheDocument();

    await user.keyboard('[Enter]');

    await waitFor(() => {
      expect(getByRole('combobox', { name: 'Property name' })).toHaveValue('spring.config.name');
      expect(getByRole('textbox', { name: 'spring.config.name' })).toBeInTheDocument();
    });
  });

  test('should add selected configuration property with the entered value', async () => {
    const user = userEvents.setup();
    const { queryByRole, getAllByRole, getByRole } = renderWithQueryClient((
      <PropertyDialog changeset={changeset} catalog={catalog} onAdd={onAdd} debounceMs={0} />
    ));

    await user.click(getByRole('button', { name: 'Add property' }));

    await user.type(
      getByRole('combobox', { name: 'Property name' }),
      'spring.config.name',
    );

    await waitFor(() => {
      expect(getAllByRole('option')).toHaveLength(1);
    });

    await user.keyboard('[Enter]');

    await waitFor(() => {
      expect(getByRole('textbox', { name: 'spring.config.name' })).toHaveValue('application');
    });

    await user.clear(
      getByRole('textbox', { name: 'spring.config.name' }),
    );

    await user.type(
      getByRole('textbox', { name: 'spring.config.name' }),
      'Test configuration property',
    );

    await user.keyboard('[Enter]');

    expect(onAdd).toHaveBeenCalledExactlyOnceWith({
      artifact: 'org.springframework.boot:spring-boot:4.0.3',
      name: 'spring.config.name',
      typeName: 'java.lang.String',
      schema: { type: 'string' },
      description: 'Config file name.',
      defaultValue: 'application',
      score: 100,
      state: ConfigurationPropertyState.ADDED,
      value: { encoded: 'Test configuration property', decoded: 'Test configuration property' },
    });

    await waitFor(() => {
      expect(queryByRole('dialog')).not.toBeInTheDocument();
    });
  });

  test('should add a configuration property with object schema type', async () => {
    const user = userEvents.setup();
    const { queryByRole, getAllByRole, getByRole } = renderWithQueryClient((
      <PropertyDialog changeset={changeset} catalog={catalog} onAdd={onAdd} debounceMs={0} />
    ));

    await user.click(getByRole('button', { name: 'Add property' }));

    await user.type(
      getByRole('combobox', { name: 'Property name' }),
      'logging.level',
    );

    await waitFor(() => {
      expect(getAllByRole('option')).toHaveLength(1);
    });

    expect(getByRole('option', { name: 'logging.level' })).toBeInTheDocument();

    await user.keyboard('[Tab]');

    await waitFor(() => {
      expect(getAllByRole('option')).toHaveLength(3);
    });

    expect(getByRole('option', { name: 'logging.level.root' })).toBeInTheDocument();
    expect(getByRole('option', { name: 'logging.level.sql' })).toBeInTheDocument();
    expect(getByRole('option', { name: 'logging.level.web' })).toBeInTheDocument();

    await user.click(
      getByRole('option', { name: 'logging.level.web' }),
    );

    await user.type(
      getByRole('combobox', { name: 'logging.level.web' }),
      'DEBUG',
    );

    await user.click(
      getByRole('button', { name: 'Add property' }),
    );

    expect(onAdd).toHaveBeenCalledExactlyOnceWith({
      artifact: 'org.springframework.boot:spring-boot:4.0.3',
      name: 'logging.level.web',
      typeName: 'java.util.Map<java.lang.String,java.lang.String>',
      schema: {
        type: 'string',
        examples: ['debug', 'error', 'fatal', 'info', 'off', 'trace', 'warn'],
      },
      description: 'Log levels severity mapping. For instance, `logging.level.org.springframework=DEBUG`.',
      score: 11,
      state: ConfigurationPropertyState.ADDED,
      value: { encoded: 'DEBUG', decoded: 'DEBUG' },
    });

    await waitFor(() => {
      expect(queryByRole('dialog')).not.toBeInTheDocument();
    });
  });

  test('should add a configuration property with a complex object schema type', async () => {
    const user = userEvents.setup();
    const { queryByRole, getAllByRole, getByRole } = renderWithQueryClient((
      <PropertyDialog changeset={changeset} catalog={catalog} onAdd={onAdd} debounceMs={0} />
    ));

    await user.click(getByRole('button', { name: 'Add property' }));

    await user.type(
      getByRole('combobox', { name: 'Property name' }),
      'spring.security.oauth2.client.registration',
    );

    await waitFor(() => {
      expect(getAllByRole('option')).toHaveLength(1);
    });

    expect(getByRole('option', { name: 'spring.security.oauth2.client.registration' })).toBeInTheDocument();

    await user.keyboard('[Tab]');

    // start typing to enter the object key...
    await user.type(
      getByRole('combobox'),
      '.github',
    );

    await waitFor(() => {
      expect(getAllByRole('option')).toHaveLength(8);
    });

    expect(getByRole('option', { name: 'spring.security.oauth2.client.registration.github.provider' })).toBeInTheDocument();
    expect(getByRole('option', { name: 'spring.security.oauth2.client.registration.github.redirectUri' })).toBeInTheDocument();
    expect(getByRole('option', { name: 'spring.security.oauth2.client.registration.github.authorizationGrantType' })).toBeInTheDocument();
    expect(getByRole('option', { name: 'spring.security.oauth2.client.registration.github.clientAuthenticationMethod' })).toBeInTheDocument();
    expect(getByRole('option', { name: 'spring.security.oauth2.client.registration.github.clientSecret' })).toBeInTheDocument();
    expect(getByRole('option', { name: 'spring.security.oauth2.client.registration.github.clientId' })).toBeInTheDocument();
    expect(getByRole('option', { name: 'spring.security.oauth2.client.registration.github.clientSecret' })).toBeInTheDocument();
    expect(getByRole('option', { name: 'spring.security.oauth2.client.registration.github.scope' })).toBeInTheDocument();

    await user.click(
      getByRole('option', { name: 'spring.security.oauth2.client.registration.github.clientSecret' }),
    );

    await waitFor(() => {
      expect(getByRole('textbox', { name: 'spring.security.oauth2.client.registration.github.clientSecret' })).toBeInTheDocument();
    });

    await user.type(
      getByRole('textbox', { name: 'spring.security.oauth2.client.registration.github.clientSecret' }),
      'client-secret',
    );

    await user.click(
      getByRole('button', { name: 'Add property' }),
    );

    expect(onAdd).toHaveBeenCalledExactlyOnceWith({
      artifact: 'org.springframework.boot:spring-boot-security-oauth2-client:4.0.4',
      name: 'spring.security.oauth2.client.registration.github.clientSecret',
      typeName: 'java.util.Map<java.lang.String,org.springframework.boot.security.oauth2.client.autoconfigure.OAuth2ClientProperties$Registration>',
      schema: { type: 'string' },
      description: 'OAuth client registrations.',
      score: 10,
      state: ConfigurationPropertyState.ADDED,
      value: { encoded: 'client-secret', decoded: 'client-secret' },
    });

    await waitFor(() => {
      expect(queryByRole('dialog')).not.toBeInTheDocument();
    });
  });

  test('should narrow down the object properties of a dynamic key by the entered property prefix', async () => {
    const user = userEvents.setup();
    const { getAllByRole, getByRole } = renderWithQueryClient((
      <PropertyDialog changeset={changeset} catalog={catalog} onAdd={onAdd} debounceMs={0} />
    ));

    await user.click(getByRole('button', { name: 'Add property' }));

    await user.type(
      getByRole('combobox', { name: 'Property name' }),
      'spring.security.oauth2.client.registration',
    );

    await waitFor(() => {
      expect(getAllByRole('option')).toHaveLength(1);
    });

    await user.keyboard('[Tab]');
    await user.type(getByRole('combobox'), '.github.client');

    await waitFor(() => {
      expect(getAllByRole('option')).toHaveLength(4);
    });

    expect(getByRole('option', { name: 'spring.security.oauth2.client.registration.github.clientId' })).toBeInTheDocument();
    expect(getByRole('option', { name: 'spring.security.oauth2.client.registration.github.clientName' })).toBeInTheDocument();
    expect(getByRole('option', { name: 'spring.security.oauth2.client.registration.github.clientSecret' })).toBeInTheDocument();
    expect(getByRole('option', { name: 'spring.security.oauth2.client.registration.github.clientAuthenticationMethod' })).toBeInTheDocument();
  });

  test('should add an array property of a dynamic key when the full property name is entered', async () => {
    const user = userEvents.setup();
    const { getAllByRole, getByRole } = renderWithQueryClient((
      <PropertyDialog changeset={changeset} catalog={catalog} onAdd={onAdd} debounceMs={0} />
    ));

    await user.click(getByRole('button', { name: 'Add property' }));
    await user.type(getByRole('combobox', { name: 'Property name' }), 'konfigyr.test.providers');

    await waitFor(() => {
      expect(getAllByRole('option')).toHaveLength(1);
    });

    await user.keyboard('[Tab]');
    await user.type(getByRole('combobox'), '.foo.allow');

    await waitFor(() => {
      expect(getAllByRole('option')).toHaveLength(1);
    });

    expect(getByRole('option', { name: 'konfigyr.test.providers.foo.allow' })).toBeInTheDocument();

    await user.keyboard('[Tab]');

    await waitFor(() => {
      expect(getByRole('combobox', { name: 'konfigyr.test.providers.foo.allow' })).toBeInTheDocument();
    });

    await user.type(getByRole('combobox', { name: 'konfigyr.test.providers.foo.allow' }), 'bar[Enter]');
    await user.click(getByRole('button', { name: 'Add property' }));

    expect(onAdd).toHaveBeenCalledExactlyOnceWith(expect.objectContaining({
      name: 'konfigyr.test.providers.foo.allow',
      schema: { type: 'array', items: { type: 'string' } },
      state: ConfigurationPropertyState.ADDED,
      value: { encoded: 'bar', decoded: ['bar'] },
    }));
  });

  test('should walk down the nested object properties of a dynamic key', async () => {
    const user = userEvents.setup();
    const { getAllByRole, getByRole } = renderWithQueryClient((
      <PropertyDialog changeset={changeset} catalog={catalog} onAdd={onAdd} debounceMs={0} />
    ));

    await user.click(getByRole('button', { name: 'Add property' }));
    await user.type(getByRole('combobox', { name: 'Property name' }), 'konfigyr.test.providers');

    await waitFor(() => {
      expect(getAllByRole('option')).toHaveLength(1);
    });

    await user.keyboard('[Tab]');
    await user.type(getByRole('combobox'), '.foo.limits.t');

    await waitFor(() => {
      expect(getAllByRole('option')).toHaveLength(1);
    });

    expect(getByRole('option', { name: 'konfigyr.test.providers.foo.limits.timeout' })).toBeInTheDocument();
  });

  test('should add an unknown property of a dynamic key as a string property', async () => {
    const user = userEvents.setup();
    const { getAllByRole, getByRole } = renderWithQueryClient((
      <PropertyDialog changeset={changeset} catalog={catalog} onAdd={onAdd} debounceMs={0} />
    ));

    await user.click(getByRole('button', { name: 'Add property' }));
    await user.type(getByRole('combobox', { name: 'Property name' }), 'konfigyr.test.providers');

    await waitFor(() => {
      expect(getAllByRole('option')).toHaveLength(1);
    });

    await user.keyboard('[Tab]');
    await user.type(getByRole('combobox'), '.foo.unknown');

    await waitFor(() => {
      expect(getByRole('option', { name: 'konfigyr.test.providers.foo.unknown' })).toBeInTheDocument();
    });

    await user.keyboard('[Tab]');

    await waitFor(() => {
      expect(getByRole('textbox', { name: 'konfigyr.test.providers.foo.unknown' })).toBeInTheDocument();
    });

    await user.type(getByRole('textbox', { name: 'konfigyr.test.providers.foo.unknown' }), 'value');
    await user.click(getByRole('button', { name: 'Add property' }));

    expect(onAdd).toHaveBeenCalledExactlyOnceWith(expect.objectContaining({
      name: 'konfigyr.test.providers.foo.unknown',
      schema: { type: 'string' },
      value: { encoded: 'value', decoded: 'value' },
    }));
  });

  test('should add a configuration property that has no matching descriptor', async () => {
    const user = userEvents.setup();
    const { queryByRole, getAllByRole, getByRole } = renderWithQueryClient((
      <PropertyDialog changeset={changeset} catalog={catalog} onAdd={onAdd} debounceMs={0} />
    ));

    await user.click(getByRole('button', { name: 'Add property' }));

    await user.type(
      getByRole('combobox', { name: 'Property name' }),
      'konfigyr.test-missing-property',
    );

    await waitFor(() => {
      expect(getAllByRole('option')).toHaveLength(1);
    });

    expect(getByRole('option', { name: 'konfigyr.test-missing-property' })).toBeInTheDocument();

    await user.keyboard('[Enter]');

    await waitFor(() => {
      expect(getByRole('textbox', { name: 'konfigyr.test-missing-property' })).toBeInTheDocument();
    });

    await user.type(
      getByRole('textbox', { name: 'konfigyr.test-missing-property' }),
      'Added value',
    );

    await user.keyboard('[Enter]');

    expect(onAdd).toHaveBeenCalledExactlyOnceWith({
      name: 'konfigyr.test-missing-property',
      typeName: 'java.lang.String',
      schema: { type: 'string' },
      state: ConfigurationPropertyState.ADDED,
      value: { encoded: 'Added value', decoded: 'Added value' },
    });

    await waitFor(() => {
      expect(queryByRole('dialog')).not.toBeInTheDocument();
    });
  });

  test('should disable the Add button without showing an error when the initial value violates schema constraints', async () => {
    const user = userEvents.setup();
    const { getAllByRole, getByRole, queryByRole } = renderWithQueryClient((
      <PropertyDialog changeset={changeset} catalog={catalog} onAdd={onAdd} debounceMs={0} />
    ));

    await user.click(getByRole('button', { name: 'Add property' }));

    await user.type(
      getByRole('combobox', { name: 'Property name' }),
      'konfigyr.test.constrained',
    );

    await waitFor(() => {
      expect(getAllByRole('option')).toHaveLength(1);
    });

    await user.keyboard('[Enter]');

    await waitFor(() => {
      expect(getByRole('button', { name: 'Add property' })).toBeDisabled();
    });

    expect(queryByRole('alert')).not.toBeInTheDocument();
  });

  test('should show a validation error after typing an invalid value', async () => {
    const user = userEvents.setup();
    const { getAllByRole, getByRole } = renderWithQueryClient((
      <PropertyDialog changeset={changeset} catalog={catalog} onAdd={onAdd} debounceMs={0} />
    ));

    await user.click(getByRole('button', { name: 'Add property' }));

    await user.type(
      getByRole('combobox', { name: 'Property name' }),
      'konfigyr.test.constrained',
    );

    await waitFor(() => {
      expect(getAllByRole('option')).toHaveLength(1);
    });

    await user.keyboard('[Enter]');

    await waitFor(() => {
      expect(getByRole('textbox', { name: 'konfigyr.test.constrained' })).toBeInTheDocument();
    });

    await user.type(
      getByRole('textbox', { name: 'konfigyr.test.constrained' }),
      'ab',
    );

    expect(getByRole('alert')).toBeInTheDocument();
    expect(getByRole('alert')).toHaveTextContent('Must be at least 5 character(s)');
    expect(getByRole('textbox', { name: 'konfigyr.test.constrained' })).toHaveAttribute('aria-invalid', 'true');
    expect(getByRole('button', { name: 'Add property' })).toBeDisabled();
  });

  test('should clear the validation error and enable Add button after correcting the value', async () => {
    const user = userEvents.setup();
    const { getAllByRole, getByRole, queryByRole } = renderWithQueryClient((
      <PropertyDialog changeset={changeset} catalog={catalog} onAdd={onAdd} debounceMs={0} />
    ));

    await user.click(getByRole('button', { name: 'Add property' }));

    await user.type(
      getByRole('combobox', { name: 'Property name' }),
      'konfigyr.test.constrained',
    );

    await waitFor(() => {
      expect(getAllByRole('option')).toHaveLength(1);
    });

    await user.keyboard('[Enter]');

    await waitFor(() => {
      expect(getByRole('textbox', { name: 'konfigyr.test.constrained' })).toBeInTheDocument();
    });

    await user.type(
      getByRole('textbox', { name: 'konfigyr.test.constrained' }),
      'ab',
    );

    expect(getByRole('alert')).toBeInTheDocument();

    await user.clear(getByRole('textbox', { name: 'konfigyr.test.constrained' }));
    await user.type(
      getByRole('textbox', { name: 'konfigyr.test.constrained' }),
      'valid-value',
    );

    expect(queryByRole('alert')).not.toBeInTheDocument();
    expect(getByRole('textbox', { name: 'konfigyr.test.constrained' })).toHaveAttribute('aria-invalid', 'false');
    expect(getByRole('button', { name: 'Add property' })).not.toBeDisabled();
  });

  test('should not call onAdd when pressing Enter with an invalid value', async () => {
    const user = userEvents.setup();
    const { getAllByRole, getByRole } = renderWithQueryClient((
      <PropertyDialog changeset={changeset} catalog={catalog} onAdd={onAdd} debounceMs={0} />
    ));

    await user.click(getByRole('button', { name: 'Add property' }));

    await user.type(
      getByRole('combobox', { name: 'Property name' }),
      'konfigyr.test.constrained',
    );

    await waitFor(() => {
      expect(getAllByRole('option')).toHaveLength(1);
    });

    await user.keyboard('[Enter]');

    await waitFor(() => {
      expect(getByRole('textbox', { name: 'konfigyr.test.constrained' })).toBeInTheDocument();
    });

    await user.type(
      getByRole('textbox', { name: 'konfigyr.test.constrained' }),
      'ab',
    );

    await user.keyboard('[Enter]');

    expect(onAdd).not.toHaveBeenCalled();
  });

  test('should enable the Add button for a property whose default value satisfies schema constraints', async () => {
    const user = userEvents.setup();
    const { getAllByRole, getByRole } = renderWithQueryClient((
      <PropertyDialog changeset={changeset} catalog={catalog} onAdd={onAdd} debounceMs={0} />
    ));

    await user.click(getByRole('button', { name: 'Add property' }));

    await user.type(
      getByRole('combobox', { name: 'Property name' }),
      'konfigyr.test.valid-default',
    );

    await waitFor(() => {
      expect(getAllByRole('option')).toHaveLength(1);
    });

    await user.keyboard('[Enter]');

    await waitFor(() => {
      expect(getByRole('button', { name: 'Add property' })).not.toBeDisabled();
    });
  });

});
