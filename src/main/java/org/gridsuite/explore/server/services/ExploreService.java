/**
 * Copyright (c) 2021, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.explore.server.services;

import com.powsybl.ws.commons.security.PermissionType;
import jakarta.annotation.Nullable;
import lombok.NonNull;
import org.apache.commons.lang3.StringUtils;
import org.gridsuite.explore.server.dto.*;
import org.gridsuite.explore.server.dto.elasticsearch.DirectoryElementInfos;
import org.gridsuite.explore.server.elasticsearch.DirectoryElementInfosRepository;
import org.gridsuite.explore.server.error.ExploreException;
import org.gridsuite.explore.server.services.cases.CaseRestService;
import org.gridsuite.explore.server.services.contingency.ContingencyListRestService;
import org.gridsuite.explore.server.services.diagram.SingleLineDiagramRestService;
import org.gridsuite.explore.server.services.directory.DirectoryRestService;
import org.gridsuite.explore.server.services.dynamic.DynamicMappingRestService;
import org.gridsuite.explore.server.services.filter.FilterRestService;
import org.gridsuite.explore.server.services.modification.NetworkModificationRestService;
import org.gridsuite.explore.server.services.monitor.MonitorRestService;
import org.gridsuite.explore.server.services.parameters.ParametersRestService;
import org.gridsuite.explore.server.services.spreadsheet.SpreadsheetConfigCollectionRestService;
import org.gridsuite.explore.server.services.spreadsheet.SpreadsheetConfigRestService;
import org.gridsuite.explore.server.services.study.StudyRestService;
import org.gridsuite.explore.server.services.workspace.WorkspaceRestService;
import org.gridsuite.explore.server.utils.ContingencyListType;
import org.gridsuite.explore.server.utils.ParametersType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.gridsuite.explore.server.dto.DirectoryElementStatus.CREATING;
import static org.gridsuite.explore.server.dto.DirectoryElementType.*;
import static org.gridsuite.explore.server.error.ExploreBusinessErrorCode.*;

/**
 * @author Etienne Homer <etienne.homer at rte-france.com>
 * @author Etienne Homer <jacques.borsenberger at rte-france.com>
 */

@Service
public class ExploreService {
    private static final Logger LOGGER = LoggerFactory.getLogger(ExploreService.class);
    private static final int ES_PAGE_MAX_SIZE = 50;

    private final DirectoryRestService directoryRestService;
    private final StudyRestService studyRestService;
    private final ContingencyListRestService contingencyListRestService;
    private final NetworkModificationRestService networkModificationRestService;
    private final FilterRestService filterRestService;
    private final CaseRestService caseRestService;
    private final ParametersRestService parametersRestService;
    private final SpreadsheetConfigRestService spreadsheetConfigRestService;
    private final SpreadsheetConfigCollectionRestService spreadsheetConfigCollectionRestService;
    private final WorkspaceRestService workspaceRestService;
    private final UserIdentityService userIdentityService;
    private final NotificationService notificationService;
    private final MonitorRestService monitorRestService;
    private final DynamicMappingRestService dynamicMappingRestService;
    private final ExploreServerExecutionService exploreServerExecutionService;
    private final UserAdminService userAdminService;
    private final SingleLineDiagramRestService singleLineDiagramRestService;
    private final DirectoryElementInfosService directoryElementInfosService;
    private final DirectoryElementInfosRepository directoryElementInfosRepository;

    private final Map<DirectoryElementType, AbstractElementService> elementServicesByType = new EnumMap<>(DirectoryElementType.class);

    public ExploreService(
            List<AbstractElementService> elementServices,
            DirectoryRestService directoryRestService,
            StudyRestService studyRestService,
            ContingencyListRestService contingencyListRestService,
            NetworkModificationRestService networkModificationRestService,
            FilterRestService filterRestService,
            CaseRestService caseRestService,
            ParametersRestService parametersRestService,
            SpreadsheetConfigRestService spreadsheetConfigRestService,
            UserAdminService userAdminService,
            SpreadsheetConfigCollectionRestService spreadsheetConfigCollectionRestService,
            WorkspaceRestService workspaceRestService,
            DynamicMappingRestService dynamicMappingRestService,
            UserIdentityService userIdentityService,
            NotificationService notificationService,
            MonitorRestService monitorRestService,
            ExploreServerExecutionService exploreServerExecutionService,
            SingleLineDiagramRestService singleLineDiagramRestService, DirectoryElementInfosService directoryElementInfosService, DirectoryElementInfosRepository directoryElementInfosRepository) {
        this.directoryRestService = directoryRestService;
        this.studyRestService = studyRestService;
        this.contingencyListRestService = contingencyListRestService;
        this.networkModificationRestService = networkModificationRestService;
        this.filterRestService = filterRestService;
        this.caseRestService = caseRestService;
        this.parametersRestService = parametersRestService;
        this.spreadsheetConfigRestService = spreadsheetConfigRestService;
        this.userAdminService = userAdminService;
        this.spreadsheetConfigCollectionRestService = spreadsheetConfigCollectionRestService;
        this.workspaceRestService = workspaceRestService;
        this.dynamicMappingRestService = dynamicMappingRestService;
        this.userIdentityService = userIdentityService;
        this.notificationService = notificationService;
        this.monitorRestService = monitorRestService;
        this.exploreServerExecutionService = exploreServerExecutionService;
        this.singleLineDiagramRestService = singleLineDiagramRestService;
        this.directoryElementInfosService = directoryElementInfosService;
        this.directoryElementInfosRepository = directoryElementInfosRepository;

        for (AbstractElementService elementService : elementServices) {
            elementService.getElementTypes().forEach(elementType -> this.elementServicesByType.put(elementType, elementService));
        }
    }

