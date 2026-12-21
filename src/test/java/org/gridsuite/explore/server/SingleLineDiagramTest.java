package org.gridsuite.explore.server;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.WireMock;
import com.powsybl.ws.commons.security.AllowAllAuthTestConfiguration;
import org.gridsuite.explore.server.dto.ElementAttributes;
import org.gridsuite.explore.server.services.diagram.SingleLineDiagramRestService;
import org.gridsuite.explore.server.services.directory.DirectoryRestService;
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

import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.gridsuite.explore.server.ExploreConstants.HEADER_USER_ID;
import static org.gridsuite.explore.server.dto.DirectoryElementStatus.CREATED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ExtendWith(MockitoExtension.class)
@AutoConfigureMockMvc
@ContextConfiguration(classes = {ExploreApplication.class, TestChannelBinderConfiguration.class})
@Import(AllowAllAuthTestConfiguration.class)
class SingleLineDiagramTest {

    @Autowired
    protected MockMvc mockMvc;

    private WireMockServer wireMockServer;

    protected WireMockUtils wireMockUtils;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private SingleLineDiagramRestService singleLineDiagramRestService;

    @MockitoBean
    private DirectoryRestService directoryRestService;

    @Autowired
    private OutputDestination output;

    @Captor
    private ArgumentCaptor<ElementAttributes> elementAttributesCaptor;

    private static final String BASE_URL = "/v1/explore/diagram-config";
    private static final String USER_SINGLE_LINE_DIAGRAM_SERVER_BASE_URL = "/v1/network-area-diagram/config";
    private static final UUID NAD_CONFIG_UUID = UUID.randomUUID();
    private static final UUID DUPLICATE_NAD_CONFIG_UUID = UUID.randomUUID();
    private static final UUID PARENT_DIRECTORY_UUID = UUID.randomUUID();
    private static final String USER_ID = "userId";

    @BeforeEach
    void setUp() {
        wireMockServer = new WireMockServer(wireMockConfig().dynamicPort());
        wireMockUtils = new WireMockUtils(wireMockServer);
        wireMockServer.start();
        singleLineDiagramRestService.setSingleLineDiagramServerBaseUri(wireMockServer.baseUrl());
    }

    @AfterEach
    void teardown() {
        if (wireMockServer != null) {
            wireMockServer.stop();
        }
    }

    @Test
    void testCreateDiagramConfig() throws Exception {
        UUID stubId = wireMockServer.stubFor(WireMock.post(WireMock.urlPathEqualTo(USER_SINGLE_LINE_DIAGRAM_SERVER_BASE_URL))
                .willReturn(WireMock.ok()
                        .withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                        .withBody(mapper.writeValueAsString(NAD_CONFIG_UUID.toString()))))
                .getId();

        String result = mockMvc.perform(post(BASE_URL)
                    .param("name", "diagram config name")
                    .param("type", "DIAGRAM_CONFIG")
                    .param("description", "the config description")
                    .param("parentDirectoryUuid", PARENT_DIRECTORY_UUID.toString())
                    .contentType(MediaType.APPLICATION_JSON_VALUE)
                    .content("{\"depth\": 1}"))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
        UUID createdDiagramConfigId = mapper.readValue(result, UUID.class);

        assertEquals(NAD_CONFIG_UUID, createdDiagramConfigId);
        verify(directoryRestService, times(1)).createElement(elementAttributesCaptor.capture(), eq(PARENT_DIRECTORY_UUID));
        assertEquals(NAD_CONFIG_UUID, elementAttributesCaptor.getValue().getElementUuid());
        wireMockUtils.verifyPostRequest(stubId, USER_SINGLE_LINE_DIAGRAM_SERVER_BASE_URL, Map.of(), false);
    }

    @Test
    void testGetDiagramConfig() throws Exception {
        String diagramConfig = "{\"id\":\"" + NAD_CONFIG_UUID + "\",\"voltageLevelIds\":[\"vl1\"],\"scalingFactor\":1,\"positions\":[]}";
        UUID stubId = wireMockServer.stubFor(WireMock.get(WireMock.urlPathEqualTo(USER_SINGLE_LINE_DIAGRAM_SERVER_BASE_URL + "/" + NAD_CONFIG_UUID))
                .willReturn(WireMock.ok()
                        .withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                        .withBody(diagramConfig)))
                .getId();

        mockMvc.perform(get(BASE_URL + "/" + NAD_CONFIG_UUID))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().json(diagramConfig));

        wireMockUtils.verifyGetRequest(stubId, USER_SINGLE_LINE_DIAGRAM_SERVER_BASE_URL + "/" + NAD_CONFIG_UUID, Map.of(), false);
    }

    @Test
    void testUpdateDiagramConfig() throws Exception {
        UUID stubId = wireMockServer.stubFor(WireMock.put(WireMock.urlPathEqualTo(USER_SINGLE_LINE_DIAGRAM_SERVER_BASE_URL + "/" + NAD_CONFIG_UUID))
                .willReturn(WireMock.ok()
                        .withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                        .withBody(mapper.writeValueAsString(NAD_CONFIG_UUID.toString()))
                )).getId();

        output.clear();
        mockMvc.perform(put(BASE_URL + "/" + NAD_CONFIG_UUID)
                    .header(HEADER_USER_ID, USER_ID)
                    .param("name", "diagram config name")
                    .param("type", "DIAGRAM_CONFIG")
                    .param("description", "the config description")
                    .contentType(MediaType.APPLICATION_JSON_VALUE)
                    .content("{\"depth\": 1}"))
                    .andExpect(status().isNoContent())
                    .andReturn();

        verify(directoryRestService, times(1)).updateElement(eq(NAD_CONFIG_UUID), elementAttributesCaptor.capture());
        wireMockUtils.verifyPutRequest(stubId, USER_SINGLE_LINE_DIAGRAM_SERVER_BASE_URL + "/" + NAD_CONFIG_UUID, Map.of(), false);
        TestUtils.assertElementUpdatedSent(output, NAD_CONFIG_UUID, USER_ID);
    }

    @Test
    void testDuplicateDiagramConfig() throws Exception {
        UUID stubId = wireMockServer.stubFor(WireMock.post(WireMock.urlPathEqualTo(USER_SINGLE_LINE_DIAGRAM_SERVER_BASE_URL + "/" + NAD_CONFIG_UUID + "/duplicate"))
                .willReturn(WireMock.ok()
                        .withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                        .withBody(mapper.writeValueAsString(DUPLICATE_NAD_CONFIG_UUID.toString()))
                )).getId();

        String result = mockMvc.perform(post(BASE_URL + "/" + NAD_CONFIG_UUID + "/duplicate")
                    .param("parentDirectoryUuid", PARENT_DIRECTORY_UUID.toString()))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
        UUID duplicatedDiagramConfigId = mapper.readValue(result, UUID.class);

        assertEquals(DUPLICATE_NAD_CONFIG_UUID, duplicatedDiagramConfigId);
        verify(directoryRestService, times(1)).duplicateElement(NAD_CONFIG_UUID, DUPLICATE_NAD_CONFIG_UUID, PARENT_DIRECTORY_UUID, CREATED);
        wireMockUtils.verifyPostRequest(stubId, USER_SINGLE_LINE_DIAGRAM_SERVER_BASE_URL + "/" + NAD_CONFIG_UUID + "/duplicate", Map.of(), false);
    }
}
