import { HTTPError } from 'ky';
import { queryOptions, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useGetAccount } from '@konfigyr/hooks/account/query';
import request from '@konfigyr/lib/http';

import type { CollectionResponse, PageResponse, Pageable } from '@konfigyr/hateoas';
import type {
  ApplyTrustedIssuerPreset,
  CompleteTrustedIssuerConsent,
  CreateNamespace,
  CreateNamespaceApplication,
  CreateService,
  CreateTrustedIssuer,
  Manifest,
  Namespace,
  NamespaceApplication,
  NamespaceOAuthScope,
  Service,
  ServiceCatalog,
  StartTrustedIssuerConsent,
  TrustedIssuer,
  TrustedIssuerConsentCompleted,
  TrustedIssuerConsentStarted,
  TrustedIssuerPreset,
  TrustedIssuerSearchQuery,
} from './types';

export const namespaceKeys = {
  getNamespaces: () => ['namespace'],
  getNamespace: (slug: string) => ['namespace', slug],
  getCheckNamespace: (slug: string) => ['namespace', 'check', slug],
  getNamespaceScopes: (slug: string) => ['namespace', slug, 'scopes'],
  getNamespaceApplications: (slug: string, pageable?: Pageable) => (
    pageable ? ['namespace', slug, 'applications', 'list', pageable] : ['namespace', slug, 'applications', 'list']
  ),
  getNamespaceApplication: (slug: string, id: string) => ['namespace', slug, 'applications', id],
  getNamespaceTrustedIssuers: (slug: string, query?: TrustedIssuerSearchQuery) => (
    query ? ['namespace', slug, 'trusted-issuers', 'list', query] : ['namespace', slug, 'trusted-issuers', 'list']
  ),
  getNamespaceTrustedIssuer: (slug: string, id: string) => ['namespace', slug, 'trusted-issuers', 'issuer', id],
  getNamespaceTrustedIssuerPresets: (slug: string) => ['namespace', slug, 'trusted-issuers', 'presets'],
  getNamespaceServices: (slug: string) => ['namespace', slug, 'services'],
  getNamespaceService: (slug: string, service: string) => ['namespace', slug, 'services', service],
  getNamespaceServiceCatalog: (slug: string, service: string) => ['namespace', slug, 'services', service, 'catalog'],
  getNamespaceServiceManifest: (slug: string, service: string) => ['namespace', slug, 'services', service, 'manifest'],
};

export const getNamespacesQuery = () => {
  return queryOptions({
    queryKey: namespaceKeys.getNamespaces(),
    queryFn: async ({ signal }): Promise<Array<Namespace>> => {
      const response = await request.get('api/namespaces', { signal })
        .json<PageResponse<Namespace>>();

      return response.data;
    },
  });
};

export const useGetNamespaces = () => {
  return useQuery(getNamespacesQuery());
};

export const getNamespaceQuery = (slug: string) => {
  return queryOptions({
    queryKey: namespaceKeys.getNamespace(slug),
    queryFn: async ({ signal }): Promise<Namespace> => {
      return await request.get(`api/namespaces/${slug}`, { signal }).json<Namespace>();
    },
  });
};

export const useGetNamespace = (slug: string) => {
  return useQuery(getNamespaceQuery(slug));
};

export const checkNamespaceQuery = (slug: string) => {
  return queryOptions({
    queryKey: namespaceKeys.getCheckNamespace(slug),
    queryFn: async ({ signal }): Promise<{ exists: boolean }> => {
      try {
        const response = await request.head(`api/namespaces/${slug}`, { signal });
        return { exists: response.status === 200 };
      } catch (error) {
        if (error instanceof HTTPError && error.response.status === 404) {
          return { exists: false };
        }
        throw error;
      }
    },
  });
};

export const useCheckNamespace = (slug: string) => {
  return useQuery(checkNamespaceQuery(slug));
};

export const useCreateNamespace = () => {
  const client = useQueryClient();
  const { refetch: reloadAccount } = useGetAccount();

  return useMutation({
    mutationFn: async (payload: CreateNamespace): Promise<Namespace> => {
      const namespace = await request.post('api/namespaces', { json: payload })
        .json<Namespace>();

      // refetch the account to refresh the memberships once the namespace is created
      await reloadAccount();

      return namespace;
    },
    onSuccess(namespace: Namespace) {
      client.setQueryData(namespaceKeys.getNamespace(namespace.slug), namespace);
    },
  });
};

