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
import org.gridsuite.explore.server.dto.DirectoryElementStatus;
import org.gridsuite.explore.server.dto.ElementAttributes;
import org.gridsuite.explore.server.services.directory.DirectoryRestService;
import org.gridsuite.explore.server.services.monitor.MonitorRestService;
import org.gridsuite.explore.server.utils.TestUtils;
import org.gridsuite.explore.server.utils.WireMockUtils;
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
import java.util.Map;
import java.util.UUID;
import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.gridsuite.explore.server.ExploreConstants.HEADER_USER_ID;
import static org.gridsuite.explore.server.dto.DirectoryElementStatus.CREATED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * @author Caroline Jeandat {@literal <caroline.jeandat at rte-france.com>}
 */
@SpringBootTest
@ExtendWith(MockitoExtension.class)
@AutoConfigureMockMvc
@ContextConfiguration(classes = {ExploreApplication.class, TestChannelBinderConfiguration.class})
@Import(AllowAllAuthTestConfiguration.class)
class MonitorTest {

    @Autowired
    private MockMvc mockMvc;

    private WireMockServer wireMockServer;

    protected WireMockUtils wireMockUtils;

    @Autowired
    private ObjectMapper objectMapper;

    @Captor
    private ArgumentCaptor<ElementAttributes> elementAttributesCaptor;

    @Autowired
    private MonitorRestService monitorRestService;

    @MockitoBean
    private DirectoryRestService directoryRestService;

    @Autowired
    private OutputDestination output;

    private static final String URL_EXPLORE_MONITOR_PROCESS_CONFIGS = "/v1/explore/process-configs";
    private static final String URL_PROCESS_CONFIGS = "/v1/process-configs";

    private static final String QUERY_PARAM_NAME = "name";
    private static final String QUERY_PARAM_DESCRIPTION = "description";
    private static final String QUERY_PARAM_PARENT_DIRECTORY_ID = "parentDirectoryUuid";

    private static final UUID ID = UUID.randomUUID();
    private static final UUID NEW_ID = UUID.randomUUID();
    private static final String NAME = "name";
    private static final String DESCRIPTION = "description";
    private static final UUID DIRECTORY_ID = UUID.randomUUID();
    private static final String PROCESS_CONFIG = "processConfig";
    private static final String USER_ID = "userId";

    @BeforeEach
    void setUp() {
        wireMockServer = new WireMockServer(wireMockConfig().dynamicPort());
        wireMockUtils = new WireMockUtils(wireMockServer);
        wireMockServer.start();
        monitorRestService.setMonitorServerBaseUri(wireMockServer.baseUrl());
    }

    @AfterEach
    void teardown() {
        if (wireMockServer != null) {
            wireMockServer.stop();
        }
    }

    @Test
    void createProcessConfig() throws Exception {
        UUID stubId = wireMockServer.stubFor(WireMock.post(urlPathEqualTo(URL_PROCESS_CONFIGS))
            .willReturn(WireMock.ok()
                .withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .withBody(objectMapper.writeValueAsString(ID))))
            .getId();

        String result = mockMvc.perform(post(URL_EXPLORE_MONITOR_PROCESS_CONFIGS)
                .queryParam(QUERY_PARAM_NAME, NAME)
                .queryParam(QUERY_PARAM_DESCRIPTION, DESCRIPTION)
                .queryParam(QUERY_PARAM_PARENT_DIRECTORY_ID, DIRECTORY_ID.toString())
                .contentType(MediaType.APPLICATION_JSON_VALUE)
                .content(PROCESS_CONFIG))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        UUID createdProcessConfigId = objectMapper.readValue(result, UUID.class);

        assertEquals(ID, createdProcessConfigId);
        verify(directoryRestService, times(1)).createElementWithNewName(elementAttributesCaptor.capture(), eq(DIRECTORY_ID), eq(true));
        assertEquals(ID, elementAttributesCaptor.getValue().getElementUuid());
        wireMockUtils.verifyPostRequest(stubId, URL_PROCESS_CONFIGS, Map.of(), false);
    }

    @Test
    void createProcessConfigServerError() throws Exception {
        UUID stubId = wireMockServer.stubFor(WireMock.post(urlPathEqualTo(URL_PROCESS_CONFIGS))
                .willReturn(WireMock.serverError()))
            .getId();

        mockMvc.perform(post(URL_EXPLORE_MONITOR_PROCESS_CONFIGS)
                .queryParam(QUERY_PARAM_NAME, NAME)
                .queryParam(QUERY_PARAM_DESCRIPTION, DESCRIPTION)
                .queryParam(QUERY_PARAM_PARENT_DIRECTORY_ID, DIRECTORY_ID.toString())
                .contentType(MediaType.APPLICATION_JSON_VALUE)
                .content(PROCESS_CONFIG))
            .andExpect(status().isInternalServerError());

        verify(directoryRestService, times(0)).createElementWithNewName(any(ElementAttributes.class), any(UUID.class), any(boolean.class));
        wireMockUtils.verifyPostRequest(stubId, URL_PROCESS_CONFIGS, Map.of(), false);
    }

