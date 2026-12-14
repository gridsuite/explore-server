/**
 * Copyright (c) 2024, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.explore.server;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.WireMock;
import com.github.tomakehurst.wiremock.matching.StringValuePattern;
import com.powsybl.ws.commons.security.AllowAllAuthTestConfiguration;
import org.gridsuite.explore.server.dto.ElementAttributes;
import org.gridsuite.explore.server.dto.UsersIdentities;
import org.gridsuite.explore.server.services.*;
import org.gridsuite.explore.server.services.directory.DirectoryRestService;
import org.gridsuite.explore.server.utils.WireMockUtils;
import org.gridsuite.explore.server.utils.elasticsearch.DisableElasticsearch;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.client.HttpServerErrorException;
import java.util.*;
import java.util.stream.Collectors;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * @author Sylvain BOUZOLS <sylvain.bouzols at rte-france.com>
 */
@SpringBootTest
@DisableElasticsearch
@AutoConfigureMockMvc
@Import(AllowAllAuthTestConfiguration.class)
class UserIdentityTest {

    @Autowired
    protected MockMvc mockMvc;

    private WireMockServer wireMockServer;

    protected WireMockUtils wireMockUtils;

    @Autowired
    private UserIdentityService userIdentityService;

    @MockitoBean
    private DirectoryRestService directoryRestService;

    private static final String BASE_URL = "/v1/explore/elements/users-identities";
    private static final String USER_IDENTITY_SERVER_BASE_URL = "/v1/users";
    private static final String SUB = "user01";
    private static final String UNKNOWN_SUB = "user02";
    private static final String EXCEPTION_SUB = "user03";

    private static final UUID ELEMENT_UUID = UUID.randomUUID();
    private static final String ELEMENT_NAME = "Test Element";

    private static final UUID ELEMENT_NOT_FOUND_UUID = UUID.randomUUID();
    private static final UUID ELEMENT_UNKNOWN_SUB_UUID = UUID.randomUUID();
    private static final UUID ELEMENT_EXCEPTION_SUB_UUID = UUID.randomUUID();
    private static final String ELEMENT_UNKNOWN_SUB_NAME = "Test Element Unknown sub";

    @BeforeEach
    public void setUp() {
        wireMockServer = new WireMockServer(wireMockConfig().dynamicPort());
        wireMockUtils = new WireMockUtils(wireMockServer);
        wireMockServer.start();
        userIdentityService.setUserIdentityServerBaseUri(wireMockServer.baseUrl());

        when(directoryRestService.getElementsInfos(List.of(ELEMENT_UUID), null)).thenReturn(List.of(new ElementAttributes(
            ELEMENT_UUID,
            ELEMENT_NAME,
            "SOME TYPE",
            SUB,
            0L,
            null
        )));
        when(directoryRestService.getElementsInfos(List.of(ELEMENT_UNKNOWN_SUB_UUID), null)).thenReturn(List.of(new ElementAttributes(
            ELEMENT_UNKNOWN_SUB_UUID,
            ELEMENT_UNKNOWN_SUB_NAME,
            "SOME TYPE",
            UNKNOWN_SUB,
            0L,
            null
        )));
        when(directoryRestService.getElementsInfos(List.of(ELEMENT_EXCEPTION_SUB_UUID), null)).thenReturn(List.of(new ElementAttributes(
            ELEMENT_EXCEPTION_SUB_UUID,
            "exception",
            "SOME TYPE",
            EXCEPTION_SUB,
            0L,
            null
        )));
        when(directoryRestService.getElementsInfos(List.of(ELEMENT_NOT_FOUND_UUID), null))
                .thenThrow(new RuntimeException(String.format("Element '%s' not found", ELEMENT_NOT_FOUND_UUID)));
    }

    @AfterEach
    void teardown() {
        if (wireMockServer != null) {
            wireMockServer.stop();
        }
    }

    protected Map<String, StringValuePattern> handleQueryParams(List<String> subs) {
        return Map.of("subs", WireMock.matching(subs.stream().map(sub -> ".+").collect(Collectors.joining(","))));
    }

    @Test
    void testGetSubIdentity() throws Exception {
        UUID stubId = wireMockServer.stubFor(WireMock.get(WireMock.urlMatching(USER_IDENTITY_SERVER_BASE_URL + "/identities\\?subs=" + SUB))
                .willReturn(WireMock.ok()
                    .withBody("{sub: " + SUB + ", firstName: \"userFirstName\", lastName: \"userLastName\"}")
                    .withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))).getId();