    public AbstractElementService getElementService(DirectoryElementType type) {
        return elementServicesByType.get(type);
    }

    public AbstractElementService getElementService(String type) {
        return getElementService(DirectoryElementType.valueOf(type));
    }

    /**
     * Deletes an element and all sub-elements if @param id refers to a directory.
     */
    public void delete(UUID id) {
        ElementAttributes element = directoryRestService.getElementInfos(id);
        if (DIRECTORY.name().equals(element.getType())) {
            directoryRestService.getDirectoryElements(id, null, true).stream()
                    .filter(e -> !DIRECTORY.name().equals(e.getType()))
                    .collect(Collectors.groupingBy(ElementAttributes::getType))
                    .forEach((type, elems) -> elems.forEach(e -> getElementService(type).delete(e.getElementUuid())));
        } else {
            getElementService(element.getType()).delete(id);
        }
    }

    public UUID createStudy(String studyName, CaseInfo caseInfo, String description, UUID parentDirectoryUuid, Map<String, Object> importParams, Boolean duplicateCase) {
        ElementAttributes elementAttributes = new ElementAttributes(UUID.randomUUID(), studyName, STUDY.name(), 0L, description, CREATING);

        String elementName = getElementName(caseInfo.caseUuid());

        studyRestService.insertStudyWithExistingCaseFile(elementAttributes.getElementUuid(), caseInfo.caseUuid(), caseInfo.caseFormat(), importParams, duplicateCase, elementName);
        createDirectoryElementOrDeleteElement(elementAttributes, parentDirectoryUuid, getElementService(STUDY)::delete);
        return elementAttributes.getElementUuid();
    }

    private @Nullable String getElementName(UUID elementUuid) {
        String elementName = null;
        // Two scenarios to handle.
        try {
            // Scenario 1: the study is created from an existing case, so the case is available in the directory server.
            ElementAttributes caseAttributes = directoryRestService.getElementInfos(elementUuid);
            elementName = caseAttributes.getElementName();
        } catch (HttpStatusCodeException e) {
            if (e.getStatusCode() != HttpStatus.NOT_FOUND) {
                throw e;
            }
            // Scenario 2: the study is not created from an existing case, in which case the directory throws exception
            // because no element with the given uuid. Then, do nothing and keep elementName as null
        }
        return elementName;
    }

    public List<ElementAttributes> getElementsMetadata(List<UUID> ids, List<String> elementTypes, List<String> equipmentTypes) {
        List<ElementAttributes> elements = directoryRestService.getElementsInfos(ids, elementTypes);
        List<ElementAttributes> listOfElements = completeElementsAttributes(elements);

        if (!CollectionUtils.isEmpty(equipmentTypes) && !listOfElements.isEmpty()) {
            listOfElements = listOfElements.stream()
                    .filter(element -> {
                        Object equipmentType = element.getSpecificMetadata().get("equipmentType");
                        if (equipmentType != null) { // could be null for some elements
                            return equipmentTypes.contains(equipmentType);
                        }
                        return true; // keep other elements
                    })
                    .collect(Collectors.toList());
        }
        return listOfElements;
    }

    public boolean doesElementNameAlreadyExists(String elementName, UUID parentDirectoryUuid, String elementType, UUID excludedElementUuid) {
        List<ElementAttributes> elements = getDirectoryElements(parentDirectoryUuid, List.of(elementType), false);
        if (elements.isEmpty()) {
            return false;
        }
        return elements.stream()
                .filter(element -> !element.getElementUuid().equals(excludedElementUuid))
                .anyMatch(element -> elementName.equals(element.getElementName()));
    }

    public UUID duplicateStudy(UUID sourceStudyUuid, UUID targetDirectoryId) {
        UUID newStudyId = studyRestService.duplicateStudy(sourceStudyUuid);
        duplicateDirectoryElementOrDeleteElement(sourceStudyUuid, newStudyId, targetDirectoryId, CREATING, getElementService(STUDY)::delete);
        return newStudyId;
    }

    public UUID createCase(String caseName, MultipartFile caseFile, String description, UUID parentDirectoryUuid) {
        UUID uuid = caseRestService.importMultipartCase(caseFile);
        ElementAttributes elementAttributes = new ElementAttributes(uuid, caseName, CASE.name(), 0L, description);
        createDirectoryElementOrDeleteElement(elementAttributes, parentDirectoryUuid, getElementService(CASE)::delete);
        return uuid;
    }

    public void persistCase(String caseName, UUID caseUuid, String description, UUID parentDirectoryUuid) {
        caseRestService.persistCase(caseUuid);
        ElementAttributes elementAttributes = new ElementAttributes(caseUuid, caseName, CASE.name(), 0L, description);
        createDirectoryElementOrDeleteElement(elementAttributes, parentDirectoryUuid, getElementService(CASE)::delete);
    }

    public UUID duplicateCase(UUID sourceCaseUuid, UUID targetDirectoryId) {
        UUID newCaseId = caseRestService.duplicateCase(sourceCaseUuid);
        duplicateDirectoryElementOrDeleteElement(sourceCaseUuid, newCaseId, targetDirectoryId, getElementService(CASE)::delete);
        return newCaseId;
    }

    public UUID duplicateExistingCase(UUID sourceCaseUuid, String caseName, String description, UUID targetDirectoryId) {
        UUID newCaseUuid = caseRestService.duplicateCase(sourceCaseUuid);
        ElementAttributes elementAttributes = new ElementAttributes(newCaseUuid, caseName, CASE.name(), 0L, description);
        createDirectoryElementOrDeleteElement(elementAttributes, targetDirectoryId, getElementService(CASE)::delete);
        return newCaseUuid;
    }

