/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.explore.server;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.powsybl.ws.commons.security.AllowAllAuthTestConfiguration;
import org.gridsuite.explore.server.dto.NodeInfos;
import org.gridsuite.explore.server.dto.ReferenceAttributes;
import org.gridsuite.explore.server.dto.ReferenceContainer;
import org.gridsuite.explore.server.services.directory.DirectoryRestService;
import org.gridsuite.explore.server.services.modification.NetworkModificationRestService;
import org.gridsuite.explore.server.services.study.StudyRestService;
import org.gridsuite.explore.server.utils.TestUtils;
import org.gridsuite.explore.server.utils.elasticsearch.DisableElasticsearch;
import org.gridsuite.explore.server.utils.wiremock.DirectoryServerStubs;
import org.gridsuite.explore.server.utils.wiremock.NetworkModificationServerStubs;
import org.gridsuite.explore.server.utils.wiremock.StudyServerStubs;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.stream.binder.test.OutputDestination;
import org.springframework.cloud.stream.binder.test.TestChannelBinderConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.gridsuite.explore.server.ExploreConstants.HEADER_USER_ID;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Deleting root network tags of a composite modification, allowed only for the tags no study uses it with anymore
 */
@SpringBootTest
@DisableElasticsearch
@AutoConfigureMockMvc
@ContextConfiguration(classes = {ExploreApplication.class, TestChannelBinderConfiguration.class})
@Import(AllowAllAuthTestConfiguration.class)
class CompositeRootNetworkTagsDeletionTest {

    private static final UUID COMPOSITE_UUID = UUID.randomUUID();
    private static final UUID NODE_UUID = UUID.randomUUID();
    private static final UUID STUDY_UUID = UUID.randomUUID();
    private static final String USER_ID = "userId";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private DirectoryRestService directoryRestService;

    @Autowired
    private StudyRestService studyRestService;

    @Autowired
    private NetworkModificationRestService networkModificationRestService;

    @Autowired
    private OutputDestination output;

    private WireMockServer wireMockServer;
    private DirectoryServerStubs directoryServerStubs;
    private StudyServerStubs studyServerStubs;
    private NetworkModificationServerStubs networkModificationServerStubs;

    @BeforeEach
    void setUp() {
        wireMockServer = new WireMockServer(wireMockConfig().dynamicPort());
        wireMockServer.start();
        directoryRestService.setDirectoryServerBaseUri(wireMockServer.baseUrl());
        studyRestService.setStudyServerBaseUri(wireMockServer.baseUrl());
        networkModificationRestService.setNetworkModificationServerBaseUri(wireMockServer.baseUrl());
        directoryServerStubs = new DirectoryServerStubs(wireMockServer, objectMapper);
        studyServerStubs = new StudyServerStubs(wireMockServer, objectMapper);
        networkModificationServerStubs = new NetworkModificationServerStubs(wireMockServer);
        networkModificationServerStubs.stubDeleteRootNetworkTags();
        output.clear();
    }

    @AfterEach
    void tearDown() {
        wireMockServer.stop();
    }

    @Test
    void testDeleteRootNetworkTagsNoStudyUses() throws Exception {
        directoryServerStubs.stubElementReferences(COMPOSITE_UUID);

        mockMvc.perform(delete("/v1/explore/composite-modifications/{id}/root-network-tags", COMPOSITE_UUID)
                        .header(HEADER_USER_ID, USER_ID)
                        .param("rootNetworkTags", "R1", "R2"))
                .andExpect(status().isOk());

        networkModificationServerStubs.verifyDeleteRootNetworkTags(COMPOSITE_UUID, "R1", "R2");
        TestUtils.assertElementUpdatedSent(output, COMPOSITE_UUID, USER_ID);
    }

    @Test
    void testDeleteRootNetworkTagsStillUsedIsRefused() throws Exception {
        directoryServerStubs.stubElementReferences(COMPOSITE_UUID, ReferenceAttributes.builder()
                .referenceId(UUID.randomUUID())
                .referenceType(ReferenceAttributes.ReferenceType.STUDY_NODE)
                .referenceContainer(ReferenceContainer.builder().rootContainerId(STUDY_UUID).containerId(NODE_UUID).build())
                .build());
        studyServerStubs.stubNodesInfos(new NodeInfos(NODE_UUID, "node", STUDY_UUID));
        studyServerStubs.stubRootNetworkTags(Map.of(STUDY_UUID, List.of("R1")));

        // R2 is no longer used, but R1 still is: nothing is deleted
        mockMvc.perform(delete("/v1/explore/composite-modifications/{id}/root-network-tags", COMPOSITE_UUID)
                        .header(HEADER_USER_ID, USER_ID)
                        .param("rootNetworkTags", "R1", "R2"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.businessErrorCode").value("explore.rootNetworkTagsInUse"))
                .andExpect(jsonPath("$.businessErrorValues.tags").value("R1"));

        networkModificationServerStubs.verifyNoDeleteRootNetworkTags();
        assertNull(output.receive(100, "element.update"));
    }
}
