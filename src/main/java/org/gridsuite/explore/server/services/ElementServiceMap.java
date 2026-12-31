/**
 * Copyright (c) 2021, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.explore.server.services;

import org.gridsuite.explore.server.dto.DirectoryElementType;
import org.springframework.stereotype.Service;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Service
public class ElementServiceMap {

    private final Map<DirectoryElementType, AbstractElementService> elementServicesByType = new EnumMap<>(DirectoryElementType.class);

    public ElementServiceMap(List<AbstractElementService> elementServices) {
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
}