    public UUID duplicateContingencyList(UUID contingencyListsId, UUID targetDirectoryId, ContingencyListType contingencyListType) {
        UUID newId = switch (contingencyListType) {
            case IDENTIFIERS -> contingencyListRestService.duplicateIdentifierContingencyList(contingencyListsId);
            case FILTERS -> contingencyListRestService.duplicateFilterBasedContingencyList(contingencyListsId);
        };
        duplicateDirectoryElementOrDeleteElement(contingencyListsId, newId, targetDirectoryId, getElementService(CONTINGENCY_LIST)::delete);
        return newId;
    }

    public UUID createIdentifierContingencyList(String listName, String content, String description, UUID parentDirectoryUuid) {
        ElementAttributes elementAttributes = new ElementAttributes(UUID.randomUUID(), listName, CONTINGENCY_LIST.name(), 0L, description);
        contingencyListRestService.insertIdentifierContingencyList(elementAttributes.getElementUuid(), content);
        createDirectoryElementOrDeleteElement(elementAttributes, parentDirectoryUuid, getElementService(CONTINGENCY_LIST)::delete);
        return elementAttributes.getElementUuid();
    }

    public UUID createFilterBasedContingencyList(String listName, String content, String description, UUID parentDirectoryUuid) {
        ElementAttributes elementAttributes = new ElementAttributes(UUID.randomUUID(), listName, CONTINGENCY_LIST.name(), 0L, description);
        contingencyListRestService.insertFilterBasedContingencyList(elementAttributes.getElementUuid(), content);
        createDirectoryElementOrDeleteElement(elementAttributes, parentDirectoryUuid, getElementService(CONTINGENCY_LIST)::delete);
        return elementAttributes.getElementUuid();
    }

    public UUID createFilter(String filter, String filterName, String description, UUID parentDirectoryUuid) {
        ElementAttributes elementAttributes = new ElementAttributes(UUID.randomUUID(), filterName, FILTER.name(), 0, description);
        filterRestService.insertFilter(filter, elementAttributes.getElementUuid());
        createDirectoryElementOrDeleteElement(elementAttributes, parentDirectoryUuid, getElementService(FILTER)::delete);
        return elementAttributes.getElementUuid();
    }

    public UUID duplicateFilter(UUID sourceFilterId, UUID targetDirectoryId) {
        UUID newFilterId = filterRestService.duplicateFilter(sourceFilterId);
        duplicateDirectoryElementOrDeleteElement(sourceFilterId, newFilterId, targetDirectoryId, getElementService(FILTER)::delete);
        return newFilterId;
    }

    public CompletableFuture<Void> deleteElement(UUID id) {
        return exploreServerExecutionService.runAsync(() -> doDeleteElement(id));
    }

    private void doDeleteElement(UUID id) {
        try {
            directoryRestService.updateElementsStatus(List.of(id), DirectoryElementStatus.DELETING);
            directoryElementInfosRepository.deleteById(id);
            // FIXME dirty fix to ignore errors and still delete the elements in the directory-server. To delete when handled properly.
            delete(id);
        } catch (Exception e) {
            LOGGER.error(e.toString(), e);
        } finally {
            directoryRestService.deleteDirectoryElement(id);
        }
    }

    public CompletableFuture<Void> deleteElementsFromDirectory(List<UUID> uuids, UUID parentDirectoryUuid) {
        return exploreServerExecutionService.runAsync(() -> doDeleteElementsFromDirectory(uuids, parentDirectoryUuid));
    }

    private void doDeleteElementsFromDirectory(List<UUID> uuids, UUID parentDirectoryUuid) {
        directoryRestService.updateElementsStatus(uuids, DirectoryElementStatus.DELETING);
        List<UUID> deletedIds = new ArrayList<>();
        List<UUID> failedIds = new ArrayList<>();
        for (UUID id : uuids) {
            try {
                delete(id);
                deletedIds.add(id);
            } catch (Exception e) {
                LOGGER.error("Failed to delete element {}", id, e);
                failedIds.add(id);
            }
        }
        if (!deletedIds.isEmpty()) {
            try {
                directoryRestService.deleteElementsFromDirectory(deletedIds, parentDirectoryUuid);
                directoryElementInfosRepository.deleteAllById(deletedIds);
            } catch (Exception e) {
                LOGGER.error("Failed to remove deleted elements {} from directory", deletedIds, e);
                failedIds.addAll(deletedIds);
            }
        }
        if (!failedIds.isEmpty()) {
            directoryRestService.updateElementsStatus(failedIds, DirectoryElementStatus.CREATED);
        }
    }

    public void updateFilter(UUID id, String filter, String name, String description) {
        filterRestService.updateFilter(id, filter);

        ElementAttributes elementAttributes = new ElementAttributes();
        elementAttributes.setDescription(description);
        if (StringUtils.isNotBlank(name)) {
            elementAttributes.setElementName(name);
        }
        directoryRestService.updateElement(id, elementAttributes);
    }

    public void updateContingencyList(UUID id, String content, String name, String description, ContingencyListType contingencyListType) {
        contingencyListRestService.updateContingencyList(id, content, getProperPath(contingencyListType));
        ElementAttributes elementAttributes = new ElementAttributes();
        elementAttributes.setDescription(description);
        if (StringUtils.isNotBlank(name)) {
            elementAttributes.setElementName(name);
        }
        directoryRestService.updateElement(id, elementAttributes);
    }

    public void replaceCompositeModification(UUID id, List<UUID> modificationUuids, String name, String description) {
        networkModificationRestService.replaceCompositeModification(id, name, description, modificationUuids);
    }

    public void updateCompositeModificationActivation(UUID compositeModificationId, List<UUID> childrenModificationUuids, boolean active) {
        networkModificationRestService.updateCompositeModificationActivation(childrenModificationUuids, active);
        notificationService.emitElementUpdated(compositeModificationId);
    }

