/*
  Copyright (c) 2026, RTE (http://www.rte-france.com)
  This Source Code Form is subject to the terms of the Mozilla Public
  License, v. 2.0. If a copy of the MPL was not distributed with this
  file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.explore.server.services.modification;

import com.fasterxml.jackson.databind.JsonNode;
import lombok.Setter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.gridsuite.explore.server.ExploreConstants.HEADER_USER_ID;

/**
 * @author Mathieu DEHARBE <mathieu.deharbe at rte-france.com>
 */
@Service
public class NetworkModificationRestService {
    private static final String NETWORK_MODIFICATION_API_VERSION = "v1";
    private static final String DELIMITER = "/";
    public static final String UUIDS = "uuids";
    public static final String NAME = "name";
    public static final String DESCRIPTION = "description";
    public static final String ROOT_NETWORK_TAGS = "rootNetworkTags";
    public static final String NETWORK_COMPOSITE_MODIFICATIONS_PATH = "network-composite-modifications";
    private static final String NETWORK_MODIFICATIONS_PATH = "network-modifications";
    private static final String CONTAINERS_PATH = "containers";
    private static final String GROUPS_PATH = "groups";
    @Setter
    private String networkModificationServerBaseUri;
    private final RestClient restClient;

    public NetworkModificationRestService(RestClient restClient,
            @Value("${gridsuite.services.network-modification-server.base-uri:http://network-modification-server/}") String networkModificationServerBaseUri) {
        this.restClient = restClient;
        this.networkModificationServerBaseUri = networkModificationServerBaseUri;
    }

    /**
     * @param modificationNamesByUuid source composite uuids mapped with the name of their duplicate, null to keep the source name
     * @return the duplicated composite uuids mapped with their source uuid
     */
    public Map<UUID, UUID> duplicateCompositeModifications(Map<UUID, String> modificationNamesByUuid) {
        String path = UriComponentsBuilder.fromPath(DELIMITER + NETWORK_MODIFICATION_API_VERSION + DELIMITER + NETWORK_COMPOSITE_MODIFICATIONS_PATH + DELIMITER + "duplication")
                .buildAndExpand()
                .toUriString();

        return restClient.post()
            .uri(networkModificationServerBaseUri + path)
            .contentType(MediaType.APPLICATION_JSON)
            .body(modificationNamesByUuid)
            .retrieve()
            .body(new ParameterizedTypeReference<>() { });
    }

    public UUID createCompositeModification(List<UUID> modificationUuids, String compositeModificationName, List<String> rootNetworkTags, String description) {
        String path = UriComponentsBuilder.fromPath(DELIMITER + NETWORK_MODIFICATION_API_VERSION + DELIMITER + NETWORK_COMPOSITE_MODIFICATIONS_PATH)
                .queryParam(NAME, compositeModificationName)
                .queryParam(ROOT_NETWORK_TAGS, rootNetworkTags)
                .queryParam(DESCRIPTION, description)
                .buildAndExpand()
                .toUriString();

        return restClient.post()
                .uri(networkModificationServerBaseUri + path)
                .contentType(MediaType.APPLICATION_JSON)
                .body(modificationUuids)
                .retrieve()
                .body(UUID.class);
    }

    public void createModification(UUID groupUuid, JsonNode modification) {
        String path = UriComponentsBuilder.fromPath(DELIMITER + NETWORK_MODIFICATION_API_VERSION + DELIMITER + NETWORK_MODIFICATIONS_PATH)
                .queryParam("groupUuid", groupUuid)
                .buildAndExpand()
                .toUriString();

        Map<String, Object> body = Map.of("first", modification, "second", List.of());

        restClient.post()
                .uri(networkModificationServerBaseUri + path)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(JsonNode.class);
    }

    public String getNetworkModification(UUID modificationUuid) {
        String path = UriComponentsBuilder.fromPath(DELIMITER + NETWORK_MODIFICATION_API_VERSION + DELIMITER + NETWORK_MODIFICATIONS_PATH + DELIMITER + "{uuid}")
                .buildAndExpand(modificationUuid)
                .toUriString();
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        return restClient.get()
                .uri(networkModificationServerBaseUri + path)
                .header(HEADER_USER_ID, userId)
                .retrieve()
                .body(String.class);
    }