export const useUpdateNamespace = (namespace: Namespace) => {
  const accountQuery = useGetAccount();
  const client = useQueryClient();

  return useMutation({
    mutationFn: async (payload: CreateNamespace): Promise<Namespace> => {
      const updated = await request.put(`api/namespaces/${namespace.slug}`, {
        json: {
          name: payload.name ?? namespace.name,
          slug: payload.slug ?? namespace.slug,
          description: payload.description ?? namespace.description,
        },
      }).json<Namespace>();

      // refetch the account to refresh the memberships once the namespace is created
      await accountQuery.refetch();

      return updated;
    },
    onSuccess(updated: Namespace) {
      client.setQueryData(namespaceKeys.getNamespace(updated.slug), updated);
    },
  });
};

/* Namespace service queries and mutations */

export const getNamespaceServicesQuery = (slug: string) => {
  return queryOptions({
    queryKey: namespaceKeys.getNamespaceServices(slug),
    queryFn: async ({ signal }): Promise<Array<Service>> => {
      const response = await request.get(`api/namespaces/${slug}/services`, { signal })
        .json<PageResponse<Service>>();

      return response.data;
    },
  });
};

export const useNamespaceServicesQuery = (slug: string) => {
  return useQuery(getNamespaceServicesQuery(slug));
};

export const getNamespaceServiceQuery = (slug: string, service: string) => {
  return queryOptions({
    queryKey: namespaceKeys.getNamespaceService(slug, service),
    queryFn: ({ signal }): Promise<Service> => {
      return request.get(`api/namespaces/${slug}/services/${service}`, { signal })
        .json<Service>();
    },
  });
};

export const useNamespaceServiceQuery = (slug: string, service: string) => {
  return useQuery(getNamespaceServiceQuery(slug, service));
};

export const getServiceManifestQuery = (slug: string, service: string) => {
  return queryOptions({
    queryKey: namespaceKeys.getNamespaceServiceManifest(slug, service),
    queryFn: ({ signal }): Promise<Manifest> => {
      return request.get(`api/namespaces/${slug}/services/${service}/manifest`, { signal })
        .json<Manifest>();
    },
  });
};

export const useServiceManifestQuery = (slug: string, service: string) => {
  return useQuery(getServiceManifestQuery(slug, service));
};

export const getServiceCatalogQuery = (slug: string, service: string) => {
  return queryOptions({
    queryKey: namespaceKeys.getNamespaceServiceCatalog(slug, service),
    queryFn: ({ signal }): Promise<ServiceCatalog> => {
      return request.get(`api/namespaces/${slug}/services/${service}/catalog`, { signal })
        .json<ServiceCatalog>();
    },
  });
};

export const useServiceCatalogQuery = (slug: string, service: string) => {
  return useQuery(getServiceCatalogQuery(slug, service));
};

export const useCreateNamespaceService = (slug: string) => {
  const client = useQueryClient();

  return useMutation({
    mutationFn: (payload: CreateService): Promise<Service> => {
      return request.post(`api/namespaces/${slug}/services`, { json: payload })
        .json<Service>();
    },
    onSuccess(service: Service) {
      client.setQueryData(namespaceKeys.getNamespaceService(slug, service.slug), service);
      client.setQueryData(namespaceKeys.getNamespaceServices(slug), (services?: Array<Service>) => (
        [...(services ?? []), service]
      ));
    },
  });
};

export const getNamespaceScopes = (slug: string) => {
  return queryOptions({
    queryKey: namespaceKeys.getNamespaceScopes(slug),
    queryFn: async (): Promise<Array<NamespaceOAuthScope>> => {
      return await request.get('auth/scopes').json<Array<NamespaceOAuthScope>>();
    },
    staleTime: Infinity,
  });
};

export const useNamespaceScopes = (slug: string) => {
  return useQuery(getNamespaceScopes(slug));
};

/**
 * Hook that creates a new application in the Konfigyr API server for the given namespace.
 */
export const useGetNamespaceApplication = (slug: string, id: string) => {
  return useQuery(
    queryOptions({
      queryKey: namespaceKeys.getNamespaceApplication(slug, id),
      queryFn: () => request.get(`api/namespaces/${slug}/applications/${id}`).json<NamespaceApplication>(),
    }),
  );
};

