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
import com.github.tomakehurst.wiremock.verification.LoggedRequest;
import com.powsybl.ws.commons.security.AllowAllAuthTestConfiguration;
import org.gridsuite.explore.server.dto.*;
import org.gridsuite.explore.server.services.UserAdminService;
import org.gridsuite.explore.server.services.cases.CaseRestService;
import org.gridsuite.explore.server.services.contingency.ContingencyListRestService;
import org.gridsuite.explore.server.services.directory.DirectoryRestService;
import org.gridsuite.explore.server.services.filter.FilterRestService;
import org.gridsuite.explore.server.services.modification.NetworkModificationRestService;
import org.gridsuite.explore.server.services.spreadsheet.SpreadsheetConfigCollectionRestService;
import org.gridsuite.explore.server.services.study.StudyRestService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * @author Ghazwa Rehili <ghazwa.rehili at rte-france.com>
 */
@AutoConfigureMockMvc
@Import(AllowAllAuthTestConfiguration.class)
@SpringBootTest
class StudyImportTest {

    private static final UUID PARENT_DIRECTORY_UUID = UUID.randomUUID();
    private static final UUID CASE_UUID = UUID.randomUUID();
    private static final UUID STUDY_UUID = UUID.randomUUID();
    private static final String USER_ID = "testUser";
    private static final String STUDY_NAME = "Test Study";
    private static final String DESCRIPTION = "Test Description";

    @Autowired
    private MockMvc mockMvc;

    private WireMockServer wireMockServer;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private StudyRestService studyRestService;

    @Autowired
    private CaseRestService caseRestService;

    @Autowired
    private DirectoryRestService directoryRestService;

    @Autowired
    private UserAdminService userAdminService;

    @Autowired
    private FilterRestService filterRestService;

    @Autowired
    private ContingencyListRestService contingencyListRestService;

    @Autowired
    private NetworkModificationRestService networkModificationRestService;

    @Autowired
    private SpreadsheetConfigCollectionRestService spreadsheetConfigCollectionRestService;

    @Autowired
    private ConfigurableEnvironment environment;

