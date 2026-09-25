import http from 'k6/http';
import { check, sleep } from 'k6';

const baseUrl = __ENV.BASE_URL || 'http://localhost:8080';
const eventId = __ENV.EVENT_ID;
const eventPath = eventId
  ? `/api/v1/published-events/${eventId}`
  : '/api/v1/published-events';
const targetVus = Number(__ENV.VUS || 100);

export const options = {
  discardResponseBodies: true,
  scenarios: {
    eventRamp: {
      executor: 'ramping-vus',
      startVUs: 0,
      stages: [
        { duration: '20s', target: targetVus },
        { duration: '30s', target: targetVus },
        { duration: '5s', target: 0 },
      ],
    },
  },
  summaryTrendStats: ['avg', 'med', 'p(95)', 'p(99)', 'max'],
};

export default function () {
  const response = http.get(`${baseUrl}${eventPath}`, { timeout: '10s' });
  check(response, { 'event returned HTTP 200': (result) => result.status === 200 });
  sleep(1);
}
