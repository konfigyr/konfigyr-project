import { Link } from '@tanstack/react-router';
import {
  Breadcrumb,
  BreadcrumbItem,
  BreadcrumbLink,
  BreadcrumbList,
  BreadcrumbPage,
  BreadcrumbSeparator,
} from '@konfigyr/ui/components/breadcrumb';
import { TrustedIssuersTitle } from './messages';

import type { ReactNode } from 'react';
import type { Namespace } from '@konfigyr/hooks/types';

export function TrustedIssuersBreadcrumbs({ namespace, children }: { namespace: Namespace, children: ReactNode }) {
  return (
    <Breadcrumb>
      <BreadcrumbList>
        <BreadcrumbItem>
          <BreadcrumbLink
            render={
              <Link
                to="/namespace/$namespace/trusted-issuers"
                params={{ namespace: namespace.slug }}
              >
                <TrustedIssuersTitle />
              </Link>
            }
          />
        </BreadcrumbItem>
        <BreadcrumbSeparator />
        <BreadcrumbItem>
          <BreadcrumbPage>
            {children}
          </BreadcrumbPage>
        </BreadcrumbItem>
      </BreadcrumbList>
    </Breadcrumb>
  );
}
