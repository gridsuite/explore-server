/*
  Copyright (c) 2026, RTE (http://www.rte-france.com)
  This Source Code Form is subject to the terms of the Mozilla Public
  License, v. 2.0. If a copy of the MPL was not distributed with this
  file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.explore.server.services.directory;

import com.powsybl.ws.commons.security.PermissionType;
import lombok.Setter;
import org.gridsuite.explore.server.dto.DirectoryElementStatus;
import org.gridsuite.explore.server.dto.ElementAttributes;
import org.gridsuite.explore.server.dto.PermissionDTO;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.*;
import java.util.stream.Collectors;

/**
 * @author Mathieu DEHARBE <mathieu.deharbe at rte-france.com>
 */
@Service
public class DirectoryRestService {

    private static final String DIRECTORY_SERVER_API_VERSION = "v1";

    private static final String DELIMITER = "/";

    private static final String DIRECTORIES_SERVER_ROOT_PATH = DELIMITER + DIRECTORY_SERVER_API_VERSION;

    private static final String ROOT_DIRECTORIES_PATH = DIRECTORIES_SERVER_ROOT_PATH + DELIMITER + "root-directories";

    private static final String DIRECTORIES_PATH = DIRECTORIES_SERVER_ROOT_PATH + DELIMITER + "directories";

    private static final String ELEMENTS_PATH = DELIMITER + DIRECTORY_SERVER_API_VERSION + DELIMITER + "elements";

    private static final String ELEMENT_PATH = ELEMENTS_PATH + DELIMITER + "{elementUuid}";

    private static final String PARAM_IDS = "ids";
    private static final String PARAM_ACCESS_TYPE = "accessType";
    private static final String PARAM_TARGET_DIRECTORY_UUID = "targetDirectoryUuid";
    private static final String PARAM_ELEMENT_TYPES = "elementTypes";
    private static final String PARAM_RECURSIVE = "recursive";
    private static final String PARAM_DIRECTORY_NAME = "directoryName";
    private static final String PARAM_RECURSIVE_CHECK = "recursiveCheck";
    private static final String PARAM_TYPE = "type";
    private static final String PARAM_DIRECTORY_UUID = "directoryUuid";
    private static final String PARAM_USER_INPUT = "userInput";
    private static final String PARAM_STATUS = "status";
    private final RestClient restClient;
    @Setter
    private String directoryServerBaseUri;

    public DirectoryRestService(
            RestClient restClient,
            @Value("${gridsuite.services.directory-server.base-uri:http://directory-server/}") String directoryServerBaseUri) {
        this.directoryServerBaseUri = directoryServerBaseUri;
        this.restClient = restClient;
    }

    public String getRootDirectories(List<String> types) {
        String path = UriComponentsBuilder
                .fromPath(ROOT_DIRECTORIES_PATH)
                .queryParam(PARAM_ELEMENT_TYPES, types)
                .toUriString();

        return restClient.get()
                .uri(directoryServerBaseUri + path)
                .retrieve()
                .body(String.class);
    }

    public String createRootDirectory(String rootDirectoryAttributes) {
        String path = UriComponentsBuilder
                .fromPath(ROOT_DIRECTORIES_PATH)
                .toUriString();

        return restClient.post()
                .uri(directoryServerBaseUri + path)
                .contentType(MediaType.APPLICATION_JSON)
                .body(rootDirectoryAttributes)
                .retrieve()
                .body(String.class);
    }

    public String getPath(UUID elementUuid) {
        String path = UriComponentsBuilder
                .fromPath(DIRECTORIES_SERVER_ROOT_PATH + "/elements/{elementUuid}/path")
                .buildAndExpand(elementUuid)
                .toUriString();

        return restClient.get()
                .uri(directoryServerBaseUri + path)
                .retrieve()
                .body(String.class);
    }

    /**
     * @return the path of each element, indexed by element uuid. Each path is ordered from the root directory to the
     * element itself, and unknown elements are absent from the result.
     */
    public Map<UUID, List<ElementAttributes>> getElementsPaths(List<UUID> elementUuids) {
        String path = UriComponentsBuilder.fromPath(ELEMENTS_PATH + "/paths")
                .queryParam(PARAM_IDS, elementUuids)
                .buildAndExpand()
                .toUriString();

        Map<UUID, List<ElementAttributes>> elementsPaths = restClient.get()
                .uri(directoryServerBaseUri + path)
                .retrieve()
                .body(new ParameterizedTypeReference<>() { });

        return Objects.requireNonNullElse(elementsPaths, Collections.emptyMap());
    }

