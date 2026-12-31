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
import org.gridsuite.explore.server.services.diagram.SingleLineDiagramRestService;
import org.gridsuite.explore.server.services.directory.DirectoryRestService;
import org.gridsuite.explore.server.services.filter.FilterRestService;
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
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.web.client.HttpClientErrorException;

import java.util.List;
import java.util.UUID;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.json.JsonCompareMode.STRICT;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * @author Maissa Souissi <maissa.souissi at rte-france.com>
 */
@SpringBootTest
@AutoConfigureMockMvc
@ContextConfiguration(classes = {ExploreApplication.class, TestChannelBinderConfiguration.class})
@Import(AllowAllAuthTestConfiguration.class)
class DiagramConfigImportExportTest {

    private static final String BASE_URL = "/v1/explore/diagram-config";
    private static final String CONFIG_PATH = "/v1/network-area-diagram/config";
    private static final UUID CONFIG_UUID = UUID.randomUUID();
    private static final UUID NEW_CONFIG_UUID = UUID.randomUUID();
    private static final UUID PARENT_DIRECTORY_UUID = UUID.randomUUID();
    private static final UUID FILTER_UUID = UUID.randomUUID();
    private static final UUID REFERENCED_FILTER_UUID = UUID.randomUUID();

    private static final String CONFIG_FIELDS = """
        "voltageLevelIds":["vl1"],"scalingFactor":10,"positions":[{"voltageLevelId":"vl1","xPosition":1.5}],"filterUuid":"%s","filterName":"nadFilter"
        """.formatted(FILTER_UUID);
    private static final String STORED_CONFIG = "{\"id\":\"" + CONFIG_UUID + "\"," + CONFIG_FIELDS + "}";
    private static final String FILTER = """
        {"id":"%s","type":"EXPERT","rules":{"values":["%s"]}}
        """.formatted(FILTER_UUID, REFERENCED_FILTER_UUID);
    private static final String REFERENCED_FILTER = """
        {"id":"%s","type":"IDENTIFIER_LIST"}
        """.formatted(REFERENCED_FILTER_UUID);
    private static final String EXPORTED_CONFIG = """
        {"id":"%s",%s,"filters":[
            {"uuid":"%s","name":"nadFilter","content":%s},
            {"uuid":"%s","name":"referencedFilter","content":%s}]}
        """.formatted(CONFIG_UUID, CONFIG_FIELDS, FILTER_UUID, FILTER, REFERENCED_FILTER_UUID, REFERENCED_FILTER);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private SingleLineDiagramRestService singleLineDiagramRestService;

    @Autowired
    private FilterRestService filterRestService;

    @MockitoBean
    private DirectoryRestService directoryRestService;

    private WireMockServer server;

    @BeforeEach
    void setUp() {
        server = new WireMockServer(wireMockConfig().dynamicPort());
        server.start();
        singleLineDiagramRestService.setSingleLineDiagramServerBaseUri(server.baseUrl());
        filterRestService.setFilterServerBaseUri(server.baseUrl());

        stubStoredConfig(STORED_CONFIG);
        server.stubFor(post(urlPathEqualTo(CONFIG_PATH)).willReturn(okJson("\"" + NEW_CONFIG_UUID + "\"")));
        server.stubFor(delete(urlPathMatching(CONFIG_PATH + "/.*")).willReturn(ok()));
        server.stubFor(get(urlPathEqualTo("/v1/filters/referenced-filter-uuids")).willReturn(okJson("[\"" + REFERENCED_FILTER_UUID + "\"]")));
        server.stubFor(post(urlPathEqualTo("/v1/filters")).willReturn(ok()));
        server.stubFor(delete(urlPathMatching("/v1/filters/.*")).willReturn(ok()));
        stubExistingFilters();
    }

    @AfterEach
    void tearDown() {
        server.stop();
    }

    private void stubStoredConfig(String config) {
        server.stubFor(get(urlPathEqualTo(CONFIG_PATH + "/" + CONFIG_UUID)).willReturn(okJson(config)));
    }

    private void stubExistingFilters(String... filters) {
        server.stubFor(get(urlPathEqualTo("/v1/filters/metadata")).willReturn(okJson("[" + String.join(",", filters) + "]")));
    }

    private void mockReadableFilters(ElementAttributes... filters) {
        when(directoryRestService.getElementsInfos(List.of(FILTER_UUID, REFERENCED_FILTER_UUID), List.of("FILTER"), false)).thenReturn(List.of(filters));
    }

    private static ElementAttributes filterElement(UUID uuid, String name) {
        return new ElementAttributes(uuid, name, "FILTER", "owner", 0, null);
    }

    private ResultActions exportConfig() throws Exception {
        return mockMvc.perform(MockMvcRequestBuilders.get(BASE_URL + "/{id}/export", CONFIG_UUID));
    }

    private ResultActions importConfig(String config) throws Exception {
        return mockMvc.perform(MockMvcRequestBuilders.post(BASE_URL)
            .contentType(MediaType.APPLICATION_JSON)
            .content(config)
            .param("name", "imported")
            .param("description", "desc")
            .param("parentDirectoryUuid", PARENT_DIRECTORY_UUID.toString()));
    }

    private void verifyFilterInserted(UUID uuid, String content) {
        server.verify(1, postRequestedFor(urlPathEqualTo("/v1/filters")).withQueryParam("id", equalTo(uuid.toString())).withRequestBody(equalToJson(content)));
    }

    @Test
    void testGetDoesNotReadFilters() throws Exception {
        mockMvc.perform(MockMvcRequestBuilders.get(BASE_URL + "/{id}", CONFIG_UUID))
            .andExpect(status().isOk()).andExpect(content().json(STORED_CONFIG, STRICT));

        server.verify(0, anyRequestedFor(urlPathMatching("/v1/filters.*")));
        verifyNoInteractions(directoryRestService);
    }

