import {
  Alert,
  Anchor,
  Badge,
  Button,
  Group,
  List,
  Stack,
  Table,
  Text,
  Textarea,
  Title,
} from '@mantine/core';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { Link, useLoaderData, useRevalidator } from 'react-router';
import {
  documentUrl,
  reviewApplication,
  type AdminApplication,
  type AdminDocument,
  type CaseType,
  type ReviewRequest,
  type RuleOutcome,
} from '../api/client';
import { adminKey } from '../admin/queries';
import { ANSWER, RESULT, RESULT_COLOR, shown } from '../admin/words';
import { usePageTitle } from '../app/usePageTitle';
import { sentAt, STATUS, STATUS_COLOR } from '../applications/status';

export interface AdminApplicationData {
  application: AdminApplication | null;
  caseType: CaseType | null;
}

/**
 * One application as an admin reviews it: why it's here first, the decision, then the documents
 * with what was read from them, the details the applicant typed, and every rule's result. Opening
 * this page and each file is logged by the API (ADR 0044).
 */
export function AdminApplicationPage() {
  const { application, caseType } = useLoaderData<AdminApplicationData>();
  usePageTitle(application?.caseType.title ?? 'Not found');

  if (application === null) {
    return (
      <Stack gap="sm" align="flex-start">
        <Title order={1}>Not found</Title>
        <Text>There is no application with this address.</Text>
        <BackLink />
      </Stack>
    );
  }

  const labels = fieldLabels(caseType, application);
  const why = application.rules.filter((rule) => rule.sentToAdmin);

  return (
    <Stack gap="xl">
      <Stack gap="xs">
        <BackLink />
        <Title order={1}>{application.caseType.title}</Title>
        <Group gap="sm">
          <Badge variant="light" color={STATUS_COLOR[application.status]}>
            {STATUS[application.status]}
          </Badge>
          <Text size="sm" c="dimmed">
            Sent {sentAt(application.sentAt)} · Reference {application.id}
            {application.applicantEmail !== null && <> · {application.applicantEmail}</>}
          </Text>
        </Group>
      </Stack>

      <Stack gap="sm" component="section" aria-labelledby="why">
        <Title order={2} id="why">
          Why it’s with you
        </Title>
        {why.length === 0 ? (
          <Text>No rule sent it to a person.</Text>
        ) : (
          <List spacing="md">
            {why.map((rule) => (
              <List.Item key={rule.id}>
                <RuleSummary rule={rule} labels={labels} />
              </List.Item>
            ))}
          </List>
        )}
      </Stack>

      <Decide application={application} />

      <Stack gap="md" component="section" aria-labelledby="documents">
        <Title order={2} id="documents">
          Documents
        </Title>
        {application.documents.map((document) => (
          <DocumentRead
            key={document.id}
            applicationId={application.id}
            document={document}
            labels={labels}
          />
        ))}
      </Stack>

      <Stack gap="sm" component="section" aria-labelledby="details">
        <Title order={2} id="details">
          Details the applicant gave
        </Title>
        <Table variant="vertical" layout="fixed" withTableBorder>
          <Table.Tbody>
            {Object.entries(application.values).map(([id, value]) => (
              <Table.Tr key={id}>
                <Table.Th scope="row" w="40%">
                  {labels(id)}
                </Table.Th>
                <Table.Td>{shown(value)}</Table.Td>
              </Table.Tr>
            ))}
          </Table.Tbody>
        </Table>
      </Stack>

      <Stack gap="sm" component="section" aria-labelledby="rules">
        <Title order={2} id="rules">
          Every rule
        </Title>
        <Table withTableBorder>
          <Table.Thead>
            <Table.Tr>
              <Table.Th scope="col">Rule</Table.Th>
              <Table.Th scope="col">Result</Table.Th>
            </Table.Tr>
          </Table.Thead>
          <Table.Tbody>
            {application.rules.map((rule) => (
              <Table.Tr key={rule.id}>
                <Table.Td>
                  <RuleSummary rule={rule} labels={labels} />
                </Table.Td>
                <Table.Td>
                  <Badge variant="light" color={RESULT_COLOR[rule.result]}>
                    {RESULT[rule.result]}
                  </Badge>
                </Table.Td>
              </Table.Tr>
            ))}
          </Table.Tbody>
        </Table>
      </Stack>
    </Stack>
  );
}

/**
 * Labels from the case type when it is still the version the application was sent with, for
 * form fields and fields read from documents alike; otherwise the ids.
 */
function fieldLabels(caseType: CaseType | null, application: AdminApplication) {
  const labels = new Map<string, string>();
  if (caseType?.version === application.caseType.version) {
    for (const field of caseType.form) {
      labels.set(field.id, field.label);
      labels.set(`form.${field.id}`, field.label); // as rules name it
    }
    for (const document of caseType.documents) {
      for (const field of document.read) {
        labels.set(field.id, field.label);
        labels.set(`${document.id}.${field.id}`, field.label); // as rules name it
      }
    }
  }
  return (id: string) => labels.get(id) ?? id;
}

/** A rule's text, and what it was checked against: the values compared, or the model's answer. */
function RuleSummary({ rule, labels }: { rule: RuleOutcome; labels: (id: string) => string }) {
  return (
    <Stack gap={2}>
      <Text fw={500}>{rule.reason}</Text>
      {rule.kind === 'fixed' ? (
        <Text size="sm" c="dimmed">
          {(rule.fields ?? []).map(labels).join(', ')}
          {rule.values !== undefined && rule.values.length > 0 && (
            <>: {rule.values.map((value) => shown(value)).join(' · ')}</>
          )}
          {rule.missing !== undefined && rule.missing.length > 0 && (
            <> — not read: {rule.missing.map(labels).join(', ')}</>
          )}
        </Text>
      ) : (
        <Text size="sm" c="dimmed">
          Asked: “{rule.question}” — {rule.answer === undefined ? '—' : ANSWER[rule.answer]}
          {rule.evidence !== undefined && (
            <>
              {' '}
              (“{rule.evidence}”{rule.page !== undefined && <>, page {rule.page}</>})
            </>
          )}
          {rule.unsureReason !== undefined && <> — {rule.unsureReason}</>}
        </Text>
      )}
    </Stack>
  );
}

