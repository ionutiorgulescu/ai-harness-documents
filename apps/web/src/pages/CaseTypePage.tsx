import { Anchor, Stack, Text, Title } from '@mantine/core';
import { Link, useLoaderData } from 'react-router';
import type { CaseType } from '../api/client';
import { usePageTitle } from '../app/usePageTitle';
import { ApplicationForm } from '../applications/ApplicationForm';

/** One kind of application: its form, drawn from its case type, not written into the page. */
export function CaseTypePage() {
  const caseType = useLoaderData<CaseType | null>();
  usePageTitle(caseType?.title ?? 'Not found');

  if (caseType === null) {
    return (
      <Stack gap="sm" align="flex-start">
        <Title order={1}>Not found</Title>
        <Text>There’s no application of this kind.</Text>
        <AllTypesLink />
      </Stack>
    );
  }

  return (
    <Stack gap="lg">
      <Stack gap="xs">
        <AllTypesLink />
        <Title order={1}>{caseType.title}</Title>
        {caseType.description && <Text>{caseType.description}</Text>}
      </Stack>
      {/* A new form, with a new key, for each case type (ADR 0031). */}
      <ApplicationForm key={`${caseType.id}@${caseType.version}`} caseType={caseType} />
    </Stack>
  );
}

function AllTypesLink() {
  return (
    <Anchor component={Link} to="/applications/new">
      All applications you can start
    </Anchor>
  );
}