    @BeforeEach
    void setUp() throws JsonProcessingException {
        wireMockServer = new WireMockServer(wireMockConfig().dynamicPort());
        wireMockServer.start();
        studyRestService.setStudyServerBaseUri(wireMockServer.baseUrl());
        caseRestService.setBaseUri(wireMockServer.baseUrl());
        directoryRestService.setDirectoryServerBaseUri(wireMockServer.baseUrl());
        userAdminService.setUserAdminServerBaseUri(wireMockServer.baseUrl());
        filterRestService.setFilterServerBaseUri(wireMockServer.baseUrl());
        contingencyListRestService.setActionsServerBaseUri(wireMockServer.baseUrl());
        networkModificationRestService.setNetworkModificationServerBaseUri(wireMockServer.baseUrl());
        spreadsheetConfigCollectionRestService.setSpreadsheetConfigServerBaseUri(wireMockServer.baseUrl());
        redirectParametersServers(wireMockServer.baseUrl());

        // Stub case-server
        wireMockServer.stubFor(post(urlPathMatching("/v1/cases"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json").withBody(objectMapper.writeValueAsString(CASE_UUID))));
        wireMockServer.stubFor(get(urlPathMatching("/v1/users/.*/cases/count"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json").withBody("0")));
        // Stub study-server: import
        wireMockServer.stubFor(post(urlPathMatching("/v1/studies/import"))
                .willReturn(aResponse().withStatus(200)));
        // Stub study-server: set the study computation parameters
        wireMockServer.stubFor(post(urlPathMatching("/v1/studies/.*/.*/parameters"))
                .willReturn(aResponse().withStatus(200)));
        // Stub directory-server
        wireMockServer.stubFor(get(urlPathMatching("/v1/elements/authorized"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json").withBody("true")));
        wireMockServer.stubFor(post(urlPathMatching("/v1/directories/.*/elements"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withBody(objectMapper.writeValueAsString(new ElementAttributes(UUID.randomUUID(), STUDY_NAME, "DIRECTORY", USER_ID, 0L, null)))));
        wireMockServer.stubFor(get(urlPathMatching("/v1/cases-alert-threshold"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json").withBody("80")));
        // Stub user-admin-server quota state
        wireMockServer.stubFor(get(urlPathMatching("/v1/users/.*/quota/state"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withBody(objectMapper.writeValueAsString(Map.of(QuotaType.CASES, new QuotaState(0, 10))))));
    }

    private void redirectParametersServers(String baseUrl) {
        Map<String, Object> properties = new HashMap<>();
        List.of("voltage-init-server", "security-analysis-server", "loadflow-server", "sensitivity-analysis-server",
                "shortcircuit-server", "pcc-min-server", "state-estimation-server", "study-config-server")
            .forEach(name -> properties.put("gridsuite.services." + name + ".base-uri", baseUrl));
        environment.getPropertySources().addFirst(new MapPropertySource("test-services", properties));
    }

    @AfterEach
    void tearDown() {
        if (wireMockServer != null) {
            wireMockServer.stop();
        }
    }

    @Test
    void testImportStudyArchive() throws Exception {
        // Create a valid archive
        byte[] archiveContent = createValidStudyArchive();
        MockMultipartFile archiveFile = new MockMultipartFile(
                "archiveFile",
                "study-export.zip",
                "application/zip",
                archiveContent
        );

        // Import the study
        MvcResult result = mockMvc.perform(multipart("/v1/explore/studies/import")
                        .file(archiveFile)
                        .param("studyName", STUDY_NAME)
                        .param("description", DESCRIPTION)
                        .param("parentDirectoryUuid", PARENT_DIRECTORY_UUID.toString()))
                .andExpect(status().isOk())
                .andReturn();

        // Verify the import was initiated
        TreeExportInfos importedStudy = objectMapper.readValue(
            wireMockServer.findAll(postRequestedFor(urlPathEqualTo("/v1/studies/import"))).getFirst().getBodyAsString(),
            TreeExportInfos.class);

        UUID returnedStudyUuid = objectMapper.readValue(result.getResponse().getContentAsString(), UUID.class);
        assertNotEquals(STUDY_UUID, importedStudy.getStudyUuid());
        assertEquals(importedStudy.getStudyUuid(), returnedStudyUuid);
    }

    @Test
    void testImportStudySpreadsheetConfigCollection() throws Exception {
        wireMockServer.stubFor(post(urlPathMatching("/v1/studies/.*/spreadsheet-config-collection")).willReturn(aResponse().withStatus(200)));
        wireMockServer.stubFor(post(urlPathEqualTo("/v1/filters")).willReturn(aResponse().withStatus(200)));
        wireMockServer.stubFor(post(urlPathEqualTo("/v1/spreadsheet-config-collections"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json").withBody(objectMapper.writeValueAsString(UUID.randomUUID()))));
        UUID oldFilterUuid = UUID.randomUUID();
        String column = "{\"name\":\"ID\",\"id\":\"id\",\"columnFilterInfos\":{\"filterDataType\":\"text\",\"filterType\":\"contains\",\"filterValue\":\"L1\"}}";
        String globalFilters = "{\"uuid\":\"%s\",\"filterType\":\"genericFilter\",\"label\":\"lines\",\"deleted\":false},{\"filterType\":\"country\",\"label\":\"FR\",\"deleted\":false}";
        String spreadsheetConfigCollection = "{\"spreadsheetConfigs\":[{\"name\":\"Lines\",\"sheetType\":\"LINE\",\"columns\":[" + column + "],\"globalFilters\":[" + globalFilters + "],"
                + "\"nodeAliases\":[\"N1\"],\"sortConfig\":{\"colId\":\"id\",\"sort\":\"asc\"}}],\"nodeAliases\":[\"N1\"]}";

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            addJsonEntry(zos, createStudyExportInfos());
            addFileEntry(zos, "cases/" + CASE_UUID + "/testCase.xiidm", "<network></network>".getBytes());
            addFileEntry(zos, "spreadsheets/spreadsheetConfigCollection.json", String.format(spreadsheetConfigCollection, oldFilterUuid).getBytes());
            addFileEntry(zos, "spreadsheets/filters.json", objectMapper.writeValueAsBytes(List.of(expertFilter(oldFilterUuid, "lines", "LINE"))));
        }
        MockMultipartFile archiveFile = new MockMultipartFile("archiveFile", "study-export.zip", "application/zip", baos.toByteArray());

        mockMvc.perform(multipart("/v1/explore/studies/import")
                        .file(archiveFile)
                        .param("studyName", STUDY_NAME)
                        .param("description", DESCRIPTION)
                        .param("parentDirectoryUuid", PARENT_DIRECTORY_UUID.toString())
                        .header("userId", USER_ID))
                .andExpect(status().isOk());

        // the filter referenced by the global filter is imported with a new uuid
        List<LoggedRequest> filterRequests = wireMockServer.findAll(postRequestedFor(urlPathEqualTo("/v1/filters")));
        assertEquals(1, filterRequests.size());
        String newFilterUuid = filterRequests.getFirst().queryParameter("id").firstValue();
        assertNotEquals(oldFilterUuid.toString(), newFilterUuid);
        // the whole collection is set on the imported study, its global filter references the imported filter
        wireMockServer.verify(1, postRequestedFor(urlPathMatching("/v1/studies/.*/spreadsheet-config-collection"))
                .withHeader("userId", equalTo(USER_ID))
                .withRequestBody(equalToJson(String.format(spreadsheetConfigCollection, newFilterUuid))));
        // the collection is also created as a directory element, with the same content
        wireMockServer.verify(1, postRequestedFor(urlPathEqualTo("/v1/spreadsheet-config-collections"))
                .withRequestBody(equalToJson(String.format(spreadsheetConfigCollection, newFilterUuid))));
    }

    @Test
    void testImportStudyFiltersReferencedByFiltersAndContingencyLists() throws Exception {
        UUID oldReferencedFilterUuid = UUID.randomUUID();
        UUID oldExpertFilterUuid = UUID.randomUUID();
        UUID oldIdentifierContingencyListUuid = UUID.randomUUID();
        UUID oldFilterBasedContingencyListUuid = UUID.randomUUID();
        wireMockServer.stubFor(post(urlPathEqualTo("/v1/filters")).willReturn(aResponse().withStatus(200)));
        wireMockServer.stubFor(post(urlPathEqualTo("/v1/identifier-contingency-lists")).willReturn(aResponse().withStatus(200)));
        wireMockServer.stubFor(post(urlPathEqualTo("/v1/filters-contingency-lists")).willReturn(aResponse().withStatus(200)));

        String referencedFilter = "{\"id\":\"" + oldReferencedFilterUuid + "\",\"type\":\"EXPERT\",\"equipmentType\":\"VOLTAGE_LEVEL\"}";
        String expertFilter = "{\"id\":\"" + oldExpertFilterUuid + "\",\"type\":\"EXPERT\",\"equipmentType\":\"LINE\","
                + "\"rules\":{\"dataType\":\"FILTER_UUID\",\"values\":[\"" + oldReferencedFilterUuid + "\"]}}";
        String identifiersList = "{\"metadata\":{\"id\":\"" + oldIdentifierContingencyListUuid + "\",\"type\":\"IDENTIFIERS\"},"
                + "\"identifierContingencyList\":{\"name\":\"" + oldIdentifierContingencyListUuid + "\"},\"type\":\"IDENTIFIERS\"}";
        String filtersList = "{\"metadata\":{\"id\":\"" + oldFilterBasedContingencyListUuid + "\",\"type\":\"FILTERS\"},"
                + "\"filters\":[{\"id\":\"" + oldReferencedFilterUuid + "\"}],"
                + "\"selectedEquipmentTypesByFilter\":[{\"filterId\":\"" + oldReferencedFilterUuid + "\",\"equipmentTypes\":[\"LINE\"]}],\"type\":\"FILTERS\"}";
        // the expert filter is written before the filter it references: the import must not depend on the order
        byte[] archiveContent = createStudyArchiveWithDefinitions(
                List.of(new ExportedElementInfos(oldExpertFilterUuid, "expert", objectMapper.readTree(expertFilter)),
                        new ExportedElementInfos(oldReferencedFilterUuid, "referenced", objectMapper.readTree(referencedFilter))),
                List.of(new ExportedElementInfos(oldIdentifierContingencyListUuid, "identifiers", objectMapper.readTree(identifiersList)),
                        new ExportedElementInfos(oldFilterBasedContingencyListUuid, "filters", objectMapper.readTree(filtersList))));

        mockMvc.perform(multipart("/v1/explore/studies/import")
                        .file(new MockMultipartFile("archiveFile", "study-export.zip", "application/zip", archiveContent))
                        .param("studyName", STUDY_NAME)
                        .param("description", DESCRIPTION)
                        .param("parentDirectoryUuid", PARENT_DIRECTORY_UUID.toString())
                        .header("userId", USER_ID))
                .andExpect(status().isOk());

        List<LoggedRequest> filterRequests = wireMockServer.findAll(postRequestedFor(urlPathEqualTo("/v1/filters")));
        assertEquals(2, filterRequests.size());
        LoggedRequest newReferencedFilterRequest = findRequestContaining(filterRequests, "VOLTAGE_LEVEL");
        LoggedRequest newExpertFilterRequest = findRequestContaining(filterRequests, "FILTER_UUID");
        String newReferencedFilterUuid = newReferencedFilterRequest.queryParameter("id").firstValue();
        String newExpertFilterUuid = newExpertFilterRequest.queryParameter("id").firstValue();
        assertNotEquals(oldReferencedFilterUuid.toString(), newReferencedFilterUuid);
        assertNotEquals(oldExpertFilterUuid.toString(), newExpertFilterUuid);

        // each filter content now uses the new uuids, including the reference from the expert filter
        assertEquals(referencedFilter.replace(oldReferencedFilterUuid.toString(), newReferencedFilterUuid), newReferencedFilterRequest.getBodyAsString());
        assertEquals(expertFilter.replace(oldExpertFilterUuid.toString(), newExpertFilterUuid).replace(oldReferencedFilterUuid.toString(), newReferencedFilterUuid),
                newExpertFilterRequest.getBodyAsString());

        // the filter based contingency list references the recreated filter, in its filters and in its selected equipment types
        List<LoggedRequest> filterBasedRequests = wireMockServer.findAll(postRequestedFor(urlPathEqualTo("/v1/filters-contingency-lists")));
        assertEquals(1, filterBasedRequests.size());
        String newFilterBasedContingencyListUuid = filterBasedRequests.getFirst().queryParameter("id").firstValue();
        assertEquals(filtersList.replace(oldFilterBasedContingencyListUuid.toString(), newFilterBasedContingencyListUuid).replace(oldReferencedFilterUuid.toString(), newReferencedFilterUuid),
                filterBasedRequests.getFirst().getBodyAsString());

        List<LoggedRequest> identifierRequests = wireMockServer.findAll(postRequestedFor(urlPathEqualTo("/v1/identifier-contingency-lists")));
        assertEquals(1, identifierRequests.size());
        String newIdentifierContingencyListUuid = identifierRequests.getFirst().queryParameter("id").firstValue();
        assertEquals(identifiersList.replace(oldIdentifierContingencyListUuid.toString(), newIdentifierContingencyListUuid), identifierRequests.getFirst().getBodyAsString());
    }

    @Test
    void testImportStudyComputationParameters() throws Exception {
        UUID oldFilterUuid = UUID.randomUUID();
        UUID oldContingencyListUuid = UUID.randomUUID();
        wireMockServer.stubFor(post(urlPathEqualTo("/v1/filters")).willReturn(aResponse().withStatus(200)));
        wireMockServer.stubFor(post(urlPathEqualTo("/v1/identifier-contingency-lists")).willReturn(aResponse().withStatus(200)));
        String filter = "{\"id\":\"" + oldFilterUuid + "\",\"type\":\"EXPERT\",\"equipmentType\":\"GENERATOR\"}";
        String contingencyList = "{\"id\":\"" + oldContingencyListUuid + "\",\"type\":\"IDENTIFIERS\"}";
        String loadFlowParameters = "{\"provider\":\"OpenLoadFlow\"}";
        String securityAnalysisParameters = "{\"contingencyListsInfos\":[{\"contingencyLists\":[\"" + oldContingencyListUuid + "\"],\"activated\":true}]}";
        String voltageInitParameters = "{\"variableQGenerators\":[{\"filterId\":\"" + oldFilterUuid + "\",\"filterName\":\"generators\"}]}";
        byte[] archiveContent = createStudyArchiveWithDefinitions(
                List.of(new ExportedElementInfos(oldFilterUuid, "generators", objectMapper.readTree(filter))),
                List.of(new ExportedElementInfos(oldContingencyListUuid, "identifiers", objectMapper.readTree(contingencyList))),
                Map.of("LOAD_FLOW", loadFlowParameters, "SECURITY_ANALYSIS", securityAnalysisParameters, "VOLTAGE_INITIALIZATION", voltageInitParameters));

        mockMvc.perform(multipart("/v1/explore/studies/import")
                        .file(new MockMultipartFile("archiveFile", "study-export.zip", "application/zip", archiveContent))
                        .param("studyName", STUDY_NAME)
                        .param("description", DESCRIPTION)
                        .param("parentDirectoryUuid", PARENT_DIRECTORY_UUID.toString())
                        .header("userId", USER_ID))
                .andExpect(status().isOk());

        String newFilterUuid = wireMockServer.findAll(postRequestedFor(urlPathEqualTo("/v1/filters"))).getFirst().queryParameter("id").firstValue();
        String newContingencyListUuid = wireMockServer.findAll(postRequestedFor(urlPathEqualTo("/v1/identifier-contingency-lists"))).getFirst().queryParameter("id").firstValue();

        // only the exported computation parameters are set, with the uuids of the imported filters and contingency lists
        wireMockServer.verify(3, postRequestedFor(urlPathMatching("/v1/studies/.*/.*/parameters")).withHeader("userId", equalTo(USER_ID)));
        wireMockServer.verify(0, postRequestedFor(urlPathMatching("/v1/studies/.*/(sensitivity-analysis|pcc-min|short-circuit-analysis)/parameters")));
        wireMockServer.verify(postRequestedFor(urlPathMatching("/v1/studies/.*/loadflow/parameters"))
                .withRequestBody(equalToJson(loadFlowParameters)));
        wireMockServer.verify(postRequestedFor(urlPathMatching("/v1/studies/.*/security-analysis/parameters"))
                .withRequestBody(equalToJson(securityAnalysisParameters.replace(oldContingencyListUuid.toString(), newContingencyListUuid))));
        // the voltage init parameters are wrapped in the study voltage init parameters
        wireMockServer.verify(postRequestedFor(urlPathMatching("/v1/studies/.*/voltage-init/parameters"))
                .withRequestBody(equalToJson("{\"computationParameters\":" + voltageInitParameters.replace(oldFilterUuid.toString(), newFilterUuid)
                        + ",\"applyModifications\":true}")));
    }

    @Test
    void testImportStudyShortCircuitAndSensitivityNodesParameters() throws Exception {
        UUID oldClusterFilterUuid = UUID.randomUUID();
        UUID oldNodeClusterFilterUuid = UUID.randomUUID();
        UUID oldVoltageLevelsFilterUuid = UUID.randomUUID();
        UUID oldContingencyListUuid = UUID.randomUUID();
        wireMockServer.stubFor(post(urlPathEqualTo("/v1/filters")).willReturn(aResponse().withStatus(200)));
        wireMockServer.stubFor(post(urlPathEqualTo("/v1/identifier-contingency-lists")).willReturn(aResponse().withStatus(200)));
        // the short-circuit specific parameters values are json strings
        String shortCircuitParameters = objectMapper.writeValueAsString(Map.of("provider", "Courcirc", "specificParametersPerProvider", Map.of("Courcirc", Map.of(
                "powerElectronicsClusters", "[{\"filters\":[{\"filterId\":\"" + oldClusterFilterUuid + "\",\"filterName\":\"cluster\"}],\"active\":true}]",
                "nodeClusterFilterIds", "[{\"filterId\":\"" + oldNodeClusterFilterUuid + "\",\"filterName\":\"node\"}]"))));
        String sensitivityParameters = "{\"sensitivityNodes\":[{\"monitoredVoltageLevels\":[\"" + oldVoltageLevelsFilterUuid + "\"],"
                + "\"equipmentsInVoltageRegulation\":[],\"contingencies\":[\"" + oldContingencyListUuid + "\"],\"activated\":true}]}";
        byte[] archiveContent = createStudyArchiveWithDefinitions(
                List.of(expertFilter(oldClusterFilterUuid, "cluster", "GENERATOR"),
                        expertFilter(oldNodeClusterFilterUuid, "node", "BUS"),
                        expertFilter(oldVoltageLevelsFilterUuid, "vl", "VOLTAGE_LEVEL")),
                List.of(new ExportedElementInfos(oldContingencyListUuid, "identifiers", objectMapper.readTree("{\"id\":\"" + oldContingencyListUuid + "\",\"type\":\"IDENTIFIERS\"}"))),
                Map.of("SHORT_CIRCUIT", shortCircuitParameters, "SENSITIVITY_ANALYSIS", sensitivityParameters));

        mockMvc.perform(multipart("/v1/explore/studies/import")
                        .file(new MockMultipartFile("archiveFile", "study-export.zip", "application/zip", archiveContent))
                        .param("studyName", STUDY_NAME)
                        .param("description", DESCRIPTION)
                        .param("parentDirectoryUuid", PARENT_DIRECTORY_UUID.toString())
                        .header("userId", USER_ID))
                .andExpect(status().isOk());

        List<LoggedRequest> filterRequests = wireMockServer.findAll(postRequestedFor(urlPathEqualTo("/v1/filters")));
        String newClusterFilterUuid = findRequestContaining(filterRequests, "GENERATOR").queryParameter("id").firstValue();
        String newNodeClusterFilterUuid = findRequestContaining(filterRequests, "BUS").queryParameter("id").firstValue();
        String newVoltageLevelsFilterUuid = findRequestContaining(filterRequests, "VOLTAGE_LEVEL").queryParameter("id").firstValue();
        String newContingencyListUuid = wireMockServer.findAll(postRequestedFor(urlPathEqualTo("/v1/identifier-contingency-lists")))
                .getFirst().queryParameter("id").firstValue();

        wireMockServer.verify(postRequestedFor(urlPathMatching("/v1/studies/.*/short-circuit-analysis/parameters"))
                .withRequestBody(equalToJson(shortCircuitParameters.replace(oldClusterFilterUuid.toString(), newClusterFilterUuid)
                        .replace(oldNodeClusterFilterUuid.toString(), newNodeClusterFilterUuid))));
        wireMockServer.verify(postRequestedFor(urlPathMatching("/v1/studies/.*/sensitivity-analysis/parameters"))
                .withRequestBody(equalToJson(sensitivityParameters.replace(oldVoltageLevelsFilterUuid.toString(), newVoltageLevelsFilterUuid)
                        .replace(oldContingencyListUuid.toString(), newContingencyListUuid))));
    }

    private ExportedElementInfos expertFilter(UUID uuid, String name, String equipmentType) throws JsonProcessingException {
        return new ExportedElementInfos(uuid, name,
                objectMapper.readTree("{\"id\":\"" + uuid + "\",\"type\":\"EXPERT\",\"equipmentType\":\"" + equipmentType + "\"}"));
    }

    private static LoggedRequest findRequestContaining(List<LoggedRequest> requests, String marker) {
        return requests.stream()
                .filter(request -> request.getBodyAsString().contains(marker))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No request containing " + marker));
    }

    @Test
    void testImportStudyArchiveMissingTreeJson() throws Exception {
        // Create an archive without tree.json
        byte[] archiveContent = createArchiveWithoutTreeJson();
        MockMultipartFile archiveFile = new MockMultipartFile(
                "archiveFile",
                "invalid-study.zip",
                "application/zip",
                archiveContent
        );

        // Attempt to import - should fail
        mockMvc.perform(multipart("/v1/explore/studies/import")
                        .file(archiveFile)
                        .param("studyName", STUDY_NAME)
                        .param("description", DESCRIPTION)
                        .param("parentDirectoryUuid", PARENT_DIRECTORY_UUID.toString()))
                .andExpect(status().is4xxClientError());
    }

    @Test
    void testImportStudyArchiveInvalidZipFile() throws Exception {
        // Create an invalid zip file
        byte[] invalidContent = "This is not a valid zip file".getBytes();
        MockMultipartFile archiveFile = new MockMultipartFile(
                "archiveFile",
                "invalid.zip",
                "application/zip",
                invalidContent
        );

        // Attempt to import - should fail
        mockMvc.perform(multipart("/v1/explore/studies/import")
                        .file(archiveFile)
                        .param("studyName", STUDY_NAME)
                        .param("description", DESCRIPTION)
                        .param("parentDirectoryUuid", PARENT_DIRECTORY_UUID.toString()))
                .andExpect(status().is4xxClientError());
    }

    @Test
    void testImportStudyArchiveMultipleRootNetworks() throws Exception {
        // Create an archive with multiple root networks
        byte[] archiveContent = createArchiveWithMultipleRootNetworks();
        MockMultipartFile archiveFile = new MockMultipartFile(
                "archiveFile",
                "multi-root-study.zip",
                "application/zip",
                archiveContent
        );

        // Import the study
        mockMvc.perform(multipart("/v1/explore/studies/import")
                        .file(archiveFile)
                        .param("studyName", STUDY_NAME)
                        .param("description", DESCRIPTION)
                        .param("parentDirectoryUuid", PARENT_DIRECTORY_UUID.toString()))
                .andExpect(status().isOk());
    }

    @Test
    void testImportStudyArchiveEmptyRootNetworks() throws Exception {
        // Create an archive with no root networks
        byte[] archiveContent = createArchiveWithEmptyRootNetworks();
        MockMultipartFile archiveFile = new MockMultipartFile(
                "archiveFile",
                "empty-roots.zip",
                "application/zip",
                archiveContent
        );

        // Attempt to import - should fail
        mockMvc.perform(multipart("/v1/explore/studies/import")
                        .file(archiveFile)
                        .param("studyName", STUDY_NAME)
                        .param("description", DESCRIPTION)
                        .param("parentDirectoryUuid", PARENT_DIRECTORY_UUID.toString()))
                .andExpect(status().is4xxClientError());
    }

    @Test
    void testImportStudyFailure() throws Exception {
        byte[] archiveContent = createArchiveWithOneMissingCaseFileAmongTwoRoots();
        MockMultipartFile archiveFile = new MockMultipartFile(
                "archiveFile",
                "partial-study.zip",
                "application/zip",
                archiveContent
        );

        wireMockServer.stubFor(post(urlPathEqualTo("/v1/directories/" + PARENT_DIRECTORY_UUID + "/elements"))
                .atPriority(1)
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withBody(objectMapper.writeValueAsString(new ElementAttributes(CASE_UUID, "case-valid.xiidm", "CASE", USER_ID, 0L, DESCRIPTION)))));
        wireMockServer.stubFor(get(urlPathEqualTo("/v1/elements/" + PARENT_DIRECTORY_UUID))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withBody(objectMapper.writeValueAsString(new ElementAttributes(PARENT_DIRECTORY_UUID, "Parent directory", "DIRECTORY", USER_ID, 0L, null)))));
        wireMockServer.stubFor(get(urlPathEqualTo("/v1/directories/" + PARENT_DIRECTORY_UUID + "/elements"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withBody(objectMapper.writeValueAsString(List.of(new ElementAttributes(CASE_UUID, "case-valid.xiidm", "CASE", USER_ID, 0L, DESCRIPTION))))));
        wireMockServer.stubFor(get(urlPathEqualTo("/v1/elements/" + CASE_UUID))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withBody(objectMapper.writeValueAsString(new ElementAttributes(CASE_UUID, "case-valid.xiidm", "CASE", USER_ID, 0L, DESCRIPTION)))));
        wireMockServer.stubFor(delete(urlPathEqualTo("/v1/cases/" + CASE_UUID))
                .willReturn(aResponse().withStatus(200)));

        mockMvc.perform(multipart("/v1/explore/studies/import")
                        .file(archiveFile)
                        .param("studyName", STUDY_NAME)
                        .param("description", DESCRIPTION)
                        .param("parentDirectoryUuid", PARENT_DIRECTORY_UUID.toString()))
                .andExpect(status().is5xxServerError());

        wireMockServer.verify(getRequestedFor(urlPathEqualTo("/v1/elements/" + PARENT_DIRECTORY_UUID)));
        wireMockServer.verify(getRequestedFor(urlPathEqualTo("/v1/directories/" + PARENT_DIRECTORY_UUID + "/elements")));
        wireMockServer.verify(deleteRequestedFor(urlPathEqualTo("/v1/cases/" + CASE_UUID)));
    }

    @Test
    void testImportStudyNetworkModifications() throws Exception {
        UUID oldGroupUuid = UUID.randomUUID();
        UUID oldSharedFilterUuid = UUID.randomUUID();
        UUID oldModificationFilterUuid = UUID.randomUUID();
        UUID oldLoadFlowParametersUuid = UUID.randomUUID();
        UUID newLoadFlowParametersUuid = UUID.randomUUID();
        UUID newCompositeInGroupUuid = UUID.randomUUID();
        wireMockServer.stubFor(post(urlPathEqualTo("/v1/filters")).willReturn(aResponse().withStatus(200)));
        wireMockServer.stubFor(post(urlPathEqualTo("/v1/parameters"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json").withBody(objectMapper.writeValueAsString(newLoadFlowParametersUuid))));
        wireMockServer.stubFor(post(urlPathEqualTo("/v1/network-modifications"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withBody("{\"modificationUuids\":[\"" + newCompositeInGroupUuid + "\"],\"modificationResults\":[]}")));

        String sharedFilter = "{\"id\":\"" + oldSharedFilterUuid + "\",\"type\":\"EXPERT\",\"equipmentType\":\"GENERATOR\"}";
        String modificationFilter = "{\"id\":\"" + oldModificationFilterUuid + "\",\"type\":\"EXPERT\",\"equipmentType\":\"LINE\"}";
        String loadFlowParameters = "{\"provider\":\"OpenLoadFlow\"}";
        String byFilterDeletion = "{\"type\":\"BY_FILTER_DELETION\",\"filters\":[{\"id\":\"" + oldSharedFilterUuid + "\"},{\"id\":\"" + oldModificationFilterUuid + "\"}]}";
        String balancesAdjustment = "{\"type\":\"BALANCES_ADJUSTMENT_MODIFICATION\",\"loadFlowParametersId\":\"" + oldLoadFlowParametersUuid + "\"}";
        String composite = "{\"type\":\"COMPOSITE_MODIFICATION\",\"name\":\"my composite\","
                + "\"modificationsInfos\":[{\"type\":\"BY_FILTER_DELETION\",\"filters\":[{\"id\":\"" + oldModificationFilterUuid + "\"}]}]}";

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            TreeExportInfos exportInfos = createStudyExportInfos();
            exportInfos.setNodeTree(new NodeTreeExportInfos("Root", "ROOT", null, null,
                    List.of(new NodeTreeExportInfos("Node 1", "NETWORK_MODIFICATION", oldGroupUuid, "CONSTRUCTION", List.of()))));
            addJsonEntry(zos, exportInfos);
            addFileEntry(zos, "cases/" + CASE_UUID + "/testCase.xiidm", "<network></network>".getBytes());
            addFileEntry(zos, "computationParameters/filters.json",
                    objectMapper.writeValueAsBytes(List.of(new ExportedElementInfos(oldSharedFilterUuid, "shared", objectMapper.readTree(sharedFilter)))));
            addFileEntry(zos, "networkModifications/filters.json", objectMapper.writeValueAsBytes(List.of(
                    new ExportedElementInfos(oldSharedFilterUuid, "shared", objectMapper.readTree(sharedFilter)),
                    new ExportedElementInfos(oldModificationFilterUuid, "lines", objectMapper.readTree(modificationFilter)))));
            addFileEntry(zos, "networkModifications/contingencyList.json", "[]".getBytes());
            addFileEntry(zos, "networkModifications/loadFlowParameters.json", objectMapper.writeValueAsBytes(List.of(
                    new ExportedElementInfos(oldLoadFlowParametersUuid, "lf", objectMapper.readTree(loadFlowParameters)))));
            addFileEntry(zos, "networkModifications/" + oldGroupUuid + ".json", ("[" + byFilterDeletion + "," + balancesAdjustment + "," + composite + "]").getBytes());
        }

        mockMvc.perform(multipart("/v1/explore/studies/import")
                        .file(new MockMultipartFile("archiveFile", "study-export.zip", "application/zip", baos.toByteArray()))
                        .param("studyName", STUDY_NAME)
                        .param("description", DESCRIPTION)
                        .param("parentDirectoryUuid", PARENT_DIRECTORY_UUID.toString())
                        .header("userId", USER_ID))
                .andExpect(status().isOk());

        TreeExportInfos importedTree = objectMapper.readValue(
                wireMockServer.findAll(postRequestedFor(urlPathEqualTo("/v1/studies/import"))).getFirst().getBodyAsString(), TreeExportInfos.class);
        UUID newGroupUuid = importedTree.getNodeTree().children().getFirst().modificationGroupUuid();
        assertNotNull(newGroupUuid);
        assertNotEquals(oldGroupUuid, newGroupUuid);

        List<LoggedRequest> filterRequests = wireMockServer.findAll(postRequestedFor(urlPathEqualTo("/v1/filters")));
        // the shared filter is exported with the computation parameters and with the network modifications, but imported only once
        assertEquals(2, filterRequests.size());
        String newSharedFilterUuid = findRequestContaining(filterRequests, "GENERATOR").queryParameter("id").firstValue();
        String newModificationFilterUuid = findRequestContaining(filterRequests, "LINE").queryParameter("id").firstValue();
        wireMockServer.verify(1, postRequestedFor(urlPathEqualTo("/v1/parameters")).withRequestBody(equalToJson(loadFlowParameters)));

        List<LoggedRequest> modificationRequests = wireMockServer.findAll(postRequestedFor(urlPathEqualTo("/v1/network-modifications")));
        assertEquals(3, modificationRequests.size());
        modificationRequests.forEach(request -> assertEquals(newGroupUuid.toString(), request.queryParameter("groupUuid").firstValue()));
        assertEquals(objectMapper.readTree("{\"first\":" + byFilterDeletion.replace(oldSharedFilterUuid.toString(), newSharedFilterUuid)
                        .replace(oldModificationFilterUuid.toString(), newModificationFilterUuid) + ",\"second\":[]}"),
                objectMapper.readTree(modificationRequests.get(0).getBodyAsString()));
        assertEquals(objectMapper.readTree("{\"first\":" + balancesAdjustment.replace(oldLoadFlowParametersUuid.toString(), newLoadFlowParametersUuid.toString()) + ",\"second\":[]}"),
                objectMapper.readTree(modificationRequests.get(1).getBodyAsString()));
        assertEquals(objectMapper.readTree("{\"first\":" + composite.replace(oldModificationFilterUuid.toString(), newModificationFilterUuid) + ",\"second\":[]}"),
                objectMapper.readTree(modificationRequests.get(2).getBodyAsString()));

        wireMockServer.verify(0, postRequestedFor(urlPathEqualTo("/v1/network-composite-modifications")));
        wireMockServer.verify(0, postRequestedFor(urlPathEqualTo("/v1/directories/" + PARENT_DIRECTORY_UUID + "/elements"))
                .withRequestBody(matchingJsonPath("$.type", equalTo("MODIFICATION"))));
        // no shared modification is referenced
        wireMockServer.verify(0, getRequestedFor(urlPathEqualTo("/v1/network-modifications/metadata")));
        wireMockServer.verify(0, postRequestedFor(urlPathEqualTo("/v1/groups/sharing-links")));
    }

    @Test
    void testImportStudyExistingSharedModification() throws Exception {
        UUID oldGroupUuid = UUID.randomUUID();
        UUID sharedModificationUuid = UUID.randomUUID();
        wireMockServer.stubFor(get(urlPathEqualTo("/v1/network-modifications/metadata"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withBody("[{\"id\":\"" + sharedModificationUuid + "\",\"name\":\"shared\"}]")));
        wireMockServer.stubFor(post(urlPathEqualTo("/v1/containers/root-network-tags/authorized")).willReturn(aResponse().withStatus(200)));
        wireMockServer.stubFor(post(urlPathEqualTo("/v1/network-modifications"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withBody("{\"modificationUuids\":[\"" + UUID.randomUUID() + "\"],\"modificationResults\":[]}")));
        wireMockServer.stubFor(post(urlPathEqualTo("/v1/groups/sharing-links")).willReturn(aResponse().withStatus(200)));
        wireMockServer.stubFor(post(urlPathEqualTo("/v1/network-modifications/root-network-tag")).willReturn(aResponse().withStatus(200)));

        String reference = sharedModificationReference(sharedModificationUuid, "{\"type\":\"COMPOSITE_MODIFICATION\",\"name\":\"shared\",\"modificationsInfos\":[]}");
        // the shared modification is referenced at the root of the group and inside a composite
        String composite = "{\"type\":\"COMPOSITE_MODIFICATION\",\"name\":\"my composite\",\"modificationsInfos\":[" + reference + "]}";
        mockMvc.perform(multipart("/v1/explore/studies/import")
                        .file(new MockMultipartFile("archiveFile", "study-export.zip", "application/zip",
                                createStudyArchiveWithModifications(oldGroupUuid, "[" + reference + "," + composite + "]", List.of())))
                        .param("studyName", STUDY_NAME)
                        .param("description", DESCRIPTION)
                        .param("parentDirectoryUuid", PARENT_DIRECTORY_UUID.toString())
                        .header("userId", USER_ID))
                .andExpect(status().isOk());

        UUID newGroupUuid = getImportedGroupUuid();
        wireMockServer.verify(1, getRequestedFor(urlPathEqualTo("/v1/network-modifications/metadata"))
                .withQueryParam("ids", equalTo(sharedModificationUuid.toString())));
        wireMockServer.verify(1, postRequestedFor(urlPathEqualTo("/v1/containers/root-network-tags/authorized"))
                .withRequestBody(equalToJson("{\"sharedUuids\":[\"" + sharedModificationUuid + "\"],\"tags\":[\"1\"]}")));
        // the references are created as they are, still pointing to the existing shared modification
        List<LoggedRequest> modificationRequests = wireMockServer.findAll(postRequestedFor(urlPathEqualTo("/v1/network-modifications")));
        assertEquals(2, modificationRequests.size());
        modificationRequests.forEach(request -> assertEquals(newGroupUuid.toString(), request.queryParameter("groupUuid").firstValue()));
        assertEquals(objectMapper.readTree("{\"first\":" + reference + ",\"second\":[]}"), objectMapper.readTree(modificationRequests.get(0).getBodyAsString()));
        assertEquals(objectMapper.readTree("{\"first\":" + composite + ",\"second\":[]}"), objectMapper.readTree(modificationRequests.get(1).getBodyAsString()));
        // the root network tags of the study are added to the shared modification when missing
        wireMockServer.verify(1, postRequestedFor(urlPathEqualTo("/v1/network-modifications/root-network-tag"))
                .withQueryParam("groupUuids", equalTo(newGroupUuid.toString()))
                .withQueryParam("newTag", equalTo("1")));
        wireMockServer.verify(1, postRequestedFor(urlPathEqualTo("/v1/groups/sharing-links"))
                .withHeader("userId", equalTo(USER_ID))
                .withRequestBody(equalToJson("[\"" + newGroupUuid + "\"]")));
    }

    @Test
    void testImportStudyMissingSharedModification() throws Exception {
        UUID oldGroupUuid = UUID.randomUUID();
        UUID sharedModificationUuid = UUID.randomUUID();
        UUID oldFilterUuid = UUID.randomUUID();
        wireMockServer.stubFor(get(urlPathEqualTo("/v1/network-modifications/metadata"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json").withBody("[]")));
        wireMockServer.stubFor(post(urlPathEqualTo("/v1/filters")).willReturn(aResponse().withStatus(200)));
        wireMockServer.stubFor(post(urlPathEqualTo("/v1/network-modifications")).willReturn(aResponse().withStatus(200)));

        String sharedContent = "{\"type\":\"COMPOSITE_MODIFICATION\",\"uuid\":\"" + sharedModificationUuid + "\",\"name\":\"shared\","
                + "\"modificationsInfos\":[{\"type\":\"BY_FILTER_DELETION\",\"filters\":[{\"id\":\"" + oldFilterUuid + "\"}]}]}";
        String reference = sharedModificationReference(sharedModificationUuid, sharedContent);
        // the shared modification is referenced at the root of the group and inside a composite
        String composite = "{\"type\":\"COMPOSITE_MODIFICATION\",\"name\":\"my composite\",\"modificationsInfos\":[" + reference + "]}";
        String filter = "{\"id\":\"" + oldFilterUuid + "\",\"type\":\"EXPERT\",\"equipmentType\":\"LINE\"}";
        mockMvc.perform(multipart("/v1/explore/studies/import")
                        .file(new MockMultipartFile("archiveFile", "study-export.zip", "application/zip",
                                createStudyArchiveWithModifications(oldGroupUuid, "[" + reference + "," + composite + "]",
                                        List.of(new ExportedElementInfos(oldFilterUuid, "lines", objectMapper.readTree(filter))))))
                        .param("studyName", STUDY_NAME)
                        .param("description", DESCRIPTION)
                        .param("parentDirectoryUuid", PARENT_DIRECTORY_UUID.toString())
                        .header("userId", USER_ID))
                .andExpect(status().isOk());

        UUID newGroupUuid = getImportedGroupUuid();
        String newFilterUuid = wireMockServer.findAll(postRequestedFor(urlPathEqualTo("/v1/filters"))).getFirst().queryParameter("id").firstValue();
        // no existing shared modification to check the tags of
        wireMockServer.verify(0, postRequestedFor(urlPathEqualTo("/v1/containers/root-network-tags/authorized")));

        // the references are unshared so it simply equals to the original shared content, we remove the reference
        // in which the filter uuid is remapped like in any other modification
        String expectedSharedContent = sharedContent.replace(oldFilterUuid.toString(), newFilterUuid);
        List<LoggedRequest> modificationRequests = wireMockServer.findAll(postRequestedFor(urlPathEqualTo("/v1/network-modifications")));
        assertEquals(2, modificationRequests.size());
        modificationRequests.forEach(request -> assertEquals(newGroupUuid.toString(), request.queryParameter("groupUuid").firstValue()));
        assertEquals(objectMapper.readTree("{\"first\":" + expectedSharedContent + ",\"second\":[]}"), objectMapper.readTree(modificationRequests.get(0).getBodyAsString()));
        assertEquals(objectMapper.readTree("{\"first\":" + composite.replace(reference, expectedSharedContent) + ",\"second\":[]}"),
                objectMapper.readTree(modificationRequests.get(1).getBodyAsString()));

        // nothing is shared anymore
        wireMockServer.verify(0, postRequestedFor(urlPathEqualTo("/v1/directories/" + PARENT_DIRECTORY_UUID + "/elements"))
                .withRequestBody(matchingJsonPath("$.type", equalTo("MODIFICATION"))));
        wireMockServer.verify(0, postRequestedFor(urlPathEqualTo("/v1/groups/sharing-links")));
        wireMockServer.verify(0, postRequestedFor(urlPathEqualTo("/v1/network-modifications/root-network-tag")));
    }

    @Test
    void testImportStudySharedModificationNotAssociatedWithTags() throws Exception {
        UUID sharedModificationUuid = UUID.randomUUID();
        wireMockServer.stubFor(get(urlPathEqualTo("/v1/network-modifications/metadata"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withBody("[{\"id\":\"" + sharedModificationUuid + "\",\"name\":\"shared\"}]")));
        wireMockServer.stubFor(post(urlPathEqualTo("/v1/containers/root-network-tags/authorized")).willReturn(aResponse().withStatus(403)));
        // rollback: nothing has been created in the parent directory
        wireMockServer.stubFor(get(urlPathEqualTo("/v1/elements/" + PARENT_DIRECTORY_UUID))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withBody(objectMapper.writeValueAsString(new ElementAttributes(PARENT_DIRECTORY_UUID, "Parent directory", "DIRECTORY", USER_ID, 0L, null)))));
        wireMockServer.stubFor(get(urlPathEqualTo("/v1/directories/" + PARENT_DIRECTORY_UUID + "/elements"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json").withBody("[]")));

        String reference = sharedModificationReference(sharedModificationUuid, "{\"type\":\"COMPOSITE_MODIFICATION\",\"name\":\"shared\",\"modificationsInfos\":[]}");
        mockMvc.perform(multipart("/v1/explore/studies/import")
                        .file(new MockMultipartFile("archiveFile", "study-export.zip", "application/zip",
                                createStudyArchiveWithModifications(UUID.randomUUID(), "[" + reference + "]", List.of())))
                        .param("studyName", STUDY_NAME)
                        .param("description", DESCRIPTION)
                        .param("parentDirectoryUuid", PARENT_DIRECTORY_UUID.toString())
                        .header("userId", USER_ID))
                .andExpect(status().is5xxServerError());

        // the tags are checked before creating anything
        wireMockServer.verify(0, postRequestedFor(urlPathEqualTo("/v1/cases")));
        wireMockServer.verify(0, postRequestedFor(urlPathEqualTo("/v1/studies/import")));
        wireMockServer.verify(0, postRequestedFor(urlPathEqualTo("/v1/network-modifications")));
    }

    private static String sharedModificationReference(UUID sharedModificationUuid, String sharedModificationContent) {
        return "{\"type\":\"MODIFICATION_REFERENCE\",\"referencedId\":\"" + sharedModificationUuid + "\",\"referenceType\":\"COMPOSITE\","
                + "\"referencedInfos\":" + sharedModificationContent + "}";
    }

    private byte[] createStudyArchiveWithModifications(UUID oldGroupUuid, String modifications, List<ExportedElementInfos> filters) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            TreeExportInfos exportInfos = createStudyExportInfos();
            exportInfos.setNodeTree(new NodeTreeExportInfos("Root", "ROOT", null, null,
                    List.of(new NodeTreeExportInfos("Node 1", "NETWORK_MODIFICATION", oldGroupUuid, "CONSTRUCTION", List.of()))));
            addJsonEntry(zos, exportInfos);
            addFileEntry(zos, "cases/" + CASE_UUID + "/testCase.xiidm", "<network></network>".getBytes());
            addFileEntry(zos, "networkModifications/filters.json", objectMapper.writeValueAsBytes(filters));
            addFileEntry(zos, "networkModifications/" + oldGroupUuid + ".json", modifications.getBytes());
        }
        return baos.toByteArray();
    }

    private UUID getImportedGroupUuid() throws IOException {
        TreeExportInfos importedTree = objectMapper.readValue(
                wireMockServer.findAll(postRequestedFor(urlPathEqualTo("/v1/studies/import"))).getFirst().getBodyAsString(), TreeExportInfos.class);
        return importedTree.getNodeTree().children().getFirst().modificationGroupUuid();
    }

    private byte[] createValidStudyArchive() throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            // Add tree.json
            TreeExportInfos exportInfos = createStudyExportInfos();
            addJsonEntry(zos, exportInfos);

            // Add case file
            String caseName = "testCase.xiidm";
            addFileEntry(zos, "cases/" + CASE_UUID + "/" + caseName, "<network></network>".getBytes());
        }
        return baos.toByteArray();
    }

    private byte[] createStudyArchiveWithDefinitions(List<ExportedElementInfos> filters, List<ExportedElementInfos> contingencyLists) throws IOException {
        return createStudyArchiveWithDefinitions(filters, contingencyLists, Map.of());
    }

    private byte[] createStudyArchiveWithDefinitions(List<ExportedElementInfos> filters, List<ExportedElementInfos> contingencyLists,
                                                     Map<String, String> parametersByType) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            addJsonEntry(zos, createStudyExportInfos());
            addFileEntry(zos, "cases/" + CASE_UUID + "/testCase.xiidm", "<network></network>".getBytes());
            addFileEntry(zos, "computationParameters/filters.json", objectMapper.writeValueAsBytes(filters));
            addFileEntry(zos, "computationParameters/contingencyList.json", objectMapper.writeValueAsBytes(contingencyLists));
            for (Map.Entry<String, String> parameters : parametersByType.entrySet()) {
                addFileEntry(zos, "computationParameters/" + parameters.getKey() + ".json", parameters.getValue().getBytes());
            }
        }
        return baos.toByteArray();
    }

    private byte[] createArchiveWithoutTreeJson() throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            // Add only case file, no tree.json
            addFileEntry(zos, "cases/" + CASE_UUID + "/test.xiidm", "<network></network>".getBytes());
        }
        return baos.toByteArray();
    }

    private byte[] createArchiveWithMultipleRootNetworks() throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            // Create export info with 3 root networks
            TreeExportInfos exportInfos = createStudyExportInfosWithMultipleRoots();
            addJsonEntry(zos, exportInfos);

            // Add case files for each root network
            for (RootNetworkExportInfos rootNetwork : exportInfos.getRootNetworks()) {
                UUID caseUuid = rootNetwork.caseInfos().getCaseUuid();
                String caseName = rootNetwork.caseInfos().getCaseName();
                addFileEntry(zos, "cases/" + caseUuid + "/" + caseName, "<network></network>".getBytes());
            }
        }
        return baos.toByteArray();
    }

    private byte[] createArchiveWithEmptyRootNetworks() throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            // Create export info with empty root networks list
            TreeExportInfos exportInfos = new TreeExportInfos(
                    STUDY_UUID,
                    Collections.emptyList(),
                    createNodeTree()
            );
            addJsonEntry(zos, exportInfos);
        }
        return baos.toByteArray();
    }

    private byte[] createArchiveWithOneMissingCaseFileAmongTwoRoots() throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            UUID validCaseUuid = UUID.randomUUID();
            CaseInfos validCaseInfo = new CaseInfos(validCaseUuid, UUID.randomUUID(), "case-valid.xiidm", "XIIDM");
            RootNetworkExportInfos validRootNetwork = new RootNetworkExportInfos("Network 1", "1", 0, validCaseInfo, Collections.emptyMap());

            UUID missingCaseUuid = UUID.randomUUID();
            CaseInfos missingCaseInfo = new CaseInfos(missingCaseUuid, UUID.randomUUID(), "case-missing.xiidm", "XIIDM");
            RootNetworkExportInfos missingRootNetwork = new RootNetworkExportInfos("Network 2", "2", 1, missingCaseInfo, Collections.emptyMap());

            TreeExportInfos exportInfos = new TreeExportInfos(STUDY_UUID, List.of(validRootNetwork, missingRootNetwork), createNodeTree());
            addJsonEntry(zos, exportInfos);

            // only the first root network's case file is present in the archive
            addFileEntry(zos, "cases/" + validCaseUuid + "/case-valid.xiidm", "<network></network>".getBytes());
        }
        return baos.toByteArray();
    }

    private void addJsonEntry(ZipOutputStream zos, Object content) throws IOException {
        ZipEntry entry = new ZipEntry("tree.json");
        zos.putNextEntry(entry);
        zos.write(objectMapper.writeValueAsBytes(content));
        zos.closeEntry();
    }

    private void addFileEntry(ZipOutputStream zos, String entryName, byte[] content) throws IOException {
        ZipEntry entry = new ZipEntry(entryName);
        zos.putNextEntry(entry);
        zos.write(content);
        zos.closeEntry();
    }

    private TreeExportInfos createStudyExportInfos() {
        CaseInfos caseInfo = new CaseInfos(CASE_UUID, UUID.randomUUID(), "testCase.xiidm", "XIIDM");
        RootNetworkExportInfos rootNetwork = new RootNetworkExportInfos(
                "Network 1",
                "1",
                0,
                caseInfo,
                Collections.emptyMap()
        );
        return new TreeExportInfos(
                STUDY_UUID,
                Collections.singletonList(rootNetwork),
                createNodeTree()
        );
    }

    private TreeExportInfos createStudyExportInfosWithMultipleRoots() {
        List<RootNetworkExportInfos> rootNetworks = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            UUID caseUuid = UUID.randomUUID();
            CaseInfos caseInfo = new CaseInfos(caseUuid, UUID.randomUUID(), "case" + i + ".xiidm", "XIIDM");
            RootNetworkExportInfos rootNetwork = new RootNetworkExportInfos(
                    "Network " + (i + 1),
                    String.valueOf(i + 1),
                    0,
                    caseInfo,
                    Collections.emptyMap()
            );
            rootNetworks.add(rootNetwork);
        }
        return new TreeExportInfos(STUDY_UUID, rootNetworks, createNodeTree());
    }

    private NodeTreeExportInfos createNodeTree() {
        List<NodeTreeExportInfos> children = new ArrayList<>();
        children.add(new NodeTreeExportInfos(
                "Node 1",
                "NETWORK_MODIFICATION",
                UUID.randomUUID(),
                "CONSTRUCTION",
                Collections.emptyList()
        ));
        return new NodeTreeExportInfos(
                "Root",
                "ROOT",
                null,
                "CONSTRUCTION",
                children
        );
    }
}
