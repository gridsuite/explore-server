/**
 * Copyright (c) 2021, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.explore.server.controller;

import com.powsybl.ws.commons.security.PermissionType;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.gridsuite.explore.server.ExploreApi;
import org.gridsuite.explore.server.dto.*;
import org.gridsuite.explore.server.services.ExploreService;
import org.gridsuite.explore.server.services.StudyImportService;
import org.gridsuite.explore.server.services.WorkspaceImportExportService;
import org.gridsuite.explore.server.services.directory.DirectoryRestService;
import org.gridsuite.explore.server.utils.ContingencyListType;
import org.gridsuite.explore.server.utils.ParametersType;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * @author Etienne Homer <etienne.homer at rte-france.com>
 */
@RestController
@RequestMapping(value = "/" + ExploreApi.API_VERSION)
@Tag(name = "Explore server")
public class ExploreController {

    // /!\ This query parameter is used by the gateway to control access
    private static final String QUERY_PARAM_NAME = "name";
    private static final String QUERY_PARAM_STUDY_NAME = "studyName";
    private static final String QUERY_PARAM_DESCRIPTION = "description";
    private static final String QUERY_PARAM_PARENT_DIRECTORY_ID = "parentDirectoryUuid";
    private static final String QUERY_PARAM_ROOT_NETWORK_TAGS = "rootNetworkTags";

    private static final String QUERY_PARAM_TYPE = "type";
    private static final String QUERY_PARAM_ARCHIVE_FILE = "archiveFile";

    private final ExploreService exploreService;
    private final DirectoryRestService directoryRestService;
    private final StudyImportService studyImportService;
    private final WorkspaceImportExportService workspaceImportExportService;

    public ExploreController(ExploreService exploreService, DirectoryRestService directoryRestService, StudyImportService studyImportService,
                             WorkspaceImportExportService workspaceImportExportService) {
        this.exploreService = exploreService;
        this.directoryRestService = directoryRestService;
        this.studyImportService = studyImportService;
        this.workspaceImportExportService = workspaceImportExportService;
    }

