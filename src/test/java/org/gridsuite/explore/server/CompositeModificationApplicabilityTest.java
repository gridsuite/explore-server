/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.explore.server;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.WireMock;
import com.powsybl.ws.commons.security.AllowAllAuthTestConfiguration;
import org.gridsuite.explore.server.services.directory.DirectoryService;
import org.gridsuite.explore.server.services.modification.NetworkModificationRestService;
import org.gridsuite.explore.server.utils.TestUtils;
import org.gridsuite.explore.server.utils.elasticsearch.DisableElasticsearch;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.stream.binder.test.OutputDestination;
import org.springframework.cloud.stream.binder.test.TestChannelBinderConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;

import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.gridsuite.explore.server.ExploreConstants.HEADER_USER_ID;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@DisableElasticsearch
@AutoConfigureMockMvc
@ContextConfiguration(classes = {ExploreApplication.class, TestChannelBinderConfiguration.class})
@Import(AllowAllAuthTestConfiguration.class)
class CompositeModificationApplicabilityTest {

    private static final String APPLICABILITY_PATH = "/v1/network-modifications/root-network-applicability";
    private static final String ACTIVATION_PATH = "/v1/network-modifications/activation";
    private static final UUID COMPOSITE_UUID = UUID.randomUUID();
    private static final UUID FIRST_UUID = UUID.randomUUID();
    private static final UUID SECOND_UUID = UUID.randomUUID();
    private static final String USER_ID = "userId";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private NetworkModificationRestService networkModificationRestService;

    @MockitoBean
    private DirectoryService directoryService;

    @Autowired
    private OutputDestination output;

    private WireMockServer wireMockServer;

    @BeforeEach
    void setUp() {
        wireMockServer = new WireMockServer(wireMockConfig().dynamicPort());
        wireMockServer.start();
        networkModificationRestService.setNetworkModificationServerBaseUri(wireMockServer.baseUrl());
        wireMockServer.stubFor(WireMock.put(WireMock.urlPathEqualTo(APPLICABILITY_PATH)).willReturn(WireMock.ok()));
        wireMockServer.stubFor(WireMock.put(WireMock.urlPathEqualTo(ACTIVATION_PATH)).willReturn(WireMock.ok()));
        output.clear();
    }

    @AfterEach
    void teardown() {
        wireMockServer.stop();
    }

    @Test
    void testUpdateRootNetworkApplicability() throws Exception {
        mockMvc.perform(put("/v1/explore/composite-modifications/{id}/network-modifications/root-network-applicability", COMPOSITE_UUID)
                        .header(HEADER_USER_ID, USER_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(List.of(FIRST_UUID, SECOND_UUID)))
                        .param("rootNetworkTag", "R1")
                        .param("applicable", "false"))
                .andExpect(status().isOk());

        wireMockServer.verify(1, WireMock.putRequestedFor(WireMock.urlPathEqualTo(APPLICABILITY_PATH))
                .withHeader("Content-Type", WireMock.containing(MediaType.APPLICATION_JSON_VALUE))
                .withRequestBody(WireMock.equalToJson(objectMapper.writeValueAsString(List.of(FIRST_UUID, SECOND_UUID))))
                .withQueryParam("rootNetworkTag", WireMock.equalTo("R1"))
                .withQueryParam("applicable", WireMock.equalTo("false"))
                .withHeader(HEADER_USER_ID, WireMock.equalTo(USER_ID)));
        TestUtils.assertElementUpdatedSent(output, COMPOSITE_UUID, USER_ID);
    }

    @Test
    void testUpdateRootNetworkApplicabilityFailureIsNotNotified() throws Exception {
        wireMockServer.stubFor(WireMock.put(WireMock.urlPathEqualTo(APPLICABILITY_PATH)).willReturn(WireMock.forbidden()));

        mockMvc.perform(put("/v1/explore/composite-modifications/{id}/network-modifications/root-network-applicability", COMPOSITE_UUID)
                        .header(HEADER_USER_ID, USER_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(List.of(FIRST_UUID)))
                        .param("rootNetworkTag", "R1")
                        .param("applicable", "true"))
                .andExpect(status().isForbidden());

        assertNull(output.receive(100, "element.update"));
    }

    @Test
    void testUpdateCompositeModificationActivation() throws Exception {
        mockMvc.perform(put("/v1/explore/composite-modifications/{id}/network-modifications/activation", COMPOSITE_UUID)
                        .header(HEADER_USER_ID, USER_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(List.of(FIRST_UUID, SECOND_UUID)))
                        .param("active", "false"))
                .andExpect(status().isOk());

        wireMockServer.verify(1, WireMock.putRequestedFor(WireMock.urlPathEqualTo(ACTIVATION_PATH))
                .withHeader("Content-Type", WireMock.containing(MediaType.APPLICATION_JSON_VALUE))
                .withRequestBody(WireMock.equalToJson(objectMapper.writeValueAsString(List.of(FIRST_UUID, SECOND_UUID))))
                .withQueryParam("active", WireMock.equalTo("false"))
                .withHeader(HEADER_USER_ID, WireMock.equalTo(USER_ID)));
        TestUtils.assertElementUpdatedSent(output, COMPOSITE_UUID, USER_ID);
    }

    @Test
    void testUpdateCompositeModificationActivationFailureIsNotNotified() throws Exception {
        wireMockServer.stubFor(WireMock.put(WireMock.urlPathEqualTo(ACTIVATION_PATH)).willReturn(WireMock.forbidden()));

        mockMvc.perform(put("/v1/explore/composite-modifications/{id}/network-modifications/activation", COMPOSITE_UUID)
                        .header(HEADER_USER_ID, USER_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(List.of(FIRST_UUID)))
                        .param("active", "true"))
                .andExpect(status().isForbidden());

        assertNull(output.receive(100, "element.update"));
    }
}