    @Test
    void testExport() throws Exception {
        mockReadableFilters(filterElement(FILTER_UUID, "nadFilter"), filterElement(REFERENCED_FILTER_UUID, "referencedFilter"));
        stubExistingFilters(FILTER, REFERENCED_FILTER);

        exportConfig().andExpect(status().isOk()).andExpect(content().json(EXPORTED_CONFIG, STRICT));
    }

    @Test
    void testExportWithDeletedOrUnreadableFilters() throws Exception {
        mockReadableFilters();

        exportConfig().andExpect(status().isOk())
            .andExpect(content().json("{\"id\":\"" + CONFIG_UUID + "\"," + CONFIG_FIELDS + ",\"filters\":[]}", STRICT));
        server.verify(0, getRequestedFor(urlPathEqualTo("/v1/filters/metadata")));
    }

    @Test
    void testExportWithoutFilter() throws Exception {
        for (String config : List.of("{\"voltageLevelIds\":[]}", "{\"voltageLevelIds\":[],\"filterUuid\":null}")) {
            stubStoredConfig(config);
            exportConfig().andExpect(status().isOk()).andExpect(content().json("{\"voltageLevelIds\":[],\"filters\":[]}"));
        }
        server.verify(0, anyRequestedFor(urlPathMatching("/v1/filters.*")));
    }

    @Test
    void testExportNotFound() throws Exception {
        server.stubFor(get(urlPathEqualTo(CONFIG_PATH + "/" + CONFIG_UUID)).willReturn(notFound()));

        exportConfig().andExpect(status().isNotFound());
    }

    @Test
    void testImportCreatesDeletedFiltersWithTheirId() throws Exception {
        String result = importConfig(EXPORTED_CONFIG).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertEquals(NEW_CONFIG_UUID, objectMapper.readValue(result, UUID.class));

        verifyFilterInserted(FILTER_UUID, FILTER);
        verifyFilterInserted(REFERENCED_FILTER_UUID, REFERENCED_FILTER);
        ArgumentCaptor<ElementAttributes> filters = ArgumentCaptor.forClass(ElementAttributes.class);
        verify(directoryRestService, times(2)).createElementWithNewName(filters.capture(), eq(PARENT_DIRECTORY_UUID), eq(true));
        assertEquals(List.of(FILTER_UUID, REFERENCED_FILTER_UUID), filters.getAllValues().stream().map(ElementAttributes::getElementUuid).toList());
        assertEquals(List.of("nadFilter", "referencedFilter"), filters.getAllValues().stream().map(ElementAttributes::getElementName).toList());

        // Neither the id of the exported config nor the filters are sent to the diagram server
        server.verify(1, postRequestedFor(urlPathEqualTo(CONFIG_PATH)).withRequestBody(equalToJson("{" + CONFIG_FIELDS + "}")));
        ArgumentCaptor<ElementAttributes> config = ArgumentCaptor.forClass(ElementAttributes.class);
        verify(directoryRestService).createElement(config.capture(), eq(PARENT_DIRECTORY_UUID));
        assertEquals(NEW_CONFIG_UUID, config.getValue().getElementUuid());
        assertEquals("imported", config.getValue().getElementName());
        assertEquals("DIAGRAM_CONFIG", config.getValue().getType());
    }

    @Test
    void testImportKeepsExistingFilters() throws Exception {
        stubExistingFilters(FILTER);

        importConfig(EXPORTED_CONFIG).andExpect(status().isOk());

        server.verify(1, postRequestedFor(urlPathEqualTo("/v1/filters")));
        verifyFilterInserted(REFERENCED_FILTER_UUID, REFERENCED_FILTER);
    }

    @Test
    void testCreateWithoutExportedFilters() throws Exception {
        importConfig(STORED_CONFIG).andExpect(status().isOk());
        importConfig("{" + CONFIG_FIELDS + ",\"filters\":null}").andExpect(status().isOk());

        server.verify(2, postRequestedFor(urlPathEqualTo(CONFIG_PATH)).withRequestBody(equalToJson("{" + CONFIG_FIELDS + "}")));
        server.verify(0, anyRequestedFor(urlPathMatching("/v1/filters.*")));
    }

    @Test
    void testImportDeletesOnlyCreatedFiltersWhenConfigIsRefused() throws Exception {
        stubExistingFilters(REFERENCED_FILTER);
        server.stubFor(post(urlPathEqualTo(CONFIG_PATH)).willReturn(badRequest()));

        importConfig(EXPORTED_CONFIG).andExpect(status().isBadRequest());

        server.verify(1, deleteRequestedFor(urlPathMatching("/v1/filters/.*")));
        server.verify(1, deleteRequestedFor(urlPathEqualTo("/v1/filters/" + FILTER_UUID)));
        verify(directoryRestService).deleteDirectoryElement(FILTER_UUID);
        verify(directoryRestService, never()).createElement(any(), any());
    }

    @Test
    void testImportDeletesFiltersWhenOneCannotBeCreated() throws Exception {
        when(directoryRestService.createElementWithNewName(any(), any(), anyBoolean()))
            .thenReturn(null)
            .thenThrow(new HttpClientErrorException(HttpStatus.FORBIDDEN));

        importConfig(EXPORTED_CONFIG).andExpect(status().isForbidden());

        server.verify(1, deleteRequestedFor(urlPathEqualTo("/v1/filters/" + FILTER_UUID)));
        server.verify(1, deleteRequestedFor(urlPathEqualTo("/v1/filters/" + REFERENCED_FILTER_UUID)));
        server.verify(0, postRequestedFor(urlPathEqualTo(CONFIG_PATH)));
    }
}