    @PostMapping(value = "/explore/studies/{studyName}/cases/{caseUuid}")
    @Operation(summary = "create a study from an existing case")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "Study creation request delegated to study server")})
    @PreAuthorize("@authorizationService.canWrite(#parentDirectoryUuid)")
    public ResponseEntity<UUID> createStudy(@PathVariable("studyName") String studyName,
                                                            @PathVariable("caseUuid") UUID caseUuid,
                                                            @RequestParam(name = "caseFormat") String caseFormat,
                                                            @RequestParam(name = "duplicateCase", required = false, defaultValue = "false") Boolean duplicateCase,
                                                            @RequestParam("description") String description,
                                                            @RequestParam(QUERY_PARAM_PARENT_DIRECTORY_ID) UUID parentDirectoryUuid,
                                                            @RequestBody(required = false) Map<String, Object> importParams) {
        exploreService.assertCanCreateCase();
        CaseInfo caseInfo = new CaseInfo(caseUuid, caseFormat);
        return ResponseEntity.ok().body(exploreService.createStudy(studyName, caseInfo, description, parentDirectoryUuid, importParams, duplicateCase));
    }

    @PostMapping(value = "/explore/studies/{id}/duplicate")
    @Operation(summary = "Duplicate a study")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "Study creation request delegated to study server")})
    @PreAuthorize("@authorizationService.canDuplicateTo(#studyId, #targetDirectoryId)")
    public ResponseEntity<UUID> duplicateStudy(@PathVariable("id") UUID studyId,
                                               @RequestParam(name = QUERY_PARAM_PARENT_DIRECTORY_ID, required = false) UUID targetDirectoryId) {
        exploreService.assertCanCreateCase();
        return ResponseEntity.ok().body(exploreService.duplicateStudy(studyId, targetDirectoryId));
    }

    @PostMapping(value = "/explore/cases/{caseName}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "create a case")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "Case creation request delegated to case server")})
    @PreAuthorize("@authorizationService.canWrite(#parentDirectoryUuid)")
    public ResponseEntity<UUID> createCase(@PathVariable("caseName") String caseName,
                                           @RequestPart("caseFile") MultipartFile caseFile,
                                           @RequestParam("description") String description,
                                           @RequestParam(QUERY_PARAM_PARENT_DIRECTORY_ID) UUID parentDirectoryUuid) {
        exploreService.assertCanCreateCase();
        return ResponseEntity.ok().body(exploreService.createCase(caseName, caseFile, description, parentDirectoryUuid));
    }

    @PostMapping(value = "/explore/cases/{caseName}/persist", params = {"caseUuid", "description", QUERY_PARAM_PARENT_DIRECTORY_ID})
    @Operation(summary = "persist an existing case")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "Case persist request delegated to case server")})
    @PreAuthorize("@authorizationService.canWrite(#parentDirectoryUuid)")
    public ResponseEntity<Void> persistCase(@PathVariable("caseName") String caseName,
                                           @RequestParam("caseUuid") UUID caseUuid,
                                           @RequestParam("description") String description,
                                           @RequestParam(QUERY_PARAM_PARENT_DIRECTORY_ID) UUID parentDirectoryUuid) {
        exploreService.assertCanCreateCase();
        exploreService.persistCase(caseName, caseUuid, description, parentDirectoryUuid);
        return ResponseEntity.ok().build();
    }

    @PostMapping(value = "/explore/cases/{id}/duplicate")
    @Operation(summary = "Duplicate a case")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "Case duplication request delegated to case server")})
    @PreAuthorize("@authorizationService.canDuplicateTo(#caseId, #targetDirectoryId)")
    public ResponseEntity<UUID> duplicateCase(
            @PathVariable("id") UUID caseId,
            @RequestParam(name = QUERY_PARAM_PARENT_DIRECTORY_ID, required = false) UUID targetDirectoryId) {
        exploreService.assertCanCreateCase();
        return ResponseEntity.ok().body(exploreService.duplicateCase(caseId, targetDirectoryId));
    }

    @PostMapping(value = "/explore/cases/{caseName}/duplicate-existing")
    @Operation(summary = "Create a case by duplicating an existing case-server case")
    @ApiResponses(value = { @ApiResponse(responseCode = "201", description = "Case has been duplicated and added to Explore") })
    @PreAuthorize("@authorizationService.canWrite(#targetDirectoryId)")
    public ResponseEntity<UUID> duplicateExistingCase(
            @PathVariable("caseName") String caseName,
            @RequestParam("sourceCaseUuid") UUID sourceCaseUuid,
            @RequestParam(QUERY_PARAM_DESCRIPTION) String description,
            @RequestParam(QUERY_PARAM_PARENT_DIRECTORY_ID) UUID targetDirectoryId) {
        exploreService.assertCanCreateCase();
        return ResponseEntity.status(HttpStatus.CREATED).body(exploreService.duplicateExistingCase(sourceCaseUuid, caseName, description, targetDirectoryId));
    }

    @PostMapping(value = "/explore/contingency-lists/{id}/duplicate")
    @Operation(summary = "Duplicate a contingency list")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "Contingency list has been created")})
    @PreAuthorize("@authorizationService.canDuplicateTo(#contingencyListUuid, #targetDirectoryId)")
    public ResponseEntity<UUID> duplicateContingencyList(
            @PathVariable("id") UUID contingencyListUuid,
            @RequestParam(name = QUERY_PARAM_TYPE) ContingencyListType contingencyListType,
            @RequestParam(name = QUERY_PARAM_PARENT_DIRECTORY_ID, required = false) UUID targetDirectoryId) {
        return ResponseEntity.ok().body(exploreService.duplicateContingencyList(contingencyListUuid, targetDirectoryId, contingencyListType));
    }

    @PostMapping(value = "/explore/identifier-contingency-lists/{listName}")
    @Operation(summary = "create an identifier contingency list")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "Identifier contingency list has been created")})
    @PreAuthorize("@authorizationService.canWrite(#parentDirectoryUuid)")
    public ResponseEntity<UUID> createIdentifierContingencyList(@PathVariable("listName") String listName,
                                                          @RequestBody(required = false) String content,
                                                          @RequestParam("description") String description,
                                                          @RequestParam(QUERY_PARAM_PARENT_DIRECTORY_ID) UUID parentDirectoryUuid) {
        return ResponseEntity.ok().body(exploreService.createIdentifierContingencyList(listName, content, description, parentDirectoryUuid));
    }

    @PostMapping(value = "/explore/filters-contingency-lists/{listName}")
    @Operation(summary = "create a filter based contingency list")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "Filter based contingency list has been created")})
    @PreAuthorize("@authorizationService.canWrite(#parentDirectoryUuid)")
    public ResponseEntity<UUID> createFilterBasedContingencyList(@PathVariable("listName") String listName,
                                                                @RequestBody(required = false) String content,
                                                                @RequestParam("description") String description,
                                                                @RequestParam(QUERY_PARAM_PARENT_DIRECTORY_ID) UUID parentDirectoryUuid) {
        return ResponseEntity.ok().body(exploreService.createFilterBasedContingencyList(listName, content, description, parentDirectoryUuid));
    }

    @PostMapping(value = "/explore/filters", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "create a filter")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "Filter creation request delegated to filter server")})
    @PreAuthorize("@authorizationService.canWrite(#parentDirectoryUuid)")
    public ResponseEntity<UUID> createFilter(@RequestBody String filter,
                                             @RequestParam("name") String filterName,
                                             @RequestParam("description") String description,
                                             @RequestParam(QUERY_PARAM_PARENT_DIRECTORY_ID) UUID parentDirectoryUuid) {
        return ResponseEntity.ok().body(exploreService.createFilter(filter, filterName, description, parentDirectoryUuid));
    }

    @PostMapping(value = "/explore/filters/{id}/duplicate")
    @Operation(summary = "Duplicate a filter")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The script has been created successfully")})
    @PreAuthorize("@authorizationService.canDuplicateTo(#filterId, #targetDirectoryId)")
    public ResponseEntity<UUID> duplicateFilter(
                                             @PathVariable("id") UUID filterId,
                                             @RequestParam(name = QUERY_PARAM_PARENT_DIRECTORY_ID, required = false) UUID targetDirectoryId) {
        return ResponseEntity.ok().body(exploreService.duplicateFilter(filterId, targetDirectoryId));
    }

    @DeleteMapping(value = "/explore/elements/{elementUuid}")
    @Operation(summary = "Remove directory/element")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Directory/element was successfully removed"),
        @ApiResponse(responseCode = "404", description = "Directory/element was not found"),
        @ApiResponse(responseCode = "403", description = "Access forbidden for the directory/element")
    })
    @PreAuthorize("@authorizationService.canDelete(#elementUuid)")
    public ResponseEntity<Void> deleteElement(@PathVariable("elementUuid") UUID elementUuid) {
        exploreService.deleteElement(elementUuid);
        return ResponseEntity.ok().build();
    }

    @DeleteMapping(value = "/explore/elements/{directoryUuid}", params = "ids")
    @Operation(summary = "Remove directories/elements")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "directories/elements was successfully removed"),
        @ApiResponse(responseCode = "404", description = "At least one directory/element was not found"),
        @ApiResponse(responseCode = "403", description = "Access forbidden for at least one directory/element")
    })
    @PreAuthorize("@authorizationService.canDelete(#elementsUuids)")
    public ResponseEntity<Void> deleteElements(@RequestParam("ids") List<UUID> elementsUuids,
                                               @PathVariable UUID directoryUuid) {
        exploreService.deleteElementsFromDirectory(elementsUuids, directoryUuid);
        return ResponseEntity.ok().build();
    }

    @GetMapping(value = "/explore/elements/metadata", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "get element infos from ids given as parameters")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The elements information")})
    @PreAuthorize("@authorizationService.canRead(#ids)")
    public ResponseEntity<List<ElementAttributes>> getElementsMetadata(@RequestParam("ids") List<UUID> ids,
                                                                       @RequestParam(value = "equipmentTypes", required = false) List<String> equipmentTypes,
                                                                       @RequestParam(value = "elementTypes", required = false) List<String> elementTypes) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(exploreService.getElementsMetadata(ids, elementTypes, equipmentTypes));
    }

    /**
     * @param type if this is precised, performances will be better because the type won't be fetched from the database
     */
    @GetMapping(value = "/explore/elements/name", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "get element names from ids given as parameters")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The elements names")})
    @PreAuthorize("true")
    public ResponseEntity<Map<UUID, String>> getElementsNames(
            @RequestParam("ids") List<UUID> ids,
            @RequestParam(value = QUERY_PARAM_TYPE, required = false) String type) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(exploreService.getElementsNames(ids, type));
    }

    @GetMapping(value = "/explore/composite-modifications/{id}/network-modifications", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "get the basic information of the network modifications contained in a composite modification")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "Basic infos from all the contained network modifications")})
    @PreAuthorize("@authorizationService.canRead(#compositeModificationId)")
    public ResponseEntity<List<Object>> getCompositeModificationContent(@PathVariable("id") UUID compositeModificationId) {
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_JSON)
                .body(exploreService.getCompositeModificationContent(compositeModificationId));
    }

    @GetMapping(value = "/explore/composite-modifications/{compositeModificationUuid}", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Get a composite modification")
    @PreAuthorize("@authorizationService.canRead(#compositeModificationUuid)")
    public ResponseEntity<String> getCompositeModification(@PathVariable("compositeModificationUuid") UUID compositeModificationUuid) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(exploreService.getNetworkModification(compositeModificationUuid));
    }

    @GetMapping(value = "/explore/composite-modifications/{compositeModificationUuid}/network-modifications/{networkModificationUuid}", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Get a network modification")
    @PreAuthorize("@authorizationService.canRead(#compositeModificationUuid)")
    public ResponseEntity<String> getNetworkModification(
            @PathVariable("compositeModificationUuid") UUID compositeModificationUuid,
            @PathVariable("networkModificationUuid") UUID networkModificationUuid) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(exploreService.getNetworkModification(networkModificationUuid));
    }

    @PutMapping(value = "/explore/composite-modifications/{compositeModificationUuid}/network-modifications/{networkModificationUuid}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Update a network modification")
    @PreAuthorize("@authorizationService.canWrite(#compositeModificationUuid)")
    public ResponseEntity<Void> updateNetworkModification(
            @PathVariable("compositeModificationUuid") UUID compositeModificationUuid,
            @PathVariable("networkModificationUuid") UUID networkModificationUuid,
            @RequestBody String modificationInfos) {
        exploreService.updateNetworkModification(networkModificationUuid, modificationInfos);
        return ResponseEntity.ok().build();
    }

    @PutMapping(value = "/explore/filters/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Modify a filter")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The filter has been successfully modified")})
    @PreAuthorize("@authorizationService.canWrite(#id)")
    public ResponseEntity<Void> changeFilter(@PathVariable UUID id,
                                             @RequestBody String filter,
                                             @RequestParam("name") String name,
                                             @RequestParam("description") String description) {
        exploreService.updateFilter(id, filter, name, description);
        return ResponseEntity.ok().build();
    }

    @PutMapping(value = "/explore/contingency-lists/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Modify a contingency list")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The contingency list have been modified successfully")})
    @PreAuthorize("@authorizationService.canWrite(#id)")
    public ResponseEntity<Void> updateContingencyList(
            @PathVariable UUID id,
            @RequestParam(name = "name") String name,
            @RequestParam(name = QUERY_PARAM_DESCRIPTION) String description,
            @RequestParam(name = "contingencyListType") ContingencyListType contingencyListType,
            @RequestBody String content) {
        exploreService.updateContingencyList(id, content, name, description, contingencyListType);
        return ResponseEntity.ok().build();
    }

    @PostMapping(value = "/explore/parameters", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "create parameters")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "parameters creation request delegated to corresponding server")})
    @PreAuthorize("@authorizationService.canWrite(#parentDirectoryUuid)")
    public ResponseEntity<UUID> createParameters(@RequestBody String parameters,
                                             @RequestParam("name") String parametersName,
                                             @RequestParam(name = QUERY_PARAM_TYPE) ParametersType parametersType,
                                             @RequestParam(QUERY_PARAM_DESCRIPTION) String description,
                                             @RequestParam(QUERY_PARAM_PARENT_DIRECTORY_ID) UUID parentDirectoryUuid) {
        return ResponseEntity.ok().body(exploreService.createParameters(parameters, parametersType, parametersName, description, parentDirectoryUuid));
    }

    @GetMapping(value = "/explore/parameters/{parameterUuid}", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Get parameters")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The parameters")})
    @PreAuthorize("@authorizationService.canRead(#parameterUuid)")
    public ResponseEntity<String> getParameters(@PathVariable("parameterUuid") UUID parameterUuid,
                                                @RequestParam(name = QUERY_PARAM_TYPE) ParametersType parametersType) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(exploreService.getParameters(parameterUuid, parametersType));
    }

    @PostMapping(value = "/explore/diagram-config", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "create diagram config")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "diagram config creation request delegated to corresponding server")})
    @PreAuthorize("@authorizationService.canWrite(#parentDirectoryUuid)")
    public ResponseEntity<UUID> createDiagramConfig(@RequestBody String diagramConfig,
                                                    @RequestParam("name") String diagramConfigName,
                                                    @RequestParam(QUERY_PARAM_DESCRIPTION) String description,
                                                    @RequestParam(QUERY_PARAM_PARENT_DIRECTORY_ID) UUID parentDirectoryUuid) {
        return ResponseEntity.ok().body(exploreService.createDiagramConfig(diagramConfig, diagramConfigName, description, parentDirectoryUuid));
    }

    @GetMapping(value = "/explore/diagram-config/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Get a diagram config")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The diagram config")})
    @PreAuthorize("@authorizationService.canRead(#id)")
    public ResponseEntity<String> getDiagramConfig(@PathVariable("id") UUID id) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(exploreService.getDiagramConfig(id));
    }

    @PostMapping(value = "/explore/diagram-config/{id}/duplicate")
    @Operation(summary = "Duplicate a diagram config")
    @ApiResponses(value = {@ApiResponse(responseCode = "201", description = "diagram config has been successfully duplicated")})
    @PreAuthorize("@authorizationService.canDuplicateTo(#sourceId, #targetDirectoryId)")
    public ResponseEntity<UUID> duplicateDiagramConfig(@PathVariable("id") UUID sourceId,
                                                           @RequestParam(name = QUERY_PARAM_PARENT_DIRECTORY_ID, required = false) UUID targetDirectoryId) {
        return ResponseEntity.ok().body(exploreService.duplicateDiagramConfig(sourceId, targetDirectoryId));
    }

    @PutMapping(value = "/explore/diagram-config/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Modify a diagram config")
    @ApiResponses(value = {@ApiResponse(responseCode = "204", description = "Diagram config has been successfully modified")})
    @PreAuthorize("@authorizationService.canWrite(#id)")
    public ResponseEntity<Void> updateDiagramConfig(@PathVariable UUID id,
                                                    @RequestBody String diagramConfig,
                                                    @RequestParam(QUERY_PARAM_NAME) String name,
                                                    @RequestParam(QUERY_PARAM_DESCRIPTION) String description) {
        exploreService.updateDiagramConfig(id, diagramConfig, name, description);
        return ResponseEntity.noContent().build();
    }

    @PutMapping(value = "/explore/parameters/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Modify parameters")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "parameters have been successfully modified")})
    @PreAuthorize("@authorizationService.canWrite(#id)")
    public ResponseEntity<Void> updateParameters(@PathVariable UUID id,
                                             @RequestBody String parameters,
                                             @RequestParam(name = QUERY_PARAM_TYPE, defaultValue = "") ParametersType parametersType,
                                             @RequestParam(QUERY_PARAM_NAME) String name,
                                             @RequestParam(QUERY_PARAM_DESCRIPTION) String description) {
        exploreService.updateParameters(id, parameters, parametersType, name, description);
        return ResponseEntity.ok().build();
    }

    @PostMapping(value = "/explore/parameters/{id}/duplicate")
    @Operation(summary = "Duplicate parameters")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "parameters have been successfully duplicated")})
    @PreAuthorize("@authorizationService.canDuplicateTo(#parametersId, #targetDirectoryId)")
    public ResponseEntity<UUID> duplicateParameters(@PathVariable("id") UUID parametersId,
                                                    @RequestParam(name = QUERY_PARAM_PARENT_DIRECTORY_ID, required = false) UUID targetDirectoryId,
                                                    @RequestParam(name = QUERY_PARAM_TYPE) ParametersType parametersType) {
        return ResponseEntity.ok().body(exploreService.duplicateParameters(parametersId, targetDirectoryId, parametersType));
    }

    @PostMapping(value = "/explore/spreadsheet-configs", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Create a spreadsheet configuration")
    @ApiResponses(value = {@ApiResponse(responseCode = "201", description = "Spreadsheet config created")})
    @PreAuthorize("@authorizationService.canWrite(#parentDirectoryUuid)")
    public ResponseEntity<UUID> createSpreadsheetConfig(@RequestBody String spreadsheetConfigDto,
                                                        @RequestParam("name") String configName,
                                                        @RequestParam(QUERY_PARAM_DESCRIPTION) String description,
                                                        @RequestParam(QUERY_PARAM_PARENT_DIRECTORY_ID) UUID parentDirectoryUuid) {
        return ResponseEntity.status(HttpStatus.CREATED).body(exploreService.createSpreadsheetConfig(spreadsheetConfigDto, configName, description, parentDirectoryUuid));
    }

    @PostMapping(value = "/explore/spreadsheet-config-collections", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Create a spreadsheet configuration collection")
    @ApiResponses(value = {@ApiResponse(responseCode = "201", description = "Spreadsheet config collection created")})
    @PreAuthorize("@authorizationService.canWrite(#parentDirectoryUuid)")
    public ResponseEntity<UUID> createSpreadsheetConfigCollection(@RequestBody String spreadsheetConfigCollectionDto,
                                                                  @RequestParam("name") String collectionName,
                                                                  @RequestParam(QUERY_PARAM_DESCRIPTION) String description,
                                                                  @RequestParam(QUERY_PARAM_PARENT_DIRECTORY_ID) UUID parentDirectoryUuid) {
        return ResponseEntity.status(HttpStatus.CREATED).body(exploreService.createSpreadsheetConfigCollection(spreadsheetConfigCollectionDto, collectionName, description, parentDirectoryUuid));
    }

    @PostMapping(value = "/explore/spreadsheet-config-collections/merge", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Create a new spreadsheet configuration collection duplicating and merging a list of existing configurations")
    @ApiResponses(value = {@ApiResponse(responseCode = "201", description = "Spreadsheet config collection created")})
    @PreAuthorize("@authorizationService.canDuplicateTo(#configUuids, #parentDirectoryUuid)")
    public ResponseEntity<UUID> createSpreadsheetConfigCollectionFromConfigIds(@RequestBody List<UUID> configUuids,
                                                                               @RequestParam("name") String collectionName,
                                                                               @RequestParam(QUERY_PARAM_DESCRIPTION) String description,
                                                                               @RequestParam(QUERY_PARAM_PARENT_DIRECTORY_ID) UUID parentDirectoryUuid) {
        return ResponseEntity.status(HttpStatus.CREATED).body(exploreService.createSpreadsheetConfigCollectionFromConfigIds(configUuids, collectionName, description, parentDirectoryUuid));
    }

    @PutMapping(value = "/explore/spreadsheet-configs/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Modify a spreadsheet configuration")
    @ApiResponses(value = {@ApiResponse(responseCode = "204", description = "Spreadsheet config has been successfully modified")})
    @PreAuthorize("@authorizationService.canWrite(#id)")
    public ResponseEntity<Void> updateSpreadsheetConfig(@PathVariable UUID id,
                                                        @RequestBody String spreadsheetConfigDto,
                                                        @RequestParam(QUERY_PARAM_NAME) String name,
                                                        @RequestParam(QUERY_PARAM_DESCRIPTION) String description) {
        exploreService.updateSpreadsheetConfig(id, spreadsheetConfigDto, name, description);
        return ResponseEntity.noContent().build();
    }

    @PutMapping(value = "/explore/spreadsheet-config-collections/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Modify a spreadsheet configuration collection")
    @ApiResponses(value = {@ApiResponse(responseCode = "204", description = "Spreadsheet config collection has been successfully modified")})
    @PreAuthorize("@authorizationService.canWrite(#id)")
    public ResponseEntity<Void> updateSpreadsheetConfigCollection(@PathVariable UUID id,
                                                        @RequestBody String spreadsheetConfigCollectionDto,
                                                        @RequestParam(QUERY_PARAM_NAME) String name,
                                                        @RequestParam(QUERY_PARAM_DESCRIPTION) String description) {
        exploreService.updateSpreadsheetConfigCollection(id, spreadsheetConfigCollectionDto, name, description);
        return ResponseEntity.noContent().build();
    }

    @PutMapping(value = "/explore/spreadsheet-config-collections/{id}/spreadsheet-configs/replace-all", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Replace all spreadsheet configurations in a collection")
    @ApiResponses(value = {@ApiResponse(responseCode = "204", description = "Spreadsheet config collection has been successfully modified")})
    @PreAuthorize("@authorizationService.canWrite(#id) && @authorizationService.canRead(#configUuids)")
    public ResponseEntity<Void> replaceAllSpreadsheetConfigsInCollection(@PathVariable UUID id,
                                                                        @RequestBody List<UUID> configUuids,
                                                                        @RequestParam(QUERY_PARAM_NAME) String name,
                                                                        @RequestParam(QUERY_PARAM_DESCRIPTION) String description) {
        exploreService.replaceAllSpreadsheetConfigsInCollection(id, configUuids, name, description);
        return ResponseEntity.noContent().build();
    }

    @PostMapping(value = "/explore/spreadsheet-configs/{id}/duplicate")
    @Operation(summary = "Duplicate a spreadsheet configuration")
    @ApiResponses(value = {@ApiResponse(responseCode = "201", description = "Spreadsheet config has been successfully duplicated")})
    @PreAuthorize("@authorizationService.canDuplicateTo(#sourceId, #targetDirectoryId)")
    public ResponseEntity<UUID> duplicateSpreadsheetConfig(@PathVariable("id") UUID sourceId,
                                                           @RequestParam(name = QUERY_PARAM_PARENT_DIRECTORY_ID, required = false) UUID targetDirectoryId) {
        return ResponseEntity.status(HttpStatus.CREATED).body(exploreService.duplicateSpreadsheetConfig(sourceId, targetDirectoryId));
    }

    @PostMapping(value = "/explore/workspaces", params = "workspaceId")
    @Operation(summary = "Create a workspace by duplicating an existing workspace")
    @ApiResponses(value = {@ApiResponse(responseCode = "201", description = "Workspace created")})
    @PreAuthorize("@authorizationService.canDuplicateTo(#workspaceId, #parentDirectoryUuid)")
    public ResponseEntity<UUID> createWorkspace(@RequestParam("workspaceId") UUID workspaceId,
                                                @RequestParam("name") String workspaceName,
                                                @RequestParam(QUERY_PARAM_DESCRIPTION) String description,
                                                @RequestParam(QUERY_PARAM_PARENT_DIRECTORY_ID) UUID parentDirectoryUuid) {
        return ResponseEntity.status(HttpStatus.CREATED).body(exploreService.createWorkspace(workspaceId, workspaceName, description, parentDirectoryUuid));
    }

    @PutMapping(value = "/explore/workspaces/{id}", params = "workspaceId")
    @Operation(summary = "Replace a workspace with another workspace")
    @ApiResponses(value = {@ApiResponse(responseCode = "204", description = "Workspace has been successfully replaced")})
    @PreAuthorize("@authorizationService.canWrite(#id) && @authorizationService.canRead(#workspaceId)")
    public ResponseEntity<Void> replaceWorkspace(@PathVariable UUID id,
                                                 @RequestParam("workspaceId") UUID workspaceId,
                                                 @RequestParam(QUERY_PARAM_NAME) String name,
                                                 @RequestParam(QUERY_PARAM_DESCRIPTION) String description) {
        exploreService.replaceWorkspace(id, workspaceId, name, description);
        return ResponseEntity.noContent().build();
    }

    @GetMapping(value = "/explore/workspaces/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Get a workspace with the content of its NAD configs and of their filters")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The self-contained workspace")})
    @PreAuthorize("@authorizationService.canRead(#id)")
    public ResponseEntity<WorkspaceInfos> getWorkspace(@PathVariable("id") UUID id) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(workspaceImportExportService.exportWorkspace(id));
    }

    @PostMapping(value = "/explore/workspaces", params = "!workspaceId", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Create a workspace from its content, creating again its filters that no longer exist")
    @ApiResponses(value = {@ApiResponse(responseCode = "201", description = "Workspace created"),
        @ApiResponse(responseCode = "400", description = "Invalid workspace")})
    @PreAuthorize("@authorizationService.canWrite(#parentDirectoryUuid)")
    public ResponseEntity<UUID> createWorkspace(@RequestBody WorkspaceInfos workspace,
                                                @RequestParam(QUERY_PARAM_NAME) String name,
                                                @RequestParam(QUERY_PARAM_DESCRIPTION) String description,
                                                @RequestParam(QUERY_PARAM_PARENT_DIRECTORY_ID) UUID parentDirectoryUuid) {
        return ResponseEntity.status(HttpStatus.CREATED).body(workspaceImportExportService.importWorkspace(workspace, name, description, parentDirectoryUuid));
    }

    @PostMapping(value = "/explore/workspaces/{id}/duplicate")
    @Operation(summary = "Duplicate a workspace")
    @ApiResponses(value = {@ApiResponse(responseCode = "201", description = "Workspace has been successfully duplicated")})
    @PreAuthorize("@authorizationService.canDuplicateTo(#sourceId, #targetDirectoryId)")
    public ResponseEntity<UUID> duplicateWorkspace(@PathVariable("id") UUID sourceId,
                                                   @RequestParam(name = QUERY_PARAM_PARENT_DIRECTORY_ID, required = false) UUID targetDirectoryId) {
        return ResponseEntity.status(HttpStatus.CREATED).body(exploreService.duplicateWorkspace(sourceId, targetDirectoryId));
    }

    @PostMapping(value = "/explore/spreadsheet-config-collections/{id}/duplicate")
    @Operation(summary = "Duplicate a spreadsheet configuration collection")
    @ApiResponses(value = {@ApiResponse(responseCode = "201", description = "Spreadsheet config collection has been successfully duplicated")})
    @PreAuthorize("@authorizationService.canDuplicateTo(#sourceId, #targetDirectoryId)")
    public ResponseEntity<UUID> duplicateSpreadsheetConfigCollection(@PathVariable("id") UUID sourceId,
                                                           @RequestParam(name = QUERY_PARAM_PARENT_DIRECTORY_ID, required = false) UUID targetDirectoryId) {
        return ResponseEntity.status(HttpStatus.CREATED).body(exploreService.duplicateSpreadsheetConfigCollection(sourceId, targetDirectoryId));
    }

    @PostMapping(value = "/explore/composite-modifications")
    @Operation(summary = "Create composite modification element from existing network modifications")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "Modifications have been created and composite modification element created in the directory")})
    @PreAuthorize("@authorizationService.canWrite(#parentDirectoryUuid)")
    public ResponseEntity<UUID> createCompositeModification(@RequestBody List<UUID> modificationAttributes,
                                                            @RequestParam(QUERY_PARAM_NAME) String name,
                                                            @RequestParam(QUERY_PARAM_DESCRIPTION) String description,
                                                            @RequestParam(QUERY_PARAM_PARENT_DIRECTORY_ID) UUID parentDirectoryUuid,
                                                            @Parameter(description = "Root network tags of the study the modifications come from")
                                                            @RequestParam(QUERY_PARAM_ROOT_NETWORK_TAGS) List<String> rootNetworkTags) {
        return ResponseEntity.ok().body(exploreService.createCompositeModification(modificationAttributes, name, description, parentDirectoryUuid, rootNetworkTags));
    }

    @PutMapping(value = "/explore/composite-modifications/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Modify a composite modification")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The composite modification has been modified successfully")})
    @PreAuthorize("@authorizationService.canWrite(#id)")
    public ResponseEntity<Void> replaceCompositeNetworkModification(@PathVariable UUID id,
                                                                    @RequestBody List<UUID> modificationUuids,
                                                                    @RequestParam(QUERY_PARAM_NAME) String name,
                                                                    @RequestParam(QUERY_PARAM_DESCRIPTION) String description) {
        exploreService.replaceCompositeModification(id, modificationUuids, name, description);
        return ResponseEntity.ok().build();
    }

    @PutMapping(value = "/explore/composite-modifications/{compositeId}/network-modifications/activation", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Update the activation of a composite modification")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The activation has been updated")})
    @PreAuthorize("@authorizationService.canWrite(#compositeId)")
    public ResponseEntity<Void> updateCompositeModificationActivation(@PathVariable UUID compositeId,
                                                                      @RequestBody List<UUID> childrenModificationUuids,
                                                                      @RequestParam("active") boolean active) {
        exploreService.updateCompositeModificationActivation(compositeId, childrenModificationUuids, active);
        return ResponseEntity.ok().build();
    }

    @PutMapping(value = "/explore/composite-modifications/{compositeId}/network-modifications/root-network-applicability", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Update the applicability on a root network of network modifications of a composite modification")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The applicability has been updated")})
    @PreAuthorize("@authorizationService.canWrite(#compositeId)")
    public ResponseEntity<Void> updateCompositeModificationApplicability(@PathVariable UUID compositeId,
                                                                         @RequestBody List<UUID> childrenModificationUuids,
                                                                         @RequestParam("rootNetworkTag") String rootNetworkTag,
                                                                         @RequestParam("applicable") boolean applicable) {
        exploreService.updateCompositeModificationApplicability(compositeId, childrenModificationUuids, rootNetworkTag, applicable);
        return ResponseEntity.ok().build();
    }

    @DeleteMapping(value = "/explore/composite-modifications/{compositeId}/root-network-tags")
    @Operation(summary = "Delete unused root network tags from a composite modification")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "The root network tags have been deleted"),
        @ApiResponse(responseCode = "409", description = "A study still uses the composite modification with one of the root network tags"),
    })
    @PreAuthorize("@authorizationService.canWrite(#compositeId)")
    public ResponseEntity<Void> deleteCompositeModificationRootNetworkTags(@PathVariable UUID compositeId,
                                                                           @RequestParam("rootNetworkTags") List<String> rootNetworkTags) {
        exploreService.deleteCompositeModificationRootNetworkTags(compositeId, rootNetworkTags);
        return ResponseEntity.ok().build();
    }

    @PostMapping(value = "/explore/composite-modifications/{id}/duplicate")
    @Operation(summary = "duplicate modification element")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "Composite modification has been duplicated and corresponding element created in the directory")})
    @PreAuthorize("@authorizationService.canDuplicateTo(#networkModificationId, #targetDirectoryId)")
    public ResponseEntity<UUID> duplicateCompositeNetworkModification(@PathVariable("id") UUID networkModificationId,
                                                                      @RequestParam(name = QUERY_PARAM_PARENT_DIRECTORY_ID, required = false) UUID targetDirectoryId) {
        return ResponseEntity.ok().body(exploreService.duplicateCompositeModification(networkModificationId, targetDirectoryId));
    }

    @PostMapping(value = "/explore/studies/{studyUuid}/nodes/{nodeUuid}/network-modifications/{modificationUuid}/share")
    @Operation(summary = "Move a composite modification from the node into a directory, replacing it by a reference to it")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The composite modification has been shared.")})
    @PreAuthorize("@authorizationService.canWrite(#parentDirectoryUuid)")
    public ResponseEntity<Void> shareCompositeModification(@PathVariable("studyUuid") UUID studyUuid,
                                                           @PathVariable("nodeUuid") UUID nodeUuid,
                                                           @PathVariable("modificationUuid") UUID modificationUuid,
                                                           @RequestParam(QUERY_PARAM_NAME) String name,
                                                           @RequestParam(value = QUERY_PARAM_DESCRIPTION, required = false) String description,
                                                           @RequestParam(QUERY_PARAM_PARENT_DIRECTORY_ID) UUID parentDirectoryUuid) {
        exploreService.shareNetworkModification(studyUuid, nodeUuid, modificationUuid, name, description, parentDirectoryUuid);
        return ResponseEntity.ok().build();
    }

    /**
     * @param type if this is precised, performances will be better because the type won't be fetched from the database
     */
    @PutMapping(value = "/explore/elements/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Modify an element")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The element has been modified successfully")})
    @PreAuthorize("@authorizationService.canWrite(#id)")
    public ResponseEntity<Void> updateElement(
            @PathVariable UUID id,
            @RequestParam(value = QUERY_PARAM_TYPE, required = false) String type,
            @RequestBody ElementAttributes elementAttributes) {
        // TODO do type required
        exploreService.updateElement(id, elementAttributes, type);
        return ResponseEntity.ok().build();
    }

    @PutMapping(value = "/explore/elements", params = "targetDirectoryUuid")
    @Operation(summary = "Move elements within directory tree")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Elements was successfully updated"),
        @ApiResponse(responseCode = "404", description = "The elements or the targeted directory was not found"),
        @ApiResponse(responseCode = "403", description = "Not authorized execute this update")
    })
    @PreAuthorize("@authorizationService.canMoveTo(#elementsUuids, #targetDirectoryUuid)")
    public ResponseEntity<Void> moveElementsDirectory(
            @RequestParam UUID targetDirectoryUuid,
            @RequestBody List<UUID> elementsUuids) {
        exploreService.moveElementsDirectory(elementsUuids, targetDirectoryUuid);
        return ResponseEntity.ok().build();
    }

    @GetMapping(value = "/explore/elements/users-identities", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "get users identities from the elements ids given as parameters")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "The users identities"),
    })
    @PreAuthorize("@authorizationService.canRead(#ids)")
    public ResponseEntity<String> getUsersIdentities(@RequestParam("ids") List<UUID> ids) {
        String usersIdentities = exploreService.getUsersIdentities(ids);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(usersIdentities);
    }

    @GetMapping(value = "/explore/directories/root-directories", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Get root directories")
    @ApiResponses(@ApiResponse(responseCode = "200", description = "The root directories"))
    @PreAuthorize("true")
    public ResponseEntity<String> getRootDirectories(@RequestParam(value = "elementTypes", required = false, defaultValue = "") List<String> types) {
        return ResponseEntity.ok().body(directoryRestService.getRootDirectories(types));
    }

    @RequestMapping(value = "explore/directories/root-directories", method = RequestMethod.HEAD)
    @Operation(summary = "Get if a root directory of this name exists")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "The root directory exists"),
        @ApiResponse(responseCode = "204", description = "The root directory doesn't exist"),
    })
    @PreAuthorize("true")
    public ResponseEntity<Void> rootDirectoryExists(@RequestParam("directoryName") String directoryName) {
        return ResponseEntity.status(directoryRestService.rootDirectoryExists(directoryName)).contentType(MediaType.APPLICATION_JSON).build();
    }

    @PostMapping(value = "/explore/directories/root-directories", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Create root directory")
    @ApiResponses(@ApiResponse(responseCode = "200", description = "The created root directory"))
    @PreAuthorize("true")
    public ResponseEntity<String> createRootDirectory(@RequestBody String rootDirectoryAttributes) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(directoryRestService.createRootDirectory(rootDirectoryAttributes));
    }

    @GetMapping(value = "/explore/directories/{directoryUuid}/elements", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Get directory elements")
    @ApiResponses(@ApiResponse(responseCode = "200", description = "List directory's elements"))
    @PreAuthorize("@authorizationService.canRead(#directoryUuid)")
    public ResponseEntity<List<ElementAttributes>> getDirectoryElements(@PathVariable("directoryUuid") UUID directoryUuid,
                                                       @RequestParam(value = "elementTypes", required = false, defaultValue = "") List<String> types,
                                                       @RequestParam(value = "recursive", required = false, defaultValue = "false") Boolean recursive) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(exploreService.getDirectoryElements(directoryUuid, types, recursive));
    }

    @PostMapping(value = "/explore/directories/{directoryUuid}/directories", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Create a subdirectory")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The created directory"),
        @ApiResponse(responseCode = "409", description = "A directory with the same name already exists in the directory")})
    @PreAuthorize("@authorizationService.canWrite(#directoryUuid)")
    public ResponseEntity<ElementAttributes> createDirectory(@PathVariable("directoryUuid") UUID directoryUuid,
                                                             @RequestBody ElementAttributes elementAttributes) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(directoryRestService.createElement(elementAttributes, directoryUuid));
    }

    @GetMapping(value = "/explore/directories/elements/{elementUuid}/path", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Get path of element")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "List info of an element and its parents in order to get its path"),
        @ApiResponse(responseCode = "403", description = "Access forbidden for the element"),
        @ApiResponse(responseCode = "404", description = "The searched element was not found")})
    @PreAuthorize("@authorizationService.canRead(#elementUuid)")
    public ResponseEntity<String> getPath(@PathVariable("elementUuid") UUID elementUuid) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(directoryRestService.getPath(elementUuid));
    }

    @RequestMapping(method = RequestMethod.HEAD, value = "/explore/elements/checkName")
    @Operation(summary = "Check if an element with this name and this type already exists in a directory",
        description = "The directory is either the given directoryUuid, or the parent directory of the given elementUuid (directoryUuid takes precedence). "
            + "When elementUuid is given, this element is excluded from the check (renaming case).")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The element exists"),
        @ApiResponse(responseCode = "204", description = "The element doesn't exist"),
        @ApiResponse(responseCode = "400", description = "Neither elementUuid nor directoryUuid is given"),
        @ApiResponse(responseCode = "404", description = "The parent directory of the element was not found")})
    @PreAuthorize("true")
    public ResponseEntity<Void> elementExists(@RequestParam(value = "elementUuid", required = false) UUID elementUuid,
                                              @RequestParam(value = "directoryUuid", required = false) UUID directoryUuid,
                                              @RequestParam(name = "elementName") String elementName,
                                              @RequestParam(name = "elementType") String elementType) {
        if (elementUuid == null && directoryUuid == null) {
            return ResponseEntity.badRequest().build();
        }
        UUID parentDirectoryUuid = directoryUuid != null ? directoryUuid : directoryRestService.getParentDirectoryUuid(elementUuid);
        if (parentDirectoryUuid == null) {
            return ResponseEntity.notFound().build();
        }
        return exploreService.doesElementNameAlreadyExists(elementName, parentDirectoryUuid, elementType, elementUuid)
            ? ResponseEntity.ok().build()
            : ResponseEntity.noContent().build();
    }

    @GetMapping(value = "/explore/directories/{directoryUuid}/{elementName}/newNameCandidate")
    @Operation(summary = "Get a free name in directory based on the one given and it's type")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "If the element exists or not")})
    @PreAuthorize("@authorizationService.canRead(#directoryUuid)")
    public ResponseEntity<String> elementNameCandidate(@PathVariable("directoryUuid") UUID directoryUuid,
                                                       @PathVariable("elementName") String elementName,
                                                       @RequestParam("type") String type) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON)
                .body(exploreService.getNameCandidate(
                        directoryUuid,
                        elementName,
                        DirectoryElementType.valueOf(type)
                ));
    }

    @GetMapping(value = "/explore/directories/elements/indexation-infos", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Search elements in elasticsearch")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "List of elements found")})
    @PreAuthorize("true")
    public ResponseEntity<String> searchElements(
            @Parameter(description = "User input") @RequestParam(value = "userInput") String userInput,
            @Parameter(description = "Current directory UUID") @RequestParam(value = "directoryUuid", required = false, defaultValue = "") String directoryUuid) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON)
                .body(directoryRestService.searchElements(userInput, directoryUuid));
    }

    @GetMapping(value = "/explore/elements/{elementUuid}")
    @Operation(summary = "Check if user has a given right on a directory, or a single element by checking its parent")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "The user has the right on the element"),
        @ApiResponse(responseCode = "204", description = "The user has not the right on the element"),
    })
    @PreAuthorize("true")
    public ResponseEntity<Void> hasRight(@PathVariable("elementUuid") UUID elementUuid,
                                         @RequestParam(name = "permission") PermissionType permission) {
        directoryRestService.checkPermission(List.of(elementUuid), null, permission);
        return ResponseEntity.ok().build();
    }

    @PreAuthorize("true")
    @GetMapping(value = "/explore/elements/permissions", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Get the permission the user holds on each of the given elements, "
                         + "a directory being read on itself and any other element on its parent directory")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "The strongest permission held on each element, "
                                                             + "the ones held no permission at all on and the unknown ones being left out"),
    })
    public ResponseEntity<Map<UUID, PermissionType>> getElementsPermissions(@RequestParam("ids") List<UUID> elementUuids) {
        return ResponseEntity.ok().body(directoryRestService.getElementsPermissions(elementUuids));
    }

    @GetMapping(value = "/explore/elements/{elementUuid}/referencing-element-infos", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Get the elements using the given shared element")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "The infos of the elements using the shared element"),
        @ApiResponse(responseCode = "404", description = "The shared element was not found"),
    })
    @PreAuthorize("@authorizationService.canRead(#elementUuid)")
    public ResponseEntity<List<ReferencingElementInfos>> getReferencingElementInfos(@PathVariable("elementUuid") UUID elementUuid) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON)
                .body(exploreService.getReferencingElementInfos(elementUuid));
    }

    @GetMapping(value = "/explore/composite-modifications/{compositeId}/root-network-tags/study-count", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "For each root network tag, count the studies using the given composite modification")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Number of studies using the composite modification by root network tag"),
        @ApiResponse(responseCode = "404", description = "The composite modification was not found"),
    })
    @PreAuthorize("@authorizationService.canRead(#compositeId)")
    public ResponseEntity<Map<String, Long>> getCompositeModificationApplicabilityInfos(@PathVariable UUID compositeId) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON)
                .body(exploreService.countStudiesByTagFromSharedComposite(compositeId));
    }

    @GetMapping(value = "/explore/directories/{directoryUuid}/permissions", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Get permissions for a directory")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "The permissions for the directory"),
        @ApiResponse(responseCode = "403", description = "Not authorized to view permissions for this directory"),
        @ApiResponse(responseCode = "404", description = "The directory was not found")
    })
    @PreAuthorize("@authorizationService.canRead(#directoryUuid)")
    public ResponseEntity<List<PermissionDTO>> getDirectoryPermissions(@PathVariable("directoryUuid") UUID directoryUuid) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON)
                .body(directoryRestService.getDirectoryPermissions(directoryUuid));
    }

    @PutMapping(value = "/explore/directories/{directoryUuid}/permissions", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Set permissions for a directory")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Permissions were successfully updated"),
        @ApiResponse(responseCode = "403", description = "Not authorized to update permissions for this directory"),
        @ApiResponse(responseCode = "404", description = "The directory was not found")
    })
    @PreAuthorize("@authorizationService.canManage(#directoryUuid)")
    public ResponseEntity<Void> setDirectoryPermissions(@PathVariable("directoryUuid") UUID directoryUuid,
                                                        @RequestBody List<PermissionDTO> permissions) {
        directoryRestService.setDirectoryPermissions(directoryUuid, permissions);
        return ResponseEntity.ok().build();
    }

    @PostMapping(value = "/explore/process-configs")
    @Operation(summary = "Create a process config")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "Process config has been successfully created")})
    @PreAuthorize("@authorizationService.canWrite(#parentDirectoryId)")
    public ResponseEntity<UUID> createProcessConfig(@RequestParam(QUERY_PARAM_NAME) String name,
                                                    @RequestParam(QUERY_PARAM_DESCRIPTION) String description,
                                                    @RequestParam(QUERY_PARAM_PARENT_DIRECTORY_ID) UUID parentDirectoryId,
                                                    @RequestBody(required = false) String processConfig) {
        return ResponseEntity.ok().body(exploreService.createProcessConfig(name, processConfig, description, parentDirectoryId));
    }

    @GetMapping(value = "/explore/process-configs/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Get a process config")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The process config")})
    @PreAuthorize("@authorizationService.canRead(#id)")
    public ResponseEntity<String> getProcessConfig(@PathVariable UUID id) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(exploreService.getProcessConfig(id));
    }

    @PutMapping(value = "/explore/process-configs/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Modify a process config")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "Process config has been successfully modified")})
    @PreAuthorize("@authorizationService.canWrite(#id)")
    public ResponseEntity<Void> updateProcessConfig(@PathVariable UUID id,
                                                    @RequestParam(QUERY_PARAM_NAME) String name,
                                                    @RequestParam(QUERY_PARAM_DESCRIPTION) String description,
                                                    @RequestBody(required = false) String processConfig) {
        exploreService.updateProcessConfig(id, name, processConfig, description);
        return ResponseEntity.ok().build();
    }

    @PostMapping(value = "/explore/process-configs/{id}/duplicate")
    @Operation(summary = "Duplicate a process config")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "Process config has been successfully created")})
    @PreAuthorize("@authorizationService.canDuplicateTo(#id, #targetDirectoryId)")
    public ResponseEntity<UUID> duplicateProcessConfig(@PathVariable("id") UUID id,
                                                       @RequestParam(name = QUERY_PARAM_PARENT_DIRECTORY_ID, required = false) UUID targetDirectoryId) {
        return ResponseEntity.ok().body(exploreService.duplicateProcessConfig(id, targetDirectoryId));
    }

    @PostMapping(value = "/explore/dynamic-mappings", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Create a dynamic mapping")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "Dynamic mapping has been successfully created")})
    @PreAuthorize("@authorizationService.canWrite(#parentDirectoryId)")
    public ResponseEntity<UUID> createDynamicMapping(@RequestParam(QUERY_PARAM_NAME) String name,
                                                    @RequestParam(QUERY_PARAM_DESCRIPTION) String description,
                                                    @RequestParam(QUERY_PARAM_PARENT_DIRECTORY_ID) UUID parentDirectoryId,
                                                    @RequestBody(required = false) String dynamicMapping) {
        UUID newDynamicMappingUuid = exploreService.createDynamicMapping(name, dynamicMapping, description, parentDirectoryId);
        return ResponseEntity.ofNullable(newDynamicMappingUuid);
    }

    @PutMapping(value = "/explore/dynamic-mappings/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Modify a dynamic mapping")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "Dynamic mapping has been successfully modified")})
    @PreAuthorize("@authorizationService.canWrite(#id)")
    public ResponseEntity<Void> updateDynamicMapping(@PathVariable UUID id,
                                                    @RequestParam(QUERY_PARAM_NAME) String name,
                                                    @RequestParam(QUERY_PARAM_DESCRIPTION) String description,
                                                    @RequestBody(required = false) String dynamicMapping) {
        exploreService.updateDynamicMapping(id, name, dynamicMapping, description);
        return ResponseEntity.ok().build();
    }

    @PostMapping(value = "/explore/dynamic-mappings/{id}/duplicate")
    @Operation(summary = "Duplicate a dynamic mapping")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "Dynamic mapping has been successfully duplicated")})
    @PreAuthorize("@authorizationService.canDuplicateTo(#id, #targetDirectoryId)")
    public ResponseEntity<UUID> duplicateDynamicMapping(@PathVariable("id") UUID id,
                                                       @RequestParam(name = QUERY_PARAM_PARENT_DIRECTORY_ID, required = false) UUID targetDirectoryId) {
        UUID newDynamicMappingUuid = exploreService.duplicateDynamicMapping(id, targetDirectoryId);
        return ResponseEntity.ofNullable(newDynamicMappingUuid);
    }

    @PostMapping(value = "/explore/studies/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Import a study from an archive")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "Study import finished")})
    @PreAuthorize("@authorizationService.canWrite(#parentDirectoryUuid)")
    public ResponseEntity<UUID> importStudy(@RequestParam(QUERY_PARAM_STUDY_NAME) String studyName,
                                            @RequestPart(QUERY_PARAM_ARCHIVE_FILE) MultipartFile archiveFile,
                                            @RequestParam(QUERY_PARAM_DESCRIPTION) String description,
                                            @RequestParam(QUERY_PARAM_PARENT_DIRECTORY_ID) UUID parentDirectoryUuid) {
        exploreService.assertCanCreateCase();
        return ResponseEntity.ok().body(studyImportService.importStudy(archiveFile, studyName, description, parentDirectoryUuid));
    }

    @PostMapping(value = "/explore/studies/{studyId}/unload")
    @Operation(summary = "Unload a study")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "Study has been successfully unloaded")})
    @PreAuthorize("@authorizationService.canWrite(#studyId)")
    public ResponseEntity<Void> unloadStudy(@PathVariable("studyId") UUID studyId) {
        exploreService.unloadStudy(studyId);
        return ResponseEntity.ok().build();
    }
}