export const useGetNamespaceApplications = (slug: string, pageable: Pageable = {}) => {
  return useQuery(
    queryOptions({
      queryKey: namespaceKeys.getNamespaceApplications(slug, pageable),
      queryFn: async ({ signal }): Promise<PageResponse<NamespaceApplication>> => {
        return await request.get(`api/namespaces/${slug}/applications`, { signal, searchParams: { ...pageable } })
          .json<PageResponse<NamespaceApplication>>();
      },
      placeholderData: previousData => previousData,
    }),
  );
};

export const useCreateNamespaceApplication = (namespace: string) => {
  return useMutation({
    mutationFn: (payload: CreateNamespaceApplication): Promise<NamespaceApplication> => {
      return request.post(`api/namespaces/${namespace}/applications`, {
        json: payload,
      }).json<NamespaceApplication>();
    },
  });
};

export const useEditNamespaceApplication = (namespace: string, applicationId: string) => {
  const client = useQueryClient();

  return useMutation({
    mutationFn: (payload: CreateNamespaceApplication): Promise<NamespaceApplication> => {
      return request.put(`api/namespaces/${namespace}/applications/${applicationId}`, {
        json: payload,
      }).json<NamespaceApplication>();
    },
    onSuccess(result: NamespaceApplication) {
      client.setQueryData(namespaceKeys.getNamespaceApplication(namespace, result.id), result);
    },
  });
};

export const useRemoveNamespaceApplication = (slug: string) => {
  const client = useQueryClient();

  return useMutation({
    mutationFn: async (id: string) => {
      return await request.delete(`api/namespaces/${slug}/applications/${id}`)
        .then(() => id);
    },
    onSuccess() {
      return client.invalidateQueries({ queryKey: namespaceKeys.getNamespaceApplications(slug) });
    },
  });
};

export const useResetNamespaceApplication = (slug: string) => {
  return useMutation({
    mutationFn: async (id: string) => {
      return await request.put(`api/namespaces/${slug}/applications/${id}/reset`).json<NamespaceApplication>();
    },
  });
};

export const useUpdateNamespaceService = (slug: string, service: string) => {
  const client = useQueryClient();

  return useMutation({
    mutationFn: (payload: CreateService): Promise<Service> => {
      return request.put(`api/namespaces/${slug}/services/${service}`, { json: payload })
        .json<Service>();
    },
    onSuccess(updated: Service) {
      client.setQueryData(namespaceKeys.getNamespaceService(slug, service), updated);
    },
  });
};

export const useRemoveNamespaceService = (namespace: string) => {
  const client = useQueryClient();

  return useMutation({
    mutationFn: async (slug: string) => {
      return await request.delete(`api/namespaces/${namespace}/services/${slug}`)
        .then(() => slug);
    },
    onSuccess(service: string) {
      client.setQueryData(namespaceKeys.getNamespaceServices(namespace), (services?: Array<Service>) => {
        if (typeof services === 'undefined' || services.length === 0) {
          return [];
        }
        return services.filter(it => it.slug !== service);
      });
      client.removeQueries({
        queryKey: namespaceKeys.getNamespaceService(namespace, service),
      });
    },
  });
};

/**
 * Hook that fetches the trusted issuers of the given namespace.
 */
export const useGetTrustedIssuers = (slug: string, query: TrustedIssuerSearchQuery = {}) => {
  return useQuery(
    queryOptions({
      queryKey: namespaceKeys.getNamespaceTrustedIssuers(slug, query),
      queryFn: async ({ signal }): Promise<PageResponse<TrustedIssuer>> => {
        return await request.get(`api/namespaces/${slug}/trusted-issuers`, { signal, searchParams: { ...query } })
          .json<PageResponse<TrustedIssuer>>();
      },
      placeholderData: previousData => previousData,
    }),
  );
};

/**
 * Hook that fetches a single trusted issuer of the given namespace.
 */
export const useGetTrustedIssuer = (slug: string, id: string) => {
  return useQuery(
    queryOptions({
      queryKey: namespaceKeys.getNamespaceTrustedIssuer(slug, id),
      queryFn: ({ signal }): Promise<TrustedIssuer> => {
        return request.get(`api/namespaces/${slug}/trusted-issuers/${id}`, { signal }).json<TrustedIssuer>();
      },
    }),
  );
};

/**
 * Hook that fetches the trusted issuer presets that are offered by the API for the given namespace.
 */