    public HttpStatusCode rootDirectoryExists(String directoryName) {
        String path = UriComponentsBuilder
                .fromPath(ROOT_DIRECTORIES_PATH)
                .queryParam(PARAM_DIRECTORY_NAME, directoryName)
                .toUriString();

        return restClient.head()
                .uri(directoryServerBaseUri + path)
                .retrieve()
                .toBodilessEntity()
                .getStatusCode();
    }

    public String getNameCandidate(UUID directoryUuid, String elementName, String type) {
        String path = UriComponentsBuilder
                .fromPath(DIRECTORIES_PATH + "/{directoryUuid}/{elementName}/newNameCandidate")
                .queryParam(PARAM_TYPE, type)
                .buildAndExpand(directoryUuid, elementName)
                .toUriString();

        return restClient.get()
                .uri(directoryServerBaseUri + path)
                .retrieve()
                .body(String.class);
    }

    public String searchElements(String userInput, String directoryUuid) {
        URI uri = UriComponentsBuilder
                .fromUriString(directoryServerBaseUri + DIRECTORIES_SERVER_ROOT_PATH + "/elements/indexation-infos")
                .queryParam(PARAM_DIRECTORY_UUID, "{directoryUuid}")
                .queryParam(PARAM_USER_INPUT, "{userInput}")
                .build(directoryUuid, userInput);

        return restClient.get()
                .uri(uri)
                .retrieve()
                .body(String.class);
    }

    public ElementAttributes createElement(ElementAttributes elementAttributes, UUID directoryUuid) {
        return createElementWithNewName(elementAttributes, directoryUuid, false);
    }

    public ElementAttributes createElementWithNewName(ElementAttributes elementAttributes, UUID directoryUuid, boolean allowNewName) {
        String path = UriComponentsBuilder
                .fromPath(DIRECTORIES_PATH + "/{directoryUuid}/elements?allowNewName={allowNewName}")
                .buildAndExpand(directoryUuid, allowNewName)
                .toUriString();

        return restClient.post()
                .uri(directoryServerBaseUri + path)
                .contentType(MediaType.APPLICATION_JSON)
                .body(elementAttributes)
                .retrieve()
                .body(ElementAttributes.class);
    }

    public ElementAttributes duplicateElement(UUID elementUuid, UUID newElementUuid, UUID targetDirectoryId, DirectoryElementStatus newElementStatus) {
        UriComponentsBuilder uri = UriComponentsBuilder
                .fromPath(ELEMENTS_PATH + DELIMITER + "{uuid}" + DELIMITER + "duplicate")
                .queryParam("newElementUuid", newElementUuid)
                .queryParam("newElementStatus", newElementStatus);
        if (targetDirectoryId != null) {
            uri.queryParam("targetDirectoryId", targetDirectoryId);
        }
        String path = uri.buildAndExpand(elementUuid).toUriString();

        return restClient.post()
                .uri(directoryServerBaseUri + path)
                .contentType(MediaType.APPLICATION_JSON)
                .retrieve()
                .body(ElementAttributes.class);
    }

    public void deleteDirectoryElement(UUID elementUuid) {
        String path = UriComponentsBuilder
                .fromPath(ELEMENT_PATH)
                .buildAndExpand(elementUuid)
                .toUriString();

        restClient.delete()
                .uri(directoryServerBaseUri + path)
                .retrieve()
                .toBodilessEntity();
    }

    public void deleteElementsFromDirectory(List<UUID> elementUuids, UUID parentDirectoryUuid) {
        var ids = elementUuids.stream().map(UUID::toString).collect(Collectors.joining(","));
        String path = UriComponentsBuilder
                .fromPath(ELEMENTS_PATH)
                .queryParam(PARAM_IDS, ids)
                .queryParam("parentDirectoryUuid", parentDirectoryUuid)
                .buildAndExpand()
                .toUriString();

        restClient.delete()
                .uri(directoryServerBaseUri + path)
                .retrieve()
                .toBodilessEntity();
    }

