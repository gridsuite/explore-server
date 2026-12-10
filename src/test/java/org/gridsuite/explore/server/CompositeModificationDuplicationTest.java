/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.explore.server;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.WireMock;
import com.powsybl.ws.commons.security.AllowAllAuthTestConfiguration;
import org.gridsuite.explore.server.dto.ElementAttributes;
import org.gridsuite.explore.server.services.directory.DirectoryRestService;
import org.gridsuite.explore.server.services.modification.NetworkModificationRestService;
import org.gridsuite.explore.server.utils.elasticsearch.DisableElasticsearch;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.stream.binder.test.TestChannelBinderConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.gridsuite.explore.server.ExploreConstants.HEADER_USER_ID;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Duplication of a composite modification: the duplicate is created in the network modification server
 * directly with a name that is not already used in the target directory
 */
@SpringBootTest
@DisableElasticsearch
@AutoConfigureMockMvc
@ContextConfiguration(classes = {ExploreApplication.class, TestChannelBinderConfiguration.class})
@Import(AllowAllAuthTestConfiguration.class)
class CompositeModificationDuplicationTest {

    private static final String DUPLICATION_PATH = "/v1/network-composite-modifications/duplication";
    private static final String METADATA_PATH = "/v1/network-modifications/metadata";
    private static final String USER_ID = "userId";
    private static final String SOURCE_NAME = "myComposite";

    private static final UUID SOURCE_UUID = UUID.randomUUID();
    private static final UUID DUPLICATED_UUID = UUID.randomUUID();
    private static final UUID SOURCE_DIRECTORY_UUID = UUID.randomUUID();
    private static final UUID TARGET_DIRECTORY_UUID = UUID.randomUUID();
    private static final UUID EXISTING_UUID_1 = UUID.randomUUID();
    private static final UUID EXISTING_UUID_2 = UUID.randomUUID();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private DirectoryRestService directoryRestService;

    @Autowired
    private NetworkModificationRestService networkModificationRestService;

    private WireMockServer wireMockServer;

    @BeforeEach
    void setUp() throws JsonProcessingException {
        wireMockServer = new WireMockServer(wireMockConfig().dynamicPort());
        wireMockServer.start();
        directoryRestService.setDirectoryServerBaseUri(wireMockServer.baseUrl());
        networkModificationRestService.setNetworkModificationServerBaseUri(wireMockServer.baseUrl());

        // the source name is stored in the network modification server
        stubMetadata(List.of(SOURCE_UUID), List.of(SOURCE_NAME));
        wireMockServer.stubFor(WireMock.post(WireMock.urlPathEqualTo(DUPLICATION_PATH))
                .willReturn(WireMock.okJson(objectMapper.writeValueAsString(Map.of(SOURCE_UUID, DUPLICATED_UUID)))));
        wireMockServer.stubFor(WireMock.post(WireMock.urlPathMatching("/v1/directories/.*/elements"))
                .willReturn(WireMock.okJson(objectMapper.writeValueAsString(
                        new ElementAttributes(DUPLICATED_UUID, null, "MODIFICATION", USER_ID, 0L, null)))));
    }

    @AfterEach
    void tearDown() {
        wireMockServer.stop();
    }

    @Test
    void testDuplicateInTargetDirectoryWithNameConflict() throws Exception {
        // "myComposite" and "myComposite(1)" are already used in the target directory
        stubDirectoryModifications(TARGET_DIRECTORY_UUID, EXISTING_UUID_1, EXISTING_UUID_2);
        stubMetadata(List.of(EXISTING_UUID_1, EXISTING_UUID_2), List.of(SOURCE_NAME, SOURCE_NAME + "(1)"));

        UUID result = duplicate(TARGET_DIRECTORY_UUID);

        assertEquals(DUPLICATED_UUID, result);
        verifyDuplicationRequested(SOURCE_NAME + "(2)");
        verifyDirectoryElementCreated(TARGET_DIRECTORY_UUID);
        wireMockServer.verify(0, WireMock.getRequestedFor(WireMock.urlPathMatching("/v1/elements/.*/parentId")));
    }

    @Test
    void testDuplicateInSourceDirectoryWithoutNameConflict() throws Exception {
        // no target directory: the duplicate goes in the directory of the source
        wireMockServer.stubFor(WireMock.get(WireMock.urlPathEqualTo("/v1/elements/" + SOURCE_UUID + "/parentId"))
                .willReturn(WireMock.okJson(objectMapper.writeValueAsString(SOURCE_DIRECTORY_UUID))));
        stubDirectoryModifications(SOURCE_DIRECTORY_UUID);

        UUID result = duplicate(null);

        assertEquals(DUPLICATED_UUID, result);
        verifyDuplicationRequested(SOURCE_NAME);
        verifyDirectoryElementCreated(SOURCE_DIRECTORY_UUID);
    }

