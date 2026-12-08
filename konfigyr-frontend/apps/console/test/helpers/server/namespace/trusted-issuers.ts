import { HttpResponse, http } from 'msw/http';
import { namespaces, trustedIssuers } from '../../mocks';

const getAll = http.get('http://localhost/api/namespaces/:slug/trusted-issuers', ({ params }) => {
  const result = [];

  if (params['slug'] === namespaces.konfigyr.slug) {
    result.push(trustedIssuers.azureIssuer, trustedIssuers.inactiveIssuer);
  }

  return HttpResponse.json({
    data: result,
    metadata: { size: 20, number: 1, total: result.length, pages: 1 },
  });
});

const get = http.get('http://localhost/api/namespaces/:slug/trusted-issuers/:id', ({ params }) => {
  if (params['slug'] === namespaces.konfigyr.slug) {
    for (const issuer of [trustedIssuers.azureIssuer, trustedIssuers.inactiveIssuer]) {
      if (issuer.id === params['id']) {
        return HttpResponse.json(issuer);
      }
    }
  }

  return HttpResponse.json({
    status: 404,
    title: 'Not found',
    detail: `Trusted issuer with identifier '${params['id']}' not found.`,
  }, { status: 404 });
});

const update = http.put('http://localhost/api/namespaces/:slug/trusted-issuers/:id', async ({ request, params }) => {
  const body = await request.clone().json() as Record<string, unknown>;

  return HttpResponse.json({ ...trustedIssuers.azureIssuer, id: params['id'], ...body });
});

const remove = http.delete('http://localhost/api/namespaces/:slug/trusted-issuers/:id', ({ params }) => {
  if (params['slug'] === namespaces.konfigyr.slug && params['id'] === trustedIssuers.azureIssuer.id) {
    return new HttpResponse(null, { status: 204 });
  }

  return HttpResponse.json({
    status: 404,
    title: 'Not found',
    detail: `Trusted issuer with identifier '${params['id']}' not found.`,
  }, { status: 404 });
});

const presets = http.get('http://localhost/api/namespaces/:slug/trusted-issuers/presets', ({ params }) => {
  const result = [];

  if (params['slug'] === namespaces.konfigyr.slug) {
    result.push(trustedIssuers.azurePreset);
  }

  return HttpResponse.json({ data: result });
});

const create = http.post('http://localhost/api/namespaces/:slug/trusted-issuers', async ({ request }) => {
  const body = await request.clone().json() as Record<string, unknown>;

  return HttpResponse.json({ id: 'created-issuer-id', active: true, ...body }, { status: 201 });
});

const apply = http.post(
  'http://localhost/api/namespaces/:slug/trusted-issuers/presets/:preset',
  async ({ request }) => {
    const body = await request.clone().json() as { name: string };

    return HttpResponse.json({ ...trustedIssuers.azureIssuer, id: 'created-issuer-id', name: body.name }, { status: 201 });
  },
);

const startConsent = http.post(
  'http://localhost/api/namespaces/:slug/trusted-issuers/presets/:preset/consent',
  ({ params }) => HttpResponse.json({
    consentUri: `https://login.microsoftonline.com/organizations/adminconsent?client_id=konfigyr&state=${params['slug']}-state`,
  }),
);

/*
 * Completes the consent of the "konfigyr-state" state. Other states respond with the problem that the API
 * returns for an invalid, expired or used state.
 */
const completeConsent = http.post(
  'http://localhost/api/trusted-issuers/presets/:preset/consent',
  async ({ request }) => {
    const body = await request.clone().json() as { state: string };

    if (body.state === 'konfigyr-state') {
      return HttpResponse.json({
        namespace: namespaces.konfigyr.slug,
        issuer: { ...trustedIssuers.azureIssuer, id: 'consented-issuer-id' },
      }, { status: 201 });
    }

    return HttpResponse.json({
      status: 400,
      title: 'Bad Request',
      detail: 'Consent for the \'azure\' trusted issuer preset failed: state is invalid, expired or already used',
    }, { status: 400 });
  },
);

export default [
  getAll,
  presets,
  get,
  update,
  remove,
  create,
  apply,
  startConsent,
  completeConsent,
];
