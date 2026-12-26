package com.eventbook.EventHub.services;

import com.eventbook.EventHub.domain.DTOs.RegisterRequestDto;
import com.eventbook.EventHub.domain.entity.AuthProvider;
import com.eventbook.EventHub.domain.entity.Role;
import com.eventbook.EventHub.domain.entity.User;
import com.eventbook.EventHub.exceptions.UserAlreadyExistsException;
import com.eventbook.EventHub.repositories.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.json.JSONArray;
import org.json.JSONObject;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClientException;

import java.net.URI;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.Arrays;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class KeycloakAdminService {

    private final UserRepository userRepository;
    private final RestTemplate restTemplate;

    private static final Set<String> APPLICATION_ROLES = Arrays.stream(Role.values())
            .map(Role::name)
            .collect(Collectors.toUnmodifiableSet());

    @Value("${keycloak.server-url:http://localhost:9090}")
    private String serverUrl;

    @Value("${keycloak.admin.username:admin}")
    private String adminUsername;

    @Value("${keycloak.admin.password:admin}")
    private String adminPassword;

    @Value("${keycloak.realm:event-ticket-platform}")
    private String targetRealm;

    public User registerUser(RegisterRequestDto dto) {
        // Prevent registering as ADMIN directly via public registration
        Role selectedRole = dto.getRole();
        if (selectedRole == Role.ROLE_ADMIN || selectedRole == Role.ROLE_STAFF) {
            selectedRole = Role.ROLE_ATTENDEE;
        }
        if (userRepository.findByEmail(dto.getEmail()).isPresent()) {
            throw new UserAlreadyExistsException("Email is already registered");
        }

        // 1. Obtain Admin Access Token from Keycloak
        String adminToken = getAdminAccessToken();
        if (adminToken == null) {
            throw new IllegalStateException("Unable to authenticate with Keycloak admin API");
        }

        // 2. Create User in Keycloak target realm
        String userId = createUserInKeycloak(adminToken, dto);

        try {
            // 3. Set User Password and Role in Keycloak
            setUserPasswordInKeycloak(adminToken, userId, dto.getPassword());
            assignRealmRole(adminToken, userId, selectedRole);

            // 4. Save/Provision User in local PostgreSQL Database
            User newUser = new User();
            newUser.setId(UUID.fromString(userId));
            newUser.setName(dto.getName());
            newUser.setEmail(dto.getEmail());
            newUser.setRole(selectedRole);
            newUser.setAuthProvider(AuthProvider.KEYCLOAK);
            newUser.setProviderId(userId);

            User saved = userRepository.save(newUser);
            log.info("Registered new user {} with role {} via Keycloak Admin API", dto.getEmail(), selectedRole);
            return saved;
        } catch (RuntimeException failure) {
            deleteUserInKeycloak(adminToken, userId, failure);
            throw failure;
        }
    }

    public Optional<User> updateUserRole(UUID userId, Role newRole) {
        Optional<User> existing = userRepository.findById(userId);
        if (existing.isEmpty()) {
            return Optional.empty();
        }
        Role originalRole = existing.get().getRole();

        String adminToken = getAdminAccessToken();
        if (adminToken == null) {
            throw new IllegalStateException("Unable to authenticate with Keycloak admin API");
        }

        String mappingUrl = serverUrl + "/admin/realms/" + targetRealm
                + "/users/" + userId + "/role-mappings/realm";
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(adminToken);
        headers.setContentType(MediaType.APPLICATION_JSON);

        ResponseEntity<String> currentResponse = restTemplate.exchange(
                mappingUrl, HttpMethod.GET, new HttpEntity<>(headers), String.class);
        JSONArray currentRoles = new JSONArray(currentResponse.getBody() == null
                ? "[]" : currentResponse.getBody());
        JSONArray rolesToRemove = new JSONArray();
        boolean targetAlreadyAssigned = false;
        for (int i = 0; i < currentRoles.length(); i++) {
            JSONObject currentRole = currentRoles.getJSONObject(i);
            String name = currentRole.getString("name");
            if (name.equals(newRole.name())) {
                targetAlreadyAssigned = true;
            } else if (APPLICATION_ROLES.contains(name)) {
                rolesToRemove.put(currentRole);
            }
        }

        JSONObject targetRole = null;
        if (!targetAlreadyAssigned) {
            String roleUrl = serverUrl + "/admin/realms/" + targetRealm
                    + "/roles/" + newRole.name();
            ResponseEntity<String> targetResponse = restTemplate.exchange(
                    roleUrl, HttpMethod.GET, new HttpEntity<>(headers), String.class);
            if (targetResponse.getBody() == null) {
                throw new IllegalStateException("Keycloak realm role not found: " + newRole.name());
            }
            targetRole = new JSONObject(targetResponse.getBody());
        }

        boolean oldRoleRemovalAttempted = false;
        boolean targetAssignmentAttempted = false;
        try {
            if (!rolesToRemove.isEmpty()) {
                oldRoleRemovalAttempted = true;
                restTemplate.exchange(mappingUrl, HttpMethod.DELETE,
                        new HttpEntity<>(rolesToRemove.toString(), headers), Void.class);
            }
            if (targetRole != null) {
                targetAssignmentAttempted = true;
                JSONArray rolesToAdd = new JSONArray().put(targetRole);
                restTemplate.postForEntity(mappingUrl,
                        new HttpEntity<>(rolesToAdd.toString(), headers), Void.class);
            }

            User user = existing.get();
            user.setRole(newRole);
            return Optional.of(userRepository.save(user));
        } catch (RuntimeException failure) {
            existing.get().setRole(originalRole);
            // Keycloak and PostgreSQL cannot share a transaction; try to restore the old mapping.
            if (targetAssignmentAttempted) {
                try {
                    restTemplate.exchange(mappingUrl, HttpMethod.DELETE,
                            new HttpEntity<>(new JSONArray().put(targetRole).toString(), headers), Void.class);
                } catch (RuntimeException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                }
            }
            if (oldRoleRemovalAttempted) {
                try {
                    restTemplate.postForEntity(mappingUrl,
                            new HttpEntity<>(rolesToRemove.toString(), headers), Void.class);
                } catch (RuntimeException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                }
            }
            throw failure;
        }
    }

    private String getAdminAccessToken() {
        try {
            String tokenUrl = serverUrl + "/realms/master/protocol/openid-connect/token";

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);

            MultiValueMap<String, String> map = new LinkedMultiValueMap<>();
            map.add("grant_type", "password");
            map.add("client_id", "admin-cli");
            map.add("username", adminUsername);
            map.add("password", adminPassword);

            HttpEntity<MultiValueMap<String, String>> request = new HttpEntity<>(map, headers);
            ResponseEntity<Map> response = restTemplate.postForEntity(tokenUrl, request, Map.class);

            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                return (String) response.getBody().get("access_token");
            }
        } catch (Exception e) {
            log.error("Failed to obtain Keycloak admin access token: {}", e.getMessage());
        }
        return null;
    }

    private String createUserInKeycloak(String adminToken, RegisterRequestDto dto) {
        String usersUrl = serverUrl + "/admin/realms/" + targetRealm + "/users";

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (adminToken != null) {
            headers.setBearerAuth(adminToken);
        }

        JSONObject userJson = new JSONObject();
        userJson.put("username", dto.getEmail());
        userJson.put("email", dto.getEmail());
        userJson.put("firstName", dto.getName());
        userJson.put("enabled", true);
        userJson.put("emailVerified", false);

        HttpEntity<String> request = new HttpEntity<>(userJson.toString(), headers);
        ResponseEntity<String> response;
        try {
            response = restTemplate.postForEntity(usersUrl, request, String.class);
        } catch (HttpStatusCodeException e) {
            if (e.getStatusCode() == HttpStatus.CONFLICT) {
                throw new UserAlreadyExistsException("Email is already registered");
            }
            throw new IllegalStateException("Keycloak user creation failed", e);
        } catch (RestClientException e) {
            throw new IllegalStateException("Keycloak user creation failed", e);
        }

        URI location = response.getHeaders().getLocation();
        if (response.getStatusCode() != HttpStatus.CREATED || location == null) {
            throw new IllegalStateException("Keycloak did not confirm creation of a new user");
        }
        String path = location.getPath();
        String userId = path.substring(path.lastIndexOf('/') + 1);
        try {
            return UUID.fromString(userId).toString();
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Keycloak returned an invalid new user ID", e);
        }
    }

    private void setUserPasswordInKeycloak(String adminToken, String userId, String password) {
        String passwordUrl = serverUrl + "/admin/realms/" + targetRealm + "/users/" + userId + "/reset-password";

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (adminToken != null) {
            headers.setBearerAuth(adminToken);
        }

        JSONObject credentialJson = new JSONObject();
        credentialJson.put("type", "password");
        credentialJson.put("value", password);
        credentialJson.put("temporary", false);

        HttpEntity<String> request = new HttpEntity<>(credentialJson.toString(), headers);
        try {
            restTemplate.put(passwordUrl, request);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to set user password in Keycloak", e);
        }
    }

    private void assignRealmRole(String adminToken, String userId, Role role) {
        String roleUrl = serverUrl + "/admin/realms/" + targetRealm + "/roles/" + role.name();
        String mappingUrl = serverUrl + "/admin/realms/" + targetRealm + "/users/" + userId + "/role-mappings/realm";

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(adminToken);

        try {
            ResponseEntity<String> roleResponse = restTemplate.exchange(
                    roleUrl, HttpMethod.GET, new HttpEntity<>(headers), String.class);
            if (!roleResponse.getStatusCode().is2xxSuccessful() || roleResponse.getBody() == null) {
                throw new IllegalStateException("Keycloak realm role not found: " + role.name());
            }

            JSONArray roles = new JSONArray();
            roles.put(new JSONObject(roleResponse.getBody()));
            restTemplate.postForEntity(mappingUrl, new HttpEntity<>(roles.toString(), headers), Void.class);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to assign Keycloak realm role " + role.name(), e);
        }
    }

    private void deleteUserInKeycloak(String adminToken, String userId, RuntimeException originalFailure) {
        String userUrl = serverUrl + "/admin/realms/" + targetRealm + "/users/" + userId;
        HttpHeaders headers = new HttpHeaders();
        if (adminToken != null) {
            headers.setBearerAuth(adminToken);
        }
        try {
            restTemplate.exchange(userUrl, HttpMethod.DELETE, new HttpEntity<>(headers), Void.class);
            log.warn("Deleted half-registered Keycloak user {} after registration failure", userId);
        } catch (RuntimeException cleanupFailure) {
            originalFailure.addSuppressed(cleanupFailure);
            log.error("Failed to delete half-registered Keycloak user {}: {}", userId, cleanupFailure.getMessage());
        }
    }

}
