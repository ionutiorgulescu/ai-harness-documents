import { Anchor, Box, Button, Container, Group, Text } from '@mantine/core';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { Link, Outlet } from 'react-router';
import { signOut } from '../api/client';
import { browser, meQuery } from '../session/session';

/** Every page's frame: the header, with the signed-in name and "Sign out", then the page. */
export function Layout() {
  // Read from the cache the loaders fill, so the header follows every new answer from /me.
  const { data: me } = useQuery(meQuery);

  return (
    <>
      <Box
        component="header"
        py="sm"
        style={{ borderBottom: '1px solid var(--mantine-color-gray-3)' }}
      >
        <Container size="md">
          <Group justify="space-between">
            <Anchor component={Link} to="/" fw={600} c="inherit" underline="never">
              Document checks
            </Anchor>
            {me && (
              <Group gap="sm">
                <Text size="sm">{me.name}</Text>
                <SignOutButton />
              </Group>
            )}
          </Group>
        </Container>
      </Box>
      <Container size="md" py="xl" component="main">
        <Outlet />
      </Container>
    </>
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