    @Test
    void testDuplicateUnknownSourceReturnsNotFound() throws Exception {
        // the network modification server knows no name for the source
        wireMockServer.stubFor(WireMock.get(WireMock.urlPathEqualTo(METADATA_PATH))
                .withQueryParam("ids", WireMock.equalTo(SOURCE_UUID.toString()))
                .willReturn(WireMock.okJson("[]")));

        mockMvc.perform(post("/v1/explore/composite-modifications/{id}/duplicate", SOURCE_UUID)
                        .param("parentDirectoryUuid", TARGET_DIRECTORY_UUID.toString())
                        .header(HEADER_USER_ID, USER_ID))
                .andExpect(status().isNotFound());

        // nothing is duplicated nor created in the directory
        wireMockServer.verify(0, WireMock.postRequestedFor(WireMock.urlPathEqualTo(DUPLICATION_PATH)));
        wireMockServer.verify(0, WireMock.postRequestedFor(WireMock.urlPathMatching("/v1/directories/.*/elements")));
    }

    @Test
    void testModificationNameCandidateUsesRealNames() throws Exception {
        // the real names of the modifications of the directory are stored in the network modification server
        stubDirectoryModifications(TARGET_DIRECTORY_UUID, EXISTING_UUID_1, EXISTING_UUID_2);
        stubMetadata(List.of(EXISTING_UUID_1, EXISTING_UUID_2), List.of(SOURCE_NAME, SOURCE_NAME + "(1)"));

        MvcResult mvcResult = mockMvc.perform(get("/v1/explore/directories/{directoryUuid}/{elementName}/newNameCandidate", TARGET_DIRECTORY_UUID, SOURCE_NAME)
                        .param("type", "MODIFICATION")
                        .header(HEADER_USER_ID, USER_ID))
                .andExpect(status().isOk())
                .andReturn();

        assertEquals(SOURCE_NAME + "(2)", mvcResult.getResponse().getContentAsString());
        wireMockServer.verify(0, WireMock.getRequestedFor(WireMock.urlPathMatching("/v1/directories/.*/newNameCandidate")));
    }

    private UUID duplicate(UUID targetDirectoryUuid) throws Exception {
        var request = post("/v1/explore/composite-modifications/{id}/duplicate", SOURCE_UUID)
                .header(HEADER_USER_ID, USER_ID);
        if (targetDirectoryUuid != null) {
            request.param("parentDirectoryUuid", targetDirectoryUuid.toString());
        }
        MvcResult mvcResult = mockMvc.perform(request)
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readValue(mvcResult.getResponse().getContentAsString(), UUID.class);
    }

    private void stubMetadata(List<UUID> ids, List<String> names) throws JsonProcessingException {
        List<Map<String, Object>> metadata = IntStream.range(0, ids.size())
                .mapToObj(i -> Map.<String, Object>of("id", ids.get(i).toString(), "name", names.get(i)))
                .toList();
        wireMockServer.stubFor(WireMock.get(WireMock.urlPathEqualTo(METADATA_PATH))
                .withQueryParam("ids", WireMock.equalTo(ids.stream().map(UUID::toString).collect(Collectors.joining(","))))
                .willReturn(WireMock.okJson(objectMapper.writeValueAsString(metadata))));
    }

    private void stubDirectoryModifications(UUID directoryUuid, UUID... modificationUuids) throws JsonProcessingException {
        // element names of modifications are null in the directory server
        List<ElementAttributes> elements = Stream.of(modificationUuids)
                .map(uuid -> new ElementAttributes(uuid, null, "MODIFICATION", USER_ID, 0L, null))
                .toList();
        wireMockServer.stubFor(WireMock.get(WireMock.urlPathEqualTo("/v1/directories/" + directoryUuid + "/elements"))
                .withQueryParam("elementTypes", WireMock.equalTo("MODIFICATION"))
                .withQueryParam("recursive", WireMock.equalTo("false"))
                .willReturn(WireMock.okJson(objectMapper.writeValueAsString(elements))));
    }

    private void verifyDuplicationRequested(String expectedName) throws JsonProcessingException {
        wireMockServer.verify(1, WireMock.postRequestedFor(WireMock.urlPathEqualTo(DUPLICATION_PATH))
                .withHeader("Content-Type", WireMock.containing(MediaType.APPLICATION_JSON_VALUE))
                .withRequestBody(WireMock.equalToJson(objectMapper.writeValueAsString(Map.of(SOURCE_UUID, expectedName)))));
    }

    private void verifyDirectoryElementCreated(UUID directoryUuid) {
        wireMockServer.verify(1, WireMock.postRequestedFor(WireMock.urlPathEqualTo("/v1/directories/" + directoryUuid + "/elements"))
                .withRequestBody(WireMock.matchingJsonPath("$.elementUuid", WireMock.equalTo(DUPLICATED_UUID.toString())))
                .withRequestBody(WireMock.matchingJsonPath("$.type", WireMock.equalTo("MODIFICATION"))));
    }
}