    public ElementAttributes getElementInfos(UUID elementUuid) {
        String path = UriComponentsBuilder
                .fromPath(ELEMENT_PATH)
                .buildAndExpand(elementUuid)
                .toUriString();

        return Objects.requireNonNull(
                restClient.get()
                        .uri(directoryServerBaseUri + path)
                        .retrieve()
                        .body(ElementAttributes.class)
        );
    }

    public List<ElementAttributes> getElementsInfos(List<UUID> elementsUuids, List<String> elementTypes) {
        return getElementsInfos(elementsUuids, elementTypes, true);
    }

    /**
     * @param strictMode when false, elements the user cannot read or that no longer exist are absent from the result
     *                   instead of failing the whole call
     */
    public List<ElementAttributes> getElementsInfos(List<UUID> elementsUuids, List<String> elementTypes, boolean strictMode) {
        var ids = elementsUuids.stream().map(UUID::toString).collect(Collectors.joining(","));
        String path = UriComponentsBuilder.fromPath(ELEMENTS_PATH).toUriString() + "?ids=" + ids;

        if (!strictMode) {
            path += "&strictMode=false";
        }

        if (!CollectionUtils.isEmpty(elementTypes)) {
            path += "&elementTypes=" + elementTypes.stream().collect(Collectors.joining(","));
        }

        List<ElementAttributes> elementAttributesList = restClient.get()
                .uri(directoryServerBaseUri + path)
                .retrieve()
                .body(new ParameterizedTypeReference<>() { });

        return Objects.requireNonNullElse(elementAttributesList, Collections.emptyList());
    }

    public int getUserCasesCount() {
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        String path = UriComponentsBuilder
                .fromPath(DELIMITER + DIRECTORY_SERVER_API_VERSION + DELIMITER + "users/{userId}/cases/count")
                .buildAndExpand(userId)
                .toUriString();

        return Objects.requireNonNull(
                restClient.get()
                        .uri(directoryServerBaseUri + path)
                        .retrieve()
                        .body(Integer.class)
        );
    }

    public List<ElementAttributes> getDirectoryElements(UUID directoryUuid, List<String> types, Boolean recursive) {
        UriComponentsBuilder builder = UriComponentsBuilder.fromPath(DIRECTORIES_PATH + "/{directoryUuid}/elements");
        if (types != null) {
            builder.queryParam(PARAM_ELEMENT_TYPES, types);
        }
        if (recursive != null) {
            builder.queryParam(PARAM_RECURSIVE, recursive);
        }
        String path = builder.buildAndExpand(directoryUuid)
                .toUriString();

        List<ElementAttributes> elementAttributesList = restClient.get()
                .uri(directoryServerBaseUri + path)
                .retrieve()
                .body(new ParameterizedTypeReference<>() { });

        return Objects.requireNonNullElse(elementAttributesList, Collections.emptyList());
    }

    public Map<UUID, String> getElementsName(List<UUID> ids) {
        String path = UriComponentsBuilder
                .fromPath(ELEMENTS_PATH + "/names")
                .queryParam(PARAM_IDS, ids)
                .queryParam("strictMode", false)
                .buildAndExpand()
                .toUriString();

        return restClient.get()
                .uri(directoryServerBaseUri + path)
                .retrieve()
                .body(new ParameterizedTypeReference<>() { });
    }

    public Map<String, List<UUID>> getIdsByElementType(List<UUID> ids) {
        String path = UriComponentsBuilder
                .fromPath(ELEMENTS_PATH + "/types")
                .queryParam(PARAM_IDS, ids)
                .queryParam("strictMode", false)
                .buildAndExpand()
                .toUriString();

        return restClient.get()
                .uri(directoryServerBaseUri + path)
                .retrieve()
                .body(new ParameterizedTypeReference<>() { });
    }

    public void updateElement(UUID elementUuid, ElementAttributes elementAttributes) {
        String path = UriComponentsBuilder
                .fromPath(ELEMENT_PATH)
                .buildAndExpand(elementUuid)
                .toUriString();

        restClient.put()
                .uri(directoryServerBaseUri + path)
                .contentType(MediaType.APPLICATION_JSON)
                .body(elementAttributes)
                .retrieve()
                .toBodilessEntity();
    }

