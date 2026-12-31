/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.explore.server;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.powsybl.ws.commons.security.AllowAllAuthTestConfiguration;
import org.gridsuite.explore.server.dto.ElementAttributes;
import org.gridsuite.explore.server.services.directory.DirectoryRestService;
import org.gridsuite.explore.server.services.filter.FilterRestService;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.client.HttpClientErrorException;

import java.util.List;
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
    private static final UUID NAD_FILTER_UUID = UUID.randomUUID();
    private static final UUID REFERENCED_FILTER_UUID = UUID.randomUUID();

    private static final String PANELS = """
        [{"type":"TREE","title":"Tree"},{"type":"NAD","title":"NAD","nadConfig":{"voltageLevelIds":["vl1"],"filterUuid":"%s"}}]
        """.formatted(NAD_FILTER_UUID);
    private static final String STORED_WORKSPACE = """
        {"id":"%s","name":"ws","panels":%s}
        """.formatted(WORKSPACE_UUID, PANELS);
    private static final String NAD_FILTER = """
        {"id":"%s","type":"EXPERT","rules":{"values":["%s"]}}
        """.formatted(NAD_FILTER_UUID, REFERENCED_FILTER_UUID);
    private static final String REFERENCED_FILTER = """
        {"id":"%s","type":"IDENTIFIER_LIST"}
        """.formatted(REFERENCED_FILTER_UUID);
    private static final String EXPORTED_WORKSPACE = """
        {"name":"ws","panels":%s,"filters":[
            {"uuid":"%s","name":"nadFilter","content":%s},
            {"uuid":"%s","name":"referencedFilter","content":%s}]}
        """.formatted(PANELS, NAD_FILTER_UUID, NAD_FILTER, REFERENCED_FILTER_UUID, REFERENCED_FILTER);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private WorkspaceRestService workspaceRestService;

    @Autowired
    private FilterRestService filterRestService;

    @MockitoBean
    private DirectoryRestService directoryRestService;

    private WireMockServer server;

    @BeforeEach
    void setUp() {
        server = new WireMockServer(wireMockConfig().dynamicPort());
        server.start();
        workspaceRestService.setStudyConfigServerBaseUri(server.baseUrl());
        filterRestService.setFilterServerBaseUri(server.baseUrl());

        server.stubFor(get(urlPathEqualTo("/v1/workspaces/" + WORKSPACE_UUID)).willReturn(okJson(STORED_WORKSPACE)));
        server.stubFor(post(urlPathEqualTo("/v1/workspaces")).willReturn(jsonResponse("\"" + NEW_WORKSPACE_UUID + "\"", 201)));
        server.stubFor(delete(urlPathMatching("/v1/workspaces/.*")).willReturn(noContent()));
        server.stubFor(get(urlPathEqualTo("/v1/filters/referenced-filter-uuids")).willReturn(okJson("[\"" + REFERENCED_FILTER_UUID + "\"]")));
        server.stubFor(post(urlPathEqualTo("/v1/filters")).willReturn(ok()));
        server.stubFor(delete(urlPathMatching("/v1/filters/.*")).willReturn(ok()));
        stubExistingFilters();
    }

    @AfterEach
    void tearDown() {
        server.stop();
    }

    private void stubExistingFilters(String... filters) {
        server.stubFor(get(urlPathEqualTo("/v1/filters/metadata")).willReturn(okJson("[" + String.join(",", filters) + "]")));
    }

    private void mockReadableFilters(ElementAttributes... filters) {
        when(directoryRestService.getElementsInfos(List.of(NAD_FILTER_UUID, REFERENCED_FILTER_UUID), List.of("FILTER"), false)).thenReturn(List.of(filters));
    }

    private static ElementAttributes filterElement(UUID uuid, String name) {
        return new ElementAttributes(uuid, name, "FILTER", "owner", 0, null);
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

    private void verifyFilterInserted(UUID uuid, String content) {
        server.verify(1, postRequestedFor(urlPathEqualTo("/v1/filters")).withQueryParam("id", equalTo(uuid.toString())).withRequestBody(equalToJson(content)));
    }

    @Test
    void testExport() throws Exception {
        mockReadableFilters(filterElement(NAD_FILTER_UUID, "nadFilter"), filterElement(REFERENCED_FILTER_UUID, "referencedFilter"));
        stubExistingFilters(NAD_FILTER, REFERENCED_FILTER);

        exportWorkspace().andExpect(status().isOk()).andExpect(content().json(EXPORTED_WORKSPACE));
    }

    @Test
    void testExportWithoutReadableFilter() throws Exception {
        mockReadableFilters();

        exportWorkspace().andExpect(status().isOk()).andExpect(content().json("{\"name\":\"ws\",\"panels\":" + PANELS + ",\"filters\":[]}"));
        server.verify(0, getRequestedFor(urlPathEqualTo("/v1/filters/metadata")));
    }

    @Test
    void testExportWithDeletedFilter() throws Exception {
        // Still in the directory, but no longer in the filter server
        mockReadableFilters(filterElement(NAD_FILTER_UUID, "nadFilter"), filterElement(REFERENCED_FILTER_UUID, "referencedFilter"));
        stubExistingFilters(REFERENCED_FILTER);

        exportWorkspace().andExpect(status().isOk()).andExpect(content().json("""
            {"filters":[{"uuid":"%s","name":"referencedFilter"}]}
            """.formatted(REFERENCED_FILTER_UUID)));
    }

    @Test
    void testExportWithNullFilter() throws Exception {
        server.stubFor(get(urlPathEqualTo("/v1/workspaces/" + WORKSPACE_UUID))
            .willReturn(okJson("{\"name\":\"ws\",\"panels\":[{\"type\":\"NAD\",\"nadConfig\":{\"filterUuid\":null}}]}")));

        exportWorkspace().andExpect(status().isOk()).andExpect(content().json("{\"filters\":[]}"));
    }

    @Test
    void testExportWithoutFilter() throws Exception {
        server.stubFor(get(urlPathEqualTo("/v1/workspaces/" + WORKSPACE_UUID))
            .willReturn(okJson("{\"name\":\"ws\",\"panels\":[{\"type\":\"NAD\",\"nadConfig\":{\"voltageLevelIds\":[]}}]}")));

        exportWorkspace().andExpect(status().isOk());
        server.verify(0, getRequestedFor(urlPathMatching("/v1/filters.*")));
    }

    @Test
    void testExportNotFound() throws Exception {
        server.stubFor(get(urlPathEqualTo("/v1/workspaces/" + WORKSPACE_UUID)).willReturn(notFound()));

        exportWorkspace().andExpect(status().isNotFound());
    }

    @Test
    void testImportCreatesDeletedFiltersWithTheirId() throws Exception {
        String result = importWorkspace(EXPORTED_WORKSPACE).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        assertEquals(NEW_WORKSPACE_UUID, objectMapper.readValue(result, UUID.class));

        verifyFilterInserted(NAD_FILTER_UUID, NAD_FILTER);
        verifyFilterInserted(REFERENCED_FILTER_UUID, REFERENCED_FILTER);
        ArgumentCaptor<ElementAttributes> filters = ArgumentCaptor.forClass(ElementAttributes.class);
        verify(directoryRestService, times(2)).createElementWithNewName(filters.capture(), eq(PARENT_DIRECTORY_UUID), eq(true));
        assertEquals(List.of(NAD_FILTER_UUID, REFERENCED_FILTER_UUID), filters.getAllValues().stream().map(ElementAttributes::getElementUuid).toList());
        assertEquals(List.of("nadFilter", "referencedFilter"), filters.getAllValues().stream().map(ElementAttributes::getElementName).toList());
        assertEquals(List.of("desc", "desc"), filters.getAllValues().stream().map(ElementAttributes::getDescription).toList());

        // The NAD configs keep the ids of the filters
        server.verify(1, postRequestedFor(urlPathEqualTo("/v1/workspaces")).withRequestBody(equalToJson("{\"name\":\"ws\",\"panels\":" + PANELS + "}")));
        ArgumentCaptor<ElementAttributes> workspace = ArgumentCaptor.forClass(ElementAttributes.class);
        verify(directoryRestService).createElement(workspace.capture(), eq(PARENT_DIRECTORY_UUID));
        assertEquals(NEW_WORKSPACE_UUID, workspace.getValue().getElementUuid());
        assertEquals("imported", workspace.getValue().getElementName());
        assertEquals("WORKSPACE", workspace.getValue().getType());
    }

    @Test
    void testImportKeepsExistingFilters() throws Exception {
        stubExistingFilters(NAD_FILTER);

        importWorkspace(EXPORTED_WORKSPACE).andExpect(status().isCreated());

        server.verify(1, postRequestedFor(urlPathEqualTo("/v1/filters")));
        verifyFilterInserted(REFERENCED_FILTER_UUID, REFERENCED_FILTER);
    }

    @Test
    void testImportWithoutFilter() throws Exception {
        importWorkspace("{\"name\":\"ws\",\"panels\":[]}").andExpect(status().isCreated());

        server.verify(0, anyRequestedFor(urlPathMatching("/v1/filters.*")));
    }

    @Test
    void testImportDeletesCreatedFiltersWhenWorkspaceIsRefused() throws Exception {
        stubExistingFilters(REFERENCED_FILTER);
        server.stubFor(post(urlPathEqualTo("/v1/workspaces")).willReturn(ResponseDefinitionBuilder.responseDefinition().withStatus(400)));

        importWorkspace(EXPORTED_WORKSPACE).andExpect(status().isBadRequest());

        server.verify(1, deleteRequestedFor(urlPathMatching("/v1/filters/.*")));
        server.verify(1, deleteRequestedFor(urlPathEqualTo("/v1/filters/" + NAD_FILTER_UUID)));
        verify(directoryRestService).deleteDirectoryElement(NAD_FILTER_UUID);
        verify(directoryRestService, never()).createElement(any(), any());
    }

    @Test
    void testImportDeletesEverythingWhenNameIsAlreadyUsed() throws Exception {
        when(directoryRestService.createElement(any(), any())).thenThrow(new HttpClientErrorException(HttpStatus.CONFLICT));

        importWorkspace(EXPORTED_WORKSPACE).andExpect(status().isConflict());

        server.verify(1, deleteRequestedFor(urlPathEqualTo("/v1/workspaces/" + NEW_WORKSPACE_UUID)));
        server.verify(1, deleteRequestedFor(urlPathEqualTo("/v1/filters/" + NAD_FILTER_UUID)));
        server.verify(1, deleteRequestedFor(urlPathEqualTo("/v1/filters/" + REFERENCED_FILTER_UUID)));
    }
}
