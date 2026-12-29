/*
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.explore.server;

import com.powsybl.ws.commons.security.restclient.RestClientAuthorizationService;
import org.gridsuite.explore.server.services.ExploreService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.client.HttpClientErrorException;

import java.util.UUID;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@WithMockUser(username = "userId")
class ShareCompositeModificationSecurityTest {
    private static final UUID STUDY_UUID = UUID.randomUUID();
    private static final UUID NODE_UUID = UUID.randomUUID();
    private static final UUID MODIFICATION_UUID = UUID.randomUUID();
    private static final UUID DIRECTORY_UUID = UUID.randomUUID();

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean(name = "authorizationService")
    private RestClientAuthorizationService authorizationService;

    @MockitoBean
    private ExploreService exploreService;

    @BeforeEach
    void setUp() {
        when(authorizationService.canWrite(MODIFICATION_UUID)).thenThrow(httpError(HttpStatus.NOT_FOUND));
    }

    @Test
    void shouldShareWhenDirectoryIsWritable() throws Exception {
        when(authorizationService.canWrite(DIRECTORY_UUID)).thenReturn(true);

        share().andExpect(status().isOk());

        verify(exploreService).shareNetworkModification(STUDY_UUID, NODE_UUID, MODIFICATION_UUID, "shared", null, DIRECTORY_UUID);
    }

    @Test
    void shouldNotShareWhenDirectoryIsNotWritable() throws Exception {
        when(authorizationService.canWrite(DIRECTORY_UUID)).thenThrow(httpError(HttpStatus.FORBIDDEN));

        share().andExpect(status().isForbidden());

        verifyNoInteractions(exploreService);
    }

    private ResultActions share() throws Exception {
        return mockMvc.perform(post("/v1/explore/studies/{studyUuid}/nodes/{nodeUuid}/network-modifications/{modificationUuid}/share",
                STUDY_UUID, NODE_UUID, MODIFICATION_UUID)
                .header("userId", "userId")
                .queryParam("name", "shared")
                .queryParam("parentDirectoryUuid", DIRECTORY_UUID.toString()));
    }

    private static HttpClientErrorException httpError(HttpStatus status) {
        return HttpClientErrorException.create(status, status.getReasonPhrase(), HttpHeaders.EMPTY, new byte[0], null);
    }
}
