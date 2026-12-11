/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.explore.server.services.workspace;

import org.gridsuite.explore.server.dto.DirectoryElementType;
import org.gridsuite.explore.server.services.AbstractElementService;
import org.gridsuite.explore.server.services.directory.DirectoryRestService;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

import static org.gridsuite.explore.server.dto.DirectoryElementType.WORKSPACE;

/**
 * @author Ayoub LABIDI <ayoub.labidi at rte-france.com>
 */
@Service
public class WorkspaceService extends AbstractElementService {

    WorkspaceRestService workspaceRestService;

    public WorkspaceService(WorkspaceRestService workspaceRestService, DirectoryRestService directoryRestService) {
        super(directoryRestService);
        this.workspaceRestService = workspaceRestService;
    }

    @Override
    public List<DirectoryElementType> getElementTypes() {
        return List.of(WORKSPACE);
    }

    @Override
    public void delete(UUID workspaceUuid) {
        workspaceRestService.delete(workspaceUuid);
    }
}
