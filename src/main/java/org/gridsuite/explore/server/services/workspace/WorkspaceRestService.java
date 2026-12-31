/*
  Copyright (c) 2026, RTE (http://www.rte-france.com)
  This Source Code Form is subject to the terms of the Mozilla Public
  License, v. 2.0. If a copy of the MPL was not distributed with this
  file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.explore.server.services.workspace;

import lombok.Setter;
import org.gridsuite.explore.server.dto.WorkspaceInfos;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.Objects;
import java.util.UUID;

/**
 * @author Mathieu DEHARBE <mathieu.deharbe at rte-france.com>
 */
@Service
public class WorkspaceRestService {
    private static final String WORKSPACES_API_VERSION = "v1";
    private static final String DELIMITER = "/";
    private static final String WORKSPACES_PATH = DELIMITER + WORKSPACES_API_VERSION + DELIMITER + "workspaces";
    private static final String DUPLICATE_FROM_PARAMETER = "duplicateFrom";

    @Setter
    private String studyConfigServerBaseUri;

    private final RestClient restClient;

    public WorkspaceRestService(RestClient restClient, @Value("${gridsuite.services.study-config-server.base-uri:http://study-config-server/}") String studyConfigServerBaseUri) {
        this.studyConfigServerBaseUri = studyConfigServerBaseUri;
        this.restClient = restClient;
    }

    public WorkspaceInfos getWorkspace(UUID workspaceId) {
        Objects.requireNonNull(workspaceId);

        return restClient.get()
                .uri(studyConfigServerBaseUri + WORKSPACES_PATH + "/{uuid}", workspaceId)
                .retrieve()
                .body(WorkspaceInfos.class);
    }

    public UUID createWorkspace(WorkspaceInfos workspace) {
        Objects.requireNonNull(workspace);

        return restClient.post()
                .uri(studyConfigServerBaseUri + WORKSPACES_PATH)
                .contentType(MediaType.APPLICATION_JSON)
                .body(workspace)
                .retrieve()
                .body(UUID.class);
    }

    public UUID duplicateWorkspace(UUID sourceWorkspaceId) {
        Objects.requireNonNull(sourceWorkspaceId);

        return restClient.post()
                .uri(studyConfigServerBaseUri + WORKSPACES_PATH + "/{uuid}/duplicate", sourceWorkspaceId)
                .contentType(MediaType.APPLICATION_JSON)
                .retrieve()
                .body(UUID.class);
    }

    public void replaceWorkspace(UUID workspaceId, UUID sourceWorkspaceId) {
        Objects.requireNonNull(workspaceId);
        Objects.requireNonNull(sourceWorkspaceId);

        restClient.put()
                .uri(studyConfigServerBaseUri + WORKSPACES_PATH + DELIMITER + "{uuid}/replace?" + DUPLICATE_FROM_PARAMETER + "={duplicateFrom}",
                        workspaceId, sourceWorkspaceId)
                .contentType(MediaType.APPLICATION_JSON)
                .retrieve()
                .toBodilessEntity();
    }

    public void delete(UUID workspaceUuid) {
        Objects.requireNonNull(workspaceUuid);

        restClient.delete()
                .uri(studyConfigServerBaseUri + WORKSPACES_PATH + DELIMITER + "{uuid}", workspaceUuid)
                .retrieve()
                .toBodilessEntity();
    }
}