    public void moveElementsDirectory(List<UUID> elementsUuids, UUID targetDirectoryUuid) {
        String path = UriComponentsBuilder
                .fromPath(ELEMENTS_PATH)
                .queryParam(PARAM_TARGET_DIRECTORY_UUID, targetDirectoryUuid)
                .toUriString();

        restClient.put()
                .uri(directoryServerBaseUri + path)
                .contentType(MediaType.APPLICATION_JSON)
                .body(elementsUuids)
                .retrieve()
                .toBodilessEntity();
    }

    public void checkPermission(List<UUID> elementUuids, UUID targetDirectoryUuid, PermissionType permissionType) {
        checkPermission(elementUuids, targetDirectoryUuid, permissionType, false);
    }

    public void checkPermission(List<UUID> elementUuids, UUID targetDirectoryUuid, PermissionType permissionType, boolean recursiveCheck) {
        String ids = elementUuids.stream().map(UUID::toString).collect(Collectors.joining(","));

        String path = UriComponentsBuilder.fromPath(ELEMENTS_PATH + "/authorized")
                .queryParam(PARAM_ACCESS_TYPE, permissionType)
                .queryParam(PARAM_IDS, ids)
                .queryParam(PARAM_TARGET_DIRECTORY_UUID, targetDirectoryUuid)
                .queryParam(PARAM_RECURSIVE_CHECK, recursiveCheck)
                .buildAndExpand()
                .toUriString();

        restClient.get()
                .uri(directoryServerBaseUri + path)
                .retrieve()
                .toBodilessEntity();
    }

    public List<PermissionDTO> getDirectoryPermissions(UUID directoryUuid) {
        String path = UriComponentsBuilder
                .fromPath(DIRECTORIES_PATH + "/{directoryUuid}/permissions")
                .buildAndExpand(directoryUuid)
                .toUriString();

        return restClient.get()
                .uri(directoryServerBaseUri + path)
                .retrieve()
                .body(new ParameterizedTypeReference<>() { });
    }

    public void setDirectoryPermissions(UUID directoryUuid, List<PermissionDTO> permissions) {
        String path = UriComponentsBuilder
                .fromPath(DIRECTORIES_PATH + "/{directoryUuid}/permissions")
                .buildAndExpand(directoryUuid)
                .toUriString();

        restClient.put()
                .uri(directoryServerBaseUri + path)
                .contentType(MediaType.APPLICATION_JSON)
                .body(permissions)
                .retrieve()
                .toBodilessEntity();
    }

    public Map<UUID, PermissionType> getElementsPermissions(Collection<UUID> elementUuids) {
        if (elementUuids.isEmpty()) {
            return Map.of();
        }
        var path = UriComponentsBuilder.fromPath(DIRECTORIES_SERVER_ROOT_PATH + DELIMITER + "elements/permissions")
                .queryParam("ids", elementUuids)
                .buildAndExpand()
                .toUriString();

        Map<UUID, PermissionType> permissions = restClient.get()
                .uri(directoryServerBaseUri + path)
                .retrieve()
                .body(new ParameterizedTypeReference<>() { });
        return permissions == null ? Map.of() : permissions;
    }

    public void updateElementsStatus(List<UUID> elementUuids, DirectoryElementStatus status) {
        if (elementUuids == null || elementUuids.isEmpty()) {
            return;
        }
        var ids = elementUuids.stream().map(UUID::toString).collect(Collectors.joining(","));
        String path = UriComponentsBuilder
                .fromPath(ELEMENTS_PATH)
                .queryParam(PARAM_IDS, ids)
                .queryParam(PARAM_STATUS, status)
                .buildAndExpand()
                .toUriString();

        restClient.put()
                .uri(directoryServerBaseUri + path)
                .retrieve()
                .toBodilessEntity();
    }

    public UUID getParentDirectoryUuid(UUID elementUuid) {
        String path = UriComponentsBuilder
                .fromPath(ELEMENT_PATH + "/parentId")
                .buildAndExpand(elementUuid)
                .toUriString();

        return restClient.get()
                .uri(directoryServerBaseUri + path)
                .retrieve()
                .body(UUID.class);
    }
}
