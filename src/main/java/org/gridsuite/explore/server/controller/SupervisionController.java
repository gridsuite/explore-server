package org.gridsuite.explore.server.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.gridsuite.explore.server.ExploreApi;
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

    public SupervisionController(SupervisionService supervisionService) {
        this.supervisionService = supervisionService;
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
        return ResponseEntity.ok().contentType(MediaType.TEXT_PLAIN).body(supervisionService.getElasticsearchHost());
    }

    @GetMapping(value = "/elements/index-name")
    @Operation(summary = "get the indexed directory elements index name")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "Indexed directory elements index name")})
    public ResponseEntity<String> getIndexedElementsIndexName() {
        return ResponseEntity.ok().contentType(MediaType.TEXT_PLAIN).body(supervisionService.getElementsIndexName());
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
    @ApiResponse(responseCode = "200", description = "Elements reindexation requested")
    public ResponseEntity<Void> reindexElements() {
        supervisionService.reindexElements();
        return ResponseEntity.ok().build();
    }
}
