/**
 * Copyright (c) 2024, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.explore.server;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.powsybl.ws.commons.security.AllowAllAuthTestConfiguration;
import lombok.SneakyThrows;
import mockwebserver3.Dispatcher;
import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import mockwebserver3.RecordedRequest;
import mockwebserver3.junit5.StartStop;
import okhttp3.Headers;
import org.gridsuite.explore.server.dto.ElementAttributes;
import org.gridsuite.explore.server.services.UserAdminService;
import org.gridsuite.explore.server.services.directory.DirectoryRestService;
import org.gridsuite.explore.server.services.spreadsheet.SpreadsheetConfigRestService;
import org.gridsuite.explore.server.utils.TestUtils;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.cloud.stream.binder.test.OutputDestination;
import org.springframework.cloud.stream.binder.test.TestChannelBinderConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.gridsuite.explore.server.ExploreConstants.HEADER_USER_ID;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * @author Achour BERRAHMA <achour.berrahma at rte-france.com>
 */
@SpringBootTest(classes = {ExploreApplication.class, TestChannelBinderConfiguration.class})
@AutoConfigureMockMvc
@Import(AllowAllAuthTestConfiguration.class)
class SpreadsheetConfigTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private SpreadsheetConfigRestService spreadsheetConfigRestService;

    @Autowired
    private DirectoryRestService directoryRestService;

    @Autowired
    private UserAdminService userAdminService;

    @Autowired
    private OutputDestination output;

    @StartStop
    final MockWebServer mockWebServer = new MockWebServer();

    private static final String BASE_URL = "/v1/explore/spreadsheet-configs";
    private static final String SPREADSHEET_CONFIG_SERVER_BASE_URL = "/v1/spreadsheet-configs";
    private static final UUID CONFIG_UUID = UUID.randomUUID();
    private static final UUID DUPLICATED_CONFIG_UUID = UUID.randomUUID();
    private static final UUID PARENT_DIRECTORY_UUID = UUID.randomUUID();
    private static final String USER_ID = "testUser";
    private static final String CONFIG_NAME = "Test Config";

    private String spreadsheetConfigJson;

    @BeforeEach
    void initialize() {
        String baseUrl = String.format("http://localhost:%s", mockWebServer.getPort());
        spreadsheetConfigRestService.setSpreadsheetConfigServerBaseUri(baseUrl);
        directoryRestService.setDirectoryServerBaseUri(baseUrl);
        userAdminService.setUserAdminServerBaseUri(baseUrl);
        output.clear();

        spreadsheetConfigJson = "{\"sheetType\":\"GENERATORS\",\"customColumns\":[{\"id\":\"" + UUID.randomUUID() + "\",\"name\":\"Custom Column\",\"formula\":\"SUM(A1:A10)\"}]}";

        mockWebServer.setDispatcher(new Dispatcher() {
            @NotNull
            @SneakyThrows
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                String path = request.getTarget();
                if (path.matches(SPREADSHEET_CONFIG_SERVER_BASE_URL) && "POST".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(201).headers(Headers.of("Content-Type", "application/json")).body(objectMapper.writeValueAsString(CONFIG_UUID)).build();
                } else if (path.matches(SPREADSHEET_CONFIG_SERVER_BASE_URL + "/" + CONFIG_UUID) && "GET".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(200).headers(Headers.of("Content-Type", "application/json")).body(spreadsheetConfigJson).build();
                } else if (path.matches(SPREADSHEET_CONFIG_SERVER_BASE_URL + "/" + CONFIG_UUID) && "PUT".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(204).build();
                } else if (path.matches(SPREADSHEET_CONFIG_SERVER_BASE_URL + "/" + CONFIG_UUID + "/duplicate") && "POST".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(201).headers(Headers.of("Content-Type", "application/json")).body(objectMapper.writeValueAsString(DUPLICATED_CONFIG_UUID)).build();
                } else if (path.matches(SPREADSHEET_CONFIG_SERVER_BASE_URL + "/metadata\\?ids=" + CONFIG_UUID)) {
                    Map<String, Object> metadata = new HashMap<>();
                    metadata.put("id", CONFIG_UUID);
                    metadata.put("sheetType", "GENERATORS");
                    return new MockResponse.Builder().code(200).headers(Headers.of("Content-Type", "application/json")).body(objectMapper.writeValueAsString(List.of(metadata))).build();
                } else if (path.matches("/v1/elements\\?ids=.*")) {
                    ElementAttributes elementAttributes = new ElementAttributes(
                            CONFIG_UUID,
                            CONFIG_NAME,
                            "SPREADSHEET_CONFIG",
                            USER_ID,
                            0L,
                            null
                    );
                    return new MockResponse.Builder().code(200).headers(Headers.of("Content-Type", "application/json")).body(objectMapper.writeValueAsString(List.of(elementAttributes))).build();
                } else if (path.matches("/v1/directories/.*/elements\\?allowNewName=.*") && "POST".equals(request.getMethod())) {
                    ElementAttributes elementAttributes = new ElementAttributes(CONFIG_UUID, CONFIG_NAME, "SPREADSHEET_CONFIG", USER_ID, 0L, null);
                    return new MockResponse.Builder().code(200).headers(Headers.of("Content-Type", "application/json")).body(objectMapper.writeValueAsString(elementAttributes)).build();
                } else if (path.matches("/v1/directories/" + PARENT_DIRECTORY_UUID + "/elements")) {
                    return new MockResponse.Builder().code(200).build();
                } else if (path.matches("/v1/elements/" + CONFIG_UUID) && "PUT".equals(request.getMethod())) {
                    // Mock response for updating element in directory
                    return new MockResponse.Builder().code(200).build();
                } else if (path.matches("/v1/elements/.*/duplicate\\?newElementUuid=.*")) {
                    ElementAttributes duplicatedElement = new ElementAttributes(DUPLICATED_CONFIG_UUID, CONFIG_NAME + " (copy)", "SPREADSHEET_CONFIG", USER_ID, 0L, null);
                    return new MockResponse.Builder().code(200).headers(Headers.of("Content-Type", "application/json")).body(objectMapper.writeValueAsString(duplicatedElement)).build();
                } else if (path.matches("/v1/elements/authorized\\?accessType=.*&ids=.*&targetDirectoryUuid.*")) {
                    return new MockResponse.Builder().code(200).build();
                }
                return new MockResponse.Builder().code(404).build();
            }
        });
    }

    @Test
    void testCreateSpreadsheetConfig() throws Exception {
        String response = mockMvc.perform(post(BASE_URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content(spreadsheetConfigJson)
                .param("name", CONFIG_NAME)
                .param("description", "comment")
                .param("parentDirectoryUuid", PARENT_DIRECTORY_UUID.toString()))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        assertEquals(CONFIG_UUID, objectMapper.readValue(response, UUID.class));
    }

    @Test
    void testUpdateSpreadsheetConfig() throws Exception {
        mockMvc.perform(put(BASE_URL + "/{id}", CONFIG_UUID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(spreadsheetConfigJson)
                        .param("name", CONFIG_NAME)
                        .param("description", "description")
                        .header(HEADER_USER_ID, USER_ID))
                .andExpect(status().isNoContent());

        TestUtils.assertElementUpdatedSent(output, CONFIG_UUID, USER_ID);
    }

    @Test
    void testGetSpreadsheetConfig() throws Exception {
        mockMvc.perform(get(BASE_URL + "/{id}", CONFIG_UUID))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().json(spreadsheetConfigJson));
    }

    @Test
    void testDuplicateSpreadsheetConfig() throws Exception {
        String response = mockMvc.perform(post(BASE_URL + "/" + CONFIG_UUID + "/duplicate")
                        .param("parentDirectoryUuid", PARENT_DIRECTORY_UUID.toString()))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        assertEquals(DUPLICATED_CONFIG_UUID, objectMapper.readValue(response, UUID.class));
    }

    @Test
    void testCreateSpreadsheetConfigServiceError() throws Exception {
        mockWebServer.setDispatcher(new Dispatcher() {
            @NotNull
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                return new MockResponse.Builder().code(500).build();
            }
        });

        mockMvc.perform(post(BASE_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(spreadsheetConfigJson)
                        .param("name", CONFIG_NAME)
                        .param("parentDirectoryUuid", PARENT_DIRECTORY_UUID.toString()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void testUpdateSpreadsheetConfigServiceError() throws Exception {
        mockWebServer.setDispatcher(new Dispatcher() {
            @NotNull
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                return new MockResponse.Builder().code(500).build();
            }
        });

        mockMvc.perform(put(BASE_URL + "/{id}", CONFIG_UUID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(spreadsheetConfigJson)
                        .param("name", CONFIG_NAME))
                .andExpect(status().isBadRequest());
    }

    @Test
    void testDuplicateSpreadsheetConfigServiceError() throws Exception {
        mockWebServer.setDispatcher(new Dispatcher() {
            @NotNull
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                return new MockResponse.Builder().code(500).build();
            }
        });

        mockMvc.perform(post(BASE_URL + "/duplicate")
                        .param("duplicateFrom", CONFIG_UUID.toString())
                        .param("parentDirectoryUuid", PARENT_DIRECTORY_UUID.toString()))
                .andExpect(status().isMethodNotAllowed());
    }

    @Test
    void testGetSpreadsheetConfigMetadata() throws Exception {
        mockMvc.perform(get("/v1/explore/elements/metadata")
                        .param("ids", CONFIG_UUID.toString()))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$[0].specificMetadata.id").value(CONFIG_UUID.toString()))
                .andExpect(jsonPath("$[0].specificMetadata.sheetType").value("GENERATORS"));
    }
}
