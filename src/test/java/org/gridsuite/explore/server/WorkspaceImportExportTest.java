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
import org.gridsuite.explore.server.dto.ElementAttributes;
import org.gridsuite.explore.server.services.directory.DirectoryRestService;
import org.gridsuite.explore.server.services.workspace.WorkspaceRestService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.cloud.stream.binder.test.TestChannelBinderConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.client.HttpClientErrorException;

import java.util.UUID;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * @author Maissa Souissi <maissa.souissi at rte-france.com>
 */
@SpringBootTest
@AutoConfigureMockMvc
@ContextConfiguration(classes = {ExploreApplication.class, TestChannelBinderConfiguration.class})
@Import(AllowAllAuthTestConfiguration.class)
class WorkspaceImportExportTest {

    private static final String BASE_URL = "/v1/explore/workspaces";
    private static final UUID WORKSPACE_UUID = UUID.randomUUID();
    private static final UUID NEW_WORKSPACE_UUID = UUID.randomUUID();
    private static final UUID PARENT_DIRECTORY_UUID = UUID.randomUUID();
    private static final UUID FILTER_UUID = UUID.randomUUID();

    private static final String PANELS = """
        [{"type":"TREE","title":"Tree"},{"type":"NAD","title":"NAD","nadConfig":{"voltageLevelIds":["vl1"],"filterUuid":"%s"}}]
        """.formatted(FILTER_UUID);
    private static final String STORED_WORKSPACE = """
        {"id":"%s","name":"ws","panels":%s}
        """.formatted(WORKSPACE_UUID, PANELS);
    private static final String EXPORTED_WORKSPACE = """
        {"name":"ws","panels":%s}
        """.formatted(PANELS);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private WorkspaceRestService workspaceRestService;

    @MockitoBean
    private DirectoryRestService directoryRestService;

    private WireMockServer server;

    @BeforeEach
    void setUp() {
        server = new WireMockServer(wireMockConfig().dynamicPort());
        server.start();
        workspaceRestService.setStudyConfigServerBaseUri(server.baseUrl());

        server.stubFor(get(urlPathEqualTo("/v1/workspaces/" + WORKSPACE_UUID)).willReturn(okJson(STORED_WORKSPACE)));
        server.stubFor(post(urlPathEqualTo("/v1/workspaces")).willReturn(jsonResponse("\"" + NEW_WORKSPACE_UUID + "\"", 201)));
        server.stubFor(delete(urlPathMatching("/v1/workspaces/.*")).willReturn(noContent()));
    }

    @AfterEach
    void tearDown() {
        server.stop();
    }

    private ResultActions exportWorkspace() throws Exception {
        return mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(BASE_URL + "/{id}", WORKSPACE_UUID));
    }

    private ResultActions importWorkspace(String workspace) throws Exception {
        return mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(BASE_URL)
            .contentType(MediaType.APPLICATION_JSON)
            .content(workspace)
            .param("name", "imported")
            .param("description", "desc")
            .param("parentDirectoryUuid", PARENT_DIRECTORY_UUID.toString()));
    }

    @Test
    void testExport() throws Exception {
        exportWorkspace().andExpect(status().isOk()).andExpect(content().json(EXPORTED_WORKSPACE, JsonCompareMode.STRICT));
    }

    @Test
    void testExportNotFound() throws Exception {
        server.stubFor(get(urlPathEqualTo("/v1/workspaces/" + WORKSPACE_UUID)).willReturn(notFound()));

        exportWorkspace().andExpect(status().isNotFound());
    }

    @Test
    void testImport() throws Exception {
        String result = importWorkspace(EXPORTED_WORKSPACE).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        assertEquals(NEW_WORKSPACE_UUID, objectMapper.readValue(result, UUID.class));

        // The NAD configs keep the ids of the filters
        server.verify(1, postRequestedFor(urlPathEqualTo("/v1/workspaces")).withRequestBody(equalToJson(EXPORTED_WORKSPACE)));
        ArgumentCaptor<ElementAttributes> workspace = ArgumentCaptor.forClass(ElementAttributes.class);
        verify(directoryRestService).createElement(workspace.capture(), eq(PARENT_DIRECTORY_UUID));
        assertEquals(NEW_WORKSPACE_UUID, workspace.getValue().getElementUuid());
        assertEquals("imported", workspace.getValue().getElementName());
        assertEquals("desc", workspace.getValue().getDescription());
        assertEquals("WORKSPACE", workspace.getValue().getType());
    }

    @Test
    void testImportRefusedWorkspace() throws Exception {
        server.stubFor(post(urlPathEqualTo("/v1/workspaces")).willReturn(badRequest()));

        importWorkspace(EXPORTED_WORKSPACE).andExpect(status().isBadRequest());

        verify(directoryRestService, never()).createElement(any(), any());
    }

    @Test
    void testImportDeletesWorkspaceWhenNameIsAlreadyUsed() throws Exception {
        when(directoryRestService.createElement(any(), any())).thenThrow(new HttpClientErrorException(HttpStatus.CONFLICT));

        importWorkspace(EXPORTED_WORKSPACE).andExpect(status().isConflict());

        server.verify(1, deleteRequestedFor(urlPathEqualTo("/v1/workspaces/" + NEW_WORKSPACE_UUID)));
    }
}
