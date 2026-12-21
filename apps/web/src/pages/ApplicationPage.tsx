import { Anchor, Badge, Group, List, Stack, Table, Text, Title } from '@mantine/core';
import { Link, useLoaderData } from 'react-router';
import type { Application, CaseType } from '../api/client';
import { usePageTitle } from '../app/usePageTitle';
import { sentAt, STATUS, STATUS_COLOR } from '../applications/status';

export interface ApplicationData {
  application: Application | null;
  caseType: CaseType | null;
}

/**
 * One of the applicant's applications, as sent. Field labels come from the case type when it is
 * still the version the application was sent with; otherwise the field ids are shown.
 */
export function ApplicationPage() {
  const { application, caseType } = useLoaderData<ApplicationData>();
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
          <Badge variant="light" color={STATUS_COLOR[application.status]}>
            {STATUS[application.status]}
          </Badge>
          <Text size="sm" c="dimmed">
            Sent {sentAt(application.sentAt)} · Reference {application.id}
          </Text>
        </Group>
      </Stack>

      <Outcome application={application} />

      <Stack gap="sm" component="section" aria-labelledby="documents">
        <Title order={2} id="documents">
          Documents
        </Title>
        <List spacing="xs">
          {application.documents.map((document) => (
            <List.Item key={document.id}>
              {document.title}{' '}
              <Text span size="sm" c="dimmed">
                ({KIND[document.contentType]}, {size(document.sizeBytes)})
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
