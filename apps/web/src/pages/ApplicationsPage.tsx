import { Stack, Text, Title } from '@mantine/core';
import { useLoaderData } from 'react-router';
import type { Me } from '../api/client';

/** The applicant's area. A placeholder until phase 4 adds applications and uploads. */
export function ApplicationsPage() {
  const me = useLoaderData<Me>();

  return (
    <Stack gap="sm">
      <Title order={1}>Your applications</Title>
      <Text>Hello, {me.name}. You don’t have any applications yet.</Text>
      <Text c="dimmed">Starting an application and uploading documents come next.</Text>
    </Stack>
  );
}
