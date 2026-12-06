import { setupServer } from 'msw/node';
import account from './server/account';
import changeRequests from './server/change-requests';
import kms from './server/kms';
import memberships from './server/memberships';
import namespaces from './server/namespaces';
import applications from './server/namespace/applications';
import artifacts from './server/namespace/artifacts';
import groups from './server/namespace/groups';
import invitations from './server/namespace/invitations';
import transfers from './server/namespace/transfers';
import trustedIssuers from './server/namespace/trusted-issuers';
import audit from './server/audit';
import dashboard from './server/dashboard';
import oidc from './server/oidc';
import proxy from './server/proxy';
import services from './server/services';
import vault from './server/vault';

export const handlers = [
  ...account,
  ...changeRequests,
  ...kms,
  ...memberships,
  ...namespaces,
  ...applications,
  ...artifacts,
  ...groups,
  ...invitations,
  ...transfers,
  ...trustedIssuers,
  ...audit,
  ...dashboard,
  ...oidc,
  ...proxy,
  ...services,
  ...vault,
];

export const server = setupServer(...handlers);
