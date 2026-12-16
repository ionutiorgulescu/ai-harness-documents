import { Anchor, List, Stack, Text, Title } from '@mantine/core';
import { Link, useLoaderData } from 'react-router';
import type { CaseTypeSummary } from '../api/client';
import { usePageTitle } from '../app/usePageTitle';

/** The kinds of application an applicant can start, each linking to what it asks for. */
export function StartApplicationPage() {
  const caseTypes = useLoaderData<CaseTypeSummary[]>();
  usePageTitle('Start an application');

  return (
    <Stack gap="md">
      <Title order={1}>Start an application</Title>
      <Text>Pick what you’re applying for to see the documents and details it asks for.</Text>
      {caseTypes.length === 0 ? (
        <Text c="dimmed">There’s nothing to apply for at the moment.</Text>
      ) : (
        <List listStyleType="none" spacing="md">
          {caseTypes.map((caseType) => (
            <List.Item key={caseType.id}>
              <Anchor component={Link} to={`/applications/new/${caseType.id}`} fw={600}>
                {caseType.title}
              </Anchor>
              {caseType.description && <Text c="dimmed">{caseType.description}</Text>}
            </List.Item>
          ))}
        </List>
      )}
      <Anchor component={Link} to="/applications">
        Back to your applications
      </Anchor>
    </Stack>
  );
}
