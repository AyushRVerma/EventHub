import http from 'k6/http';
import { check } from 'k6';

const baseUrl = __ENV.BASE_URL || 'http://localhost:8080';
const eventId = __ENV.EVENT_ID;
const eventPath = eventId
  ? `/api/v1/published-events/${eventId}`
  : '/api/v1/published-events';

export const options = {
  discardResponseBodies: true,
  scenarios: {
    eventBurst: {
      executor: 'per-vu-iterations',
      vus: Number(__ENV.VUS || 100),
      iterations: 1,
      maxDuration: __ENV.MAX_DURATION || '2m',
    },
  },
  summaryTrendStats: ['avg', 'med', 'p(95)', 'p(99)', 'max'],
};

export default function () {
  const response = http.get(
    `${baseUrl}${eventPath}`,
    { timeout: '10s' }
  );
  check(response, { 'event returned HTTP 200': (result) => result.status === 200 });
}
