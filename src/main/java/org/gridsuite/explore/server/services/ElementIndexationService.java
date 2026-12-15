/*
  Copyright (c) 2026, RTE (http://www.rte-france.com)
  This Source Code Form is subject to the terms of the Mozilla Public
  License, v. 2.0. If a copy of the MPL was not distributed with this
  file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.explore.server.services;

import org.gridsuite.explore.server.dto.elasticsearch.IndexedElementsInfos;
import org.gridsuite.explore.server.dto.indexation.ElementIndexationInfos;
import org.gridsuite.explore.server.dto.indexation.ElementsIndexationUpdate;
import org.gridsuite.explore.server.elasticsearch.ElasticsearchElementsRepository;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Maintains the directory elements index from the changes published by the directory-server.
 *
 * @author Mathieu Deharbe <mathieu.deharbe at rte-france.com>
 */
@Service
public class ElementIndexationService {

    private final ElasticsearchElementsRepository elasticsearchElementsRepository;

    private final ExploreService exploreService;

    public ElementIndexationService(ElasticsearchElementsRepository elasticsearchElementsRepository, ExploreService exploreService) {
        this.elasticsearchElementsRepository = elasticsearchElementsRepository;
        this.exploreService = exploreService;
    }

    public void updateIndex(ElementsIndexationUpdate elementsIndexationUpdate) {
        List<ElementIndexationInfos> elementsToIndex = elementsIndexationUpdate.elementsToIndex();
        if (elementsToIndex != null && !elementsToIndex.isEmpty()) {
            elasticsearchElementsRepository.saveAll(toIndexedElements(elementsToIndex));
        }
        List<UUID> elementsUuidsToDelete = elementsIndexationUpdate.elementsUuidsToDelete();
        if (elementsUuidsToDelete != null && !elementsUuidsToDelete.isEmpty()) {
            elasticsearchElementsRepository.deleteAllById(elementsUuidsToDelete);
        }
    }

    /**
     * Before indexation, some of the directory data of the elements are overridden by the data held by the server of their type
     * when those data are not stored in the directory-server
     *
     * @param elements indexed elements from directory server, before explore server override
     * @return overriden elements, ready to be indexed
     */
    private List<IndexedElementsInfos> toIndexedElements(List<ElementIndexationInfos> elements) {
        // group the DTOs by type to optimize the override
        Map<String, List<IndexedElementsInfos>> indexedInfosByType = elements.stream()
                .map(ElementIndexationService::toIndexedElement)
                .collect(Collectors.groupingBy(IndexedElementsInfos::getType));

        List<IndexedElementsInfos> indexedElementsInfos = new ArrayList<>();
        indexedInfosByType.forEach((elementType, indexedInfos) ->
                indexedElementsInfos.addAll(exploreService.getElementService(elementType).overrideIndexedInfos(indexedInfos))
        );

        return indexedElementsInfos;
    }

    private static IndexedElementsInfos toIndexedElement(ElementIndexationInfos element) {
        return IndexedElementsInfos.builder()
                .id(element.id())
                .name(element.name())
                .parentId(element.parentId())
                .type(element.type())
                .owner(element.owner())
                .lastModificationDate(element.lastModificationDate())
                .pathUuid(element.pathUuid())
                .pathName(element.pathName())
                .build();
    }
}
