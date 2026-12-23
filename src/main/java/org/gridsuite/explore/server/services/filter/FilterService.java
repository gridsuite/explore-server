/**
 * Copyright (c) 2021, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.explore.server.services.filter;

import org.gridsuite.explore.server.dto.DirectoryElementType;
import org.gridsuite.explore.server.services.AbstractElementService;
import org.gridsuite.explore.server.services.directory.DirectoryRestService;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.gridsuite.explore.server.dto.DirectoryElementType.FILTER;

/**
 * @author Etienne Homer <etienne.homer at rte-france.com>
 */
@Service
public class FilterService extends AbstractElementService {
    FilterRestService filterRestService;

    public FilterService(FilterRestService filterRestService, DirectoryRestService directoryRestService) {
        super(directoryRestService);
        this.filterRestService = filterRestService;
    }

    @Override
    public List<DirectoryElementType> getElementTypes() {
        return List.of(FILTER);
    }

    @Override
    public void delete(UUID id) {
        filterRestService.delete(id);
    }

    @Override
    public List<Map<String, Object>> getMetadata(List<UUID> filtersUuids) {
        return filterRestService.getMetadata(filtersUuids);
    }
}
