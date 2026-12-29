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
import org.gridsuite.explore.server.services.directory.DirectoryRestService;
import org.gridsuite.explore.server.services.filter.FilterRestService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import static org.gridsuite.explore.server.dto.DirectoryElementType.FILTER;

/**
 * Exports the content of the filters used by an element, and creates them again on import when they no longer exist.
 *
 * @author Maissa Souissi <maissa.souissi at rte-france.com>
 */
@Service
public class FilterImportExportService {
    private static final Logger LOGGER = LoggerFactory.getLogger(FilterImportExportService.class);

    private static final String ID = "id";

    private final FilterRestService filterRestService;
    private final DirectoryRestService directoryRestService;
    private final ExploreService exploreService;
    private final ObjectMapper objectMapper;

    public FilterImportExportService(FilterRestService filterRestService, DirectoryRestService directoryRestService,
                                     ExploreService exploreService, ObjectMapper objectMapper) {
        this.filterRestService = filterRestService;
        this.directoryRestService = directoryRestService;
        this.exploreService = exploreService;
        this.objectMapper = objectMapper;
    }

    /**
     * @return the given filters and the ones they reference, without those that are deleted or that the user cannot read
     */
    public List<ExportedElementInfos> exportFilters(Set<UUID> usedFilterUuids) {
        if (usedFilterUuids.isEmpty()) {
            return List.of();
        }
        Set<UUID> filterUuids = new LinkedHashSet<>(usedFilterUuids);
        filterUuids.addAll(filterRestService.getReferencedFilterUuids(usedFilterUuids));

        // Only the filters the user can read: being able to read an element does not give access to the content of its filters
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
     * Creates again, with the same id, the filters that no longer exist, then the element using them.
     * The filters that still exist are left unchanged. If anything fails, the filters created here are deleted.
     */
    public <T> T importWithFilters(List<ExportedElementInfos> filters, String description, UUID parentDirectoryUuid, Supplier<T> elementCreation) {
        List<UUID> createdFilterUuids = new ArrayList<>();
        try {
            for (ExportedElementInfos filter : getMissingFilters(filters)) {
                createFilter(filter, description, parentDirectoryUuid);
                createdFilterUuids.add(filter.uuid());
            }
            return elementCreation.get();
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
        List<UUID> filterUuids = filters.stream().map(ExportedElementInfos::uuid).toList();
        List<UUID> existingFilterUuids = filterRestService.getMetadata(filterUuids).stream().map(FilterImportExportService::getId).toList();
        return filters.stream().filter(filter -> !existingFilterUuids.contains(filter.uuid())).toList();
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
            LOGGER.error("Could not delete the filter {} created by a failed import", filterUuid, e);
        }
    }

    private static UUID getId(Map<String, Object> filter) {
        return UUID.fromString(filter.get(ID).toString());
    }
}
