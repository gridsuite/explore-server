/*
  Copyright (c) 2026, RTE (http://www.rte-france.com)
  This Source Code Form is subject to the terms of the Mozilla Public
  License, v. 2.0. If a copy of the MPL was not distributed with this
  file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.explore.server.services.parameters;

import org.gridsuite.explore.server.utils.ParametersType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class ParametersRestServiceTest {

    private static final UUID PARAMETERS_UUID = UUID.randomUUID();
    private static final String PARAMETERS = "{\"value\":42}";

    private static final Map<ParametersType, String> SERVER_AND_PATH = Map.of(
            ParametersType.VOLTAGE_INIT_PARAMETERS, "voltage-init-server/parameters",
            ParametersType.SECURITY_ANALYSIS_PARAMETERS, "security-analysis-server/parameters",
            ParametersType.LOADFLOW_PARAMETERS, "loadflow-server/parameters",
            ParametersType.SENSITIVITY_PARAMETERS, "sensitivity-analysis-server/parameters",
            ParametersType.SHORT_CIRCUIT_PARAMETERS, "shortcircuit-server/parameters",
            ParametersType.PCC_MIN_PARAMETERS, "pcc-min-server/parameters",
            ParametersType.STATE_ESTIMATION_PARAMETERS, "state-estimation-server/parameters",
            ParametersType.NETWORK_VISUALIZATIONS_PARAMETERS, "study-config-server/network-visualizations-params");

    private ParametersRestService parametersRestService;
    private MockRestServiceServer server;

    @BeforeEach
    void setUp() {
        RestClient.Builder restClientBuilder = RestClient.builder();
        server = MockRestServiceServer.bindTo(restClientBuilder).build();

        MockEnvironment environment = new MockEnvironment();
        SERVER_AND_PATH.values().stream()
                .map(serverAndPath -> serverAndPath.substring(0, serverAndPath.indexOf('/')))
                .distinct()
                .forEach(serverName -> environment.setProperty("gridsuite.services." + serverName + ".base-uri", "http://" + serverName));

        parametersRestService = new ParametersRestService(restClientBuilder.build(), environment);
    }

    @Test
    void getParametersRoutesToServerAndEndpointSelectedByType() {
        SERVER_AND_PATH.forEach((_, serverAndPath) -> {
            int separatorIndex = serverAndPath.indexOf('/');
            String serverName = serverAndPath.substring(0, separatorIndex);
            String endpoint = serverAndPath.substring(separatorIndex + 1);
            String expectedUri = "http://" + serverName + "/v1/" + endpoint + "/" + PARAMETERS_UUID;
            server.expect(once(), requestTo(expectedUri))
                    .andExpect(method(HttpMethod.GET))
                    .andRespond(withSuccess(PARAMETERS, MediaType.APPLICATION_JSON));
        });

        SERVER_AND_PATH.keySet().forEach(parametersType ->
                assertEquals(PARAMETERS, parametersRestService.getParameters(PARAMETERS_UUID, parametersType)));

        server.verify();
    }
}
