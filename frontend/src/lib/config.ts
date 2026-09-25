export const config = {
  apiUrl: (import.meta.env.VITE_API_URL || '/api/v1').replace(/\/$/, ''),
  keycloakUrl: (import.meta.env.VITE_KEYCLOAK_URL || 'http://localhost:9090').replace(/\/$/, ''),
  keycloakRealm: import.meta.env.VITE_KEYCLOAK_REALM || 'event-ticket-platform',
  keycloakClientId: import.meta.env.VITE_KEYCLOAK_CLIENT_ID || 'eventhub-frontend',
}