    public void updateCompositeModificationApplicability(UUID compositeModificationId, List<UUID> childrenModificationUuids, String rootNetworkTag, boolean applicable) {
        networkModificationRestService.updateRootNetworkApplicability(childrenModificationUuids, rootNetworkTag, applicable);
        notificationService.emitElementUpdated(compositeModificationId);
    }

    public void deleteCompositeModificationRootNetworkTags(UUID compositeModificationId, List<String> rootNetworkTags) {
        Map<String, Long> studyCountByTag = countStudiesByTagFromSharedComposite(compositeModificationId);
        List<String> tagsInUse = rootNetworkTags.stream().filter(studyCountByTag::containsKey).toList();
        if (!tagsInUse.isEmpty()) {
            throw new ExploreException(ROOT_NETWORK_TAGS_IN_USE, "Root network tags still used by studies: " + tagsInUse,
                    Map.of("tags", String.join(", ", tagsInUse)));
        }
        networkModificationRestService.deleteRootNetworkTags(List.of(compositeModificationId), rootNetworkTags);
        notificationService.emitElementUpdated(compositeModificationId);
    }

    public List<Object> getCompositeModificationContent(UUID compositeModificationId) {
        return networkModificationRestService.getCompositeModificationContent(compositeModificationId);
    }

    private void updateElementNameAndDescription(UUID id, String name, String description) {
        if (StringUtils.isBlank(name)) {
            return;
        }
        ElementAttributes elementAttributes = new ElementAttributes();
        elementAttributes.setElementName(name);
        elementAttributes.setDescription(description);
        directoryRestService.updateElement(id, elementAttributes);
    }

    private String getProperPath(ContingencyListType contingencyListType) {
        return switch (contingencyListType) {
            case IDENTIFIERS -> "/identifier-contingency-lists/{id}";
            case FILTERS -> "/filters-contingency-lists/{id}";
        };
    }

    public UUID createParameters(String parameters, ParametersType parametersType, String parametersName, String description, UUID parentDirectoryUuid) {
        UUID parametersUuid = parametersRestService.createParameters(parameters, parametersType);
        ElementAttributes elementAttributes = new ElementAttributes(parametersUuid, parametersName, parametersType.name(), 0, description);
        createDirectoryElementOrDeleteElement(elementAttributes, parentDirectoryUuid, getElementService(parametersType.name())::delete);
        return parametersUuid;
    }

    public void updateParameters(UUID id, String parameters, ParametersType parametersType, String name, String description) {
        parametersRestService.updateParameters(id, parameters, parametersType);
        updateElementNameAndDescription(id, name, description);
        notificationService.emitElementUpdated(id);
    }

    public UUID duplicateParameters(UUID sourceId, UUID targetDirectoryId, ParametersType parametersType) {
        UUID newParametersUuid = parametersRestService.duplicateParameters(sourceId, parametersType);
        duplicateDirectoryElementOrDeleteElement(sourceId, newParametersUuid, targetDirectoryId, getElementService(parametersType.name())::delete);
        return newParametersUuid;
    }

    public UUID createDiagramConfig(String diagramConfig, String diagramConfigName, String description, UUID parentDirectoryUuid) {
        UUID diagramConfigUuid = singleLineDiagramRestService.createDiagramConfig(diagramConfig);
        ElementAttributes elementAttributes = new ElementAttributes(diagramConfigUuid, diagramConfigName, DIAGRAM_CONFIG.name(), 0, description);
        createDirectoryElementOrDeleteElement(elementAttributes, parentDirectoryUuid, getElementService(DIAGRAM_CONFIG)::delete);
        return diagramConfigUuid;
    }

    public UUID duplicateDiagramConfig(UUID sourceId, UUID targetDirectoryId) {
        UUID newConfigUuid = singleLineDiagramRestService.duplicateDiagramConfig(sourceId);
        duplicateDirectoryElementOrDeleteElement(sourceId, newConfigUuid, targetDirectoryId, getElementService(DIAGRAM_CONFIG)::delete);
        return newConfigUuid;
    }

    public void updateDiagramConfig(UUID id, String diagramConfig, String name, String description) {
        singleLineDiagramRestService.updateDiagramConfig(id, diagramConfig);
        updateElementNameAndDescription(id, name, description);
        notificationService.emitElementUpdated(id);
    }

    public UUID createSpreadsheetConfig(String spreadsheetConfigDto, String configName, String description, UUID parentDirectoryUuid) {
        UUID spreadsheetConfigUuid = spreadsheetConfigRestService.createSpreadsheetConfig(spreadsheetConfigDto);
        ElementAttributes elementAttributes = new ElementAttributes(spreadsheetConfigUuid, configName, SPREADSHEET_CONFIG.name(), 0, description);
        createDirectoryElementOrDeleteElement(elementAttributes, parentDirectoryUuid, getElementService(SPREADSHEET_CONFIG)::delete);
        return spreadsheetConfigUuid;
    }

    public UUID createSpreadsheetConfigCollection(String spreadsheetConfigCollectionDto, String collectionName, String description, UUID parentDirectoryUuid) {
        UUID spreadsheetConfigUuid = spreadsheetConfigCollectionRestService.createSpreadsheetConfigCollection(spreadsheetConfigCollectionDto);
        createSpreadsheetConfigCollectionElement(spreadsheetConfigUuid, collectionName, description, parentDirectoryUuid);
        return spreadsheetConfigUuid;
    }

    public UUID createSpreadsheetConfigCollectionFromConfigIds(List<UUID> configIds, String collectionName, String description, UUID parentDirectoryUuid) {
        UUID spreadsheetConfigUuid = spreadsheetConfigCollectionRestService.createSpreadsheetConfigCollectionFromConfigIds(configIds);
        createSpreadsheetConfigCollectionElement(spreadsheetConfigUuid, collectionName, description, parentDirectoryUuid);
        return spreadsheetConfigUuid;
    }

