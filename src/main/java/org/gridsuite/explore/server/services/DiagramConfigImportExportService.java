/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.explore.server.services;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.gridsuite.explore.server.dto.ExportedElementInfos;
import org.gridsuite.explore.server.services.diagram.SingleLineDiagramRestService;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * @author Maissa Souissi <maissa.souissi at rte-france.com>
 */
@Service
public class DiagramConfigImportExportService {
    private static final String ID = "id";
    private static final String FILTER_UUID = "filterUuid";
    private static final String FILTERS = "filters";

    private final SingleLineDiagramRestService singleLineDiagramRestService;
    private final FilterImportExportService filterImportExportService;
    private final ExploreService exploreService;
    private final ObjectMapper objectMapper;

    public DiagramConfigImportExportService(SingleLineDiagramRestService singleLineDiagramRestService, FilterImportExportService filterImportExportService,
                                            ExploreService exploreService, ObjectMapper objectMapper) {
        this.singleLineDiagramRestService = singleLineDiagramRestService;
        this.filterImportExportService = filterImportExportService;
        this.exploreService = exploreService;
        this.objectMapper = objectMapper;
    }

    /**
     * @return the diagram config, with the content of its filter and of the ones it references in "filters"
     */
    public ObjectNode exportDiagramConfig(UUID id) {
        ObjectNode diagramConfig = singleLineDiagramRestService.getDiagramConfig(id);
        JsonNode filterUuid = diagramConfig.path(FILTER_UUID);
        Set<UUID> filterUuids = filterUuid.isTextual() ? Set.of(UUID.fromString(filterUuid.asText())) : Set.of();
        diagramConfig.set(FILTERS, objectMapper.valueToTree(filterImportExportService.exportFilters(filterUuids)));
        return diagramConfig;
    }

    /**
     * Creates a diagram config. When it comes from an export, its filters that no longer exist are created again
     * with the same id, in the directory of the diagram config. The diagram config itself always gets a new id,
     * as the one it was exported from may still exist.
     */
    public UUID importDiagramConfig(ObjectNode diagramConfig, String name, String description, UUID parentDirectoryUuid) {
        List<ExportedElementInfos> filters = diagramConfig.hasNonNull(FILTERS)
            ? objectMapper.convertValue(diagramConfig.get(FILTERS), new TypeReference<>() { })
            : List.of();
        diagramConfig.remove(List.of(ID, FILTERS));
        return filterImportExportService.importWithFilters(filters, description, parentDirectoryUuid,
            () -> exploreService.createDiagramConfig(diagramConfig.toString(), name, description, parentDirectoryUuid));
    }
}
