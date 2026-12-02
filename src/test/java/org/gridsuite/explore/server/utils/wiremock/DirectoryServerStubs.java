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
import org.gridsuite.explore.server.dto.ElementAttributes;
import org.gridsuite.explore.server.dto.ReferenceAttributes;
import org.springframework.http.MediaType;

import java.util.List;
import java.util.UUID;

/**
 * @author Hugo Marcellin <hugo.marcelin at rte-france.com>
 */
public class DirectoryServerStubs {
    private static final String ELEMENTS_URI = "/v1/elements";

    private final WireMockServer wireMock;
    private final ObjectMapper objectMapper;

    public DirectoryServerStubs(WireMockServer wireMock, ObjectMapper objectMapper) {
        this.wireMock = wireMock;
        this.objectMapper = objectMapper;
    }

    public void stubElementReferences(UUID elementUuid, ReferenceAttributes... references) throws JsonProcessingException {
        ElementAttributes element = new ElementAttributes(elementUuid, "sharedModification", "MODIFICATION", "owner", 0L, null);
        element.setReferences(List.of(references));
        wireMock.stubFor(WireMock.get(WireMock.urlPathEqualTo(ELEMENTS_URI + "/" + elementUuid))
                .willReturn(WireMock.ok(objectMapper.writeValueAsString(element))
                        .withHeader("Content-Type", MediaType.APPLICATION_JSON_VALUE)));
    }
}
