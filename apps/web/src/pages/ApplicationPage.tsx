import { Anchor, Badge, Group, List, Stack, Table, Text, Title } from '@mantine/core';
import { useQuery } from '@tanstack/react-query';
import { Link, useLoaderData } from 'react-router';
import { ownDocumentUrl, type Application, type CaseType, type TimelineStep } from '../api/client';
import { usePageTitle } from '../app/usePageTitle';
import { worthPolling } from '../applications/polling';
import { applicationQuery } from '../applications/queries';
import { sentAt, STATUS, STATUS_COLOR } from '../applications/status';

export interface ApplicationData {
  application: Application | null;
  caseType: CaseType | null;
}

/**
 * One of the applicant's applications, as sent. Field labels come from the case type when it is
 * still the version the application was sent with; otherwise the field ids are shown. While it is
 * on its way the page asks again every few seconds, so the status and timeline move by themselves
 * (ADR 0045).
 */
export function ApplicationPage() {
  const loaded = useLoaderData<ApplicationData>();
  const { caseType } = loaded;
  // The loader filled the cache; this keeps it fresh until the application stops moving.
  const live = useQuery({
    ...applicationQuery(loaded.application?.id ?? ''),
    enabled: loaded.application !== null,
    refetchOnMount: false, // the loader has just fetched it
  });
  const application = live.data ?? loaded.application;
  usePageTitle(application?.caseType.title ?? 'Not found');

  if (application === null) {
    return (
      <Stack gap="sm" align="flex-start">
        <Title order={1}>Not found</Title>
        <Text>You have no application with this address.</Text>
        <BackLink />
      </Stack>
    );
  }

  const sameVersion = caseType?.version === application.caseType.version;
  const label = (id: string) =>
    (sameVersion ? caseType.form.find((field) => field.id === id)?.label : undefined) ?? id;

  return (
    <Stack gap="lg">
      <Stack gap="xs">
        <BackLink />
        <Title order={1}>{application.caseType.title}</Title>
        <Group gap="sm">
          {/* Announced when it changes by itself. */}
          <div role="status">
            <Badge variant="light" color={STATUS_COLOR[application.status]}>
              {STATUS[application.status]}
            </Badge>
          </div>
          <Text size="sm" c="dimmed">
            Sent {sentAt(application.sentAt)} · Reference {application.id}
          </Text>
        </Group>
      </Stack>

      <Outcome application={application} />

      <Stack gap="sm" component="section" aria-labelledby="timeline">
        <Title order={2} id="timeline">
          What has happened
        </Title>
        <List spacing="xs" type="ordered" listStyleType="none">
          {application.timeline.map((step) => (
            <List.Item key={step.step}>
              {STEP[step.step]}{' '}
              <Text span size="sm" c="dimmed">
                <time dateTime={step.at}>{sentAt(step.at)}</time>
              </Text>
            </List.Item>
          ))}
        </List>
        {worthPolling(application) && (
          <Text size="sm" c="dimmed">
            This page updates itself while your application is on its way.
          </Text>
        )}
      </Stack>

      <Stack gap="sm" component="section" aria-labelledby="documents">
        <Title order={2} id="documents">
          Documents
        </Title>
        <List spacing="xs">
          {application.documents.map((document) => (
            <List.Item key={document.id}>
              <Anchor
                href={ownDocumentUrl(application.id, document.id)}
                target="_blank"
                rel="noopener"
              >
                {document.title}
              </Anchor>{' '}
              <Text span size="sm" c="dimmed">
                ({KIND[document.contentType]}, {size(document.sizeBytes)}, opens in a new tab)
              </Text>
            </List.Item>
          ))}
        </List>
      </Stack>

      <Stack gap="sm" component="section" aria-labelledby="details">
        <Title order={2} id="details">
          Details you gave
        </Title>
        <Table variant="vertical" layout="fixed" withTableBorder>
          <Table.Tbody>
            {Object.entries(application.values).map(([id, value]) => (
              <Table.Tr key={id}>
                <Table.Th scope="row" w="40%">
                  {label(id)}
                </Table.Th>
                <Table.Td>
                  {typeof value === 'boolean' ? (value ? 'Yes' : 'No') : String(value)}
                </Table.Td>
              </Table.Tr>
            ))}
          </Table.Tbody>
        </Table>
      </Stack>
    </Stack>
  );
}

/** Each step in the applicant's words; none says whether the checks or a person decided. */
const STEP: Record<TimelineStep['step'], string> = {
  sent: 'Sent',
  read: 'Documents read',
  'with-admin': 'Passed to a person for review',
  accepted: 'Accepted',
  rejected: 'Not accepted',
};

const KIND: Record<Application['documents'][number]['contentType'], string> = {
  'application/pdf': 'PDF',
  'image/jpeg': 'JPEG',
  'image/png': 'PNG',
};

function size(bytes: number): string {
  return bytes < 1024 * 1024
    ? `${Math.max(1, Math.round(bytes / 1024))} KB`
    : `${(bytes / 1024 / 1024).toFixed(1)} MB`;
}

/** What the outcome means for the applicant; nothing while it is still on its way. */
function Outcome({ application }: { application: Application }) {
  switch (application.status) {
    case 'accepted':
      return <Text>Your application was checked and accepted.</Text>;
    case 'with-admin':
      return (
        <Text>
          The checks couldn’t decide everything on their own, so a person will look at your
          application. We’ll email you when it’s decided.
        </Text>
      );
    case 'rejected':
      return (
        <Stack gap="sm" component="section" aria-labelledby="outcome">
          <Title order={2} id="outcome">
            Why it wasn’t accepted
          </Title>
          <List spacing="xs">
            {(application.reasons ?? []).map((reason) => (
              <List.Item key={reason}>{reason}</List.Item>
            ))}
          </List>
          <Text>You can send a new application with these corrected.</Text>
        </Stack>
      );
    default:
      return null;
  }
}

function BackLink() {
  return (
    <Anchor component={Link} to="/applications">
      Back to your applications
    </Anchor>
  );
}