export const useGetTrustedIssuerPresets = (slug: string) => {
  return useQuery(
    queryOptions({
      queryKey: namespaceKeys.getNamespaceTrustedIssuerPresets(slug),
      queryFn: async (): Promise<Array<TrustedIssuerPreset>> => {
        const response = await request.get(`api/namespaces/${slug}/trusted-issuers/presets`)
          .json<CollectionResponse<TrustedIssuerPreset>>();
        return response.data;
      },
      staleTime: Infinity,
    }),
  );
};

/**
 * Hook that creates a trusted issuer from the manually entered values.
 */
export const useCreateTrustedIssuer = (slug: string) => {
  const client = useQueryClient();

  return useMutation({
    mutationFn: (payload: CreateTrustedIssuer): Promise<TrustedIssuer> => {
      return request.post(`api/namespaces/${slug}/trusted-issuers`, { json: payload }).json<TrustedIssuer>();
    },
    onSuccess() {
      return client.invalidateQueries({ queryKey: namespaceKeys.getNamespaceTrustedIssuers(slug) });
    },
  });
};

/**
 * Hook that creates a trusted issuer from the preset with the given identifier.
 */
export const useApplyTrustedIssuerPreset = (slug: string, preset: string) => {
  const client = useQueryClient();

  return useMutation({
    mutationFn: (payload: ApplyTrustedIssuerPreset): Promise<TrustedIssuer> => {
      return request.post(`api/namespaces/${slug}/trusted-issuers/presets/${preset}`, { json: payload }).json<TrustedIssuer>();
    },
    onSuccess() {
      return client.invalidateQueries({ queryKey: namespaceKeys.getNamespaceTrustedIssuers(slug) });
    },
  });
};

/**
 * Hook that starts the consent flow of the preset with the given identifier. It returns the provider page
 * where the admin grants the consent.
 */
export const useStartTrustedIssuerConsent = (slug: string, preset: string) => {
  return useMutation({
    mutationFn: (payload: StartTrustedIssuerConsent): Promise<TrustedIssuerConsentStarted> => {
      return request.post(`api/namespaces/${slug}/trusted-issuers/presets/${preset}/consent`, { json: payload })
        .json<TrustedIssuerConsentStarted>();
    },
  });
};

/**
 * Hook that completes the consent flow of the preset with the given identifier. The namespace is not known
 * up front, it is returned together with the created trusted issuer.
 */
export const useCompleteTrustedIssuerConsent = (preset: string) => {
  const client = useQueryClient();

  return useMutation({
    mutationFn: (payload: CompleteTrustedIssuerConsent): Promise<TrustedIssuerConsentCompleted> => {
      return request.post(`api/trusted-issuers/presets/${preset}/consent`, { json: payload })
        .json<TrustedIssuerConsentCompleted>();
    },
    onSuccess({ namespace }: TrustedIssuerConsentCompleted) {
      return client.invalidateQueries({ queryKey: namespaceKeys.getNamespaceTrustedIssuers(namespace) });
    },
  });
};

/**
 * Hook that updates the trusted issuer with the given identifier.
 */
export const useUpdateTrustedIssuer = (slug: string, id: string) => {
  const client = useQueryClient();

  return useMutation({
    mutationFn: (payload: CreateTrustedIssuer): Promise<TrustedIssuer> => {
      return request.put(`api/namespaces/${slug}/trusted-issuers/${id}`, { json: payload }).json<TrustedIssuer>();
    },
    onSuccess(issuer: TrustedIssuer) {
      client.setQueryData(namespaceKeys.getNamespaceTrustedIssuer(slug, id), issuer);
      return client.invalidateQueries({ queryKey: namespaceKeys.getNamespaceTrustedIssuers(slug) });
    },
  });
};

/**
 * Hook that removes the trusted issuer with the given identifier from the namespace.
 */
export const useRemoveTrustedIssuer = (slug: string) => {
  const client = useQueryClient();

  return useMutation({
    mutationFn: async (id: string) => {
      await request.delete(`api/namespaces/${slug}/trusted-issuers/${id}`);
      return id;
    },
    onSuccess(id: string) {
      client.removeQueries({ queryKey: namespaceKeys.getNamespaceTrustedIssuer(slug, id) });
      return client.invalidateQueries({ queryKey: namespaceKeys.getNamespaceTrustedIssuers(slug) });
    },
  });
};
