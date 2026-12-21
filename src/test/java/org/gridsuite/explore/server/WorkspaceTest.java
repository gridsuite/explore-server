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
import org.gridsuite.explore.server.services.workspace.WorkspaceRestService;
import org.gridsuite.explore.server.utils.TestUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.cloud.stream.binder.test.OutputDestination;
import org.springframework.cloud.stream.binder.test.TestChannelBinderConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.gridsuite.explore.server.ExploreConstants.HEADER_USER_ID;
import static org.gridsuite.explore.server.dto.DirectoryElementStatus.CREATED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * @author Ayoub LABIDI <ayoub.labidi at rte-france.com>
 */
@SpringBootTest
@ExtendWith(MockitoExtension.class)
@AutoConfigureMockMvc
@ContextConfiguration(classes = {ExploreApplication.class, TestChannelBinderConfiguration.class})
@Import(AllowAllAuthTestConfiguration.class)
class WorkspaceTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private WorkspaceRestService workspaceRestService;

    @MockitoBean
    private DirectoryRestService directoryRestService;

    @Autowired
    private OutputDestination output;

    @Captor
    private ArgumentCaptor<ElementAttributes> elementAttributesCaptor;

    private WireMockServer wireMockServer;

    private static final String BASE_URL = "/v1/explore/workspaces";
    private static final String STUDY_CONFIG_SERVER_BASE_URL = "/v1/workspaces";
    private static final UUID WORKSPACE_UUID = UUID.randomUUID();
    private static final UUID SOURCE_WORKSPACE_UUID = UUID.randomUUID();
    private static final UUID PARENT_DIRECTORY_UUID = UUID.randomUUID();
    private static final String WORKSPACE_NAME = "Test Workspace";
    private static final String USER_ID = "userId";
    private static final String WORKSPACE_JSON = "{\"id\":\"" + WORKSPACE_UUID + "\",\"name\":\"" + WORKSPACE_NAME + "\",\"panels\":[]}";

    @BeforeEach
    void setUp() throws JsonProcessingException {
        wireMockServer = new WireMockServer(wireMockConfig().dynamicPort());
        wireMockServer.start();
        workspaceRestService.setStudyConfigServerBaseUri(wireMockServer.baseUrl());

        wireMockServer.stubFor(WireMock.post(WireMock.urlPathEqualTo(STUDY_CONFIG_SERVER_BASE_URL + "/" + SOURCE_WORKSPACE_UUID + "/duplicate"))
                .willReturn(WireMock.aResponse()
                        .withStatus(201)
                        .withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                        .withBody(objectMapper.writeValueAsString(WORKSPACE_UUID))));

        wireMockServer.stubFor(WireMock.put(WireMock.urlPathMatching(STUDY_CONFIG_SERVER_BASE_URL + "/.*/replace"))
                .willReturn(WireMock.noContent()));

        wireMockServer.stubFor(WireMock.get(WireMock.urlPathEqualTo(STUDY_CONFIG_SERVER_BASE_URL + "/" + WORKSPACE_UUID))
                .willReturn(WireMock.okJson(WORKSPACE_JSON)));

        wireMockServer.stubFor(WireMock.delete(WireMock.urlPathMatching(STUDY_CONFIG_SERVER_BASE_URL + "/.*"))
                .willReturn(WireMock.noContent()));
    }

    @AfterEach
    void teardown() {
        if (wireMockServer != null) {
            wireMockServer.stop();
        }
    }

    @Test
    void testCreateWorkspace() throws Exception {
        mockMvc.perform(post(BASE_URL)
                        .param("workspaceId", SOURCE_WORKSPACE_UUID.toString())
                        .param("name", WORKSPACE_NAME)
                        .param("description", "Test workspace description")
                        .param("parentDirectoryUuid", PARENT_DIRECTORY_UUID.toString()))
                .andExpect(status().isCreated());

        verify(directoryRestService, times(1)).createElement(elementAttributesCaptor.capture(), eq(PARENT_DIRECTORY_UUID));
        assertEquals(WORKSPACE_UUID, elementAttributesCaptor.getValue().getElementUuid());
    }

    @Test
    void testReplaceWorkspace() throws Exception {
        output.clear();
        mockMvc.perform(put(BASE_URL + "/{id}", WORKSPACE_UUID)
                        .header(HEADER_USER_ID, USER_ID)
                        .param("workspaceId", SOURCE_WORKSPACE_UUID.toString())
                        .param("name", WORKSPACE_NAME)
                        .param("description", "Updated description"))
                .andExpect(status().isNoContent());

        verify(directoryRestService, times(1)).updateElement(eq(WORKSPACE_UUID), elementAttributesCaptor.capture());
        TestUtils.assertElementUpdatedSent(output, WORKSPACE_UUID, USER_ID);
    }

    @Test
    void testDuplicateWorkspace() throws Exception {
        String result = mockMvc.perform(post(BASE_URL + "/" + SOURCE_WORKSPACE_UUID + "/duplicate")
                        .param("parentDirectoryUuid", PARENT_DIRECTORY_UUID.toString()))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        UUID duplicatedWorkspaceId = objectMapper.readValue(result, UUID.class);

        verify(directoryRestService, times(1)).duplicateElement(SOURCE_WORKSPACE_UUID, WORKSPACE_UUID, PARENT_DIRECTORY_UUID, CREATED);
        assertEquals(WORKSPACE_UUID, duplicatedWorkspaceId);
    }

    @Test
    void testDuplicateWorkspaceInSameDirectory() throws Exception {
        String result = mockMvc.perform(post(BASE_URL + "/" + SOURCE_WORKSPACE_UUID + "/duplicate"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        UUID createdWorkspaceId = objectMapper.readValue(result, UUID.class);

        verify(directoryRestService, times(1)).duplicateElement(SOURCE_WORKSPACE_UUID, WORKSPACE_UUID, null, CREATED);
        assertEquals(WORKSPACE_UUID, createdWorkspaceId);
    }

    @Test
    void testGetWorkspace() throws Exception {
        mockMvc.perform(get(BASE_URL + "/{id}", WORKSPACE_UUID))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().json(WORKSPACE_JSON));
    }

    @Test
    void testGetWorkspaceNotFound() throws Exception {
        wireMockServer.resetAll();
        wireMockServer.stubFor(WireMock.get(WireMock.urlPathEqualTo(STUDY_CONFIG_SERVER_BASE_URL + "/" + WORKSPACE_UUID))
                .willReturn(WireMock.notFound()));

        mockMvc.perform(get(BASE_URL + "/{id}", WORKSPACE_UUID))
                .andExpect(status().isNotFound());
    }

    @Test
    void testCreateWorkspaceServiceError() throws Exception {
        wireMockServer.resetAll();
        wireMockServer.stubFor(WireMock.post(WireMock.urlPathEqualTo(STUDY_CONFIG_SERVER_BASE_URL + "/" + SOURCE_WORKSPACE_UUID + "/duplicate"))
                .willReturn(WireMock.serverError()));

        mockMvc.perform(post(BASE_URL)
                        .param("workspaceId", SOURCE_WORKSPACE_UUID.toString())
                        .param("name", WORKSPACE_NAME)
                        .param("description", "Test workspace description")
                        .param("parentDirectoryUuid", PARENT_DIRECTORY_UUID.toString()))
                .andExpect(status().isInternalServerError());
    }

    @Test
    void testReplaceWorkspaceServiceError() throws Exception {
        wireMockServer.resetAll();
        wireMockServer.stubFor(WireMock.put(WireMock.urlPathMatching(STUDY_CONFIG_SERVER_BASE_URL + "/.*/replace"))
                .willReturn(WireMock.serverError()));

        mockMvc.perform(put(BASE_URL + "/{id}", WORKSPACE_UUID)
                        .param("workspaceId", SOURCE_WORKSPACE_UUID.toString())
                        .param("name", WORKSPACE_NAME)
                        .param("description", "Updated description"))
                .andExpect(status().isInternalServerError());
    }

    @Test
    void testDuplicateWorkspaceServiceError() throws Exception {
        wireMockServer.resetAll();
        wireMockServer.stubFor(WireMock.post(WireMock.urlPathEqualTo(STUDY_CONFIG_SERVER_BASE_URL + "/" + SOURCE_WORKSPACE_UUID + "/duplicate"))
                .willReturn(WireMock.serverError()));

        mockMvc.perform(post(BASE_URL + "/" + SOURCE_WORKSPACE_UUID + "/duplicate")
                        .param("parentDirectoryUuid", PARENT_DIRECTORY_UUID.toString()))
                .andExpect(status().isInternalServerError());
    }
}
