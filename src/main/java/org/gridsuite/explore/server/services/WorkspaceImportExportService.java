/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.explore.server.services;

import org.gridsuite.explore.server.dto.ElementAttributes;
import org.gridsuite.explore.server.dto.WorkspaceInfos;
import org.gridsuite.explore.server.services.workspace.WorkspaceRestService;
import org.springframework.stereotype.Service;

import java.util.UUID;

import static org.gridsuite.explore.server.dto.DirectoryElementType.WORKSPACE;

/**
 * @author Maissa Souissi <maissa.souissi at rte-france.com>
 */
@Service
public class WorkspaceImportExportService {
    private final WorkspaceRestService workspaceRestService;
    private final ExploreService exploreService;

    public WorkspaceImportExportService(WorkspaceRestService workspaceRestService, ExploreService exploreService) {
        this.workspaceRestService = workspaceRestService;
        this.exploreService = exploreService;
    }

    /**
     * The NAD configs only hold the ids of their filters, whose content is not exported
     */
    public WorkspaceInfos exportWorkspace(UUID workspaceId) {
        return workspaceRestService.getWorkspace(workspaceId);
    }

    /**
     * Creates a workspace from an exported one, with its own NAD configs. The deleted filters are not created again.
     */
    public UUID importWorkspace(WorkspaceInfos workspace, String name, String description, UUID parentDirectoryUuid) {
        UUID workspaceUuid = workspaceRestService.createWorkspace(workspace);
        ElementAttributes elementAttributes = new ElementAttributes(workspaceUuid, name, WORKSPACE.name(), 0, description);
        exploreService.createDirectoryElementOrDeleteElement(elementAttributes, parentDirectoryUuid, workspaceRestService::delete);
        return workspaceUuid;
    }
}