    private void createSpreadsheetConfigCollectionElement(UUID spreadsheetConfigUuid, String collectionName, String description, UUID parentDirectoryUuid) {
        ElementAttributes elementAttributes = new ElementAttributes(spreadsheetConfigUuid, collectionName, SPREADSHEET_CONFIG_COLLECTION.name(), 0, description);
        createDirectoryElementOrDeleteElement(elementAttributes, parentDirectoryUuid, getElementService(SPREADSHEET_CONFIG_COLLECTION)::delete);
    }

    public void updateSpreadsheetConfig(UUID id, String spreadsheetConfigDto, String name, String description) {
        spreadsheetConfigRestService.updateSpreadsheetConfig(id, spreadsheetConfigDto);
        updateElementNameAndDescription(id, name, description);
        notificationService.emitElementUpdated(id);
    }

    public void updateSpreadsheetConfigCollection(UUID id, String spreadsheetConfigCollectionDto, String name, String description) {
        spreadsheetConfigCollectionRestService.updateSpreadsheetConfigCollection(id, spreadsheetConfigCollectionDto);
        updateElementNameAndDescription(id, name, description);
        notificationService.emitElementUpdated(id);
    }

    public void replaceAllSpreadsheetConfigsInCollection(UUID id, List<UUID> configIds, String name, String description) {
        spreadsheetConfigCollectionRestService.replaceAllSpreadsheetConfigsInCollection(id, configIds);
        updateElementNameAndDescription(id, name, description);
        notificationService.emitElementUpdated(id);
    }

    public UUID duplicateSpreadsheetConfig(UUID sourceId, UUID targetDirectoryId) {
        UUID newSpreadsheetConfigUuid = spreadsheetConfigRestService.duplicateSpreadsheetConfig(sourceId);
        duplicateDirectoryElementOrDeleteElement(sourceId, newSpreadsheetConfigUuid, targetDirectoryId, getElementService(SPREADSHEET_CONFIG)::delete);
        return newSpreadsheetConfigUuid;
    }

    public UUID duplicateSpreadsheetConfigCollection(UUID sourceId, UUID targetDirectoryId) {
        UUID newSpreadsheetConfigUuid = spreadsheetConfigCollectionRestService.duplicateSpreadsheetConfigCollection(sourceId);
        duplicateDirectoryElementOrDeleteElement(sourceId, newSpreadsheetConfigUuid, targetDirectoryId, getElementService(SPREADSHEET_CONFIG_COLLECTION)::delete);
        return newSpreadsheetConfigUuid;
    }

    public UUID createWorkspace(UUID workspaceId, String workspaceName, String description, UUID parentDirectoryUuid) {
        UUID newWorkspaceId = workspaceRestService.duplicateWorkspace(workspaceId);
        ElementAttributes elementAttributes = new ElementAttributes(newWorkspaceId, workspaceName, WORKSPACE.name(), 0, description);
        createDirectoryElementOrDeleteElement(elementAttributes, parentDirectoryUuid, getElementService(WORKSPACE)::delete);
        return newWorkspaceId;
    }

    public void replaceWorkspace(UUID id, UUID workspaceId, String name, String description) {
        workspaceRestService.replaceWorkspace(id, workspaceId);
        updateElementNameAndDescription(id, name, description);
        notificationService.emitElementUpdated(id);
    }

    public UUID duplicateWorkspace(UUID sourceId, UUID targetDirectoryId) {
        UUID newWorkspaceId = workspaceRestService.duplicateWorkspace(sourceId);
        duplicateDirectoryElementOrDeleteElement(sourceId, newWorkspaceId, targetDirectoryId, getElementService(WORKSPACE)::delete);
        return newWorkspaceId;
    }

    public UUID createCompositeModification(List<UUID> modificationUuids, String name,
                                            String description, UUID parentDirectoryUuid, List<String> rootNetworkTags) {
        String finalName = getNameCandidate(parentDirectoryUuid, name, MODIFICATION);
        UUID modificationsUuid = networkModificationRestService.createCompositeModification(modificationUuids, finalName, rootNetworkTags, description);
        // element names should always be null for the modifications because their names are stored in network modification server
        ElementAttributes elementAttributes = new ElementAttributes(modificationsUuid, null, MODIFICATION.name(), 0L, null);
        createDirectoryElementOrDeleteElement(elementAttributes, parentDirectoryUuid, getElementService(MODIFICATION)::delete);
        return modificationsUuid;
    }

    public UUID duplicateCompositeModification(UUID sourceId, UUID targetDirectoryId) {
        UUID parentDirectoryUuid = targetDirectoryId != null ? targetDirectoryId : directoryRestService.getParentDirectoryUuid(sourceId);
        // the real name and description of a composite modification are stored in the network modification server
        String sourceName = getElementService(MODIFICATION).getNames(List.of(sourceId)).get(sourceId);
        if (sourceName == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Composite modification " + sourceId + " not found");
        }
        String finalName = getNameCandidate(parentDirectoryUuid, sourceName, MODIFICATION);

        // the duplicated composite is created directly with its final name
        UUID newNetworkModification = networkModificationRestService.duplicateCompositeModifications(Map.of(sourceId, finalName)).get(sourceId);
        ElementAttributes elementAttributes = new ElementAttributes(newNetworkModification, null, MODIFICATION.name(), 0L, null);
        // create corresponding directory element
        createDirectoryElementOrDeleteElement(elementAttributes, parentDirectoryUuid, getElementService(MODIFICATION)::delete);
        return newNetworkModification;
    }

