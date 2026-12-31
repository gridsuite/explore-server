/**
 * Copyright (c) 2021, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.explore.server;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.WireMock;
import com.powsybl.ws.commons.security.AllowAllAuthTestConfiguration;
import com.powsybl.ws.commons.security.PermissionType;
import lombok.SneakyThrows;
import mockwebserver3.*;
import mockwebserver3.junit5.StartStop;
import okhttp3.Headers;
import okhttp3.HttpUrl;
import okio.ByteString;
import org.gridsuite.explore.server.dto.*;
import org.gridsuite.explore.server.dto.elasticsearch.ElementIndexationInfos;
import org.gridsuite.explore.server.elasticsearch.ElementIndexationRepository;
import org.gridsuite.explore.server.services.*;
import org.gridsuite.explore.server.services.cases.CaseRestService;
import org.gridsuite.explore.server.services.contingency.ContingencyListRestService;
import org.gridsuite.explore.server.services.directory.DirectoryRestService;
import org.gridsuite.explore.server.services.filter.FilterRestService;
import org.gridsuite.explore.server.services.modification.NetworkModificationRestService;
import org.gridsuite.explore.server.services.monitor.MonitorRestService;
import org.gridsuite.explore.server.services.study.StudyRestService;
import org.gridsuite.explore.server.utils.ContingencyListType;
import org.gridsuite.explore.server.utils.ParametersType;
import org.gridsuite.explore.server.utils.TestUtils;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInfo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.cloud.stream.binder.test.OutputDestination;
import org.springframework.cloud.stream.binder.test.TestChannelBinderConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageHeaders;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.util.ResourceUtils;

import java.io.FileInputStream;
import java.io.InputStream;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.gridsuite.explore.server.ExploreConstants.HEADER_USER_ID;
import static org.gridsuite.explore.server.dto.DirectoryElementType.MODIFICATION;
import static org.gridsuite.explore.server.error.ExploreBusinessErrorCode.EXPLORE_MAX_ELEMENTS_EXCEEDED;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * @author Etienne Homer <etienne.homer at rte-france.com>
 */
@AutoConfigureMockMvc
@SpringBootTest(classes = {ExploreApplication.class, TestChannelBinderConfiguration.class})
@Import(AllowAllAuthTestConfiguration.class)
class ExploreTest {
    private static final String TEST_FILE = "testCase.xiidm";
    private static final String TEST_FILE_WITH_ERRORS = "testCase_with_errors.xiidm";

    private static final String TEST_INCORRECT_FILE = "application-default.yml";
    private static final UUID CASE_UUID = UUID.randomUUID();
    private static final UUID NON_EXISTING_CASE_UUID = UUID.randomUUID();
    private static final UUID PARENT_DIRECTORY_UUID = UUID.randomUUID();
    private static final UUID PARENT_DIRECTORY_UUID2 = UUID.randomUUID();
    private static final UUID PARENT_DIRECTORY_UUID_FORBIDDEN = UUID.randomUUID();
    private static final UUID PARENT_DIRECTORY_WITH_ERROR_UUID = UUID.randomUUID();
    private static final UUID PRIVATE_STUDY_UUID = UUID.randomUUID();
    private static final UUID PUBLIC_STUDY_UUID = UUID.randomUUID();
    private static final UUID FILTER_UUID = UUID.randomUUID();
    private static final UUID FILTER_UUID_2 = UUID.randomUUID();
    private static final UUID CONTINGENCY_LIST_UUID = UUID.randomUUID();
    private static final UUID CONTINGENCY_LIST_METADATA_ERROR_UUID = UUID.randomUUID();
    private static final UUID INVALID_ELEMENT_UUID = UUID.randomUUID();
    private static final UUID PARAMETERS_UUID = UUID.randomUUID();
    private static final UUID MODIFICATION_UUID = UUID.randomUUID();
    private static final UUID MODIFICATION2_UUID = UUID.randomUUID();
    private static final UUID COMPOSITE_MODIFICATION_UUID = UUID.randomUUID();
    private static final UUID STUDY_COPY_UUID = UUID.randomUUID();
    private static final UUID CASE_COPY_UUID = UUID.randomUUID();
    private static final UUID CONTINGENCY_LIST_COPY_UUID = UUID.randomUUID();
    private static final UUID FILTER_COPY_UUID = UUID.randomUUID();
    private static final UUID PARAMETER_COPY_UUID = UUID.randomUUID();
    private static final UUID PARAMETERS_CREATED_UUID = UUID.randomUUID();
    private static final UUID ELEMENT_COPY_UUID = UUID.randomUUID();
    private static final UUID PROCESS_CONFIG_UUID = UUID.randomUUID();
    private static final UUID NODE_UUID = UUID.randomUUID();
    private static final String STUDY_ERROR_NAME = "studyInError";
    private static final String STUDY1 = "study1";
    private static final String USER1 = "user1";
    private static final String DIRECTORY1 = "directory1";
    private static final String USER_NOT_ALLOWED = "user not allowed";
    private static final String USER_WITH_CASE_LIMIT_EXCEEDED = "limitedUser";
    private static final String USER_WITH_CASE_LIMIT_NOT_EXCEEDED = "limitedUser2";
    private static final String USER_WITH_CASE_LIMIT_NOT_EXCEEDED_2 = "limitedUser3";
    private static final String GENERIC_STRING = "a generic string";
    private static final String DUPLICATED_CASE_NAME = "duplicated case";
    private static final String CASE_DESCRIPTION = "duplicated case description";

    private static final String USER_NOT_FOUND = "userNotFound";
    private static final String USER_UNEXPECTED_ERROR = "unexpectedErrorUser";
    private static final String FILTER_CONTINGENCY_LIST = "filterContingencyList";
    private static final String FILTER_CONTINGENCY_LIST_2 = "filterContingencyList2";
    private final Map<String, Object> specificMetadata = Map.of("equipmentType", "GENERATOR", "id", FILTER_UUID);
    private final Map<String, Object> specificMetadata2 = Map.of("equipmentType", "LINE", "id", FILTER_UUID_2);
    private final Map<String, Object> caseSpecificMetadata = Map.of("uuid", CASE_UUID, "name", TEST_FILE, "format", "XIIDM");
    private final Map<String, Object> modificationSpecificMetadata = Map.of("id", MODIFICATION_UUID, "type", "LOAD_MODIFICATION",
            "name", "modification name", "description", "modif description");
    private final Map<String, Object> compositeModificationSpecificMetadata = Map.of(
            "id", COMPOSITE_MODIFICATION_UUID,
            "type", "COMPOSITE",
            "name", "compositeName",
            "description", "compositeDescription");
    private final List<Map<String, Object>> compositeModificationMetadata = List.of(
            Map.of(
            "uuid", MODIFICATION_UUID,
            "type", "LOAD_MODIFICATION",
            "messageType", "LOAD_MODIFICATION",
            "messageValues", "{\"equipmentId\":\"equipmentId1\"}",
            "activated", true),
            Map.of(
            "uuid", MODIFICATION2_UUID,
            "type", "SHUNT_COMPENSATOR_MODIFICATION",
            "messageType", "SHUNT_COMPENSATOR_MODIFICATION",
            "messageValues", "{\"equipmentId\":\"equipmentId2\"}",
            "activated", true)
    );
    private final Map<String, Object> processConfigSprecificMetadata = Map.of("id", PROCESS_CONFIG_UUID, "type", "SECURITY_ANALYSIS");

    private static final UUID SCRIPT_ID_BASE_FORM_CONTINGENCY_LIST_UUID = UUID.randomUUID();
    private static final UUID ELEMENT_UUID = UUID.randomUUID();
    private static final UUID ELEMENT_COMPOSITE_UUID = UUID.randomUUID();
    private static final String ELEMENT_NAME = "elementName";
    private static final UUID ELEMENT_UUID_2 = UUID.randomUUID();
    private static final String ELEMENT_NAME_2 = "elementName2";
    private static final UUID FORBIDDEN_ELEMENT_UUID = UUID.randomUUID();

    private final Map<UUID, String> elementNames = Map.of(
        ELEMENT_UUID, ELEMENT_NAME,
        ELEMENT_UUID_2, ELEMENT_NAME_2
    );

    @Autowired
    private MockMvc mockMvc;
    @MockitoSpyBean
    private DirectoryRestService directoryRestService;
    @MockitoSpyBean
    private ExploreService exploreService;
    @Autowired
    private ContingencyListRestService contingencyListRestService;
    @Autowired
    private FilterRestService filterRestService;
    @Autowired
    private StudyRestService studyRestService;
    @Autowired
    private NetworkModificationRestService networkModificationRestService;
    @Autowired
    private CaseRestService caseRestService;
    @Autowired
    private MonitorRestService monitorRestService;
    @Autowired
    private ConfigurableEnvironment environment;
    @Autowired
    private ObjectMapper mapper;
    @Autowired
    private ElementIndexationRepository elementIndexationRepository;
    @Autowired
    private UserAdminService userAdminService;
    @Autowired
    private OutputDestination output;
    @StartStop
    final MockWebServer server = new MockWebServer();

    private WireMockServer wireMockServer;

    private static final String USER_MESSAGE_DESTINATION = "directory.update";
    public static final String HEADER_USER_MESSAGE = "userMessage";
    public static final String HEADER_UPDATE_TYPE = "updateType";
    public static final String HEADER_UPDATE_TYPE_DIRECTORY = "directories";

    private static final long TIMEOUT = 1000;

    @Retention(RetentionPolicy.RUNTIME)
    @Target(ElementType.METHOD)
    private @interface UsesWireMock { }

    private void redirectParametersServers(String baseUrl) {
        Map<String, Object> properties = new HashMap<>();
        List.of("voltage-init-server", "security-analysis-server", "loadflow-server", "sensitivity-analysis-server",
                "shortcircuit-server", "pcc-min-server", "state-estimation-server", "study-config-server")
            .forEach(name -> properties.put("gridsuite.services." + name + ".base-uri", baseUrl));
        environment.getPropertySources().addFirst(new MapPropertySource("test-services", properties));
    }

