import {
  Alert,
  Box,
  Button,
  FileInput,
  Group,
  List,
  Radio,
  Stack,
  Text,
  Textarea,
  TextInput,
  Title,
} from '@mantine/core';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useRef, useState, type SubmitEvent } from 'react';
import { useNavigate } from 'react-router';
import {
  sendApplication,
  type ApplicationProblem,
  type CaseType,
  type DocumentType,
  type Field,
} from '../api/client';
import styles from '../casetypes/CaseType.module.css';
import { describeField, describeFiles } from '../casetypes/describe';
import { checkApplication, todayIn, toValues, type Answers, type Files } from './check';
import { applicationsKey } from './queries';

/** Where the applicants are: "today" in a date's limits is their day, as the API counts it. */
const TIME_ZONE = 'Europe/Bucharest';

/**
 * The application form, drawn from its case type: a file input per document, an input per field.
 * It checks what the API checks before sending, shows the API's own problems next to their fields
 * when it answers with some, and sends everything in one request with the key it made when it
 * opened, so a retry never makes a second application (ADR 0031).
 */
export function ApplicationForm({ caseType }: { caseType: CaseType }) {
  const [answers, setAnswers] = useState<Answers>({});
  const [files, setFiles] = useState<Files>({});
  const [problems, setProblems] = useState<ApplicationProblem[]>([]);
  const [failure, setFailure] = useState<string | null>(null);
  const [idempotencyKey] = useState(() => crypto.randomUUID());
  const summary = useRef<HTMLDivElement>(null);
  const navigate = useNavigate();
  const queryClient = useQueryClient();

  const send = useMutation({
    mutationFn: () =>
      sendApplication(
        { caseTypeId: caseType.id, version: caseType.version, values: toValues(caseType, answers) },
        definedFiles(files),
        idempotencyKey,
      ),
    onSuccess: async (result) => {
      if (result.kind === 'sent') {
        await queryClient.invalidateQueries({ queryKey: applicationsKey });
        await navigate('/applications', { state: { sent: result.application.id } });
        return;
      }
      if (result.kind === 'invalid') show(result.problems);
      else if (result.kind === 'outdated') fail(OUTDATED);
      else fail(TOO_LARGE);
    },
    onError: () => {
      fail(UNSENT);
    },
  });

  function show(found: ApplicationProblem[]) {
    setProblems(found);
    setFailure(null);
    requestAnimationFrame(() => summary.current?.focus());
  }

  function fail(message: string) {
    setProblems([]);
    setFailure(message);
    requestAnimationFrame(() => summary.current?.focus());
  }

  function submit(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault();
    if (send.isPending) return;
    const found = checkApplication(caseType, answers, files, todayIn(TIME_ZONE));
    if (found.length > 0) {
      show(found);
      return;
    }
    setProblems([]);
    setFailure(null);
    send.mutate();
  }

  /** A changed answer or file drops its own problem: it may be fixed now. */
  function changed(at: string) {
    setProblems((current) => current.filter((problem) => problem.at !== at));
  }

  const problemAt = (at: string) => problems.find((problem) => problem.at === at)?.message;
  const elsewhere = problems.filter(
    (problem) => !problem.at.startsWith('values.') && !problem.at.startsWith('documents.'),
  );

  return (
    <form
      onSubmit={submit}
      noValidate
      aria-describedby={problems.length > 0 ? 'problems' : undefined}
    >
      <Stack gap="lg">
        {(problems.length > 0 || failure !== null) && (
          <Alert
            ref={summary}
            tabIndex={-1}
            id="problems"
            color="red"
            title={failure === null ? problemsTitle(problems.length) : 'Not sent'}
          >
            {failure ?? (
              <List size="sm">
                {problems.map((problem) => (
                  <List.Item key={problem.at}>
                    {where(caseType, problem.at)}: {problem.message}
                  </List.Item>
                ))}
              </List>
            )}
          </Alert>
        )}

        <Stack gap="sm" component="section" aria-labelledby="documents">
          <Title order={2} id="documents">
            Documents to upload
          </Title>
          {caseType.documents.map((document) => (
            <Box key={document.id} className={styles.document}>
              <DocumentInput
                document={document}
                file={files[document.id]}
                error={problemAt(`documents.${document.id}`)}
                onChange={(file) => {
                  setFiles((current) => ({ ...current, [document.id]: file }));
                  changed(`documents.${document.id}`);
                }}
              />
            </Box>
          ))}
        </Stack>

        <Stack gap="sm" component="section" aria-labelledby="details">
          <Title order={2} id="details">
            Details you give
          </Title>
          <Text c="dimmed">We check them against what the documents say.</Text>
          {caseType.form.map((field) => (
            <FieldInput
              key={field.id}
              field={field}
              value={answers[field.id] ?? ''}
              error={problemAt(`values.${field.id}`)}
              onChange={(value) => {
                setAnswers((current) => ({ ...current, [field.id]: value }));
                changed(`values.${field.id}`);
              }}
            />
          ))}
        </Stack>

        {elsewhere.length > 0 && (
          <Text c="red">{elsewhere.map((problem) => problem.message).join(' ')}</Text>
        )}

        <Group>
          <Button type="submit" loading={send.isPending}>
            Send application
          </Button>
          <Text size="sm" c="dimmed">
            We email you once it’s received.
          </Text>
        </Group>
      </Stack>
    </form>
  );
}