    public void updateNetworkModification(UUID modificationUuid, String modificationInfos) {
        String path = UriComponentsBuilder.fromPath(DELIMITER + NETWORK_MODIFICATION_API_VERSION + DELIMITER + NETWORK_MODIFICATIONS_PATH + DELIMITER + "{uuid}")
                .buildAndExpand(modificationUuid)
                .toUriString();
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        restClient.put()
                .uri(networkModificationServerBaseUri + path)
                .header(HEADER_USER_ID, userId)
                .contentType(MediaType.APPLICATION_JSON)
                .body(modificationInfos)
                .retrieve()
                .toBodilessEntity();
    }

    /**
     * Create sharing links for all the shared modifications even the nested ones
     */
    public void createSharingLinks(List<UUID> groupUuids) {
        String path = UriComponentsBuilder.fromPath(DELIMITER + NETWORK_MODIFICATION_API_VERSION + DELIMITER + GROUPS_PATH + DELIMITER + "sharing-links")
                .buildAndExpand()
                .toUriString();
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();

        restClient.post()
                .uri(networkModificationServerBaseUri + path)
                .header(HEADER_USER_ID, userId)
                .contentType(MediaType.APPLICATION_JSON)
                .body(groupUuids)
                .retrieve()
                .toBodilessEntity();
    }

    /**
     * Adds the root network tag to the applicabilities of the modifications of the groups, and of the shared modifications
     * they reference, when missing
     */
    public void addRootNetworkTag(List<UUID> groupUuids, String newTag) {
        String path = UriComponentsBuilder.fromPath(DELIMITER + NETWORK_MODIFICATION_API_VERSION + DELIMITER + NETWORK_MODIFICATIONS_PATH + DELIMITER + "root-network-tag")
                .queryParam("groupUuids", groupUuids)
                .queryParam("newTag", newTag)
                .encode()
                .buildAndExpand()
                .toUriString();

        restClient.post()
                .uri(networkModificationServerBaseUri + path)
                .retrieve()
                .toBodilessEntity();
    }

