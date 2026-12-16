import { Button, Stack, Text, Title } from '@mantine/core';
import { Link, useLoaderData } from 'react-router';
import type { Me } from '../api/client';

/** The applicant's area. Lists no applications until phase 4 adds them and their uploads. */
export function ApplicationsPage() {
  const me = useLoaderData<Me>();

  return (
    <Stack gap="sm" align="flex-start">
      <Title order={1}>Your applications</Title>
      <Text>Hello, {me.name}. You don’t have any applications yet.</Text>
      <Button component={Link} to="/applications/new">
        Start an application
      </Button>
    </Stack>
  );
}