    @SuppressWarnings("checkstyle:MethodLength")
    @BeforeEach
    void setup(TestInfo testInfo) throws Exception {
        // Ask the server for its URL. You'll need this to make HTTP requests.
        HttpUrl baseHttpUrl = server.url("");
        String baseUrl = baseHttpUrl.toString().substring(0, baseHttpUrl.toString().length() - 1);

        directoryRestService.setDirectoryServerBaseUri(baseUrl);
        studyRestService.setStudyServerBaseUri(baseUrl);
        filterRestService.setFilterServerBaseUri(baseUrl);
        contingencyListRestService.setActionsServerBaseUri(baseUrl);
        networkModificationRestService.setNetworkModificationServerBaseUri(baseUrl);
        caseRestService.setBaseUri(baseUrl);
        monitorRestService.setMonitorServerBaseUri(baseUrl);
        userAdminService.setUserAdminServerBaseUri(baseUrl);
        redirectParametersServers(baseUrl);

        //TODO Remove server url conditional redefinition once MockWebServer is removed from this class
        if (testInfo.getTestMethod().map(m -> m.isAnnotationPresent(UsesWireMock.class)).orElse(false)) {
            wireMockServer = new WireMockServer(wireMockConfig().dynamicPort());
            wireMockServer.start();
            directoryRestService.setDirectoryServerBaseUri(wireMockServer.baseUrl());
            filterRestService.setFilterServerBaseUri(wireMockServer.baseUrl());
            studyRestService.setStudyServerBaseUri(wireMockServer.baseUrl());
        }

        String privateStudyAttributesAsString = mapper.writeValueAsString(new ElementAttributes(PRIVATE_STUDY_UUID, STUDY1, "STUDY", USER1, 0, null));
        String newDirectoryAttributesAsString = mapper.writeValueAsString(new ElementAttributes(ELEMENT_UUID, DIRECTORY1, "DIRECTORY", USER1, 0, null));
        String listOfPrivateStudyAttributesAsString = mapper.writeValueAsString(List.of(new ElementAttributes(PRIVATE_STUDY_UUID, STUDY1, "STUDY", USER1, 0, null)));
        String publicStudyAttributesAsString = mapper.writeValueAsString(new ElementAttributes(PUBLIC_STUDY_UUID, STUDY1, "STUDY", USER1, 0, null));
        String invalidElementAsString = mapper.writeValueAsString(new ElementAttributes(INVALID_ELEMENT_UUID, "invalidElementName", "INVALID", USER1, 0, null));
        String formContingencyListAttributesAsString = mapper.writeValueAsString(new ElementAttributes(CONTINGENCY_LIST_UUID, FILTER_CONTINGENCY_LIST, "CONTINGENCY_LIST", USER1, 0, null));
        String contingencyListMetadataErrorAttributesAsString = mapper.writeValueAsString(new ElementAttributes(CONTINGENCY_LIST_METADATA_ERROR_UUID, "contingencyListInError",
                "CONTINGENCY_LIST", USER1, 0, null));
        String listOfFormContingencyListAttributesAsString = mapper.writeValueAsString(List.of(new ElementAttributes(CONTINGENCY_LIST_UUID, FILTER_CONTINGENCY_LIST, "CONTINGENCY_LIST", USER1, 0,
                null)));
        String filterAttributesAsString = mapper.writeValueAsString(new ElementAttributes(FILTER_UUID, FILTER_CONTINGENCY_LIST, DirectoryElementType.FILTER.name(), USER1, 0, null));
        String filter2AttributesAsString = mapper.writeValueAsString(new ElementAttributes(FILTER_UUID_2, FILTER_CONTINGENCY_LIST_2, DirectoryElementType.FILTER.name(), USER1, 0, null));
        String listOfFilterAttributesAsString = mapper.writeValueAsString(List.of(new ElementAttributes(FILTER_UUID, FILTER_CONTINGENCY_LIST, DirectoryElementType.FILTER.name(), USER1, 0, null)));
        String directoryAttributesAsString = mapper.writeValueAsString(new ElementAttributes(PARENT_DIRECTORY_UUID, "directory", "DIRECTORY", USER1, 0, null));
        String caseElementAttributesAsString = mapper.writeValueAsString(new ElementAttributes(CASE_UUID, "case", "CASE", USER1, 0L, null));
        String duplicatedCaseElementAttributesAsString = mapper.writeValueAsString(new ElementAttributes(CASE_COPY_UUID, "duplicated case", "CASE", USER1, 0L, "duplicated case description"));
        String parametersElementAttributesAsString = mapper.writeValueAsString(new ElementAttributes(PARAMETERS_UUID, "voltageInitParametersName", ParametersType.VOLTAGE_INIT_PARAMETERS.name(), USER1,
                0, null));
        String processConfigElementAttributesAsString = mapper.writeValueAsString(new ElementAttributes(PROCESS_CONFIG_UUID, "processConfigName", "PROCESS_CONFIG", USER1, 0, null,
                processConfigSprecificMetadata));
        String listElementsAttributesAsString = "[" + filterAttributesAsString + "," + privateStudyAttributesAsString + "," + formContingencyListAttributesAsString + "]";
        String caseInfosAttributesAsString = mapper.writeValueAsString(List.of(caseSpecificMetadata));
        String modificationElementAttributesAsString = mapper.writeValueAsString(new ElementAttributes(MODIFICATION_UUID, "one modif", "MODIFICATION", USER1, 0L, null));
        String modificationInfosAttributesAsString = mapper.writeValueAsString(List.of(modificationSpecificMetadata));
        String compositeModificationSpecificMetadataAsString = mapper.writeValueAsString(List.of(compositeModificationSpecificMetadata));
        String compositeModificationAsString = mapper.writeValueAsString(new ElementAttributes(COMPOSITE_MODIFICATION_UUID, "a composite", MODIFICATION.name(), USER1, 0, null));
        String compositeModificationIdAsString = mapper.writeValueAsString(MODIFICATION_UUID);
        String newStudyUuidAsString = mapper.writeValueAsString(STUDY_COPY_UUID);
        String newCaseUuidAsString = mapper.writeValueAsString(CASE_COPY_UUID);
        String newContingencyUuidAsString = mapper.writeValueAsString(CONTINGENCY_LIST_COPY_UUID);
        String newFilterUuidAsString = mapper.writeValueAsString(FILTER_COPY_UUID);
        String newParametersUuidAsString = mapper.writeValueAsString(PARAMETER_COPY_UUID);
        String newElementUuidAsString = mapper.writeValueAsString(ELEMENT_COPY_UUID);
        String newElementAttributesAsString = mapper.writeValueAsString(new ElementAttributes(ELEMENT_UUID, STUDY1, "STUDY", USER1, 0, null));
        String compositeAttributesAsString = mapper.writeValueAsString(new ElementAttributes(ELEMENT_COMPOSITE_UUID, "a composite", MODIFICATION.name(), USER1, 0, null));
        String listElementsAsString = "[" + newElementAttributesAsString + "," + publicStudyAttributesAsString + "]";
        String parentDirectoryPermissions = mapper.writeValueAsString(List.of(
                new PermissionDTO(false, List.of(UUID.randomUUID(), UUID.randomUUID()), PermissionType.READ),
                new PermissionDTO(false, List.of(UUID.randomUUID()), PermissionType.WRITE),
                new PermissionDTO(false, List.of(), PermissionType.MANAGE)
        ));
        @SuppressWarnings("checkstyle:MethodLength")
        String elementNamesAsString = mapper.writeValueAsString(elementNames);
        String elementAttributeList = mapper.writeValueAsString(List.of(new ElementAttributes(PRIVATE_STUDY_UUID, STUDY1, "STUDY", USER1, 0, null)));
        // the directory name of a modification is outdated: its real name ("compositeName") comes from the network modification server
        String modificationAttributeList = mapper.writeValueAsString(List.of(new ElementAttributes(COMPOSITE_MODIFICATION_UUID, "directoryName", MODIFICATION.name(), USER1, 0, null)));
        String elementAttributeWithModificationList = mapper.writeValueAsString(
                List.of(new ElementAttributes(MODIFICATION_UUID, "initial modification name", "MODIFICATION", USER1, 0, null)));
        String filterAttributeList = mapper.writeValueAsString(List.of(
                new ElementAttributes(FILTER_UUID, "elementName", "FILTER", USER1, 0, null),
                new ElementAttributes(FILTER_UUID_2, "elementName(1)", "FILTER", USER1, 0, null)));

        final Dispatcher dispatcher = new Dispatcher() {
            @SneakyThrows(JsonProcessingException.class)
            @NotNull
            @Override
            // TODO Do not add new tests here ! And use WireMockServer instead of MockWebServer for new unit tests.
            public MockResponse dispatch(RecordedRequest request) {
                String path = Objects.requireNonNull(request.getTarget());
                ByteString body = request.getBody();
                if (path.matches("/v1/studies/cases/" + NON_EXISTING_CASE_UUID + ".*") && "POST".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(404).build();
                } else if (path.matches("/v1/studies/.*/notification?type=metadata_updated") && "POST".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(200).build();
                } else if (path.matches("/v1/studies/" + PUBLIC_STUDY_UUID + "/duplicate.*") && "POST".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)).body(newStudyUuidAsString).build();
                } else if (path.matches("/v1/studies.*") && "POST".equals(request.getMethod())) {
                    String bodyStr = body.utf8();
                    if (bodyStr.contains("filename=\"" + TEST_FILE_WITH_ERRORS + "\"")) {  // import file with errors
                        return new MockResponse.Builder().code(409).build();
                    } else {
                        return new MockResponse.Builder().code(200).build();
                    }
                } else if (path.matches("/v1/cases/" + CASE_UUID + "/disableExpiration") && "PUT".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(200).build();
                } else if (path.matches("/v1/cases/" + CASE_UUID + "/duplicate.*") && "POST".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)).body(newCaseUuidAsString).build();
                } else if (("/v1/directories/" + PARENT_DIRECTORY_UUID + "/elements?allowNewName=false").equals(path) && "POST".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)).body(duplicatedCaseElementAttributesAsString).build();
                } else if (path.matches("/v1/cases.*") && "POST".equals(request.getMethod())) {
                    String bodyStr = body.utf8();
                    if (bodyStr.contains("filename=\"" + TEST_FILE_WITH_ERRORS + "\"")) {  // import file with errors
                        return new MockResponse.Builder().code(409).body("invalid file").build();
                    } else if (bodyStr.contains("filename=\"" + TEST_INCORRECT_FILE + "\"")) {  // import file with errors
                        return new MockResponse.Builder().code(422).body("file with bad extension").build();
                    } else {
                        return new MockResponse.Builder()
                                .code(200)
                                .headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                                .body(mapper.writeValueAsString(CASE_COPY_UUID))
                                .build();
                    }
                } else if (path.matches("/v1/directories/" + PARENT_DIRECTORY_UUID + "/elements\\?allowNewName=.*") && "POST".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                            .body(privateStudyAttributesAsString).build();
                } else if (path.matches("/v1/directories/" + PARENT_DIRECTORY_UUID2 + "/elements\\?allowNewName=.*") && "POST".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                            .body(newDirectoryAttributesAsString).build();
                } else if (path.matches("/v1/directories/" + PARENT_DIRECTORY_WITH_ERROR_UUID + "/elements\\?allowNewName=.*") && "POST".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(500).build();
                } else if (path.matches("/v1/elements/" + CONTINGENCY_LIST_UUID) && "GET".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                            .body(formContingencyListAttributesAsString).build();
                } else if (("/v1/elements/" + CONTINGENCY_LIST_UUID + "/notification?type=UPDATE_DIRECTORY").equals(path)) {
                    return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                            .body(formContingencyListAttributesAsString).build();
                } else if (path.matches("/v1/elements/" + FILTER_UUID) && "GET".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                            .body(filterAttributesAsString).build();
                } else if (("/v1/elements/" + FILTER_UUID + "/notification?type=UPDATE_DIRECTORY").equals(path)) {
                    return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                            .body(filterAttributesAsString).build();
                } else if (path.matches("/v1/elements/" + CASE_UUID) && "GET".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                            .body(caseElementAttributesAsString).build();
                } else if (path.matches("/v1/elements/" + MODIFICATION_UUID) && "GET".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                            .body(modificationElementAttributesAsString).build();
                } else if (path.matches("/v1/elements/" + PRIVATE_STUDY_UUID) && "GET".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                            .body(privateStudyAttributesAsString).build();
                } else if (path.matches("/v1/elements/" + PUBLIC_STUDY_UUID) && "GET".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                            .body(publicStudyAttributesAsString).build();
                } else if (path.matches("/v1/elements/" + PARAMETERS_UUID) && "GET".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                            .body(parametersElementAttributesAsString).build();
                } else if (path.matches("/v1/elements/" + PROCESS_CONFIG_UUID) && "GET".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                            .body(processConfigElementAttributesAsString).build();
                } else if (path.matches("/v1/elements\\?ids=" + FILTER_UUID + "," + FILTER_UUID_2 + "&elementTypes=FILTER") && "GET".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                            .body("[" + filterAttributesAsString + "," + filter2AttributesAsString + "]").build();
                } else if (path.matches("/v1/elements\\?ids=" + FILTER_UUID + "," + FILTER_UUID_2 + "," + CASE_UUID + "&elementTypes=FILTER,CASE") && "GET".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                            .body("[" + filterAttributesAsString + "," + filter2AttributesAsString + "," + caseElementAttributesAsString + "]").build();
                } else if (path.matches("/v1/elements\\?ids=" + CASE_UUID) && "GET".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                            .body("[" + caseElementAttributesAsString + "]").build();
                } else if (path.matches("/v1/elements\\?ids=" + MODIFICATION_UUID) && "GET".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                            .body("[" + modificationElementAttributesAsString + "]").build();
                } else if (path.matches("/v1/elements\\?ids=" + COMPOSITE_MODIFICATION_UUID) && "GET".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                            .body("[" + compositeModificationAsString + "]").build();
                } else if (path.matches("/v1/elements\\?ids=" + CONTINGENCY_LIST_METADATA_ERROR_UUID) && "GET".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                            .body("[" + contingencyListMetadataErrorAttributesAsString + "]").build();
                } else if (path.matches("/v1/filters/metadata\\?ids=" + FILTER_UUID + "," + FILTER_UUID_2) && "GET".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                            .body("[" + mapper.writeValueAsString(specificMetadata) + "," + mapper.writeValueAsString(specificMetadata2) + "]").build();
                } else if (path.matches("/v1/elements\\?ids=" + FILTER_UUID + "," + PRIVATE_STUDY_UUID + "," + CONTINGENCY_LIST_UUID) && "GET".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                            .body(listElementsAttributesAsString).build();
                } else if (path.matches("/v1/elements\\?ids=" + ELEMENT_UUID + "," + PUBLIC_STUDY_UUID) && "GET".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                            .body(listElementsAsString).build();
                } else if (path.matches("/v1/elements\\?ids=" + PROCESS_CONFIG_UUID) && "GET".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                            .body("[" + processConfigElementAttributesAsString + "]").build();
                } else if (path.matches("/v1/elements/" + ELEMENT_UUID) && "PUT".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(200).build();
                } else if (path.matches("/v1/elements\\?targetDirectoryUuid=" + PARENT_DIRECTORY_UUID) && "PUT".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(200).build();
                } else if (path.matches("/v1/elements/" + FORBIDDEN_ELEMENT_UUID) && "PUT".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(403).build();
                } else if (path.matches("/v1/elements/.*") && "PUT".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                            .body(newElementUuidAsString).build();
                } else if (path.matches("/v1/elements/.*/duplicate\\?newElementUuid=.*") && "POST".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(200).build();
                } else if (path.matches("/v1/elements/names\\?ids=" + ELEMENT_UUID + "&ids=" + ELEMENT_UUID_2 + "&strictMode=false") && "GET".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                            .body(elementNamesAsString).build();
                } else if (path.matches("/v1/contingency-lists/metadata[?]ids=" + CONTINGENCY_LIST_UUID) && "GET".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                            .body(listOfFormContingencyListAttributesAsString.replace("elementUuid", "id")).build();
                } else if (path.matches("/v1/contingency-lists/metadata[?]ids=" + CONTINGENCY_LIST_METADATA_ERROR_UUID) && "GET".equals(request.getMethod())) {
                    return new MockResponse.Builder()
                            .onResponseStart(new SocketEffect.CloseSocket())
                            .build();
                } else if (path.matches("/v1/.*contingency-lists/" + CONTINGENCY_LIST_UUID + "/duplicate") && "POST".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                            .body(newContingencyUuidAsString).build();
                } else if (path.matches("/v1/identifier-contingency-lists.*") && "POST".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(200).build();
                } else if (path.matches("/v1/filters/" + FILTER_UUID + "/duplicate") && "POST".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                            .body(newFilterUuidAsString).build();
                } else if (path.matches("/v1/filters.*") && "POST".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(200).build();
                } else if (path.matches("/v1/filters\\?id=.*") && "POST".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(200).build();
                } else if (path.matches("/v1/filters/.*") && "PUT".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(200).build();
                } else if (path.matches("/v1/identifier-contingency-lists/.*") && "PUT".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(200).build();
                } else if (path.matches("/v1/filters-contingency-lists/.*") && "PUT".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(200).build();
                } else if (path.matches("/v1/parameters/" + PARAMETERS_UUID + "/duplicate") && "POST".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                            .body(newParametersUuidAsString).build();
                } else if (path.matches("/v1/parameters.*") && "POST".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                            .body(mapper.writeValueAsString(PARAMETERS_CREATED_UUID)).build();
                } else if (path.matches("/v1/parameters.*")) {
                    return new MockResponse.Builder().code(200).build();
                } else if (path.matches("/v1/network-composite-modifications.*") && "POST".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                            .body(compositeModificationIdAsString).build();
                } else if (path.matches("/v1/root-directories") && "POST".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                            .body(GENERIC_STRING).build();
                } else if (path.matches("/v1/network-composite-modifications/.*") && "PUT".equals(request.getMethod())) {
                    return new MockResponse.Builder().code(200).build();
                } else if (path.matches("/v1/network-composite-modifications")) {
                    return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                            .body(compositeModificationIdAsString).build();
                } else if ("GET".equals(request.getMethod())) {
                    if (path.matches("/v1/root-directories[?]elementTypes")) {
                        return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                                .body(GENERIC_STRING).build();
                    } else if (path.matches("/v1/directories/" + PARENT_DIRECTORY_UUID + "/elements[?]elementTypes&recursive=false")) {
                        return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                                .body(elementAttributeList).build();
                    } else if (path.matches("/v1/directories/" + PARENT_DIRECTORY_UUID2 + "/elements[?]elementTypes&recursive=false")) {
                        return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                                .body(elementAttributeWithModificationList).build();
                    } else if (path.matches("/v1/directories/" + PARENT_DIRECTORY_UUID2 + "/elements[?]elementTypes=STUDY&recursive=false")) {
                        return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                                .body(elementAttributeList).build();
                    } else if (path.matches("/v1/directories/" + PARENT_DIRECTORY_UUID2 + "/elements[?]elementTypes=MODIFICATION&recursive=false")) {
                        return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                                .body(modificationAttributeList).build();
                    } else if (path.matches("/v1/elements/" + PARENT_DIRECTORY_UUID2 + "/path")) {
                        return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                                .body(GENERIC_STRING).build();
                    } else if (path.matches("/v1/directories/" + PARENT_DIRECTORY_UUID + "/nameModif/newNameCandidate[?]type=MODIFICATION")) {
                        return new MockResponse(200, Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.TEXT_PLAIN_VALUE), "nameModif");
                    } else if (path.matches("/v1/directories/" + PARENT_DIRECTORY_UUID2 + "/elements[?]elementTypes=FILTER&recursive=false")) {
                        return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                                .body(filterAttributeList).build();
                    } else if (path.matches("/v1/elements/indexation-infos[?]directoryUuid=directoryUuid&userInput=userInput")) {
                        return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                                .body(filterAttributeList).build();
                    } else if (path.matches("/v1/elements/" + ELEMENT_UUID)) {
                        return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                                .body(newElementAttributesAsString).build();
                    } else if (path.matches("/v1/elements/" + ELEMENT_COMPOSITE_UUID)) {
                        return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                                .body(compositeAttributesAsString).build();
                    } else if (path.matches("/v1/directories/" + PARENT_DIRECTORY_UUID + "/elements")) {
                        return new MockResponse.Builder().code(200).build();
                    } else if (path.matches("/v1/elements/" + PARENT_DIRECTORY_UUID)) {
                        return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                                .body(directoryAttributesAsString).build();
                    } else if (path.matches("/v1/filters/metadata[?]ids=" + FILTER_UUID)) {
                        return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                                .body(listOfFilterAttributesAsString.replace("elementUuid", "id")).build();
                    } else if (path.matches("/v1/cases/metadata[?]ids=" + CASE_UUID)) {
                        return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                                .body(caseInfosAttributesAsString).build();
                    } else if (path.matches("/v1/network-modifications/metadata[?]ids=" + MODIFICATION_UUID)) {
                        return new MockResponse.Builder()
                                .code(200)
                                .headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                                .body(modificationInfosAttributesAsString)
                                .build();
                    } else if (path.matches("/v1/network-modifications/metadata[?]ids=" + COMPOSITE_MODIFICATION_UUID)) {
                        return new MockResponse.Builder()
                                .code(200)
                                .headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                                .body(compositeModificationSpecificMetadataAsString)
                                .build();
                    } else if (path.matches("/v1/containers/" + COMPOSITE_MODIFICATION_UUID + "/network-modifications[?]onlyMetadata=true")) {
                        return new MockResponse.Builder()
                                .code(200)
                                .headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                                .body(mapper.writeValueAsString(compositeModificationMetadata))
                                .build();
                    } else if (path.matches("/v1/studies/metadata[?]ids=" + PRIVATE_STUDY_UUID)) {
                        return new MockResponse.Builder()
                                .code(200)
                                .headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                                .body(listOfPrivateStudyAttributesAsString.replace("elementUuid", "id"))
                                .build();
                    } else if (path.matches("/v1/process-configs/metadata[?]ids=" + PROCESS_CONFIG_UUID)) {
                        return new MockResponse.Builder()
                                .code(200)
                                .headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                                .body(mapper.writeValueAsString(List.of(processConfigSprecificMetadata)))
                                .build();
                    } else if (path.matches("/v1/users/" + USER_WITH_CASE_LIMIT_EXCEEDED + "/quota/state")) {
                        return new MockResponse.Builder()
                                .code(200)
                                .headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                                .body(mapper.writeValueAsString(Map.of(QuotaType.CASES, new QuotaState(4, 3))))
                                .build();
                    } else if (path.matches("/v1/users/" + USER_WITH_CASE_LIMIT_NOT_EXCEEDED + "/quota/state")) {
                        return new MockResponse.Builder()
                                .code(200)
                                .headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                                .body(mapper.writeValueAsString(Map.of(QuotaType.CASES, new QuotaState(2, 5))))
                                .build();
                    } else if (path.matches("/v1/users/" + USER_WITH_CASE_LIMIT_NOT_EXCEEDED_2 + "/quota/state")) {
                        return new MockResponse.Builder()
                                .code(200)
                                .headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                                .body(mapper.writeValueAsString(Map.of(QuotaType.CASES, new QuotaState(1, 10))))
                                .build();
                    } else if (path.matches("/v1/users/" + USER_NOT_FOUND + "/quota/state")) {
                        return new MockResponse.Builder().code(200)
                                .headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                                .body(mapper.writeValueAsString(Map.of(QuotaType.CASES, new QuotaState(0, 5))))
                                .build();
                    } else if (path.matches("/v1/users/" + USER_UNEXPECTED_ERROR + "/quota/state")) {
                        return new MockResponse.Builder().code(500).build();
                    } else if (path.matches("/v1/users/.*/quota/state")) {
                        return new MockResponse.Builder()
                                .code(200)
                                .headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                                .body(mapper.writeValueAsString(Collections.emptyMap()))
                                .build();
                    } else if (path.matches("/v1/users/" + USER_WITH_CASE_LIMIT_EXCEEDED + "/cases/count")) {
                        return new MockResponse.Builder()
                                .code(200)
                                .headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                                .body("4")
                                .build();
                    } else if (path.matches("/v1/users/" + USER_WITH_CASE_LIMIT_NOT_EXCEEDED + "/cases/count")) {
                        return new MockResponse.Builder()
                                .code(200)
                                .headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                                .body("2")
                                .build();
                    } else if (path.matches("/v1/users/" + USER_WITH_CASE_LIMIT_NOT_EXCEEDED_2 + "/cases/count")) {
                        return new MockResponse.Builder().code(200)
                                .headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)).body("1").build();
                    } else if (path.matches("/v1/users/.*/cases/count")) {
                        return new MockResponse.Builder()
                                .code(200)
                                .headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                                .body("0")
                                .build();
                    } else if (path.matches("/v1/elements/" + ELEMENT_UUID)) {
                        return new MockResponse.Builder()
                                .code(200)
                                .headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                                .body(invalidElementAsString)
                                .build();
                    } else if (path.matches("/v1/cases-alert-threshold")) {
                        return new MockResponse.Builder()
                                .code(200)
                                .headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                                .body("40")
                                .build();
                    } else if (path.matches("/v1/directories/" + PARENT_DIRECTORY_UUID + "/permissions")) {
                        return new MockResponse.Builder()
                                .code(200)
                                .headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                                .body(parentDirectoryPermissions)
                                .build();
                    } else if (path.matches("/v1/directories/" + PARENT_DIRECTORY_UUID_FORBIDDEN + "/permissions") &&
                            USER_NOT_ALLOWED.equals(request.getHeaders().get(HEADER_USER_ID))) {
                        return new MockResponse.Builder().code(403).build();
                    } else if (path.matches("/v1/elements/" + ELEMENT_UUID + "/parentId")) {
                        return new MockResponse.Builder()
                                .code(200)
                                .headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                                .body(mapper.writeValueAsString(PARENT_DIRECTORY_UUID2))
                                .build();
                    } else if (path.matches("/v1/elements/" + INVALID_ELEMENT_UUID + "/parentId")) {
                        return new MockResponse.Builder().code(404).build();
                    } else if (path.matches("/v1/elements/authorized[?]accessType=WRITE&ids=&targetDirectoryUuid=" + PARENT_DIRECTORY_UUID + "&recursiveCheck=false")) {
                        return new MockResponse.Builder().code(200).build();
                    } else if (path.matches("/v1/directories/" + PARENT_DIRECTORY_UUID + "/elements[?]elementTypes=MODIFICATION&recursive=false")) {
                        return new MockResponse.Builder().code(200).headers(Headers.of(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)).body(modificationAttributeList).build();
                    }
                } else if ("PUT".equals(request.getMethod())) {
                    if (path.matches("/v1/directories/" + PARENT_DIRECTORY_UUID + "/permissions")) {
                        return new MockResponse.Builder().code(200).build();
                    } else if (path.matches("/v1/directories/" + PARENT_DIRECTORY_UUID_FORBIDDEN + "/permissions") &&
                            USER_NOT_ALLOWED.equals(request.getHeaders().get(HEADER_USER_ID))) {
                        return new MockResponse.Builder().code(403).build();
                    } else if (path.matches("/v1/network-modifications/" + ELEMENT_COMPOSITE_UUID + "/name-and-description")) {
                        return new MockResponse.Builder().code(200).build();
                    }
                } else if ("DELETE".equals(request.getMethod())) {
                    if (path.matches("/v1/filters/" + FILTER_UUID)) {
                        return new MockResponse.Builder().code(200).build();
                    } else if (path.matches("/v1/studies/" + PRIVATE_STUDY_UUID)) {
                        return new MockResponse.Builder().code(200).build();
                    } else if (path.matches("/v1/contingency-lists/" + CONTINGENCY_LIST_UUID)) {
                        return new MockResponse.Builder().code(200).build();
                    } else if (path.matches("/v1/network-modifications\\?uuids=" + MODIFICATION_UUID)) {
                        return new MockResponse.Builder().code(200).build();
                    } else if (path.matches("/v1/elements/" + INVALID_ELEMENT_UUID)) {
                        return new MockResponse.Builder().code(200).build();
                    } else if (path.matches("/v1/elements/" + PRIVATE_STUDY_UUID)) {
                        return new MockResponse.Builder().code(200).build();
                    } else if (path.matches("/v1/elements/" + FILTER_UUID)) {
                        return new MockResponse.Builder().code(200).build();
                    } else if (path.matches("/v1/elements/" + CONTINGENCY_LIST_UUID)) {
                        return new MockResponse.Builder().code(200).build();
                    } else if (path.matches("/v1/elements/" + PARENT_DIRECTORY_UUID)) {
                        return new MockResponse.Builder().code(200).build();
                    } else if (path.matches("/v1/elements/" + PARAMETERS_UUID)) {
                        return new MockResponse.Builder().code(200).build();
                    } else if (path.matches("/v1/elements/" + MODIFICATION_UUID)) {
                        return new MockResponse.Builder().code(200).build();
                    } else if (path.matches("/v1/(process-configs|elements)/" + PROCESS_CONFIG_UUID)) {
                        return new MockResponse.Builder().code(200).build();
                    } else if (path.matches("/v1/(cases|elements)/" + CASE_UUID)) {
                        return new MockResponse.Builder().code(200).build();
                    } else if (path.matches("/v1/parameters/" + PARAMETERS_UUID)) {
                        return new MockResponse.Builder().code(200).build();
                    } else if (path.matches("/v1/elements\\?ids=([^,]+,){2,}[^,]+$")) {
                        return new MockResponse.Builder().code(200).build();
                    }
                    return new MockResponse.Builder().code(404).build();
                }

                return new MockResponse.Builder().code(418).build();
            }
        };
        server.setDispatcher(dispatcher);
        server.start();
        output.receive(TIMEOUT, USER_MESSAGE_DESTINATION);
    }

    @AfterEach
    void teardown() {
        if (wireMockServer != null) {
            wireMockServer.stop();
        }
    }

    private UUID getResponseUuid(MvcResult result) throws Exception {
        UUID responseUuid = mapper.readValue(result.getResponse().getContentAsString(), UUID.class);
        assertNotNull(responseUuid);
        return responseUuid;
    }

    private UUID getCreatedElementUuid() throws Exception {
        var requests = TestUtils.getRequestsWithBodyDone(2, server);
        var directoryElementRequest = requests.stream()
                .filter(request -> request.getPath().contains("/elements?allowNewName="))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Directory element creation request not found"));

        return mapper.readValue(directoryElementRequest.getBody(), ElementAttributes.class).getElementUuid();
    }

    @Test
    @WithMockUser(username = USER1)
    void testCreateStudyFromExistingCase() throws Exception {
        mockMvc.perform(post("/v1/explore/studies/" + STUDY1 + "/cases/" + CASE_UUID + "?description=desc&parentDirectoryUuid=" + PARENT_DIRECTORY_UUID)
                .param("duplicateCase", "false")
                .param("caseFormat", "XIIDM")
                .contentType(MediaType.APPLICATION_JSON)
        ).andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = USER1)
    void testCreateStudyFromExistingCaseError() throws Exception {
        mockMvc.perform(post("/v1/explore/studies/" + STUDY1 + "/cases/" + NON_EXISTING_CASE_UUID + "?description=desc&parentDirectoryUuid=" + PARENT_DIRECTORY_UUID)
                        .param("caseFormat", "XIIDM")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isIAmATeapot());
    }

    @Test
    @WithMockUser(username = USER1)
    void testCreateCase() throws Exception {
        try (InputStream is = new FileInputStream(ResourceUtils.getFile("classpath:" + TEST_FILE))) {
            MockMultipartFile mockFile = new MockMultipartFile("caseFile", TEST_FILE, MediaType.TEXT_XML_VALUE, is);

            MvcResult result = mockMvc.perform(multipart("/v1/explore/cases/{caseName}?description={description}&parentDirectoryUuid={parentDirectoryUuid}",
                            STUDY1, "description", PARENT_DIRECTORY_UUID).file(mockFile)
                            .contentType(MediaType.MULTIPART_FORM_DATA)
                    )
                    .andExpect(status().isOk())
                    .andReturn();

            assertEquals(CASE_COPY_UUID, getResponseUuid(result));
        }
    }

    @Test
    @WithMockUser(username = USER1)
    void testPersistCase() throws Exception {
        mockMvc.perform(post("/v1/explore/cases/{caseName}/persist?caseUuid={caseUuid}&description={description}&parentDirectoryUuid={parentDirectoryUuid}",
                        STUDY1, CASE_UUID, "description", PARENT_DIRECTORY_UUID)
                        .contentType(MediaType.APPLICATION_JSON)
                )
                .andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = USER1)
    void testCaseCreationError() throws Exception {
        try (InputStream is = new FileInputStream(ResourceUtils.getFile("classpath:" + TEST_FILE_WITH_ERRORS))) {
            MockMultipartFile mockFile = new MockMultipartFile("caseFile", TEST_FILE_WITH_ERRORS, MediaType.TEXT_XML_VALUE, is);

            mockMvc.perform(multipart("/v1/explore/cases/{caseName}?description={description}&parentDirectoryUuid={parentDirectoryUuid}",
                            STUDY_ERROR_NAME, "description", PARENT_DIRECTORY_UUID).file(mockFile)
                            .contentType(MediaType.MULTIPART_FORM_DATA))
                    .andExpect(status().isConflict());
        }
    }

    @Test
    @WithMockUser(username = USER1)
    void testCreateIdentifierContingencyList() throws Exception {
        MvcResult result = mockMvc.perform(post("/v1/explore/identifier-contingency-lists/{listName}?parentDirectoryUuid={parentDirectoryUuid}&description={description}",
                "identifierContingencyListName", PARENT_DIRECTORY_UUID, null)
                .contentType(MediaType.APPLICATION_JSON)
                .content("\"Contingency list content\"")
        )
            .andExpect(status().isOk())
            .andReturn();

        assertEquals(getCreatedElementUuid(), getResponseUuid(result));
    }

    @Test
    @WithMockUser(username = USER1)
    void testCreateFilterBasedContingencyList() throws Exception {
        MvcResult result = mockMvc.perform(post("/v1/explore/filters-contingency-lists/{listName}?parentDirectoryUuid={parentDirectoryUuid}&description={description}",
            "filterBasedContingencyListName", PARENT_DIRECTORY_UUID, null)
            .contentType(MediaType.APPLICATION_JSON)
            .content("\"Contingency list content\"")
        )
            .andExpect(status().isOk())
            .andReturn();

        assertEquals(getCreatedElementUuid(), getResponseUuid(result));
    }

    @Test
    @WithMockUser(username = USER1)
    void testCreateFilter() throws Exception {
        MvcResult result = mockMvc.perform(post("/v1/explore/filters?name={name}&type={type}&parentDirectoryUuid={parentDirectoryUuid}&description={description}",
                "contingencyListScriptName", "", PARENT_DIRECTORY_UUID, null)
                .contentType(MediaType.APPLICATION_JSON)
                .content("\"Filter content\"")
        )
            .andExpect(status().isOk())
            .andReturn();

        assertEquals(getCreatedElementUuid(), getResponseUuid(result));
    }

    @Test
    @WithMockUser(username = USER1)
    void testCreateParameters() throws Exception {
        MvcResult result = mockMvc.perform(post("/v1/explore/parameters?name={name}&type={type}&description={description}&parentDirectoryUuid={parentDirectoryUuid}",
                "paramName", ParametersType.VOLTAGE_INIT_PARAMETERS.name(), "comment", PARENT_DIRECTORY_UUID)
                .contentType(MediaType.APPLICATION_JSON)
                .content("\"Parameters content\"")
        )
            .andExpect(status().isOk())
            .andReturn();

        assertEquals(PARAMETERS_CREATED_UUID, getResponseUuid(result));
    }

    @Test
    @WithMockUser(username = USER1)
    @UsesWireMock
    void testGetParametersUsesProvidedTypeToSelectServer() throws Exception {
        String parameters = "{\"value\":42}";
        wireMockServer.stubFor(WireMock.get(WireMock.urlPathEqualTo("/v1/parameters/" + PARAMETERS_UUID))
                .willReturn(WireMock.okJson(parameters)));
        MapPropertySource loadflowServerPropertySource = new MapPropertySource("loadflow-server-test", Map.of(
                "gridsuite.services.loadflow-server.base-uri", wireMockServer.baseUrl()));
        environment.getPropertySources().addFirst(loadflowServerPropertySource);
        try {
            mockMvc.perform(get("/v1/explore/parameters/{parameterUuid}", PARAMETERS_UUID)
                            .param("type", ParametersType.LOADFLOW_PARAMETERS.name()))
                    .andExpect(status().isOk())
                    .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                    .andExpect(content().json(parameters));

            wireMockServer.verify(1, WireMock.getRequestedFor(WireMock.urlPathEqualTo("/v1/parameters/" + PARAMETERS_UUID)));
        } finally {
            environment.getPropertySources().remove(loadflowServerPropertySource.getName());
        }
    }

    @Test
    void testUpdateParameters() throws Exception {
        output.clear();
        mockMvc.perform(put("/v1/explore/parameters/{id}?name={name}&description={description}&type={type}&parentDirectoryUuid={parentDirectoryUuid}",
                PARAMETERS_UUID, "", "", ParametersType.VOLTAGE_INIT_PARAMETERS.name(), PARENT_DIRECTORY_UUID)
                .header(HEADER_USER_ID, USER1)
                .contentType(MediaType.APPLICATION_JSON)
                .content("\"new Parameters content\"")
        ).andExpect(status().isOk());

        TestUtils.assertElementUpdatedSent(output, PARAMETERS_UUID, USER1);
    }

    private void deleteElement(UUID elementUUid) throws Exception {
        mockMvc.perform(delete("/v1/explore/elements/{elementUuid}", elementUUid))
                .andExpect(status().isOk());
    }

    private void deleteElements(List<UUID> elementUuids, UUID parentUuid) throws Exception {
        var ids = elementUuids.stream().map(UUID::toString).collect(Collectors.joining(","));
        mockMvc.perform(delete("/v1/explore/elements/{parentUuid}?ids=" + ids, parentUuid))
                .andExpect(status().isOk());
    }

    private void deleteElementInvalidType(UUID elementUUid) throws Exception {
        mockMvc.perform(delete("/v1/explore/elements/{elementUuid}", elementUUid))
                .andExpect(status().is2xxSuccessful());
    }

    @Test
    void testDeleteElement() throws Exception {
        deleteElements(List.of(FILTER_UUID, PRIVATE_STUDY_UUID, CONTINGENCY_LIST_UUID, CASE_UUID), PARENT_DIRECTORY_UUID);
        deleteElement(FILTER_UUID);
        deleteElement(PRIVATE_STUDY_UUID);
        deleteElement(CONTINGENCY_LIST_UUID);
        deleteElementInvalidType(INVALID_ELEMENT_UUID);
        deleteElement(PARENT_DIRECTORY_UUID);
        deleteElement(CASE_UUID);
        deleteElement(PARAMETERS_UUID);
        deleteElement(MODIFICATION_UUID);
        deleteElement(PROCESS_CONFIG_UUID);
    }

    @Test
    void testGetElementsMetadata() throws Exception {
        mockMvc.perform(get("/v1/explore/elements/metadata?ids=" + FILTER_UUID + "," + PRIVATE_STUDY_UUID + "," + CONTINGENCY_LIST_UUID))
                .andExpectAll(status().isOk());

        ElementAttributes filter1 = new ElementAttributes(FILTER_UUID, FILTER_CONTINGENCY_LIST, DirectoryElementType.FILTER.name(), USER1, 0L, null, specificMetadata);
        ElementAttributes filter2 = new ElementAttributes(FILTER_UUID_2, FILTER_CONTINGENCY_LIST_2, DirectoryElementType.FILTER.name(), USER1, 0L, null, specificMetadata2);
        ElementAttributes caseElement = new ElementAttributes(CASE_UUID, "case", "CASE", USER1, 0L, null, caseSpecificMetadata);

        mockMvc.perform(get("/v1/explore/elements/metadata?ids=" + FILTER_UUID + "," + FILTER_UUID_2 + "&equipmentTypes=&elementTypes=FILTER"))
            .andExpectAll(
                status().isOk(),
                content().string(mapper.writeValueAsString(List.of(filter1, filter2)))
            );

        mockMvc.perform(get("/v1/explore/elements/metadata?ids=" + FILTER_UUID + "," + FILTER_UUID_2 + "&equipmentTypes=GENERATOR&elementTypes=FILTER"))
            .andExpectAll(
                status().isOk(),
                content().string(mapper.writeValueAsString(List.of(filter1)))
            );

        mockMvc.perform(get("/v1/explore/elements/metadata?ids=" + FILTER_UUID + "," + FILTER_UUID_2 + "&equipmentTypes=LINE&elementTypes=FILTER"))
            .andExpectAll(
                status().isOk(),
                content().string(mapper.writeValueAsString(List.of(filter2)))
            );

        mockMvc.perform(get("/v1/explore/elements/metadata?ids=" + FILTER_UUID + "," + FILTER_UUID_2 + "&equipmentTypes=GENERATOR,LINE&elementTypes=FILTER"))
            .andExpectAll(
                status().isOk(),
                content().string(mapper.writeValueAsString(List.of(filter1, filter2)))
            );

        mockMvc.perform(get("/v1/explore/elements/metadata?ids=" + FILTER_UUID + "," + FILTER_UUID_2 + "," + CASE_UUID + "&equipmentTypes=GENERATOR&elementTypes=FILTER,CASE"))
            .andExpectAll(
                status().isOk(),
                content().string(mapper.writeValueAsString(List.of(filter1, caseElement)))
            );
    }

    @Test
    void testDuplicateCase() throws Exception {
        MvcResult result = mockMvc.perform(post("/v1/explore/cases/{caseUuid}/duplicate?parentDirectoryUuid={parentDirectoryUuid}",
                        CASE_UUID, PARENT_DIRECTORY_UUID))
                .andExpect(status().isOk())
                .andReturn();

        assertEquals(CASE_COPY_UUID, getResponseUuid(result));
    }

    @Test
    void testDuplicateCaseInSameDirectory() throws Exception {
        MvcResult result = mockMvc.perform(post("/v1/explore/cases/{caseUuid}/duplicate",
                        CASE_UUID, PARENT_DIRECTORY_UUID))
                .andExpect(status().isOk())
                .andReturn();

        assertEquals(CASE_COPY_UUID, getResponseUuid(result));
    }

    @Test
    @WithMockUser(username = USER1)
    void testDuplicateExistingCase() throws Exception {
        MvcResult result = mockMvc.perform(post("/v1/explore/cases/{caseName}/duplicate-existing",
                        DUPLICATED_CASE_NAME)
                        .param("sourceCaseUuid", CASE_UUID.toString())
                        .param("description", CASE_DESCRIPTION)
                        .param("parentDirectoryUuid", PARENT_DIRECTORY_UUID.toString()))
                .andExpect(status().isCreated())
                .andReturn();

        assertEquals(CASE_COPY_UUID, getResponseUuid(result));
    }

    @Test
    void testDuplicateFilter() throws Exception {
        MvcResult result = mockMvc.perform(post("/v1/explore/filters/{filterUuid}/duplicate?parentDirectoryUuid={parentDirectoryUuid}",
                FILTER_UUID, PARENT_DIRECTORY_UUID))
                .andExpect(status().isOk())
                .andReturn();

        assertEquals(FILTER_COPY_UUID, getResponseUuid(result));
    }

    @Test
    void testDuplicateFilterInSameDirectory() throws Exception {
        MvcResult result = mockMvc.perform(post("/v1/explore/filters/{filterUuid}/duplicate", FILTER_UUID, PARENT_DIRECTORY_UUID))
                .andExpect(status().isOk())
                .andReturn();

        assertEquals(FILTER_COPY_UUID, getResponseUuid(result));
    }

    @Test
    void testDuplicateIdentifierContingencyList() throws Exception {
        MvcResult result = mockMvc.perform(post("/v1/explore/contingency-lists/{identifierContingencyListUuid}/duplicate?type={contingencyListsType}&parentDirectoryUuid={parentDirectoryUuid}",
                CONTINGENCY_LIST_UUID, ContingencyListType.IDENTIFIERS, PARENT_DIRECTORY_UUID))
                .andExpect(status().isOk())
                .andReturn();

        assertEquals(CONTINGENCY_LIST_COPY_UUID, getResponseUuid(result));
    }

    @Test
    void testDuplicateIdentifierContingencyListInSameDirectory() throws Exception {
        MvcResult result = mockMvc.perform(post("/v1/explore/contingency-lists/{identifierContingencyListUuid}/duplicate?type={contingencyListsType}",
                CONTINGENCY_LIST_UUID, ContingencyListType.IDENTIFIERS))
                .andExpect(status().isOk())
                .andReturn();

        assertEquals(CONTINGENCY_LIST_COPY_UUID, getResponseUuid(result));
    }

    @Test
    void testDuplicateFilterBasedContingencyList() throws Exception {
        MvcResult result = mockMvc.perform(post("/v1/explore/contingency-lists/{contingencyListUuid}/duplicate?type={contingencyListsType}&parentDirectoryUuid={parentDirectoryUuid}",
            CONTINGENCY_LIST_UUID, ContingencyListType.FILTERS, PARENT_DIRECTORY_UUID))
                .andExpect(status().isOk())
                .andReturn();

        assertEquals(CONTINGENCY_LIST_COPY_UUID, getResponseUuid(result));
    }

    @Test
    void testDuplicateFilterBasedContingencyListInSameDirectory() throws Exception {
        MvcResult result = mockMvc.perform(post("/v1/explore/contingency-lists/{contingencyListUuid}/duplicate?type={contingencyListsType}",
            CONTINGENCY_LIST_UUID, ContingencyListType.FILTERS))
                .andExpect(status().isOk())
                .andReturn();

        assertEquals(CONTINGENCY_LIST_COPY_UUID, getResponseUuid(result));
    }

    @Test
    @WithMockUser(username = USER1)
    void testDuplicateStudy() throws Exception {
        MvcResult result = mockMvc.perform(post("/v1/explore/studies/{studyUuid}/duplicate?parentDirectoryUuid={parentDirectoryUuid}",
                        PUBLIC_STUDY_UUID, PARENT_DIRECTORY_UUID))
                .andExpect(status().isOk())
                .andReturn();

        assertEquals(STUDY_COPY_UUID, getResponseUuid(result));
    }

    @Test
    @WithMockUser(username = USER1)
    void testDuplicateStudyInSameDirectory() throws Exception {
        MvcResult result = mockMvc.perform(post("/v1/explore/studies/{studyUuid}/duplicate", PUBLIC_STUDY_UUID))
                .andExpect(status().isOk())
                .andReturn();

        assertEquals(STUDY_COPY_UUID, getResponseUuid(result));
    }

    @Test
    void testDuplicateParameters() throws Exception {
        MvcResult result = mockMvc.perform(post("/v1/explore/parameters/{parameterUuid}/duplicate?type={type}&parentDirectoryUuid={parentDirectoryUuid}",
                        PARAMETERS_UUID, ParametersType.LOADFLOW_PARAMETERS, PARENT_DIRECTORY_UUID))
            .andExpect(status().isOk())
            .andReturn();

        assertEquals(PARAMETER_COPY_UUID, getResponseUuid(result));
    }

    @Test
    void testDuplicateParametersInSameDirectory() throws Exception {
        MvcResult result = mockMvc.perform(post("/v1/explore/parameters/{parameterUuid}/duplicate?type={type}",
                        PARAMETERS_UUID, ParametersType.LOADFLOW_PARAMETERS))
                .andExpect(status().isOk())
                .andReturn();

        assertEquals(PARAMETER_COPY_UUID, getResponseUuid(result));
    }

    @Test
    @WithMockUser(username = USER1)
    void testCaseCreationErrorWithBadExtension() throws Exception {
        try (InputStream is = new FileInputStream(ResourceUtils.getFile("classpath:" + TEST_INCORRECT_FILE))) {
            MockMultipartFile mockFile = new MockMultipartFile("caseFile", TEST_INCORRECT_FILE, MediaType.TEXT_XML_VALUE, is);

            mockMvc.perform(multipart("/v1/explore/cases/{caseName}?description={description}&parentDirectoryUuid={parentDirectoryUuid}",
                            STUDY_ERROR_NAME, "description", PARENT_DIRECTORY_UUID).file(mockFile)
                            .contentType(MediaType.MULTIPART_FORM_DATA))
                    .andExpect(status().isUnprocessableEntity());
        }
    }

    @Test
    void testChangeFilter() throws Exception {
        final String filter = "{\"type\":\"CRITERIA\",\"equipmentFilterForm\":{\"equipmentType\":\"BATTERY\",\"name\":\"test "
                + "bbs\",\"countries\":[\"BS\"],\"nominalVoltage\":{\"type\":\"LESS_THAN\",\"value1\":545430,\"value2\":null},\"freeProperties\":{\"region\":[\"north\"],\"totallyFree\":[\"6555\"]"
                        + ",\"tso\":[\"ceps\"]}}}";
        final String name = "filter name";
        final String description = "new filter description";
        mockMvc.perform(put("/v1/explore/filters/{id}", FILTER_UUID)
                        .contentType(APPLICATION_JSON)
                        .content(filter)
                        .param("name", name)
                        .param("description", description))
                .andExpect(status().isOk());

        verifyFilterOrContingencyUpdateRequests("/v1/filters/");
    }

    @Test
    void testModifyIdentifierContingencyList() throws Exception {
        final String identifierContingencyList =
                "{\"identifierContingencyList\":{\"type\":\"identifier\",\"version\":\"1.0\",\"identifiableType\":\"LINE\",\"identifiers\":[{\"type\":\"LIST\","
                        + "\"identifierList\":[{\"type\":\"ID_BASED\",\"identifier\":\"34\"},{\"type\":\"ID_BASED\",\"identifier\":\"qs\"}]}]},\"type\":\"IDENTIFIERS\"}";
        final String name = "identifier contingencyList name";
        final String description = "identifier contingencyList description";
        mockMvc.perform(put("/v1/explore/contingency-lists/{id}", SCRIPT_ID_BASE_FORM_CONTINGENCY_LIST_UUID)
                        .contentType(APPLICATION_JSON)
                        .content(identifierContingencyList)
                        .param("name", name)
                        .param("contingencyListType", ContingencyListType.IDENTIFIERS.name())
                        .param("description", description))
                .andExpect(status().isOk());

        verifyFilterOrContingencyUpdateRequests("/v1/identifier-contingency-lists/");
    }

    @Test
    void testModifyFilterContingencyList() throws Exception {
        final String filters = "{\"filters\":[{\"id\":\"uuid1\",\"name\":\"TD_Sensi\",\"equipmentType\":\"TWO_WINDINGS_TRANSFORMER\"},{\"id\":\"uuid2\",\"name\":\"Ligne "
                + "ARGIA\",\"equipmentType\":\"LINE\"}]}";
        final String name = "filter based contingencyList name";
        final String description = "filter based contingencyList description";
        mockMvc.perform(put("/v1/explore/contingency-lists/{id}", SCRIPT_ID_BASE_FORM_CONTINGENCY_LIST_UUID)
                    .contentType(APPLICATION_JSON)
                    .content(filters)
                    .param("name", name)
                    .param("contingencyListType", ContingencyListType.FILTERS.name())
                    .param("description", description))
                .andExpect(status().isOk());

        verifyFilterOrContingencyUpdateRequests("/v1/filters-contingency-lists/");
    }

    private void verifyFilterOrContingencyUpdateRequests(String contingencyOrFilterPath) {
        var requests = TestUtils.getRequestsWithBodyDone(2, server);
        assertTrue(requests.stream().anyMatch(r -> r.getPath().contains(contingencyOrFilterPath)), "elementAttributes updated");
        assertTrue(requests.stream().anyMatch(r -> r.getPath().contains("/v1/elements")), "name updated");
    }

    @Test
    void testGetMetadata() throws Exception {
        MvcResult result = mockMvc.perform(get("/v1/explore/elements/metadata?ids=" + CASE_UUID))
                .andExpect(status().isOk())
                .andReturn();
        String res = result.getResponse().getContentAsString();
        List<ElementAttributes> elementsMetadata = mapper.readValue(res, new TypeReference<>() { });
        String caseAttributesAsString = mapper.writeValueAsString(new ElementAttributes(CASE_UUID, "case", "CASE", USER1, 0L, null, caseSpecificMetadata));
        assertEquals(1, elementsMetadata.size());
        assertEquals(mapper.writeValueAsString(elementsMetadata.getFirst()), caseAttributesAsString);
    }

    @Test
    void testGetMetadataReturnsPartialResponseWhenSpecificMetadataLoadingFails() throws Exception {
        MvcResult result = mockMvc.perform(get("/v1/explore/elements/metadata?ids=" + CONTINGENCY_LIST_METADATA_ERROR_UUID))
            .andExpect(status().isOk())
            .andReturn();

        List<ElementAttributes> elementsMetadata = mapper.readValue(result.getResponse().getContentAsString(), new TypeReference<>() { });
        assertEquals(1, elementsMetadata.size());
        assertEquals(CONTINGENCY_LIST_METADATA_ERROR_UUID, elementsMetadata.getFirst().getElementUuid());
        assertEquals("contingencyListInError", elementsMetadata.getFirst().getElementName());
        assertTrue(elementsMetadata.getFirst().getSpecificMetadata().isEmpty());
    }

    @Test
    void testGetElementsName() throws Exception {
        MvcResult result = mockMvc.perform(
                get("/v1/explore/elements/name?ids=" + ELEMENT_UUID +
                        "&ids=" + ELEMENT_UUID_2 +
                        "&type=" + DirectoryElementType.FILTER.name()))
            .andExpect(status().isOk())
            .andReturn();
        String res = result.getResponse().getContentAsString();
        assertEquals(res, mapper.writeValueAsString(elementNames));
    }

    @Test
    void testCreateNetworkCompositeModifications() throws Exception {
        List<UUID> modificationUuids = Arrays.asList(MODIFICATION_UUID, UUID.randomUUID());
        MvcResult result = mockMvc.perform(post("/v1/explore/composite-modifications?name={name}&description={description}&parentDirectoryUuid={parentDirectoryUuid}",
                "nameModif", "descModif", PARENT_DIRECTORY_UUID)
                .param("rootNetworkTags", "PH1", "PH2")
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(modificationUuids))
        )
            .andExpect(status().isOk())
            .andReturn();

        assertEquals(MODIFICATION_UUID, getResponseUuid(result));
    }

    @Test
    void testModifyCompositeModifications() throws Exception {
        final String name = "script name";
        mockMvc.perform(
                put("/v1/explore/composite-modifications/{id}", COMPOSITE_MODIFICATION_UUID)
                        .contentType(APPLICATION_JSON)
                        .content(mapper.writeValueAsString(List.of(MODIFICATION_UUID, UUID.randomUUID())))
                        .param("name", name)
                        .param("description", "description")
        ).andExpect(status().isOk());
    }

    @Test
    void testGetDirectoryPermissions() throws Exception {
        MvcResult result = mockMvc.perform(get("/v1/explore/directories/{directoryUuid}/permissions", PARENT_DIRECTORY_UUID)
                        .with(user(USER1)))
                .andExpect(status().isOk())
                .andReturn();
        String responseJson = result.getResponse().getContentAsString();
        List<PermissionDTO> returnedPermissions = mapper.readValue(responseJson, new TypeReference<List<PermissionDTO>>() { });
        assertEquals(3, returnedPermissions.size());

        // Execute the test with a forbidden directory ID
        mockMvc.perform(get("/v1/explore/directories/{directoryUuid}/permissions", PARENT_DIRECTORY_UUID_FORBIDDEN)
                        .with(user(USER_NOT_ALLOWED)))
                .andExpect(status().isForbidden());
    }

    @Test
    void testSetDirectoryPermissions() throws Exception {
        List<PermissionDTO> permissions = List.of(
                new PermissionDTO(false, List.of(UUID.randomUUID(), UUID.randomUUID()), PermissionType.READ),
                new PermissionDTO(false, List.of(UUID.randomUUID()), PermissionType.WRITE),
                new PermissionDTO(false, List.of(), PermissionType.MANAGE)
        );
        String permissionsJson = mapper.writeValueAsString(permissions);

        mockMvc.perform(put("/v1/explore/directories/{directoryUuid}/permissions", PARENT_DIRECTORY_UUID)
                        .with(user(USER1))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(permissionsJson))
                .andExpect(status().isOk());

        // Execute the test with a forbidden directory ID
        mockMvc.perform(put("/v1/explore/directories/{directoryUuid}/permissions", PARENT_DIRECTORY_UUID_FORBIDDEN)
                        .with(user(USER_NOT_ALLOWED))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(permissionsJson))
                .andExpect(status().isForbidden());
    }

    @Test
    void testGetModificationMetadata() throws Exception {
        final String expectedResult = mapper.writeValueAsString(new ElementAttributes(MODIFICATION_UUID,
                "modification name", "MODIFICATION", USER1, 0L, "modif description", modificationSpecificMetadata));
        MvcResult result = mockMvc.perform(get("/v1/explore/elements/metadata?ids=" + MODIFICATION_UUID))
                .andExpect(status().isOk())
                .andReturn();
        String response = result.getResponse().getContentAsString();
        List<ElementAttributes> elementsMetadata = mapper.readValue(response, new TypeReference<>() { });
        assertEquals(1, elementsMetadata.size());
        assertEquals(mapper.writeValueAsString(elementsMetadata.getFirst()), expectedResult);
    }

    @Test
    void testGetCompositeModificationContent() throws Exception {
        MvcResult result = mockMvc.perform(get("/v1/explore/composite-modifications/" + COMPOSITE_MODIFICATION_UUID + "/network-modifications"))
                .andExpect(status().isOk())
                .andReturn();
        String response = result.getResponse().getContentAsString();
        List<Map<String, Object>> metadata = mapper.readValue(response, new TypeReference<>() { });
        assertEquals(2, metadata.size());
    }

    @Test
    @WithMockUser(username = USER_WITH_CASE_LIMIT_EXCEEDED)
    void testMaxCaseCreationExceeded() throws Exception {
        //test create a study with a user that already exceeded his cases limit
        MvcResult result = mockMvc.perform(post("/v1/explore/studies/" + STUDY1 + "/cases/" + CASE_UUID + "?description=desc&parentDirectoryUuid=" + PARENT_DIRECTORY_UUID)
                        .param("duplicateCase", "false")
                        .param("caseFormat", "XIIDM")
                        .contentType(APPLICATION_JSON)
                ).andExpect(status().isForbidden())
                .andReturn();
        assertTrue(result.getResponse().getContentAsString().contains(EXPLORE_MAX_ELEMENTS_EXCEEDED.value()));

        //test duplicate a study with a user that already exceeded his cases limit
        result = mockMvc.perform(post("/v1/explore/studies/{studyUuid}/duplicate?parentDirectoryUuid={parentDirectoryUuid}",
                PUBLIC_STUDY_UUID, PARENT_DIRECTORY_UUID))
                .andExpect(status().isForbidden())
                .andReturn();
        assertTrue(result.getResponse().getContentAsString().contains(EXPLORE_MAX_ELEMENTS_EXCEEDED.value()));

        //test duplicate a case with a user that already exceeded his cases limit
        result = mockMvc.perform(post("/v1/explore/cases/{caseUuid}/duplicate?parentDirectoryUuid={parentDirectoryUuid}",
                        CASE_UUID, PARENT_DIRECTORY_UUID))
                .andExpect(status().isForbidden())
                .andReturn();
        assertTrue(result.getResponse().getContentAsString().contains(EXPLORE_MAX_ELEMENTS_EXCEEDED.value()));

        //test create a case with a user that already exceeded his cases limit
        try (InputStream is = new FileInputStream(ResourceUtils.getFile("classpath:" + TEST_FILE))) {
            MockMultipartFile mockFile = new MockMultipartFile("caseFile", TEST_FILE, MediaType.TEXT_XML_VALUE, is);

            result = mockMvc.perform(multipart("/v1/explore/cases/{caseName}?description={description}&parentDirectoryUuid={parentDirectoryUuid}",
                            STUDY1, "description", PARENT_DIRECTORY_UUID).file(mockFile)
                            .contentType(MediaType.MULTIPART_FORM_DATA)
                    )
                    .andExpect(status().isForbidden())
                    .andReturn();
            assertTrue(result.getResponse().getContentAsString().contains(EXPLORE_MAX_ELEMENTS_EXCEEDED.value()));
            assertTrue(result.getResponse().getContentAsString().contains("\"businessErrorValues\":{\"limit\":3}"));
            assertTrue(result.getResponse().getContentAsString().contains("\"detail\":\"max allowed cases reached\""));
        }

        //test persist a case with a user that already exceeded his cases limit
        result = mockMvc.perform(post("/v1/explore/cases/{caseName}/persist?caseUuid={caseUuid}&description={description}&parentDirectoryUuid={parentDirectoryUuid}",
                        STUDY1, CASE_UUID, "description", PARENT_DIRECTORY_UUID)
                        .contentType(APPLICATION_JSON))
                .andExpect(status().isForbidden())
                .andReturn();
        assertTrue(result.getResponse().getContentAsString().contains(EXPLORE_MAX_ELEMENTS_EXCEEDED.value()));
    }

    @Test
    @WithMockUser(username = USER_WITH_CASE_LIMIT_NOT_EXCEEDED)
    void testMaxCaseCreationNotExceeded() throws Exception {
        //test create a study with a user that hasn't already exceeded his cases limit
        mockMvc.perform(post("/v1/explore/studies/" + STUDY1 + "/cases/" + CASE_UUID + "?description=desc&parentDirectoryUuid=" + PARENT_DIRECTORY_UUID)
                        .param("duplicateCase", "false")
                        .param("caseFormat", "XIIDM")
                        .contentType(APPLICATION_JSON)
                ).andExpect(status().isOk());

        //test duplicate a study with a user that hasn't already exceeded his cases limit
        mockMvc.perform(post("/v1/explore/studies/{studyUuid}/duplicate?parentDirectoryUuid={parentDirectoryUuid}",
                        PUBLIC_STUDY_UUID, PARENT_DIRECTORY_UUID))
                .andExpect(status().isOk());

        //test duplicate a case with a user that hasn't already exceeded his cases limit
        mockMvc.perform(post("/v1/explore/cases/{caseUuid}/duplicate?parentDirectoryUuid={parentDirectoryUuid}",
                        CASE_UUID, PARENT_DIRECTORY_UUID))
                .andExpect(status().isOk());

        //test create a case with a user that hasn't already exceeded his cases limit
        try (InputStream is = new FileInputStream(ResourceUtils.getFile("classpath:" + TEST_FILE))) {
            MockMultipartFile mockFile = new MockMultipartFile("caseFile", TEST_FILE, MediaType.TEXT_XML_VALUE, is);

            mockMvc.perform(multipart("/v1/explore/cases/{caseName}?description={description}&parentDirectoryUuid={parentDirectoryUuid}",
                            STUDY1, "description", PARENT_DIRECTORY_UUID).file(mockFile)
                            .contentType(MediaType.MULTIPART_FORM_DATA)
                    )
                    .andExpect(status().isOk())
                    .andReturn();
        }

        //test persist a case with a user that hasn't already exceeded his cases limit
        mockMvc.perform(post("/v1/explore/cases/{caseName}/persist?caseUuid={caseUuid}&description={description}&parentDirectoryUuid={parentDirectoryUuid}",
                        STUDY1, CASE_UUID, "description", PARENT_DIRECTORY_UUID)
                        .contentType(APPLICATION_JSON)
                )
                .andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = USER_NOT_FOUND)
    void testMaxCaseCreationProfileNotSet() throws Exception {
        //test create a study with a user that has no profile to limit his case creation
        mockMvc.perform(post("/v1/explore/studies/" + STUDY1 + "/cases/" + CASE_UUID + "?description=desc&parentDirectoryUuid=" + PARENT_DIRECTORY_UUID)
                .param("duplicateCase", "false")
                .param("caseFormat", "XIIDM")
                .contentType(APPLICATION_JSON)
        ).andExpect(status().isOk());

        //test duplicate a study with a user that has no profile to limit his case creation
        mockMvc.perform(post("/v1/explore/studies/{studyUuid}/duplicate?parentDirectoryUuid={parentDirectoryUuid}",
                PUBLIC_STUDY_UUID, PARENT_DIRECTORY_UUID)
        ).andExpect(status().isOk());

        //test duplicate a case with a user that has no profile to limit his case creation
        mockMvc.perform(post("/v1/explore/cases/{caseUuid}/duplicate?parentDirectoryUuid={parentDirectoryUuid}",
                        CASE_UUID, PARENT_DIRECTORY_UUID))
                .andExpect(status().isOk());

        //test create a case with a user that has no profile to limit his case creation
        try (InputStream is = new FileInputStream(ResourceUtils.getFile("classpath:" + TEST_FILE))) {
            MockMultipartFile mockFile = new MockMultipartFile("caseFile", TEST_FILE, MediaType.TEXT_XML_VALUE, is);

            mockMvc.perform(multipart("/v1/explore/cases/{caseName}?description={description}&parentDirectoryUuid={parentDirectoryUuid}",
                            STUDY1, "description", PARENT_DIRECTORY_UUID).file(mockFile)
                            .contentType(MediaType.MULTIPART_FORM_DATA)
                    )
                    .andExpect(status().isOk())
                    .andReturn();
        }

        //test persist a case with a user that has no profile to limit his case creation
        mockMvc.perform(post("/v1/explore/cases/{caseName}/persist?caseUuid={caseUuid}&description={description}&parentDirectoryUuid={parentDirectoryUuid}",
                        STUDY1, CASE_UUID, "description", PARENT_DIRECTORY_UUID)
                        .contentType(APPLICATION_JSON)
                )
                .andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = USER_UNEXPECTED_ERROR)
    void testMaxCaseCreationWithRemoteException() throws Exception {
        //test create a study with a remote unexpected exception
        mockMvc.perform(post("/v1/explore/studies/" + STUDY1 + "/cases/" + CASE_UUID + "?description=desc&parentDirectoryUuid=" + PARENT_DIRECTORY_UUID)
                .param("duplicateCase", "false")
                .param("caseFormat", "XIIDM")
                .contentType(APPLICATION_JSON)
        ).andExpect(status().isInternalServerError());

        //test duplicate a study with a remote unexpected exception
        mockMvc.perform(post("/v1/explore/studies/{studyUuid}/duplicate?parentDirectoryUuid={parentDirectoryUuid}",
                PUBLIC_STUDY_UUID, PARENT_DIRECTORY_UUID)
        ).andExpect(status().isInternalServerError());

        //test duplicate a case with a remote unexpected exception
        mockMvc.perform(post("/v1/explore/cases/{caseUuid}/duplicate?parentDirectoryUuid={parentDirectoryUuid}",
                        CASE_UUID, PARENT_DIRECTORY_UUID))
                .andExpect(status().isInternalServerError());

        //test create a case with a remote unexpected exception
        try (InputStream is = new FileInputStream(ResourceUtils.getFile("classpath:" + TEST_FILE))) {
            MockMultipartFile mockFile = new MockMultipartFile("caseFile", TEST_FILE, MediaType.TEXT_XML_VALUE, is);

            mockMvc.perform(multipart("/v1/explore/cases/{caseName}?description={description}&parentDirectoryUuid={parentDirectoryUuid}",
                            STUDY1, "description", PARENT_DIRECTORY_UUID).file(mockFile)
                            .contentType(MediaType.MULTIPART_FORM_DATA)
                    )
                    .andExpect(status().isInternalServerError());
        }

        //test persist a case with a remote unexpected exception
        mockMvc.perform(post("/v1/explore/cases/{caseName}/persist?caseUuid={caseUuid}&description={description}&parentDirectoryUuid={parentDirectoryUuid}",
                        STUDY1, CASE_UUID, "description", PARENT_DIRECTORY_UUID)
                        .contentType(APPLICATION_JSON)
                )
                .andExpect(status().isInternalServerError());
    }

    @Test
    void testCaseAlertThreshold() throws Exception {
        //Perform a study creation while USER_WITH_CASE_LIMIT_NOT_EXCEEDED_2 has not yet reached the defined case alert threshold, no message sent to him
        mockMvc.perform(post("/v1/explore/studies/" + STUDY1 + "/cases/" + CASE_UUID + "?description=desc&parentDirectoryUuid=" + PARENT_DIRECTORY_UUID)
            .param("duplicateCase", "false")
            .param("caseFormat", "XIIDM")
            .contentType(APPLICATION_JSON)
            .with(user(USER_WITH_CASE_LIMIT_NOT_EXCEEDED_2))
        ).andExpect(status().isOk());

        Message<byte[]> message = output.receive(TIMEOUT, USER_MESSAGE_DESTINATION);
        assertNull(message);

        //Perform a study creation while USER_WITH_CASE_LIMIT_NOT_EXCEEDED has reached the defined case alert threshold, a message has been sent to him
        mockMvc.perform(post("/v1/explore/studies/" + STUDY1 + "/cases/" + CASE_UUID + "?description=desc&parentDirectoryUuid=" + PARENT_DIRECTORY_UUID)
            .param("duplicateCase", "false")
            .param("caseFormat", "XIIDM")
            .contentType(APPLICATION_JSON)
            .with(user(USER_WITH_CASE_LIMIT_NOT_EXCEEDED))
        ).andExpect(status().isOk());

        message = output.receive(TIMEOUT, USER_MESSAGE_DESTINATION);
        assertNotNull(message);
        MessageHeaders headers = message.getHeaders();
        assertEquals(HEADER_UPDATE_TYPE_DIRECTORY, headers.get(HEADER_UPDATE_TYPE));
        assertEquals("casesAlertThreshold", headers.get(HEADER_USER_MESSAGE));
        assertEquals(USER_WITH_CASE_LIMIT_NOT_EXCEEDED, headers.get(HEADER_USER_ID));
        CaseAlertThresholdMessage alertThresholdMessage = mapper.readValue(message.getPayload(), CaseAlertThresholdMessage.class);
        assertEquals(3, alertThresholdMessage.casesCount());
        assertEquals(60, alertThresholdMessage.userUsagePercentage());
    }

    @Test
    void testUpdateElement() throws Exception {
        ElementAttributes elementAttributes = new ElementAttributes();
        elementAttributes.setElementName(STUDY1);
        mockMvc.perform(put("/v1/explore/elements/{id}", ELEMENT_UUID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(elementAttributes))
        ).andExpect(status().isOk());
    }

    @Test
    void testUpdateCompositeName() throws Exception {
        ElementAttributes elementAttributes = new ElementAttributes();
        elementAttributes.setElementUuid(ELEMENT_COMPOSITE_UUID);
        elementAttributes.setElementName("new Name");
        mockMvc.perform(put("/v1/explore/elements/{id}", ELEMENT_COMPOSITE_UUID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(elementAttributes))
        ).andExpect(status().isOk());
    }

    private void stubMoveElements(List<ElementAttributes> movedElements, List<ElementAttributes> targetDirectoryElements) throws Exception {
        String ids = movedElements.stream().map(e -> "ids=" + e.getElementUuid()).collect(Collectors.joining("&"));
        wireMockServer.stubFor(WireMock.any(WireMock.urlPathEqualTo("/v1/elements/authorized"))
                .willReturn(WireMock.ok()));
        wireMockServer.stubFor(WireMock.get(WireMock.urlEqualTo("/v1/elements/types?" + ids + "&strictMode=false"))
                .willReturn(WireMock.okJson(mapper.writeValueAsString(movedElements.stream()
                        .collect(Collectors.groupingBy(ElementAttributes::getType,
                                Collectors.mapping(ElementAttributes::getElementUuid, Collectors.toList())))))));
        String elementIds = movedElements.stream().map(e -> e.getElementUuid().toString()).collect(Collectors.joining(","));
        wireMockServer.stubFor(WireMock.get(WireMock.urlEqualTo("/v1/elements?ids=" + elementIds))
                .willReturn(WireMock.okJson(mapper.writeValueAsString(movedElements))));
        // names and target directory elements are requested by type, as the directory server would answer
        Map<String, List<ElementAttributes>> movedElementsByType = movedElements.stream()
                .collect(Collectors.groupingBy(ElementAttributes::getType));
        for (Map.Entry<String, List<ElementAttributes>> entry : movedElementsByType.entrySet()) {
            String type = entry.getKey();
            String namesQuery = entry.getValue().stream().map(e -> "ids=" + e.getElementUuid()).collect(Collectors.joining("&"));
            wireMockServer.stubFor(WireMock.get(WireMock.urlEqualTo("/v1/elements/names?" + namesQuery + "&strictMode=false"))
                    .willReturn(WireMock.okJson(mapper.writeValueAsString(entry.getValue().stream()
                            .collect(Collectors.toMap(ElementAttributes::getElementUuid, ElementAttributes::getElementName))))));
            wireMockServer.stubFor(WireMock.get(WireMock.urlEqualTo("/v1/directories/" + PARENT_DIRECTORY_UUID + "/elements?elementTypes=" + type + "&recursive=false"))
                    .willReturn(WireMock.okJson(mapper.writeValueAsString(targetDirectoryElements.stream()
                            .filter(e -> type.equals(e.getType()))
                            .toList()))));
        }
        wireMockServer.stubFor(WireMock.put(WireMock.urlPathEqualTo("/v1/elements"))
                .willReturn(WireMock.ok()));
        wireMockServer.stubFor(WireMock.post(WireMock.urlPathMatching("/v1/studies/.*/notification"))
                .willReturn(WireMock.ok()));
    }

    private ResultActions moveElements(List<UUID> elementsUuids) throws Exception {
        return mockMvc.perform(put("/v1/explore/elements?targetDirectoryUuid={parentDirectoryUuid}", PARENT_DIRECTORY_UUID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(elementsUuids)));
    }

    @Test
    @UsesWireMock
    void testMoveElementsDirectory() throws Exception {
        UUID studyUuid = UUID.randomUUID();
        UUID filterUuid = UUID.randomUUID();
        // the target directory contains elements with the same names as the moved ones but with other types:
        // no conflict since the check is done by type
        stubMoveElements(
                List.of(new ElementAttributes(studyUuid, STUDY1, DirectoryElementType.STUDY.name(), USER1, 0, null),
                        new ElementAttributes(filterUuid, FILTER_CONTINGENCY_LIST, DirectoryElementType.FILTER.name(), USER1, 0, null)),
                List.of(new ElementAttributes(UUID.randomUUID(), STUDY1, DirectoryElementType.FILTER.name(), USER1, 0, null),
                        new ElementAttributes(UUID.randomUUID(), FILTER_CONTINGENCY_LIST, DirectoryElementType.STUDY.name(), USER1, 0, null)));

        moveElements(List.of(studyUuid, filterUuid)).andExpect(status().isOk());

        wireMockServer.verify(1, WireMock.putRequestedFor(WireMock.urlEqualTo("/v1/elements?targetDirectoryUuid=" + PARENT_DIRECTORY_UUID)));
        wireMockServer.verify(1, WireMock.postRequestedFor(WireMock.urlPathEqualTo("/v1/studies/" + studyUuid + "/notification")));
        wireMockServer.verify(1, WireMock.getRequestedFor(WireMock.urlPathEqualTo("/v1/elements")));
    }

    @Test
    @UsesWireMock
    void testMoveElementsDirectoryNameConflictWithTargetDirectory() throws Exception {
        UUID studyUuid = UUID.randomUUID();
        stubMoveElements(
                List.of(new ElementAttributes(studyUuid, STUDY1, "STUDY", USER1, 0, null)),
                List.of(new ElementAttributes(UUID.randomUUID(), STUDY1, "STUDY", USER1, 0, null)));

        moveElements(List.of(studyUuid)).andExpect(status().isConflict());

        wireMockServer.verify(0, WireMock.putRequestedFor(WireMock.urlPathEqualTo("/v1/elements")));
    }

    @Test
    @WithMockUser(username = USER_NOT_ALLOWED)
    void testUpdateElementNotOk() throws Exception {
        ElementAttributes elementAttributes = new ElementAttributes();
        elementAttributes.setElementName(STUDY1);
        elementAttributes.setType("STUDY");
        doReturn(elementAttributes).when(directoryRestService).getElementInfos(FORBIDDEN_ELEMENT_UUID);
        mockMvc.perform(put("/v1/explore/elements/{id}", FORBIDDEN_ELEMENT_UUID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(elementAttributes))
        ).andExpect(status().isForbidden());
    }

    @Test
    void testGetRootDirectories() throws Exception {
        MvcResult result = mockMvc.perform(get("/v1/explore/directories/root-directories"))
                .andExpect(status().isOk())
                .andReturn();
        assertEquals(GENERIC_STRING, result.getResponse().getContentAsString());

        var requests = TestUtils.getRequestsWithBodyDone(1, server);
        assertTrue(requests.stream().anyMatch(r -> r.getPath().contains("v1/root-directories")));
    }

    @Test
    @WithMockUser(username = USER1)
    void testCreateRootDirectories() throws Exception {
        MvcResult result = mockMvc.perform(post("/v1/explore/directories/root-directories")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(GENERIC_STRING)
                ).andExpect(status().isOk())
                .andReturn();
        assertEquals(GENERIC_STRING, result.getResponse().getContentAsString());

        var requests = TestUtils.getRequestsWithBodyDone(1, server);
        assertTrue(requests.stream().anyMatch(r -> r.getPath().contains("v1/root-directories")));
    }

    @Test
    void testGetDirectoryElements() throws Exception {
        MvcResult result = mockMvc.perform(get("/v1/explore/directories/{directoryUuid}/elements", PARENT_DIRECTORY_UUID))
                .andExpect(status().isOk())
                .andReturn();
        String expected = mapper.writeValueAsString(List.of(new ElementAttributes(PRIVATE_STUDY_UUID, STUDY1, "STUDY", USER1, 0, null)));
        assertEquals(expected, result.getResponse().getContentAsString());

        var requests = TestUtils.getRequestsWithBodyDone(1, server);
        assertTrue(requests.stream().anyMatch(r -> r.getPath().contains("/v1/directories/" + PARENT_DIRECTORY_UUID + "/elements?elementTypes&recursive=false")));
    }

    @Test
    void testGetDirectoryElementsWithModifications() throws Exception {
        MvcResult result = mockMvc.perform(get("/v1/explore/directories/{directoryUuid}/elements", PARENT_DIRECTORY_UUID2))
                .andExpect(status().isOk())
                .andReturn();
        String expected = mapper.writeValueAsString(
                List.of(new ElementAttributes(MODIFICATION_UUID, "modification name", "MODIFICATION",
                        USER1, 0, "modif description", null)));
        assertEquals(expected, result.getResponse().getContentAsString());

        var requests = TestUtils.getRequestsWithBodyDone(1, server);
        assertTrue(requests.stream().anyMatch(r -> r.getPath().contains("/v1/directories/" + PARENT_DIRECTORY_UUID2 + "/elements?elementTypes&recursive=false")));
    }

    @Test
    @WithMockUser(username = USER1)
    void testCreateDirectory() throws Exception {
        String newDirectoryAttributesAsString = mapper.writeValueAsString(new ElementAttributes(ELEMENT_UUID, DIRECTORY1, "DIRECTORY", USER1, 0, null));
        MvcResult result = mockMvc.perform(post("/v1/explore/directories/{directoryUuid}/directories", PARENT_DIRECTORY_UUID2)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(newDirectoryAttributesAsString)
                ).andExpect(status().isOk())
                .andReturn();
        assertEquals(newDirectoryAttributesAsString, result.getResponse().getContentAsString());

        var requests = TestUtils.getRequestsWithBodyDone(1, server);
        assertTrue(requests.stream().anyMatch(r -> r.getPath().contains("/v1/directories/" + PARENT_DIRECTORY_UUID2 + "/elements?allowNewName=false")
                && r.getBody().equals(newDirectoryAttributesAsString)));
    }

    @Test
    void testGetElementPath() throws Exception {
        MvcResult result = mockMvc.perform(get("/v1/explore/directories/elements/{elementUuid}/path", PARENT_DIRECTORY_UUID2))
                .andExpect(status().isOk())
                .andReturn();
        assertEquals(GENERIC_STRING, result.getResponse().getContentAsString());

        var requests = TestUtils.getRequestsWithBodyDone(1, server);
        assertTrue(requests.stream().anyMatch(r -> r.getPath().contains("/v1/elements/" + PARENT_DIRECTORY_UUID2 + "/path")));
    }

    @Test
    void testElementExists() throws Exception {
        mockMvc.perform(head("/v1/explore/elements/checkName?directoryUuid={directoryUuid}&elementName={elementName}&elementType={elementType}",
                        PARENT_DIRECTORY_UUID2.toString(), STUDY1, "STUDY"))
                .andExpect(status().isOk());

        var requests = TestUtils.getRequestsWithBodyDone(1, server);
        assertTrue(requests.stream().anyMatch(r ->
                r.getPath().contains("/v1/directories/" + PARENT_DIRECTORY_UUID2 + "/elements?elementTypes=STUDY&recursive=false")));
    }

    @Test
    void testElementExistsWithElementUuidAndNoDirectoryUuid() throws Exception {
        mockMvc.perform(head("/v1/explore/elements/checkName?elementUuid={elementUuid}&elementName={elementName}&elementType={elementType}",
                        ELEMENT_UUID, STUDY1, "STUDY"))
                .andExpect(status().isOk());

        var requests = TestUtils.getRequestsWithBodyDone(1, server);
        assertTrue(requests.stream().anyMatch(r ->
                r.getPath().contains("/v1/elements/" + ELEMENT_UUID + "/parentId")));
    }

    @Test
    void testElementNotExists() throws Exception {
        mockMvc.perform(head("/v1/explore/elements/checkName?directoryUuid={directoryUuid}&elementName={elementName}&elementType={elementType}",
                        PARENT_DIRECTORY_UUID2, "unknownName", "STUDY"))
                .andExpect(status().isNoContent());

        TestUtils.getRequestsWithBodyDone(1, server);
    }

    @Test
    void testElementExistsExcludesRenamedElement() throws Exception {
        // the element being renamed must not conflict with its own name
        mockMvc.perform(head("/v1/explore/elements/checkName?elementUuid={elementUuid}&directoryUuid={directoryUuid}&elementName={elementName}&elementType={elementType}",
                        PRIVATE_STUDY_UUID, PARENT_DIRECTORY_UUID2, STUDY1, "STUDY"))
                .andExpect(status().isNoContent());

        TestUtils.getRequestsWithBodyDone(1, server);
    }

    @Test
    void testModificationNameExists() throws Exception {
        // the name stored in the network modification server is used, not the directory one
        mockMvc.perform(head("/v1/explore/elements/checkName?directoryUuid={directoryUuid}&elementName={elementName}&elementType={elementType}",
                        PARENT_DIRECTORY_UUID2, "compositeName", MODIFICATION.name()))
                .andExpect(status().isOk());
        var requests = TestUtils.getRequestsWithBodyDone(2, server);
        assertTrue(requests.stream().anyMatch(r -> r.getPath().contains("/v1/network-modifications/metadata?ids=" + COMPOSITE_MODIFICATION_UUID)));

        mockMvc.perform(head("/v1/explore/elements/checkName?directoryUuid={directoryUuid}&elementName={elementName}&elementType={elementType}",
                        PARENT_DIRECTORY_UUID2, "directoryName", MODIFICATION.name()))
                .andExpect(status().isNoContent());
        TestUtils.getRequestsWithBodyDone(2, server);
    }

    @Test
    void testElementExistsBadRequests() throws Exception {
        // neither elementUuid nor directoryUuid
        mockMvc.perform(head("/v1/explore/elements/checkName?elementName={elementName}&elementType={elementType}", STUDY1, "STUDY"))
                .andExpect(status().isBadRequest());
        // missing elementType
        mockMvc.perform(head("/v1/explore/elements/checkName?directoryUuid={directoryUuid}&elementName={elementName}", PARENT_DIRECTORY_UUID2, STUDY1))
                .andExpect(status().isBadRequest());
    }

    @Test
    void testElementExistsWithUnknownElementUuid() throws Exception {
        mockMvc.perform(head("/v1/explore/elements/checkName?elementUuid={elementUuid}&elementName={elementName}&elementType={elementType}",
                        INVALID_ELEMENT_UUID, STUDY1, "STUDY"))
                .andExpect(status().isNotFound());

        TestUtils.getRequestsWithBodyDone(1, server);
    }

    @Test
    void testGetElementNameCandidate() throws Exception {
        MvcResult result = mockMvc.perform(get("/v1/explore/directories/{directoryUuid}/elementName/newNameCandidate?type=FILTER", PARENT_DIRECTORY_UUID2))
                .andExpect(status().isOk())
                .andReturn();
        // "elementName" and "elementName(1)" are already used by filters in this directory
        assertEquals("elementName(2)", result.getResponse().getContentAsString());

        var requests = TestUtils.getRequestsWithBodyDone(1, server);
        assertTrue(requests.stream().anyMatch(r -> r.getPath().equals("/v1/directories/" + PARENT_DIRECTORY_UUID2 + "/elements?elementTypes=FILTER&recursive=false")));
    }

    @Test
    void testSearchElement() throws Exception {
        elementIndexationRepository.deleteAll();
        UUID searchedElementUuid = UUID.randomUUID();
        UUID parentUuid = UUID.randomUUID();
        elementIndexationRepository.saveAll(List.of(
            ElementIndexationInfos.builder().id(searchedElementUuid).name("searchedElement").type("STUDY").owner(USER1).parentId(parentUuid)
                .lastModificationDate(Instant.now()).pathUuid(List.of(parentUuid)).pathName(List.of("parent")).build(),
            ElementIndexationInfos.builder().id(UUID.randomUUID()).name("otherElement").type("STUDY").owner(USER1).parentId(parentUuid)
                .lastModificationDate(Instant.now()).pathUuid(List.of(parentUuid)).pathName(List.of("parent")).build()));

        MvcResult result = mockMvc.perform(get("/v1/explore/directories/elements/indexation-infos?userInput=searched&directoryUuid=" + parentUuid))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode foundElements = mapper.readTree(result.getResponse().getContentAsString()).get("content");
        assertEquals(1, foundElements.size());
        assertEquals(searchedElementUuid.toString(), foundElements.get(0).get("id").asText());
        assertEquals(List.of("parent"), mapper.convertValue(foundElements.get(0).get("pathName"), new TypeReference<List<String>>() { }));
        elementIndexationRepository.deleteAll();
    }

    @Test
    void testGetProcessConfigsMetadata() throws Exception {
        MvcResult result = mockMvc.perform(get("/v1/explore/elements/metadata?ids=" + PROCESS_CONFIG_UUID))
            .andExpect(status().isOk())
            .andReturn();
        String response = result.getResponse().getContentAsString();
        List<ElementAttributes> elementsMetadata = mapper.readValue(response, new TypeReference<>() { });
        assertEquals(1, elementsMetadata.size());
        assertEquals(
            mapper.writeValueAsString(new ElementAttributes(PROCESS_CONFIG_UUID, "processConfigName", "PROCESS_CONFIG", USER1, 0, null, processConfigSprecificMetadata)),
            mapper.writeValueAsString(elementsMetadata.getFirst()));
    }

    @Test
    @UsesWireMock
    @WithMockUser(username = USER1)
    void testUnloadStudy() throws Exception {
        wireMockServer.stubFor(WireMock.post(WireMock.urlEqualTo("/v1/studies/" + PRIVATE_STUDY_UUID + "/unload"))
                .willReturn(WireMock.ok()));
        doNothing().when(directoryRestService).updateElementsStatus(List.of(PRIVATE_STUDY_UUID), DirectoryElementStatus.UNLOADING);
        doNothing().when(directoryRestService).updateElementsStatus(List.of(PRIVATE_STUDY_UUID), DirectoryElementStatus.UNLOADED);
        mockMvc.perform(post("/v1/explore/studies/{studyId}/unload", PRIVATE_STUDY_UUID))
                .andExpect(status().isOk());

        wireMockServer.verify(1, WireMock.postRequestedFor(WireMock.urlEqualTo("/v1/studies/" + PRIVATE_STUDY_UUID + "/unload")));
    }

    @Test
    @UsesWireMock
    void testDeleteElementsFromDirectoryRevertsStatusWhenElementDeletionFails() throws Exception {
        wireMockServer.stubFor(WireMock.get(WireMock.urlEqualTo("/v1/elements/" + PRIVATE_STUDY_UUID))
                .willReturn(WireMock.ok()
                        .withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                        .withBody(mapper.writeValueAsString(
                                new ElementAttributes(PRIVATE_STUDY_UUID, STUDY1, "STUDY", USER1, 0, null)))));
        wireMockServer.stubFor(WireMock.put(WireMock.urlMatching("/v1/elements\\?ids=.*&status=.*"))
                .willReturn(WireMock.ok()));
        wireMockServer.stubFor(WireMock.delete(WireMock.urlEqualTo("/v1/studies/" + PRIVATE_STUDY_UUID))
                .willReturn(WireMock.ok()));
        wireMockServer.stubFor(WireMock.delete(WireMock.urlMatching("/v1/elements\\?ids=.*"))
                .willReturn(WireMock.ok()));

        doThrow(new RuntimeException("simulated failure"))
                .when(exploreService).delete(FILTER_UUID);

        CountDownLatch reconciliationDone = new CountDownLatch(1);
        doAnswer(invocation -> {
            Object result = invocation.callRealMethod();
            reconciliationDone.countDown();
            return result;
        }).when(directoryRestService).updateElementsStatus(List.of(FILTER_UUID), DirectoryElementStatus.CREATED);

        deleteElements(List.of(FILTER_UUID, PRIVATE_STUDY_UUID), PARENT_DIRECTORY_UUID);

        assertTrue(reconciliationDone.await(TIMEOUT, TimeUnit.MILLISECONDS), "status was never reverted after individual deletion failure");

        wireMockServer.verify(1, WireMock.deleteRequestedFor(WireMock.urlEqualTo("/v1/studies/" + PRIVATE_STUDY_UUID)));
        wireMockServer.verify(1, WireMock.deleteRequestedFor(WireMock.urlMatching("/v1/elements\\?ids=" + PRIVATE_STUDY_UUID + "&parentDirectoryUuid=.*")));
        wireMockServer.verify(1, WireMock.putRequestedFor(WireMock.urlMatching("/v1/elements\\?ids=" + FILTER_UUID + "&status=CREATED")));
    }

    @Test
    void testGetElementsMetadataForModification() throws Exception {
        MvcResult result = mockMvc.perform(get("/v1/explore/elements/metadata?ids=" + COMPOSITE_MODIFICATION_UUID))
                .andExpect(status().isOk())
                .andReturn();
        String res = result.getResponse().getContentAsString();
        List<ElementAttributes> elementsMetadata = mapper.readValue(res, new TypeReference<>() { });
        String compositeModificationAttributesAsString = mapper.writeValueAsString(new ElementAttributes(COMPOSITE_MODIFICATION_UUID,
                "compositeName", "MODIFICATION", USER1, 0L, "compositeDescription", compositeModificationSpecificMetadata));
        assertEquals(1, elementsMetadata.size());
        assertEquals(mapper.writeValueAsString(elementsMetadata.getFirst()), compositeModificationAttributesAsString);
    }

    @Test
    void testShareCompositeModification() throws Exception {
        mockMvc.perform(post("/v1/explore/studies/{studyUuid}/nodes/{nodeUuid}" +
                        "/network-modifications/{modificationUuid}/share", PUBLIC_STUDY_UUID, NODE_UUID, COMPOSITE_MODIFICATION_UUID)
                .queryParam("name", "compositeName")
                .queryParam("description", "modificationDescription")
                .queryParam("parentDirectoryUuid", PARENT_DIRECTORY_UUID.toString()))
                .andExpect(status().isOk())
                .andReturn();
    }

    @Test
    void testShareCompositeModificationConflict() throws Exception {
        // already exist modification name
        mockMvc.perform(post("/v1/explore/studies/{studyUuid}/nodes/{nodeUuid}" +
                        "/network-modifications/{modificationUuid}/share", PUBLIC_STUDY_UUID, NODE_UUID, MODIFICATION_UUID)
                        .queryParam("name", "compositeName")
                        .queryParam("description", "modificationDescription")
                        .queryParam("parentDirectoryUuid", PARENT_DIRECTORY_UUID.toString()))
                .andExpect(status().isConflict());
    }

    @Test
    @WithMockUser(username = USER1)
    void testGetNetworkModification() throws Exception {
        String modification = "{\"type\":\"LOAD\"}";
        doReturn(modification).when(exploreService).getNetworkModification(MODIFICATION_UUID);

        mockMvc.perform(get("/v1/explore/composite-modifications/{compositeModificationUuid}/network-modifications/{elementUuid}", COMPOSITE_MODIFICATION_UUID, MODIFICATION_UUID))
            .andExpect(status().isOk())
            .andExpect(content().contentType(MediaType.APPLICATION_JSON))
            .andExpect(content().json(modification));

        verify(exploreService).getNetworkModification(MODIFICATION_UUID);
    }

    @Test
    @WithMockUser(username = USER1)
    void testUpdateNetworkModification() throws Exception {
        String modification = "{\"type\":\"LOAD\",\"value\":42}";
        doNothing().when(exploreService).updateNetworkModification(MODIFICATION_UUID, modification);

        mockMvc.perform(put("/v1/explore/composite-modifications/{compositeModificationUuid}/network-modifications/{elementUuid}", COMPOSITE_MODIFICATION_UUID, MODIFICATION_UUID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(modification))
            .andExpect(status().isOk());

        verify(exploreService).updateNetworkModification(MODIFICATION_UUID, modification);
    }

    @Test
    @UsesWireMock
    void testGetElementsPermissions() throws Exception {
        List<UUID> elementUuids = List.of(
                UUID.fromString("4b9d717d-cf08-4c7a-a0fb-07ff15010fbb"),
                UUID.fromString("5b01e2d7-afad-4b28-90de-874905d0b552"),
                UUID.fromString("29491e8c-7128-4100-99a5-4006ccb9b4c2"));
        Map<UUID, PermissionType> permissions = Map.of(
                elementUuids.get(0), PermissionType.READ,
                elementUuids.get(1), PermissionType.WRITE);
        wireMockServer.stubFor(WireMock.get(WireMock.urlPathEqualTo("/v1/elements/permissions"))
                .withQueryParam("ids", WireMock.havingExactly(elementUuids.stream().map(UUID::toString).toArray(String[]::new)))
                .willReturn(WireMock.okJson(mapper.writeValueAsString(permissions))));

        mockMvc.perform(get("/v1/explore/elements/permissions")
                        .param("ids", elementUuids.stream().map(UUID::toString).toArray(String[]::new)))
                .andExpect(status().isOk())
                .andExpect(content().json(mapper.writeValueAsString(permissions)));

        verify(directoryRestService).getElementsPermissions(elementUuids);
    }

}
