import { Badge, Group, Loader, Text } from '@mantine/core';
import { useQuery } from '@tanstack/react-query';
import { getApiHealth } from '../api/client';

/** Whether the Java API (and through it, the database) is up, checked every 10 seconds. */
export function ApiStatus() {
  const health = useQuery({
    queryKey: ['api-health'],
    queryFn: getApiHealth,
    refetchInterval: 10_000,
  });

  return (
    <Group gap="xs">
      <Text>API</Text>
      {health.data === undefined ? (
        <Loader size="xs" aria-label="Checking the API" />
      ) : health.data === 'up' ? (
        <Badge color="green">Up</Badge>
      ) : (
        <Badge color="red">Down</Badge>
      )}
    </Group>
  );
}
