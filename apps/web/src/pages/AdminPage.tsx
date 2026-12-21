import { Anchor, Button, List, Stack, Text, Title } from '@mantine/core';
import { Link, useLoaderData } from 'react-router';
import { signInUrl, type AdminApplicationSummary, type Me } from '../api/client';
import { SignOutButton } from '../app/Layout';
import { usePageTitle } from '../app/usePageTitle';
import { sentAt } from '../applications/status';

export type AdminData =
  | { me: null }
  | { me: Me & { realm: 'applicants' } }
  | { me: Me & { realm: 'admins' }; queue: AdminApplicationSummary[] };

/**
 * The admins' area: the applications the agent sent to a person, oldest first. Not linked from
 * public pages; signed-out visitors get a sign-in button, not an automatic redirect to Keycloak.
 */
export function AdminPage() {
  const data = useLoaderData<AdminData>();
  usePageTitle('Admin');

  if (data.me === null) {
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

  if (!('queue' in data)) {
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
    <Stack gap="md">
      <Title order={1}>Waiting for you</Title>
      <Text>
        Hello, {data.me.name}.{' '}
        {data.queue.length === 0
          ? 'Nothing needs your review.'
          : 'The checks couldn’t decide these on their own, oldest first.'}
      </Text>
      {data.queue.length > 0 && (
        <List listStyleType="none" spacing="lg" aria-label="Waiting for you">
          {data.queue.map((application) => (
            <List.Item key={application.id}>
              <Anchor component={Link} to={`/admin/applications/${application.id}`} fw={600}>
                {application.caseType.title}
              </Anchor>
              <Text size="sm" c="dimmed">
                Sent {sentAt(application.sentAt)} · Reference {application.id}
              </Text>
              <List size="sm" spacing={2} aria-label="Why it’s here">
                {(application.sentToAdminBecause ?? []).map((why) => (
                  <List.Item key={why}>{why}</List.Item>
                ))}
              </List>
            </List.Item>
          ))}
        </List>
      )}
    </Stack>
  );
}
