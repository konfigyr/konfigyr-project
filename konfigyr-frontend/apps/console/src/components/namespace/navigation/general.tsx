import {
  ActivityIcon,
  MonitorCloudIcon,
  MonitorIcon,
  SendIcon,
  Settings2Icon,
  ShieldCheckIcon,
  UsersIcon,
} from 'lucide-react';
import { NamespaceOverviewModuleLabel } from '@konfigyr/components/messages/modules';
import {
  SidebarGroup,
  SidebarGroupContent,
  SidebarGroupLabel,
  SidebarMenu,
  SidebarMenuButton,
  SidebarMenuItem,
} from '@konfigyr/ui/components/sidebar';
import { Link } from '@tanstack/react-router';

import type { Namespace } from '@konfigyr/hooks/types';

export function NamespaceNavigationMenu({ namespace }: { namespace: Namespace }) {
  return (
    <SidebarGroup>
      <SidebarGroupContent>
        <SidebarGroupLabel>
          <NamespaceOverviewModuleLabel />
        </SidebarGroupLabel>
        <SidebarMenu>
          <SidebarMenuItem>
            <SidebarMenuButton render={
              <Link
                to="/namespace/$namespace"
                params={{ namespace: namespace.slug }}
                className="truncate"
                activeOptions={{ exact: true }}
                activeProps={{ 'data-active': true }}
              >
                <MonitorIcon /> Overview
              </Link>
            } />
          </SidebarMenuItem>
          <SidebarMenuItem>
            <SidebarMenuButton render={
              <Link
                to="/namespace/$namespace/members"
                params={{ namespace: namespace.slug }}
                className="truncate"
                activeProps={{ 'data-active': true }}
              >
                <UsersIcon /> Members
              </Link>
            } />
          </SidebarMenuItem>
          <SidebarMenuItem>
            <SidebarMenuButton render={
              <Link
                to="/namespace/$namespace/invitations"
                params={{ namespace: namespace.slug }}
                className="truncate"
                activeProps={{ 'data-active': true }}
              >
                <SendIcon /> Invitations
              </Link>
            } />
          </SidebarMenuItem>
          <SidebarMenuItem>
            <SidebarMenuButton render={
              <Link
                to="/namespace/$namespace/settings"
                params={{ namespace: namespace.slug }}
                className="truncate"
                activeProps={{ 'data-active': true }}
              >
                <Settings2Icon /> Settings
              </Link>
            } />
          </SidebarMenuItem>
          <SidebarMenuItem>
            <SidebarMenuButton render={
              <Link
                to="/namespace/$namespace/applications"
                params={{ namespace: namespace.slug }}
                className="truncate"
                activeProps={{ 'data-active': true }}
              >
                <MonitorCloudIcon /> Applications
              </Link>
            } />
          </SidebarMenuItem>
          <SidebarMenuItem>
            <SidebarMenuButton render={
              <Link
                to="/namespace/$namespace/trusted-issuers"
                params={{ namespace: namespace.slug }}
                className="truncate"
                activeProps={{ 'data-active': true }}
              >
                <ShieldCheckIcon /> Trusted issuers
              </Link>
            } />
          </SidebarMenuItem>
          <SidebarMenuItem>
            <SidebarMenuButton render={
              <Link
                to="/namespace/$namespace/audit"
                params={{ namespace: namespace.slug }}
                className="truncate"
                activeProps={{ 'data-active': true }}
              >
                <ActivityIcon /> Audit logs
              </Link>
            } />
          </SidebarMenuItem>
        </SidebarMenu>
      </SidebarGroupContent>
    </SidebarGroup>
  );
}