    // checks if this is possible to name an element of this type in this folder
    // if it is not, return a close candidate name that is acceptable
    public String getNameCandidate(UUID parentDirectoryUuid, String name, DirectoryElementType type) {
        String finalName = name;
        List<String> usedNames = getDirectoryElements(parentDirectoryUuid, List.of(type.name()), false).stream()
                .map(ElementAttributes::getElementName)
                .toList();

        int n = 1;
        while (usedNames.contains(finalName)) {
            finalName = name + '(' + n + ')';
            n++;
        }

        return finalName;
    }

    public void assertCanCreateCase() {
        Integer userMaxAllowedStudiesAndCases = userAdminService.getUserMaxAllowedCases();
        if (userMaxAllowedStudiesAndCases != null) {
            int userCasesCount = directoryRestService.getUserCasesCount();
            if (userCasesCount >= userMaxAllowedStudiesAndCases) {
                throw new ExploreException(EXPLORE_MAX_ELEMENTS_EXCEEDED, "max allowed cases reached", Map.of("limit", userMaxAllowedStudiesAndCases));
            }
            notifyCasesThresholdReached(userCasesCount, userMaxAllowedStudiesAndCases);
        }
    }

    public void notifyCasesThresholdReached(int userCasesCount, int userMaxAllowedStudiesAndCases) {
        Integer casesAlertThreshold = userAdminService.getCasesAlertThreshold();
        if (casesAlertThreshold != null) {
            int userCasesUsagePercentage = (100 * userCasesCount) / userMaxAllowedStudiesAndCases;
            if (userCasesUsagePercentage >= casesAlertThreshold) {
                CaseAlertThresholdMessage caseAlertThresholdMessage = new CaseAlertThresholdMessage(userCasesUsagePercentage, userCasesCount);
                notificationService.emitUserMessage("casesAlertThreshold", caseAlertThresholdMessage);
            }
        }
    }

    public void updateElement(UUID id, ElementAttributes updatedElementAttributes, String elementType) {
        String finalElementType = elementType == null ? directoryRestService.getElementInfos(id).getType() : elementType;
        getElementService(finalElementType).updateElement(id, updatedElementAttributes);
    }

    private void notifyElementMoved(ElementAttributes element) {
        // send notification if the study name was updated
        if (STUDY.name().equals(element.getType())) {
            studyRestService.notifyStudyUpdate(element.getElementUuid());
        }
    }

    public void moveElementsDirectory(List<UUID> elementsUuids, UUID targetDirectoryUuid) {
        // checks name unicity by element type before moving the elements
        List<ElementAttributes> elementsAttributes = directoryRestService.getElementsInfos(elementsUuids, null);
        Set<UUID> movedUuids = new HashSet<>(elementsUuids);

        elementsAttributes.stream()
                .collect(Collectors.groupingBy(ElementAttributes::getType,
                        Collectors.mapping(ElementAttributes::getElementUuid, Collectors.toList())))
                .forEach((type, ids) -> {
                    Set<String> usedNames = getDirectoryElements(targetDirectoryUuid, List.of(type), false).stream()
                            // the moved elements may already be in the target directory
                            .filter(element -> !movedUuids.contains(element.getElementUuid()))
                            .map(ElementAttributes::getElementName)
                            .collect(Collectors.toCollection(HashSet::new));

                    getElementService(type).getNames(ids).values().forEach(name -> {
                        if (!usedNames.add(name)) {
                            throw new ExploreException(DIRECTORY_ELEMENT_NAME_CONFLICT,
                                    String.format("Element with the same type and name '%s' already exists in the directory !", name));
                        }
                    });
                });

        directoryRestService.moveElementsDirectory(elementsUuids, targetDirectoryUuid);
        elementsAttributes.forEach(this::notifyElementMoved);
    }

    public Map<UUID, String> getElementsNames(List<UUID> ids, String type) {
        if (type != null) {
            return getElementService(type).getNames(ids);
        } else {
            // if the user didn't specify a type, then the types of each elements have to be determined
            Map<String, List<UUID>> idsByType = directoryRestService.getElementsInfos(ids, null, false).stream()
                    .collect(Collectors.groupingBy(
                            ElementAttributes::getType,
                            Collectors.mapping(ElementAttributes::getElementUuid, Collectors.toList())));
            Map<UUID, String> names = new HashMap<>();
            idsByType.forEach((elementType, elementIds) ->
                    names.putAll(getElementService(elementType).getNames(elementIds)));
            return names;
        }
    }

    public String getUsersIdentities(List<UUID> elementsUuids) {
        // this returns names for owner and lastmodifiedby,
        // if we need it in the future, we can do separate requests.
        List<String> subs = directoryRestService.getElementsInfos(elementsUuids, null).stream()
                .flatMap(x -> Stream.of(x.getOwner(), x.getLastModifiedBy())).distinct().filter(Objects::nonNull).toList();
        return userIdentityService.getUsersIdentities(subs);
    }

