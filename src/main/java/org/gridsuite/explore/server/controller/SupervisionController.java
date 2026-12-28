/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.explore.server.controller;

import co.elastic.clients.transport.rest5_client.low_level.Rest5Client;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.apache.hc.core5.http.HttpHost;
import org.gridsuite.explore.server.ExploreApi;
import org.gridsuite.explore.server.services.elasticsearch.ElementSearchService;
import org.gridsuite.explore.server.services.SupervisionService;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping(value = "/" + ExploreApi.API_VERSION + "/supervision")
@Tag(name = "Explore server - Supervision")
public class SupervisionController {
    private final SupervisionService supervisionService;
    private final ElementSearchService elementSearchService;

    private final Rest5Client restClient;

    public SupervisionController(SupervisionService supervisionService, ElementSearchService elementSearchService, Rest5Client restClient) {
        this.supervisionService = supervisionService;
        this.elementSearchService = elementSearchService;
        this.restClient = restClient;
    }

    @DeleteMapping(value = "/explore/elements", params = "ids")
    @Operation(summary = "Remove directories/elements")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "directories/elements was successfully removed")})
    public ResponseEntity<Void> deleteElements(@RequestParam("ids") List<UUID> elementsUuid) {
        supervisionService.deleteElements(elementsUuid);
        return ResponseEntity.ok().build();
    }

    @GetMapping(value = "/elasticsearch-host")
    @Operation(summary = "get the elasticsearch address")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "the elasticsearch address")})
    public ResponseEntity<String> getElasticsearchHost() {
        HttpHost elasticSearchHost = restClient.getNodes().getFirst().getHost();
        String host = elasticSearchHost.getHostName()
                + ":"
                + elasticSearchHost.getPort();
        return ResponseEntity.ok().contentType(MediaType.TEXT_PLAIN).body(host);
    }

    @GetMapping(value = "/elements/index-name")
    @Operation(summary = "get the indexed directory elements index name")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "Indexed directory elements index name")})
    public ResponseEntity<String> getIndexedElementsIndexName() {
        return ResponseEntity.ok().contentType(MediaType.TEXT_PLAIN).body(elementSearchService.getIndexedElementsIndexName());
    }

    @GetMapping(value = "/elements/indexation-count")
    @Operation(summary = "get indexed directory elements count")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "Indexed directory elements count")})
    public ResponseEntity<String> getIndexedElementsCount() {
        return ResponseEntity.ok().contentType(MediaType.TEXT_PLAIN).body(Long.toString(supervisionService.getIndexedElementsCount()));
    }

    @PostMapping(value = "/elements/index")
    @Operation(summary = "Recreate the directory elements Elasticsearch index")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Elasticsearch index recreated successfully"),
        @ApiResponse(responseCode = "500", description = "Failed to recreate Elasticsearch index")
    })
    public ResponseEntity<Void> recreateElementsIndex() {
        supervisionService.recreateElementsIndex();
        return ResponseEntity.ok().build();
    }

    @PostMapping(value = "/elements/reindex")
    @Operation(summary = "reindex all the directory elements", description = "the elements are published by the directory-server and indexed asynchronously")
    @ApiResponse(responseCode = "200", description = "Elements reindexed")
    public ResponseEntity<Void> reindexElements() {
        supervisionService.reindexElements();
        return ResponseEntity.ok().build();
    }
}
