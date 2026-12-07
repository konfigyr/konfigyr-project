'use client';

import { useCallback } from 'react';
import { FormattedMessage } from 'react-intl';
import { useErrorNotification } from '@konfigyr/components/error';
import { CancelLabel, YesLabel } from '@konfigyr/components/messages';
import { useRemoveTrustedIssuer } from '@konfigyr/hooks';
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from '@konfigyr/ui/components/alert-dialog';
import { toast } from '@konfigyr/ui/components/toast';

import type { Namespace, TrustedIssuer } from '@konfigyr/hooks/types';

type Props = {
  namespace: Namespace,
  issuer: TrustedIssuer,
  open: boolean,
  onOpenChange: (open: boolean) => void,
};

export function ConfirmTrustedIssuerDeleteDialog({ namespace, issuer, open, onOpenChange }: Props) {
  const errorNotification = useErrorNotification();
  const { isPending, mutateAsync: removeTrustedIssuer } = useRemoveTrustedIssuer(namespace.slug);

  const onClickConfirm = useCallback(async () => {
    try {
      await removeTrustedIssuer(issuer.id);
    } catch (error) {
      return errorNotification(error);
    }

    toast.add({
      type: 'success',
      title: (
        <FormattedMessage
          defaultMessage="The {name} trusted issuer was successfully deleted."
          description="Success message for deleting of a trusted issuer"
          values={{ name: <strong>{issuer.name}</strong> }}
        />
      ),
    });
  }, [issuer, errorNotification, removeTrustedIssuer]);

  return (
    <AlertDialog open={open} onOpenChange={onOpenChange}>
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle>
            <FormattedMessage
              defaultMessage="Delete {name} trusted issuer"
              values={{ name: <strong>{issuer.name}</strong> }}
              description="Title of the modal that is shown when user tries to delete a trusted issuer"
            />
          </AlertDialogTitle>
          <AlertDialogDescription>
            <FormattedMessage
              defaultMessage="Are you sure you want to delete {name} trusted issuer? Workloads that rely on it will no longer be able to exchange their tokens. This action cannot be undone."
              values={{ name: <strong>{issuer.name}</strong> }}
              description="Confirmation text in the modal that is shown when user tries to delete a trusted issuer"
            />
          </AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel>
            <CancelLabel />
          </AlertDialogCancel>
          <AlertDialogAction onClick={onClickConfirm} disabled={isPending}>
            <YesLabel />
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  );
}
