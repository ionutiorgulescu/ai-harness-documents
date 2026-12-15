import { Button, Stack, Text, Title } from '@mantine/core';
import { useLoaderData } from 'react-router';
import { signInUrl, type Me } from '../api/client';
import { SignOutButton } from '../app/Layout';

/**
 * The admins' area. Not linked from public pages; signed-out visitors get a sign-in button, not
 * an automatic redirect to Keycloak. A placeholder until phase 8 adds the review queue.
 */
export function AdminPage() {
  const me = useLoaderData<Me | null>();

  if (me === null) {
    return (
      <Stack gap="sm" align="flex-start">
        <Title order={1}>Admin</Title>
        <Text>Sign in with your admin account and authenticator app.</Text>
        <Button component="a" href={signInUrl('admins')}>
          Sign in as admin
        </Button>
      </Stack>
    );
  }

  if (me.realm !== 'admins') {
    return (
      <Stack gap="sm" align="flex-start">
        <Title order={1}>Admin</Title>
        <Text>
          This area is for admins. You’re signed in as an applicant; to use an admin account, sign
          out first.
        </Text>
        <SignOutButton />
      </Stack>
    );
  }

  return (
    <Stack gap="sm">
      <Title order={1}>Admin</Title>
      <Text>Hello, {me.name}. Nothing needs your review yet.</Text>
      <Text c="dimmed">The review queue comes with the agent.</Text>
    </Stack>
  );
}