    @Test
    void getProcessConfig() throws Exception {
        String processConfig = "{\"name\":\"process config\"}";
        UUID stubId = wireMockServer.stubFor(WireMock.get(urlPathEqualTo(URL_PROCESS_CONFIGS + "/" + ID))
            .willReturn(WireMock.ok()
                .withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .withBody(processConfig)))
            .getId();

        mockMvc.perform(get(URL_EXPLORE_MONITOR_PROCESS_CONFIGS + "/" + ID))
            .andExpect(status().isOk())
            .andExpect(content().contentType(MediaType.APPLICATION_JSON))
            .andExpect(content().string(processConfig));

        wireMockUtils.verifyGetRequest(stubId, URL_PROCESS_CONFIGS + "/" + ID, Map.of(), false);
    }

    @Test
    void getProcessConfigServerError() throws Exception {
        UUID stubId = wireMockServer.stubFor(WireMock.get(urlPathEqualTo(URL_PROCESS_CONFIGS + "/" + ID))
            .willReturn(WireMock.serverError()))
            .getId();

        mockMvc.perform(get(URL_EXPLORE_MONITOR_PROCESS_CONFIGS + "/" + ID))
            .andExpect(status().isInternalServerError());

        wireMockUtils.verifyGetRequest(stubId, URL_PROCESS_CONFIGS + "/" + ID, Map.of(), false);
    }

    @Test
    void updateProcessConfig() throws Exception {
        UUID stubId = wireMockServer.stubFor(WireMock.put(urlPathEqualTo(URL_PROCESS_CONFIGS + "/" + ID))
            .willReturn(WireMock.ok()))
            .getId();

        output.clear();
        mockMvc.perform(put(URL_EXPLORE_MONITOR_PROCESS_CONFIGS + "/" + ID)
                .header(HEADER_USER_ID, USER_ID)
                .queryParam(QUERY_PARAM_NAME, NAME)
                .queryParam(QUERY_PARAM_DESCRIPTION, DESCRIPTION)
                .contentType(MediaType.APPLICATION_JSON_VALUE)
                .content(PROCESS_CONFIG))
            .andExpect(status().isOk());

        verify(directoryRestService, times(1)).updateElement(eq(ID), elementAttributesCaptor.capture());
        wireMockUtils.verifyPutRequest(stubId, URL_PROCESS_CONFIGS + "/" + ID, Map.of(), false);
        TestUtils.assertElementUpdatedSent(output, ID, USER_ID);
    }

    @Test
    void updateProcessConfigServerError() throws Exception {
        UUID stubId = wireMockServer.stubFor(WireMock.put(urlPathEqualTo(URL_PROCESS_CONFIGS + "/" + ID))
                .willReturn(WireMock.serverError()))
            .getId();

        mockMvc.perform(put(URL_EXPLORE_MONITOR_PROCESS_CONFIGS + "/" + ID)
                .queryParam(QUERY_PARAM_NAME, NAME)
                .queryParam(QUERY_PARAM_DESCRIPTION, DESCRIPTION)
                .contentType(MediaType.APPLICATION_JSON_VALUE)
                .content(PROCESS_CONFIG))
            .andExpect(status().isInternalServerError());

        verify(directoryRestService, times(0)).updateElement(any(UUID.class), any(ElementAttributes.class));
        wireMockUtils.verifyPutRequest(stubId, URL_PROCESS_CONFIGS + "/" + ID, Map.of(), false);
    }

    @Test
    void duplicateProcessConfig() throws Exception {
        UUID stubId = wireMockServer.stubFor(WireMock.post(urlPathEqualTo(URL_PROCESS_CONFIGS + "/" + ID + "/duplicate"))
                .willReturn(WireMock.ok()
                    .withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                    .withBody(objectMapper.writeValueAsString(NEW_ID))))
            .getId();

        String result = mockMvc.perform(post(URL_EXPLORE_MONITOR_PROCESS_CONFIGS + "/" + ID + "/duplicate")
                .queryParam(QUERY_PARAM_PARENT_DIRECTORY_ID, DIRECTORY_ID.toString()))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        UUID duplicatedProcessConfigId = objectMapper.readValue(result, UUID.class);

        assertEquals(NEW_ID, duplicatedProcessConfigId);
        verify(directoryRestService, times(1)).duplicateElement(ID, NEW_ID, DIRECTORY_ID, CREATED);
        wireMockUtils.verifyPostRequest(stubId, URL_PROCESS_CONFIGS + "/" + ID + "/duplicate", Map.of(), false);
    }

    @Test
    void duplicateProcessConfigServerError() throws Exception {
        UUID stubId = wireMockServer.stubFor(WireMock.post(urlPathEqualTo(URL_PROCESS_CONFIGS + "/" + ID + "/duplicate"))
                .willReturn(WireMock.serverError()))
            .getId();

        mockMvc.perform(post(URL_EXPLORE_MONITOR_PROCESS_CONFIGS + "/" + ID + "/duplicate")
                .queryParam(QUERY_PARAM_PARENT_DIRECTORY_ID, DIRECTORY_ID.toString()))
            .andExpect(status().isInternalServerError());

        verify(directoryRestService, times(0)).duplicateElement(any(UUID.class), any(UUID.class), any(UUID.class), any(DirectoryElementStatus.class));
        wireMockUtils.verifyPostRequest(stubId, URL_PROCESS_CONFIGS + "/" + ID + "/duplicate", Map.of(), false);
    }
}
