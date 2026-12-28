/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.explore.server.services;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.gridsuite.explore.server.dto.ElementAttributes;
import org.gridsuite.explore.server.dto.ExportedElementInfos;
import org.gridsuite.explore.server.dto.WorkspaceInfos;
import org.gridsuite.explore.server.services.directory.DirectoryRestService;
import org.gridsuite.explore.server.services.filter.FilterRestService;
import org.gridsuite.explore.server.services.workspace.WorkspaceRestService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

import static org.gridsuite.explore.server.dto.DirectoryElementType.FILTER;
import static org.gridsuite.explore.server.dto.DirectoryElementType.WORKSPACE;

/**
 * @author Maissa Souissi <maissa.souissi at rte-france.com>
 */
@Service
public class WorkspaceImportExportService {
    private static final Logger LOGGER = LoggerFactory.getLogger(WorkspaceImportExportService.class);

    private static final String FILTER_UUID = "filterUuid";
    private static final String ID = "id";

    private final WorkspaceRestService workspaceRestService;
    private final FilterRestService filterRestService;
    private final DirectoryRestService directoryRestService;
    private final ExploreService exploreService;
    private final ObjectMapper objectMapper;

    public WorkspaceImportExportService(WorkspaceRestService workspaceRestService, FilterRestService filterRestService,
                                        DirectoryRestService directoryRestService, ExploreService exploreService, ObjectMapper objectMapper) {
        this.workspaceRestService = workspaceRestService;
        this.filterRestService = filterRestService;
        this.directoryRestService = directoryRestService;
        this.exploreService = exploreService;
        this.objectMapper = objectMapper;
    }

    public WorkspaceInfos exportWorkspace(UUID workspaceId) {
        WorkspaceInfos workspace = workspaceRestService.getWorkspace(workspaceId);
        return new WorkspaceInfos(workspace.name(), workspace.panels(), exportFilters(getFilterUuids(workspace)));
    }

    private static Set<UUID> getFilterUuids(WorkspaceInfos workspace) {
        return workspace.panels().stream()
            .flatMap(panel -> panel.findValues(FILTER_UUID).stream())
            .filter(filterUuid -> !filterUuid.isNull())
            .map(filterUuid -> UUID.fromString(filterUuid.asText()))
            .collect(Collectors.toSet());
    }

    private List<ExportedElementInfos> exportFilters(Set<UUID> nadFilterUuids) {
        if (nadFilterUuids.isEmpty()) {
            return List.of();
        }
        Set<UUID> filterUuids = new LinkedHashSet<>(nadFilterUuids);
        filterUuids.addAll(filterRestService.getReferencedFilterUuids(nadFilterUuids));

        // Only the filters the user can read: being able to read the workspace does not give access to the content of its filters
        Map<UUID, String> filterNames = directoryRestService.getElementsInfos(List.copyOf(filterUuids), List.of(FILTER.name()), false).stream()
            .collect(Collectors.toMap(ElementAttributes::getElementUuid, ElementAttributes::getElementName));
        if (filterNames.isEmpty()) {
            return List.of();
        }
        return filterRestService.getMetadata(List.copyOf(filterNames.keySet())).stream()
            .map(filter -> {
                UUID filterUuid = getId(filter);
                return new ExportedElementInfos(filterUuid, filterNames.get(filterUuid), objectMapper.valueToTree(filter));
            })
            .toList();
    }

    /**
     * Creates a workspace from an exported one, with its own NAD configs.
     * The filters that no longer exist are created again with the same id, in the directory of the workspace. The other ones are left unchanged.
     */
    public UUID importWorkspace(WorkspaceInfos workspace, String name, String description, UUID parentDirectoryUuid) {
        List<ExportedElementInfos> filters = Objects.requireNonNullElse(workspace.filters(), List.of());

        List<UUID> createdFilterUuids = new ArrayList<>();
        try {
            for (ExportedElementInfos filter : getMissingFilters(filters)) {
                createFilter(filter, description, parentDirectoryUuid);
                createdFilterUuids.add(filter.uuid());
            }
            UUID workspaceUuid = workspaceRestService.createWorkspace(new WorkspaceInfos(workspace.name(), workspace.panels(), null));
            ElementAttributes elementAttributes = new ElementAttributes(workspaceUuid, name, WORKSPACE.name(), 0, description);
            exploreService.createDirectoryElementOrDeleteElement(elementAttributes, parentDirectoryUuid, workspaceRestService::delete);
            return workspaceUuid;
        } catch (Exception e) {
            createdFilterUuids.forEach(this::deleteCreatedFilter);
            throw e;
        }
    }

    private List<ExportedElementInfos> getMissingFilters(List<ExportedElementInfos> filters) {
        if (filters.isEmpty()) {
            return List.of();
        }
        // Asked to the filter server, as the directory server does not tell a filter the user cannot read from a deleted one
        Set<UUID> existingFilterUuids = filterRestService.getMetadata(filters.stream().map(ExportedElementInfos::uuid).toList()).stream()
            .map(WorkspaceImportExportService::getId)
            .collect(Collectors.toSet());
        return filters.stream()
            .filter(filter -> !existingFilterUuids.contains(filter.uuid()))
            .toList();
    }

    private void createFilter(ExportedElementInfos filter, String description, UUID parentDirectoryUuid) {
        filterRestService.insertFilter(filter.content().toString(), filter.uuid());
        String filterName = Objects.requireNonNullElse(filter.name(), filter.uuid().toString());
        ElementAttributes elementAttributes = new ElementAttributes(filter.uuid(), filterName, FILTER.name(), 0, description);
        exploreService.createDirectoryElementWithNewNameOrDeleteElement(elementAttributes, parentDirectoryUuid, filterRestService::delete);
    }

    private void deleteCreatedFilter(UUID filterUuid) {
        try {
            filterRestService.delete(filterUuid);
            directoryRestService.deleteDirectoryElement(filterUuid);
        } catch (Exception e) {
            LOGGER.error("Could not delete the filter {} created by a failed workspace import", filterUuid, e);
        }
    }

    private static UUID getId(Map<String, Object> filter) {
        return UUID.fromString(filter.get(ID).toString());
    }
}