        MvcResult mvcResult;
        String usersInfos;
        mvcResult = mockMvc.perform(get(BASE_URL)
                    .param("ids", ELEMENT_UUID.toString()))
                    .andExpect(status().isOk())
                    .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                    .andReturn();
        usersInfos = mvcResult.getResponse().getContentAsString();
        assertTrue(usersInfos.contains("userFirstName"));
        assertTrue(usersInfos.contains("userLastName"));

        verify(directoryRestService, times(1)).getElementsInfos(List.of(ELEMENT_UUID), null);
        wireMockUtils.verifyGetRequest(stubId, USER_IDENTITY_SERVER_BASE_URL + "/identities", handleQueryParams(List.of(SUB)), false);
    }

    @Test
    void testGetSubIdentityNotFoundElement() throws Exception {
        mockMvc.perform(get(BASE_URL)
                        .param("ids", ELEMENT_NOT_FOUND_UUID.toString()))
                        .andExpect(status().isInternalServerError());

        verify(directoryRestService, times(1)).getElementsInfos(List.of(ELEMENT_NOT_FOUND_UUID), null);
    }

    @Test
    void testGetSubIdentityException() throws Exception {
        UUID stubId = wireMockServer.stubFor(WireMock.get(WireMock.urlMatching(USER_IDENTITY_SERVER_BASE_URL + "/identities\\?subs=" + EXCEPTION_SUB))
                .willReturn(WireMock.serverError())).getId();

        mockMvc.perform(get(BASE_URL)
                .param("ids", ELEMENT_EXCEPTION_SUB_UUID.toString()))
                .andExpect(status().isInternalServerError())
                .andExpect(result -> assertInstanceOf(HttpServerErrorException.class, result.getResolvedException()));

        verify(directoryRestService, times(1)).getElementsInfos(List.of(ELEMENT_EXCEPTION_SUB_UUID), null);
        wireMockUtils.verifyGetRequest(stubId, USER_IDENTITY_SERVER_BASE_URL + "/identities", handleQueryParams(List.of(EXCEPTION_SUB)), false);
    }

    private void stubUsersIdentities(String body) {
        wireMockServer.stubFor(WireMock.get(WireMock.urlPathEqualTo(USER_IDENTITY_SERVER_BASE_URL + "/identities"))
                .willReturn(WireMock.ok(body).withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)));
    }

    @Test
    void getUsersIdentitiesMapReturnsNothingForNoSubWithoutCallingTheServer() {
        assertTrue(userIdentityService.getUsersIdentitiesMap(List.of()).isEmpty());
        wireMockServer.verify(0, WireMock.getRequestedFor(WireMock.urlPathEqualTo(USER_IDENTITY_SERVER_BASE_URL + "/identities")));
    }

    @Test
    void getUsersIdentitiesMapReturnsTheIdentitiesIndexedBySub() {
        stubUsersIdentities("{\"data\": {\"" + SUB + "\": {\"firstName\": \"John\", \"lastName\": \"Doe\"}}}");

        Map<String, UsersIdentities.UserIdentity> identities = userIdentityService.getUsersIdentitiesMap(List.of(SUB));

        assertEquals(new UsersIdentities.UserIdentity("John", "Doe"), identities.get(SUB));
    }

    @Test
    void getUsersIdentitiesMapFallsBackToAnEmptyMapWhenDataIsNull() {
        stubUsersIdentities("{\"data\": null}");

        assertTrue(userIdentityService.getUsersIdentitiesMap(List.of(SUB)).isEmpty());
    }

    @Test
    void getUsersIdentitiesMapFallsBackToAnEmptyMapWhenResponseIsEmpty() {
        wireMockServer.stubFor(WireMock.get(WireMock.urlPathEqualTo(USER_IDENTITY_SERVER_BASE_URL + "/identities"))
                .willReturn(WireMock.noContent()));

        assertTrue(userIdentityService.getUsersIdentitiesMap(List.of(SUB)).isEmpty());
    }

    @Test
    void getUsersIdentitiesMapSwallowsRemoteErrorsAndReturnsAnEmptyMap() {
        wireMockServer.stubFor(WireMock.get(WireMock.urlPathEqualTo(USER_IDENTITY_SERVER_BASE_URL + "/identities"))
                .willReturn(WireMock.serverError()));

        assertTrue(userIdentityService.getUsersIdentitiesMap(List.of(SUB)).isEmpty());
    }
}