    /**
     * Lists the elements using a shared element. There is one result per reference of the shared element.
     * Elements the user cannot read are omitted.
     */
    public List<ReferencingElementInfos> getReferencingElementInfos(UUID elementUuid) {
        List<UUID> referencedNodeUuids = getReferencedNodeUuids(elementUuid);
        if (referencedNodeUuids.isEmpty()) {
            return List.of();
        }

        // a node can be referenced several times, and several nodes often belong to the same study: query each only once
        Map<UUID, NodeInfos> nodeInfosByUuid = studyRestService.getNodesInfos(referencedNodeUuids.stream().distinct().toList())
                .stream().collect(Collectors.toMap(NodeInfos::nodeUuid, Function.identity()));
        List<UUID> studyUuids = nodeInfosByUuid.values().stream().map(NodeInfos::studyUuid).distinct().toList();
        if (studyUuids.isEmpty()) {
            return List.of();
        }

        Map<UUID, ElementAttributes> studyByUuid = directoryRestService.getElementsInfos(studyUuids, null, false)
                .stream().collect(Collectors.toMap(ElementAttributes::getElementUuid, Function.identity()));
        Map<UUID, List<ReferencingElementInfos.PathElement>> parentDirectoriesByStudyUuid = getParentDirectories(studyByUuid.keySet());
        Map<UUID, List<String>> rootNetworkTagsByStudyUuid = studyRestService.getRootNetworkTags(List.copyOf(studyByUuid.keySet()));
        Map<String, UsersIdentities.UserIdentity> identityBySub = getIdentityBySub(studyByUuid.values());

        return referencedNodeUuids.stream()
                .map(nodeInfosByUuid::get)
                .filter(Objects::nonNull)
                .map(nodeInfos -> toReferencingElementInfos(nodeInfos, studyByUuid.get(nodeInfos.studyUuid()),
                        parentDirectoriesByStudyUuid, rootNetworkTagsByStudyUuid, identityBySub))
                .filter(Objects::nonNull)
                .toList();
    }

