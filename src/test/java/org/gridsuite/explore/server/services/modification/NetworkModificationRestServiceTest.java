/*
  Copyright (c) 2026, RTE (http://www.rte-france.com)
  This Source Code Form is subject to the terms of the Mozilla Public
  License, v. 2.0. If a copy of the MPL was not distributed with this
  file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.explore.server.services.modification;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class NetworkModificationRestServiceTest {

    private static final String BASE_URI = "http://network-modification-server";
    private static final String USER_ID = "explore-user";
    private static final UUID MODIFICATION_UUID = UUID.randomUUID();
    private static final String MODIFICATION = "{\"type\":\"LOAD\",\"value\":42}";

    private NetworkModificationRestService networkModificationRestService;
    private MockRestServiceServer server;

    @BeforeEach
    void setUp() {
        RestClient.Builder restClientBuilder = RestClient.builder();
        server = MockRestServiceServer.bindTo(restClientBuilder).build();
        networkModificationRestService = new NetworkModificationRestService(restClientBuilder.build(), BASE_URI);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(USER_ID, "password"));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void getNetworkModificationForwardsUuidAndUserId() {
        server.expect(once(), requestTo(BASE_URI + "/v1/network-modifications/" + MODIFICATION_UUID))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("userId", USER_ID))
                .andRespond(withSuccess(MODIFICATION, MediaType.APPLICATION_JSON));

        assertEquals(MODIFICATION, networkModificationRestService.getNetworkModification(MODIFICATION_UUID));

        server.verify();
    }

    @Test
    void updateNetworkModificationForwardsUuidUserIdAndBody() {
        server.expect(once(), requestTo(BASE_URI + "/v1/network-modifications/" + MODIFICATION_UUID))
                .andExpect(method(HttpMethod.PUT))
                .andExpect(header("userId", USER_ID))
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(content().string(MODIFICATION))
                .andRespond(withSuccess());

        networkModificationRestService.updateNetworkModification(MODIFICATION_UUID, MODIFICATION);

        server.verify();
    }
}