    /**
     * Fails with a 403 when one of the shared modifications the user cannot write on
     * is not associated with all the root network tags
     */
    public void assertRootNetworkTagsAllowed(List<UUID> sharedModificationUuids, List<String> rootNetworkTags) {
        if (sharedModificationUuids.isEmpty() || rootNetworkTags.isEmpty()) {
            return;
        }
        String path = UriComponentsBuilder.fromPath(DELIMITER + NETWORK_MODIFICATION_API_VERSION + DELIMITER + CONTAINERS_PATH + DELIMITER + "root-network-tags/authorized")
                .buildAndExpand()
                .toUriString();
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();

        restClient.post()
                .uri(networkModificationServerBaseUri + path)
                .header(HEADER_USER_ID, userId)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("sharedUuids", sharedModificationUuids, "tags", rootNetworkTags))
                .retrieve()
                .toBodilessEntity();
    }

    public void replaceCompositeModification(UUID compositeModificationId, String newName, String description, List<UUID> modificationUuids) {
        String path = UriComponentsBuilder.fromPath(DELIMITER + NETWORK_MODIFICATION_API_VERSION + DELIMITER + NETWORK_COMPOSITE_MODIFICATIONS_PATH + DELIMITER + compositeModificationId + "/replace")
                .queryParam(NAME, newName)
                .queryParam(DESCRIPTION, description)
                .buildAndExpand()
                .toUriString();

        restClient.put()
                .uri(networkModificationServerBaseUri + path)
                .contentType(MediaType.APPLICATION_JSON)
                .body(modificationUuids)
                .retrieve()
                .toBodilessEntity();
    }

    /**
     * @param newName null if the name shouldn't be updated
     * @param newDescription null if the description shouldn't be updated
     */
    public void updateModificationNameAndDescription(UUID compositeModificationId, String newName, String newDescription) {
        UriComponentsBuilder uriComponentsBuilder = UriComponentsBuilder.fromPath(
                DELIMITER + NETWORK_MODIFICATION_API_VERSION +
                        DELIMITER + NETWORK_MODIFICATIONS_PATH +
                        DELIMITER + compositeModificationId +
                        DELIMITER + "name-and-description"
        );
        String path = uriComponentsBuilder.buildAndExpand().toUriString();
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        Map<String, Object> modificationMetadata = new HashMap<>();
        modificationMetadata.put("id", compositeModificationId);
        if (newName != null) {
            modificationMetadata.put(NAME, newName);
        }
        if (newDescription != null) {
            modificationMetadata.put(DESCRIPTION, newDescription);
        }

        restClient.put()
                .uri(networkModificationServerBaseUri + path)
                .header(HEADER_USER_ID, userId)
                .contentType(MediaType.APPLICATION_JSON)
                .body(modificationMetadata)
                .retrieve()
                .toBodilessEntity();
    }

    public void updateCompositeModificationActivation(List<UUID> modificationUuids, boolean active) {
        String path = UriComponentsBuilder.fromPath(DELIMITER + NETWORK_MODIFICATION_API_VERSION + DELIMITER + NETWORK_MODIFICATIONS_PATH + DELIMITER + "activation")
                .queryParam("active", active)
                .buildAndExpand()
                .toUriString();
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();

        restClient.put()
            .uri(networkModificationServerBaseUri + path)
            .header(HEADER_USER_ID, userId)
            .contentType(MediaType.APPLICATION_JSON)
            .body(modificationUuids)
            .retrieve()
            .toBodilessEntity();
    }

    public void updateRootNetworkApplicability(List<UUID> modificationUuids, String rootNetworkTag, boolean applicable) {
        String path = UriComponentsBuilder.fromPath(DELIMITER + NETWORK_MODIFICATION_API_VERSION + DELIMITER + NETWORK_MODIFICATIONS_PATH + DELIMITER + "root-network-applicability")
                .queryParam("rootNetworkTag", rootNetworkTag)
                .queryParam("applicable", applicable)
                .buildAndExpand()
                .toUriString();
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();

        restClient.put()
            .uri(networkModificationServerBaseUri + path)
            .header(HEADER_USER_ID, userId)
            .contentType(MediaType.APPLICATION_JSON)
            .body(modificationUuids)
            .retrieve()
            .toBodilessEntity();
    }

    /**
     * Deletes root network tags from the applicabilities of the given modifications, and of the content of the composites
     */
    public void deleteRootNetworkTags(List<UUID> modificationUuids, List<String> rootNetworkTags) {
        String path = UriComponentsBuilder.fromPath(DELIMITER + NETWORK_MODIFICATION_API_VERSION + DELIMITER + NETWORK_MODIFICATIONS_PATH + DELIMITER + "root-network-tag")
                .queryParam(UUIDS, modificationUuids)
                .queryParam(ROOT_NETWORK_TAGS, rootNetworkTags)
                .buildAndExpand()
                .toUriString();

        restClient.delete()
            .uri(networkModificationServerBaseUri + path)
            .retrieve()
            .toBodilessEntity();
    }

    public void delete(UUID id) {
        String path = UriComponentsBuilder.fromPath(DELIMITER + NETWORK_MODIFICATION_API_VERSION + DELIMITER + NETWORK_MODIFICATIONS_PATH)
                .queryParam(UUIDS, List.of(id))
                .buildAndExpand()
                .toUriString();

        restClient.delete()
                .uri(networkModificationServerBaseUri + path)
                .retrieve()
                .toBodilessEntity();
    }

    public List<Map<String, Object>> getMetadata(List<UUID> modificationUuids) {
        var ids = modificationUuids.stream().map(UUID::toString).collect(Collectors.joining(","));
        String path = UriComponentsBuilder
                .fromPath(DELIMITER + NETWORK_MODIFICATION_API_VERSION + DELIMITER + NETWORK_MODIFICATIONS_PATH + "/metadata" + "?ids=" + ids)
                .buildAndExpand()
                .toUriString();

        return restClient.get()
                .uri(networkModificationServerBaseUri + path)
                .retrieve()
                .body(new ParameterizedTypeReference<>() { });
    }

    public List<Object> getCompositeModificationContent(UUID compositeModificationId) {
        String path = UriComponentsBuilder
                .fromPath(DELIMITER +
                        NETWORK_MODIFICATION_API_VERSION +
                        DELIMITER +
                        CONTAINERS_PATH +
                        DELIMITER +
                        "{containerUuid}" +
                        DELIMITER +
                        NETWORK_MODIFICATIONS_PATH)
                .queryParam("onlyMetadata", true)
                .buildAndExpand(compositeModificationId)
                .toUriString();
        return restClient.get()
                .uri(networkModificationServerBaseUri + path)
                .retrieve()
                .body(new ParameterizedTypeReference<>() { });
    }
}