/** A file, a link that opens it in a new tab, and every field read from it. */
function DocumentRead({
  applicationId,
  document,
  labels,
}: {
  applicationId: string;
  document: AdminDocument;
  labels: (id: string) => string;
}) {
  const heading = `document-${document.id}`;
  return (
    <Stack gap="xs" component="section" aria-labelledby={heading}>
      <Group gap="sm">
        <Title order={3} id={heading}>
          {document.title}
        </Title>
        <Anchor href={documentUrl(applicationId, document.id)} target="_blank" rel="noopener">
          Open the file
        </Anchor>
      </Group>
      {document.reading === undefined ? (
        <Text c="dimmed">Not read.</Text>
      ) : (
        <Table variant="vertical" layout="fixed" withTableBorder>
          <Table.Tbody>
            {document.reading.fields.map((field) => (
              <Table.Tr key={field.id}>
                <Table.Th scope="row" w="40%">
                  {labels(field.id)}
                </Table.Th>
                <Table.Td>
                  {field.status === 'read' ? (
                    <>
                      {shown(field.value)}
                      {field.page !== undefined && (
                        <Text span size="sm" c="dimmed">
                          {' '}
                          (page {field.page})
                        </Text>
                      )}
                    </>
                  ) : (
                    <Text span c="dimmed">
                      Not read{field.reason !== undefined && <>: {field.reason}</>}
                    </Text>
                  )}
                </Table.Td>
              </Table.Tr>
            ))}
          </Table.Tbody>
        </Table>
      )}
      {document.reading !== undefined && (
        <Text size="xs" c="dimmed">
          Read by {document.reading.model} ({document.reading.provider})
        </Text>
      )}
    </Stack>
  );
}

/**
 * Approve, or reject with a reason for the applicant, each confirmed before it is sent: a decision
 * can't be undone. Shows the decision once made, by anyone.
 */
function Decide({ application }: { application: AdminApplication }) {
  const queryClient = useQueryClient();
  const revalidator = useRevalidator();
  const [reason, setReason] = useState('');
  const [missingReason, setMissingReason] = useState(false);
  const [confirming, setConfirming] = useState<ReviewRequest | null>(null);
  const decide = useMutation({
    mutationFn: (request: ReviewRequest) => reviewApplication(application.id, request),
    onSettled: async () => {
      setConfirming(null);
      await queryClient.invalidateQueries({ queryKey: adminKey });
      await revalidator.revalidate();
    },
  });

  const review = application.review;
  if (review !== undefined) {
    return (
      <Alert
        color={review.decision === 'approve' ? 'green' : 'red'}
        title={review.decision === 'approve' ? 'Approved by an admin' : 'Rejected by an admin'}
      >
        {review.reason ?? 'The applicant was emailed.'}
      </Alert>
    );
  }
  if (application.status !== 'with-admin') {
    return <Alert title="Not waiting for a person">{STATUS[application.status]}.</Alert>;
  }

  function reject() {
    if (reason.trim() === '') {
      setMissingReason(true);
      return;
    }
    setConfirming({ decision: 'reject', reason: reason.trim() });
  }

  return (
    <Stack gap="sm" component="section" aria-labelledby="decide">
      <Title order={2} id="decide">
        Your decision
      </Title>
      {decide.data?.kind === 'decided-already' && (
        <Alert color="yellow" title="Decided already">
          Someone decided this application first; nothing you sent changed it.
        </Alert>
      )}
      {decide.isError && (
        <Alert color="red" title="Not sent">
          The decision couldn’t be sent. Try again.
        </Alert>
      )}
      <Textarea
        label="Reason, if you reject"
        description="The applicant sees it and is emailed it. Write no one else’s data in it."
        maxLength={1000}
        autosize
        minRows={2}
        value={reason}
        error={missingReason ? 'Write why, for the applicant.' : undefined}
        onChange={(event) => {
          setReason(event.currentTarget.value);
          setMissingReason(false);
        }}
      />
      {confirming === null ? (
        <Group gap="sm">
          <Button
            color="green"
            onClick={() => {
              setConfirming({ decision: 'approve' });
            }}
          >
            Approve
          </Button>
          <Button color="red" variant="outline" onClick={reject}>
            Reject
          </Button>
        </Group>
      ) : (
        <Group gap="sm" role="group" aria-label="Confirm">
          <Text>
            {confirming.decision === 'approve'
              ? 'Approve it? The applicant is emailed, and it can’t be undone.'
              : 'Reject it with this reason? The applicant is emailed, and it can’t be undone.'}
          </Text>
          <Button
            color={confirming.decision === 'approve' ? 'green' : 'red'}
            loading={decide.isPending}
            onClick={() => {
              decide.mutate(confirming);
            }}
          >
            {confirming.decision === 'approve' ? 'Yes, approve' : 'Yes, reject'}
          </Button>
          <Button
            variant="default"
            disabled={decide.isPending}
            onClick={() => {
              setConfirming(null);
            }}
          >
            Cancel
          </Button>
        </Group>
      )}
    </Stack>
  );
}

function BackLink() {
  return (
    <Anchor component={Link} to="/admin">
      Back to what’s waiting
    </Anchor>
  );
}
