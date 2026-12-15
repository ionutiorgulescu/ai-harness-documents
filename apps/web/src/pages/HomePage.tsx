import { Alert, Button, Group, Stack, Text, Title } from '@mantine/core';
import { useSearchParams } from 'react-router';
import { signInUrl } from '../api/client';
import { ApiStatus } from '../status/ApiStatus';

/** The public page: what the service is, and the applicants' way in. Admins sign in at /admin. */
export function HomePage() {
  const [search] = useSearchParams();

  return (
    <Stack gap="lg">
      {search.has('signInFailed') && (
        <Alert color="red" title="Sign-in didn’t finish">
          Something went wrong between this site and the sign-in page. Please try again.
        </Alert>
      )}
      <Title order={1}>Document checks</Title>
      <Text c="dimmed">
        Upload documents, and an agent checks them against the rules of a case type.
      </Text>
      <Group>
        {/* Plain links, not client-side navigation: the API redirects to Keycloak. */}
        <Button component="a" href={signInUrl('applicants')}>
          Sign in
        </Button>
        <Button component="a" href={signInUrl('applicants', { register: true })} variant="light">
          Register
        </Button>
      </Group>
      <ApiStatus />
    </Stack>
  );
}
