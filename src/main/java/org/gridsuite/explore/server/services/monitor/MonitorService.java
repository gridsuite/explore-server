/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.explore.server.services.monitor;

import org.gridsuite.explore.server.dto.DirectoryElementType;
import org.gridsuite.explore.server.services.AbstractElementService;
import org.gridsuite.explore.server.services.directory.DirectoryRestService;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.gridsuite.explore.server.dto.DirectoryElementType.*;

/**
 * @author Caroline Jeandat {@literal <caroline.jeandat at rte-france.com>}
 */
@Service
public class MonitorService extends AbstractElementService {
    MonitorRestService monitorRestService;

    public MonitorService(MonitorRestService monitorRestService, DirectoryRestService directoryRestService) {
        super(directoryRestService);
        this.monitorRestService = monitorRestService;
    }

    @Override
    public List<DirectoryElementType> getElementTypes() {
        return List.of(PROCESS_CONFIG);
    }

    @Override
    public void delete(UUID id) {
        monitorRestService.delete(id);
    }

    @Override
    public List<Map<String, Object>> getMetadata(List<UUID> processConfigUuids) {
        return monitorRestService.getMetadata(processConfigUuids);
    }
}
