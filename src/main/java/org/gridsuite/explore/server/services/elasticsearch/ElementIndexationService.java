/*
  Copyright (c) 2026, RTE (http://www.rte-france.com)
  This Source Code Form is subject to the terms of the Mozilla Public
  License, v. 2.0. If a copy of the MPL was not distributed with this
  file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.explore.server.services.elasticsearch;

import org.gridsuite.explore.server.dto.elasticsearch.ElementIndexationInfos;
import org.gridsuite.explore.server.dto.elasticsearch.ElementsIndexationUpdate;
import org.gridsuite.explore.server.elasticsearch.ElementIndexationRepository;
import org.gridsuite.explore.server.services.ElementServiceMap;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Maintains the directory elements index from the changes published by the directory-server.
 *
 * @author Mathieu Deharbe <mathieu.deharbe at rte-france.com>
 */
@Service
public class ElementIndexationService {

    private final ElementIndexationRepository elementIndexationRepository;

    private final ElementServiceMap elementServiceMap;

    public ElementIndexationService(ElementServiceMap elementServiceMap, ElementIndexationRepository elementIndexationRepository) {
        this.elementIndexationRepository = elementIndexationRepository;
        this.elementServiceMap = elementServiceMap;
    }

    public void updateIndex(ElementsIndexationUpdate elementsIndexationUpdate) {
        List<ElementIndexationInfos> elementsToIndex = elementsIndexationUpdate.elementsToIndex();
        if (elementsToIndex != null && !elementsToIndex.isEmpty()) {
            elementIndexationRepository.saveAll(toIndexedElements(elementsToIndex));
        }
        List<UUID> elementsUuidsToDelete = elementsIndexationUpdate.elementsUuidsToDelete();
        if (elementsUuidsToDelete != null && !elementsUuidsToDelete.isEmpty()) {
            elementIndexationRepository.deleteAllById(elementsUuidsToDelete);
        }
    }

    /**
     * Before indexation, some of the directory data of the elements are overridden by the data held by the server of their type
     * when those data are not stored in the directory-server
     *
     * @param elements indexed elements from directory server, before explore server override
     * @return overriden elements, ready to be indexed
     */
    private List<ElementIndexationInfos> toIndexedElements(List<ElementIndexationInfos> elements) {
        // group the DTOs by type to optimize the override
        Map<String, List<ElementIndexationInfos>> indexedInfosByType = elements.stream()
                .collect(Collectors.groupingBy(ElementIndexationInfos::getType));

        List<ElementIndexationInfos> elementIndexationInfos = new ArrayList<>();
        indexedInfosByType.forEach((elementType, indexedInfos) ->
                elementIndexationInfos.addAll(elementServiceMap.getElementService(elementType).overrideIndexationInfos(indexedInfos))
        );

        return elementIndexationInfos;
    }
}
