import { Card, Container, Stack, Text, Title } from '@mantine/core';
import { ApiStatus } from '../status/ApiStatus';
import { Providers } from './Providers';

/** The walking skeleton's only page: proves the web app reaches the API through the proxy. */
export function App() {
  return (
    <Providers>
      <Container size="sm" py="xl">
        <Card withBorder padding="lg">
          <Stack gap="sm">
            <Title order={1} size="h2">
              Document checks
            </Title>
            <Text c="dimmed">
              Upload documents, and an agent checks them against the rules of a case type.
            </Text>
            <ApiStatus />
          </Stack>
        </Card>
      </Container>
    </Providers>
  );
}
