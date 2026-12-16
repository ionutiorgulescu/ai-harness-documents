import { Button, Container, Paper, Stack, Text, Title } from '@mantine/core';

/**
 * Shown when a page can't load, most often because the API is down: the app can't tell who is
 * signed in, so it shows nothing rather than guess.
 */
export function ErrorPage() {
  return (
    <Container size="md" py="md">
      <Paper component="main" p="xl">
        <Stack gap="sm" align="flex-start" role="alert">
          <Title order={1}>Something went wrong</Title>
          <Text>The page couldn’t load. The service may be down for a moment.</Text>
          <Button
            variant="default"
            onClick={() => {
              window.location.reload();
            }}
          >
            Try again
          </Button>
        </Stack>
      </Paper>
    </Container>
  );
}
