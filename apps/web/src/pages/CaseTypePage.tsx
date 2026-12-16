import { Alert, Anchor, Badge, Box, Group, List, Stack, Text, Title } from '@mantine/core';
import { Link, useLoaderData } from 'react-router';
import type { CaseType, Field } from '../api/client';
import { usePageTitle } from '../app/usePageTitle';
import styles from '../casetypes/CaseType.module.css';
import { describeField, describeFiles } from '../casetypes/describe';

/**
 * One kind of application: the documents to upload and the details to give, drawn from its case
 * type, not written into the page. Read-only for now; the form that submits comes in phase 4.
 */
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

      <Alert color="blue" title="Not open yet">
        This is what the application will ask for. Uploading documents and sending it come next.
      </Alert>

      <Stack gap="sm" component="section" aria-labelledby="documents">
        <Title order={2} id="documents">
          Documents to upload
        </Title>
        <List listStyleType="none" spacing="sm">
          {caseType.documents.map((document) => (
            <List.Item key={document.id}>
              <Box className={styles.document}>
                <Title order={3} size="h4">
                  {document.title}
                </Title>
                {document.help && <Text>{document.help}</Text>}
                <Text size="sm" c="dimmed">
                  {describeFiles(document)}
                </Text>
                <Text size="sm" mt="xs">
                  We read from it: {document.read.map((field) => field.label).join(', ')}.
                </Text>
              </Box>
            </List.Item>
          ))}
        </List>
      </Stack>

      <Stack gap="sm" component="section" aria-labelledby="details">
        <Title order={2} id="details">
          Details you give
        </Title>
        <Text c="dimmed">We check them against what the documents say.</Text>
        <List listStyleType="none" spacing="sm">
          {caseType.form.map((field) => (
            <List.Item key={field.id}>
              <FieldPreview field={field} />
            </List.Item>
          ))}
        </List>
      </Stack>
    </Stack>
  );
}

function FieldPreview({ field }: { field: Field }) {
  return (
    <Stack gap={2}>
      <Group gap="xs">
        <Text fw={600}>{field.label}</Text>
        {!field.required && (
          <Badge variant="light" color="gray">
            Optional
          </Badge>
        )}
      </Group>
      <Text size="sm">{describeField(field)}</Text>
      {field.help && (
        <Text size="sm" c="dimmed">
          {field.help}
        </Text>
      )}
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
