/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.explore.server.utils.wiremock;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.WireMock;
import org.gridsuite.explore.server.dto.NodeInfos;
import org.springframework.http.MediaType;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * @author Hugo Marcellin <hugo.marcelin at rte-france.com>
 */
public class StudyServerStubs {
    private static final String NODES_INFOS_URI = "/v1/nodes/infos";
    private static final String ROOT_NETWORK_TAGS_URI = "/v1/studies/root-network-tags";

    private final WireMockServer wireMock;
    private final ObjectMapper objectMapper;

    public StudyServerStubs(WireMockServer wireMock, ObjectMapper objectMapper) {
        this.wireMock = wireMock;
        this.objectMapper = objectMapper;
    }

    public void stubNodesInfos(NodeInfos... nodesInfos) throws JsonProcessingException {
        wireMock.stubFor(WireMock.get(WireMock.urlPathEqualTo(NODES_INFOS_URI))
                .willReturn(WireMock.ok(objectMapper.writeValueAsString(List.of(nodesInfos)))
                        .withHeader("Content-Type", MediaType.APPLICATION_JSON_VALUE)));
    }

    public void stubRootNetworkTags(Map<UUID, List<String>> tagsByStudyUuid) throws JsonProcessingException {
        wireMock.stubFor(WireMock.post(WireMock.urlPathEqualTo(ROOT_NETWORK_TAGS_URI))
                .willReturn(WireMock.ok(objectMapper.writeValueAsString(tagsByStudyUuid))
                        .withHeader("Content-Type", MediaType.APPLICATION_JSON_VALUE)));
    }
}