const OUTDATED =
  'This form has changed since you opened it. Reload the page to get the new one, then fill it in and send it again.';
const TOO_LARGE = 'The files are larger than we can take. Choose smaller files and send it again.';
const UNSENT =
  'We couldn’t send it. Check your connection and send it again: it won’t be sent twice.';

function problemsTitle(count: number): string {
  return count === 1 ? 'There is 1 problem' : `There are ${count} problems`;
}

/** A problem's place, as the applicant knows it: the field's label or the document's title. */
function where(caseType: CaseType, at: string): string {
  const [kind, id] = at.split(/\.(.*)/s, 2);
  if (kind === 'values') return caseType.form.find((field) => field.id === id)?.label ?? id ?? at;
  if (kind === 'documents') {
    return caseType.documents.find((document) => document.id === id)?.title ?? id ?? at;
  }
  return 'The application';
}

function definedFiles(files: Files): Record<string, File> {
  return Object.fromEntries(
    Object.entries(files).filter((entry): entry is [string, File] => entry[1] !== undefined),
  );
}

function DocumentInput({
  document,
  file,
  error,
  onChange,
}: {
  document: DocumentType;
  file: File | undefined;
  error: string | undefined;
  onChange: (file: File | undefined) => void;
}) {
  return (
    <FileInput
      label={document.title}
      withAsterisk
      description={
        <>
          {document.help && <>{document.help} </>}
          {describeFiles(document)}. We read from it:{' '}
          {document.read.map((field) => field.label).join(', ')}.
        </>
      }
      placeholder="Choose a file"
      leftSection={<PaperclipIcon />}
      leftSectionPointerEvents="none"
      accept={document.accept.join(',')}
      clearable
      value={file ?? null}
      onChange={(chosen) => {
        onChange(chosen ?? undefined);
      }}
      error={error}
    />
  );
}

function FieldInput({
  field,
  value,
  error,
  onChange,
}: {
  field: Field;
  value: string;
  error: string | undefined;
  onChange: (value: string) => void;
}) {
  const common = {
    label: field.label,
    description: [field.help, describeField(field)].filter(Boolean).join(' · '),
    withAsterisk: field.required,
    error,
  };
  switch (field.type) {
    case 'text':
      return field.multiline ? (
        <Textarea
          {...common}
          autosize
          minRows={3}
          value={value}
          onChange={(e) => {
            onChange(e.currentTarget.value);
          }}
        />
      ) : (
        <TextInput
          {...common}
          value={value}
          onChange={(e) => {
            onChange(e.currentTarget.value);
          }}
        />
      );
    case 'date':
      return (
        <TextInput
          {...common}
          type="date"
          min={limit(field.min)}
          max={limit(field.max)}
          value={value}
          onChange={(e) => {
            onChange(e.currentTarget.value);
          }}
        />
      );
    case 'number':
      return (
        <TextInput
          {...common}
          inputMode={field.integer ? 'numeric' : 'decimal'}
          rightSection={field.unit}
          rightSectionWidth={field.unit ? 56 : undefined}
          value={value}
          onChange={(e) => {
            onChange(e.currentTarget.value);
          }}
        />
      );
    case 'email':
      return (
        <TextInput
          {...common}
          type="email"
          autoComplete="email"
          value={value}
          onChange={(e) => {
            onChange(e.currentTarget.value);
          }}
        />
      );
    case 'choice':
      return (
        <Radio.Group {...common} value={value} onChange={onChange}>
          <Stack gap="xs" mt="xs">
            {field.options.map((option) => (
              <Radio key={option.value} value={option.value} label={option.label} />
            ))}
          </Stack>
        </Radio.Group>
      );
    case 'yes-no':
      return (
        <Radio.Group {...common} value={value} onChange={onChange}>
          <Group mt="xs">
            <Radio value="yes" label="Yes" />
            <Radio value="no" label="No" />
          </Group>
        </Radio.Group>
      );
    default:
      return field satisfies never;
  }
}

/** A date limit for the native date picker: "today" in the applicants' time zone. */
function limit(value: string | undefined): string | undefined {
  return value === 'today' ? todayIn(TIME_ZONE) : value;
}

/** A paperclip, the usual sign for "attach a file". Decorative: the label says what to do. */
function PaperclipIcon() {
  return (
    <svg
      width={18}
      height={18}
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth={1.8}
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
      focusable="false"
    >
      <path d="M21.44 11.05l-9.19 9.19a6 6 0 0 1-8.49-8.49l9.19-9.19a4 4 0 0 1 5.66 5.66l-9.2 9.19a2 2 0 0 1-2.83-2.83l8.49-8.48" />
    </svg>
  );
}
