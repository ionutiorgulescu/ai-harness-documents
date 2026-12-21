import { Alert, Anchor, Badge, Button, Group, List, Stack, Text, Title } from '@mantine/core';
import { useQuery } from '@tanstack/react-query';
import { Link, useLoaderData, useLocation } from 'react-router';
import type { ApplicationSummary, Me } from '../api/client';
import { usePageTitle } from '../app/usePageTitle';
import { applicationsQuery } from '../applications/queries';
import { sentAt, STATUS, STATUS_COLOR } from '../applications/status';

export interface ApplicationsData {
  me: Me;
  applications: ApplicationSummary[];
}

/**
 * The applicant's area: their applications, newest first, and a way to start another. Statuses
 * update themselves while an application is on its way.
 */
export function ApplicationsPage() {
  const loaded = useLoaderData<ApplicationsData>();
  const { me } = loaded;
  // The loader filled the cache; this keeps it fresh while an application moves (ADR 0045).
  const applications =
    useQuery({ ...applicationsQuery, refetchOnMount: false }).data ?? loaded.applications;
  const sent = (useLocation().state as { sent?: string } | null)?.sent;
  usePageTitle('Your applications');

  return (
    <Stack gap="md">
      <Title order={1}>Your applications</Title>
      {sent !== undefined && (
        <Alert color="teal" title="Application sent">
          We received it and are checking it now. We’ve emailed {me.email} to confirm.
        </Alert>
      )}
      {applications.length === 0 ? (
        <Text>Hello, {me.name}. You don’t have any applications yet.</Text>
      ) : (
        <List listStyleType="none" spacing="md" aria-label="Your applications">
          {applications.map((application) => (
            <List.Item key={application.id}>
              <Group gap="sm">
                <Anchor component={Link} to={`/applications/${application.id}`} fw={600}>
                  {application.caseType.title}
                </Anchor>
                <Badge variant="light" color={STATUS_COLOR[application.status]}>
                  {STATUS[application.status]}
                </Badge>
              </Group>
              <Text size="sm" c="dimmed">
                Sent {sentAt(application.sentAt)}
              </Text>
            </List.Item>
          ))}
        </List>
      )}
      <Button component={Link} to="/applications/new" style={{ alignSelf: 'flex-start' }}>
        Start an application
      </Button>
    </Stack>
  );
}
