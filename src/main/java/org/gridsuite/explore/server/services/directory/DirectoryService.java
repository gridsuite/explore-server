/**
 * Copyright (c) 2021, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.explore.server.services.directory;

import org.gridsuite.explore.server.dto.DirectoryElementType;
import org.gridsuite.explore.server.services.AbstractElementService;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

import static org.gridsuite.explore.server.dto.DirectoryElementType.DIRECTORY;

/**
 * @author Etienne Homer <etienne.homer at rte-france.com>
 */
@Service
public class DirectoryService extends AbstractElementService {

    public DirectoryService(DirectoryRestService directoryRestService) {
        super(directoryRestService);
    }

    @Override
    public List<DirectoryElementType> getElementTypes() {
        return List.of(DIRECTORY);
    }

    @Override
    public void delete(UUID id) {
        // elements are already deleted before in explore service,
        // this function only delete data which is in other services, and there are none for simple directory elements
    }
}
