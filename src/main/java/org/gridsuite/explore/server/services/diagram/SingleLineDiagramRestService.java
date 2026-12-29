/*
  Copyright (c) 2026, RTE (http://www.rte-france.com)
  This Source Code Form is subject to the terms of the Mozilla Public
  License, v. 2.0. If a copy of the MPL was not distributed with this
  file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.explore.server.services.diagram;

import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.Setter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.Objects;
import java.util.UUID;

/**
 * @author Mathieu DEHARBE <mathieu.deharbe at rte-france.com>
 */
@Service
public class SingleLineDiagramRestService {

    private static final String SINGLE_LINE_DIAGRAM_API_VERSION = "v1";
    private static final String DELIMITER = "/";
    private static final String SINGLE_LINE_DIAGRAM_CONFIG_ROOT_PATH = DELIMITER + SINGLE_LINE_DIAGRAM_API_VERSION + DELIMITER + "network-area-diagram/config";

    @Setter
    String singleLineDiagramServerBaseUri;

    private final RestClient restClient;

    public SingleLineDiagramRestService(@Value("${gridsuite.services.single-line-diagram-server.base-uri:http://single-line-diagram-server/}") String singleLineDiagramServerBaseUri,
            RestClient restClient) {
        this.singleLineDiagramServerBaseUri = singleLineDiagramServerBaseUri;
        this.restClient = restClient;
    }

    public UUID createDiagramConfig(String diagramConfig) {
        Objects.requireNonNull(diagramConfig);

        var path = UriComponentsBuilder
                .fromPath(SINGLE_LINE_DIAGRAM_CONFIG_ROOT_PATH)
                .buildAndExpand()
                .toUriString();

        return restClient.post()
                .uri(singleLineDiagramServerBaseUri + path)
                .contentType(MediaType.APPLICATION_JSON)
                .body(diagramConfig)
                .retrieve()
                .body(UUID.class);
    }

    public ObjectNode getDiagramConfig(UUID configUuid) {
        Objects.requireNonNull(configUuid);

        var path = UriComponentsBuilder
                .fromPath(SINGLE_LINE_DIAGRAM_CONFIG_ROOT_PATH + DELIMITER + configUuid)
                .buildAndExpand()
                .toUriString();

        return restClient.get()
                .uri(singleLineDiagramServerBaseUri + path)
                .retrieve()
                .body(ObjectNode.class);
    }

    public UUID duplicateDiagramConfig(UUID sourceUuid) {
        Objects.requireNonNull(sourceUuid);

        String path = UriComponentsBuilder.fromPath(SINGLE_LINE_DIAGRAM_CONFIG_ROOT_PATH + DELIMITER + "{uuid}" + DELIMITER + "duplicate")
                .buildAndExpand(sourceUuid)
                .toUriString();

        return restClient.post()
                .uri(singleLineDiagramServerBaseUri + path)
                .contentType(MediaType.APPLICATION_JSON)
                .retrieve()
                .body(UUID.class);
    }

    public void updateDiagramConfig(UUID configUuid, String diagramConfig) {
        Objects.requireNonNull(configUuid);
        Objects.requireNonNull(diagramConfig);

        var path = UriComponentsBuilder
                .fromPath(SINGLE_LINE_DIAGRAM_CONFIG_ROOT_PATH + DELIMITER + configUuid)
                .buildAndExpand()
                .toUriString();

        restClient.put()
                .uri(singleLineDiagramServerBaseUri + path)
                .contentType(MediaType.APPLICATION_JSON)
                .body(diagramConfig)
                .retrieve()
                .toBodilessEntity();
    }

    public void delete(UUID configUuid) {
        Objects.requireNonNull(configUuid);

        var path = UriComponentsBuilder
                .fromPath(SINGLE_LINE_DIAGRAM_CONFIG_ROOT_PATH + DELIMITER + configUuid)
                .buildAndExpand()
                .toUriString();

        restClient.delete()
                .uri(singleLineDiagramServerBaseUri + path)
                .retrieve()
                .toBodilessEntity();
    }
}