    /**
     * For each root network tag, counts the studies using a shared composite: the studies of the nodes referencing it
     */
    public Map<String, Long> countStudiesByTagFromSharedComposite(UUID compositeUuid) {
        List<UUID> referencedNodeUuids = getReferencedNodeUuids(compositeUuid).stream().distinct().toList();
        if (referencedNodeUuids.isEmpty()) {
            return Map.of();
        }
        List<UUID> studyUuids = studyRestService.getNodesInfos(referencedNodeUuids).stream()
                .map(NodeInfos::studyUuid)
                .distinct()
                .toList();
        if (studyUuids.isEmpty()) {
            return Map.of();
        }
        // a study counts once for each of its tags
        return studyRestService.getRootNetworkTags(studyUuids).values().stream()
                .flatMap(tags -> tags.stream().distinct())
                .collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));
    }

    /**
     * @return the nodes referencing the shared element, once per reference
     */
    private List<UUID> getReferencedNodeUuids(UUID elementUuid) {
        // for now only references resolving to a study node: STUDY_NODE and STUDY_NODE_NETWORK_MODIFICATION
        return directoryRestService.getElementInfos(elementUuid).getReferences().stream()
                .map(ExploreService::getReferencedNodeUuid)
                .filter(Objects::nonNull)
                .toList();
    }

    private static UUID getReferencedNodeUuid(ReferenceAttributes reference) {
        return switch (reference.getReferenceType()) {
            case STUDY_NODE -> reference.getReferenceContainer().getContainerId();
            case STUDY_NODE_NETWORK_MODIFICATION -> reference.getReferenceContainer().getRootContainerId();
            case DIRECTORY_NETWORK_MODIFICATION -> null;
        };
    }

    private ReferencingElementInfos toReferencingElementInfos(NodeInfos nodeInfos, ElementAttributes study,
                                                    Map<UUID, List<ReferencingElementInfos.PathElement>> parentDirectoriesByStudyUuid,
                                                    Map<UUID, List<String>> rootNetworkTagsByStudyUuid,
                                                    Map<String, UsersIdentities.UserIdentity> identityBySub) {
        if (study == null) {
            // the user cannot read this study, or it no longer exists
            return null;
        }
        return ReferencingElementInfos.builder()
                .elementUuid(study.getElementUuid())
                .elementName(study.getElementName())
                .type(study.getType())
                .path(parentDirectoriesByStudyUuid.getOrDefault(study.getElementUuid(), List.of()))
                .node(nodeInfos.nodeName())
                .rootNetworkTags(rootNetworkTagsByStudyUuid.getOrDefault(study.getElementUuid(), List.of()))
                .ownerLabel(UsersIdentities.toLabel(study.getOwner(), identityBySub))
                .lastModificationDate(study.getLastModificationDate())
                .lastModifiedByLabel(UsersIdentities.toLabel(study.getLastModifiedBy(), identityBySub))
                .build();
    }

    private Map<UUID, List<ReferencingElementInfos.PathElement>> getParentDirectories(Collection<UUID> elementUuids) {
        return directoryRestService.getElementsPaths(List.copyOf(elementUuids)).entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, entry -> {
                    // a path ends with the element itself
                    List<ElementAttributes> elementPath = entry.getValue();
                    return elementPath.stream()
                            .limit(Math.max(0, elementPath.size() - 1L))
                            .map(directory -> new ReferencingElementInfos.PathElement(directory.getElementUuid(), directory.getElementName()))
                            .toList();
                }));
    }

    private Map<String, UsersIdentities.UserIdentity> getIdentityBySub(Collection<ElementAttributes> elements) {
        List<String> subs = elements.stream()
                .flatMap(element -> Stream.of(element.getOwner(), element.getLastModifiedBy()))
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        return userIdentityService.getUsersIdentitiesMap(subs);
    }

    public UUID createProcessConfig(String name, String processConfig, String description, UUID parentDirectoryUuid) {
        UUID processConfigUuid = monitorRestService.createProcessConfig(processConfig);
        ElementAttributes elementAttributes = new ElementAttributes(processConfigUuid, name, PROCESS_CONFIG.name(), 0L, description);
        createDirectoryElementWithNewNameOrDeleteElement(elementAttributes, parentDirectoryUuid, getElementService(PROCESS_CONFIG)::delete);
        return processConfigUuid;
    }

    public String getProcessConfig(UUID uuid) {
        return monitorRestService.getProcessConfig(uuid);
    }

    public void updateProcessConfig(UUID uuid, String name, String processConfig, String description) {
        monitorRestService.updateProcessConfig(uuid, processConfig);
        updateElementNameAndDescription(uuid, name, description);
        notificationService.emitElementUpdated(uuid);
    }

    public UUID duplicateProcessConfig(UUID sourceProcessConfigUuid, UUID targetDirectoryId) {
        UUID newProcessConfigUuid = monitorRestService.duplicateProcessConfig(sourceProcessConfigUuid);
        duplicateDirectoryElementOrDeleteElement(sourceProcessConfigUuid, newProcessConfigUuid, targetDirectoryId, getElementService(PROCESS_CONFIG)::delete);
        return newProcessConfigUuid;
    }

    public UUID createDynamicMapping(String name, String dynamicMapping, String description, UUID parentDirectoryUuid) {
        UUID dynamicMappingUuid = dynamicMappingRestService.createMapping(dynamicMapping);
        ElementAttributes elementAttributes = new ElementAttributes(dynamicMappingUuid, name, DYNAMIC_MAPPING.name(), 0L, description);
        createDirectoryElementWithNewNameOrDeleteElement(elementAttributes, parentDirectoryUuid, getElementService(DYNAMIC_MAPPING)::delete);
        return dynamicMappingUuid;
    }

    public void updateDynamicMapping(UUID uuid, String name, String dynamicMapping, String description) {
        dynamicMappingRestService.updateMapping(uuid, dynamicMapping);
        updateElementNameAndDescription(uuid, name, description);
        notificationService.emitElementUpdated(uuid);
    }

    public UUID duplicateDynamicMapping(UUID sourceDynamicMappingUuid, UUID targetDirectoryId) {
        UUID newDynamicMappingUuid = dynamicMappingRestService.duplicateMapping(sourceDynamicMappingUuid);
        duplicateDirectoryElementOrDeleteElement(sourceDynamicMappingUuid, newDynamicMappingUuid, targetDirectoryId, getElementService(DYNAMIC_MAPPING)::delete);
        return newDynamicMappingUuid;
    }

    void createDirectoryElementOrDeleteElement(ElementAttributes elementAttributes, UUID parentDirectoryUuid, Consumer<UUID> rollback) {
        executeWithRollback(() -> directoryRestService.createElement(elementAttributes, parentDirectoryUuid), elementAttributes.getElementUuid(), rollback);
    }

    void createDirectoryElementWithNewNameOrDeleteElement(ElementAttributes elementAttributes, UUID parentDirectoryUuid, Consumer<UUID> rollback) {
        executeWithRollback(() -> directoryRestService.createElementWithNewName(elementAttributes, parentDirectoryUuid, true), elementAttributes.getElementUuid(), rollback);
    }

    private void executeWithRollback(Runnable directoryAction, UUID elementId, Consumer<UUID> rollback) {
        try {
            directoryAction.run();
        } catch (Exception directoryException) {
            try {
                rollback.accept(elementId);
            } catch (Exception rollbackException) {
                directoryException.addSuppressed(rollbackException);
            }
            throw directoryException;
        }
    }

    private void duplicateDirectoryElementOrDeleteElement(UUID elementToDuplicate, UUID elementDuplicated, UUID targetDirectoryId, Consumer<UUID> rollback) {
        duplicateDirectoryElementOrDeleteElement(elementToDuplicate, elementDuplicated, targetDirectoryId, DirectoryElementStatus.CREATED, rollback);
    }

    private void duplicateDirectoryElementOrDeleteElement(UUID elementToDuplicate, UUID elementDuplicated, UUID targetDirectoryId,
                                                          DirectoryElementStatus elementStatus, Consumer<UUID> rollback) {
        executeWithRollback(() -> directoryRestService.duplicateElement(elementToDuplicate, elementDuplicated, targetDirectoryId, elementStatus), elementDuplicated, rollback);
    }

    /**
     * returns the directory elements from directory service but possibly overriden with some specific data hold by the objects that override basic elements data
     */
    public List<ElementAttributes> getDirectoryElements(UUID directoryUuid, List<String> types, Boolean recursive) {
        return directoryRestService.getDirectoryElements(directoryUuid, types, recursive)
                .stream()
                .collect(Collectors.groupingBy(ElementAttributes::getType))
                .entrySet().stream()
                .map(entry -> getElementService(entry.getKey()).overrideElementsAttributes(entry.getValue()))
                .flatMap(List::stream)
                .collect(Collectors.toList());
    }

    public void shareNetworkModification(UUID studyUuid,
                                         UUID nodeUuid,
                                         UUID modificationUuid,
                                         String name,
                                         String description,
                                         UUID parentDirectoryUuid) {
        directoryRestService.checkPermission(List.of(), parentDirectoryUuid, PermissionType.WRITE, false);
        if (doesElementNameAlreadyExists(name, parentDirectoryUuid, MODIFICATION.name(), modificationUuid)) {
            throw new ExploreException(ELEMENT_ALREADY_EXISTS,
                    "A composite modification named '" + name + "' already exists in directory", Map.of("elementName", name));
        }
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        studyRestService.shareModification(studyUuid, nodeUuid, modificationUuid, name, description, parentDirectoryUuid, userId);
    }

    public List<ElementAttributes> completeElementsAttributes(List<ElementAttributes> elements) {
        return elements.stream()
                .collect(Collectors.groupingBy(ElementAttributes::getType))
                .entrySet().stream()
                .flatMap(entry -> getElementService(entry.getKey()).completeElementsAttributes(entry.getValue()).stream())
                .collect(Collectors.toList());
    }

    public void unloadStudy(UUID studyUuid) {
        studyRestService.unloadStudy(studyUuid);
    }

    public Page<DirectoryElementInfos> searchElements(@NonNull String userInput, String directoryUuid) {
        Pageable pageRequest = PageRequest.of(0, ES_PAGE_MAX_SIZE);
        return directoryElementInfosService.searchElements(userInput, directoryUuid, pageRequest);
    }
}
