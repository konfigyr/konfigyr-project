import { afterEach, describe, expect, test, vi } from 'vitest';
import { HttpResponse, http } from 'msw/http';
import { server } from '@konfigyr/test/helpers/server';
import { renderComponentWithRouter } from '@konfigyr/test/helpers/router';
import { applications, namespaces } from '@konfigyr/test/helpers/mocks';
import { cleanup, waitFor } from '@testing-library/react';
import {
  NamespaceApplicationArticle,
  NamespaceApplications,
} from '@konfigyr/components/namespace/applications/applications';

describe('components | namespace | applications | <NamespaceApplications/>', () => {
  afterEach(() => cleanup());

  test('should render namespace applications with loading state', () => {
    const result = renderComponentWithRouter(
      <NamespaceApplications namespace={namespaces.konfigyr} />,
    );

    expect(result.getByText('Namespace applications')).toBeInTheDocument();
    expect(result.container.querySelector('[data-slot="namespace-application-skeleton"]')).toBeInTheDocument();
  });

  test('should render an empty namespace applications component', async () => {
    const result = renderComponentWithRouter(
      <NamespaceApplications namespace={namespaces.johnDoe} />,
    );

    await waitFor(() => {
      expect(result.getByText('Your namespace has no applications yet.')).toBeInTheDocument();
    });
  });

  test('should render namespace applications when loaded', async () => {
    const result = renderComponentWithRouter(
      <NamespaceApplications namespace={namespaces.konfigyr} />,
    );

    await waitFor(() => {
      expect(result.queryByText('konfigyr test')).toBeInTheDocument();
      expect(result.queryByText('This application has no expiration date')).toBeInTheDocument();
    });
  });

  test('should render <NamespaceApplicationArticle /> component', async () => {
    const { getByText } = renderComponentWithRouter(
      <NamespaceApplicationArticle namespace={namespaces.konfigyr} application={applications.konfigyr} />,
    );

    await waitFor(() => {
      expect(getByText(applications.konfigyr.name)).toBeInTheDocument();
      expect(getByText('This application has no expiration date')).toBeInTheDocument();
    });
  });

  test('should show SERVICE_ACCOUNT badge in list item', () => {
    const { getByText } = renderComponentWithRouter(
      <NamespaceApplicationArticle namespace={namespaces.konfigyr} application={applications.konfigyr} />,
    );

    expect(getByText('Service Account')).toBeInTheDocument();
  });

  test('should show AGENT badge in list item', () => {
    const { getByText } = renderComponentWithRouter(
      <NamespaceApplicationArticle namespace={namespaces.konfigyr} application={applications.agentApplication} />,
    );

    expect(getByText('AI Agent')).toBeInTheDocument();
  });

  test('should show WORKLOAD badge in list item', () => {
    const { getByText } = renderComponentWithRouter(
      <NamespaceApplicationArticle namespace={namespaces.konfigyr} application={applications.workloadApplication} />,
    );

    expect(getByText('Workload Identity')).toBeInTheDocument();
  });

  test('should request the page from the pageable and render the pagination', async () => {
    const requested = vi.fn();

    server.use(
      http.get('http://localhost/api/namespaces/:slug/applications', ({ request }) => {
        requested(Object.fromEntries(new URL(request.url).searchParams));

        return HttpResponse.json({
          data: [applications.konfigyr],
          metadata: { size: 5, number: 2, total: 12, pages: 3 },
        });
      }),
    );

    const result = renderComponentWithRouter(
      <NamespaceApplications namespace={namespaces.konfigyr} pageable={{ page: 2, size: 5 }} />,
    );

    expect(await result.findByText('konfigyr test')).toBeInTheDocument();
    expect(requested).toHaveBeenCalledWith({ page: '2', size: '5' });
    expect(result.getByRole('link', { name: '3' })).toBeInTheDocument();
  });
});
