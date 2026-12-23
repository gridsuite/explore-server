/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.explore.server.utils.wiremock;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.WireMock;

import java.util.UUID;

/**
 * @author Hugo Marcellin <hugo.marcelin at rte-france.com>
 */
public class NetworkModificationServerStubs {
    private static final String ROOT_NETWORK_TAG_URI = "/v1/network-modifications/root-network-tag";

    private final WireMockServer wireMock;

    public NetworkModificationServerStubs(WireMockServer wireMock) {
        this.wireMock = wireMock;
    }

    public void stubDeleteRootNetworkTags() {
        wireMock.stubFor(WireMock.delete(WireMock.urlPathEqualTo(ROOT_NETWORK_TAG_URI)).willReturn(WireMock.ok()));
    }

    public void verifyDeleteRootNetworkTags(UUID modificationUuid, String... rootNetworkTags) {
        wireMock.verify(1, WireMock.deleteRequestedFor(WireMock.urlPathEqualTo(ROOT_NETWORK_TAG_URI))
                .withQueryParam("uuids", WireMock.equalTo(modificationUuid.toString()))
                .withQueryParam("groupUuids", WireMock.absent())
                .withQueryParam("rootNetworkTags", WireMock.havingExactly(rootNetworkTags)));
    }

    public void verifyNoDeleteRootNetworkTags() {
        wireMock.verify(0, WireMock.deleteRequestedFor(WireMock.urlPathEqualTo(ROOT_NETWORK_TAG_URI)));
    }
}
