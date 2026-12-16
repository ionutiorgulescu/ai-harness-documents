import { Anchor, Button, Container, Group, Paper, Text } from '@mantine/core';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { Link, Outlet } from 'react-router';
import { signOut } from '../api/client';
import { browser, meQuery } from '../session/session';
import styles from './Layout.module.css';

/**
 * Every page's frame, as in ai-harness-lab's console: a header panel with the brand, the
 * signed-in name and "Sign out", then the page in a panel of its own.
 */
export function Layout() {
  // Read from the cache the loaders fill, so the header follows every new answer from /me.
  const { data: me } = useQuery(meQuery);

  return (
    <Container size="md" py="md">
      <Paper component="header" px="lg" py="sm">
        <Group justify="space-between">
          <Anchor component={Link} to="/" className={styles.brand} aria-label="Document checks">
            DOCUMENTS<b>{'//'}</b>CHECK
          </Anchor>
          {me && (
            <Group gap="sm">
              <Text size="sm">{me.name}</Text>
              <SignOutButton />
            </Group>
          )}
        </Group>
      </Paper>
      <Paper component="main" p="xl" mt="md">
        <Outlet />
      </Paper>
    </Container>
  );
}

/** Ends the API session, then opens Keycloak's sign-out page, which ends its session too. */
export function SignOutButton() {
  const queryClient = useQueryClient();
  const [state, setState] = useState<'idle' | 'signing-out' | 'failed'>('idle');

  async function handleClick() {
    setState('signing-out');
    try {
      const url = await signOut();
      queryClient.removeQueries({ queryKey: meQuery.queryKey });
      browser.open(url);
    } catch {
      setState('failed');
    }
  }

  return (
    <Group gap="xs">
      {state === 'failed' && (
        <Text size="sm" c="red" role="alert">
          Couldn’t sign out. Try again.
        </Text>
      )}
      <Button
        size="xs"
        variant="default"
        loading={state === 'signing-out'}
        onClick={() => void handleClick()}
      >
        Sign out
      </Button>
    </Group>
  );
}
